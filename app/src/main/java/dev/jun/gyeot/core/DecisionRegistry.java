package dev.jun.gyeot.core;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.Set;
import org.json.JSONObject;
import static dev.jun.gyeot.core.Jsons.*;

/**
 * Every decision model the app can reach, in one list (준, 2026-12-08: "동일 모델이 여러 경로를 통해 제공될 경우 하나의 모델로
 * 통합", "직접 연결이 무료이거나 더 빠른 경우 직접 연결을 우선", "사용자가 직접 지정한 모델은 임의로 변경하지 않는다"): the
 * direct judges (Gemini 디시전 on the Gemini key, GPT 디시전 on the OpenAI API key, Liquid 디시전 on the Liquid key) and the
 * decision models OpenRouter's catalog lists (OpenRouterCatalog), one row a model: an OpenRouter model that is a direct judge's
 * own (google/gemini-decision-1, openai/gpt-6-luna-decisions, liquid/d1.3-ultra: the id's model part with its date and
 * "-decisions" taken off is the direct model's id) is that judge's row with OpenRouter as its second path.
 *
 * OpenRouter 디시전 picks its model by a mode (MODES): 직접 고름 is 준's model, kept whatever happens to it; the others choose
 * from the catalog with what is known and nothing else — this phone's own 디시전 테스트 score (DecisionBench) when measured,
 * else OpenRouter's published decision index (Artificial Analysis, said to be outside), the price OpenRouter lists, this
 * phone's own times, and a model that slipped on its last calls goes last (it comes back when it answers again). A model the
 * app reaches directly with a key that is there is not picked through OpenRouter (the direct path is free or cheaper). Plain
 * Java (tools/OpenRouterDecisionsRegression).
 */
public final class DecisionRegistry {
    private DecisionRegistry() {}
    /** The judge key OpenRouter 디시전 is kept under (VoiceControlService.JUDGE, DecisionChoice). */
    public static final String OPENROUTER = "openrouter";
    public static final String AUTO = "auto", FREE_FIRST = "free_first", FREE_ONLY = "free_only", BEST = "best", FAST = "fast", PINNED = "pinned";
    public static final String[] MODES = {AUTO, FREE_FIRST, FREE_ONLY, BEST, FAST, PINNED};
    /** A 디시전 테스트 score this good, over at least BENCH_MIN screens, is 검증 완료. */
    public static final double VERIFIED = 0.7; public static final int BENCH_MIN = 5;

    public static String mode(String stored) { for (String m : MODES) if (m.equals(stored)) return m; return AUTO; }
    public static String label(String mode) {
        return switch (mode(mode)) {
            case FREE_FIRST -> "무료 우선"; case FREE_ONLY -> "무료만"; case BEST -> "성능 우선"; case FAST -> "속도 우선"; case PINNED -> "직접 고름";
            default -> "자동";
        };
    }
    public static String about(String mode) {
        return switch (mode(mode)) {
            case FREE_FIRST -> "무료 모델이 있으면 그것, 없으면 자동과 같게";
            case FREE_ONLY -> "무료 모델만 · 없으면 쓰지 않아요";
            case BEST -> "이 폰 테스트 점수, 없으면 외부 지수가 높은 것";
            case FAST -> "이 폰에서 잰 시간이 짧은 것 · 잰 적 없으면 싼 것";
            case PINNED -> "고른 모델 그대로 · 앱이 바꾸지 않아요";
            default -> "점수가 비슷하면 싼 것 · 화면 그림을 읽는 모델 먼저";
        };
    }

    /** A 디시전 테스트 result of one model on this phone: right of total screens, the median time, what it cost (NaN not said). */
    public record Bench(int right, int total, long p50, double cost, long at) {
        public double accuracy() { return total == 0 ? Double.NaN : right / (double) total; }
        public boolean verified() { return total >= BENCH_MIN && accuracy() >= VERIFIED; }
    }
    public static JSONObject json(Bench b) { return obj("right", b.right(), "total", b.total(), "p50", b.p50(), "cost", Double.isNaN(b.cost()) ? JSONObject.NULL : b.cost(), "at", b.at()); }
    public static Bench bench(JSONObject o) {
        if (o == null) return null;
        return new Bench(o.optInt("right"), o.optInt("total"), o.optLong("p50", -1), o.isNull("cost") ? Double.NaN : o.optDouble("cost", Double.NaN), o.optLong("at"));
    }

    /** The direct judge this OpenRouter model is (DecisionModels' key), or "" when it is none of them. */
    public static String directOf(String openrouterId) {
        String base = base(openrouterId);
        if (base.isEmpty()) return "";
        if (base.equals(DecisionPhone.MODEL)) return DecisionChoice.GEMINI;
        if (base.equals(OpenAiDecisions.MODEL)) return DecisionChoice.GPT;
        if (base.equals(LiquidDecisions.MODEL)) return DecisionChoice.LIQUID;
        return "";
    }
    /** An OpenRouter id's model part without its maker, a date stamp or "-decisions" ("openai/gpt-6-luna-decisions" → "gpt-6-luna"). */
    public static String base(String id) {
        String s = id == null ? "" : id.strip();
        if (s.startsWith("~")) s = s.substring(1);
        int slash = s.indexOf('/');
        if (slash >= 0) s = s.substring(slash + 1);
        int colon = s.indexOf(':');
        if (colon >= 0) s = s.substring(0, colon);
        s = s.replaceFirst("-20\\d{6}$", "");
        if (s.endsWith("-decisions")) s = s.substring(0, s.length() - "-decisions".length());
        return s;
    }

    /**
     * The models OpenRouter 디시전 may use: decision models still listed, not an alias (a pinned build keeps its thresholds:
     * OpenRouter's advice), and never one the app has its own judge for (준, 2026-12-09: "기존에 우리가 쓰는 지피티 제미나이 리퀴드는
     * 그걸 쓰고 나머지는 오픈라우터꺼 쓰기": Gemini Decision 1, GPT-6 Luna Decisions and Liquid d1.3-ultra go only direct).
     */
    public static List<OpenRouterCatalog.Model> candidates(List<OpenRouterCatalog.Model> catalog) {
        List<OpenRouterCatalog.Model> out = new ArrayList<>();
        for (OpenRouterCatalog.Model m : catalog) {
            if (!m.decision() || m.gone() || m.alias() || !directOf(m.id()).isEmpty()) continue;
            out.add(m);
        }
        return out;
    }
    /**
     * The candidates as a menu lists them: the best known first (this phone's test, else the outside index; unknown last), then the
     * cheaper call, then the name.
     */
    public static List<OpenRouterCatalog.Model> byQuality(List<OpenRouterCatalog.Model> candidates, Map<String, Bench> bench) {
        List<OpenRouterCatalog.Model> out = new ArrayList<>(candidates);
        out.sort(Comparator.comparingDouble((OpenRouterCatalog.Model c) -> -quality(c, bench)).thenComparingDouble(DecisionRegistry::price)
            .thenComparing(c -> c.name().toLowerCase(java.util.Locale.ROOT)));
        return out;
    }
    /** A model's price as a menu row says it, short: "무료", "$0.042/M", "요청당 $0.001", "가격 모름". */
    public static String shortPrice(OpenRouterCatalog.Model m) {
        return OpenRouterCatalog.price(m).replace(" / 100만 입력", "/M");
    }
    /** What a pinned model that is one of the app's own judges says: it goes direct, never through OpenRouter. */
    public static final String DIRECT_ONLY = "Gemini·GPT·Liquid 디시전은 직접 연결로 써요 · OpenRouter 모델을 골라 주세요";

    /** What OpenRouter 디시전 comes to: the model (null none) and why, in a short line. */
    public record Pick(OpenRouterCatalog.Model model, String id, String why) {
        public boolean none() { return id == null || id.isEmpty(); }
    }

    /**
     * The model for a mode. pinned: 준's model (PINNED), kept even when the catalog lost it (said so). stats: this phone's counts
     * (DecisionStats, judge OPENROUTER); bench: 디시전 테스트 results by model id; image: a picture goes with the calls (a model
     * that reads images first); verifiedOnly: only models whose test passed (when any did).
     */
    public static Pick pick(String mode, String pinned, List<OpenRouterCatalog.Model> candidates, List<DecisionStats.Stat> stats,
                            Map<String, Bench> bench, boolean image, boolean verifiedOnly) {
        String m = mode(mode);
        if (PINNED.equals(m)) {
            if (pinned == null || pinned.isBlank()) return new Pick(null, "", "고른 모델이 없어요 · 모델을 골라 주세요");
            if (!directOf(pinned).isEmpty()) return new Pick(null, "", DIRECT_ONLY);
            for (OpenRouterCatalog.Model c : candidates) if (c.id().equals(pinned)) return new Pick(c, pinned, "직접 고름");
            return new Pick(null, pinned, "직접 고름");
        }
        List<OpenRouterCatalog.Model> pool = new ArrayList<>();
        for (OpenRouterCatalog.Model c : candidates) if (!FREE_ONLY.equals(m) || c.free()) pool.add(c);
        if (verifiedOnly) {
            List<OpenRouterCatalog.Model> passed = new ArrayList<>();
            for (OpenRouterCatalog.Model c : pool) { Bench b = bench == null ? null : bench.get(c.id()); if (b != null && b.verified()) passed.add(c); }
            if (!passed.isEmpty()) pool = passed;
        }
        if (pool.isEmpty()) return new Pick(null, "", FREE_ONLY.equals(m) ? "무료 디시전 모델이 없어요" : "OpenRouter 디시전 모델 목록이 아직 없어요 · 동기화해 주세요");
        Comparator<OpenRouterCatalog.Model> order = Comparator.comparing((OpenRouterCatalog.Model c) -> slipped(stats, c.id()));
        if (image) order = order.thenComparing(c -> !c.takes("image"));
        if (FREE_FIRST.equals(m)) order = order.thenComparing(c -> !c.free());
        if (FAST.equals(m)) {
            order = order.thenComparingLong(c -> { long p = measured(stats, c.id()); return p < 0 ? Long.MAX_VALUE : p; })
                .thenComparingDouble(c -> price(c));
        } else if (BEST.equals(m)) {
            order = order.thenComparingDouble(c -> -quality(c, bench)).thenComparingDouble(c -> price(c));
        } else {
            order = order.thenComparingDouble(c -> -Math.floor(quality(c, bench) * 20)).thenComparingDouble(c -> price(c));
        }
        // The same band and price: the better known one (d1.3-ultra's 76 before d1.2-ultra's 75), then by id.
        order = order.thenComparingDouble(c -> -quality(c, bench)).thenComparing(OpenRouterCatalog.Model::id);
        pool.sort(order);
        OpenRouterCatalog.Model chosen = pool.get(0);
        return new Pick(chosen, chosen.id(), label(m) + " · " + reason(chosen, bench, stats, m));
    }
    /** What is known of a model's quality, 0..1: its 디시전 테스트 score, else OpenRouter's decision index / 100; -1 unknown. */
    public static double quality(OpenRouterCatalog.Model c, Map<String, Bench> bench) {
        Bench b = bench == null ? null : bench.get(c.id());
        if (b != null && b.total() >= BENCH_MIN) return b.accuracy();
        return Double.isNaN(c.decisionIndex()) ? -1 : c.decisionIndex() / 100.0;
    }
    /** What a call costs for the order: its input tokens and any price a request (OpenRouterCatalog.perCall); unknown last. */
    static double price(OpenRouterCatalog.Model c) {
        double v = OpenRouterCatalog.perCall(c, OpenRouterCatalog.CALL_TOKENS);
        return Double.isNaN(v) ? Double.MAX_VALUE : v;
    }
    private static boolean slipped(List<DecisionStats.Stat> stats, String id) {
        DecisionStats.Stat s = stats == null ? null : DecisionStats.of(stats, OPENROUTER, id);
        return s != null && s.slipped();
    }
    private static long measured(List<DecisionStats.Stat> stats, String id) {
        DecisionStats.Stat s = stats == null ? null : DecisionStats.of(stats, OPENROUTER, id);
        return s == null || s.answered() < 3 ? -1 : s.p50();
    }
    private static String reason(OpenRouterCatalog.Model c, Map<String, Bench> bench, List<DecisionStats.Stat> stats, String mode) {
        List<String> parts = new ArrayList<>();
        Bench b = bench == null ? null : bench.get(c.id());
        if (FAST.equals(mode) && measured(stats, c.id()) >= 0) parts.add("이 폰 " + DecisionStats.seconds(measured(stats, c.id())));
        if (b != null && b.total() >= BENCH_MIN) parts.add("테스트 " + b.right() + "/" + b.total());
        else if (!Double.isNaN(c.decisionIndex())) parts.add("외부 지수 " + trim(c.decisionIndex()));
        parts.add(OpenRouterCatalog.price(c));
        return String.join(" · ", parts);
    }
    static String trim(double v) { return v == Math.rint(v) ? String.valueOf((long) v) : String.valueOf(Math.round(v * 10) / 10.0); }

    /** One row of the 디시전 page's list: a model with every path to it. */
    public record Row(String key, String name, String maker, String direct, OpenRouterCatalog.Model openrouter) {
        public boolean image() { return direct.isEmpty() ? openrouter != null && openrouter.takes("image") : true; }
        public boolean free() { return openrouter != null && openrouter.free(); }
    }
    /**
     * The rows: the three direct judges first (direct only: their OpenRouter twins are neither shown nor used), then OpenRouter's
     * other decision models still listed (aliases included, said so), the newest first.
     */
    public static List<Row> rows(List<OpenRouterCatalog.Model> catalog) {
        List<Row> out = new ArrayList<>();
        String[][] direct = {{DecisionChoice.GEMINI, "Gemini 디시전", "google"}, {DecisionChoice.GPT, OpenAiDecisions.LABEL, "openai"}, {DecisionChoice.LIQUID, LiquidDecisions.LABEL, "liquid"}};
        java.util.Set<String> twins = new java.util.HashSet<>();
        for (String[] d : direct) {
            OpenRouterCatalog.Model twin = null;
            for (OpenRouterCatalog.Model m : catalog) if (m.decision() && !m.gone() && !m.alias() && d[0].equals(directOf(m.id()))) { twin = m; break; }
            if (twin != null) twins.add(twin.id());
            out.add(new Row(d[0], d[1], d[2], d[0], null));
        }
        List<OpenRouterCatalog.Model> rest = new ArrayList<>();
        for (OpenRouterCatalog.Model m : catalog) if (m.decision() && !twins.contains(m.id()) && directOf(m.id()).isEmpty()) rest.add(m);
        rest.sort(Comparator.comparing((OpenRouterCatalog.Model m) -> m.gone()).thenComparingLong(m -> -m.created()).thenComparing(OpenRouterCatalog.Model::id));
        for (OpenRouterCatalog.Model m : rest) out.add(new Row(m.id(), OpenRouterCatalog.shortName(m), OpenRouterCatalog.maker(m.id()), "", m));
        return out;
    }
}
