package dev.jun.gyeot.core;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.regex.Pattern;

/**
 * Whether the user is driving, as the voice assistant knows it, and what follows from it. On the drive (준, 네이버 지도
 * 길안내를 앞에 두고 유튜브 노래를 켠 채 오른쪽 바의 음성 비서를 썼다) the assistant behaved as if the phone lay on a desk: it read
 * the map to answer music questions, gave 9 to 16 second answers, and after "한로로 입춘 틀어줘" left YouTube in front with
 * nothing bringing the map back. The app knew it all: the navigation app's ongoing notification, the car's Bluetooth.
 *
 * <p>Navigation runs when a notification says so (its category is navigation, or a navigation app keeps an ongoing one);
 * the phone is in the car when the car chosen for the wake word, or a car's Bluetooth class, is an output. Either is
 * driving. The voice is told once when that starts and when it ends (note), and its fixed rule (RULE) says what to do
 * then: one short sentence, no reading of the screen when a direct tool does the job. After a job of the app's own that
 * brought another app over the map, the map comes back (comeBack), only when the user did not move on by themselves and
 * did not ask to see that app. Pure Java: tools/DrivingRegression checks it, DriveWatch and NavBack use it on the phone.
 */
public final class Driving {
    private Driving() {}

    /** Navigation apps and what they are called; the map comes back after a job when one of them was in front. */
    public static final Map<String, String> NAV = Map.of(
        "com.nhn.android.nmap", "네이버 지도", "com.skt.tmap.ku", "TMAP", "com.skt.skaf.l001mtm091", "TMAP",
        "com.locnall.KimGiSa", "카카오내비", "com.kakaomobility.navi", "카카오내비", "net.daum.android.map", "카카오맵",
        "com.google.android.apps.maps", "Google 지도", "com.waze", "Waze");
    /** Android's category for a navigation app's turn-by-turn notification (Notification.CATEGORY_NAVIGATION). */
    public static final String CATEGORY = "navigation";
    /** Bluetooth device classes a car's head unit gives itself (BluetoothClass.Device.AUDIO_VIDEO_CAR_AUDIO, _HANDSFREE). */
    public static final int CAR_AUDIO = 0x0420, HANDSFREE = 0x0408;

    /** A notification showing, as the drive reads it: whose, its category, ongoing, a foreground service's. No words. */
    public record Notice(String pkg, String category, boolean ongoing, boolean foreground) {
        public Notice { pkg = pkg == null ? "" : pkg; category = category == null ? "" : category; }
    }
    /** Whether a notification says navigation runs: its category is navigation, or a navigation app keeps it up. */
    public static boolean navigates(Notice n) {
        if (n == null || n.pkg().isEmpty()) return false;
        return CATEGORY.equals(n.category()) || NAV.containsKey(n.pkg()) && (n.ongoing() || n.foreground());
    }
    /**
     * Whether the phone is in the car: a Bluetooth output is the car chosen for the wake word, or calls itself a car (car
     * audio, hands-free). Earphones, a Bluetooth speaker or an output of no known class are not.
     */
    public static boolean car(List<VoiceRoute.Output> outputs) {
        if (outputs == null) return false;
        for (VoiceRoute.Output o : outputs) if (o.kind() == VoiceRoute.Kind.BLUETOOTH && (o.car() || o.bluetoothClass() == CAR_AUDIO || o.bluetoothClass() == HANDSFREE)) return true;
        return false;
    }

    /** navigating: a navigation notification shows (navPkg is whose, "" for none); car: the phone is in the car. */
    public record State(boolean navigating, boolean car, String navPkg) {
        public State { navPkg = navPkg == null ? "" : navPkg; }
        public static final State NONE = new State(false, false, "");
        /** Driving: navigation runs, or the phone is in the car. */
        public boolean driving() { return navigating || car; }
    }
    /** The state from the notifications showing now and the car (a navigation app's own notification before any other). */
    public static State of(List<Notice> showing, boolean car) {
        String nav = "";
        if (showing != null) {
            for (Notice n : showing) if (navigates(n) && NAV.containsKey(n.pkg())) { nav = n.pkg(); break; }
            if (nav.isEmpty()) for (Notice n : showing) if (navigates(n)) { nav = n.pkg(); break; }
        }
        return new State(!nav.isEmpty(), car, nav);
    }
    /** What a navigation app is called ("길안내 앱" for one not listed). */
    public static String label(String pkg) { String name = pkg == null ? null : NAV.get(pkg); return name == null ? "길안내 앱" : name; }

    private static final String HEAD = " · 앱이 알려 주는 상황이에요, 대답하지 마세요] ";
    /**
     * The silent note for the voice when the drive changed (null when nothing changed it should hear): "[운전 중 …] 네이버 지도
     * 길안내 중 · 차에 연결됨" as driving starts or what it is made of changes, "[운전 끝 …]" once it is over. Not driving
     * from the start is no note.
     */
    public static String note(State before, State now) {
        String was = words(before), is = words(now);
        if (is.equals(was)) return null;
        if (!is.isEmpty()) return "[운전 중" + HEAD + is + ".";
        return "[운전 끝" + HEAD + "길안내도 차 연결도 없어요. 평소처럼 대답하세요.";
    }
    /** The drive in a few words ("" when not driving). */
    public static String words(State s) {
        if (s == null || !s.driving()) return "";
        List<String> parts = new ArrayList<>();
        if (s.navigating()) parts.add(label(s.navPkg()) + " 길안내 중");
        if (s.car()) parts.add("차에 연결됨");
        return String.join(" · ", parts);
    }

    /**
     * For every assistant call and GPT-Live's hands, among the fixed rules (the prefix stays the same whether or not the
     * user drives; the note says when). Constant text.
     */
    public static final String RULE = " A note that begins with [운전 중 means the user is driving now (navigation runs or the phone is connected to the car), until a note begins with [운전 끝."
        + " While driving, answer in one short sentence, and never read or describe the screen to answer: it shows the map."
        + " Use the direct tools instead of phone_screen or phone_action whenever one does the job: " + NowPlaying.FUNCTION + " for what plays, " + DeviceActions.MEDIA
        + " for play, pause and next, " + PlayRequest.FUNCTION + " to play something by its name, " + DeviceActions.NAVIGATE + " for directions."
        + " When a job of yours brought another app in front, the app brings the map back by itself afterwards; do not open the map again."
        + " The navigation voice, a song or the radio heard in the car is not the user.";

    /** The navigation app the user has in front (front, when it is one or the one navigating), "" otherwise. */
    public static String navIn(String front, State s) {
        if (front == null || front.isBlank()) return "";
        return NAV.containsKey(front) || s != null && front.equals(s.navPkg()) ? front : "";
    }

    // "카톡 열어 줘", "유튜브 보여 줘", "사진 띄워 줘": the app is what the user wants in front. A job with more to it ends in
    // another verb ("…보내 줘", "…틀어 줘", "…확인해 줘").
    private static final Pattern SHOW = Pattern.compile("(?:열어|보여|띄워|켜)\\s*(?:줘|주세요|줄래|줄래요|봐|봐요|줘요|주라|줘봐)?\\s*(?:요)?[.!~…\\s]*$");
    /** Words that only ask to see an app or a screen: after them it stays in front. */
    public static boolean showOnly(String words) {
        if (words == null) return false;
        String w = words.strip().replaceAll("[?？]+$", "").strip();
        int line = w.indexOf('\n');
        if (line >= 0) w = w.substring(0, line).strip();
        return !w.isEmpty() && SHOW.matcher(w).find();
    }

    /**
     * Whether a job's end brings the map back: driving; a navigation app was in front as the job began (navBefore); the job
     * left another app in front (brought: the app its last step saw, not this app or the system's) and that app is still
     * in front (the user did not move on by themselves); the screen is not split (opened beside the map, the map shows);
     * the user did not ask to see that app (showOnly); and the job's answer says it is done: one that asks the user
     * something the job still needs waits for them there (waits), one that says what could not be done or hands the rest back
     * (DecisionPhone.HANDED_BACK) may go on from that screen. split: null when not known.
     */
    public static boolean comeBack(State s, String navBefore, String brought, String frontNow, String own, Boolean split, String words, String answer) {
        if (s == null || !s.driving() || blank(navBefore) || blank(brought) || blank(frontNow)) return false;
        if (brought.equals(navBefore) || brought.equals(own) || brought.startsWith("com.android.systemui")) return false;
        if (!brought.equals(frontNow) || Boolean.TRUE.equals(split)) return false;
        String own_ = ownWords(answer);
        if (showOnly(words) || waits(answer) || PhoneTools.claimsNoSuccess(own_)) return false;
        return answer == null || !answer.strip().startsWith(DecisionPhone.HANDED_BACK);
    }
    // What a report quotes (a message sent, a message read out: ‘곧 도착’, "엄마: 언제 와?") is no question of the job's own.
    private static final Pattern QUOTED = Pattern.compile("[‘'\"“「『][^’'\"”」』]*[’'\"”」』]");
    private static final Pattern READ_LINE = Pattern.compile("(?m)^\\s*[^\\s:：]{1,12}\\s*[:：].*$");
    // A courtesy offer at the end ("더 필요한 거 있으세요?", "또 도와드릴까요?") asks for nothing the job needs.
    private static final Pattern OFFER = Pattern.compile("(?:^|[.!?？。…\\s])\\s*(?:더|또|다른|그\\s*밖에|그밖에|추가로|혹시\\s*더)[^.!?？。]{0,24}(?:까요|있으세요|있으신가요|있을까요|필요하세요|필요하신가요|말씀해\\s*주세요|말해\\s*주세요)[\\s.!?？~…]*$");
    /** A report without what it quotes: what the job itself says. */
    static String ownWords(String answer) {
        if (answer == null) return "";
        return READ_LINE.matcher(QUOTED.matcher(answer).replaceAll("“”")).replaceAll("").strip();
    }
    /**
     * Whether a job's answer waits for the user there: its own words (not a message it quotes) end in a question, other
     * than a courtesy offer after the result ("보냈어요. 더 필요한 거 있으세요?" is done; "카톡을 열었어요. 뭐라고 보낼까요?" waits).
     */
    public static boolean waits(String answer) {
        String own = ownWords(answer);
        String asked = OFFER.matcher(own).replaceAll("").strip();
        return VoiceAddress.asks(asked);
    }

    /**
     * The map a job left covered, kept across the user's turns: a job that asks something stays in the app it opened, and
     * the answer is a new input, by when the app in front is that app, not the map (준's "엄마한테 카톡 보내 줘" → "뭐라고
     * 보낼까요?" → "곧 도착한다고": the map never came back). It holds until the map is in front again, the user goes to
     * another app, or the drive ends. Main thread.
     */
    public static final class Covered {
        private String nav = "", by = "";
        /** The navigation app for a job beginning now (front: the app in front): the map in front, or the map the last job left under it. */
        public String start(String front, State s) {
            if (s == null || !s.driving()) { clear(); return ""; }
            String map = navIn(front, s);
            if (!map.isEmpty()) { nav = map; by = ""; return map; }
            if (!nav.isEmpty() && !by.isEmpty() && by.equals(front)) return nav;
            clear();
            return "";
        }
        /** A job that began over navBefore ended with brought in front (whether or not the map came back). */
        public void left(String navBefore, String brought) {
            if (blank(navBefore) || blank(brought) || brought.equals(navBefore)) return;
            nav = navBefore; by = brought;
        }
        public void clear() { nav = ""; by = ""; }
    }
    /** Whether an app the job opens goes beside the map instead (a wide screen with this app's taskbar, while driving). */
    public static boolean beside(State s, String navBefore, boolean wide) { return wide && s != null && s.driving() && !blank(navBefore); }
    private static boolean blank(String s) { return s == null || s.isBlank(); }
}
