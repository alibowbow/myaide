package dev.jun.gyeot.core;

import java.time.Instant;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.regex.Pattern;

/** On-device, extractive views of KakaoTalk notification excerpts, never a transcript or a model instruction. */
public final class KakaoDeskCore {
    public static final String PKG = "com.kakao.talk";
    private static final int MAX_ROOMS = 20, MAX_LINES = 16;
    private static final Pattern SCHEDULE = Pattern.compile("오늘|내일|모레|주말|[월화수목금토일]요일|오[전후]|[0-9]{1,2}[:시]|[0-9]{1,2}월|일정|장소|시간");
    private static final Pattern DECISION = Pattern.compile("확정|결정|합의|하기로|로 하자|로 할게|마감");
    private static final Pattern UNDECIDED = Pattern.compile("미(?:확정|결정)|(?:확정|결정|합의)\\s*(?:안|전|아니|아님|못|여부|보류|(?:되지|하지|된 게|된 건)\\s*(?:않|안|못|아니))");
    private static final Pattern QUESTION = Pattern.compile("\\?|할까요|인가요|가능해|알려\\s*줘|확인\\s*부탁|어때|되나요");
    private KakaoDeskCore() {}
    public record Line(long at, String text) {}
    public record Room(String name, List<Line> lines) {}
    public static String clean(CharSequence value, int max) {
        if (value == null) return "";
        String s = value.toString().replaceAll("[\\p{Cntrl}\\p{Cf}\\s]+", " ").strip();
        return s.length() <= max ? s : s.substring(0, max).stripTrailing() + "…";
    }
    public static boolean worth(String title, String body) {
        String text = title + " " + body;
        return !body.isBlank() && !Notices.secret(text) && !Memory.sensitive(text) && !Notices.ad(text)
            && !body.matches("(?i)(?:새로운?\\s*)?메시지(?:가)?\\s*(?:도착했(?:습니다|어요)|[0-9]+개).*|새\\s*메시지");
    }
    /** Archived notification titles are only labels. They are never used to address a message. */
    public static List<Room> archive(List<Notices.Notice> notices, long now) {
        Map<String, List<Line>> by = new LinkedHashMap<>();
        for (var n : notices.stream().filter(n -> PKG.equals(n.app())).sorted(Comparator.comparingLong(Notices.Notice::at).reversed()).toList()) {
            if (n.at() > now || now - n.at() > Notices.KEEP_MS || !worth(n.title(), n.text())) continue;
            String title = clean(n.title(), 64);
            if (title.isEmpty() || title.matches("(?i)카카오톡|kakaotalk")) continue;
            if (!by.containsKey(title) && by.size() >= MAX_ROOMS) continue;
            List<Line> lines = by.computeIfAbsent(title, k -> new ArrayList<>());
            String text = clean(n.text(), 280);
            if (lines.size() < MAX_LINES && lines.stream().noneMatch(l -> l.text().equals(text))) lines.add(new Line(n.at(), text));
        }
        return by.entrySet().stream().map(e -> new Room(e.getKey(), List.copyOf(e.getValue()))).toList();
    }
    /** Latest quoted message per category, with no inferred commitments or dates. */
    public static List<String> highlights(List<Line> messages) {
        List<Line> latest = messages.stream().sorted(Comparator.comparingLong(Line::at).reversed()).toList();
        var used = new LinkedHashSet<String>();
        List<String> lines = new ArrayList<>();
        extract(latest.stream().filter(l -> !UNDECIDED.matcher(l.text()).find() && !QUESTION.matcher(l.text()).find()).toList(), DECISION, "결정", used, lines);
        extract(latest, SCHEDULE, "시간·일정", used, lines);
        extract(latest, QUESTION, "질문·요청", used, lines);
        for (Line l : latest) {
            if (lines.size() >= 3) break;
            if (!l.text().isBlank() && used.add(l.text())) lines.add("최근  “" + clean(l.text(), 110) + "”");
        }
        return List.copyOf(lines);
    }
    private static void extract(List<Line> latest, Pattern pattern, String label, LinkedHashSet<String> used, List<String> out) {
        for (Line l : latest) if (pattern.matcher(l.text()).find() && used.add(l.text())) {
            out.add(label + "  “" + clean(l.text(), 110) + "”"); return;
        }
    }
    /** Neutral drafts, never promise attendance or send. */
    public static String draft(List<Line> lines) {
        return lines.stream().max(Comparator.comparingLong(Line::at)).filter(l -> SCHEDULE.matcher(l.text()).find()).isPresent()
            ? "일정 확인해 보고 다시 답드릴게요." : "메시지 확인했어요. 조금 이따 답드릴게요.";
    }
    public static String time(long at, ZoneId zone) {
        return at <= 0 ? "" : DateTimeFormatter.ofPattern("HH:mm").format(Instant.ofEpochMilli(at).atZone(zone));
    }
}
