package dev.jun.gyeot.core;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * 좀비폰 점검: which apps could take over or watch the phone (a remote-control trojan reads the screen and taps for itself through
 * accessibility, becomes a device admin so it cannot be removed, reads the codes in notifications and texts, covers the bank app
 * with its own screen, starts at boot with no icon), ranked by how much of that each holds and where it came from, in plain words,
 * with what to do. And 데이터 탈취: which apps from outside a store can read texts, contacts, the call log or the location, and
 * which sent a lot while unseen. It reads the facts the Android side gathered (PhoneCheck); it is a check of signs, not a virus
 * scanner, and it says "의심" only of an app from outside a store holding the powers a trojan needs. Samsung's and Google's own
 * apps are not listed; an app from a store or moved from the old phone is listed only as something to check calmly.
 */
public final class ZombieCheck {
    private ZombieCheck() {}
    /** HIGH: 의심 (from outside a store, with the powers to control or watch). CHECK: 확인 권장. NOTE: 참고. */
    public enum Level {
        HIGH("의심"), CHECK("확인 권장"), NOTE("참고");
        public final String word;
        Level(String word) { this.word = word; }
    }
    public record Suspect(PhoneRisk.App app, Level level, int score, List<String> reasons, String source, String guide) {}
    /**
     * A change worth telling at once: kind 접근성, 기기 관리자, 알림 접근, 문자 읽기, 원격 조종 설치 or 스토어 밖 설치. urgency: 0 a
     * suspect or a remote-control app, 1 a device admin, 2 accessibility, 3 notification access, 4 an app appearing (most urgent first).
     */
    public record Alert(String id, String label, String kind, String title, String text, int urgency) {}
    /** The alerts told one by one (the most urgent, at most three) and the count left for the one summary notification. */
    public record Telling(List<Alert> each, int summary) {}
    /**
     * How a scan's changes are told: the most urgent alerts first, three of them each on its own notification, and every other
     * change (urgent ones beyond three included: 검토, they were dropped in package order) counted in the summary. alerts: all the
     * changes the scan recorded as worth telling (the urgent ones among them).
     */
    public static Telling telling(List<Alert> urgent, int alerts) {
        List<Alert> sorted = new ArrayList<>(urgent);
        sorted.sort(Comparator.comparingInt(Alert::urgency));
        List<Alert> each = List.copyOf(sorted.subList(0, Math.min(3, sorted.size())));
        return new Telling(each, Math.max(0, Math.max(alerts, urgent.size()) - each.size()));
    }
    /** One app's data while not on screen (bytes), from NetworkStatsManager. */
    public record Traffic(String id, long sent, long received) {}
    /** An app's background data: flagged when it looks like something sending the phone's data out. */
    public record Use(PhoneRisk.App app, long sent, long received, boolean flagged, String reason, String guide) {}

    static final long DAY = 24L * 60 * 60 * 1000;
    /** Apps moved over from the old phone or a backup: not installed from a file, though not by a store either. */
    static final Set<String> MOVERS = Set.of("com.sec.android.easyMover", "com.sec.android.easyMover.Agent", "com.google.android.apps.restore",
        "com.google.android.setupwizard", "com.samsung.android.scloud",
        // The phone maker's and Google's own installers: Galaxy Wearable installs the watch's plugins (which read notifications to show
        // them on the watch), Wear OS its companions, Play services its modules.
        "com.samsung.android.app.watchmanager", "com.samsung.android.app.watchmanager2", "com.google.android.wearable.app", "com.google.android.gms");
    private static final Map<String, String> PLACES = Map.ofEntries(
        Map.entry("com.android.vending", "Play 스토어"), Map.entry("com.sec.android.app.samsungapps", "Galaxy Store"),
        Map.entry("com.skt.skaf.A000Z00040", "원스토어"), Map.entry("com.kt.olleh.storefront", "원스토어"), Map.entry("com.lguplus.appstore", "원스토어"),
        Map.entry("com.sec.android.easyMover", "스마트 스위치로 옮겨 온 앱"), Map.entry("com.sec.android.easyMover.Agent", "스마트 스위치로 옮겨 온 앱"),
        Map.entry("com.google.android.apps.restore", "Google 백업에서 복원한 앱"), Map.entry("com.google.android.setupwizard", "Google 백업에서 복원한 앱"),
        Map.entry("com.samsung.android.scloud", "삼성 클라우드에서 복원한 앱"),
        Map.entry("com.samsung.android.app.watchmanager", "Galaxy Wearable이 설치한 앱"), Map.entry("com.samsung.android.app.watchmanager2", "Galaxy Wearable이 설치한 앱"),
        Map.entry("com.google.android.wearable.app", "Wear OS 앱이 설치한 앱"), Map.entry("com.google.android.gms", "Google Play 서비스가 설치한 앱"),
        Map.entry("com.android.chrome", "Chrome에서 받은 파일로 설치"), Map.entry("com.sec.android.app.sbrowser", "삼성 인터넷에서 받은 파일로 설치"),
        Map.entry("com.nhn.android.search", "네이버 앱에서 받은 파일로 설치"), Map.entry("com.kakao.talk", "카카오톡에서 받은 파일로 설치"),
        Map.entry("org.telegram.messenger", "텔레그램에서 받은 파일로 설치"), Map.entry("com.whatsapp", "WhatsApp에서 받은 파일로 설치"),
        Map.entry("com.samsung.android.messaging", "문자로 받은 파일로 설치"), Map.entry("com.google.android.apps.messaging", "문자로 받은 파일로 설치"),
        Map.entry("com.sec.android.app.myfiles", "파일 앱(내 파일)에서 설치"), Map.entry("com.google.android.documentsui", "파일 앱에서 설치"),
        Map.entry("com.google.android.apps.nbu.files", "파일 앱(Files)에서 설치"), Map.entry("com.google.android.packageinstaller", "설치 파일(APK)로 설치"),
        Map.entry("com.android.packageinstaller", "설치 파일(APK)로 설치"), Map.entry("com.android.shell", "컴퓨터(adb)로 설치"));

    /** Installed by a store or moved from the old phone (or a system app): the powers it holds were most likely given on purpose. */
    public static boolean trusted(PhoneRisk.App app) { return PhoneRisk.fromStore(app) || MOVERS.contains(app.installer()); }
    /** Where an app came from, in words: "Play 스토어", "스토어 밖 · 카카오톡에서 받은 파일로 설치", "설치 경로를 알 수 없음 …". */
    public static String source(PhoneRisk.App app) {
        if (app.system()) return "기본 앱";
        String installer = app.installer() == null ? "" : app.installer();
        if (installer.isBlank()) return "설치 경로를 알 수 없음 (컴퓨터나 설치 파일로 설치)";
        String place = PLACES.get(installer);
        if (trusted(app)) return place != null ? place : "스토어 설치";
        return "스토어 밖 · " + (place != null ? place : installer + "에서 설치");
    }

    private static boolean has(PhoneRisk.App app, String... permissions) {
        for (String p : permissions) if (app.granted().contains(p)) return true;
        return false;
    }
    private static boolean sms(PhoneRisk.App app) { return has(app, "SEND_SMS", "READ_SMS", "RECEIVE_SMS", "RECEIVE_MMS", "RECEIVE_WAP_PUSH"); }
    private static boolean calls(PhoneRisk.App app) { return has(app, "READ_CALL_LOG", "PROCESS_OUTGOING_CALLS", "ANSWER_PHONE_CALLS", "CALL_PHONE"); }
    private static boolean hiddenBoot(PhoneRisk.App app) { return !app.launcher() && has(app, "RECEIVE_BOOT_COMPLETED"); }
    private static boolean readsTexts(PhoneRisk.App app) { return has(app, "READ_SMS", "RECEIVE_SMS"); }
    /** Installed by hand from a file someone handed over (a messenger, a browser, a file app): not a store, not a computer (adb). */
    private static boolean handed(PhoneRisk.App app) {
        String installer = app.installer() == null ? "" : app.installer();
        return !trusted(app) && !installer.isBlank() && !installer.equals("com.android.shell");
    }
    /**
     * Remote-support apps that let someone else see and control this phone (검토: the voice-phishing takeover, "검찰입니다 … AnyDesk를
     * 설치하세요"): by their own packages, or their name. Apps that only control other computers (TeamViewer Remote Control, Chrome 원격
     * 데스크톱) are not these. TeamViewer QuickSupport controls a Samsung phone through Samsung's own path, with no accessibility.
     */
    private static final List<String> REMOTE_IDS = List.of("com.anydesk.", "com.teamviewer.quicksupport", "com.teamviewer.host", "com.carriez.flutter_hbb",
        "com.rsupport.rv", "com.rsupport.remotecall", "com.rsupport.rs.", "com.sand.airdroid", "com.sand.airmirror", "com.splashtop.streamer", "com.splashtop.sos",
        "com.logmein.rescue", "com.zoho.assist.agent", "com.islonline.isllight", "com.remotepc.");
    private static final java.util.regex.Pattern REMOTE_NAME = java.util.regex.Pattern.compile("(?i)anydesk|quick\\s*support|rustdesk|remote\\s*(?:view|call|support)|airdroid|애니데스크|팀뷰어\\s*퀵|원격\\s*(?:지원|제어|조종|상담)");
    public static boolean remote(PhoneRisk.App app) {
        if (app == null || app.system() || app.self()) return false;
        for (String id : REMOTE_IDS) if (app.id().startsWith(id)) return true;
        return REMOTE_NAME.matcher(app.label() == null ? "" : app.label()).find();
    }
    static final String REMOTE_WHY = "원격 조종 앱이라 다른 사람이 이 휴대폰 화면을 보고 대신 누를 수 있어요";
    static final String REMOTE_GUIDE = "전화로 누가 설치·허용하라고 했다면 보이스피싱이에요: 전화를 끊고 앱을 지우세요. 직접 쓰는 앱이면 그대로 두세요.";

    /**
     * The apps that could control or watch the phone, most serious first (그 안에서 점수 순). Not system apps, not this app. A
     * store or moved app with accessibility, admin, notification access or SMS is CHECK (calmly: "직접 켠 기능이면 그대로");
     * an app from outside a store with those powers is HIGH; one from outside a store with none, a NOTE.
     */
    public static List<Suspect> rank(List<PhoneRisk.App> apps, long now) {
        List<Suspect> out = new ArrayList<>();
        for (PhoneRisk.App app : apps) {
            if (app.system() || app.self()) continue;
            Suspect s = assess(app, now);
            if (s != null) out.add(s);
        }
        out.sort(Comparator.comparingInt((Suspect s) -> s.level().ordinal()).thenComparing(Comparator.comparingInt(Suspect::score).reversed())
            .thenComparing(s -> s.app().label()));
        return out;
    }
    static Suspect assess(PhoneRisk.App app, long now) {
        boolean outside = !trusted(app), unknown = app.installer() == null || app.installer().isBlank() || app.installer().equals("com.android.shell");
        List<String> reasons = new ArrayList<>();
        int score = 0;
        if (app.accessibility()) { score += 40; reasons.add("접근성 서비스가 켜져 있어 화면 내용을 읽고 대신 누를 수 있어요"); }
        if (app.admin()) { score += 30; reasons.add("기기 관리자라 쉽게 지울 수 없고 화면 잠금·초기화를 할 수 있어요"); }
        if (app.notifications()) { score += 20; reasons.add("알림 접근으로 문자·인증번호 알림을 읽을 수 있어요"); }
        if (app.overlay() && app.accessibility()) { score += 20; reasons.add("다른 앱 위에 화면을 덮을 수 있어요 (가짜 은행·로그인 화면에 쓰이는 조합)"); }
        else if (app.overlay() && outside) { score += 5; reasons.add("다른 앱 위에 표시할 수 있어요"); }
        if (has(app, "SEND_SMS")) { score += 15; reasons.add("문자를 보낼 수 있어요"); }
        if (has(app, "READ_SMS", "RECEIVE_SMS")) { score += 15; reasons.add("문자(인증번호 포함)를 읽을 수 있어요"); }
        if (has(app, "CALL_PHONE") && has(app, "READ_CALL_LOG", "PROCESS_OUTGOING_CALLS", "ANSWER_PHONE_CALLS")) { score += 15; reasons.add("전화를 걸고 통화를 가로챌 수 있어요"); }
        else if (has(app, "READ_CALL_LOG")) { score += 10; reasons.add("통화 기록을 읽을 수 있어요"); }
        if (app.installs()) { score += 10; reasons.add("다른 앱을 설치할 수 있게 허용돼 있어요"); }
        if (hiddenBoot(app)) { score += 25; reasons.add("실행 아이콘 없이 휴대폰이 켜질 때 스스로 시작해요"); }
        else if (!app.launcher() && outside) { score += 5; reasons.add("실행 아이콘이 없어요"); }
        boolean remote = remote(app);
        if (remote) { score += 30; reasons.add(0, REMOTE_WHY); }
        boolean control = app.accessibility() || app.admin() || app.notifications() || sms(app) || calls(app) || remote;
        if (outside) score += unknown ? 15 : 25;
        boolean lately = app.installed() > 0 && now - app.installed() < 7 * DAY;
        if ((outside || remote) && lately) {
            long days = Math.max(0, (now - app.installed()) / DAY);
            score += 5; reasons.add(days == 0 ? "오늘 설치됐어요" : days + "일 전에 설치됐어요");
        }
        Level level;
        // 의심: from outside a store with a trojan's powers (a fake 택배 조회 app from a text link reading the codes included), or a
        // remote-control app installed this week, from a store too: the voice-phishing caller has it installed from Play.
        if (outside && (app.accessibility() || app.admin() || (app.notifications() && sms(app)) || (control && hiddenBoot(app)) || (handed(app) && readsTexts(app)))) level = Level.HIGH;
        else if (remote && lately) level = Level.HIGH;
        else if (control || (outside && hiddenBoot(app))) level = Level.CHECK;
        else if (outside) level = Level.NOTE;
        else return null;
        if (level == Level.NOTE && reasons.isEmpty()) reasons.add("특별한 권한은 없어요");
        return new Suspect(app, level, score, reasons, source(app), guide(app, level));
    }
    /** What to do, short enough for the two lines under a menu's title (the steps' order: an admin app cannot be removed first). */
    static String guide(PhoneRisk.App app, Level level) {
        if (remote(app)) return REMOTE_GUIDE;
        if (level == Level.HIGH) {
            if (app.admin()) return "기기 관리자 해제 → " + (app.accessibility() ? "접근성 끄기 → " : "") + "앱 삭제 순서로 하세요.";
            if (app.accessibility()) return "기억에 없으면 접근성을 끄고 앱을 지우세요.";
            if (app.notifications()) return "기억에 없으면 알림 접근을 끄고 앱을 지우세요.";
            return "문자·링크로 받은 앱이면 바로 지우세요. 그동안 인터넷을 막아 둘 수 있어요.";
        }
        if (level == Level.CHECK)
            return trusted(app) ? "직접 켠 기능이면 그대로 두세요. 기억에 없으면 그 권한만 끄세요." : "직접 설치한 앱이 아니면 지우세요. 그동안 인터넷을 막아 둘 수 있어요.";
        return "직접 설치한 앱이면 괜찮아요. 모르는 앱이면 지우세요.";
    }
    /** After a suspect is removed (shown under the suspects). */
    public static final String AFTER = "지운 뒤 Play 프로텍트로 다시 검사하세요. 그 앱이 있을 때 은행 앱을 썼다면 다른 기기에서 비밀번호를 바꾸세요.";

    /**
     * A change SecurityWatch saw that is told at once: an app given accessibility, device admin or notification access, a
     * remote-control app installed or switched on, an app from a file reading texts, or an app from outside a store appearing. gained: the powers it newly holds (SecurityWatch.powers' words); isNew: not in the last scan.
     * null for anything else, for system apps and for this app.
     */
    public static Alert alert(PhoneRisk.App app, List<String> gained, boolean isNew) {
        if (app == null || app.self() || app.system()) return null;
        boolean outside = !trusted(app);
        String name = app.label();
        if (remote(app) && (gained.contains("접근성") || isNew)) {
            boolean on = gained.contains("접근성");
            return new Alert(app.id(), name, on ? "접근성" : "원격 조종 설치", "원격 조종 앱 · " + name + (on ? "에 접근성 권한" : " 설치"),
                source(app) + " · 다른 사람이 이 휴대폰 화면을 보고 대신 누를 수 있어요. 전화로 누가 설치·허용하라고 했다면 보이스피싱이에요: 전화를 끊고 "
                    + (on ? "접근성을 끈 뒤 앱을 지우세요." : "앱을 지우세요."), 0);
        }
        for (String kind : List.of("접근성", "기기 관리자", "알림 접근")) {
            if (!gained.contains(kind)) continue;
            String what = switch (kind) {
                case "접근성" -> "화면 내용을 읽고 대신 누를 수 있어요.";
                case "기기 관리자" -> "쉽게 지울 수 없고 화면 잠금·초기화를 할 수 있어요.";
                default -> "문자·인증번호 알림을 읽을 수 있어요.";
            };
            String off = switch (kind) {
                case "접근성" -> "직접 켠 게 아니면 접근성에서 끄세요.";
                case "기기 관리자" -> "직접 허용한 게 아니면 기기 관리자를 해제하세요.";
                default -> "직접 허용한 게 아니면 알림 접근을 끄세요.";
            };
            String title = outside ? "좀비폰 의심 · " + name + "에 " + kind + " 권한" : "새 " + (kind.equals("접근성") ? "접근성 서비스" : kind.equals("기기 관리자") ? "기기 관리자" : "알림 접근") + " · " + name;
            int urgency = outside ? 0 : kind.equals("기기 관리자") ? 1 : kind.equals("접근성") ? 2 : 3;
            return new Alert(app.id(), name, kind, title, source(app) + " · " + what + " " + off, urgency);
        }
        // An app from a text, a messenger or a browser that reads texts: the fake 택배·청첩장 app taking the codes.
        if (handed(app) && readsTexts(app) && (isNew || gained.contains("READ_SMS") || gained.contains("RECEIVE_SMS")))
            return new Alert(app.id(), name, "문자 읽기", "좀비폰 의심 · " + name + "에 문자 권한",
                source(app) + " · 문자(인증번호 포함)를 읽고 보낼 수 있어요. 가짜 택배·청첩장 앱이 이렇게 들어와요. 직접 설치한 앱이 아니면 지우세요.", 0);
        if (isNew && outside)
            return new Alert(app.id(), name, "스토어 밖 설치", "스토어 밖 앱 설치 · " + name, source(app) + ". 직접 설치한 앱이 아니면 지우세요. 앱 정보에서 권한을 볼 수 있어요.", 4);
        return null;
    }

    private static final String[][] PRIVATE = {{"READ_SMS", "문자"}, {"RECEIVE_SMS", "문자"}, {"READ_CONTACTS", "연락처"}, {"READ_CALL_LOG", "통화 기록"},
        {"ACCESS_BACKGROUND_LOCATION", "항상 위치"}, {"RECORD_AUDIO", "마이크"}, {"CAMERA", "카메라"}, {"READ_MEDIA_IMAGES", "사진"}, {"READ_EXTERNAL_STORAGE", "파일"},
        {"GET_ACCOUNTS", "계정 목록"}, {"READ_PHONE_NUMBERS", "전화번호"}};
    /**
     * 데이터 탈취: apps from outside a store that can read private things (texts, contacts, the call log, the location all the time,
     * the microphone, the camera), the most first. Store apps are left to 앱 점검: a messenger reading contacts is what it is for.
     */
    public static List<Suspect> readers(List<PhoneRisk.App> apps) {
        List<Suspect> out = new ArrayList<>();
        for (PhoneRisk.App app : apps) {
            if (app.system() || app.self() || trusted(app)) continue;
            List<String> what = new ArrayList<>();
            for (String[] p : PRIVATE) if (app.granted().contains(p[0]) && !what.contains(p[1])) what.add(p[1]);
            if (what.isEmpty()) continue;
            List<String> reasons = new ArrayList<>(List.of(String.join("·", what) + "에 접근할 수 있어요"));
            out.add(new Suspect(app, what.size() >= 2 || what.contains("문자") ? Level.CHECK : Level.NOTE, what.size(), reasons, source(app),
                "권한에서 필요 없는 것을 '허용 안 함'으로 바꾸세요. 모르는 앱이면 지우세요."));
        }
        out.sort(Comparator.comparingInt((Suspect s) -> s.level().ordinal()).thenComparing(Comparator.comparingInt(Suspect::score).reversed()));
        return out;
    }

    static final long MB = 1L << 20;
    /**
     * What apps sent and received while not on screen, flagged when it looks like the phone's data going out: an app from outside a
     * store that sent 10MB or more, or an app with no icon that sent 5MB or more. Store apps that sent 100MB or more are listed too,
     * unflagged (a photo backup does that). Only apps among `apps` (it can name them); flagged first, then by what was sent.
     */
    public static List<Use> traffic(List<Traffic> traffic, List<PhoneRisk.App> apps) {
        Map<String, PhoneRisk.App> byId = new HashMap<>();
        for (PhoneRisk.App app : apps) byId.put(app.id(), app);
        List<Use> out = new ArrayList<>();
        for (Traffic t : traffic) {
            PhoneRisk.App app = byId.get(t.id());
            if (app == null || app.system() || app.self()) continue;
            String sent = size(t.sent());
            if (!trusted(app) && t.sent() >= 10 * MB)
                out.add(new Use(app, t.sent(), t.received(), true, "스토어 밖 앱이 화면에 없을 때 " + sent + "를 보냈어요",
                    "모르는 앱이면 인터넷을 막고 지우세요. 아는 앱이면 백그라운드 데이터를 끄세요."));
            else if (!app.launcher() && t.sent() >= 5 * MB)
                out.add(new Use(app, t.sent(), t.received(), true, "실행 아이콘 없는 앱이 화면에 없을 때 " + sent + "를 보냈어요",
                    "어떤 앱인지 모르면 인터넷을 막고 앱 정보에서 확인하세요."));
            else if (t.sent() >= 100 * MB)
                out.add(new Use(app, t.sent(), t.received(), false, "화면에 없을 때 " + sent + "를 보냈어요. 사진·파일 백업 앱이면 정상이에요",
                    "백업 앱이 아니면 앱 정보 → 모바일 데이터에서 확인하세요."));
        }
        out.sort(Comparator.comparing((Use u) -> !u.flagged()).thenComparing(Comparator.comparingLong(Use::sent).reversed()));
        return out;
    }
    public static String size(long bytes) {
        if (bytes >= 1L << 30) return String.format(java.util.Locale.ROOT, "%.1fGB", bytes / (double) (1L << 30));
        if (bytes >= MB) return (bytes / MB) + "MB";
        return Math.max(1, bytes / 1024) + "KB";
    }
}
