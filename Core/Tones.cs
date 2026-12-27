using System.IO;

namespace EasyNotch.Core;

/// <summary>The built-in alarm sounds, synthesised so no audio files need to ship.</summary>
public static class Tones
{
    const int Rate = 22050;

    enum Wave { Sine, Square, Bell }

    /// <summary>One note: pitch, start and length in seconds, and the pitch it slides to.</summary>
    record Note(double Freq, double At, double Len, double To = 0);

    record Tone(Wave Wave, double Decay, double Total, Note[] Notes);

    static Note[] Seq(double step, double len, params double[] freqs) => freqs.Select((f, i) => new Note(f, i * step, len)).ToArray();

    static readonly Dictionary<string, Tone> All = new()
    {
        ["Classic beep"] = new(Wave.Square, 0, 1.4, Seq(0.2, 0.12, 880, 880, 880, 880)),
        ["Digital"] = new(Wave.Square, 0, 1.3, Seq(0.1, 0.07, 1568, 2093, 1568, 2093, 1568, 2093)),
        ["Soft chime"] = new(Wave.Sine, 3, 2.4, Seq(0.35, 1.3, 784, 659, 523)),
        ["Bell"] = new(Wave.Bell, 2.5, 2.4, [new(660, 0, 2.2)]),
        ["Marimba"] = new(Wave.Sine, 9, 1.8, Seq(0.16, 0.5, 523, 659, 784, 1047, 784, 659)),
        ["Harp"] = new(Wave.Sine, 4, 2.4, Seq(0.09, 1.4, 262, 330, 392, 523, 659, 784, 1047)),
        ["Rising"] = new(Wave.Sine, 1, 1.9, Seq(0.25, 0.3, 440, 554, 659, 880, 1109, 1319)),
        ["Pulse"] = new(Wave.Sine, 0, 1.5, Seq(0.3, 0.18, 620, 620, 620, 620)),
        ["Siren"] = new(Wave.Sine, 0, 2.0, [new(500, 0, 0.5, 950), new(950, 0.5, 0.5, 500), new(500, 1.0, 0.5, 950), new(950, 1.5, 0.5, 500)]),
        ["Radar"] = new(Wave.Sine, 5, 2.0, [new(1200, 0, 0.6, 900), new(1200, 0.8, 0.6, 900)]),
        ["Birdsong"] = new(Wave.Sine, 2, 1.8, [new(2200, 0, 0.12, 3200), new(2600, 0.18, 0.1, 3400), new(3000, 0.34, 0.16, 2100), new(2200, 0.9, 0.12, 3200), new(2600, 1.08, 0.1, 3400)]),
        ["Gentle"] = new(Wave.Sine, 1.5, 3.0, [new(392, 0, 1.4), new(494, 0.7, 1.4), new(587, 1.4, 1.5)]),
        ["Doorbell"] = new(Wave.Bell, 3, 2.2, [new(659, 0, 0.9), new(523, 0.6, 1.5)]),
        ["Urgent"] = new(Wave.Square, 0, 1.2, Seq(0.12, 0.09, 1760, 1245, 1760, 1245, 1760, 1245, 1760, 1245)),
        ["Arcade"] = new(Wave.Square, 2, 1.2, Seq(0.08, 0.09, 523, 659, 784, 1047, 784, 1047, 1319)),
        ["Zen bowl"] = new(Wave.Bell, 1.2, 3.5, [new(220, 0, 3.4)]),
    };

    public static IReadOnlyList<string> Names { get; } = All.Keys.ToList();
    public const string Default = "Soft chime";

    /// <summary>A 16-bit mono WAV of the named sound; an unknown name gives the default.</summary>
    public static byte[] Wav(string name)
    {
        var tone = All.TryGetValue(name, out var t) ? t : All[Default];
        var mix = new double[(int)(tone.Total * Rate)];
        foreach (var n in tone.Notes)
        {
            double phase = 0;
            int from = (int)(n.At * Rate), count = (int)(n.Len * Rate);
            for (int i = 0; i < count && from + i < mix.Length; i++)
            {
                double x = i / (double)Rate;
                double f = n.To > 0 ? n.Freq + (n.To - n.Freq) * i / count : n.Freq;
                phase += 2 * Math.PI * f / Rate;
                double v = tone.Wave switch
                {
                    Wave.Square => Math.Sin(phase) >= 0 ? 0.5 : -0.5,
                    Wave.Bell => Math.Sin(phase) + 0.5 * Math.Sin(phase * 2.76) + 0.25 * Math.Sin(phase * 5.4),
                    _ => Math.Sin(phase),
                };
                // Short fades at both ends avoid clicks.
                double edge = Math.Min(1, Math.Min(x / 0.008, (n.Len - x) / 0.02));
                mix[from + i] += v * Math.Max(0, edge) * Math.Exp(-tone.Decay * x);
            }
        }
        double peak = Math.Max(1e-9, mix.Max(Math.Abs));

        var stream = new MemoryStream();
        using (var w = new BinaryWriter(stream))
        {
            w.Write("RIFF"u8); w.Write(36 + mix.Length * 2); w.Write("WAVEfmt "u8);
            w.Write(16); w.Write((short)1); w.Write((short)1); w.Write(Rate); w.Write(Rate * 2); w.Write((short)2); w.Write((short)16);
            w.Write("data"u8); w.Write(mix.Length * 2);
            foreach (var v in mix) w.Write((short)(v / peak * 29000));
        }
        return stream.ToArray();
    }
}
