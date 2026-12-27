using EasyNotch.Services;

namespace EasyNotch.Pages;

/// <summary>Everything a page needs from the app.</summary>
public sealed class PageContext
{
    public required Settings Settings { get; init; }
    public required MediaService Media { get; init; }
    public required FocusTimer Focus { get; init; }
    public required ClipboardHistory Clips { get; init; }
    public required NotificationService Notifications { get; init; }
    public required NotesStore Notes { get; init; }
    public required WeatherService Weather { get; init; }
    public required EasyNotch.Core.ReminderStore Reminders { get; init; }
    public required VideoHost Video { get; init; }
    public required SyncService Sync { get; init; }
    /// <summary>Open the reminder editor in the notch: an existing reminder, or a new one on a day.</summary>
    public required Action<EasyNotch.Core.Reminder?, DateTime?> EditReminder { get; init; }
    /// <summary>The current page wants a different notch height.</summary>
    public required Action Resize { get; init; }
    /// <summary>Keep the notch open, e.g. while a file dialog is showing.</summary>
    public required Action<bool> HoldOpen { get; init; }
    /// <summary>Switch the notch to another page by id ("settings", "clock", …).</summary>
    public required Action<string> GoTo { get; init; }
}

public interface IPage
{
    /// <summary>Called each time the page comes into view.</summary>
    void OnShown();
    /// <summary>Called once a second while the page is visible.</summary>
    void OnTick();
}

public static class Fmt
{
    /// <summary>The 12/24 hour choice from Settings.</summary>
    public static bool Use24 { get; set; } = true;
    static readonly System.Globalization.CultureInfo En = System.Globalization.CultureInfo.InvariantCulture;

    public static string Clock(DateTime t) => t.ToString(Use24 ? "HH:mm" : "h:mm tt", En);
    public static string Hour(DateTime t) => Use24 ? t.ToString("HH", En) + ":00" : t.ToString("h tt", En).ToLowerInvariant();

    public static string Time(TimeSpan t) => t.TotalHours >= 1 ? t.ToString(@"h\:mm\:ss") : t.ToString(@"m\:ss");

    /// <summary>The city people think of for common zones (Windows lists them alphabetically).</summary>
    static readonly Dictionary<string, string> KnownCities = new()
    {
        ["GMT Standard Time"] = "London",
        ["Greenwich Standard Time"] = "Reykjavik",
        ["W. Europe Standard Time"] = "Berlin",
        ["Romance Standard Time"] = "Paris",
        ["Central Europe Standard Time"] = "Prague",
        ["Eastern Standard Time"] = "New York",
        ["Central Standard Time"] = "Chicago",
        ["Mountain Standard Time"] = "Denver",
        ["Pacific Standard Time"] = "Los Angeles",
        ["Tokyo Standard Time"] = "Tokyo",
        ["Korea Standard Time"] = "Seoul",
        ["China Standard Time"] = "Beijing",
        ["Singapore Standard Time"] = "Singapore",
        ["India Standard Time"] = "Mumbai",
        ["Arabian Standard Time"] = "Dubai",
        ["AUS Eastern Standard Time"] = "Sydney",
        ["E. Australia Standard Time"] = "Brisbane",
        ["W. Australia Standard Time"] = "Perth",
        ["New Zealand Standard Time"] = "Auckland",
        ["Taipei Standard Time"] = "Taipei",
        ["SE Asia Standard Time"] = "Bangkok",
        ["Russian Standard Time"] = "Moscow",
        ["E. South America Standard Time"] = "São Paulo",
    };

    /// <summary>"(UTC+09:00) Osaka, Sapporo, Tokyo" → "Tokyo" (known zones) or the first city listed.</summary>
    public static string City(TimeZoneInfo z)
    {
        if (KnownCities.TryGetValue(z.Id, out var known)) return known;
        string n = z.DisplayName;
        int close = n.IndexOf(") ", StringComparison.Ordinal);
        if (n.StartsWith("(UTC") && close > 0) n = n[(close + 2)..];
        int comma = n.IndexOf(',');
        return (comma > 0 ? n[..comma] : n).Trim();
    }

    public static string Offset(TimeZoneInfo z, DateTime utc)
    {
        var o = z.GetUtcOffset(utc);
        if (o == TimeSpan.Zero) return "UTC";
        return $"UTC{(o < TimeSpan.Zero ? "−" : "+")}{Math.Abs(o.Hours)}{(o.Minutes != 0 ? $":{Math.Abs(o.Minutes):00}" : "")}";
    }
}
