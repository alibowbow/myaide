package dev.jun.gyeot.core;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * What a kind of decision asks of whatever model takes it: how long the whole decision may take, how much is at stake, and the
 * input it usually carries (for prices before a real request exists). Never which model: that is measured (AdaptiveDecisionRouter
 * ranks on each model's evidence for the task). A task type not listed here is still a task type (the list is open): it gets the
 * defaults, and its own evidence once trials or real outcomes name it.
 *
 * 준 (2026-12-09, "Decision Intelligence 2차"): every decision had a 16 s deadline and only the two security kinds were high risk,
 * so a voice command could wait through three models, and the menu's prices were for a 64-token request.
 */
public final class DecisionTaskTypes {
    private DecisionTaskTypes() {}

    /** A task kind: its name for people, the group the Decision Center ranks it under, and its defaults. */
    public record Kind(
            String type,
            String label,
            String group,
            long deadlineMs,
            String risk,
            long typicalTokens,
            int typicalImages,
            boolean screen) {}

    public static final String ROUTINE = "routine", HIGH = "high";
    /** The groups 준 asked the Decision Center to rank (음성 명령 · 폰유즈 · 브라우저유즈 · 금융 · 보안 · 정보 분류 · 검증). */
    public static final String VOICE = "voice", PHONE = "phone", BROWSER = "browser", FINANCE = "finance",
            SECURITY = "security", CLASSIFY = "classify", VERIFY = "verify", OTHER = "other";
    public static final Map<String, String> GROUPS;

    static {
        Map<String, String> g = new LinkedHashMap<>();
        g.put(VOICE, "음성 명령");
        g.put(PHONE, "폰유즈");
        g.put(BROWSER, "브라우저유즈");
        g.put(FINANCE, "금융 판단");
        g.put(SECURITY, "보안 판단");
        g.put(CLASSIFY, "정보 분류");
        g.put(VERIFY, "검증");
        g.put(OTHER, "그 밖");
        GROUPS = java.util.Collections.unmodifiableMap(g);
    }

    /** One spoken command: the user waits, so a second model is tried only while there is time for it. */
    static final long INTERACTIVE_MS = 10_000;
    static final long STEP_MS = 16_000, READING_MS = 20_000, LONG_MS = 30_000;

    private static final Map<String, Kind> KNOWN = new LinkedHashMap<>();

    private static void add(String type, String label, String group, long ms, String risk, long tokens, int images, boolean screen) {
        KNOWN.put(type, new Kind(type, label, group, ms, risk, tokens, images, screen));
    }

    static {
        add("voice_intent", "음성 명령", VOICE, INTERACTIVE_MS, ROUTINE, 2_500, 0, false);
        add("app_selection", "앱 고르기", VOICE, INTERACTIVE_MS, ROUTINE, 1_500, 0, false);
        add("native_action", "기기 동작", VOICE, INTERACTIVE_MS, ROUTINE, 1_200, 0, false);
        add("phone_ui_action", "폰 화면 조작", PHONE, STEP_MS, ROUTINE, 3_500, 1, true);
        add("phone_visual_understanding", "화면 그림 판단", PHONE, STEP_MS, ROUTINE, 3_500, 1, true);
        add("error_recovery", "오류 복구", PHONE, STEP_MS, ROUTINE, 3_000, 1, true);
        add("browser_navigation", "브라우저 이동", BROWSER, STEP_MS, ROUTINE, 4_000, 0, true);
        add("browser_action", "브라우저 동작", BROWSER, STEP_MS, ROUTINE, 6_000, 1, true);
        add("tool_selection", "도구 고르기", OTHER, STEP_MS, ROUTINE, 1_500, 0, false);
        add("model_selection", "모델 고르기", OTHER, STEP_MS, ROUTINE, 1_500, 0, false);
        add("reasoning_effort", "생각 깊이", OTHER, STEP_MS, ROUTINE, 1_500, 0, false);
        add("task_verification", "작업 검증", VERIFY, STEP_MS, ROUTINE, 3_000, 0, false);
        add("security_classification", "보안 분류", SECURITY, STEP_MS, HIGH, 2_000, 0, false);
        add("prompt_injection_detection", "주입 지시 탐지", SECURITY, STEP_MS, HIGH, 3_000, 0, false);
        add("news_classification", "뉴스 분류", CLASSIFY, READING_MS, ROUTINE, 4_000, 0, false);
        add("information_extraction", "정보 추출", CLASSIFY, READING_MS, ROUTINE, 4_000, 0, false);
        add("financial_classification", "금융 판단", FINANCE, READING_MS, ROUTINE, 4_000, 0, false);
        add("long_context_decision", "긴 글 판단", CLASSIFY, LONG_MS, ROUTINE, 40_000, 0, false);
        add("code_decision", "코드 판단", OTHER, LONG_MS, ROUTINE, 6_000, 0, false);
    }

    /**
     * The published indices that speak for a task, the most specific first; the general decision index last, for every task.
     * Artificial Analysis's come with OpenRouter's list (OpenRouterCatalog.Model.benchmarks), the others from
     * assets/decision-bench/external.tsv (ExternalBench). An outside prior only: it orders models this phone has not measured for the
     * task yet, or measured alike (AdaptiveDecisionRouter), never makes one verified, and never outranks a measurement.
     *
     * 준 (2026-12-09, "브라우저 작업을 잘하는 모델들이 있잖아, 벤치에서 그런 걸 반영해야지", "브라우저 벤치 있는데"): AIMultiple's
     * AIM-Decision runs decision models on the same 50 browser tasks (aim_browser: Drex Max 86 … GPT-6 Luna Decisions 44) and on
     * classification (aim_classification), and the order is not the decision index's. OpenRouter's list of 2026-12-09 gives its 47
     * decision models only decision_index (18 of them); cyber, finance and multilingual are there for chat models; agentic_index is
     * named for when one is listed. The browser's own measure is this phone's web steps (assets/decision-bench/mind2web.tsv).
     */
    public static final String DECISION_INDEX = "decision_index";

    private static final Map<String, List<String>> EXTERNAL = new LinkedHashMap<>();
    /** The indices' names for people, with whose they are. */
    public static final Map<String, String> INDEX_NAMES =
            Map.of(
                    DECISION_INDEX, "Artificial Analysis 디시전",
                    "agentic_index", "Artificial Analysis 에이전트",
                    "cyber_index", "Artificial Analysis 사이버 보안",
                    "finance_and_accounting_index", "Artificial Analysis 금융·회계",
                    "multilingual_index", "Artificial Analysis 다국어",
                    "aim_browser", "AIMultiple 브라우저 50작업",
                    "aim_classification", "AIMultiple 분류");

    static {
        for (String t : List.of("browser_navigation", "browser_action"))
            EXTERNAL.put(t, List.of("aim_browser", "agentic_index", DECISION_INDEX));
        for (String t : List.of("phone_ui_action", "phone_visual_understanding", "error_recovery", "tool_selection",
                "native_action", "app_selection", "task_verification"))
            EXTERNAL.put(t, List.of("agentic_index", DECISION_INDEX));
        EXTERNAL.put("security_classification", List.of("cyber_index", DECISION_INDEX));
        EXTERNAL.put("prompt_injection_detection", List.of("cyber_index", DECISION_INDEX));
        EXTERNAL.put("financial_classification", List.of("finance_and_accounting_index", "aim_classification", DECISION_INDEX));
        EXTERNAL.put("news_classification", List.of("aim_classification", DECISION_INDEX));
        EXTERNAL.put("information_extraction", List.of("aim_classification", DECISION_INDEX));
        EXTERNAL.put("voice_intent", List.of("multilingual_index", DECISION_INDEX));
    }

    /** The indices that speak for a task, the most specific first (every task ends with the decision index). */
    public static List<String> external(String type) {
        return EXTERNAL.getOrDefault(type, List.of(DECISION_INDEX));
    }

    /**
     * How many of this phone's trials a published score counts as, for a task (DecisionEvidence): its weight as a prior.
     *
     * <ul>
     *   <li>aim_browser, for the browser's two tasks: 25. AIMultiple ran 50 real web tasks once each, in a runtime that asks
     *       what DecisionBrowser asks (the page as text and numbered controls, pick an operation and a target); half of them
     *       because its sites are English practice sites and one run each, where the browser here works on 준's sites.
     *   <li>aim_classification, for news, finance and extraction: 10 (thousands of questions, but other labels than ours).
     *   <li>Artificial Analysis's indices: 3 for any task. The decision index is a calibration-weighted score over document
     *       decisions, judgement, knowledge, reasoning, invariance and tool calling (read as an accuracy: asSuccess), not a
     *       success rate of the task here.
     * </ul>
     *
     * So this phone's own measure outweighs a published one after about as many trials (25 web steps for the browser).
     */
    public static double priorTrials(String index, String type) {
        if (index == null || index.isEmpty()) return 0;
        return switch (index) {
            case "aim_browser" -> type.startsWith("browser_") ? 25 : 0;
            case "aim_classification" -> 10;
            default -> 3;
        };
    }

    /**
     * A published score as a success rate (0..1). AIMultiple's are rates already (tasks completed, questions right). Artificial
     * Analysis's decision index is not: each answer scores 50 × (1 + c − (p − c)²), c 1 when right, p the probability given to the
     * chosen answer, so a model right half the time with honest confidence scores 62.5, not 50. Read back as the accuracy that
     * scores so when its confidence is honest (p = the accuracy): 62.5 → .5, 68 → .6, 74.5 → .7, 82 → .8; 50 or less → 0.
     * Artificial Analysis's other indices (cyber, finance, multilingual) are percentages of questions right, read as they are.
     */
    public static double asSuccess(String index, double score) {
        double v = Math.max(0, Math.min(100, score));
        if (!DECISION_INDEX.equals(index)) return v / 100d;
        if (v <= 50) return 0;
        double lo = 0, hi = 1;
        for (int i = 0; i < 40; i++) {
            double a = (lo + hi) / 2;
            if (decisionScore(a) < v) lo = a;
            else hi = a;
        }
        return (lo + hi) / 2;
    }

    /** The decision index a model right a share a of the time earns with honest confidence (p = a). */
    static double decisionScore(double a) {
        return 50 * (a * (2 - (1 - a) * (1 - a)) + (1 - a) * (1 - a * a));
    }

    /** The kind of a task type: listed, or the defaults for a new one (named as it was given). */
    public static Kind of(String type) {
        Kind k = KNOWN.get(type);
        if (k != null) return k;
        String t = type == null || type.isBlank() ? "decision" : type;
        return new Kind(t, t, OTHER, STEP_MS, ROUTINE, 2_000, 0, false);
    }

    /** Every listed task type, in the order above. */
    public static List<String> known() {
        return List.copyOf(KNOWN.keySet());
    }

    /** The listed task types of a group, in order. */
    public static List<String> inGroup(String group) {
        return KNOWN.values().stream().filter(k -> k.group().equals(group)).map(Kind::type).toList();
    }

    /** The group's first task type: what the Decision Center ranks the group by. */
    public static String lead(String group) {
        for (Kind k : KNOWN.values()) if (k.group().equals(group)) return k.type();
        return "";
    }
}
