using System.IO;
using System.Text.Json;
using System.Windows.Threading;
using EasyNotch.Core;

namespace EasyNotch.Services;

public sealed class NoteSource(NotesStore store) : ISyncSource
{
    public string Kind => "note";

    public IEnumerable<(string, string, long)> Snapshot() => store.Items
        // A note that was just opened and is still blank isn't worth sending.
        .Where(n => n.Title.Length > 0 || n.Body.Length > 0)
        .Select(n => (n.Id, new NoteData(n.Title, n.Body, n.Pinned, n.Color ?? "", n.Group ?? "", n.Device, Wire.Ms(n.Updated)).ToJson(), Wire.Ms(n.Updated))).ToList();

    public void Apply(string id, string data)
    {
        if (NoteData.Parse(data) is not { } d) return;
        var n = store.Items.FirstOrDefault(x => x.Id == id);
        if (n is null) store.Items.Add(n = new Note { Id = id });
        (n.Title, n.Body, n.Pinned, n.Color, n.Group, n.Device) = (d.Title, d.Body, d.Pinned, d.Color, d.Group, d.Device);
        n.Updated = Wire.FromMs(d.Updated);
        store.Resort();
    }

    public void Delete(string id)
    {
        if (store.Items.FirstOrDefault(x => x.Id == id) is { } n) store.Remove(n);
    }
}

/// <summary>Keeps reminders, notes, places and sent text the same on every signed-in device.</summary>
public sealed class SyncService
{
    static string AccountPath => Path.Combine(Settings.Dir, "sync-account.json");
    static string StatePath => Path.Combine(Settings.Dir, "sync.json");

    readonly ISyncSource[] _sources;
    readonly Settings _settings;
    readonly DispatcherTimer _timer = new() { Interval = TimeSpan.FromSeconds(15) };
    readonly DispatcherTimer _soon = new() { Interval = TimeSpan.FromSeconds(2) };
    FirebaseCloud _cloud;
    bool _busy, _again;

    public SyncAccount Account { get; }
    public SharedClips Shared { get; } = new(Settings.Dir);
    public string Status { get; private set; } = "Not signed in";
    public event Action? StatusChanged;

    public SyncService(ReminderStore reminders, NotesStore notes, Settings settings)
    {
        _settings = settings;
        Account = Load<SyncAccount>(AccountPath);
        _cloud = new FirebaseCloud(Account);
        _sources = [new ReminderSource(reminders), new NoteSource(notes), Shared, new PlaceSource(Places, AddPlace, RemovePlace)];
        reminders.Changed += Soon;
        notes.Changed += Soon;
        _timer.Tick += async (_, _) => await SyncAsync();
        _soon.Tick += async (_, _) => { _soon.Stop(); await SyncAsync(); };
        if (Account.SignedIn) { Status = "Signed in"; _timer.Start(); Soon(); }
    }

    // ------------------------------------------------------------ clock places and weather cities

    static string Iana(string zone) => TimeZoneInfo.TryConvertWindowsIdToIanaId(zone, out var iana) ? iana : zone;
    static PlaceData Clock(ClockPlace p) => new("clock", p.Name, Iana(p.Zone), 0, 0, "");
    static PlaceData Sky(WeatherPlace p) => new("weather", p.Name, p.TimeZone ?? "", p.Lat, p.Lon, p.Region ?? "");

    IEnumerable<PlaceData> Places() => _settings.Places.Select(Clock).Concat(_settings.WeatherPlaces.Select(Sky)).ToList();

    void AddPlace(PlaceData p)
    {
        if (p.List == "clock") _settings.Places.Add(new ClockPlace(p.Name, p.Zone));
        else if (p.List == "weather")
        {
            var city = new WeatherPlace(p.Name, p.Lat, p.Lon, p.Region.Length == 0 ? null : p.Region) { TimeZone = p.Zone.Length == 0 ? null : p.Zone };
            _settings.WeatherPlaces.Add(city);
            _settings.WeatherPlace ??= city;
        }
        _settings.Save();
    }

    void RemovePlace(string id)
    {
        _settings.Places.RemoveAll(p => Clock(p).Id == id);
        _settings.WeatherPlaces.RemoveAll(p => Sky(p).Id == id);
        if (_settings.ClockZone is { } z && _settings.Places.All(p => p.Key != z)) _settings.ClockZone = null;
        if (_settings.WeatherPlace is { } w && _settings.WeatherPlaces.All(p => p.Label != w.Label))
            _settings.WeatherPlace = _settings.WeatherPlaces.FirstOrDefault();
        _settings.Save();
    }

    void Soon()
    {
        if (!Account.SignedIn) return;
        _soon.Stop();
        _soon.Start();
    }

    public bool Send(string text)
    {
        if (!Account.SignedIn || !Shared.Send(text, Environment.MachineName, DateTimeOffset.UtcNow.ToUnixTimeMilliseconds())) return false;
        Soon();
        return true;
    }

    public async Task SignInAsync(string project, string apiKey, string email, string password, bool create)
    {
        Account.Project = project.Trim();
        Account.ApiKey = apiKey.Trim();
        SetStatus("Signing in…");
        try
        {
            _cloud = new FirebaseCloud(Account);
            await _cloud.SignInAsync(email.Trim(), password, create);
        }
        catch (Exception e) { SetStatus("Sign-in failed: " + e.Message); return; }
        Store(AccountPath, Account);
        SetStatus("Signed in");
        _timer.Start();
        await SyncAsync();
    }

    public void SignOut()
    {
        _timer.Stop();
        Account.RefreshToken = "";
        Store(AccountPath, Account);
        SetStatus("Not signed in");
    }

    public async Task SyncAsync()
    {
        if (!Account.SignedIn) return;
        if (_busy) { _again = true; return; }
        _busy = true;
        try
        {
            var state = Load<SyncState>(StatePath);
            if (state.User != Account.Uid) state = new SyncState { User = Account.Uid };
            try
            {
                await SyncEngine.RunAsync(_cloud, state, _sources, Environment.MachineName, DateTimeOffset.UtcNow.ToUnixTimeMilliseconds());
                SetStatus($"Synced at {Pages.Fmt.Clock(DateTime.Now)}");
            }
            finally { Store(StatePath, state); }
            Store(AccountPath, Account); // the sign-in token can be renewed
        }
        catch (Exception e) { SetStatus("Not synced: " + e.Message); }
        finally { _busy = false; }
        if (_again) { _again = false; Soon(); }
    }

    void SetStatus(string s)
    {
        Status = s;
        StatusChanged?.Invoke();
    }

    static T Load<T>(string path) where T : new()
    {
        try { return JsonSerializer.Deserialize<T>(File.ReadAllText(path)) ?? new(); }
        catch { return new(); }
    }

    static void Store<T>(string path, T value)
    {
        try
        {
            Directory.CreateDirectory(Settings.Dir);
            File.WriteAllText(path + ".tmp", JsonSerializer.Serialize(value));
            File.Move(path + ".tmp", path, true);
        }
        catch { }
    }
}
