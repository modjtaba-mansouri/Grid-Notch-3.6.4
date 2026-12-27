using EasyNotch.Core;

int failed = 0, total = 0;
void Check(string name, bool ok) { total++; if (!ok) { failed++; Console.WriteLine("FAIL " + name); } }

var dir = Directory.CreateTempSubdirectory().FullName;
var now = new DateTime(2026, 12, 25, 15, 0, 0);
var store = new ReminderStore(dir);
Reminder Make(DateTime start, RepeatKind k = RepeatKind.Once) => new() { Title = "t", Start = start, Repeat = k };

var once = Make(now.AddMinutes(10));
store.Put(once, now);
Check("not due early", store.Due(now).Count == 0);
Check("due on time", store.Due(now.AddMinutes(10)).Count == 1);
store.Snooze(once, now.AddMinutes(10), 5);
Check("snoozed", store.Due(now.AddMinutes(14)).Count == 0 && store.Due(now.AddMinutes(15)).Count == 1);
store.Snooze(once, now.AddMinutes(15), 5);
Check("snooze again", store.Due(now.AddMinutes(20)).Count == 1);
store.Complete(once, now.AddMinutes(20));
Check("once finishes", once.Next is null && store.Due(now.AddDays(9)).Count == 0);

var past = Make(now.AddHours(-2));
store.Put(past, now);
Check("past one-off rings now", store.Due(now).Contains(past));
store.Remove(past);

var daily = Make(new DateTime(2026, 12, 1, 9, 0, 0), RepeatKind.Daily);
store.Put(daily, now);
Check("daily starts tomorrow", daily.Next == new DateTime(2026, 12, 26, 9, 0, 0));
store.Complete(daily, now.AddDays(5));
Check("missed days skipped", daily.Next == new DateTime(2026, 12, 31, 9, 0, 0));

var m = Make(new DateTime(2027, 1, 31, 8, 0, 0), RepeatKind.Monthly);
var months = Recurrence.All(m).Take(3).ToList();
Check("31st clamps and recovers", months[1].Day == 28 && months[2].Day == 31);

var w = Make(new DateTime(2026, 12, 25, 10, 0, 0), RepeatKind.Weekly);
w.WeekDays = [DayOfWeek.Saturday, DayOfWeek.Monday];
w.Every = 2;
var days = Recurrence.All(w).Take(3).Select(d => d.Day).ToList();
Check("fortnightly weekdays: " + string.Join(",", days), days.SequenceEqual(new[] { 26, 4, 9 }));

var c = Make(now, RepeatKind.Daily);
c.EndCount = 3;
Check("end after count", Recurrence.All(c).Count() == 3);
c.EndCount = null; c.EndDate = now.Date.AddDays(1);
Check("end date", Recurrence.All(c).Count() == 2);

var early = Make(now.AddHours(1), RepeatKind.Daily);
early.EarlyMinutes = 15;
store.Put(early, now);
Check("early ring", early.RingAt == now.AddMinutes(45));
store.Complete(early, now.AddMinutes(45));
Check("early completion moves on a day", early.Next == now.AddHours(25));

Check("reload", new ReminderStore(dir).Items.Count == store.Items.Count);
File.WriteAllText(Path.Combine(dir, "reminders.json"), "{broken");
var bad = new ReminderStore(dir);
Check("damaged file kept", bad.Items.Count == 0 && File.Exists(Path.Combine(dir, "reminders.json.damaged")));

Check("shamsi date", Shamsi.Of(new DateTime(2026, 3, 21)) == (1405, 1, 1));
Check("shamsi long: " + Shamsi.Long(now), Shamsi.Long(now) == "4 Dey 1405");
var sy = Make(new DateTime(2026, 3, 21), RepeatKind.Yearly);
sy.Shamsi = true;
Check("shamsi yearly", Recurrence.All(sy).Take(6).All(d => Shamsi.Of(d) is { Month: 1, Day: 1 }));
File.WriteAllText(Path.Combine(dir, "holidays.json"), "[{\"calendar\":\"gregorian\",\"month\":12,\"day\":26,\"title\":\"Mine\",\"dayOff\":false}]");
Check("custom holiday", Shamsi.On(new DateTime(2026, 12, 26), Shamsi.Load(dir)).Any(h => h.Title == "Mine"));

bool Has(int y, int mo, int d, string title) => Events.On(new DateTime(y, mo, d), false, true).Any(e => e.Title == title);
Check("nowruz", Has(2026, 3, 21, "Nowruz (New Year)"));
Check("ashura 1405", Has(2026, 6, 25, "Ashura") && !Has(2026, 6, 26, "Ashura"));
Check("lunar anchor", Events.Lunar(new DateTime(2026, 3, 21)) is { Year: 1447, Month: 10, Day: 1 });
Check("eid fitr", Has(2026, 3, 21, "Eid al-Fitr"));
Check("christmas", Has(2026, 12, 25, "Christmas"));
Check("programmers day", Has(2026, 9, 13, "Programmers' Day"));
Check("black friday", Has(2026, 11, 27, "Black Friday"));
Check("international off", !Events.On(new DateTime(2026, 3, 8), false, false).Any(e => e.Title == "International Women's Day"));
Check("persian names", Events.On(new DateTime(2026, 3, 21), true, true).Any(e => e.Title.Contains("نوروز")));
Check("day off flag", Events.On(new DateTime(2027, 2, 11), false, true).Any(e => e.DayOff));
int offDays = Enumerable.Range(0, 365).Count(i => Events.On(new DateTime(2026, 3, 21).AddDays(i), false, true).Any(e => e.DayOff));
Check("about 26 days off in 1405: " + offDays, offDays is >= 23 and <= 29);
Check("outside lunar range is safe", Events.On(new DateTime(2035, 1, 1), false, true).Count > 0);

Check("16 sounds", Tones.Names.Count == 16);
Check("sounds are valid and audible", Tones.Names.All(n => { var w = Tones.Wav(n); return w.Length > 20000 && w.Skip(44).Any(b => b != 0) && BitConverter.ToInt32(w, 40) == w.Length - 44; }));
Check("sounds differ", Tones.Names.Select(n => Convert.ToBase64String(System.Security.Cryptography.SHA256.HashData(Tones.Wav(n)))).Distinct().Count() == 16);

Check("yt watch", VideoMath.YouTubeId("https://www.youtube.com/watch?v=abcdefghijk&t=3") == "abcdefghijk");
Check("yt short link", VideoMath.YouTubeId("https://youtu.be/abcdefghijk?si=x") == "abcdefghijk");
Check("yt lookalike host", VideoMath.YouTubeId("https://notyoutube.com/watch?v=abcdefghijk") is null);
Check("yt script", VideoMath.YouTubeId("https://youtu.be/\"><script>") is null);
Check("fit 16:9 in 2:1", VideoMath.Fit(1920, 1080, 128, 64) == (7, 0, 114, 64));

// ---- sync between two devices, against an in-memory cloud
var cloud = new MemoryCloud();
var pc = new ReminderStore(Path.Combine(dir, "pc"));
var phone = new ReminderStore(Path.Combine(dir, "phone"));
var pcClips = new SharedClips(Path.Combine(dir, "pc"));
var phoneClips = new SharedClips(Path.Combine(dir, "phone"));
SyncState pcState = new(), phoneState = new();
long clock = Wire.Ms(DateTime.Now);
Task<(int, int)> Pc() => SyncEngine.RunAsync(cloud, pcState, [new ReminderSource(pc), pcClips], "PC", ++clock);
Task<(int, int)> Phone() => SyncEngine.RunAsync(cloud, phoneState, [new ReminderSource(phone), phoneClips], "Phone", ++clock);

var shared = new Reminder { Title = "پرداخت", Start = DateTime.Today.AddHours(30), Repeat = RepeatKind.Weekly, WeekDays = [DayOfWeek.Monday], Device = "PC" };
pc.Put(shared, DateTime.Now);
await Pc(); await Phone();
var copy = phone.Items.Single();
Check("sync: arrives", copy.Title == "پرداخت" && copy.Next == shared.Next && copy.WeekDays.SequenceEqual(shared.WeekDays));
Check("sync: idle sends nothing", await Pc() == (0, 0) && await Phone() == (0, 0));
phone.Snooze(copy, DateTime.Now, 15);
await Phone(); await Pc();
Check("sync: snooze comes back", pc.Items.Single().SnoozedUntil is not null);
pc.Remove(pc.Items.Single());
await Pc(); await Phone();
Check("sync: delete travels", phone.Items.Count == 0 && await Phone() == (0, 0));
phoneClips.Send("from phone", "Phone", ++clock);
await Phone(); await Pc();
Check("sync: clipboard", pcClips.Items.Single().Text == "from phone" && pcClips.Items[0].Device == "Phone");
for (int i = 0; i < 5; i++) pc.Put(new Reminder { Title = "n" + i, Start = DateTime.Today.AddDays(2) }, DateTime.Now);
await Pc(); await Phone();
var emptied = new ReminderStore(Path.Combine(dir, "lost"));
await SyncEngine.RunAsync(cloud, pcState, [new ReminderSource(emptied), pcClips], "PC", ++clock);
Check("sync: unreadable store is refilled, not wiped", emptied.Items.Count == 5);
await Phone();
Check("sync: others keep their data", phone.Items.Count == 5);

var pcPlaces = new Dictionary<string, PlaceData>();
var phonePlaces = new Dictionary<string, PlaceData>();
PlaceSource Cities(Dictionary<string, PlaceData> d) => new(() => d.Values.ToList(), p => d[p.Id] = p, id => d.Remove(id));
Task<(int, int)> PcP() => SyncEngine.RunAsync(cloud, pcState, [new ReminderSource(emptied), pcClips, Cities(pcPlaces)], "PC", ++clock);
Task<(int, int)> PhoneP() => SyncEngine.RunAsync(cloud, phoneState, [new ReminderSource(phone), phoneClips, Cities(phonePlaces)], "Phone", ++clock);
var tokyo = new PlaceData("clock", "Tokyo", "Asia/Tokyo", 0, 0, "");
pcPlaces[tokyo.Id] = tokyo;
await PcP(); await PhoneP();
Check("sync: clock place reaches the phone", phonePlaces.Values.Single() == tokyo);
Check("sync: places idle", await PcP() == (0, 0) && await PhoneP() == (0, 0));
phonePlaces.Clear();
await PhoneP(); await PcP();
Check("sync: removed place goes everywhere", pcPlaces.Count == 0);
pcPlaces[tokyo.Id] = tokyo;
await PcP(); await PhoneP();
Check("sync: a place can be added again", phonePlaces.Count == 1);

Console.WriteLine($"{total - failed}/{total} passed");
return failed == 0 ? 0 : 1;

sealed class MemoryCloud : ICloud
{
    readonly Dictionary<string, SyncItem> _items = [];
    long _stamp = 1_000_000;
    public Task<List<SyncItem>> PullAsync(long since) => Task.FromResult(_items.Values.Where(i => i.Stamp >= since).OrderBy(i => i.Stamp).ToList());
    public Task PushAsync(IReadOnlyList<SyncItem> items)
    {
        foreach (var i in items) _items[i.Key] = i with { Stamp = _stamp += 10 };
        return Task.CompletedTask;
    }
}
