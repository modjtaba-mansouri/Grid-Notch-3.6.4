using System.Globalization;

namespace EasyNotch.Core;

public sealed record CalendarEvent(string Title, bool DayOff, bool International);

/// <summary>Iranian and international days, on the Shamsi, lunar Hijri and Gregorian calendars.</summary>
public static partial class Events
{
    // Iran's lunar months, as observed there (it can differ by a day from other countries).
    // Month starts for 1446 and 1447 match the CC0 data at github.com/roozbehp/qamari;
    // 1448 is the current official calendar; 1449 is a forecast and may move by a day.
    static readonly DateTime LunarStart = new(2024, 7, 7); // 1 Muharram 1446
    static readonly string[] LunarYears = // 1 = 30 days, 0 = 29
        ["111011010001", "011011101000", "101011101010", "100101011100"];
    const int FirstLunarYear = 1446;

    public static (int Year, int Month, int Day, int MonthLength)? Lunar(DateTime date)
    {
        int left = (date.Date - LunarStart).Days;
        if (left < 0) return null;
        for (int y = 0; y < LunarYears.Length; y++)
            for (int m = 0; m < 12; m++)
            {
                int length = LunarYears[y][m] == '1' ? 30 : 29;
                if (left < length) return (FirstLunarYear + y, m + 1, left + 1, length);
                left -= length;
            }
        return null;
    }

    sealed record Row(char Calendar, int Month, int Day, char Rule, int? Weekday, int? Nth, int Offset, int? Year, bool DayOff, char Kind, string En, string Fa);

    static readonly Row[] Rows = Data.Split('\n', StringSplitOptions.RemoveEmptyEntries | StringSplitOptions.TrimEntries)
        .Select(line =>
        {
            var p = line.Split('|');
            static int? N(string s) => s.Length == 0 ? null : int.Parse(s, CultureInfo.InvariantCulture);
            return new Row(p[0][0], N(p[1]) ?? 0, N(p[2]) ?? 0, p[3][0], N(p[4]), N(p[5]), N(p[6]) ?? 0, N(p[7]), p[8] == "1", p[9][0], p[10], p[11]);
        }).ToArray();

    public static List<CalendarEvent> On(DateTime date, bool persian, bool international)
    {
        var found = new List<CalendarEvent>();
        foreach (var r in Rows)
        {
            if (r.Kind == 'W' && !international) continue;
            if (!Matches(r, date)) continue;
            found.Add(new CalendarEvent(persian || r.En.Length == 0 ? r.Fa : r.En, r.DayOff, r.Calendar == 'G'));
        }
        return found.OrderByDescending(e => e.DayOff).ToList();
    }

    static bool Matches(Row r, DateTime date)
    {
        // "The day before the last Wednesday" style rules: test the shifted day.
        if (r.Offset != 0) return Matches(r with { Offset = 0 }, date.AddDays(-r.Offset));

        int year, month, day, length;
        if (r.Calendar == 'P') { var s = Shamsi.Of(date); (year, month, day) = s; length = Shamsi.MonthLength(s.Year, s.Month); }
        else if (r.Calendar == 'G') { (year, month, day) = (date.Year, date.Month, date.Day); length = DateTime.DaysInMonth(year, month); }
        else if (Lunar(date) is { } l) (year, month, day, length) = l;
        else return false;

        if (r.Rule == 'D') return date.DayOfYear == r.Nth; // nth day of the year
        if (r.Month != month || (r.Year is int y && y != year)) return false;
        bool weekday = r.Weekday is int w && date.DayOfWeek == (DayOfWeek)((w + 6) % 7); // 1 = Sunday
        return r.Rule switch
        {
            'E' => day == length,
            'N' => weekday && (day - 1) / 7 + 1 == r.Nth,
            'L' => weekday && day + 7 > length,
            _ => r.Day == day,
        };
    }
}
