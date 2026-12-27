using System.Windows;
using System.Windows.Controls;
using System.Windows.Controls.Primitives;
using System.Windows.Input;
using System.Windows.Media;
using EasyNotch.Core;
using EasyNotch.Services;

namespace EasyNotch.Pages;

/// <summary>Gregorian month with the Shamsi day beside each date, holidays and reminders.</summary>
public sealed class CalendarPage : UserControl, IPage
{
    static readonly System.Globalization.CultureInfo En = System.Globalization.CultureInfo.GetCultureInfo("en-GB");

    readonly PageContext _ctx;
    readonly UniformGrid _grid = new() { Columns = 7 };
    readonly TextBlock _title = new() { FontSize = 12, FontWeight = FontWeights.Bold, VerticalAlignment = VerticalAlignment.Center, TextAlignment = TextAlignment.Center };
    readonly StackPanel _side = new();
    DateTime _month = DateTime.Today, _selected = DateTime.Today;
    List<Holiday> _holidays = [];

    public CalendarPage(PageContext ctx)
    {
        _ctx = ctx;
        var header = new DockPanel { Height = 22 };
        var prev = Nav("‹", () => _month = _month.AddMonths(-1));
        var next = Nav("›", () => _month = _month.AddMonths(1));
        var today = Nav("•", () => _month = _selected = DateTime.Today);
        DockPanel.SetDock(prev, Dock.Left);
        DockPanel.SetDock(next, Dock.Right);
        DockPanel.SetDock(today, Dock.Right);
        header.Children.Add(prev);
        header.Children.Add(next);
        header.Children.Add(today);
        header.Children.Add(_title);
        DockPanel.SetDock(header, Dock.Top);

        var left = new DockPanel { Width = 280 };
        left.Children.Add(header);
        left.Children.Add(_grid);
        DockPanel.SetDock(left, Dock.Left);

        var root = new DockPanel();
        root.Children.Add(left);
        root.Children.Add(new ScrollViewer { VerticalScrollBarVisibility = ScrollBarVisibility.Auto, Margin = new Thickness(12, 0, 0, 0), Content = _side });
        Content = root;
        _ctx.Reminders.Changed += () => { if (IsVisible) Build(); };
    }

    static readonly string[] LunarMonths =
        ["Muharram", "Safar", "Rabi I", "Rabi II", "Jumada I", "Jumada II", "Rajab", "Shaban", "Ramadan", "Shawwal", "Dhu al-Qadah", "Dhu al-Hijjah"];

    List<CalendarEvent> EventsOn(DateTime day)
    {
        var list = Events.On(day, _ctx.Settings.PersianEventNames, _ctx.Settings.InternationalDays);
        list.AddRange(Shamsi.On(day, _holidays).Select(h => new CalendarEvent(h.Title, h.DayOff, false)));
        return list;
    }

    Button Nav(string text, Action act)
    {
        var b = new Button { Content = text, Padding = new Thickness(8, 0, 8, 2) };
        b.SetResourceReference(StyleProperty, "TextBtn");
        b.Click += (_, _) => { act(); Build(); };
        return b;
    }

    public void OnShown()
    {
        _holidays = Shamsi.Load(Settings.Dir);
        Build();
    }

    public void OnTick() { }

    void Build()
    {
        var first = new DateTime(_month.Year, _month.Month, 1);
        var last = first.AddMonths(1).AddDays(-1);
        var (a, b) = (Shamsi.Of(first), Shamsi.Of(last));
        _title.Text = $"{first.ToString("MMMM yyyy", En)}  ·  {Shamsi.Months[a.Month - 1]} – {Shamsi.Months[b.Month - 1]} {b.Year}";
        _title.FontSize = 11;

        _grid.Children.Clear();
        _grid.Rows = 7;
        foreach (var d in new[] { "Sa", "Su", "Mo", "Tu", "We", "Th", "Fr" })
        {
            var t = new TextBlock { Text = d, FontSize = 10, TextAlignment = TextAlignment.Center };
            t.SetResourceReference(TextBlock.ForegroundProperty, "Faint");
            _grid.Children.Add(t);
        }
        var start = first.AddDays(-(((int)first.DayOfWeek + 1) % 7)); // weeks start on Saturday
        for (int i = 0; i < 42; i++) _grid.Children.Add(Cell(start.AddDays(i)));
        BuildSide();
    }

    Border Cell(DateTime day)
    {
        var events = EventsOn(day);
        bool off = day.DayOfWeek == DayOfWeek.Friday || events.Any(e => e.DayOff);
        bool has = _ctx.Reminders.Items.Any(r => Recurrence.FallsOn(r, day));
        var text = new TextBlock { TextAlignment = TextAlignment.Center, VerticalAlignment = VerticalAlignment.Center };
        text.Inlines.Add(new System.Windows.Documents.Run(day.Day.ToString()) { FontSize = 12, FontWeight = has ? FontWeights.Bold : FontWeights.Normal });
        text.Inlines.Add(new System.Windows.Documents.Run(" " + Shamsi.Of(day).Day) { FontSize = 8 });
        if (off) text.Foreground = new SolidColorBrush(Color.FromRgb(0xF8, 0x71, 0x71));
        if (has) text.TextDecorations = TextDecorations.Underline;
        var cell = new Border
        {
            CornerRadius = new CornerRadius(5), Child = text, Cursor = Cursors.Hand, Background = Brushes.Transparent,
            Opacity = day.Month == _month.Month ? 1 : 0.35,
            ToolTip = events.Count == 0 ? null : string.Join("\n", events.Select(e => e.Title)),
            BorderThickness = new Thickness(day == DateTime.Today ? 1 : 0),
        };
        cell.SetResourceReference(Border.BorderBrushProperty, "Accent");
        if (day == _selected) cell.SetResourceReference(Border.BackgroundProperty, "Press");
        cell.MouseLeftButtonUp += (_, _) => { _selected = day; Build(); };
        return cell;
    }

    void BuildSide()
    {
        _side.Children.Clear();
        Line(_selected.ToString("dddd d MMM", En), 13, true, "Fg");
        Line(Shamsi.Long(_selected), 12, false, "Accent");
        if (Events.Lunar(_selected) is { } l) Line($"{l.Day} {LunarMonths[l.Month - 1]} {l.Year}", 11, false, "Sub");
        foreach (var e in EventsOn(_selected)) Line(e.DayOff ? "★ " + e.Title : e.Title, 12, e.DayOff, e.DayOff ? "Focus" : "Fg");
        foreach (var r in _ctx.Reminders.Items.Where(r => Recurrence.FallsOn(r, _selected))) Line($"⚑ {Fmt.Clock(r.Start)} {r.Title}", 12, false, "Fg");
        var add = new Button { Content = "+ Add here", FontSize = 12, Padding = new Thickness(10, 3, 10, 3), HorizontalAlignment = HorizontalAlignment.Left, Margin = new Thickness(0, 6, 0, 0) };
        add.SetResourceReference(StyleProperty, "PillBtn");
        add.Click += (_, _) => _ctx.EditReminder(null, _selected);
        _side.Children.Add(add);
    }

    void Line(string text, double size, bool bold, string brush)
    {
        var t = new TextBlock { Text = text, FontSize = size, FontWeight = bold ? FontWeights.Bold : FontWeights.Normal, TextWrapping = TextWrapping.Wrap };
        t.SetResourceReference(TextBlock.ForegroundProperty, brush);
        _side.Children.Add(t);
    }
}
