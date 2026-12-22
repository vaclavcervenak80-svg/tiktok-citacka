package sk.vasek.vaskovhlas;

/**
 * Gives the base voice its unique character: pitch shift (resample + WSOLA
 * time-stretch so duration is preserved), gentle EQ (warmth / presence /
 * clarity), mild harmonic saturation and soft compression with a limiter.
 * Intelligibility first: all changes are moderate. Pure Java, testable.
 * Audio is mono PCM16.
 */
public final class AudioTransform {
    private AudioTransform() {}

    public static short[] process(short[] in, int sampleRate, VoicePreset preset,
                                  double pitchMultiplier, double warmOffsetDb,
                                  double clarityOffsetDb) {
        if (in == null || in.length == 0) return new short[0];
        double pitch = clamp(preset.pitchFactor * pitchMultiplier, 0.5, 1.8);
        float[] x = toFloat(in);
        if (Math.abs(pitch - 1.0) > 0.01) {
            x = pitchShift(x, pitch);
        }
        x = biquad(x, lowShelf(sampleRate, 200, preset.warmDb + warmOffsetDb));
        x = biquad(x, peaking(sampleRate, 3000, 0.9, preset.presenceDb));
        x = biquad(x, highShelf(sampleRate, 6000, preset.clarityDb + clarityOffsetDb));
        x = saturate(x, preset.saturation);
        x = compress(x, sampleRate);
        return toShort(x);
    }

    /** Same character processing for float samples from the AI voice. */
    public static short[] processFloat(float[] in, int sampleRate,
                                       VoicePreset preset, double pitchMultiplier,
                                       double warmOffsetDb, double clarityOffsetDb) {
        if (in == null || in.length == 0) return new short[0];
        double pitch = clamp(preset.pitchFactor * pitchMultiplier, 0.5, 1.8);
        float[] x = in.clone();
        if (Math.abs(pitch - 1.0) > 0.01) {
            x = pitchShift(x, pitch);
        }
        x = biquad(x, lowShelf(sampleRate, 200, preset.warmDb + warmOffsetDb));
        x = biquad(x, peaking(sampleRate, 3000, 0.9, preset.presenceDb));
        x = biquad(x, highShelf(sampleRate, 6000, preset.clarityDb + clarityOffsetDb));
        x = saturate(x, preset.saturation);
        x = compress(x, sampleRate);
        return toShort(x);
    }

    /**
     * Streaming version (EQ + saturation + compression with carried state)
     * for chunk-by-chunk synthesis at natural pitch. No pitch shift here.
     */
    public static final class Streaming {
        private final double[][] coeffs = new double[3][];
        private final double[][] state = new double[3][4]; // x1,x2,y1,y2
        private final double saturation;
        private final double attack;
        private final double release;
        private double env = 0;

        public Streaming(int sampleRate, VoicePreset preset,
                         double warmOffsetDb, double clarityOffsetDb) {
            coeffs[0] = lowShelf(sampleRate, 200, preset.warmDb + warmOffsetDb);
            coeffs[1] = peaking(sampleRate, 3000, 0.9, preset.presenceDb);
            coeffs[2] = highShelf(sampleRate, 6000,
                    preset.clarityDb + clarityOffsetDb);
            saturation = preset.saturation;
            attack = Math.exp(-1.0 / (0.005 * sampleRate));
            release = Math.exp(-1.0 / (0.120 * sampleRate));
        }

        public short[] process(float[] in) {
            if (in == null || in.length == 0) return new short[0];
            float[] x = in.clone();
            for (int f = 0; f < 3; f++) {
                double[] c = coeffs[f];
                double x1 = state[f][0], x2 = state[f][1];
                double y1 = state[f][2], y2 = state[f][3];
                for (int i = 0; i < x.length; i++) {
                    double v = x[i];
                    double y = c[0] * v + c[1] * x1 + c[2] * x2
                            - c[3] * y1 - c[4] * y2;
                    x[i] = (float) y;
                    x2 = x1; x1 = v; y2 = y1; y1 = y;
                }
                state[f][0] = x1; state[f][1] = x2;
                state[f][2] = y1; state[f][3] = y2;
            }
            x = saturate(x, saturation);
            double threshold = 0.45;
            double ratio = 2.5;
            for (int i = 0; i < x.length; i++) {
                double level = Math.abs(x[i]);
                double coeff = level > env ? attack : release;
                env = coeff * env + (1 - coeff) * level;
                double gain = 1.0;
                if (env > threshold) {
                    gain = Math.pow(env / threshold, (1.0 / ratio) - 1.0);
                }
                double y = x[i] * gain * 1.15;
                if (y > 0.92) y = 0.92 + 0.06 * Math.tanh((y - 0.92) / 0.06);
                if (y < -0.92) y = -0.92 - 0.06 * Math.tanh((-y - 0.92) / 0.06);
                x[i] = (float) y;
            }
            return toShort(x);
        }
    }

    // ---------- pitch shift: resample then WSOLA stretch back ----------
    static float[] pitchShift(float[] in, double factor) {
        float[] resampled = resample(in, factor);      // pitch*factor, length/factor
        return timeStretch(resampled, factor);          // length*factor, pitch kept
    }

    /** y[i] = x[i*factor]; factor>1 raises pitch and shortens. */
    static float[] resample(float[] in, double factor) {
        int outLen = Math.max(1, (int) Math.round(in.length / factor));
        float[] out = new float[outLen];
        for (int i = 0; i < outLen; i++) {
            double pos = i * factor;
            int idx = (int) pos;
            double frac = pos - idx;
            float a = in[Math.min(idx, in.length - 1)];
            float b = in[Math.min(idx + 1, in.length - 1)];
            out[i] = (float) (a + (b - a) * frac);
        }
        return out;
    }

    /**
     * WSOLA time-stretch. stretch>1 makes audio longer (slower),
     * stretch<1 shorter, pitch unchanged.
     */
    static float[] timeStretch(float[] in, double stretch) {
        if (in.length < 2048 || Math.abs(stretch - 1.0) < 0.01) {
            // too short for WSOLA windows: simple linear resample of length
            int outLen = Math.max(1, (int) Math.round(in.length * stretch));
            float[] out = new float[outLen];
            for (int i = 0; i < outLen; i++) {
                double pos = i / stretch;
                int idx = Math.min((int) pos, in.length - 1);
                double frac = pos - (int) pos;
                float a = in[idx];
                float b = in[Math.min(idx + 1, in.length - 1)];
                out[i] = (float) (a + (b - a) * frac);
            }
            return out;
        }
        final int win = 1024;
        final int synthHop = 256;
        final int tolerance = 256;
        double analysisHop = synthHop / stretch;
        int outLen = (int) Math.round(in.length * stretch);
        float[] out = new float[outLen + win];
        float[] window = new float[win];
        for (int i = 0; i < win; i++) {
            window[i] = (float) (0.5 - 0.5 * Math.cos(2 * Math.PI * i / (win - 1)));
        }
        double analysisPos = 0;
        int synthPos = 0;
        boolean first = true;
        while (synthPos + win <= out.length) {
            int aPos = (int) Math.round(analysisPos);
            if (aPos + win > in.length) break;
            if (!first) {
                // WSOLA: search offset maximizing correlation with the
                // natural continuation already written to output.
                int bestOffset = 0;
                double bestCorr = -Double.MAX_VALUE;
                int searchStart = Math.max(0, aPos - tolerance);
                int searchEnd = Math.min(in.length - win, aPos + tolerance);
                int overlap = win - synthHop;
                for (int cand = searchStart; cand <= searchEnd; cand += 4) {
                    double corr = 0;
                    for (int i = 0; i < overlap; i += 2) {
                        corr += (double) out[synthPos + i] * in[cand + i];
                    }
                    if (corr > bestCorr) { bestCorr = corr; bestOffset = cand - aPos; }
                }
                aPos += bestOffset;
            }
            for (int i = 0; i < win; i++) {
                out[synthPos + i] += in[aPos + i] * window[i];
            }
            first = false;
            synthPos += synthHop;
            analysisPos += analysisHop;
        }
        // Hann with 75% overlap sums to ~1.0; trim to expected length.
        float[] result = new float[outLen];
        System.arraycopy(out, 0, result, 0, Math.min(outLen, out.length));
        // gentle fade at very start/end to avoid clicks
        int fade = Math.min(64, result.length / 2);
        for (int i = 0; i < fade; i++) {
            float g = i / (float) fade;
            result[i] *= g;
            result[result.length - 1 - i] *= g;
        }
        return result;
    }

    // ---------- EQ biquads (RBJ cookbook) ----------
    static double[] lowShelf(int sr, double freq, double gainDb) {
        double A = Math.pow(10, gainDb / 40);
        double w = 2 * Math.PI * freq / sr;
        double alpha = Math.sin(w) / 2 * Math.sqrt(2);
        double cos = Math.cos(w);
        double b0 = A * ((A + 1) - (A - 1) * cos + 2 * Math.sqrt(A) * alpha);
        double b1 = 2 * A * ((A - 1) - (A + 1) * cos);
        double b2 = A * ((A + 1) - (A - 1) * cos - 2 * Math.sqrt(A) * alpha);
        double a0 = (A + 1) + (A - 1) * cos + 2 * Math.sqrt(A) * alpha;
        double a1 = -2 * ((A - 1) + (A + 1) * cos);
        double a2 = (A + 1) + (A - 1) * cos - 2 * Math.sqrt(A) * alpha;
        return norm(b0, b1, b2, a0, a1, a2);
    }

    static double[] highShelf(int sr, double freq, double gainDb) {
        double A = Math.pow(10, gainDb / 40);
        double w = 2 * Math.PI * freq / sr;
        double alpha = Math.sin(w) / 2 * Math.sqrt(2);
        double cos = Math.cos(w);
        double b0 = A * ((A + 1) + (A - 1) * cos + 2 * Math.sqrt(A) * alpha);
        double b1 = -2 * A * ((A - 1) + (A + 1) * cos);
        double b2 = A * ((A + 1) + (A - 1) * cos - 2 * Math.sqrt(A) * alpha);
        double a0 = (A + 1) - (A - 1) * cos + 2 * Math.sqrt(A) * alpha;
        double a1 = 2 * ((A - 1) - (A + 1) * cos);
        double a2 = (A + 1) - (A - 1) * cos - 2 * Math.sqrt(A) * alpha;
        return norm(b0, b1, b2, a0, a1, a2);
    }

    static double[] peaking(int sr, double freq, double q, double gainDb) {
        double A = Math.pow(10, gainDb / 40);
        double w = 2 * Math.PI * freq / sr;
        double alpha = Math.sin(w) / (2 * q);
        double cos = Math.cos(w);
        double b0 = 1 + alpha * A;
        double b1 = -2 * cos;
        double b2 = 1 - alpha * A;
        double a0 = 1 + alpha / A;
        double a1 = -2 * cos;
        double a2 = 1 - alpha / A;
        return norm(b0, b1, b2, a0, a1, a2);
    }

    private static double[] norm(double b0, double b1, double b2,
                                 double a0, double a1, double a2) {
        return new double[]{b0 / a0, b1 / a0, b2 / a0, a1 / a0, a2 / a0};
    }

    static float[] biquad(float[] in, double[] c) {
        float[] out = new float[in.length];
        double x1 = 0, x2 = 0, y1 = 0, y2 = 0;
        for (int i = 0; i < in.length; i++) {
            double x = in[i];
            double y = c[0] * x + c[1] * x1 + c[2] * x2 - c[3] * y1 - c[4] * y2;
            out[i] = (float) y;
            x2 = x1; x1 = x; y2 = y1; y1 = y;
        }
        return out;
    }

    // ---------- saturation + compression ----------
    static float[] saturate(float[] in, double amount) {
        if (amount <= 0.01) return in;
        double k = 1.0 + amount * 1.5;
        double norm = Math.tanh(k);
        float[] out = new float[in.length];
        for (int i = 0; i < in.length; i++) {
            double wet = Math.tanh(k * in[i]) / norm;
            out[i] = (float) (in[i] * (1 - amount) + wet * amount);
        }
        return out;
    }

    /** Soft-knee-ish compressor + peak limiter, keeps speech even. */
    static float[] compress(float[] in, int sampleRate) {
        float[] out = new float[in.length];
        double threshold = 0.45;
        double ratio = 2.5;
        double attack = Math.exp(-1.0 / (0.005 * sampleRate));
        double release = Math.exp(-1.0 / (0.120 * sampleRate));
        double env = 0;
        for (int i = 0; i < in.length; i++) {
            double level = Math.abs(in[i]);
            double coeff = level > env ? attack : release;
            env = coeff * env + (1 - coeff) * level;
            double gain = 1.0;
            if (env > threshold) {
                double over = env / threshold;
                gain = Math.pow(over, (1.0 / ratio) - 1.0);
            }
            double y = in[i] * gain * 1.15; // gentle makeup
            // soft limiter
            if (y > 0.92) y = 0.92 + 0.06 * Math.tanh((y - 0.92) / 0.06);
            if (y < -0.92) y = -0.92 - 0.06 * Math.tanh((-y - 0.92) / 0.06);
            out[i] = (float) y;
        }
        return out;
    }

    static float[] toFloat(short[] in) {
        float[] out = new float[in.length];
        for (int i = 0; i < in.length; i++) out[i] = in[i] / 32768f;
        return out;
    }

    static short[] toShort(float[] in) {
        short[] out = new short[in.length];
        for (int i = 0; i < in.length; i++) {
            double v = Math.max(-1.0, Math.min(1.0, in[i]));
            out[i] = (short) Math.round(v * 32767);
        }
        return out;
    }

    static double clamp(double v, double lo, double hi) {
        return Math.max(lo, Math.min(hi, v));
    }
}
