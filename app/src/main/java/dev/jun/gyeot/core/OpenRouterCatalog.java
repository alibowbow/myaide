package dev.jun.gyeot.core;

import java.util.ArrayList;
import java.util.Collections;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.TreeMap;
import org.json.JSONArray;
import org.json.JSONObject;
import static dev.jun.gyeot.core.Jsons.*;

/**
 * OpenRouter's model catalog kept on the phone (준, 2026-12-08: "모델 목록을 코드에 하드코딩하지 말고 OpenRouter API를 통해
 * 동적으로 조회", "새로운 Decision Model이 출시되면 앱 업데이트 없이 자동으로 발견"). Read as OpenRouter's docs give it
 * (github.com/OpenRouterTeam/docs api_reference/models.mdx, guides/community/multimodal-decisions.mdx): GET /api/v1/models answers
 * {data: [{id, canonical_slug, name, created (unix s), description, context_length, architecture {input_modalities,
 * output_modalities}, pricing {prompt, completion, request, image, …: US dollars per token or per unit, as strings},
 * expiration_date, alias_target?, endpoints [paths], benchmarks {artificial_analysis {decision_index}}}], total_count, links
 * {next}}; by default only text models, output_modalities=all for every one, =decisions for the decision models; endpoints=
 * /api/alpha/extractions (or /api/alpha/decisions) for the models that serve them; offset and limit (up to 1000) page it. A model
 * is a decision model by the endpoint it serves (what it outputs only when it lists none), never by its name; free only when every price it lists is 0 (or its id is ":free"); a
 * price of -1 (a router) is not free. What it does not say stays unknown (NaN, ""), never filled in.
 *
 * A sync keeps the last good list when it fails, is the same whenever it is run again (idempotent), and records what changed
 * (new, gone, back, price, free, paid, alias target, context, expiry, modalities). Plain Java (tools/OpenRouterDecisionsRegression).
 */
public final class OpenRouterCatalog {
    private OpenRouterCatalog() {}
    public static final String MODELS = "https://openrouter.ai/api/v1/models";
    public static final String DECISIONS_PATH = "/api/alpha/decisions", EXTRACTIONS_PATH = "/api/alpha/extractions", CHAT_PATH = "/api/v1/chat/completions";
    /**
     * The three reads of a sync: every model, the models that serve /api/alpha/decisions, the ones that serve extractions. The
     * decisions read is by what a model serves, not what it outputs: on 2026-12-08 OpenRouter listed 48 models that output
     * decisions and 47 that serve the decisions API (cloudflare/clairic outputs decisions but serves only extractions).
     */
    public static final String ALL = "output_modalities=all", DECISIONS = "output_modalities=all&endpoints=" + DECISIONS_PATH, EXTRACTIONS = "output_modalities=all&endpoints=" + EXTRACTIONS_PATH;
    /** A page as large as OpenRouter gives. */
    public static final int PAGE = 1000;
    /** How long a model that left the catalog is kept (shown as 제공 종료), and how long a new one is called new. */
    public static final long GONE_KEPT_MS = 30L * 86_400_000L, NEW_MS = 14L * 86_400_000L;
    /** How many change lines are kept. */
    public static final int CHANGES_KEPT = 300;

    /** One model as kept. prices: every pricing field OpenRouter gave, US dollars per token (or per its unit). */
    public record Model(String id, String canonical, String name, long created, String description, long context,
                        List<String> input, List<String> output, List<String> endpoints, Map<String, Double> prices,
                        String aliasOf, String expires, double decisionIndex, boolean decision, boolean extraction,
                        long firstSeen, long goneAt, Map<String, Double> benchmarks) {
        /** Without the published indices (benchmarks: every Artificial Analysis index OpenRouter lists for it, by name). */
        public Model(String id, String canonical, String name, long created, String description, long context,
                     List<String> input, List<String> output, List<String> endpoints, Map<String, Double> prices,
                     String aliasOf, String expires, double decisionIndex, boolean decision, boolean extraction,
                     long firstSeen, long goneAt) {
            this(id, canonical, name, created, description, context, input, output, endpoints, prices, aliasOf, expires, decisionIndex,
                decision, extraction, firstSeen, goneAt, Map.of());
        }
        /** A published index by its name (agentic_index, cyber_index …), NaN when OpenRouter lists none for this model. */
        public double benchmark(String index) { Double v = benchmarks.get(index); return v == null ? Double.NaN : v; }
        public boolean takes(String modality) { return input.contains(modality); }
        public boolean free() { return OpenRouterCatalog.free(prices, id); }
        public boolean gone() { return goneAt > 0; }
        public boolean alias() { return !aliasOf.isEmpty() || id.startsWith("~"); }
        public boolean chat() { return output.contains("text") && (endpoints.isEmpty() || endpoints.contains(CHAT_PATH)); }
        /** Input price per token, NaN unknown. */
        public double prompt() { Double v = prices.get("prompt"); return v == null ? Double.NaN : v; }
        public Model with(boolean decision, boolean extraction, long firstSeen, long goneAt) {
            return new Model(id, canonical, name, created, description, context, input, output, endpoints, prices, aliasOf, expires, decisionIndex, decision, extraction, firstSeen, goneAt, benchmarks);
        }
    }

    /** A page read: its models, the next page's address ("" none) and OpenRouter's total (-1 not said). */
    public record Page(List<Model> models, String next, int total) {}

    public static String url(String query, int offset) { return MODELS + "?" + query + "&limit=" + PAGE + "&offset=" + Math.max(0, offset); }

    /** Reads one page (the request's own address, for a next link given relative). */
    public static Page page(JSONObject answer, String asked) {
        List<Model> out = new ArrayList<>();
        JSONArray data = answer == null ? null : answer.optJSONArray("data");
        for (int i = 0; data != null && i < data.length(); i++) { Model m = model(data.optJSONObject(i)); if (m != null) out.add(m); }
        String next = "";
        JSONObject links = answer == null ? null : answer.optJSONObject("links");
        if (links != null && !links.isNull("next")) next = absolute(links.optString("next", "").strip(), asked);
        int total = answer == null || !answer.has("total_count") ? -1 : answer.optInt("total_count", -1);
        return new Page(out, next, total);
    }
    /** A next link as an address, only ever the model list's own (another path or host is not followed: OpenRouter is read for decisions only). */
    private static String absolute(String next, String asked) {
        String url = "";
        if (next.startsWith("https://")) url = next;
        else if (next.startsWith("/")) url = "https://openrouter.ai" + next;
        else if (next.startsWith("?")) { int q = asked.indexOf('?'); url = (q < 0 ? asked : asked.substring(0, q)) + next; }
        return url.startsWith(MODELS + "?") ? url : "";
    }
    /**
     * Where to read next after a page: its next link, else (no link given) the next offset while OpenRouter's total says there
     * are more and the page was full; "" when done. seen: the addresses read already (a link back is not followed again).
     */
    public static String after(Page page, String asked, int offset, java.util.Set<String> seen) {
        String next = page.next();
        if (next.isEmpty() && !page.models().isEmpty() && page.total() > offset + page.models().size()) {
            int q = asked.indexOf("offset=");
            next = q < 0 ? asked + "&offset=" + (offset + page.models().size()) : asked.substring(0, q) + "offset=" + (offset + page.models().size());
        }
        return next.isEmpty() || !next.startsWith(MODELS + "?") || seen.contains(next) || page.models().isEmpty() ? "" : next;
    }

    /** One catalog entry, or null when it has no id. */
    public static Model model(JSONObject m) {
        if (m == null) return null;
        String id = m.optString("id").strip();
        if (id.isEmpty()) return null;
        JSONObject arch = m.optJSONObject("architecture");
        List<String> input = strings(arch == null ? null : arch.optJSONArray("input_modalities")), output = strings(arch == null ? null : arch.optJSONArray("output_modalities"));
        List<String> endpoints = strings(m.optJSONArray("endpoints"));
        Map<String, Double> prices = new LinkedHashMap<>();
        JSONObject pricing = m.optJSONObject("pricing");
        if (pricing != null) for (Iterator<String> it = pricing.keys(); it.hasNext(); ) {
            String k = it.next(); double v = number(pricing.opt(k));
            if (!Double.isNaN(v)) prices.put(k, v);
        }
        // A price that changes past a size ("overrides": [{min_prompt_tokens, prompt, …}]) is a price too: kept as its highest.
        JSONArray overrides = pricing == null ? null : pricing.optJSONArray("overrides");
        double over = Double.NaN;
        for (int i = 0; overrides != null && i < overrides.length(); i++) {
            JSONObject o = overrides.optJSONObject(i);
            if (o != null) for (Iterator<String> it = o.keys(); it.hasNext(); ) {
                String k = it.next(); if (k.startsWith("min_") || k.startsWith("max_")) continue;
                double v = number(o.opt(k));
                if (!Double.isNaN(v) && (Double.isNaN(over) || v > over)) over = v;
            }
        }
        if (!Double.isNaN(over)) prices.put("overrides", over);
        String alias = "";
        Object target = m.opt("alias_target");
        if (target instanceof JSONObject t) alias = t.optString("slug", t.optString("id", "")).strip();
        else if (target instanceof String s) alias = s.strip();
        double index = Double.NaN;
        JSONObject bench = m.optJSONObject("benchmarks"), aa = bench == null ? null : bench.optJSONObject("artificial_analysis");
        if (aa != null && !aa.isNull("decision_index")) index = aa.optDouble("decision_index", Double.NaN);
        // Every index published for it (all null for most decision models today; whichever comes later is kept as it comes).
        Map<String, Double> indices = new TreeMap<>();
        for (Iterator<String> it = aa == null ? Collections.emptyIterator() : aa.keys(); it.hasNext(); ) {
            String k = it.next();
            double v = aa.isNull(k) ? Double.NaN : number(aa.opt(k));
            if (Double.isFinite(v)) indices.put(k, v);
        }
        String description = m.optString("description", "").strip();
        if (description.length() > 280) description = description.substring(0, 280) + "…";
        // What it serves decides; only a model that lists no endpoints is taken by what it outputs.
        boolean decision = endpoints.isEmpty() ? output.contains("decisions") : endpoints.contains(DECISIONS_PATH);
        boolean extraction = endpoints.contains(EXTRACTIONS_PATH);
        long context = m.optLong("context_length", 0);
        return new Model(id, m.optString("canonical_slug", "").strip(), m.optString("name", id).strip(), m.optLong("created", 0), description, context,
            input, output, endpoints, prices, alias, m.isNull("expiration_date") ? "" : m.optString("expiration_date", "").strip(), index, decision, extraction, 0, 0,
            Collections.unmodifiableMap(indices));
    }
    private static List<String> strings(JSONArray a) {
        List<String> out = new ArrayList<>();
        for (int i = 0; a != null && i < a.length(); i++) { String s = a.optString(i, "").strip(); if (!s.isEmpty() && !out.contains(s)) out.add(s); }
        return out;
    }
    private static double number(Object v) {
        if (v instanceof Number n) return n.doubleValue();
        if (v == null || v == JSONObject.NULL) return Double.NaN;
        try { return Double.parseDouble(String.valueOf(v).strip()); } catch (NumberFormatException notANumber) { return Double.NaN; }
    }

    /** Free: an id ":free", or every price it lists is 0 (a -1 router, an unknown price or none at all is not). */
    public static boolean free(Map<String, Double> prices, String id) {
        if (prices == null || prices.isEmpty()) return id != null && id.endsWith(":free");
        for (double v : prices.values()) if (v != 0) return false;
        return true;
    }

    /**
     * The three reads put together: every model, flagged a decision model when the decisions read had it (or it says so) and
     * an extraction model when the extractions read had it.
     */
    public static List<Model> together(List<Model> all, List<Model> decisions, List<Model> extractions) {
        Map<String, Model> by = new LinkedHashMap<>();
        for (Model m : all) by.put(m.id(), m);
        java.util.Set<String> dec = new java.util.HashSet<>(), ext = new java.util.HashSet<>();
        for (Model m : decisions) { dec.add(m.id()); by.putIfAbsent(m.id(), m); }
        for (Model m : extractions) { ext.add(m.id()); by.putIfAbsent(m.id(), m); }
        List<Model> out = new ArrayList<>();
        for (Model m : by.values()) out.add(m.with(m.decision() || dec.contains(m.id()), m.extraction() || ext.contains(m.id()), 0, 0));
        return out;
    }

    /** One change a sync saw. kind: new, gone, back, price, free, paid, alias, context, expires, modality, first. */
    public record Change(long at, String kind, String id, String said) {}
    /** A sync's outcome: the list to keep and what changed. */
    public record Synced(List<Model> models, List<Change> changes) {}

    /**
     * The fresh list against the one kept: each model's first sight carried over (or now), the ones that left kept as gone for
     * GONE_KEPT_MS, and what changed. The first sync (nothing kept) is one line, not a line a model.
     */
    public static Synced merge(List<Model> kept, List<Model> fresh, long now) {
        Map<String, Model> before = new LinkedHashMap<>();
        if (kept != null) for (Model m : kept) before.put(m.id(), m);
        boolean first = before.isEmpty();
        List<Model> out = new ArrayList<>(); List<Change> changes = new ArrayList<>();
        java.util.Set<String> now_ = new java.util.HashSet<>();
        for (Model m : fresh) {
            now_.add(m.id());
            Model b = before.get(m.id());
            long seen = b == null || b.firstSeen() <= 0 ? now : b.firstSeen();
            out.add(m.with(m.decision(), m.extraction(), seen, 0));
            if (first) continue;
            String name = m.name();
            if (b == null) { changes.add(new Change(now, "new", m.id(), "새 모델 · " + name + kinds(m))); continue; }
            if (b.gone()) changes.add(new Change(now, "back", m.id(), "다시 나옴 · " + name));
            boolean wasFree = b.free(), isFree = m.free();
            if (wasFree && !isFree) changes.add(new Change(now, "paid", m.id(), "무료 끝 · " + name + " · " + price(m)));
            else if (!wasFree && isFree) changes.add(new Change(now, "free", m.id(), "무료가 됨 · " + name));
            else if (!samePrices(b.prices(), m.prices())) changes.add(new Change(now, "price", m.id(), "가격 바뀜 · " + name + " · " + price(b) + " → " + price(m)));
            if (!b.aliasOf().equals(m.aliasOf()) && !(b.aliasOf().isEmpty() && m.aliasOf().isEmpty()))
                changes.add(new Change(now, "alias", m.id(), "별칭이 가리키는 모델 바뀜 · " + m.id() + " → " + (m.aliasOf().isEmpty() ? "없음" : m.aliasOf())));
            if (b.context() != m.context() && b.context() > 0 && m.context() > 0) changes.add(new Change(now, "context", m.id(), "컨텍스트 " + tokens(b.context()) + " → " + tokens(m.context()) + " · " + name));
            if (!b.expires().equals(m.expires()) && !m.expires().isEmpty()) changes.add(new Change(now, "expires", m.id(), "제공 종료 예정 " + m.expires() + " · " + name));
            if (!b.input().equals(m.input()) || !b.output().equals(m.output()) || b.decision() != m.decision() || b.extraction() != m.extraction())
                changes.add(new Change(now, "modality", m.id(), "할 수 있는 것 바뀜 · " + name + kinds(m)));
        }
        for (Model b : before.values()) {
            if (now_.contains(b.id())) continue;
            long gone = b.gone() ? b.goneAt() : now;
            if (now - gone > GONE_KEPT_MS) continue;
            out.add(b.with(b.decision(), b.extraction(), b.firstSeen(), gone));
            if (!b.gone()) changes.add(new Change(now, "gone", b.id(), "목록에서 빠짐 · " + b.name()));
        }
        if (first) {
            long dec = fresh.stream().filter(Model::decision).count();
            changes.add(new Change(now, "first", "", "첫 동기화 · 모델 " + fresh.size() + "개 (디시전 " + dec + "개)"));
        }
        return new Synced(out, changes);
    }
    private static boolean samePrices(Map<String, Double> a, Map<String, Double> b) {
        if (!a.keySet().equals(b.keySet())) return false;
        for (Map.Entry<String, Double> e : a.entrySet()) if (Math.abs(e.getValue() - b.get(e.getKey())) > 1e-15) return false;
        return true;
    }
    private static String kinds(Model m) {
        List<String> k = new ArrayList<>();
        if (m.decision()) k.add("디시전");
        if (m.extraction()) k.add("추출");
        if (m.chat()) k.add("대화");
        if (m.takes("image")) k.add("그림");
        return k.isEmpty() ? "" : " (" + String.join("·", k) + ")";
    }

    /**
     * "$0.10 / 100만 입력" from the input price, with a price a request ("+ 요청당 $0.001": parallel/decisions-fast lists 0 for its
     * tokens and $0.001 a request); "무료"; "가격 모름" when not given; a router's -1 as "가격 바뀜(라우터)".
     */
    public static String price(Model m) {
        if (m.free()) return "무료";
        double p = m.prompt();
        Double r = m.prices().get("request");
        String request = r == null || r <= 0 ? "" : "요청당 " + dollars(r);
        if (Double.isNaN(p)) return request.isEmpty() ? "가격 모름" : request;
        if (p < 0) return "가격 바뀜(라우터)";
        if (p == 0 && !request.isEmpty()) return request;
        return dollars(p * 1_000_000) + " / 100만 입력" + (request.isEmpty() ? "" : " + " + request);
    }
    /** About how many input tokens one decision call sends (rules, choices and the words; a picture adds the same to every model). */
    public static final long CALL_TOKENS = 2000;
    /** What one call of about tokens input costs, in US dollars: its input tokens and any price a request; 0 free, NaN unknown. */
    public static double perCall(Model m, long tokens) {
        if (m.free()) return 0;
        double p = m.prompt();
        Double r = m.prices().get("request");
        double request = r == null || r <= 0 ? 0 : r;
        if (Double.isNaN(p) || p < 0) return request > 0 && !(p < 0) ? request : Double.NaN;
        return p * Math.max(0, tokens) + request;
    }
    public static String dollars(double v) {
        if (Double.isNaN(v)) return "";
        double a = Math.round(Math.abs(v) * 1e9) / 1e9;  // 0.0000001 × 1,000,000 is 0.0999…: $0.10, not $0.1
        String s = a == 0 ? "0" : a >= 0.1 ? String.format(Locale.US, "%.2f", a) : new java.math.BigDecimal(a).round(new java.math.MathContext(2)).stripTrailingZeros().toPlainString();
        return (v < 0 ? "-$" : "$") + s;
    }
    public static String tokens(long n) {
        if (n >= 1_000_000) return (n % 1_000_000 == 0 ? String.valueOf(n / 1_000_000) : String.format(Locale.US, "%.1f", n / 1_000_000.0)) + "M";
        if (n >= 1000) return Math.round(n / 1000.0) + "K";
        return String.valueOf(n);
    }
    /** Whether a model is new: first seen after the first sync within NEW_MS, or made by OpenRouter within NEW_MS. */
    public static boolean fresh(Model m, long firstSync, long now) {
        return m.firstSeen() > firstSync && now - m.firstSeen() < NEW_MS || m.created() > 0 && now - m.created() * 1000 < NEW_MS;
    }
    /** The model's name without its maker ("Google: Gemini Decision 1" → "Gemini Decision 1"). */
    public static String shortName(Model m) {
        String n = m.name();
        int colon = n.indexOf(": ");
        return colon > 0 && colon < 30 ? n.substring(colon + 2) : n;
    }
    /**
     * The company as the model's name says it ("Google: Gemini 4" → "Google"), else the maker id with its first letter in upper
     * case ("baseten" → "Baseten"): the card a model sits in on 모든 모델 보기.
     */
    public static String makerLabel(Model m) {
        String n = m.name();
        int colon = n.indexOf(": ");
        if (colon > 0 && colon < 30) return n.substring(0, colon).strip();
        String id = maker(m.id());
        return id.isEmpty() ? "기타" : Character.toUpperCase(id.charAt(0)) + id.substring(1);
    }
    /** The maker: the id's first part ("google"). */
    public static String maker(String id) {
        String s = id == null ? "" : id.startsWith("~") ? id.substring(1) : id;
        int slash = s.indexOf('/');
        return slash > 0 ? s.substring(0, slash) : "";
    }

    // ── kept on the phone ────────────────────────────────────────────────────────────────────────────────────────────────────
    public static JSONObject json(Model m) {
        JSONObject prices = obj();
        for (Map.Entry<String, Double> e : m.prices().entrySet()) put(prices, e.getKey(), e.getValue());
        JSONObject o = obj("id", m.id(), "canonical", m.canonical(), "name", m.name(), "created", m.created(), "description", m.description(),
            "context", m.context(), "input", new JSONArray(m.input()), "output", new JSONArray(m.output()), "endpoints", new JSONArray(m.endpoints()),
            "prices", prices, "alias_of", m.aliasOf(), "expires", m.expires(), "decision", m.decision(), "extraction", m.extraction(), "first_seen", m.firstSeen());
        if (!Double.isNaN(m.decisionIndex())) put(o, "decision_index", m.decisionIndex());
        if (!m.benchmarks().isEmpty()) {
            JSONObject b = obj();
            for (Map.Entry<String, Double> e : m.benchmarks().entrySet()) put(b, e.getKey(), e.getValue());
            put(o, "benchmarks", b);
        }
        if (m.gone()) put(o, "gone_at", m.goneAt());
        return o;
    }
    public static Model kept(JSONObject o) {
        if (o == null || o.optString("id").isBlank()) return null;
        Map<String, Double> prices = new LinkedHashMap<>();
        JSONObject p = o.optJSONObject("prices");
        if (p != null) for (Iterator<String> it = p.keys(); it.hasNext(); ) { String k = it.next(); double v = p.optDouble(k, Double.NaN); if (!Double.isNaN(v)) prices.put(k, v); }
        return new Model(o.optString("id"), o.optString("canonical"), o.optString("name", o.optString("id")), o.optLong("created"), o.optString("description"),
            o.optLong("context"), strings(o.optJSONArray("input")), strings(o.optJSONArray("output")), strings(o.optJSONArray("endpoints")), prices,
            o.optString("alias_of"), o.optString("expires"), o.has("decision_index") ? o.optDouble("decision_index", Double.NaN) : Double.NaN,
            o.optBoolean("decision"), o.optBoolean("extraction"), o.optLong("first_seen"), o.optLong("gone_at"), keptIndices(o.optJSONObject("benchmarks")));
    }
    private static Map<String, Double> keptIndices(JSONObject b) {
        Map<String, Double> out = new TreeMap<>();
        for (Iterator<String> it = b == null ? Collections.emptyIterator() : b.keys(); it.hasNext(); ) {
            String k = it.next(); double v = b.optDouble(k, Double.NaN);
            if (Double.isFinite(v)) out.put(k, v);
        }
        return Collections.unmodifiableMap(out);
    }
    public static JSONObject json(Change c) { return obj("at", c.at(), "kind", c.kind(), "id", c.id(), "said", c.said()); }
    public static Change change(JSONObject o) { return o == null ? null : new Change(o.optLong("at"), o.optString("kind"), o.optString("id"), o.optString("said")); }

    /** The whole kept catalog: when it was synced, the first sync, the models and the changes (newest first, CHANGES_KEPT). */
    public record Kept(long syncedAt, long firstAt, List<Model> models, List<Change> changes, String error, long errorAt) {
        public static Kept none() { return new Kept(0, 0, List.of(), List.of(), "", 0); }
        public List<Model> decisions() { List<Model> out = new ArrayList<>(); for (Model m : models) if (m.decision()) out.add(m); return out; }
        public Model byId(String id) { for (Model m : models) if (m.id().equals(id)) return m; return null; }
    }
    public static JSONObject json(Kept k) {
        JSONArray models = new JSONArray(), changes = new JSONArray();
        for (Model m : k.models()) models.put(json(m));
        for (Change c : k.changes()) changes.put(json(c));
        return obj("synced_at", k.syncedAt(), "first_at", k.firstAt(), "models", models, "changes", changes, "error", k.error(), "error_at", k.errorAt());
    }
    public static Kept kept(String text) {
        if (text == null || text.isBlank()) return Kept.none();
        try {
            JSONObject o = new JSONObject(text);
            List<Model> models = new ArrayList<>(); List<Change> changes = new ArrayList<>();
            JSONArray ms = o.optJSONArray("models"), cs = o.optJSONArray("changes");
            for (int i = 0; ms != null && i < ms.length(); i++) { Model m = kept(ms.optJSONObject(i)); if (m != null) models.add(m); }
            for (int i = 0; cs != null && i < cs.length(); i++) { Change c = change(cs.optJSONObject(i)); if (c != null) changes.add(c); }
            return new Kept(o.optLong("synced_at"), o.optLong("first_at"), models, changes, o.optString("error"), o.optLong("error_at"));
        } catch (Exception unreadable) { return Kept.none(); }
    }
    /** A good sync: the kept catalog with the fresh list merged in and its changes on top. */
    public static Kept synced(Kept before, List<Model> fresh, long now) {
        Synced s = merge(before.models(), fresh, now);
        List<Change> changes = new ArrayList<>(s.changes());
        changes.addAll(before.changes());
        if (changes.size() > CHANGES_KEPT) changes = new ArrayList<>(changes.subList(0, CHANGES_KEPT));
        return new Kept(now, before.firstAt() > 0 ? before.firstAt() : now, s.models(), changes, "", 0);
    }
    /** A failed sync: the last good list kept as it was, with why and when. */
    public static Kept failed(Kept before, String why, long now) {
        return new Kept(before.syncedAt(), before.firstAt(), before.models(), before.changes(), why == null ? "" : why, now);
    }
    /** Whether a sync is due: never synced, or the last good one older than every (0: never by itself). */
    public static boolean due(Kept k, long every, long now) { return every > 0 && (k.syncedAt() <= 0 || now - k.syncedAt() >= every); }
}
