package dev.jun.gyeot.core;

import java.util.List;

/**
 * 운전 중 (core/Driving), from 준's drive: 네이버 지도 guiding in front, YouTube music behind it, the edge bar's voice assistant.
 * When the user drives (a navigation notice, or the car among the outputs; a map merely open or earphones are not), the one
 * note the voice hears as it starts and ends, the fixed rule every assistant gets (short answers, no reading the map, the
 * direct tools), and when a job's end brings the map back: only after the app's own job left another app over it, never
 * when the user moved on, asked to see that app, the job waits for them there, or the app opened beside the map. Run by
 * tools/build.py.
 */
final class DrivingRegression {
    private static int checked;
    private static void check(boolean condition, String why) {
        if (!condition) throw new AssertionError(why);
        checked++;
    }
    private static void same(Object want, Object got, String why) { check(java.util.Objects.equals(want, got), why + ": want <" + want + "> got <" + got + ">"); }
    static final String NMAP = "com.nhn.android.nmap", YT = PlayRequest.YOUTUBE, KAKAO = "com.kakao.talk", OWN = "dev.jun.gyeot";

    public static void main(String[] args) {
        sensing();
        notes();
        told();
        comingBack();
        System.out.println("Driving regression checks passed: " + checked);
    }

    static void sensing() {
        Driving.Notice guiding = new Driving.Notice(NMAP, "", true, true);
        check(Driving.navigates(guiding), "네이버 지도's ongoing guidance notice is navigation");
        check(Driving.navigates(new Driving.Notice("com.some.navi", Driving.CATEGORY, false, false)), "any app's notice in the navigation category is");
        check(!Driving.navigates(new Driving.Notice(NMAP, "", false, false)), "네이버 지도's passing notice (a review ask) is not");
        check(!Driving.navigates(new Driving.Notice(YT, "transport", true, true)), "YouTube's ongoing media notice is not");
        check(!Driving.navigates(null), "no notice");

        Driving.State nav = Driving.of(List.of(new Driving.Notice(YT, "transport", true, true), guiding), false);
        check(nav.driving() && nav.navigating(), "navigation running: driving"); same(NMAP, nav.navPkg(), "whose guidance");
        Driving.State other = Driving.of(List.of(new Driving.Notice("com.some.navi", Driving.CATEGORY, true, false), guiding), false);
        same(NMAP, other.navPkg(), "a navigation app's own notice before another app's category");
        Driving.State car = Driving.of(List.of(), true);
        check(car.driving() && !car.navigating(), "the car alone (the map only in front): driving");
        check(!Driving.of(List.of(), false).driving(), "the map open with no guidance and no car: not driving");
        check(!Driving.of(null, false).driving(), "without 알림 접근 and no car: not driving");

        VoiceRoute.Output buds = new VoiceRoute.Output(VoiceRoute.Kind.BLUETOOTH, VoiceRoute.WEARABLE_HEADSET, false),
            speaker = new VoiceRoute.Output(VoiceRoute.Kind.BLUETOOTH, 0x0414, false),
            unknown = new VoiceRoute.Output(VoiceRoute.Kind.BLUETOOTH, -1, false),
            chosen = new VoiceRoute.Output(VoiceRoute.Kind.BLUETOOTH, -1, true),
            headUnit = new VoiceRoute.Output(VoiceRoute.Kind.BLUETOOTH, Driving.CAR_AUDIO, false),
            handsFree = new VoiceRoute.Output(VoiceRoute.Kind.BLUETOOTH, Driving.HANDSFREE, false),
            wired = new VoiceRoute.Output(VoiceRoute.Kind.WIRED, -1, false);
        check(!Driving.car(List.of(buds)), "Galaxy Buds are not a car");
        check(!Driving.car(List.of(speaker)), "a Bluetooth speaker at home is not");
        check(!Driving.car(List.of(unknown, wired)), "an output of no known class, or a wired headset, is not");
        check(Driving.car(List.of(buds, chosen)), "the car chosen for the wake word is");
        check(Driving.car(List.of(headUnit)) && Driving.car(List.of(handsFree)), "a head unit's car-audio or hands-free class is");
        check(!Driving.car(null), "no outputs");

        same(NMAP, Driving.navIn(NMAP, Driving.State.NONE), "네이버 지도 in front is the map");
        same("", Driving.navIn(YT, nav), "YouTube in front is not");
        same("com.some.navi", Driving.navIn("com.some.navi", new Driving.State(true, false, "com.some.navi")), "the app navigating, though not listed, is");
        same("", Driving.navIn("", nav), "nothing known in front");
        check(PlayRequest.NAV_APPS.equals(Driving.NAV.keySet()), "one list of navigation apps (the play's return uses it too)");
        check(PlayRequest.returnTo(NMAP, YT, OWN) && !PlayRequest.returnTo(YT, YT, OWN), "the play's return is as it was");
    }

    static void notes() {
        Driving.State nav = new Driving.State(true, false, NMAP), both = new Driving.State(true, true, NMAP), car = new Driving.State(false, true, "");
        String start = Driving.note(Driving.State.NONE, nav);
        check(start != null && start.startsWith("[운전 중") && start.contains("네이버 지도 길안내 중") && start.contains("대답하지 마세요"), "the drive's start, silent: " + start);
        check(Driving.note(nav, nav) == null, "the same drive again: no note");
        String more = Driving.note(nav, both);
        check(more != null && more.contains("네이버 지도 길안내 중 · 차에 연결됨"), "the car connected on the way: told once: " + more);
        String end = Driving.note(both, Driving.State.NONE);
        check(end != null && end.startsWith("[운전 끝"), "the drive's end: " + end);
        check(Driving.note(Driving.State.NONE, Driving.State.NONE) == null && Driving.note(null, Driving.State.NONE) == null, "not driving from the start: no note");
        check(Driving.note(Driving.State.NONE, car).contains("차에 연결됨"), "the car alone");
        same("TMAP", Driving.label("com.skt.tmap.ku"), "TMAP by its name"); same("길안내 앱", Driving.label("com.some.navi"), "an unlisted app");
    }

    static void told() {
        String rule = Driving.RULE;
        check(rule.contains("[운전 중") && rule.contains("[운전 끝") && rule.contains("one short sentence"), "the rule reads the note and keeps answers short");
        check(rule.contains("never read or describe the screen"), "the map is never read to answer");
        for (String tool : new String[]{NowPlaying.FUNCTION, DeviceActions.MEDIA, PlayRequest.FUNCTION, DeviceActions.NAVIGATE}) check(rule.contains(tool), "the rule names " + tool);
        check(rule.contains("brings the map back"), "the voice knows the map comes back by itself");
        GeminiProtocol.Options options = new GeminiProtocol.Options();
        String assistant = GeminiProtocol.instructions(GeminiProtocol.ASSISTANT, options);
        check(assistant.contains(rule), "every assistant call (and GPT-Live's voice and hands, which share it) has the rule");
        GeminiProtocol.Options other = new GeminiProtocol.Options(); other.clock = "2026-11-29 Sunday 01:30 (Asia/Seoul, UTC+09:00)";
        String later = GeminiProtocol.instructions(GeminiProtocol.ASSISTANT, other);
        check(later.indexOf(rule) > 0 && assistant.substring(assistant.indexOf(rule)).equals(later.substring(later.indexOf(rule))),
            "the rule is fixed text, the same in every call; the drive comes as a note, never into the instructions");
        check(!GeminiProtocol.instructions(GeminiProtocol.INTERPRETER, options).contains(rule), "the interpreter has no drive rule");
    }

    static void comingBack() {
        Driving.State nav = new Driving.State(true, false, NMAP);
        String words = "한로로 입춘 틀어줘", said = "한로로 ‘입춘’ 틀었어요.";
        check(Driving.comeBack(nav, NMAP, YT, YT, OWN, false, words, said), "YouTube brought over the map and still in front: the map comes back");
        check(Driving.comeBack(nav, NMAP, YT, YT, OWN, null, words, said), "the split not known (no taskbar): it comes back");
        check(Driving.comeBack(new Driving.State(false, true, ""), NMAP, KAKAO, KAKAO, OWN, null, "카톡 온 거 읽어 줘", "엄마가 저녁 먹었냐고 물었어요."), "in the car with the map in front, after reading a message");
        check(!Driving.comeBack(nav, NMAP, YT, YT, OWN, false, "유튜브 열어줘", "유튜브를 열었어요."), "the user asked to see YouTube: it stays");
        check(!Driving.comeBack(nav, NMAP, KAKAO, KAKAO, OWN, null, "카톡 보여 줘", "카톡을 열었어요."), "카톡 보여 줘: it stays");
        check(!Driving.comeBack(nav, NMAP, YT, KAKAO, OWN, null, words, said), "the user went on to another app by themselves: left alone");
        check(!Driving.comeBack(nav, NMAP, YT, NMAP, OWN, null, words, said), "the map is in front again already");
        check(!Driving.comeBack(Driving.State.NONE, NMAP, YT, YT, OWN, null, words, said), "not driving: as on a desk");
        check(!Driving.comeBack(nav, NMAP, YT, YT, OWN, true, words, said), "opened beside the map (the screen split): the map shows");
        check(!Driving.comeBack(nav, NMAP, KAKAO, KAKAO, OWN, null, "엄마한테 카톡 보내 줘", "엄마한테 뭐라고 보낼까요?"), "the job waits for the user there (it asks)");
        check(!Driving.comeBack(nav, NMAP, KAKAO, KAKAO, OWN, null, "엄마한테 카톡 보내 줘", "카톡을 열었어요. 뭐라고 보낼까요?"), "done so far, then a question: it waits there");
        check(!Driving.comeBack(nav, NMAP, YT, YT, OWN, null, words, "유튜브에서 입춘을 못 찾았어요."), "what could not be done: it may go on from that screen");
        check(!Driving.comeBack(nav, NMAP, YT, YT, OWN, null, words, DecisionPhone.handBack("이 화면에서 다음 동작을 찾지 못했어요")), "Decision handed the rest back: the voice's hands go on there");
        check(!Driving.comeBack(nav, "", YT, YT, OWN, null, words, said), "the map was not in front as the job began");
        check(!Driving.comeBack(nav, NMAP, OWN, OWN, OWN, null, words, said), "this app's own screen: not taken for an app brought");
        check(!Driving.comeBack(nav, NMAP, "com.android.systemui", "com.android.systemui", OWN, null, words, said), "the system's shade: not an app brought");
        check(!Driving.comeBack(nav, NMAP, YT, "", OWN, null, words, said), "nothing known in front now: nothing done");
        // A courtesy offer after the result, or a question it quotes, is no question of the job's: it is done.
        check(Driving.comeBack(nav, NMAP, KAKAO, KAKAO, OWN, null, "엄마한테 곧 도착이라고 카톡 보내 줘", "엄마한테 '곧 도착'이라고 보냈어요. 더 필요한 거 있으세요?"), "a courtesy offer after the send");
        check(Driving.comeBack(nav, NMAP, KAKAO, KAKAO, OWN, null, "카톡 보내 줘", "보냈어요. 또 도와드릴까요?"), "or another offer");
        check(Driving.comeBack(nav, NMAP, KAKAO, KAKAO, OWN, null, "카톡 온 거 읽어 줘", "엄마: 언제 와?"), "a message read out that ends in '?'");
        check(Driving.comeBack(nav, NMAP, KAKAO, KAKAO, OWN, null, "카톡 온 거 읽어 줘", "엄마가 ‘언제 와?’라고 보냈어요."), "a question quoted");
        check(Driving.waits("카톡을 열었어요. 뭐라고 보낼까요?") && Driving.waits("엄마한테 뭐라고 보낼까요?") && !Driving.waits("보냈어요. 더 필요한 거 있으세요?"), "what waits for the user");
        // The map a job left covered, kept across turns: the job asked, the user's answer is a new input over the app it opened.
        Driving.Covered covered = new Driving.Covered();
        same(NMAP, covered.start(NMAP, nav), "the map in front as the job begins");
        covered.left(NMAP, KAKAO);
        same(NMAP, covered.start(KAKAO, nav), "the answer's job, over the app the last one left on the map: that map");
        same(NMAP, covered.start(KAKAO, nav), "and again for a retry");
        same("", covered.start(YT, nav), "the user went to another app: no map to bring back");
        same("", covered.start(KAKAO, nav), "and it is forgotten");
        covered.start(NMAP, nav); covered.left(NMAP, KAKAO);
        same(NMAP, covered.start(NMAP, nav), "the map in front again");
        same("", covered.start(KAKAO, nav), "a later job that left nothing over it has none");
        covered.start(NMAP, nav); covered.left(NMAP, KAKAO);
        same("", covered.start(KAKAO, Driving.State.NONE), "the drive ended");
        same("", covered.start(KAKAO, nav), "forgotten with it");

        check(Driving.showOnly("유튜브 열어줘") && Driving.showOnly("카톡 보여 줘.") && Driving.showOnly("사진 띄워 줘요"), "the asks to see an app");
        check(Driving.showOnly("유튜브 열어 줘\n(정리: 유튜브 앱 열기)"), "a hand-off's heard line decides");
        check(!Driving.showOnly("카톡 열어서 엄마한테 보내 줘") && !Driving.showOnly(words) && !Driving.showOnly("메시지 확인해 줘") && !Driving.showOnly(null), "a job with more to it");

        check(Driving.beside(nav, NMAP, true), "driving on a wide screen with the map in front: beside it");
        check(!Driving.beside(nav, NMAP, false) && !Driving.beside(Driving.State.NONE, NMAP, true) && !Driving.beside(nav, "", true), "else in full, as before");
    }
}
