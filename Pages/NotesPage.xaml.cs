using System.Windows;
using System.Windows.Controls;
using System.Windows.Controls.Primitives;
using System.Windows.Input;
using System.Windows.Media;
using System.Windows.Threading;
using EasyNotch.Services;

namespace EasyNotch.Pages;

public partial class NotesPage : UserControl, IPage
{
    const double CardW = 168, CardH = 118;

    readonly PageContext _ctx;
    readonly DispatcherTimer _save = new() { Interval = TimeSpan.FromMilliseconds(500) };
    Note? _editing;
    string? _groupFilter, _colorFilter;
    string _color = "";
    bool _loading;

    public NotesPage(PageContext ctx)
    {
        InitializeComponent();
        _ctx = ctx;
        _save.Tick += (_, _) => { _save.Stop(); SaveEditor(); };
        _ctx.Notes.Changed += OnNotesChanged;
    }

    public void OnShown()
    {
        if (_editing is null) BuildCards();
    }

    public void OnTick() { }

    /// <summary>Shows changes that arrived from another device.</summary>
    void OnNotesChanged()
    {
        if (!IsVisible || _savingEditor) return;
        if (_editing is null) { BuildCards(); return; }
        // Don't disturb text that is still being typed.
        if (_save.IsEnabled || !_ctx.Notes.Items.Contains(_editing)) return;
        _loading = true;
        if (TitleBox.Text.Trim() != _editing.Title) TitleBox.Text = _editing.Title;
        if (BodyBox.Text != _editing.Body) BodyBox.Text = _editing.Body;
        if (GroupBox.Text.Trim() != _editing.Group) { GroupBox.Text = _editing.Group; }
        if (_color != _editing.Color) { _color = _editing.Color; BuildColorDots(); }
        _loading = false;
    }

    bool _savingEditor;

    /// <summary>Saves any pending edit; called when the notch closes.</summary>
    public void Flush()
    {
        if (_save.IsEnabled) { _save.Stop(); SaveEditor(); }
    }

    // ------------------------------------------------------------ list

    void BuildCards()
    {
        Cards.Children.Clear();
        string q = Search.Text.Trim();
        var notes = _ctx.Notes.Items
            .Where(n => _groupFilter is null || string.Equals(n.Group, _groupFilter, StringComparison.CurrentCultureIgnoreCase))
            .Where(n => _colorFilter is null || n.Color == _colorFilter)
            .Where(n => q.Length == 0
            || (n.Group ?? "").Contains(q, StringComparison.CurrentCultureIgnoreCase)
            || n.Title.Contains(q, StringComparison.CurrentCultureIgnoreCase)
            || n.Body.Contains(q, StringComparison.CurrentCultureIgnoreCase)).ToList();
        foreach (var n in notes) Cards.Children.Add(MakeCard(n));
        Empty.Visibility = _ctx.Notes.Items.Count == 0 ? Visibility.Visible : Visibility.Collapsed;
        Scroller.Visibility = notes.Count > 0 ? Visibility.Visible : Visibility.Collapsed;
    }

    Button MakeCard(Note n)
    {
        var card = new Button { Style = (Style)FindResource("Card"), Width = CardW, Height = CardH, Margin = new Thickness(0, 0, 10, 0) };
        var root = new Grid();
        root.RowDefinitions.Add(new RowDefinition { Height = GridLength.Auto });
        root.RowDefinitions.Add(new RowDefinition { Height = new GridLength(1, GridUnitType.Star) });
        root.RowDefinitions.Add(new RowDefinition { Height = GridLength.Auto });

        var title = new TextBlock { Text = n.DisplayTitle, FontSize = 15, FontWeight = FontWeights.Bold, TextTrimming = TextTrimming.CharacterEllipsis, Margin = new Thickness(0, 0, n.Pinned ? 26 : 0, 0) };
        root.Children.Add(title);

        // Body preview: up to three lines, checklist lines as tickable boxes.
        var body = new StackPanel { Margin = new Thickness(0, 4, 0, 0) };
        Grid.SetRow(body, 1);
        var lines = n.Lines.Select((l, i) => (l, i)).Where(x => x.l.Trim().Length > 0).ToList();
        if (n.Title.Length == 0 && lines.Count > 0) lines.RemoveAt(0); // first line is already the title
        foreach (var (line, index) in lines.Take(3))
        {
            if (Note.IsCheckLine(line))
            {
                var row = new StackPanel { Orientation = Orientation.Horizontal, Background = Brushes.Transparent, Cursor = Cursors.Hand };
                bool on = Note.IsChecked(line);
                row.Children.Add(new TextBlock { Text = on ? "" : "", FontFamily = (FontFamily)FindResource("Icons"), FontSize = 12, VerticalAlignment = VerticalAlignment.Center, Foreground = (Brush)FindResource(on ? "Sub" : "Fg") });
                row.Children.Add(new TextBlock { Text = Note.CheckText(line), FontSize = 13, Margin = new Thickness(6, 0, 0, 0), TextTrimming = TextTrimming.CharacterEllipsis, Foreground = (Brush)FindResource(on ? "Sub" : "Fg") });
                int li = index;
                row.MouseLeftButtonUp += (_, e) => { _ctx.Notes.ToggleCheck(n, li); BuildCards(); e.Handled = true; };
                row.PreviewMouseLeftButtonDown += (_, e) => e.Handled = true; // don't open the editor
                body.Children.Add(row);
            }
            else
                body.Children.Add(new TextBlock { Text = line.Trim(), FontSize = 13, Foreground = (Brush)FindResource("Sub"), TextTrimming = TextTrimming.CharacterEllipsis });
        }
        root.Children.Add(body);

        var foot = new StackPanel { Orientation = Orientation.Horizontal };
        Grid.SetRow(foot, 2);
        if (n.Progress is double p)
        {
            var track = new Grid { Width = 40, Height = 4, Margin = new Thickness(0, 0, 8, 0), VerticalAlignment = VerticalAlignment.Center };
            track.Children.Add(new Border { Background = (Brush)FindResource("Line"), CornerRadius = new CornerRadius(2) });
            track.Children.Add(new Border { Background = (Brush)FindResource("Fg"), CornerRadius = new CornerRadius(2), Width = 40 * p, HorizontalAlignment = HorizontalAlignment.Left });
            foot.Children.Add(track);
        }
        foot.Children.Add(new TextBlock { Text = (string.IsNullOrEmpty(n.Group) ? "" : n.Group + " · ") + (n.Device == Environment.MachineName ? "" : n.Device + " · ") + TimeAgo.Of(n.Updated), FontSize = 12, Foreground = (Brush)FindResource("Sub") });
        root.Children.Add(foot);

        if (n.Pinned)
        {
            var pin = new Border
            {
                Width = 24, Height = 24, CornerRadius = new CornerRadius(12), Background = (Brush)FindResource("IslandBg"),
                HorizontalAlignment = HorizontalAlignment.Right, VerticalAlignment = VerticalAlignment.Top, Margin = new Thickness(0, -4, -4, 0),
                Child = new TextBlock { Text = "", FontFamily = (FontFamily)FindResource("Icons"), FontSize = 11, HorizontalAlignment = HorizontalAlignment.Center, VerticalAlignment = VerticalAlignment.Center },
            };
            root.Children.Add(pin);
        }

        card.Content = Palette.Brush(n.Color) is { } stripe
            ? new Border { BorderBrush = stripe, BorderThickness = new Thickness(3, 0, 0, 0), Padding = new Thickness(8, 0, 0, 0), Child = root }
            : (FrameworkElement)root;
        card.Click += (_, _) => Open(n);
        card.ContextMenu = Menu(n);
        return card;
    }

    ContextMenu Menu(Note n)
    {
        var m = new ContextMenu();
        var pin = new MenuItem { Header = n.Pinned ? "Unpin" : "Pin" };
        pin.Click += (_, _) => { _ctx.Notes.TogglePin(n); BuildCards(); };
        var del = new MenuItem { Header = "Delete" };
        del.Click += (_, _) => { _ctx.Notes.Remove(n); BuildCards(); };
        m.Items.Add(pin);
        m.Items.Add(del);
        return m;
    }

    void Search_Changed(object sender, TextChangedEventArgs e) => BuildCards();

    void New_Click(object sender, RoutedEventArgs e) => Open(_ctx.Notes.Add());

    // ------------------------------------------------------------ editor

    void Open(Note n)
    {
        _editing = n;
        _loading = true;
        TitleBox.Text = n.Title;
        BodyBox.Text = n.Body;
        GroupBox.Text = n.Group;
        _color = n.Color ?? "";
        _loading = false;
        BuildColorDots();
        UpdatePin();
        ListPanel.Visibility = Visibility.Collapsed;
        Editor.Visibility = Visibility.Visible;
        Dispatcher.InvokeAsync(() =>
        {
            var target = n.Title.Length == 0 && n.Body.Length == 0 ? TitleBox : BodyBox;
            target.Focus();
            target.CaretIndex = target.Text.Length;
        }, DispatcherPriority.Input);
    }

    void Close()
    {
        Flush();
        if (_editing is not null) _ctx.Notes.Prune(_editing);
        _editing = null;
        Editor.Visibility = Visibility.Collapsed;
        ListPanel.Visibility = Visibility.Visible;
        BuildCards();
    }

    void UpdatePin()
    {
        if (_editing is null) return;
        PinBtn.Content = _editing.Pinned ? "" : "";
        PinBtn.ToolTip = _editing.Pinned ? "Unpin" : "Pin";
        PinBtn.Foreground = (Brush)FindResource(_editing.Pinned ? "Accent" : "Fg");
    }

    void Editor_Changed(object sender, TextChangedEventArgs e)
    {
        if (_loading) return;
        _save.Stop();
        _save.Start();
    }

    void SaveEditor()
    {
        if (_editing is null) return;
        // Read everything first: saving raises Changed, which mustn't reload the boxes halfway.
        string title = TitleBox.Text.Trim(), body = BodyBox.Text, group = GroupBox.Text.Trim(), color = _color;
        _savingEditor = true;
        _ctx.Notes.Update(_editing, title, body);
        _ctx.Notes.SetTags(_editing, color, group);
        _savingEditor = false;
    }

    void Check_Click(object sender, RoutedEventArgs e)
    {
        string text = BodyBox.Text;
        string prefix = text.Length == 0 || text.EndsWith('\n') ? "" : "\n";
        BodyBox.Text = text + prefix + "[ ] ";
        BodyBox.Focus();
        BodyBox.CaretIndex = BodyBox.Text.Length;
    }

    void BuildColorDots()
    {
        ColorDots.Children.Clear();
        ColorDots.Children.Add(Palette.Dots(_color, true, c =>
        {
            _color = c;
            SaveEditor();
            BuildColorDots();
        }));
    }

    void GroupPick_Click(object sender, RoutedEventArgs e)
    {
        var menu = new ContextMenu { PlacementTarget = (UIElement)sender };
        foreach (var g in _ctx.Notes.Groups)
        {
            var item = new MenuItem { Header = new TextBlock { Text = g } };
            item.Click += (_, _) => { GroupBox.Text = g; SaveEditor(); };
            menu.Items.Add(item);
        }
        if (menu.Items.Count == 0) menu.Items.Add(new MenuItem { Header = "Type a group name first", IsEnabled = false });
        menu.IsOpen = true;
    }

    void Filter_Click(object sender, RoutedEventArgs e)
    {
        var menu = new ContextMenu { PlacementTarget = FilterBtn };
        void Add(string label, string? group, string? color)
        {
            var item = new MenuItem { Header = new TextBlock { Text = label } };
            item.Click += (_, _) =>
            {
                _groupFilter = group;
                _colorFilter = color;
                FilterBtn.Content = label;
                BuildCards();
            };
            menu.Items.Add(item);
        }
        Add("All notes", null, null);
        foreach (var g in _ctx.Notes.Groups) Add(g, g, null);
        foreach (var (name, hex) in Palette.Colors)
            if (_ctx.Notes.Items.Any(n => n.Color == hex)) Add(name, null, hex);
        menu.IsOpen = true;
    }

    void Back_Click(object sender, RoutedEventArgs e) => Close();

    void Pin_Click(object sender, RoutedEventArgs e)
    {
        if (_editing is null) return;
        _ctx.Notes.TogglePin(_editing);
        UpdatePin();
    }

    void Delete_Click(object sender, RoutedEventArgs e)
    {
        if (_editing is null) return;
        _save.Stop();
        _ctx.Notes.Remove(_editing);
        _editing = null;
        Editor.Visibility = Visibility.Collapsed;
        ListPanel.Visibility = Visibility.Visible;
        BuildCards();
    }

    /// <summary>Esc inside the editor goes back to the list instead of closing the notch.</summary>
    public bool HandleEscape()
    {
        if (_editing is null) return false;
        Close();
        return true;
    }
}
