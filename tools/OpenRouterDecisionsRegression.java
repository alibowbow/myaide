package dev.jun.gyeot.core;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import org.json.JSONArray;
import org.json.JSONObject;

/**
 * OpenRouter 디시전 and the decision models' registry (core/OpenRouterDecisions, OpenRouterCatalog, DecisionRegistry,
 * DecisionStats; 준, 2026-12-08: "OpenRouter API Key 하나만 등록하면 사용 가능한 모든 Decision Model을 연결", "모델 목록을 코드에
 * 하드코딩하지 말고", "가짜 벤치마크, 가짜 성공률 … 구현하지 않는다"): the app's Gemini-shaped bodies as OpenRouter Decisions
 * requests (state with image_url parts, never a top-level images field) and its answers back (choice, noul, score; a refusal or a
 * box is no answer; no confidence is made up), OpenRouter's catalog read from a real answer (tools/fixtures/openrouter: six
 * decision models from OpenRouter's own docs, github.com/OpenRouterTeam/docs) — kinds by modality and endpoints, free by every
 * price, paging, what changed between two syncs, the last good list kept on a failure — one row a model across paths, the
 * modes OpenRouter 디시전 picks by, and this phone's own counts. openrouter.ai could not be reached from where this was written:
 * the shapes are the docs'.
 */
public final class OpenRouterDecisionsRegression {
    private static int checks;
    private static void check(boolean ok, String what) { checks++; if (!ok) throw new AssertionError(what); }
    private static void same(Object want, Object got, String what) { check(java.util.Objects.equals(want, got), what + ": want ‘" + want + "’ got ‘" + got + "’"); }

    public static void main(String[] args) throws Exception {
        requests();
        answers();
        catalog();
        syncs();
        registry();
        live();
        stats();
        System.out.println("OpenRouterDecisionsRegression: " + checks + " checks passed");
    }

    // ── requests ─────────────────────────────────────────────────────────────────────────────────────────────────────────────
    static void requests() {
        VoiceDecision.Options options = VoiceDecision.options("다음 곡", List.of(), null, List.of(), false);
        JSONObject gemini = VoiceDecision.request("지금 재생: 입춘\n들은 말: 다음 곡", options, null);
        JSONObject r = OpenRouterDecisions.request(gemini, "liquid/d1.2-ultra");
        same("liquid/d1.2-ultra", r.optString("model"), "the model asked");
        check(r.opt("state") instanceof String, "no picture: state is the text");
        check(r.optString("state").contains("들은 말: 다음 곡"), "the text kept");
        JSONObject q = r.optJSONObject("questions");
        check(q != null && q.has("next") && q.has("heard"), "both questions by name");
        same("choice", q.optJSONObject("next").optString("type"), "a choice question");
        check(q.optJSONObject("next").optJSONObject("criteria").length() == options.criteria().size(), "every option as a criterion");
        check(q.optJSONObject("heard").optJSONObject("criteria").has("order") && q.optJSONObject("heard").optJSONObject("criteria").has("noise"), "heard's two options");
        check(!q.optJSONObject("next").optString("instructions").isBlank(), "instructions kept");
        check(!r.has("input") && !r.has("images"), "no Gemini input, no top-level images");

        JSONObject pictured = VoiceDecision.request("들은 말: 홈 화면 가 줘", options, "QUJDRA==");
        JSONObject p = OpenRouterDecisions.request(pictured, "google/gemini-decision-1");
        check(p.opt("state") instanceof JSONArray, "with a picture: state is an array");
        JSONArray state = p.optJSONArray("state");
        same(2, state.length(), "the text and one image");
        check(state.opt(0) instanceof String && state.optString(0).contains("홈 화면"), "text items are plain strings, not {type:text} parts");
        JSONObject image = state.optJSONObject(1);
        same("image_url", image.optString("type"), "an image_url part");
        same("data:image/jpeg;base64,QUJDRA==", image.optJSONObject("image_url").optString("url"), "a base64 data URL");
        check(!p.has("images") && !p.has("assets"), "no images field (OpenRouter refuses it with a 400)");
        // The question keys pass every model's key rule (1 to 64 letters, digits, _ and -).
        for (String name : OpenRouterDecisions.questionNames(p)) check(name.matches("[A-Za-z0-9_-]{1,64}"), "key " + name);
        // A phone step's body (DecisionPhone.request) goes the same way.
        JSONObject step = DecisionPhone.request("설정 열기", "", List.of(), obj("ok", true, "app", "설정", "snapshot_id", "s", "elements", new JSONArray()), Map.of("done", "Done"));
        JSONObject s = OpenRouterDecisions.request(step, "baseten/bison-1");
        check(s.optJSONObject("questions") != null && s.optJSONObject("questions").length() >= 1, "a phone step's question");
    }
    private static JSONObject obj(Object... kv) { JSONObject o = new JSONObject(); for (int i = 0; i + 1 < kv.length; i += 2) o.put((String) kv[i], kv[i + 1]); return o; }

    // ── answers ──────────────────────────────────────────────────────────────────────────────────────────────────────────────
    static void answers() {
        JSONObject response = new JSONObject("{\"id\":\"gen-dec-1\",\"model\":\"liquid/d1.2-ultra-20261116\",\"provider\":\"Liquid\",\"answers\":{"
            + "\"next\":{\"type\":\"choice\",\"choice\":\"media_next\",\"probabilities\":{\"media_next\":0.91,\"ignore\":0.09},\"confidence\":0.88},"
            + "\"heard\":{\"type\":\"choice\",\"choice\":\"order\",\"probabilities\":{\"order\":0.97,\"noise\":0.03}},"
            + "\"bare\":{\"type\":\"choice\",\"choice\":\"x\"},"
            + "\"yes\":{\"type\":\"noul\",\"noul\":0.2},"
            + "\"scored\":{\"type\":\"score\",\"score\":2.6,\"confidence\":0.7,\"legend\":{\"0\":\"a\",\"1\":\"b\",\"2\":\"c\",\"3\":\"d\"}},"
            + "\"no\":{\"type\":\"refusal\"},"
            + "\"where\":{\"type\":\"box\",\"box\":{\"top\":0.1,\"bottom\":0.2,\"left\":0.1,\"right\":0.3},\"confidence\":0.9},"
            + "\"odd\":{\"type\":\"essay\",\"text\":\"…\"}},"
            + "\"usage\":{\"input_tokens\":1200,\"output_tokens\":0,\"cost\":0.0000504}}");
        JSONObject a = OpenRouterDecisions.answers(response);
        JSONObject ans = a.optJSONObject("answers");
        same("media_next", ans.optJSONObject("next").optString("choice"), "choice");
        same(0.88, ans.optJSONObject("next").optDouble("confidence"), "its own confidence first");
        same(0.97, ans.optJSONObject("heard").optDouble("confidence"), "else its probability");
        same(0.0, ans.optJSONObject("bare").optDouble("confidence"), "neither: 0 (unsure), never made up");
        same("false", ans.optJSONObject("yes").optString("choice"), "noul 0.2 reads false");
        same(0.8, Math.round(ans.optJSONObject("yes").optDouble("confidence") * 1000) / 1000.0, "with 1 - P(yes)");
        same("3", ans.optJSONObject("scored").optString("choice"), "score rounded");
        check(!ans.has("no"), "a refusal is no answer");
        check(!ans.has("where"), "a box is no answer the app reads");
        check(!ans.has("odd"), "an unknown type is no answer");
        same("liquid/d1.2-ultra-20261116", a.optString("model"), "the build that served it");
        same("Liquid", a.optString("provider"), "the provider");
        same(0.0000504, OpenRouterDecisions.cost(a), "the cost said");
        check(Double.isNaN(OpenRouterDecisions.cost(new JSONObject("{\"usage\":{\"input_tokens\":3}}"))), "no cost said: NaN");
        // Read through the app's own readers: VoiceDecision.choice takes it as Gemini's.
        VoiceDecision.Options options = VoiceDecision.options("다음 곡", List.of(), null, List.of(), false);
        JSONObject told = OpenRouterDecisions.answers(new JSONObject("{\"answers\":{\"next\":{\"type\":\"choice\",\"choice\":\"media_next\",\"confidence\":0.9},"
            + "\"heard\":{\"type\":\"choice\",\"choice\":\"order\",\"confidence\":0.95}},\"usage\":{\"input_tokens\":10,\"output_tokens\":0}}"));
        VoiceDecision.Choice c = VoiceDecision.choice(told, options);
        check(!c.unsure(), "a confident answer is taken");
        JSONObject refused = OpenRouterDecisions.answers(new JSONObject("{\"answers\":{\"next\":{\"type\":\"refusal\"},\"heard\":{\"type\":\"refusal\"}}}"));
        check(VoiceDecision.choice(refused, options).unsure(), "refusals: unsure (the free AI judges)");
        // Errors.
        same("No auth credentials found", OpenRouterDecisions.error(new JSONObject("{\"error\":{\"message\":\"No auth credentials found\",\"code\":401}}")), "error message");
        check(OpenRouterDecisions.refusal(402, "Insufficient credits").contains("크레딧"), "402: credits");
        check(OpenRouterDecisions.refusal(404, "").contains("모델이 없어요"), "404: no such model");
        check(OpenRouterDecisions.refusal(400, "").contains("HTTP 400"), "the status said");
        check(DecisionPicture.refusedShape(400) && DecisionPicture.refusedShape(413), "400 and 413 are asked again without the picture");
    }

    // ── the catalog ──────────────────────────────────────────────────────────────────────────────────────────────────────────
    static JSONObject fixture() throws Exception { return new JSONObject(Files.readString(Path.of("tools/fixtures/openrouter/models_decisions_image.json"))); }
    static void catalog() throws Exception {
        String asked = OpenRouterCatalog.url(OpenRouterCatalog.DECISIONS, 0);
        same("https://openrouter.ai/api/v1/models?output_modalities=all&endpoints=/api/alpha/decisions&limit=1000&offset=0", asked, "the decisions read: by what a model serves");
        check(OpenRouterCatalog.url(OpenRouterCatalog.EXTRACTIONS, 0).contains("endpoints=/api/alpha/extractions"), "the extractions read");
        OpenRouterCatalog.Page page = OpenRouterCatalog.page(fixture(), asked);
        same(6, page.models().size(), "six models from OpenRouter's docs");
        same("", page.next(), "no next page");
        for (OpenRouterCatalog.Model m : page.models()) {
            check(m.decision(), m.id() + " is a decision model (outputs decisions, serves /api/alpha/decisions)");
            check(!m.chat(), m.id() + " is no chat model");
            check(m.takes("image"), m.id() + " reads images");
            check(!m.free(), m.id() + " is paid (a price above 0)");
        }
        OpenRouterCatalog.Model ms = byId(page.models(), "microsoft/microsoft-decision-1.1");
        same(67.8, ms.decisionIndex(), "Microsoft's published decision index");
        same("microsoft/microsoft-decision-1.1-20261117", ms.canonical(), "canonical slug");
        same(32768L, ms.context(), "context");
        same("$0.042 / 100만 입력", OpenRouterCatalog.price(ms), "price per 1M input");
        same("Microsoft-Decision-1.1", OpenRouterCatalog.shortName(ms), "short name");
        same("microsoft", OpenRouterCatalog.maker(ms.id()), "maker");
        check(Double.isNaN(byId(page.models(), "baseten/bison-1").decisionIndex()), "no index given: unknown, not 0");
        // Every published index is kept by name (the per-task outside prior: DecisionTaskTypes.external), nulls and junk left out.
        OpenRouterCatalog.Model indexed = OpenRouterCatalog.model(new JSONObject("{\"id\":\"x/indexed\",\"endpoints\":[\"/api/alpha/decisions\"],"
                + "\"benchmarks\":{\"artificial_analysis\":{\"decision_index\":61.5,\"cyber_index\":\"44\",\"agentic_index\":null,\"coding_index\":\"n/a\"}}}"));
        same(61.5, indexed.decisionIndex(), "the decision index as before");
        same(2, indexed.benchmarks().size(), "two published indices (a null and a non-number are not): " + indexed.benchmarks());
        same(44.0, indexed.benchmark("cyber_index"), "an index given as text");
        check(Double.isNaN(indexed.benchmark("agentic_index")), "an index published as null is unknown, not 0");
        same(indexed.benchmarks(), OpenRouterCatalog.kept(OpenRouterCatalog.json(indexed)).benchmarks(), "the indices survive the saved file");
        same(1, ms.benchmarks().size(), "Microsoft's one index: " + ms.benchmarks());
        OpenRouterCatalog.Model gem = byId(page.models(), "google/gemini-decision-1");
        check(gem.takes("video") && gem.takes("file"), "Gemini Decision 1's modalities");
        check(gem.prices().containsKey("web_search"), "every price kept (web_search too)");
        // Free: every price 0, or ":free"; a router's -1, an unknown price or none is not.
        check(OpenRouterCatalog.free(Map.of("prompt", 0.0, "completion", 0.0), "x/y"), "all zero");
        check(!OpenRouterCatalog.free(Map.of("prompt", 0.0, "completion", 0.0, "request", 0.001), "x/y"), "a request price is a price (not just the output)");
        check(!OpenRouterCatalog.free(Map.of("prompt", -1.0, "completion", -1.0), "openrouter/auto"), "a router is not free");
        check(!OpenRouterCatalog.free(Map.of(), "x/y"), "no prices: not known free");
        check(OpenRouterCatalog.free(Map.of(), "x/y:free"), ":free");
        // A chat model and an extraction model put together with the decision read.
        JSONObject chat = new JSONObject("{\"id\":\"meta/llama-5\",\"name\":\"Meta: Llama 5\",\"architecture\":{\"input_modalities\":[\"text\"],\"output_modalities\":[\"text\"]},"
            + "\"pricing\":{\"prompt\":\"0\",\"completion\":\"0\"},\"endpoints\":[\"/api/v1/chat/completions\"]}");
        JSONObject decider = new JSONObject("{\"id\":\"perplexity/decider-1.3\",\"name\":\"Perplexity: Decider 1.3\",\"architecture\":{\"input_modalities\":[\"text\"],\"output_modalities\":[\"decisions\"]},"
            + "\"pricing\":{\"prompt\":\"0.0000002\",\"completion\":\"0\"}}");
        OpenRouterCatalog.Model llama = OpenRouterCatalog.model(chat), pd = OpenRouterCatalog.model(decider);
        check(llama.chat() && !llama.decision() && llama.free(), "a free chat model");
        List<OpenRouterCatalog.Model> all = OpenRouterCatalog.together(List.of(llama, pd), List.of(pd), List.of(pd));
        OpenRouterCatalog.Model pdAll = byId(all, "perplexity/decider-1.3");
        check(pdAll.decision() && pdAll.extraction(), "seen in the extractions read: also an extraction model");
        check(!byId(all, "meta/llama-5").decision(), "the chat model stays one");
        // Paging: a next link followed; an offset when only the total says more; a link back not followed.
        JSONObject first = new JSONObject("{\"data\":[" + chat + "],\"total_count\":3,\"links\":{\"next\":\"/api/v1/models?output_modalities=all&offset=1&limit=1\"}}");
        String a1 = OpenRouterCatalog.url(OpenRouterCatalog.ALL, 0);
        OpenRouterCatalog.Page p1 = OpenRouterCatalog.page(first, a1);
        same("https://openrouter.ai/api/v1/models?output_modalities=all&offset=1&limit=1", p1.next(), "a relative next link");
        Set<String> seen = new java.util.HashSet<>(Set.of(a1));
        same(p1.next(), OpenRouterCatalog.after(p1, a1, 0, seen), "followed");
        seen.add(p1.next());
        check(OpenRouterCatalog.after(p1, a1, 0, seen).isEmpty(), "a link already read is not read again");
        JSONObject noLink = new JSONObject("{\"data\":[" + chat + "," + decider + "],\"total_count\":5}");
        OpenRouterCatalog.Page p2 = OpenRouterCatalog.page(noLink, a1);
        check(OpenRouterCatalog.after(p2, a1, 0, new java.util.HashSet<>()).endsWith("offset=2"), "no link but more by the total: the next offset");
        // Only the model list's own next page is followed: another host or another OpenRouter API is not (OpenRouter: decisions only).
        for (String elsewhere : List.of("https://example.com/api/v1/models?offset=1", "/api/v1/chat/completions?x=1", "https://openrouter.ai/api/alpha/extractions?offset=1", "https://openrouter.ai.evil.com/api/v1/models?offset=1")) {
            JSONObject away = new JSONObject().put("data", new JSONArray().put(chat)).put("total_count", 3).put("links", new JSONObject().put("next", elsewhere));
            OpenRouterCatalog.Page pa = OpenRouterCatalog.page(away, a1);
            check(pa.next().isEmpty(), "not followed: " + elsewhere);
            same(OpenRouterCatalog.MODELS + "?output_modalities=all&limit=1000&offset=1", OpenRouterCatalog.after(pa, a1, 0, new java.util.HashSet<>()), "the list's own next offset instead");
        }
        JSONObject empty = new JSONObject("{\"data\":[],\"total_count\":5,\"links\":{\"next\":\"/api/v1/models?offset=9\"}}");
        check(OpenRouterCatalog.after(OpenRouterCatalog.page(empty, a1), a1, 0, new java.util.HashSet<>()).isEmpty(), "an empty page ends it");
        // An alias.
        OpenRouterCatalog.Model alias = OpenRouterCatalog.model(new JSONObject("{\"id\":\"~typesafe/jev-latest\",\"name\":\"TypeSafe: Jev (latest)\",\"alias_target\":{\"slug\":\"typesafe/jev-1.14\"},"
            + "\"architecture\":{\"input_modalities\":[\"text\",\"image\"],\"output_modalities\":[\"decisions\"]},\"pricing\":{\"prompt\":\"0.0000003\",\"completion\":\"0\"}}"));
        check(alias.alias() && "typesafe/jev-1.14".equals(alias.aliasOf()), "an alias and its target");
    }
    // ── OpenRouter's real answer (2026-12-08, public, no key) ──────────────────────────────────────────────────────────────────
    static void live() throws Exception {
        JSONObject snap = new JSONObject(Files.readString(Path.of("tools/fixtures/openrouter/live_20261208.json")));
        List<OpenRouterCatalog.Model> all = OpenRouterCatalog.page(snap.getJSONObject("all"), OpenRouterCatalog.url(OpenRouterCatalog.ALL, 0)).models();
        OpenRouterCatalog.Page decPage = OpenRouterCatalog.page(snap.getJSONObject("decisions"), OpenRouterCatalog.url(OpenRouterCatalog.DECISIONS, 0));
        List<OpenRouterCatalog.Model> dec = decPage.models(), ext = OpenRouterCatalog.page(snap.getJSONObject("extractions"), "").models();
        same(58, all.size(), "the trimmed every-model read");
        same(47, dec.size(), "47 models serve /api/alpha/decisions");
        same(47, decPage.total(), "OpenRouter's total said");
        same("", decPage.next(), "one page (links.next null)");
        same(12, ext.size(), "12 serve extractions");
        List<OpenRouterCatalog.Model> kept = OpenRouterCatalog.together(all, dec, ext);
        same(58, kept.size(), "put together: no model twice");
        same(47L, kept.stream().filter(OpenRouterCatalog.Model::decision).count(), "the decision models are the ones that serve decisions");
        // cloudflare/clairic outputs decisions but serves only extractions: never sent to /api/alpha/decisions.
        OpenRouterCatalog.Model clairic = byId(kept, "cloudflare/clairic");
        check(clairic.output().contains("decisions"), "clairic outputs decisions");
        check(!clairic.decision(), "but is no decision model (it serves only /api/alpha/extractions)");
        check(clairic.extraction(), "it is an extraction model");
        check(!OpenRouterCatalog.model(snap.getJSONObject("all").getJSONArray("data").getJSONObject(indexOf(snap, "cloudflare/clairic"))).decision(), "read alone too");
        for (OpenRouterCatalog.Model m : dec) check(byId(kept, m.id()).decision() && !byId(kept, m.id()).chat(), m.id() + " decision, no chat");
        // Both: the Liquid d1.2 family, Perplexity's free deciders.
        for (String both : List.of("liquid/d1.2-ultra", "liquid/d1.2", "perplexity/pplx-decider-v1.3:free", "antdigital/lingdt-decision-fast-1.0:free"))
            check(byId(kept, both).decision() && byId(kept, both).extraction(), both + " serves both");
        // Aliases point at a build.
        same("liquid/d1.3-ultra", byId(kept, "~liquid/d1-ultra-latest").aliasOf(), "~liquid/d1-ultra-latest → d1.3-ultra");
        same("liquid/d1.2", byId(kept, "~liquid/d1-latest").aliasOf(), "~liquid/d1-latest → d1.2");
        check(byId(kept, "~typesafe/jev-latest").alias(), "an alias");
        // Free: every price 0 or ":free"; parallel/decisions-fast lists 0 for tokens and $0.001 a request: not free.
        List<String> free = new ArrayList<>();
        for (OpenRouterCatalog.Model m : kept) if (m.decision() && m.free()) free.add(m.id());
        same(List.of("antdigital/lingdt-decision-fast-1.0:free", "perplexity/pplx-decider-flash-v1.3:free", "perplexity/pplx-decider-v1.3:free",
            "~perplexity/pplx-decider-flash-latest:free", "~perplexity/pplx-decider-latest:free", "respan/span-01-lite", "respan/span-01-lite:free"), free, "the free decision models");
        OpenRouterCatalog.Model parallel = byId(kept, "parallel/decisions-fast");
        check(!parallel.free(), "a price a request is a price");
        same("요청당 $0.001", OpenRouterCatalog.price(parallel), "said as a request's price, not $0");
        same(0.001, OpenRouterCatalog.perCall(parallel, OpenRouterCatalog.CALL_TOKENS), "a call: the request's price");
        same("$0.042 / 100만 입력", OpenRouterCatalog.price(byId(kept, "liquid/d1.3-ultra")), "d1.3-ultra's price");
        check(Math.abs(OpenRouterCatalog.perCall(byId(kept, "liquid/d1.3-ultra"), 2000) - 0.000084) < 1e-12, "2,000 input tokens of d1.3-ultra");
        same("무료", OpenRouterCatalog.price(byId(kept, "respan/span-01-lite")), "0 and 0 and nothing else: free");
        // A price past a size (overrides) is a price; routers (-1) are neither free nor decision models.
        OpenRouterCatalog.Model astra = byId(kept, "openai/gpt-6.2-astra-pro");
        check(astra.prices().containsKey("overrides") && astra.prices().get("overrides") > astra.prompt(), "the override price kept as its highest");
        for (String r : List.of("openrouter/auto", "typesafe/jev-router")) { check(!byId(kept, r).free() && !byId(kept, r).decision(), r + ": a router"); same("가격 바뀜(라우터)", OpenRouterCatalog.price(byId(kept, r)), r + " said"); }
        same(76.0, byId(kept, "liquid/d1.3-ultra").decisionIndex(), "d1.3-ultra's decision index");
        check(Double.isNaN(byId(kept, "baseten/bison-1").decisionIndex()), "none said: unknown");
        // The direct twins on OpenRouter.
        same(DecisionChoice.GEMINI, DecisionRegistry.directOf("google/gemini-decision-1"), "Gemini's twin is listed");
        same(DecisionChoice.GPT, DecisionRegistry.directOf("openai/gpt-6-luna-decisions"), "GPT's twin is listed");
        same(DecisionChoice.LIQUID, DecisionRegistry.directOf("liquid/d1.3-ultra"), "Liquid's twin is listed");
        // Candidates: no alias, and never the app's own three (준: "지피티 제미나이 리퀴드는 그걸 쓰고 나머지는 오픈라우터꺼"), key or not.
        List<OpenRouterCatalog.Model> keys = DecisionRegistry.candidates(kept);
        same(47, keys.size(), "all active Decision endpoints");
        for (String twin : List.of("google/gemini-decision-1", "openai/gpt-6-luna-decisions", "liquid/d1.3-ultra"))
            check(keys.stream().anyMatch(m -> m.id().equals(twin)), twin + " is routable");
        check(keys.stream().anyMatch(m -> m.id().equals("liquid/d1.2-ultra")), "Liquid's other builds are OpenRouter's");
        // A twin pinned (by an older menu) is not used through OpenRouter: none, said.
        DecisionRegistry.Pick pinnedTwin = DecisionRegistry.pick(DecisionRegistry.PINNED, "liquid/d1.3-ultra", keys, List.of(), Map.of(), true, false);
        check("liquid/d1.3-ultra".equals(pinnedTwin.id()), "a pinned twin: none · " + pinnedTwin.why());
        same("typesafe/jev-1.14", DecisionRegistry.pick(DecisionRegistry.PINNED, "typesafe/jev-1.14", keys, List.of(), Map.of(), true, false).id(), "another pinned model kept");
        // The menu's order: the best known first, then the cheaper.
        List<OpenRouterCatalog.Model> menu = DecisionRegistry.byQuality(keys, Map.of());
        same(47, menu.size(), "every one listed");
        same("liquid/d1.3-ultra", menu.get(0).id(), "includes the direct twin");
        check(menu.get(1).decisionIndex() <= menu.get(0).decisionIndex(), "sorted index");
        check(Double.isNaN(menu.get(menu.size() - 1).decisionIndex()), "unknown last");
        same("$0.042/M", DecisionRegistry.shortPrice(byId(kept, "liquid/d1.2-ultra")), "short price");
        same("무료", DecisionRegistry.shortPrice(byId(kept, "perplexity/pplx-decider-v1.3:free")), "free");
        same("$0.10/M", DecisionRegistry.shortPrice(byId(kept, "baseten/mammoth-1")), "0.0000001 a token: $0.10, not $0.0999… or $0.1");
        same("요청당 $0.001", DecisionRegistry.shortPrice(parallel), "a request's price");
        // The modes on the real list (pictures go with the calls).
        same("liquid/d1.3-ultra", DecisionRegistry.pick(DecisionRegistry.AUTO, "", keys, List.of(), Map.of(), true, false).id(), "자동: d1.2-ultra (d1.3 goes direct)");
        same("liquid/d1.3-ultra", DecisionRegistry.pick(DecisionRegistry.BEST, "", keys, List.of(), Map.of(), true, false).id(), "성능 우선");
        same("perplexity/pplx-decider-v1.3:free", DecisionRegistry.pick(DecisionRegistry.FREE_ONLY, "", keys, List.of(), Map.of(), true, false).id(), "무료만: Perplexity's free decider (70, reads images)");
        same("perplexity/pplx-decider-v1.3:free", DecisionRegistry.pick(DecisionRegistry.FREE_FIRST, "", keys, List.of(), Map.of(), true, false).id(), "무료 우선");
        check(!DecisionRegistry.pick(DecisionRegistry.FREE_ONLY, "", keys, List.of(), Map.of(), true, false).id().equals("parallel/decisions-fast"), "a request's price is never 무료만");
        same("perplexity/pplx-decider-v1.3:free", DecisionRegistry.pick(DecisionRegistry.FREE_ONLY, "", keys, List.of(), Map.of(), false, false).id(), "무료만 without a picture: still the best known free one");
        // A sync of it: the first one line, with its counts; the same again adds nothing.
        OpenRouterCatalog.Kept k1 = OpenRouterCatalog.synced(OpenRouterCatalog.Kept.none(), kept, 1_796_000_000_000L);
        check(k1.changes().get(0).said().contains("모델 58개 (디시전 47개)"), "the first sync's line · " + k1.changes().get(0).said());
        same(1, OpenRouterCatalog.synced(k1, kept, 1_796_000_100_000L).changes().size(), "idempotent on the real list");
        // Round trip as kept on the phone.
        for (OpenRouterCatalog.Model m : kept) {
            OpenRouterCatalog.Model back = OpenRouterCatalog.kept(OpenRouterCatalog.json(m));
            check(back.decision() == m.decision() && back.extraction() == m.extraction() && back.free() == m.free() && back.prices().equals(m.prices()), m.id() + " kept as read");
        }
    }
    private static int indexOf(JSONObject snap, String id) {
        JSONArray a = snap.getJSONObject("all").getJSONArray("data");
        for (int i = 0; i < a.length(); i++) if (a.getJSONObject(i).getString("id").equals(id)) return i;
        throw new AssertionError("no " + id);
    }
    static OpenRouterCatalog.Model byId(List<OpenRouterCatalog.Model> list, String id) {
        for (OpenRouterCatalog.Model m : list) if (m.id().equals(id)) return m;
        throw new AssertionError("no " + id);
    }

    // ── syncs ────────────────────────────────────────────────────────────────────────────────────────────────────────────────
    static void syncs() throws Exception {
        long day = 86_400_000L, t0 = 1_796_000_000_000L;
        List<OpenRouterCatalog.Model> fresh = OpenRouterCatalog.page(fixture(), "").models();
        OpenRouterCatalog.Kept k0 = OpenRouterCatalog.Kept.none();
        check(OpenRouterCatalog.due(k0, 6 * 3_600_000L, t0), "never synced: due");
        check(!OpenRouterCatalog.due(k0, 0, t0), "auto off: never due by itself");
        OpenRouterCatalog.Kept k1 = OpenRouterCatalog.synced(k0, fresh, t0);
        same(1, k1.changes().size(), "the first sync is one line");
        check(k1.changes().get(0).said().contains("모델 6개 (디시전 6개)"), "with its counts");
        same(t0, k1.firstAt(), "the first sync's time");
        for (OpenRouterCatalog.Model m : k1.models()) same(t0, m.firstSeen(), "first seen now");
        // The same list again: nothing changes (idempotent).
        OpenRouterCatalog.Kept again = OpenRouterCatalog.synced(k1, fresh, t0 + day);
        same(1, again.changes().size(), "a sync that found nothing new adds no line");
        same(k1.models().size(), again.models().size(), "the same models");
        for (OpenRouterCatalog.Model m : again.models()) same(t0, m.firstSeen(), "first sight carried over");
        // Round trip as kept on the phone.
        OpenRouterCatalog.Kept read = OpenRouterCatalog.kept(OpenRouterCatalog.json(again).toString());
        same(again.models().size(), read.models().size(), "kept models read back");
        same(OpenRouterCatalog.json(again).toString(), OpenRouterCatalog.json(read).toString(), "the same after a round trip");
        same(0, OpenRouterCatalog.kept("{broken").models().size(), "a broken file reads as nothing (the sync starts again)");
        // A later sync: a new model, a price change, a model gone, an alias moved, free and paid.
        List<OpenRouterCatalog.Model> later = new ArrayList<>();
        for (OpenRouterCatalog.Model m : fresh) {
            if (m.id().equals("baseten/groundhog-1")) continue;   // gone
            if (m.id().equals("baseten/bison-1")) { Map<String, Double> p = new LinkedHashMap<>(m.prices()); p.put("prompt", 0.00000005); later.add(copy(m, p, m.aliasOf())); continue; }
            if (m.id().equals("cloudflare/clef-omni")) { Map<String, Double> p = new LinkedHashMap<>(); p.put("prompt", 0.0); p.put("completion", 0.0); later.add(copy(m, p, m.aliasOf())); continue; }
            later.add(m);
        }
        OpenRouterCatalog.Model jev = OpenRouterCatalog.model(new JSONObject("{\"id\":\"~typesafe/jev-latest\",\"name\":\"TypeSafe: Jev (latest)\",\"alias_target\":{\"slug\":\"typesafe/jev-1.14\"},"
            + "\"created\":" + ((t0 + 2 * day) / 1000) + ",\"architecture\":{\"input_modalities\":[\"text\",\"image\"],\"output_modalities\":[\"decisions\"]},\"pricing\":{\"prompt\":\"0.0000003\",\"completion\":\"0\"}}"));
        later.add(jev);
        OpenRouterCatalog.Kept k2 = OpenRouterCatalog.synced(again, later, t0 + 2 * day);
        Map<String, String> kinds = new HashMap<>();
        for (OpenRouterCatalog.Change c : k2.changes()) if (c.at() == t0 + 2 * day) kinds.put(c.id(), c.kind());
        same("new", kinds.get("~typesafe/jev-latest"), "a new model");
        same("price", kinds.get("baseten/bison-1"), "a price change");
        same("free", kinds.get("cloudflare/clef-omni"), "became free");
        same("gone", kinds.get("baseten/groundhog-1"), "left the catalog");
        check(k2.byId("baseten/groundhog-1").gone(), "kept as gone");
        check(OpenRouterCatalog.fresh(k2.byId("~typesafe/jev-latest"), k2.firstAt(), t0 + 3 * day), "a new model is 신규");
        check(!OpenRouterCatalog.fresh(k2.byId("baseten/bison-1"), k2.firstAt(), t0 + 3 * day) || byId(fresh, "baseten/bison-1").created() * 1000 > t0 - OpenRouterCatalog.NEW_MS, "a model from the first sync is not 신규 by its first sight");
        // The alias moves; the gone one comes back; then paid again.
        List<OpenRouterCatalog.Model> third = new ArrayList<>(later);
        third.set(third.size() - 1, copy(jev, jev.prices(), "typesafe/jev-1.15"));
        third.add(byId(fresh, "baseten/groundhog-1"));
        for (int i = 0; i < third.size(); i++) if (third.get(i).id().equals("cloudflare/clef-omni")) third.set(i, byId(fresh, "cloudflare/clef-omni"));
        OpenRouterCatalog.Kept k3 = OpenRouterCatalog.synced(k2, third, t0 + 3 * day);
        kinds.clear();
        for (OpenRouterCatalog.Change c : k3.changes()) if (c.at() == t0 + 3 * day) kinds.put(c.id(), c.kind());
        same("alias", kinds.get("~typesafe/jev-latest"), "an alias that points elsewhere (re-evaluated)");
        same("back", kinds.get("baseten/groundhog-1"), "back in the catalog");
        same("paid", kinds.get("cloudflare/clef-omni"), "free no more");
        check(!k3.byId("baseten/groundhog-1").gone(), "not gone any more");
        // A gone model is kept 30 days, then dropped.
        OpenRouterCatalog.Kept k4 = OpenRouterCatalog.synced(k2, later, t0 + 2 * day + OpenRouterCatalog.GONE_KEPT_MS + day);
        check(k4.byId("baseten/groundhog-1") == null, "gone 30 days: dropped");
        // A failed sync keeps the last good list, with why.
        OpenRouterCatalog.Kept failed = OpenRouterCatalog.failed(k3, "HTTP 503", t0 + 4 * day);
        same(k3.models().size(), failed.models().size(), "the last good list kept");
        same(k3.syncedAt(), failed.syncedAt(), "the last good time kept");
        same("HTTP 503", failed.error(), "why");
        // Change lines are kept to CHANGES_KEPT.
        OpenRouterCatalog.Kept many = k3;
        for (int i = 0; i < 400; i++) {
            List<OpenRouterCatalog.Model> flip = new ArrayList<>();
            for (OpenRouterCatalog.Model m : third) { Map<String, Double> p = new LinkedHashMap<>(m.prices()); p.put("prompt", 0.0000001 * (i % 2 + 1)); flip.add(copy(m, p, m.aliasOf())); }
            many = OpenRouterCatalog.synced(many, flip, t0 + (5 + i) * day);
        }
        same(OpenRouterCatalog.CHANGES_KEPT, many.changes().size(), "change history capped");
    }
    static OpenRouterCatalog.Model copy(OpenRouterCatalog.Model m, Map<String, Double> prices, String alias) {
        return new OpenRouterCatalog.Model(m.id(), m.canonical(), m.name(), m.created(), m.description(), m.context(), m.input(), m.output(), m.endpoints(),
            prices, alias, m.expires(), m.decisionIndex(), m.decision(), m.extraction(), 0, 0);
    }

    // ── one list, and OpenRouter 디시전's pick ─────────────────────────────────────────────────────────────────────────────────
    static void registry() throws Exception {
        same("gpt-6-luna", DecisionRegistry.base("openai/gpt-6-luna-decisions"), "base of GPT-6 Luna Decisions");
        same("d1.2-ultra", DecisionRegistry.base("liquid/d1.2-ultra-20261116"), "a date stamp off");
        same(DecisionChoice.GEMINI, DecisionRegistry.directOf("google/gemini-decision-1"), "Gemini 디시전's twin");
        same(DecisionChoice.GPT, DecisionRegistry.directOf("openai/gpt-6-luna-decisions"), "GPT 디시전's twin");
        same(DecisionChoice.LIQUID, DecisionRegistry.directOf("liquid/d1.3-ultra"), "Liquid 디시전's twin");
        same("", DecisionRegistry.directOf("liquid/d1.2-ultra"), "another Liquid model is its own");
        same("", DecisionRegistry.directOf("microsoft/microsoft-decision-1.1"), "Microsoft's is OpenRouter's only");
        List<OpenRouterCatalog.Model> models = OpenRouterCatalog.page(fixture(), "").models();
        // One row a model: the direct three first, Gemini's with its OpenRouter twin.
        List<DecisionRegistry.Row> rows = DecisionRegistry.rows(models);
        same(DecisionChoice.GEMINI, rows.get(0).key(), "Gemini 디시전 first");
        check(rows.get(0).openrouter() != null, "direct only: no OpenRouter path on it");
        same(3 + 5, rows.size(), "three direct and the five others (Gemini's twin is not a row)");
        long gems = rows.stream().filter(r -> r.openrouter() != null && r.openrouter().id().equals("google/gemini-decision-1")).count();
        same(1L, gems, "one row for both endpoints");
        // Candidates: Gemini's twin never (it goes direct), with the key or without.
        List<OpenRouterCatalog.Model> withKey = DecisionRegistry.candidates(models);
        check(withKey.stream().anyMatch(m -> m.id().equals("google/gemini-decision-1")), "the direct path only");
        same(6, withKey.size(), "six transports");
        // 자동: the best known quality (Microsoft 67.8 ≈ Gemini 66 in one 5-point band → the cheaper), images first.
        DecisionRegistry.Pick auto = DecisionRegistry.pick(DecisionRegistry.AUTO, "", withKey, List.of(), Map.of(), true, false);
        same("microsoft/microsoft-decision-1.1", auto.id(), "자동: Microsoft (index 67.8, $0.042)");
        check(auto.why().contains("외부 지수 67.8"), "said as an outside index: " + auto.why());

        // 성능 우선: the exact index.
        same("microsoft/microsoft-decision-1.1", DecisionRegistry.pick(DecisionRegistry.BEST, "", models, List.of(), Map.of(), true, false).id(), "성능 우선");
        // This phone's 디시전 테스트 beats the outside index.
        Map<String, DecisionRegistry.Bench> bench = new HashMap<>();
        bench.put("baseten/bison-1", new DecisionRegistry.Bench(10, 10, 600, 0.001, 1));
        same("baseten/bison-1", DecisionRegistry.pick(DecisionRegistry.BEST, "", models, List.of(), bench, true, false).id(), "a 10/10 test on this phone first");
        check(DecisionRegistry.pick(DecisionRegistry.BEST, "", models, List.of(), bench, true, false).why().contains("테스트 10/10"), "said as this phone's test");
        // 검증 완료만: only passed models when any passed.
        same("baseten/bison-1", DecisionRegistry.pick(DecisionRegistry.AUTO, "", models, List.of(), bench, true, true).id(), "verified only");
        // 무료만: none free → none, said.
        DecisionRegistry.Pick freeOnly = DecisionRegistry.pick(DecisionRegistry.FREE_ONLY, "", models, List.of(), Map.of(), true, false);
        check(freeOnly.none() && freeOnly.why().contains("무료"), "no free decision model: none");
        // 무료 우선 with one free.
        List<OpenRouterCatalog.Model> withFree = new ArrayList<>(models);
        Map<String, Double> zero = new LinkedHashMap<>(); zero.put("prompt", 0.0); zero.put("completion", 0.0);
        withFree.set(0, copy(byId(models, "baseten/groundhog-1"), zero, ""));
        same("baseten/groundhog-1", DecisionRegistry.pick(DecisionRegistry.FREE_FIRST, "", withFree, List.of(), Map.of(), true, false).id(), "무료 우선");
        same("baseten/groundhog-1", DecisionRegistry.pick(DecisionRegistry.FREE_ONLY, "", withFree, List.of(), Map.of(), true, false).id(), "무료만");
        // A model that slipped on its last calls goes last; it comes back when it answers again.
        List<DecisionStats.Call> calls = new ArrayList<>();
        for (int i = 0; i < 10; i++) calls.add(call(i, "microsoft/microsoft-decision-1.1", i % 2 == 0 ? 900 : 0, i % 2 == 0));
        List<DecisionStats.Stat> st = DecisionStats.stats(calls, 0);
        check(DecisionStats.of(st, DecisionRegistry.OPENROUTER, "microsoft/microsoft-decision-1.1").slipped(), "five of ten failed: slipped");
        same("google/gemini-decision-1", DecisionRegistry.pick(DecisionRegistry.AUTO, "", models, st, Map.of(), true, false).id(), "a slipped model goes last");
        for (int i = 10; i < 16; i++) calls.add(call(i, "microsoft/microsoft-decision-1.1", 800, true));
        st = DecisionStats.stats(calls, 0);
        same("microsoft/microsoft-decision-1.1", DecisionRegistry.pick(DecisionRegistry.AUTO, "", models, st, Map.of(), true, false).id(), "back when it answers again");
        // 속도 우선: this phone's own times; unmeasured by price.
        List<DecisionStats.Call> timed = new ArrayList<>();
        for (int i = 0; i < 4; i++) { timed.add(call(i, "cloudflare/clef-omni", 300, true)); timed.add(call(i, "google/gemini-decision-1", 1200, true)); }
        same("cloudflare/clef-omni", DecisionRegistry.pick(DecisionRegistry.FAST, "", models, DecisionStats.stats(timed, 0), Map.of(), true, false).id(), "속도 우선: the fastest measured");
        same("baseten/groundhog-1", DecisionRegistry.pick(DecisionRegistry.FAST, "", models, List.of(), Map.of(), true, false).id(), "nothing measured: the cheapest ($0.035)");
        // 직접 고름: 준's model, whatever happens to it.
        DecisionRegistry.Pick pinned = DecisionRegistry.pick(DecisionRegistry.PINNED, "heygen/heygen-decision-1", models, st, Map.of(), true, false);
        same("heygen/heygen-decision-1", pinned.id(), "pinned");
        DecisionRegistry.Pick pinnedGone = DecisionRegistry.pick(DecisionRegistry.PINNED, "typesafe/jev-1.13", models, st, Map.of(), true, false);
        check(pinnedGone.none(), "missing pinned model cannot dispatch");
        check(pinnedGone.model() == null, "and said not listed");
        check(DecisionRegistry.pick(DecisionRegistry.PINNED, "", models, st, Map.of(), true, false).none(), "pinned with nothing chosen: none");
        // Aliases are not picked by themselves.
        List<OpenRouterCatalog.Model> withAlias = new ArrayList<>(models);
        withAlias.add(OpenRouterCatalog.model(new JSONObject("{\"id\":\"~x/cheap-latest\",\"alias_target\":{\"slug\":\"x/cheap-1\"},\"architecture\":{\"input_modalities\":[\"text\",\"image\"],\"output_modalities\":[\"decisions\"]},\"pricing\":{\"prompt\":\"0\",\"completion\":\"0\"}}")));
        check(DecisionRegistry.candidates(withAlias).stream().anyMatch(OpenRouterCatalog.Model::alias), "an alias is never picked by itself");
        same(DecisionRegistry.AUTO, DecisionRegistry.mode("whatever"), "an unknown mode is 자동");
    }
    static DecisionStats.Call call(int i, String model, long ms, boolean ok) {
        return new DecisionStats.Call(1_000L * i, DecisionStats.VOICE_CONTROL, DecisionRegistry.OPENROUTER, model, ok ? model + "-20261117" : "", "", ms, ok, ok ? "" : "HTTP 503",
            ok ? 0.9 : Double.NaN, true, ok ? 0.00005 : Double.NaN);
    }

    // ── this phone's counts ──────────────────────────────────────────────────────────────────────────────────────────────────
    static void stats() {
        List<DecisionStats.Call> calls = new ArrayList<>();
        long[] times = {400, 500, 600, 700, 800, 900, 1000, 1100, 1200, 3000};
        for (int i = 0; i < times.length; i++) calls.add(new DecisionStats.Call(i * 1000L, DecisionStats.VOICE_CONTROL, DecisionChoice.GEMINI, DecisionPhone.MODEL, "", "", times[i], true, "", i < 8 ? 0.9 : 0.4, true, Double.NaN));
        calls.add(new DecisionStats.Call(11_000, DecisionStats.PHONE, DecisionChoice.GEMINI, DecisionPhone.MODEL, "", "", 8000, false, "timeout", Double.NaN, false, Double.NaN));
        DecisionStats.Stat s = DecisionStats.stats(calls, 0).get(0);
        same(11, s.calls(), "calls");
        same(10, s.answered(), "answered");
        same(800L, s.p50(), "median of the answered times");
        same(3000L, s.p95(), "95th percentile");
        same(8, s.confident(), "answers at 0.55 or more");
        check(Double.isNaN(s.cost()), "Gemini says no cost: none, not 0");
        same("timeout", s.lastError(), "the last error");
        check(!s.slipped(), "one failure of the last ten is no slip");
        same("11번 · 답 91% · 800ms(느릴 때 3.0초)", DecisionStats.line(s), "the row's line");
        // Only since.
        same(1, DecisionStats.stats(calls, 11_000).get(0).calls(), "only calls since");
        // Round trip, a broken line skipped.
        StringBuilder text = new StringBuilder();
        for (DecisionStats.Call c : calls) text.append(DecisionStats.json(c)).append('\n');
        text.append("{broken\n");
        same(calls.size(), DecisionStats.read(text.toString()).size(), "read back, the broken line skipped");
        same(DecisionStats.json(calls.get(3)).toString(), DecisionStats.json(DecisionStats.read(text.toString()).get(3)).toString(), "the same line");
        // Cost by where it came from, only what was said.
        List<DecisionStats.Call> paid = List.of(
            new DecisionStats.Call(1, DecisionStats.VOICE_CONTROL, DecisionRegistry.OPENROUTER, "x/a", "", "", 500, true, "", 0.9, false, 0.0001),
            new DecisionStats.Call(2, DecisionStats.PHONE, DecisionRegistry.OPENROUTER, "x/a", "", "", 500, true, "", 0.9, false, 0.0002),
            new DecisionStats.Call(3, DecisionStats.PHONE, DecisionRegistry.OPENROUTER, "x/a", "", "", 500, true, "", 0.9, false, Double.NaN));
        Map<String, Double> by = DecisionStats.costByWhere(paid, 0);
        same(0.0001, by.get(DecisionStats.VOICE_CONTROL), "음성조작's cost");
        same(0.0002, by.get(DecisionStats.PHONE), "폰 조작's cost (the unsaid one not counted)");
        // The highest confidence of an answer; the move's when there is one.
        JSONObject ans = new JSONObject("{\"answers\":{\"next\":{\"choice\":\"a\",\"confidence\":0.6},\"heard\":{\"choice\":\"order\",\"confidence\":0.95}}}");
        same(0.95, DecisionStats.confidence(ans), "highest");
        same(0.6, DecisionStats.moveConfidence(ans), "the move's");
        check(Double.isNaN(DecisionStats.confidence(new JSONObject("{\"answers\":{}}"))), "none: NaN");
        // A 디시전 테스트 call is not counted as use.
        List<DecisionStats.Call> withBench = new ArrayList<>(calls);
        withBench.add(new DecisionStats.Call(20_000, DecisionStats.BENCH, DecisionChoice.GEMINI, DecisionPhone.MODEL, "", "", 100, true, "", 0.9, false, Double.NaN));
        same(11, DecisionStats.stats(withBench, 0).get(0).calls(), "tests are not use");
    }
}
