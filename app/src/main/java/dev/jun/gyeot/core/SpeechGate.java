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
 */
public final class SpeechGate {
    /** What a frame did: the frames to send now (none while closed), and whether the gate opened or closed with it. */
    public record Step(List<byte[]> send, boolean opened, boolean closed) {}

    private final int preRoll, hang, openAfter, warm, maxOpen;
    private final double margin, quietest;
    private final ArrayDeque<byte[]> before = new ArrayDeque<>();
    private double floor = -70, openQuietest;
    private boolean open, primed;
    private int loud, quiet, frames, openFor;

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

    public Step push(byte[] pcm) {
        double db = level(pcm);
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
