using System.Diagnostics;
using System.IO;
using System.Windows;
using System.Windows.Controls;
using System.Windows.Media;
using EasyNotch.Services;

namespace EasyNotch.Pages;

public partial class SettingsPage : UserControl, IPage
{
    public static readonly Dictionary<string, (string Glyph, string Name)> PageInfo = new()
    {
        ["clock"] = ("", "Clock"),
        ["calendar"] = ("\uE787", "Calendar"),
        ["reminders"] = ("\uE7C1", "Reminders"),
        ["weather"] = ("", "Weather"),
        ["media"] = ("", "Now Playing"),
        ["focus"] = ("", "Focus"),
        ["notes"] = ("", "Notes"),
        ["clipboard"] = ("", "Clipboard"),
        ["notifications"] = ("\uEA8F", "Notifications"),
        ["messages"] = ("\uE8BD", "Messages"),
        ["mixer"] = ("", "Volume Mixer"),
        ["about"] = ("", "About"),
    };

    readonly PageContext _ctx;

    /// <summary>Raised when pages are turned on/off or reordered.</summary>
    public event Action? PagesChanged;

    public SettingsPage(PageContext ctx)
    {
        InitializeComponent();
        _ctx = ctx;
        _zoneHide.Tick += (_, _) => { _zoneHide.Stop(); _zonePreview?.Close(); _zonePreview = null; };
    }

    public void OnShown()
    {
        BuildWidgets();
        BuildPlaces();
        Startup.IsChecked = StartWithWindows.IsOn;
        OpenOnHover.IsChecked = _ctx.Settings.OpenOnHover;
        Tuck.IsChecked = _ctx.Settings.TuckOverFullScreen;
        Magnet.IsChecked = _ctx.Settings.AutoHideWhenCovered;
        BuildGridSection();
        BuildSync();
        ShowUnit();
        BuildThemes();
        _loadingTransparency = true;
        TransparencySlider.Value = Math.Round(_ctx.Settings.Transparency * 100);
        _loadingTransparency = false;
        TransparencyValue.Text = $"{TransparencySlider.Value:0}%";
    }

    Brush OnAccent => (Brush)FindResource("OnAccent");

    // ------------------------------------------------------------ look

    bool _loadingTransparency;

    /// <summary>One round swatch per theme: its background with an accent dot; the chosen one has a ring.</summary>
    void BuildThemes()
    {
        ThemeSwatches.Children.Clear();
        var current = Themes.Current; // what's actually showing (a --theme preview may differ from the saved one)
        ThemeName.Text = current.Name;
        foreach (var t in Themes.All)
        {
            bool on = t.Id == current.Id;
            var face = new Grid { Width = 30, Height = 30 };
            face.Children.Add(new System.Windows.Shapes.Ellipse
            {
                Fill = new SolidColorBrush(t["IslandBg"]), Stroke = new SolidColorBrush(t["IslandEdge"]), StrokeThickness = 1,
            });
            face.Children.Add(new System.Windows.Shapes.Ellipse
            {
                Width = 10, Height = 10, Fill = new SolidColorBrush(t["Accent"]),
                HorizontalAlignment = HorizontalAlignment.Center, VerticalAlignment = VerticalAlignment.Center,
            });
            var ring = new Border
            {
                Width = 38, Height = 38, CornerRadius = new CornerRadius(19), Margin = new Thickness(0, 0, 4, 4),
                BorderThickness = new Thickness(2), BorderBrush = on ? (Brush)FindResource("Fg") : Brushes.Transparent,
                Background = Brushes.Transparent, Child = face, Cursor = System.Windows.Input.Cursors.Hand, ToolTip = t.Name,
            };
            string id = t.Id;
            ring.MouseLeftButtonUp += (_, _) =>
            {
                _ctx.Settings.Theme = id;
                _ctx.Settings.Save();
                Themes.Apply(id, _ctx.Settings.Transparency);
                BuildThemes();
                ShowUnit();
            };
            ThemeSwatches.Children.Add(ring);
        }
    }

    void Transparency_Changed(object sender, RoutedPropertyChangedEventArgs<double> e)
    {
        if (_loadingTransparency || TransparencyValue is null) return;
        double t = Math.Round(e.NewValue) / 100;
        TransparencyValue.Text = $"{t * 100:0}%";
        _ctx.Settings.Transparency = t;
        _ctx.Settings.Save();
        Themes.Apply(_ctx.Settings.Theme, t);
    }

    void ShowUnit()
    {
        bool f = _ctx.Weather.Unit == "F";
        UnitC.Background = (Brush)FindResource(f ? "FieldBg" : "Accent");
        UnitC.Foreground = f ? (Brush)FindResource("Fg") : OnAccent;
        UnitF.Background = (Brush)FindResource(f ? "Accent" : "FieldBg");
        UnitF.Foreground = f ? OnAccent : (Brush)FindResource("Fg");
    }

    async void UnitC_Click(object sender, RoutedEventArgs e) { var t = _ctx.Weather.SetUnitAsync("C"); ShowUnit(); await t; }
    async void UnitF_Click(object sender, RoutedEventArgs e) { var t = _ctx.Weather.SetUnitAsync("F"); ShowUnit(); await t; }

    // ------------------------------------------------------------ sync

    TextBlock? _syncStatus;
    bool _syncHooked;

    void BuildSync()
    {
        var sync = _ctx.Sync;
        var s = _ctx.Settings;
        if (!_syncHooked)
        {
            _syncHooked = true;
            sync.StatusChanged += () => { if (_syncStatus is not null) _syncStatus.Text = sync.Status; };
        }
        SyncSection.Children.Clear();
        SyncSection.Children.Add(new TextBlock { Text = "Sync with my devices", FontSize = 13, FontWeight = FontWeights.SemiBold, Margin = new Thickness(0, 14, 0, 6) });

        TextBox Field(string hint, string value)
        {
            var box = new TextBox { Style = (Style)FindResource("Field"), Tag = hint, Text = value, FontSize = 13, Padding = new Thickness(10, 6, 10, 6), Margin = new Thickness(0, 0, 0, 4), ToolTip = hint };
            SyncSection.Children.Add(box);
            return box;
        }
        Button Pill(string text, Action click)
        {
            var b = new Button { Style = (Style)FindResource("PillBtn"), Content = text, Margin = new Thickness(0, 0, 8, 6) };
            b.Click += (_, _) => click();
            return b;
        }
        var buttons = new WrapPanel { Margin = new Thickness(0, 4, 0, 0) };

        if (sync.Account.SignedIn)
        {
            SyncSection.Children.Add(new TextBlock { Text = sync.Account.Email, FontSize = 13, Margin = new Thickness(0, 0, 0, 6) });
            buttons.Children.Add(Pill("Sync now", async () => await sync.SyncAsync()));
            buttons.Children.Add(Pill("Sign out", () => { sync.SignOut(); BuildSync(); }));
        }
        else
        {
            var project = Field("Firebase project ID", sync.Account.Project);
            var key = Field("Firebase web API key", sync.Account.ApiKey);
            var email = Field("Email", sync.Account.Email);
            var label = new TextBlock { Text = "Password (6 characters or more)", FontSize = 12 };
            var password = new PasswordBox { FontSize = 13, Padding = new Thickness(8, 4, 8, 4), Margin = new Thickness(0, 2, 0, 4) };
            SyncSection.Children.Add(label);
            SyncSection.Children.Add(password);
            async void SignIn(bool create)
            {
                await sync.SignInAsync(project.Text, key.Text, email.Text, password.Password, create);
                if (sync.Account.SignedIn) BuildSync();
            }
            buttons.Children.Add(Pill("Sign in", () => SignIn(false)));
            buttons.Children.Add(Pill("Create account", () => SignIn(true)));
        }
        SyncSection.Children.Add(buttons);
        _syncStatus = new TextBlock { Text = sync.Status, FontSize = 12, TextWrapping = TextWrapping.Wrap, Margin = new Thickness(0, 0, 0, 8) };
        SyncSection.Children.Add(_syncStatus);

        void Option(string text, bool value, Action<bool> set)
        {
            var c = new CheckBox { Content = text, IsChecked = value, Margin = new Thickness(0, 0, 0, 10) };
            c.Click += (_, _) => { set(c.IsChecked == true); s.Save(); };
            SyncSection.Children.Add(c);
        }
        Option("Send everything I copy (not only chosen items)", s.ClipSendAll, v => s.ClipSendAll = v);
        Option("Copy arriving text to this clipboard", s.ClipReceiveCopy, v => s.ClipReceiveCopy = v);
    }

    // ------------------------------------------------------------ Grid Notch

    Window? _zonePreview;
    readonly System.Windows.Threading.DispatcherTimer _zoneHide = new() { Interval = TimeSpan.FromSeconds(1.5) };

    void BuildGridSection()
    {
        var s = _ctx.Settings;
        GridSection.Children.Clear();
        Heading("Time format");
        Toggle("24-hour clock", s.Use24Hour, v => s.Use24Hour = Fmt.Use24 = v);
        Heading("Calendar");
        Toggle("International days", s.InternationalDays, v => s.InternationalDays = v);
        Toggle("Holiday names in Persian", s.PersianEventNames, v => s.PersianEventNames = v);
        Heading("Weather cities");
        BuildWeatherCities();
        GridSection.Children.Add(new TextBlock { Text = "Hidden notch: hover area", FontSize = 13, FontWeight = FontWeights.SemiBold, Margin = new Thickness(0, 14, 0, 6) });
        Range("Width", 40, 800, s.TriggerWidth, "px", v => { s.TriggerWidth = v; PreviewZone(); });
        Range("Height", 1, 20, s.TriggerHeight, "px", v => { s.TriggerHeight = v; PreviewZone(); });
        Range("Hold for", 0, 2000, s.TriggerDelayMs, "ms", v => s.TriggerDelayMs = v);
        Toggle("Show a thin line while hidden", s.ShowHiddenLine, v => s.ShowHiddenLine = v);
        GridSection.Children.Add(new TextBlock { Text = "Small notch", FontSize = 13, FontWeight = FontWeights.SemiBold, Margin = new Thickness(0, 6, 0, 8) });
        Toggle("Show the playing item", s.MiniShowMedia, v => s.MiniShowMedia = v);
        Toggle("Keep the player over maximized windows", s.MiniKeepOnTop, v => s.MiniKeepOnTop = v);
        Toggle("Right-to-left pages", s.RightToLeft, v => s.RightToLeft = v);
    }

    void Heading(string text) =>
        GridSection.Children.Add(new TextBlock { Text = text, FontSize = 13, FontWeight = FontWeights.SemiBold, Margin = new Thickness(0, 6, 0, 8) });

    void BuildWeatherCities()
    {
        var list = new StackPanel();
        var hits = new StackPanel { Margin = new Thickness(0, 2, 0, 6) };
        var box = new TextBox { Style = (Style)FindResource("Field"), FontSize = 13, Padding = new Thickness(10, 6, 10, 6), Tag = "Add a city, then press Enter" };

        void Fill()
        {
            list.Children.Clear();
            foreach (var place in _ctx.Settings.WeatherPlaces.ToList())
            {
                var row = new DockPanel();
                var remove = IconButton("\uE711", "Remove", _ctx.Settings.WeatherPlaces.Count > 1,
                    async () => { await _ctx.Weather.RemovePlaceAsync(place); Fill(); });
                DockPanel.SetDock(remove, Dock.Right);
                row.Children.Add(remove);
                row.Children.Add(new TextBlock { Text = place.Label, FontSize = 13, VerticalAlignment = VerticalAlignment.Center, TextTrimming = TextTrimming.CharacterEllipsis });
                list.Children.Add(row);
            }
        }

        box.KeyDown += async (_, e) =>
        {
            if (e.Key != System.Windows.Input.Key.Enter) return;
            hits.Children.Clear();
            List<WeatherPlace> found;
            try { found = await WeatherService.SearchAsync(box.Text); }
            catch { hits.Children.Add(new TextBlock { Text = "Couldn't search. Check your connection.", FontSize = 12 }); return; }
            if (found.Count == 0) hits.Children.Add(new TextBlock { Text = "No places found.", FontSize = 12 });
            foreach (var p in found)
            {
                var b = new Button { Style = (Style)FindResource("TextBtn"), HorizontalContentAlignment = HorizontalAlignment.Left, FontSize = 12, Content = new TextBlock { Text = p.Label } };
                b.Click += async (_, _) =>
                {
                    hits.Children.Clear();
                    box.Text = "";
                    await _ctx.Weather.SetPlaceAsync(p);
                    Fill();
                };
                hits.Children.Add(b);
            }
        };

        Fill();
        GridSection.Children.Add(list);
        GridSection.Children.Add(box);
        GridSection.Children.Add(hits);
    }

    void Toggle(string label, bool value, Action<bool> set)
    {
        var c = new CheckBox { Content = label, IsChecked = value, Margin = new Thickness(0, 0, 0, 10) };
        c.Click += (_, _) => { set(c.IsChecked == true); _ctx.Settings.Save(); };
        GridSection.Children.Add(c);
    }

    void Range(string label, int min, int max, int value, string unit, Action<int> set)
    {
        var text = new TextBlock { Text = $"{label}: {value} {unit}", FontSize = 12 };
        var slider = new Slider { Style = (Style)FindResource("Seek"), Minimum = min, Maximum = max, Value = value };
        slider.ValueChanged += (_, e) =>
        {
            int v = (int)Math.Round(e.NewValue);
            text.Text = $"{label}: {v} {unit}";
            set(v);
            _ctx.Settings.Save();
        };
        GridSection.Children.Add(text);
        GridSection.Children.Add(slider);
    }

    /// <summary>Flashes the hover area in red so its size can be seen while adjusting it.</summary>
    void PreviewZone()
    {
        if (_zonePreview is null)
        {
            _zonePreview = new Window
            {
                WindowStyle = WindowStyle.None, ResizeMode = ResizeMode.NoResize, Topmost = true, ShowInTaskbar = false,
                ShowActivated = false, Background = Brushes.Red, AllowsTransparency = true, Opacity = 0.6,
                MinWidth = 1, MinHeight = 1,
            };
        }
        _zonePreview.Width = _ctx.Settings.TriggerWidth;
        _zonePreview.Height = _ctx.Settings.TriggerHeight;
        _zonePreview.Left = (SystemParameters.PrimaryScreenWidth - _zonePreview.Width) / 2;
        _zonePreview.Top = 0;
        _zonePreview.Show();
        _zoneHide.Stop();
        _zoneHide.Start();
    }

    public void OnTick() { }

    void BuildWidgets()
    {
        Widgets.Children.Clear();
        var list = _ctx.Settings.Widgets;
        for (int i = 0; i < list.Count; i++)
        {
            var w = list[i];
            int index = i;
            var row = new DockPanel { Margin = new Thickness(0, 0, 0, 4) };
            var down = IconButton("", "Move down", i < list.Count - 1, () => Move(index, +1));
            var up = IconButton("", "Move up", i > 0, () => Move(index, -1));
            DockPanel.SetDock(down, Dock.Right);
            DockPanel.SetDock(up, Dock.Right);
            var check = new CheckBox { Content = PageInfo[w.Id].Name, IsChecked = w.On, VerticalAlignment = VerticalAlignment.Center };
            check.Click += (_, _) =>
            {
                w.On = check.IsChecked == true;
                _ctx.Settings.Save();
                PagesChanged?.Invoke();
            };
            row.Children.Add(down);
            row.Children.Add(up);
            row.Children.Add(check);
            Widgets.Children.Add(row);
        }
    }

    Button IconButton(string glyph, string tip, bool enabled, Action click)
    {
        var b = new Button { Style = (Style)FindResource("IconBtn"), Width = 26, Height = 26, FontSize = 10, Content = glyph, ToolTip = tip, IsEnabled = enabled };
        b.Click += (_, _) => click();
        return b;
    }

    void Move(int i, int delta)
    {
        var list = _ctx.Settings.Widgets;
        int j = i + delta;
        if (j < 0 || j >= list.Count) return;
        (list[i], list[j]) = (list[j], list[i]);
        _ctx.Settings.Save();
        BuildWidgets();
        PagesChanged?.Invoke();
    }

    void BuildPlaces()
    {
        Places.Children.Clear();
        foreach (var place in _ctx.Settings.Places.ToList())
        {
            var row = new DockPanel { Margin = new Thickness(0, 0, 0, 2) };
            var remove = IconButton("", "Remove", true, () =>
            {
                _ctx.Settings.Places.Remove(place);
                if (_ctx.Settings.ClockZone == place.Key) _ctx.Settings.ClockZone = null;
                _ctx.Settings.Save();
                BuildPlaces();
            });
            DockPanel.SetDock(remove, Dock.Right);
            row.Children.Add(remove);
            string offset = place.TimeZone is { } z ? $"  ·  {Fmt.Offset(z, DateTime.UtcNow)}" : "  ·  unknown time zone";
            row.Children.Add(new TextBlock { Text = place.Name + offset, FontSize = 13, VerticalAlignment = VerticalAlignment.Center });
            Places.Children.Add(row);
        }
    }

    readonly System.Windows.Threading.DispatcherTimer _searchDelay = new() { Interval = TimeSpan.FromMilliseconds(400) };
    int _searchVersion;

    void PlaceSearch_Changed(object sender, TextChangedEventArgs e)
    {
        _searchDelay.Stop();
        PlaceHits.Children.Clear();
        if (PlaceSearch.Text.Trim().Length < 2) return;
        if (_searchDelay.Tag is null)
        {
            _searchDelay.Tag = true;
            _searchDelay.Tick += async (_, _) => { _searchDelay.Stop(); await SearchPlaces(); };
        }
        _searchDelay.Start();
    }

    /// <summary>
    /// Any city worldwide, via the same lookup the weather page uses (it returns each
    /// city's time zone). Falls back to Windows' own time-zone names when offline.
    /// </summary>
    async Task SearchPlaces()
    {
        int version = ++_searchVersion;
        string q = PlaceSearch.Text.Trim();
        var hits = new List<(string Label, ClockPlace Place)>();
        try
        {
            foreach (var p in await WeatherService.SearchAsync(q))
            {
                if (p.TimeZone is null) continue;
                var place = new ClockPlace(p.Name, p.TimeZone);
                if (place.TimeZone is null || _ctx.Settings.Places.Any(x => x.Key == place.Key)) continue;
                hits.Add((p.Label, place));
            }
        }
        catch { /* offline: fall through to Windows zones */ }

        if (hits.Count == 0)
            foreach (var z in TimeZoneInfo.GetSystemTimeZones()
                         .Where(z => z.DisplayName.Contains(q, StringComparison.CurrentCultureIgnoreCase) || z.Id.Contains(q, StringComparison.CurrentCultureIgnoreCase))
                         .Take(4))
                hits.Add((z.DisplayName, new ClockPlace(Fmt.City(z), z.Id)));

        if (version != _searchVersion) return;
        PlaceHits.Children.Clear();
        if (hits.Count == 0)
        {
            PlaceHits.Children.Add(new TextBlock { Text = "No places found.", FontSize = 12, Foreground = (Brush)FindResource("Sub"), Margin = new Thickness(8, 4, 0, 0) });
            return;
        }
        foreach (var (label, place) in hits.Take(5))
        {
            var b = new Button { Style = (Style)FindResource("TextBtn"), HorizontalContentAlignment = HorizontalAlignment.Left, FontSize = 12, Padding = new Thickness(8, 3, 8, 3) };
            b.Content = new TextBlock { Text = label, TextTrimming = TextTrimming.CharacterEllipsis, Foreground = (Brush)FindResource("Fg") };
            b.Click += (_, _) =>
            {
                _ctx.Settings.Places.Add(place);
                _ctx.Settings.Save();
                PlaceSearch.Text = "";
                BuildPlaces();
            };
            PlaceHits.Children.Add(b);
        }
    }


    void Startup_Click(object sender, RoutedEventArgs e)
    {
        try { StartWithWindows.Set(Startup.IsChecked == true); }
        catch { Startup.IsChecked = StartWithWindows.IsOn; }
    }

    void OpenOnHover_Click(object sender, RoutedEventArgs e)
    {
        _ctx.Settings.OpenOnHover = OpenOnHover.IsChecked == true;
        _ctx.Settings.Save();
    }

    void Magnet_Click(object sender, RoutedEventArgs e)
    {
        _ctx.Settings.AutoHideWhenCovered = Magnet.IsChecked == true;
        _ctx.Settings.Save();
    }

    void Tuck_Click(object sender, RoutedEventArgs e)
    {
        _ctx.Settings.TuckOverFullScreen = Tuck.IsChecked == true;
        _ctx.Settings.Save();
    }

    void Data_Click(object sender, RoutedEventArgs e)
    {
        Directory.CreateDirectory(Settings.Dir);
        Process.Start(new ProcessStartInfo(Settings.Dir) { UseShellExecute = true });
    }

    void Quit_Click(object sender, RoutedEventArgs e) => Application.Current.Shutdown();
}
