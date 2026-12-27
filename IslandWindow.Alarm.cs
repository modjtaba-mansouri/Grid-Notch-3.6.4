using System.Windows;
using System.Windows.Controls;
using System.Windows.Media;
using System.Windows.Threading;
using EasyNotch.Controls;
using EasyNotch.Core;
using EasyNotch.Pages;
using EasyNotch.Services;

namespace EasyNotch;

/// <summary>The ringing state: the notch drops down, blinks in the label colour and plays the sound.</summary>
public partial class IslandWindow
{
    const double AlarmW = 520, AlarmH = 76;
    static readonly TimeSpan SoundFor = TimeSpan.FromSeconds(60);

    Reminder? _ringing;
    DateTime? _ringingFor;
    DateTime _soundStarted;
    bool _sounding, _lit;
    readonly AlarmSound _alarm = new();
    DispatcherTimer? _blink;

    /// <summary>Called once a second.</summary>
    void CheckAlarms()
    {
        var now = DateTime.Now;
        var due = _reminders.Due(now);
        if (due.Count == 0)
        {
            if (_ringing is not null) EndAlarm();
            return;
        }
        var r = due[0];
        if (r.Id != _ringing?.Id || r.RingAt != _ringingFor) StartAlarm(r);
        else
        {
            _ringing = r; // a sync may have replaced the object
            if (_sounding && now - _soundStarted > SoundFor) { _sounding = false; _alarm.Stop(); }
            else if (!_sounding && r.Mode != AlarmMode.Blink && r.NagMinutes > 0 && now - _soundStarted >= TimeSpan.FromMinutes(r.NagMinutes)) StartSound(r);
        }

        AlarmInfo.Text = $"{r.Priority} priority · {r.Next:ddd} {Fmt.Clock(r.Next ?? now)}"
            + (r.Details.Length > 0 ? " · " + r.Details.ReplaceLineEndings(" ") : "")
            + (due.Count > 1 ? $" · +{due.Count - 1} more" : "");
    }

    void StartAlarm(Reminder r)
    {
        StopAlarmEffects();
        if (_expanded) Collapse();
        _ringing = r;
        _ringingFor = r.RingAt;
        _hoverOpen.Stop();
        _video.SetCovered(true);
        StopEq();
        Compact.Visibility = Visibility.Collapsed;
        AlarmView.Visibility = Visibility.Visible;
        Notch.Opacity = 1;
        Notch.Cursor = null;
        AlarmTitle.Text = r.Title;
        SnoozeBtn.Content = $"Snooze {r.SnoozeMinutes} min";
        AnimateSize(AlarmW, AlarmH, 22);
        Topmost = false; // re-assert on top of other always-on-top windows
        Topmost = true;

        var color = Palette.Brush(r.Color) ?? Brushes.OrangeRed;
        Notch.Fill = color;
        if (r.Mode != AlarmMode.Sound)
        {
            _lit = true;
            _blink = new DispatcherTimer { Interval = TimeSpan.FromMilliseconds(500) };
            _blink.Tick += (_, _) =>
            {
                _lit = !_lit;
                if (_lit) Notch.Fill = color;
                else Notch.SetResourceReference(NotchBorder.FillProperty, "IslandBg");
            };
            _blink.Start();
        }
        if (r.Mode != AlarmMode.Blink) StartSound(r);
    }

    void StartSound(Reminder r)
    {
        _sounding = true;
        _soundStarted = DateTime.Now;
        _alarm.Play(r.Sound, r.SoundFile, loop: true);
    }

    void StopAlarmEffects()
    {
        _blink?.Stop();
        _blink = null;
        _sounding = false;
        _alarm.Stop();
        Notch.SetResourceReference(NotchBorder.FillProperty, "IslandBg");
    }

    void EndAlarm()
    {
        StopAlarmEffects();
        _ringing = null;
        AlarmView.Visibility = Visibility.Collapsed;
        _video.SetCovered(false);
        UpdateCompact(force: true);
    }

    void Snooze(int minutes)
    {
        if (_ringing is not { } r) return;
        _reminders.Snooze(r, DateTime.Now, minutes);
        CheckAlarms();
    }

    void Snooze_Click(object sender, RoutedEventArgs e)
    {
        e.Handled = true;
        if (_ringing is { } r) Snooze(r.SnoozeMinutes);
    }

    void SnoozeFor_Click(object sender, RoutedEventArgs e)
    {
        e.Handled = true;
        var menu = new ContextMenu { PlacementTarget = (UIElement)sender };
        foreach (var (label, minutes) in new[] { ("5 minutes", 5), ("10 minutes", 10), ("15 minutes", 15), ("30 minutes", 30), ("1 hour", 60), ("3 hours", 180), ("1 day", 1440) })
        {
            var item = new MenuItem { Header = label };
            item.Click += (_, _) => Snooze(minutes);
            menu.Items.Add(item);
        }
        menu.IsOpen = true;
    }

    void Done_Click(object sender, RoutedEventArgs e)
    {
        e.Handled = true;
        if (_ringing is not { } r) return;
        _reminders.Complete(r, DateTime.Now);
        CheckAlarms();
    }
}
