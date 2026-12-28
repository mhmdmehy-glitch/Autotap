package com.mohamed.videocheck;

import java.util.ArrayList;
import java.util.Locale;

/** ITU-R BS.1770 integrated loudness and 4x oversampled true peak. Plain Java so it can be tested off the phone. */
final class Meter {
    private static final int TAPS = 12;
    private static final double[][] FIR = new double[4][TAPS];
    static {
        for (int p = 0; p < 4; p++) {
            double sum = 0;
            for (int k = 0; k < TAPS; k++) {
                double x = k - (TAPS / 2 - 1) - p / 4.0;
                double sinc = x == 0 ? 1 : Math.sin(Math.PI * x) / (Math.PI * x);
                FIR[p][k] = sinc * (0.5 + 0.5 * Math.cos(Math.PI * x / (TAPS / 2.0)));
                sum += FIR[p][k];
            }
            for (int k = 0; k < TAPS; k++) FIR[p][k] /= sum;
        }
    }

    private final int ch, step;
    private final double[] b1, a1, b2, a2;
    private final double[][] z, hist;
    private final ArrayList<Double> parts = new ArrayList<>();
    private double acc, peak;
    private int count;

    Meter(int rate, int channels) {
        ch = channels;
        step = Math.max(1, rate / 10);
        double k = Math.tan(Math.PI * 1681.974450955533 / rate), q = 0.7071752369554196;
        double vh = Math.pow(10, 3.999843853973347 / 20), vb = Math.pow(vh, 0.4996667741545416);
        double a0 = 1 + k / q + k * k;
        b1 = new double[] { (vh + vb * k / q + k * k) / a0, 2 * (k * k - vh) / a0, (vh - vb * k / q + k * k) / a0 };
        a1 = new double[] { 2 * (k * k - 1) / a0, (1 - k / q + k * k) / a0 };
        k = Math.tan(Math.PI * 38.13547087602444 / rate);
        q = 0.5003270373238773;
        a0 = 1 + k / q + k * k;
        b2 = new double[] { 1, -2, 1 };
        a2 = new double[] { 2 * (k * k - 1) / a0, (1 - k / q + k * k) / a0 };
        z = new double[ch][4];
        hist = new double[ch][TAPS];
    }

    /** interleaved samples in [-1, 1] */
    void add(float[] s, int n) {
        for (int i = 0; i + ch <= n; i += ch) {
            for (int c = 0; c < ch; c++) {
                double x = s[i + c];
                double[] h = hist[c];
                System.arraycopy(h, 1, h, 0, TAPS - 1);
                h[TAPS - 1] = x;
                for (int p = 0; p < 4; p++) {
                    double y = 0;
                    for (int t = 0; t < TAPS; t++) y += FIR[p][t] * h[t];
                    peak = Math.max(peak, Math.abs(y));
                }
                double[] m = z[c];
                double y1 = b1[0] * x + m[0];
                m[0] = b1[1] * x - a1[0] * y1 + m[1];
                m[1] = b1[2] * x - a1[1] * y1;
                double y2 = b2[0] * y1 + m[2];
                m[2] = b2[1] * y1 - a2[0] * y2 + m[3];
                m[3] = b2[2] * y1 - a2[1] * y2;
                acc += y2 * y2;
            }
            if (++count == step) {
                parts.add(acc / step);
                acc = 0;
                count = 0;
            }
        }
    }

    private static double lufs(double power) { return -0.691 + 10 * Math.log10(power); }

    /** Integrated loudness, or -infinity for silence. */
    double integrated() {
        ArrayList<Double> blocks = new ArrayList<>();
        for (int i = 0; i + 4 <= parts.size(); i++)
            blocks.add((parts.get(i) + parts.get(i + 1) + parts.get(i + 2) + parts.get(i + 3)) / 4);
        double gate = -70;
        double result = Double.NEGATIVE_INFINITY;
        for (int pass = 0; pass < 2; pass++) {
            double sum = 0;
            int n = 0;
            for (double b : blocks) if (lufs(b) > gate) { sum += b; n++; }
            if (n == 0) return Double.NEGATIVE_INFINITY;
            result = lufs(sum / n);
            gate = Math.max(-70, result - 10);
        }
        return result;
    }

    double truePeak() { return 20 * Math.log10(peak); }

    /** Empty when the levels are within the rules. */
    static String problem(double i, double tp) {
        if (Double.isNaN(i)) return "";
        if (Double.isInfinite(i)) return "الصوت صامت أو مفيش تراك صوت";
        String r = "";
        if (i < -16 || i > -14) r = String.format(Locale.US, "مستوى الصوت %.1f LUFS والمطلوب من -16 لـ -14", i);
        if (tp > -1.5) r += (r.isEmpty() ? "" : "، ") + String.format(Locale.US, "الـ true peak ‎%.1f dB والمطلوب -1.5 أو أقل", tp);
        return r;
    }
}
