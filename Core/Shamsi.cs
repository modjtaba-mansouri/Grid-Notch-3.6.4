using System.Globalization;
using System.IO;
using System.Text.Json;

namespace EasyNotch.Core;

public sealed class Holiday
{
    /// <summary>"shamsi" or "gregorian".</summary>
    public string Calendar { get; set; } = "shamsi";
    public int Month { get; set; }
    public int Day { get; set; }
    /// <summary>Set for a date that applies to one year only (moving religious holidays).</summary>
    public int? Year { get; set; }
    public string Title { get; set; } = "";
    public bool DayOff { get; set; } = true;
}

public static class Shamsi
{
    static readonly PersianCalendar P = new();

    public static readonly string[] Months =
        ["Farvardin", "Ordibehesht", "Khordad", "Tir", "Mordad", "Shahrivar", "Mehr", "Aban", "Azar", "Dey", "Bahman", "Esfand"];

    public static (int Year, int Month, int Day) Of(DateTime d) => (P.GetYear(d), P.GetMonth(d), P.GetDayOfMonth(d));

    public static DateTime ToDate(int y, int m, int d) => P.ToDateTime(y, m, d, 0, 0, 0, 0);

    public static string Long(DateTime d)
    {
        var (y, m, day) = Of(d);
        return $"{day} {Months[m - 1]} {y}";
    }

    public static int MonthLength(int year, int month) => P.GetDaysInMonth(year, month);

    public static List<Holiday> Load(string folder)
    {
        var all = new List<Holiday>(); // the user's own additions
        try
        {
            var file = Path.Combine(folder, "holidays.json");
            if (File.Exists(file))
                all.AddRange(JsonSerializer.Deserialize<List<Holiday>>(File.ReadAllText(file),
                    new JsonSerializerOptions { PropertyNameCaseInsensitive = true }) ?? []);
        }
        catch { /* a typo in the file must not break the calendar */ }
        return all;
    }

    public static IEnumerable<Holiday> On(DateTime date, IEnumerable<Holiday> all)
    {
        var s = Of(date);
        return all.Where(h =>
        {
            var (y, m, d) = h.Calendar.Equals("gregorian", StringComparison.OrdinalIgnoreCase)
                ? (date.Year, date.Month, date.Day) : s;
            return h.Month == m && h.Day == d && (h.Year is null || h.Year == y);
        });
    }
}
