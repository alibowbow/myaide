package dev.jun.gyeot.core;

import java.util.ArrayList;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Core rules for the upgraded KakaoTalk Agent (퍼레 톡 에이전트 2.0):
 * on-device context signal detection, per-room tone profiles, unified omni-command routing,
 * and adaptive Z Fold / phone overlay geometry. Plain Java (no Android imports).
 */
public final class KakaoAgentCore {
    private KakaoAgentCore() {}

    /** Per-room speaking tone profile persisted locally on device. */
    public enum Tone {
        AUTO("자동", "자동 · 맥락 맞춤", ""),
        CASUAL("반말", "편한 반말", "친한 사이의 자연스러운 반말(해체)로 간결하게 작성하세요."),
        FRIENDLY("해요체", "부드러운 해요체", "다정하고 부드러운 해요체로 자연스럽게 작성하세요."),
        FORMAL("격식체", "정중한 격식체", "예의 바르고 깔끔한 업무·격식 존댓말로 작성하세요.");

        public final String chip;
        public final String label;
        public final String instruction;

        Tone(String chip, String label, String instruction) {
            this.chip = chip;
            this.label = label;
            this.instruction = instruction;
        }

        public Tone next() {
            Tone[] all = values();
            return all[(ordinal() + 1) % all.length];
        }

        public static Tone fromKey(String key) {
            if (key == null || key.isBlank()) return AUTO;
            for (Tone t : values()) if (t.name().equalsIgnoreCase(key.strip())) return t;
            return AUTO;
        }
    }

    /** Reply tone presets offered on demand after analysis or inside the reply composer. */
    public enum ReplyStyle {
        SHORT("짧게", "핵심만 담아 1~2문장으로 짧고 자연스럽게 답장하세요."),
        WARM("다정하게", "상대방을 배려하는 따뜻하고 부드러운 어조로 답장하세요."),
        FORMAL("정중하게", "예의 바르고 명확한 존댓말로 답장하세요."),
        CASUAL("편한 반말", "친한 사이의 자연스러운 반말(해체)로 편안하게 답장하세요."),
        WITTY("재치·유머", "가볍고 센스 있는 유머를 살짝 담아 기분 좋게 답장하세요."),
        FIRM("단호·깔끔", "부드럽지만 분명하게 입장을 전하고 깔끔히 마무리하는 답장을 쓰세요."),
        EMPATHY("공감·위로", "상대방의 감정에 먼저 깊이 공감하고 위로하는 어조로 답장하세요."),
        BUSINESS("업무·요약", "결론·일정·다음 행동을 명확하고 간결하게 정리해 답장하세요.");

        public final String label;
        public final String instruction;

        ReplyStyle(String label, String instruction) {
            this.label = label;
            this.instruction = instruction;
        }
    }

    /** Overlay sheet snap states. */
    public enum SnapMode {
        PEEK("컴팩트"),
        FOCUS("기본"),
        EXPAND("넓게");

        public final String label;

        SnapMode(String label) {
            this.label = label;
        }

        public SnapMode next() {
            SnapMode[] all = values();
            return all[(ordinal() + 1) % all.length];
        }

        public static SnapMode fromKey(String key) {
            if (key == null || key.isBlank()) return FOCUS;
            for (SnapMode m : values()) if (m.name().equalsIgnoreCase(key.strip())) return m;
            return FOCUS;
        }
    }

    /** Unified omni-command destination. */
    public enum OmniRoute {
        CALENDAR,
        SEARCH,
        SCROLL_READ,
        VISUAL_REPLY,
        VISUAL_READ,
        PHONE_AGENT
    }

    /** One contextual action card surfaced automatically for the currently open chat room. */
    public record Signal(String kind, String title, String detail, String actionLabel) {
        public static final String QUESTION = "question";
        public static final String SCHEDULE = "schedule";
        public static final String PLACE = "place";
        public static final String LINK = "link";
        public static final String PHOTO = "photo";
    }

    /** On-device scan of the currently visible chat screen (no network call). */
    public record ContextScan(
            String room,
            boolean hasQuestion,
            String questionSnippet,
            boolean hasSchedule,
            String scheduleSnippet,
            boolean hasPlace,
            String placeSnippet,
            int linkCount,
            String firstLink,
            int photoCount,
            String badge,
            List<Signal> signals) {
        public boolean empty() {
            return signals.isEmpty();
        }
    }

    /** Adaptive geometry for Galaxy Z Fold unfolded side-docking vs phone 3-stage sheet. */
    public record LayoutSpec(boolean docked, boolean dockRight, int widthDp, int heightDp) {}

    private static final Pattern QUESTION = Pattern.compile(
            "[?？]|할까요|인가요|가능해|괜찮[아으지]|어때|되나요|될까|맞아|알려\\s*줘|확인\\s*부탁|뭐야|언제|어디|몇\\s*시");
    private static final Pattern SCHEDULE = Pattern.compile(
            "오늘|내일|모레|주말|[월화수목금토일]요일|오[전후]\\s*[0-9]{1,2}|[0-9]{1,2}[:시]\\s*[0-9]{0,2}|[0-9]{1,2}월\\s*[0-9]{1,2}일|예약|모임|약속|집결|미팅|회의");
    private static final Pattern UNDECIDED = Pattern.compile(
            "미(?:확정|결정)|(?:확정|결정|합의)\\s*(?:안|전|아니|아님|못|여부|보류|(?:되지|하지|된 게|된 건)\\s*(?:않|안|못|아니))");
    private static final Pattern ADDRESS = Pattern.compile(
            "([가-힣]{2,6}(?:시|군|도)\\s+[가-힣0-9]{1,8}(?:구|읍|면|동|로|길)(?:\\s+[가-힣0-9-]+(?:로|길|번길)?(?:\\s*[0-9-]+)?)?)");
    private static final Pattern LANDMARK = Pattern.compile(
            "((?:[가-힣A-Za-z0-9]{1,12}(?:대학교|대학|대)\\s+)?[가-힣A-Za-z0-9]{2,14}(?:캠퍼스|역|공항|터미널|병원|치과|식당|국수|카페|호텔|리조트|아레나|주차장|공원|백화점|아울렛))");
    private static final Pattern MEETING_PLACE = Pattern.compile("집결|집합|모임\\s*장소|만날\\s*(?:장소|곳)|에서\\s*만나");

    private static final Pattern OMNI_CALENDAR = Pattern.compile(
            "(?i)(?:일정|약속|스케줄).*(?:등록|추가|캘린더|정리|추출|잡아)|캘린더(?:에)?\\s*(?:등록|추가|넣어)");
    private static final Pattern OMNI_SCROLL = Pattern.compile(
            "(?i)(?:놓친|밀린|이전|위(?:쪽)?|안\\s*읽은)\\s*(?:대화|톡|메시지|내용)|스크롤(?:하며|해서)\\s*(?:읽|요약|정리)|쭉\\s*읽어");
    private static final Pattern OMNI_SEARCH = Pattern.compile(
            "(?i)(?:본문|대화|과거|예전|아까)\\s*(?:에서\\s*[^.!?\\n]*?)?(?:검색|찾아)|언제\\s*(?:말했|얘기했|보냈)|어디서\\s*(?:말했|얘기했)");

    /** Scans the visible room messages/links/photos without any model call. */
    public static ContextScan scan(String room, List<KakaoChatPreview.Message> messages, List<String> links, int photoCount) {
        String safeRoom = room == null ? "" : KakaoDeskCore.clean(room, 48);
        List<KakaoChatPreview.Message> list = messages == null ? List.of() : messages;
        List<String> safeLinks = links == null ? List.of() : links.stream()
                .filter(u -> u != null && !u.isBlank()).toList();
        int photos = Math.max(0, photoCount);

        String question = "";
        String schedule = "";
        String place = "";
        boolean meetingPlace = false;

        int start = Math.max(0, list.size() - 16);
        for (int i = list.size() - 1; i >= start; i--) {
            KakaoChatPreview.Message m = list.get(i);
            if (m == null || m.text() == null) continue;
            String text = KakaoDeskCore.clean(m.text(), 140);
            if (!KakaoDeskCore.worth(safeRoom, text)) continue;
            if (question.isEmpty() && QUESTION.matcher(text).find()) question = text;
            if (schedule.isEmpty() && SCHEDULE.matcher(text).find() && !UNDECIDED.matcher(text).find()) schedule = text;
            boolean meeting = MEETING_PLACE.matcher(text).find();
            if (place.isEmpty() || meeting && !meetingPlace) {
                String candidate = extractPlace(text);
                if (!candidate.isEmpty()) { place = candidate; meetingPlace = meeting; }
            }
        }

        List<Signal> signals = new ArrayList<>();
        if (!question.isEmpty()) {
            signals.add(new Signal(Signal.QUESTION,
                    photos > 0 ? "질문 · 사진 바로 답장" : "방금 질문 바로 답장",
                    question, "답장 초안"));
        } else if (photos > 0) {
            signals.add(new Signal(Signal.PHOTO,
                    "사진 " + photos + "장 감지됨",
                    "보이는 사진과 대화를 한 번에 판독해요", "사진 읽기"));
        }
        if (!schedule.isEmpty()) {
            signals.add(new Signal(Signal.SCHEDULE,
                    "일정·약속 감지",
                    schedule, "캘린더"));
        }
        if (!safeLinks.isEmpty()) {
            String first = KakaoDeskCore.clean(safeLinks.get(0), 60);
            signals.add(new Signal(Signal.LINK,
                    "공유 링크 " + safeLinks.size() + "건",
                    first, "링크 보기"));
        }
        if (!place.isEmpty() && signals.size() < 3) {
            signals.add(new Signal(Signal.PLACE,
                    "장소 감지 · " + place,
                    "장소명을 복사하거나 지도에서 바로 찾을 수 있어요", "지도 검색"));
        }
        if (signals.size() > 3) signals = new ArrayList<>(signals.subList(0, 3));

        List<String> tags = new ArrayList<>();
        if (!question.isEmpty()) tags.add("질문");
        if (!schedule.isEmpty()) tags.add("일정");
        if (!safeLinks.isEmpty()) tags.add("링크 " + safeLinks.size());
        if (photos > 0) tags.add("사진 " + photos);
        String badge = String.join(" · ", tags);

        return new ContextScan(
                safeRoom,
                !question.isEmpty(), question,
                !schedule.isEmpty(), schedule,
                !place.isEmpty(), place,
                safeLinks.size(), safeLinks.isEmpty() ? "" : safeLinks.get(0),
                photos,
                badge,
                List.copyOf(signals));
    }

    /** Extracts a concise Korean address or landmark mention if present. */
    public static String extractPlace(String text) {
        if (text == null || text.isBlank()) return "";
        Matcher addr = ADDRESS.matcher(text);
        if (addr.find()) return KakaoDeskCore.clean(addr.group(1), 40);
        Matcher land = LANDMARK.matcher(text);
        if (land.find()) return KakaoDeskCore.clean(land.group(1), 28);
        return "";
    }

    /** Routes a free-text command from the unified Omni-Bar without forcing the user to pick a tool first. */
    public static OmniRoute route(String input) {
        if (input == null || input.isBlank()) return OmniRoute.VISUAL_READ;
        String q = input.strip();
        if (OMNI_CALENDAR.matcher(q).find()) return OmniRoute.CALENDAR;
        if (OMNI_SCROLL.matcher(q).find()) return OmniRoute.SCROLL_READ;
        if (OMNI_SEARCH.matcher(q).find() && !KakaoLook.mentions(q)) return OmniRoute.SEARCH;
        KakaoLook.Task task = KakaoLook.task(q, "");
        return switch (task) {
            case READ -> OmniRoute.VISUAL_READ;
            case DRAFT, REPLY -> OmniRoute.VISUAL_REPLY;
            case CONTROL -> OmniRoute.PHONE_AGENT;
        };
    }

    /** Builds the tone guidance injected into model prompts. */
    public static String toneInstruction(Tone roomTone, ReplyStyle style) {
        StringBuilder sb = new StringBuilder();
        Tone t = roomTone == null ? Tone.AUTO : roomTone;
        if (!t.instruction.isEmpty()) sb.append("이 채팅방 기본 말투: ").append(t.instruction).append(" ");
        if (style != null) sb.append("요청 스타일: ").append(style.instruction);
        return sb.toString().strip();
    }

    /**
     * Computes overlay panel geometry:
     * - Unfolded Galaxy Z Fold / tablet (width >= 560dp): side-docked drawer keeping the chat visible.
     * - Phone / cover display (width < 560dp): 3-stage adaptive bottom sheet.
     */
    public static LayoutSpec layout(int screenWidthDp, int screenHeightDp, SnapMode snap, boolean dockRight) {
        int w = Math.max(280, screenWidthDp);
        int h = Math.max(420, screenHeightDp);
        SnapMode mode = snap == null ? SnapMode.FOCUS : snap;
        boolean fold = w >= 560;
        if (fold) {
            int widthDp = Math.min(368, Math.max(308, Math.round(w * 0.44f)));
            int heightDp = switch (mode) {
                case PEEK -> Math.min(340, Math.max(240, h - 140));
                case FOCUS -> Math.min(540, Math.max(320, h - 96));
                case EXPAND -> Math.min(720, Math.max(380, h - 60));
            };
            return new LayoutSpec(true, dockRight, widthDp, heightDp);
        }
        int widthDp = Math.min(356, Math.max(240, w - 20));
        int heightDp = switch (mode) {
            case PEEK -> Math.min(272, Math.max(210, Math.round(h * 0.36f)));
            case FOCUS -> Math.min(436, Math.max(260, Math.round(h * 0.56f)));
            case EXPAND -> Math.min(620, Math.max(340, Math.round(h * 0.78f)));
        };
        return new LayoutSpec(false, dockRight, widthDp, heightDp);
    }
}
