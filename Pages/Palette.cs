using System.Windows;
using System.Windows.Controls;
using System.Windows.Input;
using System.Windows.Media;

namespace EasyNotch.Pages;

/// <summary>The colour labels shared by notes and reminders.</summary>
public static class Palette
{
    public static readonly (string Name, string Hex)[] Colors =
    [
        ("Red", "#F87171"), ("Orange", "#FB923C"), ("Yellow", "#FACC15"), ("Green", "#4ADE80"),
        ("Blue", "#38BDF8"), ("Purple", "#A78BFA"), ("Pink", "#F472B6"),
    ];

    /// <summary>A brush for a stored colour, or null when there is none or it can't be read.</summary>
    public static SolidColorBrush? Brush(string? hex)
    {
        if (string.IsNullOrEmpty(hex)) return null;
        try { return new SolidColorBrush((Color)ColorConverter.ConvertFromString(hex)); }
        catch (FormatException) { return null; }
    }

    /// <summary>A row of round swatches; "allowNone" adds an empty one.</summary>
    public static StackPanel Dots(string current, bool allowNone, Action<string> pick)
    {
        var row = new StackPanel { Orientation = Orientation.Horizontal, VerticalAlignment = VerticalAlignment.Center };
        var all = allowNone ? Colors.Prepend(("No colour", "")) : Colors;
        foreach (var (name, hex) in all)
        {
            var dot = new Border
            {
                Width = 18, Height = 18, CornerRadius = new CornerRadius(9), Margin = new Thickness(0, 0, 4, 0),
                Background = Brush(hex) ?? Brushes.Transparent, BorderThickness = new Thickness(2),
                BorderBrush = current == hex ? System.Windows.Media.Brushes.White : System.Windows.Media.Brushes.Gray,
                ToolTip = name, Cursor = Cursors.Hand,
            };
            if (current == hex) dot.Width = dot.Height = 22;
            dot.MouseLeftButtonUp += (_, e) => { pick(hex); e.Handled = true; };
            row.Children.Add(dot);
        }
        return row;
    }
}
