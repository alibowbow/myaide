package dev.jun.gyeot.core;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.List;

/**
 * 음성조작 모드's voice gate on the phone (the Gemini key is the user's paid key: audio goes only while there is a voice). Each
 * 16-bit mono frame from the microphone is measured; the gate opens when the level stands clear of the room's floor for two
 * frames in a row and sends the moment before it (preRoll) with it, stays open through short pauses (hang), then closes, which
 * ends the utterance (the stream pauses; Whisper gets the utterance). The floor follows the room: it falls at once and rises
 * slowly, so steady music or road noise becomes the floor and closes the gate, while a voice over it still opens it. Not
 * thread-safe: the microphone's thread. Plain Java (tools/VoiceControlRegression).
 */
public final class SpeechGate {
    /** What a frame did: the frames to send now (none while closed), and whether the gate opened or closed with it. */
    public record Step(List<byte[]> send, boolean opened, boolean closed) {}

    private final int preRoll, hang, openAfter;
    private final double margin, quietest;
    private final ArrayDeque<byte[]> before = new ArrayDeque<>();
    private double floor = -70;
    private boolean open;
    private int loud, quiet;

    /** frameMs: the microphone's frame (100 ms for 3,200 bytes at 16 kHz). */
    public SpeechGate(int frameMs) { this(frameMs, 400, 900, 2, 9, -52); }
    public SpeechGate(int frameMs, int preRollMs, int hangMs, int openFrames, double marginDb, double quietestDb) {
        int f = Math.max(1, frameMs);
        preRoll = Math.max(1, preRollMs / f); hang = Math.max(1, hangMs / f); openAfter = Math.max(1, openFrames);
        margin = marginDb; quietest = quietestDb;
    }
    public boolean open() { return open; }
    public double floor() { return floor; }

    /** A frame's level in dB below full scale (−100 for silence). */
    public static double level(byte[] pcm) {
        if (pcm == null || pcm.length < 2) return -100;
        double sum = 0; int n = pcm.length / 2;
        for (int i = 0; i + 1 < pcm.length; i += 2) { int s = (short) ((pcm[i] & 0xff) | (pcm[i + 1] << 8)); sum += (double) s * s; }
        double rms = Math.sqrt(sum / n) / 32768.0;
        return rms <= 1e-5 ? -100 : 20 * Math.log10(rms);
    }

    public Step push(byte[] pcm) {
        double db = level(pcm);
        boolean voiced = db > quietest && db > floor + margin;
        // The floor: down at once, up slowly (about 2 s closed, 10 s while open), never above what was just heard.
        if (db < floor) floor = db; else floor += (db - floor) * (open ? 0.01 : 0.05);
        if (!open) {
            before.addLast(pcm); while (before.size() > preRoll) before.removeFirst();
            loud = voiced ? loud + 1 : 0;
            if (loud < openAfter) return new Step(List.of(), false, false);
            open = true; quiet = 0;
            List<byte[]> send = new ArrayList<>(before); before.clear();
            return new Step(send, true, false);
        }
        quiet = voiced ? 0 : quiet + 1;
        if (quiet >= hang) { open = false; loud = 0; return new Step(List.of(pcm), false, true); }
        return new Step(List.of(pcm), false, false);
    }
    /** Closes the gate now (the mode paused or ended): true when it was open, so the utterance ends. */
    public boolean close() { boolean was = open; open = false; loud = 0; quiet = 0; before.clear(); return was; }
}
