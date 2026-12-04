package dev.jun.gyeot.core;

import java.util.List;

/**
 * core/OwnerVoice (음성조작의 내 목소리만 듣기): the model's input is Kaldi's filter banks as WeSpeaker computes them (values here
 * from kaldi_native_fbank 1.23 on the same signal, 80 bins, Hamming, no dither, each bin's mean taken away), the voice in an
 * utterance is counted without the gate's moment before and pause after, the owner's profile is kept and read back, and the
 * verdict lets the owner, a lone "응" and an unchecked utterance through and drops only someone else's.
 */
public final class OwnerVoiceRegression {
    private static int checks;
    private static void check(boolean ok, String what) { checks++; if (!ok) throw new AssertionError(what); }
    private static void near(double want, double got, double within, String what) { check(Math.abs(want - got) <= within, what + ": " + got + " (wanted " + want + ")"); }

    /** The signal the reference values were computed on (tools: the same formula in Python). */
    static short[] signal(int n) {
        short[] out = new short[n]; long seed = 12345;
        for (int i = 0; i < n; i++) {
            seed = (seed * 1103515245L + 12345) & 0x7fffffffL;
            long noise = (seed % 2001) - 1000;
            double v = 8000 * Math.sin(2 * Math.PI * 220 * i / 16000) + 3000 * Math.sin(2 * Math.PI * 1250 * i / 16000 + 0.3)
                + 1500 * Math.sin(2 * Math.PI * 3100 * i / 16000) * Math.sin(2 * Math.PI * 3 * i / 16000) + noise;
            out[i] = (short) Math.max(-32768, Math.min(32767, Math.round(v)));
        }
        return out;
    }
    // {frame, bin 0, 5, 19, 40, 63, 79}, kaldi_native_fbank's values after the mean is taken away.
    private static final float[][] KALDI = {
        {0, 1.3462f, 0.0320f, 1.0318f, 0.0366f, -0.4632f, -0.2310f},
        {7, 1.1426f, -0.0149f, 0.5921f, 1.2533f, -0.4425f, 0.6024f},
        {23, 0.9915f, 0.0381f, -0.3805f, -0.3266f, -0.8994f, -0.4640f},
        {41, -2.8511f, -0.0230f, 0.6651f, -0.9308f, 0.5178f, -0.0182f},
        {57, 1.2833f, 0.0357f, 0.2653f, -1.0006f, 0.3023f, -0.1375f},
    };
    private static final int[] BINS = {0, 5, 19, 40, 63, 79};

    public static void main(String[] args) {
        // The same signal as the Python that computed the values.
        short[] x = signal(9600);
        long sum = 0; for (short s : x) sum += s;
        check(x[0] == 1379 && x[1] == 2472 && x[100] == 3721 && sum == -126414, "the reference signal: " + x[0] + " " + x[1] + " " + x[100] + " " + sum);

        float[][] f = OwnerVoice.features(x);
        check(f.length == 58 && f[0].length == OwnerVoice.BINS, "58 frames of 80: " + f.length);
        for (float[] row : KALDI) for (int k = 0; k < BINS.length; k++) near(row[k + 1], f[(int) row[0]][BINS[k]], 2e-3, "frame " + (int) row[0] + " bin " + BINS[k]);
        for (int b = 0; b < OwnerVoice.BINS; b++) { double m = 0; for (float[] r : f) m += r[b]; near(0, m / f.length, 1e-4, "bin " + b + "'s mean is taken away"); }
        check(OwnerVoice.features(new short[399]).length == 0 && OwnerVoice.features(null).length == 0, "under one frame: none");
        check(OwnerVoice.features(new short[400]).length == 1, "one frame");
        check(OwnerVoice.features(signal(16000 * 10)).length == 1 + (16000 * OwnerVoice.MOST_MS / 1000 - 400) / 160, "only the first MOST_MS");
        // Quiet frames are floored, not -infinity.
        for (float[] r : OwnerVoice.features(new short[4000])) for (float v : r) check(!Float.isNaN(v) && !Float.isInfinite(v), "silence is a number");

        // Bytes as samples, little-endian.
        short[] s = OwnerVoice.samples(new byte[]{0x01, 0x02, (byte) 0xff, (byte) 0xff, 0x00, (byte) 0x80, 0x07});
        check(s.length == 3 && s[0] == 0x0201 && s[1] == -1 && s[2] == Short.MIN_VALUE, "little-endian samples");
        check(OwnerVoice.samples(null).length == 0, "no bytes");

        // The voice in an utterance, without the gate's moment before (0.4 s) and pause after (0.8 s) in road noise.
        for (int voiced : new int[]{300, 1000, 2500}) {
            short[] u = new short[16000 * (1200 + voiced) / 1000]; long seed = 7;
            for (int i = 0; i < u.length; i++) { seed = (seed * 1103515245L + 12345) & 0x7fffffffL; u[i] = (short) ((seed % 401) - 200); }
            short[] tone = signal(16000 * voiced / 1000); for (int i = 0; i < tone.length; i++) u[6400 + i] = tone[i];
            int ms = OwnerVoice.voicedMs(u);
            near(voiced, ms, 30, "voice of " + voiced + " ms in an utterance of " + (voiced + 1200));
        }
        check(OwnerVoice.voicedMs(new short[16000]) == 0, "digital silence has no voice");
        check(OwnerVoice.voicedMs(null) == 0 && OwnerVoice.voicedMs(new short[100]) == 0, "nothing");
        check(OwnerVoice.voicedMs(signal(16000)) >= 990, "all voice");

        // Comparing voices.
        float[] a = vec(1, 0), b = vec(0, 1), ab = vec(1, 1);
        near(1, OwnerVoice.cosine(a, a), 1e-9, "same"); near(0, OwnerVoice.cosine(a, b), 1e-9, "apart"); near(Math.sqrt(0.5), OwnerVoice.cosine(a, ab), 1e-6, "between");
        check(Double.isNaN(OwnerVoice.cosine(a, new float[3])) && Double.isNaN(OwnerVoice.cosine(a, new float[OwnerVoice.DIM])) && Double.isNaN(OwnerVoice.cosine(null, a)), "no comparison");
        check(OwnerVoice.unit(new float[OwnerVoice.DIM]) == null && OwnerVoice.unit(null) == null, "zero has no direction");
        float[] c = OwnerVoice.centre(List.of(vec(10, 0), vec(0, 1)));
        near(OwnerVoice.cosine(c, ab), 1, 1e-6, "the centre weighs each sentence alike, whatever its length");
        check(OwnerVoice.centre(List.of()) == null && OwnerVoice.centre(List.of(new float[OwnerVoice.DIM])) == null, "no centre");
        near(1, OwnerVoice.agreement(List.of(vec(1, 0.1f), vec(1, 0), vec(1, -0.1f))), 0.02, "three alike agree");
        check(OwnerVoice.agreement(List.of(vec(1, 0.1f), vec(1, 0), vec(0, 1))) < OwnerVoice.AGREE, "one other voice among three does not agree");
        near(1, OwnerVoice.agreement(List.of(vec(1, 0))), 0, "one sentence agrees with itself");

        // The owner's profile, kept and read back; a broken or partial one is not ready.
        OwnerVoice.Profile none = OwnerVoice.Profile.empty();
        check(!none.ready() && none.centre() == null, "no profile");
        OwnerVoice.Profile two = new OwnerVoice.Profile(List.of(vec(1, 0), vec(1, 0.1f)));
        check(!two.ready(), "two sentences of three: not ready");
        OwnerVoice.Profile me = new OwnerVoice.Profile(List.of(vec(1, 0.1f), vec(1, 0), vec(1, -0.1f)));
        check(me.ready(), "three sentences: ready");
        OwnerVoice.Profile back = OwnerVoice.Profile.read(me.json());
        check(back.ready() && back.enrolled().size() == 3, "read back: " + me.json().length());
        near(1, OwnerVoice.cosine(back.centre(), me.centre()), 1e-6, "the same centre");
        check(OwnerVoice.Profile.read("").enrolled().isEmpty() && OwnerVoice.Profile.read("{broken").enrolled().isEmpty() && OwnerVoice.Profile.read(null).enrolled().isEmpty(), "nothing kept");
        check(OwnerVoice.Profile.read("{\"enrolled\":[[1,2,3],[0.5]]}").enrolled().isEmpty(), "other sizes are dropped");
        check(!OwnerVoice.Profile.read(new OwnerVoice.Profile(List.of(new float[OwnerVoice.DIM], vec(1, 0), vec(1, 0))).json()).ready(), "a zero vector is dropped");

        // How strict: the levels, read and said.
        check(OwnerVoice.threshold(OwnerVoice.Level.LOOSE) < OwnerVoice.threshold(OwnerVoice.Level.NORMAL) && OwnerVoice.threshold(OwnerVoice.Level.NORMAL) < OwnerVoice.threshold(OwnerVoice.Level.STRICT), "looser to stricter");
        near(0.30, OwnerVoice.threshold(OwnerVoice.Level.NORMAL), 1e-9, "보통 is 0.30");
        check(OwnerVoice.level("NORMAL") == OwnerVoice.Level.NORMAL && OwnerVoice.level("strict") == OwnerVoice.Level.STRICT && OwnerVoice.level("") == OwnerVoice.Level.OFF
            && OwnerVoice.level(null) == OwnerVoice.Level.OFF && OwnerVoice.level("loud") == OwnerVoice.Level.OFF, "levels read");
        check(OwnerVoice.LEVELS.size() == 4 && OwnerVoice.LEVELS.get(0) == OwnerVoice.Level.OFF, "끔 first");
        for (OwnerVoice.Level l : OwnerVoice.LEVELS) check(!OwnerVoice.label(l).isBlank(), "a label for " + l);

        // The verdict.
        float[] mine = OwnerVoice.unit(vec(1, 0.05f)), theirs = OwnerVoice.unit(vec(0.2f, 1));
        OwnerVoice.Verdict v = OwnerVoice.judge(me, mine, 1500, OwnerVoice.Level.NORMAL);
        check(v.who() == OwnerVoice.Who.OWNER && v.passes(), "the owner: " + v);
        v = OwnerVoice.judge(me, theirs, 1500, OwnerVoice.Level.NORMAL);
        check(v.who() == OwnerVoice.Who.OTHER && !v.passes(), "someone else is dropped: " + v);
        v = OwnerVoice.judge(me, theirs, OwnerVoice.MIN_VOICED_MS - 10, OwnerVoice.Level.NORMAL);
        check(v.who() == OwnerVoice.Who.SHORT && v.passes(), "a lone 응 is too short to tell: it goes through: " + v);
        check(OwnerVoice.judge(me, theirs, 1500, OwnerVoice.Level.OFF).who() == OwnerVoice.Who.UNCHECKED, "off: not checked");
        check(OwnerVoice.judge(none, theirs, 1500, OwnerVoice.Level.STRICT).passes() && OwnerVoice.judge(two, theirs, 1500, OwnerVoice.Level.STRICT).passes(), "no profile: everything goes through");
        check(OwnerVoice.judge(me, null, 1500, OwnerVoice.Level.STRICT).passes(), "the model could not run: it goes through");
        check(OwnerVoice.judge(me, new float[OwnerVoice.DIM], 1500, OwnerVoice.Level.STRICT).passes(), "a zero voice goes through (not checked)");
        // Near the line: loose lets it through, strict does not.
        float[] between = OwnerVoice.unit(vec(1, 2.9f)); double bs = OwnerVoice.cosine(me.centre(), between);
        check(bs >= 0.22 && bs < 0.40, "a voice between the lines: " + bs);
        check(OwnerVoice.judge(me, between, 1500, OwnerVoice.Level.LOOSE).passes() && !OwnerVoice.judge(me, between, 1500, OwnerVoice.Level.STRICT).passes(), "loose lets it, strict not");

        // The phone log.
        String owner = OwnerVoice.line(OwnerVoice.judge(me, mine, 1400, OwnerVoice.Level.NORMAL));
        check(owner.contains("내 목소리") && owner.contains("기준 0.30") && owner.contains("1.4초"), owner);
        String other = OwnerVoice.line(OwnerVoice.judge(me, theirs, 2000, OwnerVoice.Level.NORMAL));
        check(other.contains("무시함") && other.contains("2.0초"), other);
        check(OwnerVoice.line(OwnerVoice.judge(me, theirs, 300, OwnerVoice.Level.NORMAL)).contains("짧아서"), "short line");
        check(OwnerVoice.line(OwnerVoice.unchecked()).isEmpty(), "no line when not checked");

        // The model: pinned to one revision, size and fingerprint; credited.
        check(OwnerVoice.MODEL_URL.startsWith("https://huggingface.co/Wespeaker/wespeaker-voxceleb-resnet34-LM/resolve/") && OwnerVoice.MODEL_URL.endsWith("/" + OwnerVoice.MODEL_FILE)
            && OwnerVoice.MODEL_URL.matches(".*/resolve/[0-9a-f]{40}/.*"), "a pinned revision, not main: " + OwnerVoice.MODEL_URL);
        check(OwnerVoice.MODEL_SHA256.matches("[0-9a-f]{64}") && OwnerVoice.MODEL_BYTES == 26_530_309L, "size and SHA-256");
        check(OwnerVoice.CREDIT.contains("CC BY 4.0") && OwnerVoice.CREDIT.contains("WeSpeaker"), "credited");
        check(OwnerVoice.LINES.length == 3, "three sentences to read");
        for (String line : OwnerVoice.LINES) check(line.length() >= 15 && line.length() <= 40, "a sentence of about three seconds: " + line);
        System.out.println("OwnerVoiceRegression OK · " + checks + " checks");
    }
    /** A voice of DIM numbers pointing along two axes (the rest small and fixed). */
    private static float[] vec(float x, float y) {
        float[] v = new float[OwnerVoice.DIM]; v[0] = x; v[1] = y;
        return v;
    }
}
