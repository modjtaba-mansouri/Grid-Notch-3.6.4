using System.Globalization;
using System.IO;
using System.Text.Json;

namespace EasyNotch.Core;

public enum Priority { Low, Normal, High, Urgent }
public enum RepeatKind { Once, Hourly, Daily, Weekly, Monthly, Yearly }
public enum AlarmMode { Both, Sound, Blink }

public sealed class Reminder
{
    public string Id { get; set; } = Guid.NewGuid().ToString("N");
    public string Title { get; set; } = "";
    public string Details { get; set; } = "";
    public string Color { get; set; } = "#38BDF8";
    public Priority Priority { get; set; } = Priority.Normal;
    /// <summary>First occurrence, local time. Repeats are counted from here.</summary>
    public DateTime Start { get; set; }
    public RepeatKind Repeat { get; set; }
    /// <summary>Every N hours, days, weeks, months or years.</summary>
    public int Every { get; set; } = 1;
    public List<DayOfWeek> WeekDays { get; set; } = [];
    /// <summary>Count months and years in the Shamsi calendar.</summary>
    public bool Shamsi { get; set; }
    public DateTime? EndDate { get; set; }
    public int? EndCount { get; set; }
    public AlarmMode Mode { get; set; } = AlarmMode.Both;
    public int SnoozeMinutes { get; set; } = 10;
    public int EarlyMinutes { get; set; }
    /// <summary>Ring again after this many minutes if nobody answers; 0 = don't.</summary>
    public int NagMinutes { get; set; } = 5;
    /// <summary>Built-in sound name (see Tones).</summary>
    public string Sound { get; set; } = Tones.Default;
    /// <summary>The user's own sound file; empty = use the built-in one.</summary>
    public string SoundFile { get; set; } = "";
    /// <summary>The occurrence waiting to be answered; null once finished.</summary>
    public DateTime? Next { get; set; }
    public DateTime? SnoozedUntil { get; set; }
    public string Device { get; set; } = Environment.MachineName;
    public DateTime Updated { get; set; } = DateTime.Now;

    public DateTime? RingAt => Next is null ? null : SnoozedUntil ?? Next.Value.AddMinutes(-EarlyMinutes);
}

public static class Recurrence
{
    static readonly PersianCalendar Persian = new();

    /// <summary>All occurrences in order, honouring the end date and count.</summary>
    public static IEnumerable<DateTime> All(Reminder r)
    {
        int count = 0;
        foreach (var t in Raw(r))
        {
            if (r.EndCount is int max && count >= max) yield break;
            if (r.EndDate is DateTime end && t.Date > end.Date) yield break;
            count++;
            yield return t;
        }
    }

    static IEnumerable<DateTime> Raw(Reminder r)
    {
        var start = r.Start;
        int every = Math.Max(1, r.Every);
        if (r.Repeat == RepeatKind.Once) { yield return start; yield break; }

        if (r.Repeat == RepeatKind.Weekly && r.WeekDays.Count > 0)
        {
            var monday = start.Date.AddDays(-(((int)start.DayOfWeek + 6) % 7));
            for (int week = 0; week < 6000; week += every)
                for (int d = 0; d < 7; d++)
                {
                    var day = monday.AddDays(week * 7 + d);
                    var t = day + start.TimeOfDay;
                    if (t >= start && r.WeekDays.Contains(day.DayOfWeek)) yield return t;
                }
            yield break;
        }

        // Each one is computed from the start, so "31st of the month" survives short months.
        for (int k = 0; k < 200_000; k++)
        {
            DateTime t;
            try
            {
                int n = checked(k * every);
                t = r.Repeat switch
                {
                    RepeatKind.Hourly => start.AddHours(n),
                    RepeatKind.Daily => start.AddDays(n),
                    RepeatKind.Weekly => start.AddDays(7.0 * n),
                    RepeatKind.Monthly => r.Shamsi ? Persian.AddMonths(start, n) : start.AddMonths(n),
                    _ => r.Shamsi ? Persian.AddYears(start, n) : start.AddYears(n),
                };
            }
            catch (Exception e) when (e is ArgumentException or OverflowException) { yield break; }
            yield return t;
        }
    }

    public static DateTime? After(Reminder r, DateTime after)
    {
        foreach (var t in All(r)) if (t > after) return t;
        return null;
    }

    /// <summary>Whether an occurrence falls on the given day (used by the calendar page).</summary>
    public static bool FallsOn(Reminder r, DateTime day)
    {
        foreach (var t in All(r))
        {
            if (t.Date == day.Date) return true;
            if (t.Date > day.Date) return false;
        }
        return false;
    }
}

/// <summary>Reminders kept in reminders.json, saved on every change.</summary>
public sealed class ReminderStore
{
    readonly string _file;
    public List<Reminder> Items { get; private set; } = [];
    public event Action? Changed;

    public ReminderStore(string folder)
    {
        _file = Path.Combine(folder, "reminders.json");
        if (!File.Exists(_file)) return;
        try { Items = JsonSerializer.Deserialize<List<Reminder>>(File.ReadAllText(_file)) ?? []; }
        catch
        {
            // Keep the unreadable file rather than overwriting it on the next save.
            try { File.Copy(_file, _file + ".damaged", true); } catch { }
        }
    }

    /// <summary>Adds or replaces a reminder and schedules it from "now".</summary>
    public void Put(Reminder r, DateTime now)
    {
        r.Updated = now;
        r.SnoozedUntil = null;
        // A one-time reminder set in the past rings right away; repeats start at the next time.
        r.Next = r.Repeat == RepeatKind.Once ? r.Start : Recurrence.After(r, now.AddMinutes(-1));
        int i = Items.FindIndex(x => x.Id == r.Id);
        if (i < 0) Items.Add(r); else Items[i] = r;
        Save();
    }

    public void Remove(Reminder r) { Items.RemoveAll(x => x.Id == r.Id); Save(); }

    public void Snooze(Reminder r, DateTime now, int minutes)
    {
        r.SnoozedUntil = now.AddMinutes(Math.Max(1, minutes));
        r.Updated = now;
        Save();
    }

    /// <summary>"Done": move on to the next occurrence, skipping any that were missed.</summary>
    public void Complete(Reminder r, DateTime now)
    {
        if (r.Next is DateTime current)
            r.Next = Recurrence.After(r, current > now ? current : now);
        r.SnoozedUntil = null;
        r.Updated = now;
        Save();
    }

    public List<Reminder> Due(DateTime now) =>
        Items.Where(r => r.RingAt is DateTime t && t <= now)
             .OrderByDescending(r => r.Priority).ThenBy(r => r.Next).ToList();

    public void Save()
    {
        try
        {
            Directory.CreateDirectory(Path.GetDirectoryName(_file)!);
            File.WriteAllText(_file + ".tmp", JsonSerializer.Serialize(Items));
            File.Move(_file + ".tmp", _file, true);
        }
        catch { /* never crash over a failed save */ }
        Changed?.Invoke();
    }
}
