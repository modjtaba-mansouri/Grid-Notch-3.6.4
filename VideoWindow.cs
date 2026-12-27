using System.IO;
using System.Runtime.InteropServices;
using System.Text;
using System.Windows;
using System.Windows.Controls;
using System.Windows.Input;
using System.Windows.Interop;
using System.Windows.Media;
using System.Windows.Threading;
using EasyNotch.Core;
using EasyNotch.Services;
using Microsoft.Web.WebView2.Core;
using Microsoft.Web.WebView2.Wpf;

namespace EasyNotch;

/// <summary>
/// The small video under the notch. It either mirrors another window (a live DWM
/// thumbnail) or plays a pasted link in its own browser view.
/// </summary>
public sealed class VideoHost
{
    static readonly (int W, int H)[] Sizes = [(128, 64), (128, 72), (192, 108), (256, 144), (320, 180), (480, 270)];

    readonly Settings _settings;
    VideoWindow? _window;
    bool _covered, _tucked;

    public VideoHost(Settings settings) => _settings = settings;

    /// <summary>A video was just opened; the notch closes so it can be seen.</summary>
    public Action? Opened;

    public bool IsOpen => _window is not null;
    public bool IsMirror => _window is { IsMirror: true };

    public void Mirror(IntPtr source) => Show(new VideoWindow(_settings, source));

    /// <summary>Plays a web link; false if it isn't one.</summary>
    public bool Play(string link)
    {
        link = link.Trim();
        if (!Uri.TryCreate(link, UriKind.Absolute, out var u) || u.Scheme is not ("http" or "https")) return false;
        Show(new VideoWindow(_settings, link));
        return true;
    }

    public void SetSize(int w, int h)
    {
        _settings.VideoWidth = w;
        _settings.VideoHeight = h;
        _settings.Save();
        _window?.Reflow();
    }

    public void PickArea()
    {
        Opened?.Invoke();
        _window?.PickArea();
    }

    public void WholeWindow()
    {
        Opened?.Invoke();
        _window?.WholeWindow();
    }

    void Show(VideoWindow window)
    {
        Close();
        _window = window;
        window.Closed += (_, _) => { if (_window == window) _window = null; };
        window.SetTucked(_tucked);
        window.Show();
        Opened?.Invoke();
        if (_covered) window.Hide();
    }

    public void Close() => _window?.Close();

    /// <summary>Gets out of the way while the notch is open or ringing.</summary>
    public void SetCovered(bool covered)
    {
        _covered = covered;
        if (covered) _window?.Hide(); else _window?.Show();
    }

    public void SetTucked(bool tucked)
    {
        _tucked = tucked;
        _window?.SetTucked(tucked);
    }
}

sealed class VideoWindow : Window
{
    const double BarH = 16;

    readonly Settings _settings;
    readonly IntPtr _source;
    readonly string? _link;
    readonly DispatcherTimer _refresh = new() { Interval = TimeSpan.FromMilliseconds(400) };
    readonly TextBlock _note = new() { Foreground = Brushes.White, FontSize = 10, TextWrapping = TextWrapping.Wrap, TextAlignment = TextAlignment.Center, VerticalAlignment = VerticalAlignment.Center };
    WebView2? _web;
    IntPtr _thumb;
    Rect _crop = new(0, 0, 1, 1); // part of the source shown, as fractions
    bool _cropping, _tucked;
    string? _failed;
    Point? _firstCorner;

    public VideoWindow(Settings settings, IntPtr source) : this(settings)
    {
        _source = source;
        Content = _note;
        SourceInitialized += (_, _) =>
        {
            int code = DwmRegisterThumbnail(new WindowInteropHelper(this).Handle, _source, out _thumb);
            if (code != 0) _failed = $"Can't mirror that window (0x{code:X8}).";
            Reflow();
        };
        _refresh.Tick += (_, _) => Update();
        _refresh.Start();
        MouseLeftButtonDown += OnClick;
        ContextMenu = MirrorMenu();
    }

    public VideoWindow(Settings settings, string link) : this(settings)
    {
        _link = link;
        var bar = new DockPanel { Height = BarH, Background = new SolidColorBrush(Color.FromRgb(24, 24, 27)), Cursor = Cursors.SizeAll };
        var close = new TextBlock { Text = " ✕ ", Foreground = Brushes.White, FontSize = 10, Cursor = Cursors.Hand };
        close.MouseLeftButtonDown += (_, e) => { e.Handled = true; Close(); };
        DockPanel.SetDock(close, Dock.Right);
        bar.Children.Add(close);
        var full = new TextBlock { Text = " ⤢ ", Foreground = Brushes.White, FontSize = 10, Cursor = Cursors.Hand, ToolTip = "Open the full page (if the video won't play)" };
        full.MouseLeftButtonDown += (_, e) => { e.Handled = true; _web?.CoreWebView2?.Navigate(_link); };
        DockPanel.SetDock(full, Dock.Right);
        bar.Children.Add(full);
        bar.Children.Add(new TextBlock());
        bar.MouseLeftButtonDown += (_, _) => Drag();
        DockPanel.SetDock(bar, Dock.Top);
        _web = new WebView2 { DefaultBackgroundColor = System.Drawing.Color.Black };
        var root = new DockPanel();
        root.Children.Add(bar);
        root.Children.Add(_web);
        Content = root;
        Loaded += async (_, _) => await StartWebAsync();
        Reflow();
    }

    VideoWindow(Settings settings)
    {
        _settings = settings;
        Title = "Grid Notch video";
        WindowStyle = WindowStyle.None;
        ResizeMode = ResizeMode.NoResize;
        Topmost = true;
        ShowInTaskbar = false;
        ShowActivated = false;
        Background = Brushes.Black;
        MinWidth = 1;
        MinHeight = 1;
        Closed += (_, _) =>
        {
            _refresh.Stop();
            if (_thumb != IntPtr.Zero) DwmUnregisterThumbnail(_thumb);
            _web?.Dispose();
        };
    }

    async Task StartWebAsync()
    {
        try
        {
            var options = new CoreWebView2EnvironmentOptions("--autoplay-policy=no-user-gesture-required");
            var env = await CoreWebView2Environment.CreateAsync(null, Path.Combine(Settings.Dir, "webview"), options);
            await _web!.EnsureCoreWebView2Async(env);
            _web.CoreWebView2.NewWindowRequested += (_, e) => e.Handled = true;
            if (VideoMath.YouTubeId(_link!) is { } id)
            {
                // YouTube wants a web page around its player, so serve a tiny local one.
                var folder = Path.Combine(Settings.Dir, "player");
                Directory.CreateDirectory(folder);
                File.WriteAllText(Path.Combine(folder, "player.html"),
                    "<!doctype html><meta charset=utf-8><style>html,body,iframe{margin:0;border:0;width:100%;height:100%;overflow:hidden;background:#000}</style>"
                    + $"<iframe src=\"https://www.youtube.com/embed/{id}?autoplay=1\" allow=\"autoplay; encrypted-media\" referrerpolicy=\"strict-origin-when-cross-origin\"></iframe>");
                _web.CoreWebView2.SetVirtualHostNameToFolderMapping("gridnotch.local", folder, CoreWebView2HostResourceAccessKind.Allow);
                _web.CoreWebView2.Navigate("https://gridnotch.local/player.html");
            }
            else _web.CoreWebView2.Navigate(_link);
        }
        catch (Exception e) when (e is WebView2RuntimeNotFoundException or COMException or InvalidOperationException or ArgumentException)
        {
            _note.Text = "Couldn't start the player. Is Microsoft Edge WebView2 installed? " + e.Message;
            Content = _note;
        }
    }

    double VideoW => _cropping ? 640 : _settings.VideoWidth;
    double VideoH => _cropping ? 360 : _settings.VideoHeight;
    double TopStrip => _link is not null || _cropping ? BarH : 0;

    public void Reflow()
    {
        Width = VideoW;
        Height = VideoH + TopStrip;
        Left = _settings.VideoLeft ?? (SystemParameters.PrimaryScreenWidth - Width) / 2;
        Top = _settings.VideoTop ?? (_tucked ? 6 : 34);
        Update();
    }

    public void SetTucked(bool tucked)
    {
        if (_tucked == tucked) return;
        _tucked = tucked;
        Reflow();
    }

    void Drag()
    {
        double x = Left, y = Top;
        try { DragMove(); } catch (InvalidOperationException) { return; }
        if (Math.Abs(Left - x) < 1 && Math.Abs(Top - y) < 1) return;
        _settings.VideoLeft = Left;
        _settings.VideoTop = Top;
        _settings.Save();
    }

    public bool IsMirror => _link is null;

    public void PickArea()
    {
        if (!IsMirror) return;
        _cropping = true;
        _firstCorner = null;
        _crop = new Rect(0, 0, 1, 1);
        Reflow();
    }

    public void WholeWindow()
    {
        _crop = new Rect(0, 0, 1, 1);
        _cropping = false;
        Reflow();
    }

    ContextMenu MirrorMenu()
    {
        var menu = new ContextMenu();
        void Item(string header, Action act)
        {
            var i = new MenuItem { Header = header };
            i.Click += (_, _) => act();
            menu.Items.Add(i);
        }
        Item("Pick the video area", PickArea);
        Item("Show the whole window", WholeWindow);
        Item("Move back under the notch", () => { _settings.VideoLeft = _settings.VideoTop = null; _settings.Save(); Reflow(); });
        Item("Close video", Close);
        return menu;
    }

    /// <summary>Drag to move; while picking the video area, click two opposite corners.</summary>
    void OnClick(object sender, MouseButtonEventArgs e)
    {
        if (!_cropping) { Drag(); return; }
        if (DwmQueryThumbnailSourceSize(_thumb, out var size) != 0) return;
        var dpi = VisualTreeHelper.GetDpi(this);
        var p = e.GetPosition(this);
        var fit = VideoMath.Fit(size.cx, size.cy, (int)(VideoW * dpi.DpiScaleX), (int)(VideoH * dpi.DpiScaleY));
        if (fit.W == 0 || fit.H == 0) return;
        var at = new Point(
            Math.Clamp((p.X * dpi.DpiScaleX - fit.X) / fit.W, 0, 1),
            Math.Clamp(((p.Y - TopStrip) * dpi.DpiScaleY - fit.Y) / fit.H, 0, 1));
        if (_firstCorner is not { } a) { _firstCorner = at; Update(); return; }
        var picked = new Rect(a, at);
        if (picked.Width > 0.05 && picked.Height > 0.05) _crop = picked;
        _cropping = false;
        Reflow();
    }

    void Update()
    {
        if (_link is not null) return;
        if (!IsWindow(_source)) { Close(); return; }
        _note.VerticalAlignment = _cropping ? VerticalAlignment.Top : VerticalAlignment.Center;
        if (_failed is not null) _note.Text = _failed;
        else if (IsIconic(_source)) _note.Text = "Restore the video window (it can sit behind others).";
        else _note.Text = !_cropping ? "" : _firstCorner is null ? "Click the video's top-left corner" : "Now click its bottom-right corner";
        if (_thumb == IntPtr.Zero || DwmQueryThumbnailSourceSize(_thumb, out var size) != 0) return;

        var dpi = VisualTreeHelper.GetDpi(this);
        var from = new RECT
        {
            L = (int)(_crop.X * size.cx), T = (int)(_crop.Y * size.cy),
            R = (int)((_crop.X + _crop.Width) * size.cx), B = (int)((_crop.Y + _crop.Height) * size.cy),
        };
        var fit = VideoMath.Fit(from.R - from.L, from.B - from.T, (int)(VideoW * dpi.DpiScaleX), (int)(VideoH * dpi.DpiScaleY));
        int top = (int)(TopStrip * dpi.DpiScaleY);
        var props = new THUMBNAIL_PROPERTIES
        {
            dwFlags = 1 | 2 | 8, // destination, source, visible
            rcDestination = new RECT { L = fit.X, T = top + fit.Y, R = fit.X + fit.W, B = top + fit.Y + fit.H },
            rcSource = from,
            fVisible = !IsIconic(_source),
        };
        DwmUpdateThumbnailProperties(_thumb, ref props);
    }

    [StructLayout(LayoutKind.Sequential)] struct RECT { public int L, T, R, B; }
    [StructLayout(LayoutKind.Sequential)] struct SIZE { public int cx, cy; }
    [StructLayout(LayoutKind.Sequential, Pack = 1)] // dwmapi.h packs this to 1 byte
    struct THUMBNAIL_PROPERTIES
    {
        public int dwFlags;
        public RECT rcDestination, rcSource;
        public byte opacity;
        [MarshalAs(UnmanagedType.Bool)] public bool fVisible;
        [MarshalAs(UnmanagedType.Bool)] public bool fSourceClientAreaOnly;
    }

    [DllImport("dwmapi.dll")] static extern int DwmRegisterThumbnail(IntPtr dest, IntPtr source, out IntPtr thumb);
    [DllImport("dwmapi.dll")] static extern int DwmUnregisterThumbnail(IntPtr thumb);
    [DllImport("dwmapi.dll")] static extern int DwmQueryThumbnailSourceSize(IntPtr thumb, out SIZE size);
    [DllImport("dwmapi.dll")] static extern int DwmUpdateThumbnailProperties(IntPtr thumb, ref THUMBNAIL_PROPERTIES props);
    [DllImport("user32.dll")] static extern bool IsWindow(IntPtr h);
    [DllImport("user32.dll")] static extern bool IsIconic(IntPtr h);
}

static class NativeWindows
{
    delegate bool EnumProc(IntPtr h, IntPtr l);
    [DllImport("user32.dll")] static extern bool EnumWindows(EnumProc f, IntPtr l);
    [DllImport("user32.dll")] static extern bool IsWindowVisible(IntPtr h);
    [DllImport("user32.dll", CharSet = CharSet.Unicode)] static extern int GetWindowText(IntPtr h, StringBuilder s, int n);
    [DllImport("user32.dll")] static extern int GetWindowLong(IntPtr h, int i);
    [DllImport("user32.dll")] static extern uint GetWindowThreadProcessId(IntPtr h, out uint pid);
    [DllImport("dwmapi.dll")] static extern int DwmGetWindowAttribute(IntPtr h, int attr, out int value, int size);

    /// <summary>The windows a person would recognise from the taskbar.</summary>
    public static List<(IntPtr Handle, string Title)> List()
    {
        var found = new List<(IntPtr, string)>();
        EnumWindows((h, _) =>
        {
            GetWindowThreadProcessId(h, out uint pid);
            if (!IsWindowVisible(h) || pid == Environment.ProcessId || (GetWindowLong(h, -20) & 0x80) != 0) return true;
            if (DwmGetWindowAttribute(h, 14 /* cloaked */, out int cloaked, sizeof(int)) == 0 && cloaked != 0) return true;
            var s = new StringBuilder(256);
            GetWindowText(h, s, s.Capacity);
            if (s.Length > 0 && s.ToString() != "Program Manager") found.Add((h, s.ToString()));
            return true;
        }, IntPtr.Zero);
        return found;
    }
}
