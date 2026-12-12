package dev.jun.gyeot.core;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * The turntable's and the cassette's sound on 준's YouTube Music (준: "유튜브뮤직은 턴테이블 효과가 안돼"). With 유튜브 뮤직 chosen on
 * the LP page, its music comes out of his YouTube Music app, so none of the page's own sound reached it: a gate after the
 * page's master shut everything of the page, the crackle and the needle too. What Android lets an app do about another app's
 * sound, and what is done here:
 *   - tone: android.media.audiofx effects on YouTube Music's audio session (MODIFY_AUDIO_SETTINGS), the session's number known
 *     from its AudioEffect.ACTION_OPEN_AUDIO_EFFECT_CONTROL_SESSION broadcast; without one, the output mix (session 0) only while
 *     he chose 유튜브 뮤직, it plays and the LP page is in use (it colours every app's sound, directions too: said once), else
 *     nothing (said once). The curves below never lift any band above 0 dB, so the effect never makes it louder;
 *   - the texture (crackle, the needle, the tape's hiss and keys): the page plays it on top of YouTube Music (vinyl.js), at a
 *     level set against YouTube Music's own as the Visualizer reads it (musicDb), never louder than the page's records have it;
 *   - wow, flutter and PITCH cannot be put on another app's sound (no audiofx bends pitch): the page says so when PITCH moves.
 * Pure Java (tools/YtMusicRegression checks it); the Android side is YtMusicTone, the page vinyl.js and tape.js.
 */
public final class VinylTone {
    private VinylTone() {}
    public static final String OFF = "off", LP = "lp", TAPE = "tape";
    /** The page's word for the effect: the turntable's, the cassette's, or none. */
    public static String mode(String said) {
        String k = said == null ? "" : said.strip().toLowerCase(Locale.ROOT);
        return LP.equals(k) ? LP : TAPE.equals(k) ? TAPE : OFF;
    }

    /*
      The curves, in dB at frequencies (Hz), as a good record or a good tape sounds next to the file (not a broken one):
      the turntable: a gentle low cut under about 35 Hz (rumble filter), a little low-mid warmth (the 150 to 350 Hz band at the
      top, the rest a dB or two under it), a slight presence dip around 3 kHz, a soft roll-off above about 11 kHz;
      the cassette: narrower: a low cut too, a small bump at 100 Hz (the head bump), the top rolled off from about 9 kHz.
      Everything is at or under 0 dB: the effect takes away, it never adds.
    */
    static final double[][] LP_CURVE = {{16, -18}, {22, -12}, {30, -5.5}, {35, -3}, {45, -1.2}, {80, -0.6}, {160, 0}, {350, 0}, {700, -0.6},
        {1200, -1.1}, {2200, -1.8}, {3200, -2.4}, {4500, -2.1}, {7000, -1.8}, {11000, -2.6}, {14000, -5}, {17000, -8.5}, {22000, -13}};
    static final double[][] TAPE_CURVE = {{16, -16}, {25, -9}, {35, -4}, {55, -1}, {100, 0}, {160, -0.4}, {300, -1.2}, {800, -1.5},
        {2000, -1.8}, {4000, -2.4}, {6500, -3.2}, {9000, -4.6}, {11000, -7.5}, {13500, -12}, {16000, -18}, {22000, -26}};
    /** The cassette's BASS knob on YouTube Music's sound: a low shelf, ± this many dB at the bottom (the page's own shelf is ±9). */
    public static final double BASS_DB = 6;
    static final double SHELF_HZ = 150;

    /** The curve's level at f (Hz), straight lines between its points on a log scale, flat past its ends. */
    static double curve(String mode, double f) {
        double[][] c = TAPE.equals(mode) ? TAPE_CURVE : LP_CURVE;
        if (f <= c[0][0]) return c[0][1];
        for (int i = 1; i < c.length; i++) if (f <= c[i][0]) {
            double u = Math.log(f / c[i - 1][0]) / Math.log(c[i][0] / c[i - 1][0]);
            return c[i - 1][1] + (c[i][1] - c[i - 1][1]) * u;
        }
        return c[c.length - 1][1];
    }
    /** The BASS knob (0 … 1, the middle flat) as a smooth low shelf at f: the full amount well below SHELF_HZ, none well above. */
    static double shelf(double bass, double f) {
        double b = Double.isNaN(bass) ? 0 : (Math.max(0, Math.min(1, bass)) - 0.5) * 2 * BASS_DB;
        if (Math.abs(b) < 0.05) return 0;
        double x = Math.log(f / SHELF_HZ) / Math.log(2);          // octaves from the shelf's corner
        return b / (1 + Math.exp(2.2 * x));
    }
    /** The raw gain at f before it is brought under 0 dB. */
    static double raw(String mode, double bass, double f) { return curve(mode, f) + (TAPE.equals(mode) ? shelf(bass, f) : 0); }

    /**
     * The gains (dB) of DynamicsProcessing's pre-EQ bands with these cutoffs (each band is from the cutoff before it to its own;
     * its gain is the curve at its middle, on a log scale), every one at or under 0 dB: when BASS lifts the bottom, the rest comes
     * down instead (louder never).
     */
    public static double[] bands(String mode, double bass, double[] cutoffs) {
        double[] g = new double[cutoffs.length];
        double top = Double.NEGATIVE_INFINITY;
        for (int i = 0; i < cutoffs.length; i++) {
            double lo = i == 0 ? cutoffs[0] / 2 : cutoffs[i - 1];
            g[i] = raw(mode, bass, Math.sqrt(lo * cutoffs[i]));
            top = Math.max(top, g[i]);
        }
        double down = top;   // (the loudest band at 0 dB exactly: under it never, over it never)
        for (int i = 0; i < g.length; i++) g[i] = Math.round((g[i] - down) * 10) / 10.0;
        return g;
    }
    /** DynamicsProcessing's band cutoffs (Hz) the app uses: finer where the curves bend. */
    public static final double[] CUTOFFS = {25, 40, 63, 100, 160, 250, 400, 700, 1200, 2000, 3200, 5000, 7500, 10000, 12500, 15000, 18000, 22000};

    /**
     * An Equalizer's band levels (millibels) for its band centres (milli-Hz) within its range: the same curve, rounded, brought
     * under 0 dB and inside what the phone's equalizer takes (where DynamicsProcessing is not there).
     */
    public static short[] levels(String mode, double bass, int[] centresMilliHz, short min, short max) {
        short[] out = new short[centresMilliHz.length];
        double top = Double.NEGATIVE_INFINITY;
        double[] g = new double[centresMilliHz.length];
        for (int i = 0; i < g.length; i++) { g[i] = raw(mode, bass, Math.max(1, centresMilliHz[i] / 1000.0)); top = Math.max(top, g[i]); }
        double down = top;   // (the loudest band at 0 dB exactly: under it never, over it never)
        for (int i = 0; i < g.length; i++) out[i] = (short) Math.max(min, Math.min(Math.min(0, max), Math.round((g[i] - down) * 100)));
        return out;
    }

    /* ── which session, and when ── */
    /** No session to put the effect on: let it go. */
    public static final int NONE = -1, GLOBAL = 0;
    /**
     * What the page asks for (mode, the BASS knob), whether 유튜브 뮤직 is the source and the page is in use (it asked within the
     * last 30 s: a page out of sight for that long, or gone, lets the effect go), and whether YouTube Music plays now.
     */
    public record Want(String mode, double bass, boolean chosen, boolean inUse, boolean playing) {
        public Want { mode = VinylTone.mode(mode); }
        public boolean on() { return !OFF.equals(mode) && chosen && inUse; }
    }
    /**
     * The session the effect goes on: YouTube Music's own when its broadcast said it (kept while it is open, playing or not);
     * else the output mix only while it plays (the mix colours every app: not a moment longer), and not once the phone refused
     * it; else none.
     */
    /**
     * Why the tone is let go (target gave NONE), in the phone log's words: the log said only "유튜브 뮤직 음색 놓음 · 끔", which
     * read as something done to YouTube Music out of nowhere (준, 2026-12-09: "19 59에 뜬금 유튜브뮤직은 머야"). Only the
     * turntable's tone on its sound goes; what plays is untouched.
     */
    public static String offWhy(Want w, boolean globalRefused) {
        if (w == null || OFF.equals(w.mode())) return "효과를 끔";
        if (!w.chosen()) return "레코드를 고름";
        if (!w.inUse()) return "LP 페이지를 30초 넘게 안 봄";
        if (!w.playing()) return "유튜브 뮤직이 멈춤";
        return globalRefused ? "폰이 효과를 거절" : "그만 씀";
    }
    public static int target(Want w, int known, boolean globalRefused) {
        if (w == null || !w.on()) return NONE;
        if (known > 0) return known;
        return w.playing() && !globalRefused ? GLOBAL : NONE;
    }
    /**
     * Whether the page's ask is one to drop: numbered (n > 0) below the last one taken. The web view answers requests on a pool
     * of threads in no fixed order: a state ask sent while 유튜브 뮤직 was the source, taken after the /ytm/fx that chose 레코드,
     * put the tone back on YouTube Music. The page numbers its asks from its clock (rising, and higher after a reload); a
     * number far below the last (10 minutes: the phone's clock set back) is a new start, taken.
     */
    public static boolean stale(long n, long last) { return n > 0 && n < last && last - n < 600_000; }
    /** What a broadcast means here: "open" or "close" of YouTube Music's own session (package named, a real session), else "". */
    public static String heard(String action, String pkg, int session) {
        if (session <= 0 || !YtMusic.PACKAGE.equals(pkg)) return "";
        if (OPEN.equals(action)) return "open";
        if (CLOSE.equals(action)) return "close";
        return "";
    }
    /** AudioEffect.ACTION_OPEN_/CLOSE_AUDIO_EFFECT_CONTROL_SESSION (tests/ui/LpYtMusicTests checks them against Android's). */
    public static final String OPEN = "android.media.action.OPEN_AUDIO_EFFECT_CONTROL_SESSION", CLOSE = "android.media.action.CLOSE_AUDIO_EFFECT_CONTROL_SESSION";

    /**
     * How the effect went, and the few words the 효과 chip's icon carries (its label; the page no longer says them on the bar): on YouTube Music's own session nothing is said; on the
     * output mix that it colours the phone's every sound; refused (the phone would not put an effect there), or another
     * equalizer app holding the session, that only the page's sounds play.
     */
    public static final String SESSION = "session", MIX = "global", REFUSED = "refused", LOST = "lost", WAITING = "waiting";
    public static String line(String how) {
        return switch (how == null ? "" : how) {
            case MIX -> "폰 전체 소리에 · 길안내에도";
            case REFUSED -> "폰이 막아 판 소리만";
            case LOST -> "다른 이퀄라이저 사용 중";
            default -> "";
        };
    }

    /* ── the page's texture against YouTube Music's level ── */
    /** YouTube Music's level when the Visualizer gives none (dBFS RMS, before the phone's volume): a −14 LUFS song's, about. */
    public static final double MUSIC_DB = -18;
    /** The texture is set against a level in this range only (a wrong reading never makes it loud, nor lost). */
    public static final double MUSIC_LOW = -30, MUSIC_HIGH = -14;
    /**
     * YouTube Music's level for the texture (dBFS RMS, as the music is before the phone's media volume): the median of what the
     * Visualizer read lately while it played (silence left out), the volume taken back out (the output mix it reads is after the
     * volume; the page's texture gets the same volume on its own way out), held in range; MUSIC_DB with nothing read.
     */
    public static double musicDb(List<Double> readDb, double volumeDb) {
        List<Double> heard = new ArrayList<>();
        if (readDb != null) for (Double d : readDb) if (d != null && d > -90) heard.add(d);
        if (heard.size() < 5) return MUSIC_DB;
        heard.sort(Double::compare);
        double mid = heard.get(heard.size() / 2), vol = Double.isNaN(volumeDb) || volumeDb > 0 ? 0 : Math.max(-60, volumeDb);
        return Math.round(Math.max(MUSIC_LOW, Math.min(MUSIC_HIGH, mid - vol)) * 10) / 10.0;
    }
}
