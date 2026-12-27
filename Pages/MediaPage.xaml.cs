using System.Windows;
using System.Windows.Controls;
using System.Windows.Input;
using System.Windows.Media;
using System.Windows.Threading;
using Windows.Media;

namespace EasyNotch.Pages;

public partial class MediaPage : UserControl, IPage
{
    readonly PageContext _ctx;
    bool _seeking;

    public MediaPage(PageContext ctx)
    {
        InitializeComponent();
        _ctx = ctx;
        _ctx.Media.Changed += () => { if (IsVisible) Refresh(); };
    }

    public void OnShown() => Refresh();
    public void OnTick() => UpdatePosition();

    void Refresh()
    {
        var m = _ctx.Media.State;
        bool has = m is not null && (m.Title.Length > 0 || m.Artist.Length > 0);
        Empty.Visibility = has ? Visibility.Collapsed : Visibility.Visible;
        Body.Visibility = has ? Visibility.Visible : Visibility.Collapsed;
        if (!has) return;

        Title.Text = m!.Title;
        Artist.Text = m.Artist.Length > 0 ? m.Artist : m.App;
        Art.ImageSource = m.Art;
        PlayBtn.Content = m.IsPlaying ? "" : "";
        PlayBtn.ToolTip = m.IsPlaying ? "Pause" : "Play";
        Seek.IsEnabled = m.CanSeek;
        Seek.Maximum = Math.Max(1, m.Duration.TotalSeconds);

        ShuffleBtn.IsEnabled = m.CanShuffle;
        ShuffleBtn.Foreground = (Brush)FindResource(m.Shuffle ? "Accent" : "Sub");
        RepeatBtn.IsEnabled = m.CanRepeat;
        RepeatBtn.Content = m.Repeat == MediaPlaybackAutoRepeatMode.Track ? "" : "";
        RepeatBtn.Foreground = (Brush)FindResource(m.Repeat == MediaPlaybackAutoRepeatMode.None ? "Sub" : "Accent");
        RepeatBtn.ToolTip = m.Repeat switch
        {
            MediaPlaybackAutoRepeatMode.List => "Repeating all",
            MediaPlaybackAutoRepeatMode.Track => "Repeating this one",
            _ => "Repeat",
        };
        UpdatePosition();
    }

    void UpdatePosition()
    {
        if (_ctx.Media.State is not { } m) return;
        var p = _ctx.Media.LivePosition;
        bool timed = m.Duration > TimeSpan.Zero;
        Pos.Text = timed ? Fmt.Time(p) : "";
        Left.Text = timed ? "−" + Fmt.Time(m.Duration - p) : "";
        if (!_seeking) Seek.Value = p.TotalSeconds;
    }

    void Seek_Down(object sender, MouseButtonEventArgs e) => _seeking = true;

    void Seek_Up(object sender, MouseButtonEventArgs e) =>
        Dispatcher.InvokeAsync(() => { _ctx.Media.Seek(TimeSpan.FromSeconds(Seek.Value)); _seeking = false; }, DispatcherPriority.Background);

    // ------------------------------------------------------------ small video

    static readonly (int W, int H)[] Sizes = [(128, 64), (128, 72), (192, 108), (256, 144), (320, 180), (480, 270)];

    void Video_Click(object sender, RoutedEventArgs e)
    {
        BuildVideoPanel();
        VideoPanel.Visibility = Visibility.Visible;
    }

    void CloseVideoPanel() => VideoPanel.Visibility = Visibility.Collapsed;

    Button Pill(string text, Action act, bool on = false)
    {
        var b = new Button { Style = (Style)FindResource("PillBtn"), Content = new TextBlock { Text = text }, Padding = new Thickness(8, 3, 8, 3), Margin = new Thickness(0, 0, 4, 4) };
        if (on) b.SetResourceReference(BackgroundProperty, "Press");
        b.Click += (_, _) => act();
        return b;
    }

    void BuildVideoPanel()
    {
        var root = new DockPanel();
        void Top(UIElement el) { DockPanel.SetDock(el, Dock.Top); root.Children.Add(el); }

        var actions = new WrapPanel();
        actions.Children.Add(Pill("‹ Back", CloseVideoPanel));
        foreach (var (w, h) in Sizes)
            actions.Children.Add(Pill($"{w}×{h}", () => { _ctx.Video.SetSize(w, h); BuildVideoPanel(); },
                _ctx.Settings.VideoWidth == w && _ctx.Settings.VideoHeight == h));
        if (_ctx.Video.IsOpen)
        {
            if (_ctx.Video.IsMirror)
            {
                actions.Children.Add(Pill("Pick video area", _ctx.Video.PickArea));
                actions.Children.Add(Pill("Whole window", _ctx.Video.WholeWindow));
            }
            actions.Children.Add(Pill("Close video", () => { _ctx.Video.Close(); BuildVideoPanel(); }));
        }
        Top(actions);

        var link = new TextBox { Style = (Style)FindResource("Field"), FontSize = 12, Padding = new Thickness(10, 4, 10, 4), Tag = "Paste a YouTube or video link" };
        var error = new TextBlock { FontSize = 11, Foreground = (Brush)FindResource("Focus") };
        void PlayLink()
        {
            if (_ctx.Video.Play(link.Text)) CloseVideoPanel();
            else error.Text = "That doesn't look like a web link (it should start with https://).";
        }
        link.KeyDown += (_, e) => { if (e.Key == Key.Enter) PlayLink(); };
        var linkRow = new DockPanel();
        var play = Pill("Play", PlayLink);
        play.Margin = new Thickness(6, 0, 0, 0);
        DockPanel.SetDock(play, Dock.Right);
        linkRow.Children.Add(play);
        linkRow.Children.Add(link);
        Top(linkRow);
        Top(error);
        Top(new TextBlock { Text = "Or click a window to show it small:", FontSize = 11, Foreground = (Brush)FindResource("Sub"), Margin = new Thickness(0, 0, 0, 2) });

        // Windows whose title matches what's playing come first.
        string playing = _ctx.Media.State?.Title ?? "";
        bool Matches(string title) => playing.Length > 3 && title.Contains(playing, StringComparison.CurrentCultureIgnoreCase);
        var list = new StackPanel();
        foreach (var (handle, title) in NativeWindows.List().OrderByDescending(x => Matches(x.Title)))
        {
            var b = new Button { Style = (Style)FindResource("TextBtn"), HorizontalContentAlignment = HorizontalAlignment.Left, FontSize = 12, Padding = new Thickness(8, 2, 8, 2) };
            b.Content = new TextBlock { Text = (Matches(title) ? "▶ " : "") + title, TextTrimming = TextTrimming.CharacterEllipsis, Foreground = (Brush)FindResource(Matches(title) ? "Accent" : "Fg") };
            b.Click += (_, _) => { CloseVideoPanel(); _ctx.Video.Mirror(handle); };
            list.Children.Add(b);
        }
        root.Children.Add(new ScrollViewer { VerticalScrollBarVisibility = ScrollBarVisibility.Auto, Content = list });
        VideoPanel.Child = root;
    }

    void Play_Click(object sender, RoutedEventArgs e) => _ctx.Media.PlayPause();
    void Prev_Click(object sender, RoutedEventArgs e) => _ctx.Media.Previous();
    void Next_Click(object sender, RoutedEventArgs e) => _ctx.Media.Next();
    void Shuffle_Click(object sender, RoutedEventArgs e) => _ctx.Media.ToggleShuffle();
    void Repeat_Click(object sender, RoutedEventArgs e) => _ctx.Media.CycleRepeat();
}
