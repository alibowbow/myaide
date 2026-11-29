package dev.jun.gyeot.core;

import java.util.List;
import java.util.Locale;

/**
 * The phone's quick settings 퍼레 can switch itself (준: "휴대폰 절전모드로 전환 같은거 수행을 못해", "다크모드 절전모드 이런 것
 * 가능하게"; until then 퍼레 only opened the settings screen and the user switched it): each one by the words its tile shows on
 * Samsung's and stock Android's quick panel, and whether a tile's words say it is on. PhoneService finds the tile and taps it.
 * Pure Java.
 */
public final class QuickToggles {
    private QuickToggles() {}
    public record Toggle(String id, String name, List<String> labels) {}
    public static final List<Toggle> ALL = List.of(
        new Toggle("dark", "다크 모드", List.of("다크 모드", "Dark mode", "Dark theme", "어두운 테마")),
        new Toggle("battery_saver", "절전 모드", List.of("절전 모드", "절전", "Power saving", "Battery saver")),
        new Toggle("wifi", "와이파이", List.of("Wi-Fi", "와이파이", "WiFi")),
        new Toggle("bluetooth", "블루투스", List.of("블루투스", "Bluetooth")),
        new Toggle("airplane", "비행기 탑승 모드", List.of("비행기 탑승 모드", "비행기 모드", "Airplane mode", "Flight mode")),
        new Toggle("dnd", "방해 금지", List.of("방해 금지", "Do not disturb")),
        new Toggle("rotate", "자동 회전", List.of("자동 회전", "Auto rotate", "세로", "Portrait")),
        new Toggle("location", "위치", List.of("위치", "Location")),
        new Toggle("eye_comfort", "편안하게 화면 보기", List.of("편안하게 화면 보기", "블루라이트 필터", "Eye comfort shield", "Night Light", "야간 조명")),
        new Toggle("hotspot", "모바일 핫스팟", List.of("모바일 핫스팟", "핫스팟", "Mobile Hotspot", "Hotspot")),
        new Toggle("nfc", "NFC", List.of("NFC")),
        new Toggle("data", "모바일 데이터", List.of("모바일 데이터", "Mobile data")));
    /** The ids, for the tool's enum. */
    public static List<String> ids() { return ALL.stream().map(Toggle::id).toList(); }
    /** The toggle with this id, or null. */
    public static Toggle of(String id) { for (Toggle t : ALL) if (t.id().equals(id)) return t; return null; }

    /** The toggle these words are exactly the name of ("다크모드", "절전 모드", "블루투스"), or null. */
    public static Toggle find(String words) {
        String w = plain(words).replaceFirst("^(휴대폰|핸드폰|폰)", "");
        for (Toggle t : ALL) for (String label : t.labels()) if (w.equals(plain(label))) return t;
        return null;
    }
    private static String plain(String text) { return text == null ? "" : text.replaceAll("\\s+", "").toLowerCase(Locale.ROOT); }
    /** Whether a tile's words (its text or its description: "다크 모드, 꺼짐") name this toggle: they begin with one of its labels. */
    public static boolean names(Toggle t, String words) {
        String w = plain(words); if (w.isEmpty()) return false;
        for (String label : t.labels()) { String l = plain(label); if (w.equals(l) || w.startsWith(l + ",") || w.startsWith(l + ".") || w.startsWith(l) && w.length() <= l.length() + 12) return true; }
        return false;
    }
    /** What a tile's words say of it: true on, false off, null when they do not say. */
    public static Boolean state(String words) {
        String w = plain(words);
        if (w.contains("꺼짐") || w.contains("사용안함") || w.contains(",off")) return false;
        if (w.contains("켜짐") || w.contains("사용중") || w.contains(",on")) return true;
        return null;
    }
}
