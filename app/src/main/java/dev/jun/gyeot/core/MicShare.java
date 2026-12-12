package dev.jun.gyeot.core;

/**
 * 음성조작 모드 over another app (준: "다른 앱 위에 있을때 인식이 안되는것 같아", with Naver Maps in front): Android shares the
 * microphone by its concurrent-capture rule, and a capture it does not give the sound to keeps running on zeros with no error
 * (AudioRecordingConfiguration.isClientSilenced). Before, the voice gate took those zeros for a quiet room and never opened:
 * nothing was sent, nothing said, the dot just stayed. A silenced capture is started again, and only when that does not bring
 * the sound back is it said once, with what to do; a change in who records (another app stopped, AudioManager's recording
 * callback) or a while later tries once more. Sound back clears it.
 *
 * <p>Which source the restart opens follows the cause (AOSP AudioPolicyService::updateUidStates_l, read 2026-12-02; next()):
 * <ul>
 * <li>Zeros with no flag (준's Fold, every start that day: "소리가 0만 옴 · 다른 앱 녹음 없음 · 통화 마이크 → 통화 마이크", then
 * "→ 음성 인식 마이크", 2 to 5 s before it heard): the policy allows the capture, the phone's input path for that source
 * gives nothing. The other source at once, and the mode remembers the one that works (VoiceControlService "voiceControlMic").
 * A capture that never gave sound gets START_MS first (a source may begin slowly).</li>
 * <li>Android's flag with 폰 조작 connected: this app is an accessibility service's uid, whose capture the policy keeps while
 * another app records when its source is VOICE_RECOGNITION (the service being a foreground one counts as "on top"); with
 * VOICE_COMMUNICATION it is silenced whenever another app's capture is privacy-sensitive or holds a call mode (Naver Map's
 * voice command: "안드로이드가 소리를 막음 · 다른 앱 녹음 있음 · 통화 마이크"). One restart, to VOICE_RECOGNITION; already there,
 * a restart changes nothing (only the microphone switch or its permission is left), so it is said at once.</li>
 * <li>The flag without 폰 조작: an ordinary app; the capture started last wins only while the other is not in front. Started
 * again, the second time with the other source, as before.</li>
 * </ul>
 * Plain Java (tools/VoiceControlRegression); the microphone's thread.
 */
public final class MicShare {
    /** What to do after a frame. */
    public enum Act { NONE, REACQUIRE, TELL, BACK }
    /** Silenced this long (Android's flag, or frames of exact zeros: a real microphone never gives those) before acting. */
    public static final long SILENT_MS = 1_000;
    /** Restarts in a row before it is said; the second uses the other source. */
    public static final int TRIES = 2;
    /** A restart needs this long to show whether the sound came back. */
    public static final long SETTLE_MS = 1_200;
    /** Said, it tries again on its own this often (the other app may have stopped without a callback). */
    public static final long RETRY_MS = 15_000;

    /** Zeros with no flag from a capture that has not given sound yet are waited this long (a slow start is not a dead source). */
    public static final long START_MS = 2_000;

    private long since = -1, lastTry = -1, startedAt = -1;
    private int tries;
    private boolean told, changed, sounded;
    private int restarts;
    /** Which source a restart opens: the same one again, the other of the two, or VOICE_RECOGNITION. */
    public enum Next { SAME, OTHER, RECOGNITION }

    /** A frame of exact zeros (the sound of a capture Android silenced). */
    public static boolean zeros(byte[] pcm) {
        if (pcm == null || pcm.length < 2) return false;
        for (byte b : pcm) if (b != 0) return false;
        return true;
    }

    /**
     * One frame: whether Android says this capture is silenced (silencedFlag; checked twice a second, the last answer here) and
     * whether the frame is all zeros, at now (ms).
     */
    public Act frame(long now, boolean silencedFlag, boolean zeroFrame) { return frame(now, silencedFlag, zeroFrame, false); }
    /**
     * restartUseless: Android flags the silence, 폰 조작 is connected and the source is already VOICE_RECOGNITION (the one an
     * accessibility service's capture keeps): no restart brings the sound, so it is said without the two tries.
     */
    public Act frame(long now, boolean silencedFlag, boolean zeroFrame, boolean restartUseless) {
        if (startedAt < 0) startedAt = now;
        boolean silent = silencedFlag || zeroFrame;
        if (!silent) {
            sounded = true;
            since = -1; boolean was = told || tries > 0; tries = 0; changed = false; lastTry = -1;
            if (was) { boolean said = told; told = false; return said ? Act.BACK : Act.NONE; }
            return Act.NONE;
        }
        if (since < 0) since = now;
        if (now - since < SILENT_MS) return Act.NONE;
        // Zeros with no flag from a capture that never gave sound: it may only be slow to begin.
        if (!silencedFlag && !sounded && now - startedAt < START_MS) return Act.NONE;
        if (lastTry >= 0 && now - lastTry < SETTLE_MS) return Act.NONE;
        if (tries < TRIES && !restartUseless) { tries++; lastTry = now; restarts++; startedAt = now; sounded = false; return Act.REACQUIRE; }
        if (!told) { told = true; lastTry = now; return Act.TELL; }
        // Said: once more when who records changed, or after a while.
        if (changed || now - lastTry >= RETRY_MS) { changed = false; lastTry = now; restarts++; startedAt = now; sounded = false; return Act.REACQUIRE; }
        return Act.NONE;
    }
    /** Another app started or stopped recording (AudioManager.AudioRecordingCallback): the next silent frame tries again. */
    public void recordingsChanged() { if (told) changed = true; }
    /**
     * The source the restart just asked for opens (the class comment's three causes). silencedFlag: Android says it silenced
     * the capture (else the frames are plain zeros); accessibility: 폰 조작 is connected; recognition: the source now is
     * VOICE_RECOGNITION.
     */
    public Next next(boolean silencedFlag, boolean accessibility, boolean recognition) {
        if (!silencedFlag) return restarts % 2 == 1 ? Next.OTHER : Next.SAME;
        if (accessibility) return recognition ? Next.SAME : Next.RECOGNITION;
        return restarts % 2 == 0 ? Next.OTHER : Next.SAME;
    }
    /** Whether this capture has given sound since it (re)started. */
    public boolean sounded() { return sounded; }
    public boolean told() { return told; }
    public int restarts() { return restarts; }

    /** The bubble's line once the sound did not come back ("" for none). connected: 폰 조작 (the accessibility service) is on. */
    public static String line(boolean connected) {
        return connected ? "다른 앱이 마이크를 쓰는 중이라 못 들어요 · 그 앱의 음성 명령을 끄면 들어요"
            : "다른 앱이 마이크를 쓰는 중이라 못 들어요 · 폰 조작(접근성)을 켜면 같이 들어요";
    }
    /**
     * policyOnly: 폰 조작 is connected and the capture is already the one Android keeps for it, yet it is silenced: another app
     * is not the cause; only the phone's microphone switch (빠른 설정의 마이크 접근) or the permission is left.
     */
    public static String line(boolean connected, boolean policyOnly) {
        return policyOnly ? "휴대폰이 마이크를 막았어요 · 빠른 설정의 ‘마이크 접근’을 확인해 주세요" : line(connected);
    }
    /** The phone log's line: what Android said, who records, 폰 조작, and the source this capture used. */
    public static String log(String what, boolean silencedFlag, boolean zeroFrames, boolean othersRecording, boolean connected, String source) {
        return "● 음성조작 마이크 · " + what + " · " + (silencedFlag ? "안드로이드가 소리를 막음" : zeroFrames ? "소리가 0만 옴" : "소리 있음")
            + " · 다른 앱 녹음 " + (othersRecording ? "있음" : "없음") + " · 폰 조작 " + (connected ? "연결" : "꺼짐") + " · " + source;
    }

    /**
     * The phone's own recognizer runs in another app's process, so a capture of its that Android silenced shows only as empty
     * listenings. Three in a row while a silenced capture was seen (AudioRecordingConfiguration.isClientSilenced during the
     * listening) mean it cannot hear; empty listenings without that are a quiet car (before, any recording listed counted, and
     * the recognizer's own was still listed as it closed: a quiet 20 s moved the mode to the paid Gemini key with a false line).
     */
    public static final class Recognizer {
        private int empty;
        /** An empty listening (silencedSeen: a silenced capture was seen while it listened): true when it cannot hear. */
        public boolean empty(boolean silencedSeen) {
            if (!silencedSeen) { empty = 0; return false; }
            if (++empty < 3) return false;
            empty = 0; return true;
        }
        /** It heard words: the count starts again. */
        public void heard() { empty = 0; }
    }
    /**
     * Where the phone recognizer's hearing moves when it cannot hear: Groq Whisper (free) when connected, else nowhere (the
     * bubble says why): never the paid Gemini key by itself.
     */
    public static String fallback(boolean whisperUsable) { return whisperUsable ? "whisper" : ""; }
}
