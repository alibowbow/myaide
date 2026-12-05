package dev.jun.gyeot.core;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.List;

/**
 * 음성조작 모드's voice gate on the phone (the Gemini key is the user's paid key: audio goes only while there is a voice). Each
 * 16-bit mono frame from the microphone is measured; the gate opens when the level stands clear of the room's floor for two
 * frames in a row and sends the moment before it (preRoll) with it, stays open through short pauses (hang), then closes, which
 * ends the utterance (the stream pauses; Whisper gets the utterance). The floor follows the room: it falls at once and rises
 * slowly, so steady music or road noise becomes the floor and closes the gate, while a voice over it still opens it. It starts
 * at the first frame's level and learns the room fast for the first second (a car's music or road noise is there from the
 * pull: from −70 dB the gate opened at once and stayed open 11–14 s, the first command waiting behind it), and one open
 * stretch is closed after maxOpen (the utterance so far ends; the floor takes the quietest of it), so words are never held
 * behind a gate that will not close. Not thread-safe: the microphone's thread. Plain Java (tools/VoiceControlRegression).
 * <p>
 * 음성조작's gate ({@link #voice}) reads the level in the voice band, above 300 Hz (준: "음악나오거나 운전할때 당 주변소음 상황에서
 * 목소리 인식을 잘 못하고 아무 반응이 없을때가 많아"): road noise is mostly rumble under it, so the whole band's level hid a voice
 * as loud as the noise (+3 dB over the floor, 9 needed: the gate never opened and nothing was heard, with no word of it). With
 * the band and 6 dB, in a simulation of seven Korean speech clips mixed with car rumble, music with a melody and pink noise (the
 * regression keeps a synthetic case: tools/VoiceControlRegression noise1205): at 0 dB
 * speech-to-noise the gate opened 7/7 in car noise (5/7 before, 18% of the speech sent → 88%), 6/7 on music (1/7), 7/7 in pink
 * noise (1/7), and the noise alone opened it no more than before (0 a minute); a soft voice in a quiet room (−55 dB) 7/7 (7/7,
 * 28% sent → 49%). Only the level is read in the band: the frames sent are the microphone's own.
 */
public final class SpeechGate {
    /** What a frame did: the frames to send now (none while closed), and whether the gate opened or closed with it. */
    public record Step(List<byte[]> send, boolean opened, boolean closed) {}

    private final int preRoll, hang, openAfter, warm, maxOpen;
    private final double margin, quietest;
    /** The level is read above VOICE_HZ ({@link #voice}); the filter's state runs on across frames. */
    private boolean band;
    private double bx1, bx2, by1, by2;
    /** 음성조작's gate: its edge (Hz), how far clear of the floor a voice stands (dB), and the softest voice it hears (dB). */
    public static final double VOICE_HZ = 300, VOICE_MARGIN = 6, VOICE_QUIETEST = -55;
    private static final double[] HIGH_PASS = highPass(VOICE_HZ, 16000);
    private final ArrayDeque<byte[]> before = new ArrayDeque<>();
    private double floor = -70, openQuietest;
    private boolean open, primed;
    private int loud, quiet, frames, openFor;

    /** 음성조작's gate (16 kHz mono): the level in the voice band, 6 dB clear of the room's floor, down to −55 dB. */
    public static SpeechGate voice(int frameMs, int hangMs) {
        SpeechGate g = new SpeechGate(frameMs, 400, hangMs, 2, VOICE_MARGIN, VOICE_QUIETEST); g.band = true; return g;
    }
    /** frameMs: the microphone's frame (100 ms for 3,200 bytes at 16 kHz). */
    public SpeechGate(int frameMs) { this(frameMs, 400, 900, 2, 9, -52); }
    public SpeechGate(int frameMs, int preRollMs, int hangMs, int openFrames, double marginDb, double quietestDb) {
        this(frameMs, preRollMs, hangMs, openFrames, marginDb, quietestDb, 1000, 10_000);
    }
    /** warmMs: how long the floor learns the room fast; maxOpenMs: the longest one open stretch. */
    public SpeechGate(int frameMs, int preRollMs, int hangMs, int openFrames, double marginDb, double quietestDb, int warmMs, int maxOpenMs) {
        int f = Math.max(1, frameMs);
        preRoll = Math.max(1, preRollMs / f); hang = Math.max(1, hangMs / f); openAfter = Math.max(1, openFrames);
        warm = Math.max(0, warmMs / f); maxOpen = Math.max(hang + 1, maxOpenMs / f);
        margin = marginDb; quietest = quietestDb;
    }
    public boolean open() { return open; }
    /** While open, how many frames since the last voiced one (0 while closed). */
    public int quietFrames() { return open ? quiet : 0; }
    public double floor() { return floor; }

    /** A frame's level in dB below full scale (−100 for silence). */
    public static double level(byte[] pcm) {
        if (pcm == null || pcm.length < 2) return -100;
        double sum = 0; int n = pcm.length / 2;
        for (int i = 0; i + 1 < pcm.length; i += 2) { int s = (short) ((pcm[i] & 0xff) | (pcm[i + 1] << 8)); sum += (double) s * s; }
        double rms = Math.sqrt(sum / n) / 32768.0;
        return rms <= 1e-5 ? -100 : 20 * Math.log10(rms);
    }

    /** A second-order Butterworth high pass (RBJ): b0, b1, b2, a1, a2. */
    private static double[] highPass(double hz, double rate) {
        double w0 = 2 * Math.PI * hz / rate, alpha = Math.sin(w0) / (2 * Math.sqrt(0.5)), c = Math.cos(w0), a0 = 1 + alpha;
        return new double[]{(1 + c) / 2 / a0, -(1 + c) / a0, (1 + c) / 2 / a0, -2 * c / a0, (1 - alpha) / a0};
    }
    /** The frame's level in the voice band (dB below full scale, −100 for silence), the filter run on from the last frame. */
    double bandLevel(byte[] pcm) {
        if (pcm == null || pcm.length < 2) return -100;
        double[] h = HIGH_PASS; double sum = 0; int n = pcm.length / 2;
        for (int i = 0; i + 1 < pcm.length; i += 2) {
            double x = (short) ((pcm[i] & 0xff) | (pcm[i + 1] << 8)) / 32768.0;
            double y = h[0] * x + h[1] * bx1 + h[2] * bx2 - h[3] * by1 - h[4] * by2;
            bx2 = bx1; bx1 = x; by2 = by1; by1 = y; sum += y * y;
        }
        double rms = Math.sqrt(sum / n);
        return rms <= 1e-5 ? -100 : 20 * Math.log10(rms);
    }

    public Step push(byte[] pcm) {
        double db = band ? bandLevel(pcm) : level(pcm);
        // The first frame is the room as it is (the pull came before any word).
        if (!primed) { primed = true; if (db > -100) floor = db; }
        boolean voiced = db > quietest && db > floor + margin;
        // The floor: down at once, up slowly (about 2 s closed, 10 s while open; fast in the first second), never above what
        // was just heard.
        boolean warming = frames++ < warm;
        if (db < floor) floor = db; else floor += (db - floor) * (open ? 0.01 : warming ? 0.3 : 0.05);
        if (!open) {
            before.addLast(pcm); while (before.size() > preRoll) before.removeFirst();
            loud = voiced ? loud + 1 : 0;
            if (loud < openAfter) return new Step(List.of(), false, false);
            open = true; quiet = 0; openFor = 0; openQuietest = db;
            List<byte[]> send = new ArrayList<>(before); before.clear();
            return new Step(send, true, false);
        }
        quiet = voiced ? 0 : quiet + 1;
        openFor++; openQuietest = Math.min(openQuietest, db);
        if (quiet >= hang) { open = false; loud = 0; return new Step(List.of(pcm), false, true); }
        // Open too long: what was heard so far ends here, and the floor takes the quietest of it (the sound that kept it open).
        if (openFor >= maxOpen) { open = false; loud = 0; floor = Math.max(floor, openQuietest); return new Step(List.of(pcm), false, true); }
        return new Step(List.of(pcm), false, false);
    }
    /** Closes the gate now (the mode paused or ended): true when it was open, so the utterance ends. */
    public boolean close() { boolean was = open; open = false; loud = 0; quiet = 0; before.clear(); return was; }
}
