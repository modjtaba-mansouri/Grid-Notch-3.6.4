using System.Windows;
using System.Windows.Controls;
using System.Windows.Input;
using System.Windows.Media;
using EasyNotch.Core;
using EasyNotch.Services;

namespace EasyNotch.Pages;

/// <summary>The reminder list, and the editor that opens in the same place with a taller notch.</summary>
public sealed class RemindersPage : UserControl, IPage
{
    static readonly System.Globalization.CultureInfo En = System.Globalization.CultureInfo.GetCultureInfo("en-GB");

    readonly PageContext _ctx;
    readonly AlarmSound _preview = new();
    Draft? _draft;

    /// <summary>A copy being edited; nothing changes until Save.</summary>
    sealed class Draft
    {
        public required Reminder R;
        public bool IsNew;
        public int EndMode; // 0 never, 1 on a date, 2 after a count
        public DateTime EndDate;
        public int EndCount;
        public string Error = "";
        public bool ConfirmedPast;
    }

    public bool Editing => _draft is not null;

    public RemindersPage(PageContext ctx)
    {
        _ctx = ctx;
        _ctx.Reminders.Changed += () => { if (IsVisible && _draft is null) BuildList(); };
        IsVisibleChanged += (_, _) => { if (!IsVisible) _preview.Stop(); };
    }

    public void OnShown()
    {
        if (_draft is null) BuildList();
    }

    public void OnTick() { }

    /// <summary>Esc leaves the editor before it closes the notch.</summary>
    public bool HandleEscape()
    {
        if (_draft is null) return false;
        CloseEditor();
        return true;
    }

    // ------------------------------------------------------------ list

    void BuildList()
    {
        var root = new DockPanel();
        var top = new DockPanel { Margin = new Thickness(0, 0, 0, 8) };
        var add = Pill("+ New reminder", () => Edit(null, null));
        DockPanel.SetDock(add, Dock.Right);
        top.Children.Add(add);
        top.Children.Add(Text($"{DateTime.Now.ToString("ddd d MMM", En)}  ·  {Shamsi.Long(DateTime.Now)}", 12, "Sub"));
        DockPanel.SetDock(top, Dock.Top);
        root.Children.Add(top);

        var list = new StackPanel();
        var items = _ctx.Reminders.Items.OrderBy(r => r.Next is null).ThenBy(r => r.RingAt).ThenByDescending(r => r.Priority).ToList();
        if (items.Count == 0) list.Children.Add(Text("No reminders yet.", 13, "Fg"));
        foreach (var r in items) list.Children.Add(Row(r));
        root.Children.Add(new ScrollViewer { VerticalScrollBarVisibility = ScrollBarVisibility.Auto, Content = list });
        Content = root;
    }

    Button Row(Reminder r)
    {
        var panel = new DockPanel();
        panel.Children.Add(new Border { Width = 4, CornerRadius = new CornerRadius(2), Margin = new Thickness(0, 0, 10, 0), Background = Palette.Brush(r.Color) });
        string when = r.Next is not { } next ? "Done"
            : r.SnoozedUntil is { } s ? $"Snoozed to {Fmt.Clock(s)}"
            : $"{next.ToString("ddd d MMM", En)}, {Fmt.Clock(next)}";
        if (r.Repeat != RepeatKind.Once) when += $" · {r.Repeat}";
        var right = Text(when, 12, "Sub");
        right.Margin = new Thickness(8, 0, 0, 0);
        DockPanel.SetDock(right, Dock.Right);
        panel.Children.Add(right);
        string mark = r.Priority switch { Priority.Urgent => "‼ ", Priority.High => "! ", Priority.Low => "↓ ", _ => "" };
        panel.Children.Add(Text(mark + r.Title, 13, "Fg"));

        var b = new Button { Content = panel, Margin = new Thickness(0, 0, 0, 4), Padding = new Thickness(8, 7, 10, 7), Opacity = r.Next is null ? 0.5 : 1 };
        b.SetResourceReference(StyleProperty, "Card");
        b.Click += (_, _) => Edit(r, null);
        var menu = new ContextMenu();
        var del = new MenuItem { Header = "Delete" };
        del.Click += (_, _) => _ctx.Reminders.Remove(r);
        menu.Items.Add(del);
        b.ContextMenu = menu;
        return b;
    }

    // ------------------------------------------------------------ editor

    public void Edit(Reminder? existing, DateTime? day)
    {
        var soon = DateTime.Now.AddHours(1);
        var copy = existing is null
            ? new Reminder { Start = (day?.Date ?? soon.Date).AddHours(day is null ? soon.Hour : 9), Color = "#38BDF8" }
            : System.Text.Json.JsonSerializer.Deserialize<Reminder>(System.Text.Json.JsonSerializer.Serialize(existing))!;
        _draft = new Draft
        {
            R = copy, IsNew = existing is null,
            EndMode = copy.EndDate is not null ? 1 : copy.EndCount is not null ? 2 : 0,
            EndDate = copy.EndDate ?? copy.Start.Date.AddMonths(1),
            EndCount = copy.EndCount ?? 10,
        };
        BuildEditor(0);
        _ctx.Resize();
    }

    void CloseEditor()
    {
        _preview.Stop();
        _draft = null;
        BuildList();
        _ctx.Resize();
    }

    /// <summary>Rebuilds the form (some choices show or hide rows), keeping the scroll position.</summary>
    void BuildEditor(double scroll)
    {
        var d = _draft!;
        var r = d.R;
        var form = new StackPanel { Margin = new Thickness(0, 0, 8, 0) };
        var scroller = new ScrollViewer { VerticalScrollBarVisibility = ScrollBarVisibility.Auto, Content = form };
        void Again() => BuildEditor(scroller.VerticalOffset);

        void Field(string label, params UIElement[] items)
        {
            var row = new DockPanel { Margin = new Thickness(0, 0, 0, 7) };
            var l = Text(label, 12, "Sub");
            l.Width = 74;
            l.VerticalAlignment = VerticalAlignment.Top;
            l.Margin = new Thickness(0, 4, 0, 0);
            row.Children.Add(l);
            var line = new WrapPanel();
            foreach (var i in items) line.Children.Add(i);
            row.Children.Add(line);
            form.Children.Add(row);
        }

        var title = new TextBox { Style = (Style)FindResource("Field"), Tag = "What should I remind you about?", Text = r.Title, FontSize = 14, Padding = new Thickness(10, 6, 10, 6), Margin = new Thickness(0, 0, 0, 6) };
        title.TextChanged += (_, _) => r.Title = title.Text;
        form.Children.Add(title);
        var details = new TextBox { Style = (Style)FindResource("Field"), Tag = "Details (optional)", Text = r.Details, FontSize = 12, Padding = new Thickness(10, 4, 10, 4), Margin = new Thickness(0, 0, 0, 8) };
        details.TextChanged += (_, _) => r.Details = details.Text;
        form.Children.Add(details);

        // Date and time
        void SetStart(DateTime t) { r.Start = t; d.ConfirmedPast = false; Again(); }
        var date = r.Start;
        Field("Date",
            Stepper(date.ToString("dd", En), () => SetStart(r.Start.AddDays(-1)), () => SetStart(r.Start.AddDays(1))),
            Stepper(date.ToString("MMM", En), () => SetStart(r.Start.AddMonths(-1)), () => SetStart(r.Start.AddMonths(1))),
            Stepper(date.ToString("yyyy", En), () => SetStart(r.Start.AddYears(-1)), () => SetStart(r.Start.AddYears(1))),
            Text($"  {date.ToString("ddd", En)} · {Shamsi.Long(date)}", 12, "Accent"));
        Field("", Chip("Today", false, () => SetStart(DateTime.Today + r.Start.TimeOfDay)),
            Chip("Tomorrow", false, () => SetStart(DateTime.Today.AddDays(1) + r.Start.TimeOfDay)),
            Chip("Next week", false, () => SetStart(DateTime.Today.AddDays(7) + r.Start.TimeOfDay)));

        DateTime OnSameDay(int minutes) => r.Start.Date.AddMinutes((minutes % 1440 + 1440) % 1440);
        int clock = r.Start.Hour * 60 + r.Start.Minute;
        var time = new List<UIElement>
        {
            Stepper(Fmt.Use24 ? r.Start.ToString("HH") : r.Start.ToString("%h"), () => SetStart(OnSameDay(clock - 60)), () => SetStart(OnSameDay(clock + 60))),
            Stepper(r.Start.ToString("mm"), () => SetStart(OnSameDay(clock - 1)), () => SetStart(OnSameDay(clock + 1))),
        };
        if (!Fmt.Use24) time.Add(Chip(r.Start.Hour < 12 ? "AM" : "PM", true, () => SetStart(OnSameDay(clock + 720))));
        foreach (int m in new[] { 0, 15, 30, 45 }) time.Add(Chip($":{m:00}", r.Start.Minute == m, () => SetStart(r.Start.Date.AddHours(r.Start.Hour).AddMinutes(m))));
        Field("Time", time.ToArray());

        var colors = Palette.Dots(r.Color, false, c => { r.Color = c; Again(); });
        Field("Colour", colors);
        Field("Priority", Enum.GetValues<Priority>().Select(p => (UIElement)Chip(p.ToString(), r.Priority == p, () => { r.Priority = p; Again(); })).ToArray());

        // Alarm
        Field("Alarm", new[] { (AlarmMode.Both, "Sound + blink"), (AlarmMode.Sound, "Sound only"), (AlarmMode.Blink, "Blink, no sound") }
            .Select(m => (UIElement)Chip(m.Item2, r.Mode == m.Item1, () => { r.Mode = m.Item1; _preview.Stop(); Again(); })).ToArray());
        if (r.Mode != AlarmMode.Blink)
        {
            bool own = r.SoundFile.Length > 0;
            var sounds = Tones.Names.Select(n => (UIElement)Chip(n, !own && r.Sound == n, () =>
            {
                r.Sound = n;
                r.SoundFile = "";
                _preview.Play(n, "", loop: false);
                Again();
            })).ToList();
            sounds.Add(Chip(own ? "♪ " + System.IO.Path.GetFileName(r.SoundFile) : "My own file…", own, () => ChooseSound(Again)));
            sounds.Add(Chip("■ Stop", false, _preview.Stop));
            Field("Sound", sounds.ToArray());
        }

        // Repeat
        Field("Repeat", Enum.GetValues<RepeatKind>().Select(k => (UIElement)Chip(k.ToString(), r.Repeat == k, () => { r.Repeat = k; Again(); })).ToArray());
        if (r.Repeat != RepeatKind.Once)
        {
            string unit = r.Repeat switch { RepeatKind.Hourly => "hour(s)", RepeatKind.Daily => "day(s)", RepeatKind.Weekly => "week(s)", RepeatKind.Monthly => "month(s)", _ => "year(s)" };
            Field("Every", Number(r.Every, 1, 999, 1, v => r.Every = v, Again), Text("  " + unit, 12, "Fg"));
            if (r.Repeat == RepeatKind.Weekly)
                Field("On", new[] { DayOfWeek.Saturday, DayOfWeek.Sunday, DayOfWeek.Monday, DayOfWeek.Tuesday, DayOfWeek.Wednesday, DayOfWeek.Thursday, DayOfWeek.Friday }
                    .Select(w => (UIElement)Chip(w.ToString()[..3], r.WeekDays.Contains(w), () =>
                    {
                        if (!r.WeekDays.Remove(w)) r.WeekDays.Add(w);
                        Again();
                    })).ToArray());
            if (r.Repeat is RepeatKind.Monthly or RepeatKind.Yearly)
                Field("Count in", Chip("Gregorian", !r.Shamsi, () => { r.Shamsi = false; Again(); }), Chip("Shamsi", r.Shamsi, () => { r.Shamsi = true; Again(); }));
            var ends = new List<UIElement>
            {
                Chip("Never", d.EndMode == 0, () => { d.EndMode = 0; Again(); }),
                Chip("On date", d.EndMode == 1, () => { d.EndMode = 1; Again(); }),
                Chip("After", d.EndMode == 2, () => { d.EndMode = 2; Again(); }),
            };
            if (d.EndMode == 1)
                ends.Add(Stepper(d.EndDate.ToString("d MMM yyyy", En), () => { d.EndDate = d.EndDate.AddDays(-1); Again(); }, () => { d.EndDate = d.EndDate.AddDays(1); Again(); }));
            if (d.EndMode == 2)
            {
                ends.Add(Number(d.EndCount, 1, 10000, 1, v => d.EndCount = v, Again));
                ends.Add(Text("  times", 12, "Fg"));
            }
            Field("Ends", ends.ToArray());
        }

        Field("Ring early", new[] { (0, "On time"), (5, "5 min"), (15, "15 min"), (30, "30 min"), (60, "1 hour"), (1440, "1 day") }
            .Select(e => (UIElement)Chip(e.Item2, r.EarlyMinutes == e.Item1, () => { r.EarlyMinutes = e.Item1; Again(); })).ToArray());
        Field("Snooze", Number(r.SnoozeMinutes, 1, 10080, 5, v => r.SnoozeMinutes = v, Again), Text("  minutes", 12, "Fg"));
        Field("If ignored", Text("ring again after  ", 12, "Fg"), Number(r.NagMinutes, 0, 1440, 1, v => r.NagMinutes = v, Again), Text("  minutes (0 = never)", 12, "Fg"));

        // Buttons stay in view under the scrolling form.
        var buttons = new DockPanel { Margin = new Thickness(0, 8, 0, 0) };
        var right = new StackPanel { Orientation = Orientation.Horizontal };
        if (!d.IsNew) right.Children.Add(Pill("Delete", () => { _ctx.Reminders.Remove(r); CloseEditor(); }));
        right.Children.Add(Pill("Cancel", CloseEditor));
        var save = Pill("Save", () => Save(Again));
        save.SetResourceReference(BackgroundProperty, "Accent");
        save.SetResourceReference(ForegroundProperty, "OnAccent");
        right.Children.Add(save);
        DockPanel.SetDock(right, Dock.Right);
        buttons.Children.Add(right);
        buttons.Children.Add(Text(d.Error, 11, "Focus"));

        var root = new DockPanel();
        DockPanel.SetDock(buttons, Dock.Bottom);
        root.Children.Add(buttons);
        root.Children.Add(scroller);
        Content = root;
        scroller.ScrollToVerticalOffset(scroll);
    }

    void ChooseSound(Action again)
    {
        var dialog = new Microsoft.Win32.OpenFileDialog { Filter = "Sound files|*.wav;*.mp3;*.wma;*.m4a" };
        _ctx.HoldOpen(true);
        try
        {
            if (dialog.ShowDialog(Window.GetWindow(this)) == true && _draft is not null)
            {
                _draft.R.SoundFile = dialog.FileName;
                again();
            }
        }
        finally { _ctx.HoldOpen(false); }
    }

    void Save(Action again)
    {
        var d = _draft!;
        var r = d.R;
        r.Title = r.Title.Trim();
        if (r.Title.Length == 0) { d.Error = "Give the reminder a title."; again(); return; }
        if (r.Repeat == RepeatKind.Once && r.Start < DateTime.Now.AddMinutes(-1) && !d.ConfirmedPast)
        {
            d.ConfirmedPast = true;
            d.Error = "That time has passed. Press Save again to ring now.";
            again();
            return;
        }
        r.EndDate = d.EndMode == 1 ? d.EndDate : null;
        r.EndCount = d.EndMode == 2 ? d.EndCount : null;
        _ctx.Reminders.Put(r, DateTime.Now);
        CloseEditor();
    }

    // ------------------------------------------------------------ small controls, in the notch's look

    static TextBlock Text(string text, double size, string brush)
    {
        var t = new TextBlock { Text = text, FontSize = size, VerticalAlignment = VerticalAlignment.Center, TextTrimming = TextTrimming.CharacterEllipsis };
        t.SetResourceReference(TextBlock.ForegroundProperty, brush);
        return t;
    }

    static Button Pill(string text, Action act)
    {
        var b = new Button { Content = text, Margin = new Thickness(6, 0, 0, 0) };
        b.SetResourceReference(StyleProperty, "PillBtn");
        b.Click += (_, _) => act();
        return b;
    }

    static Button Chip(string text, bool on, Action act)
    {
        var b = new Button { Content = new TextBlock { Text = text }, FontSize = 12, Padding = new Thickness(9, 3, 9, 3), Margin = new Thickness(0, 0, 4, 4) };
        b.SetResourceReference(StyleProperty, "PillBtn");
        if (on)
        {
            b.SetResourceReference(BackgroundProperty, "Accent");
            b.SetResourceReference(ForegroundProperty, "OnAccent");
        }
        b.Click += (_, _) => act();
        return b;
    }

    /// <summary>‹ value ›, also changed with the mouse wheel.</summary>
    static Border Stepper(string value, Action less, Action more)
    {
        var row = new StackPanel { Orientation = Orientation.Horizontal, FlowDirection = FlowDirection.LeftToRight };
        Button Arrow(string glyph, Action act)
        {
            var b = new Button { Content = glyph, Padding = new Thickness(6, 0, 6, 2) };
            b.SetResourceReference(StyleProperty, "TextBtn");
            b.Click += (_, _) => act();
            return b;
        }
        row.Children.Add(Arrow("‹", less));
        var t = Text(value, 13, "Fg");
        t.MinWidth = 24;
        t.TextAlignment = TextAlignment.Center;
        row.Children.Add(t);
        row.Children.Add(Arrow("›", more));
        var box = new Border { CornerRadius = new CornerRadius(8), Child = row, Margin = new Thickness(0, 0, 4, 4) };
        box.SetResourceReference(Border.BackgroundProperty, "FieldBg");
        box.PreviewMouseWheel += (_, e) => { e.Handled = true; (e.Delta > 0 ? more : less)(); };
        return box;
    }

    /// <summary>A number that can be typed, or stepped with ‹ ›.</summary>
    static Border Number(int value, int min, int max, int step, Action<int> set, Action again)
    {
        var field = new TextBox { Text = value.ToString(), Width = 48, FontSize = 13, TextAlignment = TextAlignment.Center, VerticalAlignment = VerticalAlignment.Center };
        field.SetResourceReference(StyleProperty, "BareField");
        void Step(int by)
        {
            int now = int.TryParse(field.Text, out int v) ? v : value;
            set(Math.Clamp(now + by, min, max));
            again();
        }
        var box = Stepper("", () => Step(-step), () => Step(step));
        var row = (StackPanel)box.Child;
        // Typed values are stored as you type: the notch's buttons don't take focus,
        // so waiting for the box to lose it would lose the number.
        field.TextChanged += (_, _) => { if (int.TryParse(field.Text, out int v)) set(Math.Clamp(v, min, max)); };
        row.Children.RemoveAt(1);
        row.Children.Insert(1, field);
        return box;
    }
}
