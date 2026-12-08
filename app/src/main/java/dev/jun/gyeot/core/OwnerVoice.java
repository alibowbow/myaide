package dev.jun.gyeot.core;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import org.json.JSONArray;
import org.json.JSONObject;

/**
 * 음성조작's 내 목소리만 듣기: a spoken command counts only when it is the owner's voice. A neural speaker model (WeSpeaker
 * ResNet34-LM, trained on VoxCeleb, CC BY 4.0) turns what was said into a voice's 256 numbers; the owner reads a few sentences
 * once (enrolled, their mean kept on the phone), and each utterance is compared with it by cosine. The model is not in the APK:
 * it is downloaded once when the user turns this on, from the model's own page at a pinned revision, and kept only when its
 * size and SHA-256 are the ones written here; ONNX Runtime runs it on the phone (OwnerVoiceModel). This class is the pure part:
 * the model's input (Kaldi filter banks as WeSpeaker computes them: 80 mel bins, 25 ms frames every 10 ms, Hamming window,
 * pre-emphasis 0.97, per-frame DC removal, no dither, then each bin's mean over the utterance taken away; checked against
 * kaldi_native_fbank in tools/OwnerVoiceRegression), how much voice an utterance holds, the owner's profile, and the verdict.
 *
 * Measured on Zeroth Korean's test speakers (10 speakers, 457 sentences; 3 sentences of 4 s to enroll; 20 others each, cut
 * to what a command is): owner's 1.5 s commands score 0.69 on average, other people's 0.15 (their highest 1 % from 0.44); in
 * pink noise 10 dB under the voice, 0.52 against 0.13. NORMAL (0.30) let 0.5 % of the owner's clean 1.5 s commands go and
 * about 13 % of other people's (Korean news readers on one kind of microphone, nearer than a radio through a car's speakers);
 * STRICT (0.40) 1 % and 2 %, but 18 % of the owner's in 10 dB noise. Under MIN_VOICED_MS of voice (a lone "응") the score
 * is too unsure to drop anything: it goes through as before. Without the model or a profile nothing is checked.
 */
public final class OwnerVoice {
    private OwnerVoice() {}

    // ── the model (downloaded once, pinned) ──
    public static final String MODEL_URL = "https://huggingface.co/Wespeaker/wespeaker-voxceleb-resnet34-LM/resolve/f0c48c298fd835726c27956a5d617bad7115627e/voxceleb_resnet34_LM.onnx";
    public static final long MODEL_BYTES = 26_530_309L;
    public static final String MODEL_SHA256 = "7bb2f06e9df17cdf1ef14ee8a15ab08ed28e8d0ef5054ee135741560df2ec068";
    public static final String MODEL_FILE = "voxceleb_resnet34_LM.onnx";
    /** Its input and output names: feats [1, frames, 80] → embs [1, 256]. */
    public static final String INPUT = "feats", OUTPUT = "embs";
    public static final int DIM = 256;
    /** Said where the model is credited (CC BY 4.0). */
    public static final String CREDIT = "목소리 모델: WeSpeaker ResNet34-LM (VoxCeleb으로 학습, CC BY 4.0)";

    /** Runs the model on one utterance's features. */
    public interface Embedder { float[] embed(float[][] features) throws Exception; }

    // ── how strict ──
    public enum Level { OFF, LOOSE, NORMAL, STRICT }
    public static final List<Level> LEVELS = List.of(Level.OFF, Level.LOOSE, Level.NORMAL, Level.STRICT);
    public static double threshold(Level level) {
        return switch (level) { case LOOSE -> 0.22; case STRICT -> 0.40; default -> 0.30; };
    }
    public static Level level(String saved) {
        for (Level l : LEVELS) if (l.name().equalsIgnoreCase(saved == null ? "" : saved.strip())) return l;
        return Level.OFF;
    }
    public static String label(Level level) {
        return switch (level) { case OFF -> "끔"; case LOOSE -> "느슨하게"; case NORMAL -> "보통"; case STRICT -> "엄격하게"; };
    }
    /** Under this much voice the score is too unsure to drop an utterance (a lone "응" is about 0.3 s). */
    public static final int MIN_VOICED_MS = 700;
    /** Each enrolled sentence holds at least this much voice. */
    public static final int ENROLL_VOICED_MS = 1500;
    /** The longest stretch used (a longer one is a radio host more than a command): its first seconds. */
    public static final int MOST_MS = 8000;
    /** The enrolled sentences agree: each one's cosine with the others' mean at least this (same voice ~0.7, another ~0.2). */
    public static final double AGREE = 0.40;
    /** The sentences read to enroll: about three seconds each, many sounds, the way commands are said. */
    public static final String[] LINES = {
        "다음 곡 틀어 주고, 소리 조금만 줄여 줘.",
        "집으로 가는 길 안내해 주고, 도착 시간 알려 줘.",
        "유튜브 뮤직 열어서 한로로 노래 틀어 줘."
    };

    // ── the model's input ──
    public static final int RATE = 16000, BINS = 80;
    private static final int LEN = 400, SHIFT = 160, FFT = 512;
    private static final double[] WINDOW = new double[LEN];
    private static final double[][] MEL = new double[BINS][];
    private static final int[] MEL_START = new int[BINS];
    static {
        for (int i = 0; i < LEN; i++) WINDOW[i] = 0.54 - 0.46 * Math.cos(2 * Math.PI * i / (LEN - 1));
        double low = mel(20), high = mel(RATE / 2.0), delta = (high - low) / (BINS + 1);
        int bins = FFT / 2;
        for (int b = 0; b < BINS; b++) {
            double left = low + b * delta, center = low + (b + 1) * delta, right = low + (b + 2) * delta;
            int first = -1, last = -1; double[] w = new double[bins];
            for (int i = 0; i < bins; i++) {
                double m = mel(i * (double) RATE / FFT);
                if (m > left && m < right) { w[i] = m <= center ? (m - left) / (center - left) : (right - m) / (right - center); if (first < 0) first = i; last = i; }
            }
            MEL_START[b] = Math.max(0, first);
            MEL[b] = first < 0 ? new double[0] : java.util.Arrays.copyOfRange(w, first, last + 1);
        }
    }
    private static double mel(double f) { return 1127.0 * Math.log(1 + f / 700.0); }

    /** 16-bit little-endian mono bytes as samples. */
    public static short[] samples(byte[] pcm) {
        if (pcm == null) return new short[0];
        short[] out = new short[pcm.length / 2];
        for (int i = 0; i < out.length; i++) out[i] = (short) ((pcm[2 * i] & 0xff) | (pcm[2 * i + 1] << 8));
        return out;
    }

    /** The model's input for 16 kHz mono speech: one row of 80 per 10 ms (the first MOST_MS), each bin's mean taken away. */
    public static float[][] features(short[] pcm) {
        int length = pcm == null ? 0 : Math.min(pcm.length, RATE / 1000 * MOST_MS);
        int n = length < LEN ? 0 : 1 + (length - LEN) / SHIFT;
        float[][] out = new float[n][BINS];
        double[] re = new double[FFT], im = new double[FFT], frame = new double[LEN];
        for (int f = 0; f < n; f++) {
            double mean = 0;
            for (int i = 0; i < LEN; i++) { frame[i] = pcm[f * SHIFT + i]; mean += frame[i]; }
            mean /= LEN;
            for (int i = 0; i < LEN; i++) frame[i] -= mean;
            for (int i = LEN - 1; i > 0; i--) frame[i] -= 0.97 * frame[i - 1];
            frame[0] -= 0.97 * frame[0];
            java.util.Arrays.fill(re, 0); java.util.Arrays.fill(im, 0);
            for (int i = 0; i < LEN; i++) re[i] = frame[i] * WINDOW[i];
            fft(re, im);
            for (int b = 0; b < BINS; b++) {
                double e = 0; double[] w = MEL[b]; int s = MEL_START[b];
                for (int k = 0; k < w.length; k++) { int i = s + k; e += w[k] * (re[i] * re[i] + im[i] * im[i]); }
                out[f][b] = (float) Math.log(Math.max(e, 1.1920928955078125e-07));
            }
        }
        for (int b = 0; b < BINS; b++) {
            double m = 0; for (int f = 0; f < n; f++) m += out[f][b];
            m /= Math.max(1, n);
            for (int f = 0; f < n; f++) out[f][b] -= (float) m;
        }
        return out;
    }
    private static void fft(double[] re, double[] im) {
        int n = re.length;
        for (int i = 1, j = 0; i < n; i++) {
            int bit = n >> 1; for (; (j & bit) != 0; bit >>= 1) j ^= bit; j ^= bit;
            if (i < j) { double t = re[i]; re[i] = re[j]; re[j] = t; t = im[i]; im[i] = im[j]; im[j] = t; }
        }
        for (int len = 2; len <= n; len <<= 1) {
            double ang = -2 * Math.PI / len, wr = Math.cos(ang), wi = Math.sin(ang);
            for (int i = 0; i < n; i += len) {
                double cr = 1, ci = 0;
                for (int k = 0; k < len / 2; k++) {
                    int a = i + k, b = a + len / 2;
                    double tr = re[b] * cr - im[b] * ci, ti = re[b] * ci + im[b] * cr;
                    re[b] = re[a] - tr; im[b] = im[a] - ti; re[a] += tr; im[a] += ti;
                    double nr = cr * wr - ci * wi; ci = cr * wi + ci * wr; cr = nr;
                }
            }
        }
    }

    /**
     * How much voice the stretch holds (ms): its 10 ms frames at least 6 dB over its quietest tenth and within 30 dB of its
     * loudest (within 6 dB of the loudest always: a stretch that is all voice), and never under QUIETEST (−60 dBFS). The voice gate sends the moment before a voice
     * and the pause after it too; this counts only the voice.
     */
    private static final double QUIETEST = 30;
    public static int voicedMs(short[] pcm) {
        int n = pcm == null ? 0 : pcm.length / SHIFT;
        if (n == 0) return 0;
        double[] e = new double[n];
        for (int f = 0; f < n; f++) {
            double sum = 0; for (int i = 0; i < SHIFT; i++) { double x = pcm[f * SHIFT + i]; sum += x * x; }
            e[f] = 10 * Math.log10(sum / SHIFT + 1);
        }
        double[] sorted = e.clone(); java.util.Arrays.sort(sorted);
        double floor = sorted[(int) Math.floor(0.1 * (n - 1))], peak = sorted[n - 1], at = Math.max(QUIETEST, Math.min(Math.max(floor + 6, peak - 30), peak - 6));
        int voiced = 0; for (double v : e) if (v >= at) voiced++;
        return voiced * 10;
    }

    // ── comparing voices ──
    public static float[] unit(float[] v) {
        if (v == null) return null;
        double s = 0; for (float x : v) s += (double) x * x;
        if (s <= 0 || Double.isNaN(s)) return null;
        double n = Math.sqrt(s); float[] out = new float[v.length];
        for (int i = 0; i < v.length; i++) out[i] = (float) (v[i] / n);
        return out;
    }
    public static double cosine(float[] a, float[] b) {
        if (a == null || b == null || a.length != b.length) return Double.NaN;
        double dot = 0, x = 0, y = 0;
        for (int i = 0; i < a.length; i++) { dot += (double) a[i] * b[i]; x += (double) a[i] * a[i]; y += (double) b[i] * b[i]; }
        return x == 0 || y == 0 ? Double.NaN : dot / Math.sqrt(x * y);
    }
    /** The mean of unit vectors, made unit again (null for none). */
    public static float[] centre(List<float[]> voices) {
        float[] sum = null; int n = 0;
        for (float[] v : voices) {
            float[] u = unit(v); if (u == null || (sum != null && u.length != sum.length)) continue;
            if (sum == null) sum = new float[u.length];
            for (int i = 0; i < u.length; i++) sum[i] += u[i];
            n++;
        }
        return n == 0 ? null : unit(sum);
    }
    /** How the enrolled sentences agree: the lowest cosine of one with the others' mean (1 for fewer than two). */
    public static double agreement(List<float[]> voices) {
        double worst = 1;
        for (int i = 0; i < voices.size(); i++) {
            List<float[]> others = new ArrayList<>(voices); float[] one = others.remove(i);
            if (others.isEmpty()) continue;
            double c = cosine(centre(others), one);
            worst = Math.min(worst, Double.isNaN(c) ? -1 : c);
        }
        return worst;
    }

    /** The owner's voice: one 256-number vector per sentence read. Kept on the phone only (not in backups). */
    public record Profile(List<float[]> enrolled) {
        public Profile { enrolled = enrolled == null ? List.of() : List.copyOf(enrolled); }
        public static Profile empty() { return new Profile(List.of()); }
        public boolean ready() { return enrolled.size() >= LINES.length && centre() != null; }
        public float[] centre() { return OwnerVoice.centre(enrolled); }
        public String json() {
            JSONArray all = new JSONArray();
            try {
                for (float[] v : enrolled) { JSONArray a = new JSONArray(); for (float x : v) a.put((double) x); all.put(a); }
                return new JSONObject().put("v", 1).put("dim", DIM).put("enrolled", all).toString();
            } catch (Exception unwritable) { return "{}"; }
        }
        public static Profile read(String saved) {
            try {
                JSONObject o = new JSONObject(saved == null || saved.isBlank() ? "{}" : saved);
                JSONArray all = o.optJSONArray("enrolled"); List<float[]> out = new ArrayList<>();
                for (int i = 0; all != null && i < all.length(); i++) {
                    JSONArray a = all.optJSONArray(i); if (a == null || a.length() != DIM) continue;
                    float[] v = new float[DIM]; for (int k = 0; k < DIM; k++) v[k] = (float) a.optDouble(k, 0);
                    if (unit(v) != null) out.add(v);
                }
                return new Profile(out);
            } catch (Exception unreadable) { return empty(); }
        }
    }

    /** Who said it: the owner, too little voice to tell, someone else, or not checked (no model, no profile, it failed). */
    public enum Who { OWNER, SHORT, OTHER, UNCHECKED }
    public record Verdict(Who who, double score, int voicedMs, double threshold) {
        /** The words go on (everything but someone else). */
        public boolean passes() { return who != Who.OTHER; }
    }
    public static Verdict unchecked() { return new Verdict(Who.UNCHECKED, Double.NaN, 0, Double.NaN); }
    /** The verdict on one utterance's voice (null voice: the model could not run). */
    public static Verdict judge(Profile owner, float[] voice, int voicedMs, Level level) {
        if (level == null || level == Level.OFF || owner == null || !owner.ready() || voice == null) return unchecked();
        double t = threshold(level), score = cosine(owner.centre(), voice);
        if (Double.isNaN(score)) return new Verdict(Who.UNCHECKED, score, voicedMs, t);
        if (score >= t) return new Verdict(Who.OWNER, score, voicedMs, t);
        if (voicedMs < MIN_VOICED_MS) return new Verdict(Who.SHORT, score, voicedMs, t);
        return new Verdict(Who.OTHER, score, voicedMs, t);
    }
    /**
     * Where an utterance that did not pass whole is scored again (2026-12-09 02:34:40: "내비게이션 종료해줘." scored 0.03 over 7.7 s
     * of voice, most of it the navigation's own sentence before 준's words): the last PART_MS, then each PART_MS one HOP_MS earlier,
     * PARTS at most, as sample ranges [from, to). None for an utterance with less than PART_FROM_MS of voice.
     */
    public static List<int[]> parts(int samples, int voicedMs) {
        List<int[]> out = new ArrayList<>();
        if (voicedMs < PART_FROM_MS) return out;
        int size = PART_MS * RATE / 1000, hop = HOP_MS * RATE / 1000;
        for (int end = samples; end - size >= 0 && out.size() < PARTS; end -= hop) out.add(new int[]{end - size, end});
        return out;
    }
    public static final int PART_MS = 2000, HOP_MS = 1000, PARTS = 3, PART_FROM_MS = 3000;
    /** The phone log's line for a verdict: "  · 음성조작 · 내 목소리 0.62 (기준 0.30 · 목소리 1.4초)". */
    public static String line(Verdict v) {
        String s = String.format(Locale.ROOT, "%.2f", v.score()), t = String.format(Locale.ROOT, "%.2f", v.threshold()), sec = String.format(Locale.ROOT, "%.1f", v.voicedMs() / 1000.0);
        return switch (v.who()) {
            case OWNER -> "  · 음성조작 · 내 목소리 " + s + " (기준 " + t + " · 목소리 " + sec + "초)";
            case SHORT -> "  · 음성조작 · 짧아서 목소리를 가리지 않음 " + s + " (목소리 " + sec + "초)";
            case OTHER -> "  · 음성조작 · 내 목소리가 아니라 무시함 " + s + " (기준 " + t + " · 목소리 " + sec + "초)";
            case UNCHECKED -> "";
        };
    }
}
