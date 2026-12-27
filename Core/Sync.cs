using System.Globalization;
using System.IO;
using System.Net.Http;
using System.Security.Cryptography;
using System.Text;
using System.Text.Json;
using System.Text.Json.Nodes;

namespace EasyNotch.Core;

/// <summary>One synced thing. The same shape is used by the Android app (Sync.java).</summary>
public sealed record SyncItem(string Kind, string Id, string Data, long Updated, string Device, bool Deleted, long Stamp = 0)
{
    public string Key => Kind + "_" + Id;
}

public interface ICloud
{
    Task<List<SyncItem>> PullAsync(long sinceStamp);
    Task PushAsync(IReadOnlyList<SyncItem> items);
}

/// <summary>A local collection that takes part in sync.</summary>
public interface ISyncSource
{
    string Kind { get; }
    IEnumerable<(string Id, string Data, long Updated)> Snapshot();
    void Apply(string id, string data);
    void Delete(string id);
}

public sealed class SyncMark
{
    public string Hash { get; set; } = "";
    public long Updated { get; set; }
}

public sealed class SyncState
{
    public long Cursor { get; set; }
    public string User { get; set; } = "";
    /// <summary>The collections that were in sync last time.</summary>
    public string Kinds { get; set; } = "";
    public Dictionary<string, SyncMark> Seen { get; set; } = [];
}

public static class SyncEngine
{
    public static string Hash(string s) => Convert.ToHexString(SHA256.HashData(Encoding.UTF8.GetBytes(s)))[..16];

    /// <summary>Takes in what other devices changed, then sends what changed here. The newer edit wins.</summary>
    public static async Task<(int Received, int Sent)> RunAsync(ICloud cloud, SyncState state, IReadOnlyList<ISyncSource> sources, string device, long now)
    {
        // A whole collection going empty usually means an unreadable file, not that the user
        // deleted everything: fetch it again instead of deleting it from every device.
        foreach (var s in sources)
        {
            var known = state.Seen.Keys.Where(k => k.StartsWith(s.Kind + "_")).ToList();
            if (known.Count > 3 && !s.Snapshot().Any())
            {
                foreach (var k in known) state.Seen.Remove(k);
                state.Cursor = 0;
            }
        }

        // After an update that syncs something new, look at everything once: the older version skipped it.
        var kinds = string.Join(",", sources.Select(s => s.Kind));
        if (state.Kinds != kinds) { state.Cursor = 0; state.Kinds = kinds; }

        var remote = await cloud.PullAsync(Math.Max(0, state.Cursor - 5000));

        var dirty = new Dictionary<string, SyncItem>();
        foreach (var s in sources)
        {
            var present = new HashSet<string>();
            foreach (var (id, data, updated) in s.Snapshot())
            {
                string key = s.Kind + "_" + id;
                present.Add(key);
                string hash = Hash(data);
                // Places carry no edit time: a newly added one counts from now, so it beats an older removal.
                long when = updated == 0 ? now : updated;
                if (state.Seen.TryGetValue(key, out var mark))
                {
                    if (mark.Hash == hash) continue;
                    if (when <= mark.Updated) when = Math.Max(now, mark.Updated + 1);
                }
                dirty[key] = new SyncItem(s.Kind, id, data, when, device, false);
            }
            foreach (var key in state.Seen.Keys.Where(k => k.StartsWith(s.Kind + "_") && !present.Contains(k)).ToList())
                dirty[key] = new SyncItem(s.Kind, key[(s.Kind.Length + 1)..], "", Math.Max(now, state.Seen[key].Updated + 1), device, true);
        }

        int received = 0;
        long cursor = state.Cursor;
        foreach (var r in remote)
        {
            cursor = Math.Max(cursor, r.Stamp);
            var source = sources.FirstOrDefault(s => s.Kind == r.Kind);
            if (source is null) continue;
            state.Seen.TryGetValue(r.Key, out var mark);
            if (mark is not null && mark.Updated == r.Updated && !r.Deleted) continue; // our own echo
            if (dirty.TryGetValue(r.Key, out var mine) && mine.Updated > r.Updated) continue;
            dirty.Remove(r.Key);
            if (r.Deleted)
            {
                if (source.Snapshot().Any(x => x.Id == r.Id)) { source.Delete(r.Id); received++; }
                state.Seen.Remove(r.Key);
            }
            else
            {
                source.Apply(r.Id, r.Data);
                var local = source.Snapshot().FirstOrDefault(x => x.Id == r.Id);
                if (local.Id is null) continue;
                state.Seen[r.Key] = new SyncMark { Hash = Hash(local.Data), Updated = r.Updated };
                received++;
            }
        }
        state.Cursor = cursor;

        var send = dirty.Values.ToList();
        if (send.Count > 0) await cloud.PushAsync(send);
        foreach (var item in send)
            if (item.Deleted) state.Seen.Remove(item.Key);
            else state.Seen[item.Key] = new SyncMark { Hash = Hash(item.Data), Updated = item.Updated };
        return (received, send.Count);
    }
}

/// <summary>How reminders, notes and clipboard items are written on the wire.</summary>
public static class Wire
{
    const string Local = "yyyy-MM-dd'T'HH:mm:ss";
    static readonly CultureInfo C = CultureInfo.InvariantCulture;

    public static long Ms(DateTime t) => new DateTimeOffset(t.Kind == DateTimeKind.Unspecified ? DateTime.SpecifyKind(t, DateTimeKind.Local) : t).ToUnixTimeMilliseconds();
    public static DateTime FromMs(long ms) => DateTimeOffset.FromUnixTimeMilliseconds(ms).LocalDateTime;
    static string Text(DateTime? t) => t?.ToString(Local, C) ?? "";
    static DateTime? Time(string? s) => DateTime.TryParseExact(s, Local, C, DateTimeStyles.None, out var t) ? t : null;

    public static string Str(JsonObject o, string name, string fallback = "") => o[name] is JsonValue v && v.TryGetValue(out string? s) ? s : fallback;
    public static long Num(JsonObject o, string name, long fallback = 0) => o[name] is JsonValue v && long.TryParse(v.ToJsonString(), out long n) ? n : fallback;
    public static bool Flag(JsonObject o, string name) => o[name] is JsonValue v && v.TryGetValue(out bool b) && b;

    public static string From(Reminder r) => new JsonObject
    {
        ["title"] = r.Title,
        ["details"] = r.Details,
        ["color"] = r.Color,
        ["priority"] = (int)r.Priority,
        ["start"] = Text(r.Start),
        ["repeat"] = r.Repeat.ToString(),
        ["every"] = r.Every,
        ["weekDays"] = new JsonArray(r.WeekDays.Select(d => (JsonNode)JsonValue.Create((int)d)).ToArray()),
        ["shamsi"] = r.Shamsi,
        ["endDate"] = Text(r.EndDate),
        ["endCount"] = r.EndCount ?? 0,
        ["mode"] = r.Mode.ToString(),
        ["snooze"] = r.SnoozeMinutes,
        ["early"] = r.EarlyMinutes,
        ["nag"] = r.NagMinutes,
        ["sound"] = r.Sound,
        ["next"] = Text(r.Next),
        ["snoozedUntil"] = Text(r.SnoozedUntil),
        ["device"] = r.Device,
        ["updated"] = Ms(r.Updated),
    }.ToJsonString();

    /// <summary>Fills an existing reminder, so an alarm or editor holding it sees the change.</summary>
    public static void Into(Reminder r, string json)
    {
        if (JsonNode.Parse(json) is not JsonObject o) return;
        r.Title = Str(o, "title");
        r.Details = Str(o, "details");
        r.Color = Str(o, "color", r.Color);
        r.Priority = (Priority)Math.Clamp(Num(o, "priority", 1), 0, 3);
        r.Start = Time(Str(o, "start")) ?? r.Start;
        r.Repeat = Enum.TryParse(Str(o, "repeat"), out RepeatKind rk) ? rk : RepeatKind.Once;
        r.Every = (int)Math.Max(1, Num(o, "every", 1));
        r.WeekDays = o["weekDays"] is JsonArray a ? a.Where(x => x is not null).Select(x => (DayOfWeek)int.Parse(x!.ToJsonString())).ToList() : [];
        r.Shamsi = Flag(o, "shamsi");
        r.EndDate = Time(Str(o, "endDate"));
        r.EndCount = Num(o, "endCount") is var n and > 0 ? (int)n : null;
        r.Mode = Enum.TryParse(Str(o, "mode"), out AlarmMode m) ? m : AlarmMode.Both;
        r.SnoozeMinutes = (int)Num(o, "snooze", 10);
        r.EarlyMinutes = (int)Num(o, "early");
        r.NagMinutes = (int)Num(o, "nag", 5);
        r.Sound = Str(o, "sound", Tones.Default);
        r.Next = Time(Str(o, "next"));
        r.SnoozedUntil = Time(Str(o, "snoozedUntil"));
        r.Device = Str(o, "device");
        r.Updated = FromMs(Num(o, "updated"));
    }
}

/// <summary>A note as it travels between devices.</summary>
public sealed record NoteData(string Title, string Body, bool Pinned, string Color, string Group, string Device, long Updated)
{
    public string ToJson() => new JsonObject
    {
        ["title"] = Title, ["body"] = Body, ["pinned"] = Pinned, ["color"] = Color,
        ["group"] = Group, ["device"] = Device, ["updated"] = Updated,
    }.ToJsonString();

    public static NoteData? Parse(string json) => JsonNode.Parse(json) is not JsonObject o ? null
        : new(Wire.Str(o, "title"), Wire.Str(o, "body"), Wire.Flag(o, "pinned"), Wire.Str(o, "color"),
              Wire.Str(o, "group"), Wire.Str(o, "device"), Wire.Num(o, "updated"));
}

public sealed class ReminderSource(ReminderStore store) : ISyncSource
{
    public string Kind => "reminder";
    public IEnumerable<(string, string, long)> Snapshot() => store.Items.Select(r => (r.Id, Wire.From(r), Wire.Ms(r.Updated))).ToList();

    public void Apply(string id, string data)
    {
        var r = store.Items.FirstOrDefault(x => x.Id == id);
        if (r is null) store.Items.Add(r = new Reminder { Id = id });
        Wire.Into(r, data);
        store.Save();
    }

    public void Delete(string id)
    {
        if (store.Items.RemoveAll(x => x.Id == id) > 0) store.Save();
    }
}

/// <summary>A saved city, for the clock ("clock") or the weather ("weather").</summary>
public sealed record PlaceData(string List, string Name, string Zone, double Lat, double Lon, string Region)
{
    /// <summary>The same city gets the same id on every device (see Sync.placeId in the Android app).</summary>
    public string Id => SyncEngine.Hash(List == "weather"
        ? $"{List}|{Name}|{Lat.ToString("F2", CultureInfo.InvariantCulture)}|{Lon.ToString("F2", CultureInfo.InvariantCulture)}"
        : $"{List}|{Name}|{Zone}");

    public string ToJson() => new JsonObject
    {
        ["list"] = List, ["name"] = Name, ["zone"] = Zone, ["lat"] = Lat, ["lon"] = Lon, ["region"] = Region,
    }.ToJsonString();

    public static PlaceData? Parse(string json)
    {
        if (JsonNode.Parse(json) is not JsonObject o) return null;
        double D(string n) => o[n] is JsonValue v && double.TryParse(v.ToJsonString(), NumberStyles.Float, CultureInfo.InvariantCulture, out double d) ? d : 0;
        return new(Wire.Str(o, "list"), Wire.Str(o, "name"), Wire.Str(o, "zone"), D("lat"), D("lon"), Wire.Str(o, "region"));
    }
}

public sealed class PlaceSource(Func<IEnumerable<PlaceData>> list, Action<PlaceData> add, Action<string> remove) : ISyncSource
{
    public string Kind => "place";
    public IEnumerable<(string, string, long)> Snapshot() => list().DistinctBy(p => p.Id).Select(p => (p.Id, p.ToJson(), 0L)).ToList();

    public void Apply(string id, string data)
    {
        if (PlaceData.Parse(data) is { Name.Length: > 0 } p && !list().Any(x => x.Id == id)) add(p);
    }

    public void Delete(string id) => remove(id);
}

/// <summary>Text that has been sent between devices.</summary>
public sealed class SharedClip
{
    public string Id { get; set; } = Guid.NewGuid().ToString("N");
    public string Text { get; set; } = "";
    public string Device { get; set; } = "";
    public long Copied { get; set; }
}

public sealed class SharedClips : ISyncSource
{
    public const int Max = 40, MaxLength = 100_000;
    readonly string _file;
    public List<SharedClip> Items { get; private set; } = [];
    /// <summary>Raised for text that arrived from another device.</summary>
    public event Action<SharedClip>? Arrived;

    public SharedClips(string folder)
    {
        _file = Path.Combine(folder, "shared-clips.json");
        try { if (File.Exists(_file)) Items = JsonSerializer.Deserialize<List<SharedClip>>(File.ReadAllText(_file)) ?? []; }
        catch { }
    }

    public bool Send(string text, string device, long now)
    {
        if (string.IsNullOrWhiteSpace(text) || text.Length > MaxLength) return false;
        if (Items.Count > 0 && Items[0].Text == text) return false; // already the newest
        Items.RemoveAll(x => x.Text == text);
        Items.Insert(0, new SharedClip { Text = text, Device = device, Copied = now });
        Trim();
        return true;
    }

    void Trim()
    {
        Items = Items.OrderByDescending(x => x.Copied).Take(Max).ToList();
        try
        {
            Directory.CreateDirectory(Path.GetDirectoryName(_file)!);
            File.WriteAllText(_file, JsonSerializer.Serialize(Items));
        }
        catch { }
    }

    public string Kind => "clip";

    public IEnumerable<(string, string, long)> Snapshot() => Items.Select(c =>
        (c.Id, new JsonObject { ["text"] = c.Text, ["device"] = c.Device, ["copied"] = c.Copied }.ToJsonString(), c.Copied)).ToList();

    public void Apply(string id, string data)
    {
        if (JsonNode.Parse(data) is not JsonObject o) return;
        var c = Items.FirstOrDefault(x => x.Id == id);
        bool isNew = c is null;
        if (c is null) Items.Add(c = new SharedClip { Id = id });
        c.Text = Wire.Str(o, "text");
        c.Device = Wire.Str(o, "device");
        c.Copied = Wire.Num(o, "copied");
        Trim();
        if (isNew) Arrived?.Invoke(c);
    }

    public void Delete(string id)
    {
        if (Items.RemoveAll(x => x.Id == id) > 0) Trim();
    }
}

public sealed class SyncAccount
{
    public string Project { get; set; } = "";
    public string ApiKey { get; set; } = "";
    public string Email { get; set; } = "";
    public string Uid { get; set; } = "";
    public string RefreshToken { get; set; } = "";
    public bool SignedIn => RefreshToken.Length > 0;
}

/// <summary>Firebase sign-in and Firestore over plain HTTPS; no SDK needed.</summary>
public sealed class FirebaseCloud(SyncAccount account) : ICloud
{
    /// <summary>Set to a local server by the tests.</summary>
    public static string? TestBase;
    static readonly HttpClient Http = new() { Timeout = TimeSpan.FromSeconds(20) };

    string _token = "";
    DateTime _expires;

    static string Url(string host, string path) => (TestBase ?? "https://" + host) + path;
    string Docs => $"projects/{account.Project}/databases/(default)/documents";

    static async Task<JsonNode> Send(HttpRequestMessage req)
    {
        using var res = await Http.SendAsync(req);
        string body = await res.Content.ReadAsStringAsync();
        JsonNode? json = null;
        try { json = JsonNode.Parse(body); } catch { }
        if (!res.IsSuccessStatusCode || json is null)
        {
            var error = (json is JsonArray a ? a.FirstOrDefault() : json)?["error"]?["message"]?.ToString();
            throw new InvalidOperationException(error ?? $"Server error {(int)res.StatusCode}");
        }
        return json;
    }

    static HttpRequestMessage Post(string url, JsonNode body) =>
        new(HttpMethod.Post, url) { Content = new StringContent(body.ToJsonString(), Encoding.UTF8, "application/json") };

    public async Task SignInAsync(string email, string password, bool create)
    {
        var json = await Send(Post(Url("identitytoolkit.googleapis.com", $"/v1/accounts:{(create ? "signUp" : "signInWithPassword")}?key={account.ApiKey}"),
            new JsonObject { ["email"] = email, ["password"] = password, ["returnSecureToken"] = true }));
        account.Email = email;
        account.Uid = json["localId"]!.ToString();
        account.RefreshToken = json["refreshToken"]!.ToString();
        _token = json["idToken"]!.ToString();
        _expires = DateTime.UtcNow.AddMinutes(50);
    }

    async Task<string> Token()
    {
        if (_token.Length > 0 && DateTime.UtcNow < _expires) return _token;
        var req = new HttpRequestMessage(HttpMethod.Post, Url("securetoken.googleapis.com", $"/v1/token?key={account.ApiKey}"))
        {
            Content = new FormUrlEncodedContent(new Dictionary<string, string> { ["grant_type"] = "refresh_token", ["refresh_token"] = account.RefreshToken }),
        };
        var json = await Send(req);
        account.RefreshToken = json["refresh_token"]!.ToString();
        _token = json["id_token"]!.ToString();
        _expires = DateTime.UtcNow.AddMinutes(50);
        return _token;
    }

    async Task<JsonNode> Authorised(string path, JsonNode body)
    {
        var req = Post(Url("firestore.googleapis.com", "/v1/" + path), body);
        req.Headers.Authorization = new("Bearer", await Token());
        return await Send(req);
    }

    static string Iso(long ms) => DateTimeOffset.FromUnixTimeMilliseconds(ms).UtcDateTime.ToString("yyyy-MM-dd'T'HH:mm:ss.fff'Z'", CultureInfo.InvariantCulture);
    static JsonObject S(string v) => new() { ["stringValue"] = v };

    public async Task<List<SyncItem>> PullAsync(long sinceStamp)
    {
        const int page = 1000;
        var found = new Dictionary<string, SyncItem>();
        long since = sinceStamp;
        while (true)
        {
            var json = await Authorised($"{Docs}/users/{account.Uid}:runQuery", new JsonObject
            {
                ["structuredQuery"] = new JsonObject
                {
                    ["from"] = new JsonArray(new JsonObject { ["collectionId"] = "items" }),
                    ["where"] = new JsonObject { ["fieldFilter"] = new JsonObject
                    {
                        ["field"] = new JsonObject { ["fieldPath"] = "stamp" },
                        ["op"] = "GREATER_THAN_OR_EQUAL",
                        ["value"] = new JsonObject { ["timestampValue"] = Iso(since) },
                    } },
                    ["orderBy"] = new JsonArray(new JsonObject { ["field"] = new JsonObject { ["fieldPath"] = "stamp" }, ["direction"] = "ASCENDING" }),
                    ["limit"] = page,
                },
            });
            int count = 0;
            long last = since;
            foreach (var row in json.AsArray())
            {
                if (row?["document"]?["fields"] is not JsonObject f) continue;
                count++;
                string V(string name, string type) => f[name]?[type]?.ToString() ?? "";
                long stamp = DateTimeOffset.TryParse(V("stamp", "timestampValue"), CultureInfo.InvariantCulture, DateTimeStyles.AssumeUniversal, out var t) ? t.ToUnixTimeMilliseconds() : 0;
                var item = new SyncItem(V("kind", "stringValue"), V("id", "stringValue"), V("data", "stringValue"),
                    long.TryParse(V("updated", "integerValue"), out long u) ? u : 0, V("device", "stringValue"),
                    f["deleted"]?["booleanValue"]?.GetValue<bool>() == true, stamp);
                found[item.Key] = item;
                last = Math.Max(last, stamp);
            }
            if (count < page || last == since) break;
            since = last;
        }
        return found.Values.OrderBy(i => i.Stamp).ToList();
    }

    public async Task PushAsync(IReadOnlyList<SyncItem> items)
    {
        foreach (var batch in items.Chunk(100))
        {
            var writes = new JsonArray();
            foreach (var i in batch)
                writes.Add(new JsonObject
                {
                    ["update"] = new JsonObject
                    {
                        ["name"] = $"{Docs}/users/{account.Uid}/items/{i.Key}",
                        ["fields"] = new JsonObject
                        {
                            ["kind"] = S(i.Kind), ["id"] = S(i.Id), ["data"] = S(i.Data), ["device"] = S(i.Device),
                            ["updated"] = new JsonObject { ["integerValue"] = i.Updated.ToString(CultureInfo.InvariantCulture) },
                            ["deleted"] = new JsonObject { ["booleanValue"] = i.Deleted },
                        },
                    },
                    ["updateTransforms"] = new JsonArray(new JsonObject { ["fieldPath"] = "stamp", ["setToServerValue"] = "REQUEST_TIME" }),
                });
            await Authorised($"{Docs}:commit", new JsonObject { ["writes"] = writes });
        }
    }
}
