package dev.jun.gyeot.core;

/**
 * 데이터 탈취 방어: who may start the voice assistant without a tap in the app. Voice arms phone control and takes the owner's
 * words as orders, so another app must not start it (QuickVoiceActivity is exported for the assist gesture and pinned
 * shortcuts; MainActivity for the sign-in link). The app itself (its tile, edge button, taskbar, wake word, shortcuts the
 * system launches as the app), the phone's home screen and the system (the assistant gesture: SystemUI, a side key, any
 * preinstalled system app) may; any other app, or a caller the phone does not name, may not. Pure Java.
 */
public final class VoiceCallers {
    private VoiceCallers() {}
    /**
     * caller: the package that started the activity as Android recorded it (never the intent's own referrer extra); own: this
     * app's package; home: the default home app's package; system: the caller is a preinstalled system app.
     */
    public static boolean quickVoice(String caller, String own, String home, boolean system) {
        if (caller == null || caller.isBlank()) return false;
        return caller.equals(own) || caller.equals(home) || "android".equals(caller) || system;
    }
    /** MainActivity's "start voice" extra: only the app's own QuickVoiceActivity sends it. */
    public static boolean mainStartVoice(String caller, String own) { return caller != null && caller.equals(own); }
}
