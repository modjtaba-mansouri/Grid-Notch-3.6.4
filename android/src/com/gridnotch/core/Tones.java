package com.gridnotch.core;

/** The alarm sounds of the Windows app (generated from Core/Tones.cs). */
public final class Tones {
    private static final int RATE = 22050;

    private static final class Tone {
        final String name; final int wave; final double decay, total; final double[][] notes;
        Tone(String name, int wave, double decay, double total, double[][] notes) {
            this.name = name; this.wave = wave; this.decay = decay; this.total = total; this.notes = notes;
        }
    }

    private static final Tone[] ALL = {
        new Tone("Classic beep", 1, 0.0, 1.4, new double[][]{{880.0,0.0,0.12,0}, {880.0,0.2,0.12,0}, {880.0,0.4,0.12,0}, {880.0,0.6,0.12,0}}),
        new Tone("Digital", 1, 0.0, 1.3, new double[][]{{1568.0,0.0,0.07,0}, {2093.0,0.1,0.07,0}, {1568.0,0.2,0.07,0}, {2093.0,0.3,0.07,0}, {1568.0,0.4,0.07,0}, {2093.0,0.5,0.07,0}}),
        new Tone("Soft chime", 0, 3.0, 2.4, new double[][]{{784.0,0.0,1.3,0}, {659.0,0.35,1.3,0}, {523.0,0.7,1.3,0}}),
        new Tone("Bell", 2, 2.5, 2.4, new double[][]{{660.0,0.0,2.2,0}}),
        new Tone("Marimba", 0, 9.0, 1.8, new double[][]{{523.0,0.0,0.5,0}, {659.0,0.16,0.5,0}, {784.0,0.32,0.5,0}, {1047.0,0.48,0.5,0}, {784.0,0.64,0.5,0}, {659.0,0.8,0.5,0}}),
        new Tone("Harp", 0, 4.0, 2.4, new double[][]{{262.0,0.0,1.4,0}, {330.0,0.09,1.4,0}, {392.0,0.18,1.4,0}, {523.0,0.27,1.4,0}, {659.0,0.36,1.4,0}, {784.0,0.45,1.4,0}, {1047.0,0.54,1.4,0}}),
        new Tone("Rising", 0, 1.0, 1.9, new double[][]{{440.0,0.0,0.3,0}, {554.0,0.25,0.3,0}, {659.0,0.5,0.3,0}, {880.0,0.75,0.3,0}, {1109.0,1.0,0.3,0}, {1319.0,1.25,0.3,0}}),
        new Tone("Pulse", 0, 0.0, 1.5, new double[][]{{620.0,0.0,0.18,0}, {620.0,0.3,0.18,0}, {620.0,0.6,0.18,0}, {620.0,0.9,0.18,0}}),
        new Tone("Siren", 0, 0.0, 2.0, new double[][]{{500.0,0.0,0.5,950.0}, {950.0,0.5,0.5,500.0}, {500.0,1.0,0.5,950.0}, {950.0,1.5,0.5,500.0}}),
        new Tone("Radar", 0, 5.0, 2.0, new double[][]{{1200.0,0.0,0.6,900.0}, {1200.0,0.8,0.6,900.0}}),
        new Tone("Birdsong", 0, 2.0, 1.8, new double[][]{{2200.0,0.0,0.12,3200.0}, {2600.0,0.18,0.1,3400.0}, {3000.0,0.34,0.16,2100.0}, {2200.0,0.9,0.12,3200.0}, {2600.0,1.08,0.1,3400.0}}),
        new Tone("Gentle", 0, 1.5, 3.0, new double[][]{{392.0,0.0,1.4,0}, {494.0,0.7,1.4,0}, {587.0,1.4,1.5,0}}),
        new Tone("Doorbell", 2, 3.0, 2.2, new double[][]{{659.0,0.0,0.9,0}, {523.0,0.6,1.5,0}}),
        new Tone("Urgent", 1, 0.0, 1.2, new double[][]{{1760.0,0.0,0.09,0}, {1245.0,0.12,0.09,0}, {1760.0,0.24,0.09,0}, {1245.0,0.36,0.09,0}, {1760.0,0.48,0.09,0}, {1245.0,0.6,0.09,0}, {1760.0,0.72,0.09,0}, {1245.0,0.84,0.09,0}}),
        new Tone("Arcade", 1, 2.0, 1.2, new double[][]{{523.0,0.0,0.09,0}, {659.0,0.08,0.09,0}, {784.0,0.16,0.09,0}, {1047.0,0.24,0.09,0}, {784.0,0.32,0.09,0}, {1047.0,0.4,0.09,0}, {1319.0,0.48,0.09,0}}),
        new Tone("Zen bowl", 2, 1.2, 3.5, new double[][]{{220.0,0.0,3.4,0}})
    };

    public static String[] names() {
        String[] n = new String[ALL.length];
        for (int i = 0; i < ALL.length; i++) n[i] = ALL[i].name;
        return n;
    }

    /** A 16-bit mono WAV; an unknown name gives "Soft chime". */
    public static byte[] wav(String name) {
        Tone tone = ALL[2];
        for (Tone t : ALL) if (t.name.equals(name)) tone = t;
        double[] mix = new double[(int) (tone.total * RATE)];
        for (double[] n : tone.notes) {
            double phase = 0;
            int from = (int) (n[1] * RATE), count = (int) (n[2] * RATE);
            for (int i = 0; i < count && from + i < mix.length; i++) {
                double x = i / (double) RATE;
                double f = n[3] > 0 ? n[0] + (n[3] - n[0]) * i / count : n[0];
                phase += 2 * Math.PI * f / RATE;
                double v = tone.wave == 1 ? (Math.sin(phase) >= 0 ? 0.5 : -0.5)
                        : tone.wave == 2 ? Math.sin(phase) + 0.5 * Math.sin(phase * 2.76) + 0.25 * Math.sin(phase * 5.4)
                        : Math.sin(phase);
                double edge = Math.min(1, Math.min(x / 0.008, (n[2] - x) / 0.02));
                mix[from + i] += v * Math.max(0, edge) * Math.exp(-tone.decay * x);
            }
        }
        double peak = 1e-9;
        for (double v : mix) peak = Math.max(peak, Math.abs(v));
        byte[] out = new byte[44 + mix.length * 2];
        text(out, 0, "RIFF"); num(out, 4, 36 + mix.length * 2, 4); text(out, 8, "WAVEfmt ");
        num(out, 16, 16, 4); num(out, 20, 1, 2); num(out, 22, 1, 2); num(out, 24, RATE, 4); num(out, 28, RATE * 2, 4);
        num(out, 32, 2, 2); num(out, 34, 16, 2); text(out, 36, "data"); num(out, 40, mix.length * 2, 4);
        for (int i = 0; i < mix.length; i++) num(out, 44 + i * 2, (short) (mix[i] / peak * 29000), 2);
        return out;
    }

    private static void text(byte[] b, int at, String s) {
        for (int i = 0; i < s.length(); i++) b[at + i] = (byte) s.charAt(i);
    }

    private static void num(byte[] b, int at, int v, int bytes) {
        for (int i = 0; i < bytes; i++) b[at + i] = (byte) (v >> (8 * i));
    }
}
