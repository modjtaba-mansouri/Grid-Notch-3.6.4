using System.IO;
using System.Windows.Media;

namespace EasyNotch.Services;

/// <summary>Plays the alarm: the user's own file, else a built-in tone.</summary>
public sealed class AlarmSound
{
    readonly MediaPlayer _player = new();
    bool _loop;

    public AlarmSound()
    {
        _player.MediaEnded += (_, _) => { if (_loop) { _player.Position = TimeSpan.Zero; _player.Play(); } };
        _player.MediaFailed += (_, _) => System.Media.SystemSounds.Exclamation.Play();
    }

    public void Play(string sound, string file, bool loop)
    {
        Stop();
        try
        {
            if (file.Length == 0 || !File.Exists(file)) file = BuiltIn(sound);
        }
        catch (Exception e) when (e is IOException or UnauthorizedAccessException)
        {
            System.Media.SystemSounds.Exclamation.Play();
            return;
        }
        _loop = loop;
        _player.Open(new Uri(file));
        _player.Play();
    }

    static string BuiltIn(string sound)
    {
        if (!Core.Tones.Names.Contains(sound)) sound = Core.Tones.Default;
        var folder = Path.Combine(Settings.Dir, "sounds");
        var path = Path.Combine(folder, sound + ".wav");
        if (!File.Exists(path))
        {
            Directory.CreateDirectory(folder);
            File.WriteAllBytes(path, Core.Tones.Wav(sound));
        }
        return path;
    }

    public void Stop()
    {
        _loop = false;
        _player.Stop();
        _player.Close();
    }
}
