package dev.jun.gyeot.core;

import java.util.List;

/**
 * 내 목소리 전화 without 전화 권한 (CALL_PHONE), 2026-12-05. 0.4.748 was refused at install on 준's Galaxy ("악성 앱으로 의심 · 이 앱은
 * 악성으로 신고되었거나 그와 유사하여 피싱과 같은 범죄에 사용될 수 있으므로 설치할 수 없습니다 · 이 제한은 끌 수 없습니다": Samsung's
 * check against the police's list of phishing apps and the Galaxy Store's reputation data). The only change to the manifest
 * from 0.4.744, which installed, was CALL_PHONE (0.4.745, for TelecomManager.placeCall); an app that places calls and also
 * holds accessibility, notification access and drawing over other apps looks like the voice-phishing apps that take over
 * calls. Now the dialer opens with the number (ACTION_DIAL, no permission) and 폰 조작 presses its call button, only while the
 * dialer shows that very number, and once. Pure Java: PhoneService.pressCall and BuddyActs use it (tools/VoiceControlRegression).
 */
public final class DialCall {
    private DialCall() {}

    /** A dialer's call button, by its whole words (spaces aside): never 영상 통화, 통화 기록, 통화 종료 or 통화 설정. */
    public static final List<String> BUTTONS = List.of("통화", "음성 통화", "전화 걸기", "발신", "Call", "Voice call", "Dial");
    /** What a call screen shows once the call is on its way (whole words): the dialer gave way to it. */
    private static final List<String> CALLING = List.of("통화 종료", "종료", "End call", "End", "Hang up", "발신 중", "연결 중", "전화 거는 중", "Calling", "Dialing");

    /** The digits of a number as a dialer shows it: "+82 10-1234-5678" is 01012345678. */
    public static String digits(String number) {
        String raw = number == null ? "" : number.strip(), d = raw.replaceAll("[^0-9]", "");
        if (raw.startsWith("+82") && d.startsWith("82")) d = "0" + d.substring(2);
        return d;
    }
    /** Whether words on the dialer are the number dialed: nothing but a number's marks, and the same digits. */
    public static boolean shows(String words, String number) {
        String want = digits(number), w = words == null ? "" : words.strip();
        if (want.length() < 3 || w.isEmpty() || !w.matches("[0-9+()\\-.\\s\\u00a0]+")) return false;
        return digits(w).equals(want);
    }
    /** Whether a control is the call button: its text, or with no text its description, is one of BUTTONS. */
    public static boolean button(String text, String description) {
        String t = text == null ? "" : text.strip();
        return whole(t.isEmpty() ? description : t, BUTTONS);
    }
    /** Whether a control says the call is under way (its text or description is one of CALLING). */
    public static boolean calling(String text, String description) { return whole(text, CALLING) || whole(description, CALLING); }
    /** The whole of these words is one of labels, spaces and case aside. */
    private static boolean whole(String words, List<String> labels) {
        return PressLabels.whole(words == null ? "" : words.toLowerCase(java.util.Locale.ROOT), labels.stream().map(l -> l.toLowerCase(java.util.Locale.ROOT)).toList()) == 0;
    }

    public enum Step { WAIT, PRESS, PLACED, FAILED }
    /**
     * What to do on a look at the phone. Before the press: the dialer showing the number and its call button → PRESS; time
     * up → FAILED; else WAIT. After it: the call screen up, or the dialer no longer showing the number with its button →
     * PLACED; never a second press (a slow phone still showing the dialer would place a second call); time up → FAILED.
     */
    public static Step next(boolean pressed, boolean shown, boolean button, boolean callScreen, boolean timeUp) {
        if (pressed) return callScreen || !(shown && button) ? Step.PLACED : timeUp ? Step.FAILED : Step.WAIT;
        if (shown && button) return Step.PRESS;
        return timeUp ? Step.FAILED : Step.WAIT;
    }
    /** Why nothing was placed, for the phone log: what was missing, with the words the dialer showed. */
    public static String why(boolean pressed, boolean appSeen, boolean shown, long withinMs, String seen) {
        String words = seen == null || seen.isBlank() ? "없음" : seen;
        if (pressed) return "통화를 눌렀지만 " + withinMs / 1000 + "초 안에 통화 화면이 안 떴어요 · 보인 글자: " + words;
        if (!appSeen) return "전화 앱이 " + withinMs / 1000 + "초 안에 안 떴어요";
        if (!shown) return "전화 앱에 그 번호가 안 보여서 누르지 않았어요 · 보인 글자: " + words;
        return "전화 앱의 통화 버튼을 못 찾았어요 · 보인 글자: " + words;
    }
}
