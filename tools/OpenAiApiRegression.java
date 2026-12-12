package dev.jun.gyeot.core;

import java.util.List;
import org.json.JSONArray;
import org.json.JSONObject;

/**
 * OpenAI API as its own AI (WorkBook.OPENAI; 준: "구독으로 쓰는것과 api로 쓰는건 구분해줘", "제미나이 api와 안티그래비티 구분하듯이",
 * "구독에 없는 모델 위주로 gpt api모델 구성하자"): its list puts the models ChatGPT's plan lacks first and marks the plan's
 * (OpenAiApiModels), folds a dated snapshot beside its plain name, names an id it gets no name for; it is a GPT for the labels
 * and the judge but never on an automatic team; it is paid on the key (Prices); it is said "api"; an old GPT id under it moves
 * on as under ChatGPT. Run by tools/build.py.
 */
public final class OpenAiApiRegression {
    private static int checks;
    private static void check(boolean yes, String message) { if (!yes) throw new AssertionError(message); checks++; }

    public static void main(String[] args) throws Exception {
        list();
        names();
        engine();
        team();
        prices();
        spoken();
        System.out.println("OpenAiApiRegression: " + checks + " checks passed");
    }

    private static JSONArray ids(String... ids) throws Exception {
        JSONArray out = new JSONArray();
        for (String id : ids) out.put(new JSONObject().put("id", id));
        return out;
    }
    private static String order(JSONArray list) {
        StringBuilder b = new StringBuilder();
        for (int i = 0; i < list.length(); i++) b.append(i == 0 ? "" : ",").append(list.optJSONObject(i).optString("id")).append(list.optJSONObject(i).optBoolean("inPlan") ? "*" : "");
        return b.toString();
    }

    /** The API's own first in its order, the plan's after marked, snapshots folded; the lists given are not changed. */
    private static void list() throws Exception {
        JSONArray api = ids("gpt-6.1-sol", "gpt-6-luna", "gpt-6.1-sol-2026-09-15", "gpt-6.1-sol-pro", "gpt-6.1-terra", "o4-mini", "gpt-6.1-codex-mini-2026-10-01");
        JSONArray plan = ids("gpt-6.1-sol", "gpt-6.1-terra");
        JSONArray ordered = OpenAiApiModels.ordered(api, plan);
        check("gpt-6-luna,gpt-6.1-sol-pro,o4-mini,gpt-6.1-codex-mini-2026-10-01,gpt-6.1-sol*,gpt-6.1-terra*".equals(order(ordered)), "order · " + order(ordered));
        check(OpenAiApiModels.apiOnly(ordered) == 4, "four the plan lacks");
        check(OpenAiApiModels.inPlan(ordered, "gpt-6.1-sol") && !OpenAiApiModels.inPlan(ordered, "gpt-6-luna") && !OpenAiApiModels.inPlan(ordered, "none"), "inPlan");
        check(api.length() == 7 && !api.optJSONObject(0).has("inPlan"), "the API's list untouched");
        // A snapshot alone (no plain name) stays: it is the only row of that model.
        check(order(OpenAiApiModels.ordered(ids("gpt-6.1-codex-mini-2026-10-01"), new JSONArray())).equals("gpt-6.1-codex-mini-2026-10-01"), "a lone snapshot kept");
        // The plan's slug in another case, or the plan's snapshot, is the API's model.
        check(order(OpenAiApiModels.ordered(ids("gpt-6.1-sol"), ids("GPT-6.1-Sol-2026-09-15"))).equals("gpt-6.1-sol*"), "case and date do not part one model");
        // No plan list (ChatGPT not signed in): nothing is the plan's, the API's order kept.
        check(order(OpenAiApiModels.ordered(api, new JSONArray())).equals("gpt-6.1-sol,gpt-6-luna,gpt-6.1-sol-pro,gpt-6.1-terra,o4-mini,gpt-6.1-codex-mini-2026-10-01"), "no plan · " + order(OpenAiApiModels.ordered(api, new JSONArray())));
        check(OpenAiApiModels.ordered(null, null).length() == 0, "nothing given");
        // A stale mark from a copy made earlier is not kept when the plan lost the model.
        JSONArray marked = new JSONArray().put(new JSONObject().put("id", "gpt-6-luna").put("inPlan", true));
        check(!OpenAiApiModels.ordered(marked, new JSONArray()).optJSONObject(0).has("inPlan"), "an old mark dropped");
    }

    private static void names() {
        check("GPT-6 Luna".equals(OpenAiApiModels.name("gpt-6-luna")), OpenAiApiModels.name("gpt-6-luna"));
        check("GPT-6.1 Sol Pro".equals(OpenAiApiModels.name("gpt-6.1-sol-pro")), OpenAiApiModels.name("gpt-6.1-sol-pro"));
        check("GPT-6.1 Codex Mini".equals(OpenAiApiModels.name("gpt-6.1-codex-mini")), OpenAiApiModels.name("gpt-6.1-codex-mini"));
        check("o4-mini".equals(OpenAiApiModels.name("o4-mini")) && "gpt-oss".equals(OpenAiApiModels.name("gpt-oss")) && "".equals(OpenAiApiModels.name(null)), "other shapes as they are");
        // The list from /v1/models has no names: the protocol gives the readable one.
        JSONArray read = OpenAiProtocol.models(new JSONObject().put("data", new JSONArray().put(new JSONObject().put("id", "gpt-6-luna").put("object", "model"))));
        check(read.length() == 1 && "GPT-6 Luna".equals(read.optJSONObject(0).optString("name")), "named on reading · " + read);
    }

    /** A GPT where GPT matters (labels, the judge, retired ids), its own engine everywhere else. */
    private static void engine() {
        check(WorkBook.gpt(WorkBook.OPENAI) && WorkBook.gpt(WorkBook.CHATGPT) && !WorkBook.gpt(WorkBook.GROK) && !WorkBook.gpt(null), "two GPTs");
        check(WorkBook.OPENAI.equals(WorkBook.engine("openai")), "read back as itself");
        check("OpenAI API".equals(WorkBook.author(WorkBook.OPENAI)), "its name");
        check(TeamPlan.ENGINES.contains(WorkBook.OPENAI) && TeamPlan.ENGINES.indexOf(WorkBook.OPENAI) == TeamPlan.ENGINES.size() - 1, "listed last");
        check(OpenAiDecisions.isDecision(WorkBook.OPENAI, OpenAiDecisions.MODEL_ID) && !OpenAiDecisions.isDecision(WorkBook.OPENAI, "gpt-6-luna"), "its judge");
        check(ModelIds.retired(WorkBook.OPENAI, "gpt-5.4") && !ModelIds.retired(WorkBook.OPENAI, "gpt-6-luna"), "old GPTs retired under it too");
        check(!ModelIds.current(WorkBook.OPENAI, "gpt-5.2").equals("gpt-5.2") && ModelIds.current(WorkBook.OPENAI, "gpt-6-luna").equals("gpt-6-luna"), "moved on as under ChatGPT");
        // 준의 폰 기록: 음성조작의 판단 모델이 gpt-live-1.1이 되자 모든 명령이 "gpt-live-1.1가 답하지 못했어요". Voice models are no text choice.
        for (String voice : new String[] {"gpt-live-1.1", "gpt-live-1.1-codex", "gpt-realtime-2.1", "gpt-realtime-2.1-mini", "gpt-transcribe", "gpt-realtime-translate", "gpt-6-mini-tts", "gpt-audio-2"}) {
            check(ModelIds.voiceOnly(voice) && ModelIds.retired(WorkBook.CHATGPT, voice) && ModelIds.retired(WorkBook.OPENAI, voice), "voice model left out · " + voice);
            check(ModelIds.current(WorkBook.CHATGPT, voice).isEmpty(), "a saved voice model is no choice · " + voice);
        }
        for (String text : new String[] {"gpt-6-luna", "gpt-6.1-terra", "gpt-6.2-sol", "gpt-6.2-astra", "gpt-6.1-codex-mini", "gpt-decision", "o4-mini", "gpt-oss-120b"})
            check(!ModelIds.voiceOnly(text) && !ModelIds.retired(WorkBook.CHATGPT, text), "text model kept · " + text);
        {
            JSONObject plan = new JSONObject().put("models", new JSONArray()
                .put(new JSONObject().put("slug", "gpt-6.2-sol").put("visibility", "list"))
                .put(new JSONObject().put("slug", "gpt-live-1.1").put("visibility", "list")));
            String listed = OpenAiProtocol.models(plan).toString();
            check(listed.contains("gpt-6.2-sol") && !listed.contains("gpt-live"), "the plan's list without its voice model · " + listed);
        }
    }

    /** Never on an automatic team role: paid on the key (TeamSeats.paid keeps it off 자동; tests/ui/TeamSheetTests), put there only by the user. */
    private static void team() {
        Prices.Billing any = Prices.billing(WorkBook.OPENAI, "key", "", false, false);
        check(any != Prices.Billing.PLAN && any != Prices.Billing.FREE, "the key is never the plan or free, so 자동 never seats it");
        check(TeamPlan.ENGINES.contains(WorkBook.OPENAI), "the user may still seat it on a role");
    }

    private static void prices() {
        check(Prices.billing(WorkBook.OPENAI, "key", "gpt-6-luna", false, false) == Prices.Billing.PAID, "paid on the key");
        check(Prices.billing(WorkBook.CHATGPT, "plan", "gpt-6.1-sol", false, false) == Prices.Billing.PLAN, "the plan stays the plan");
        String tag = Prices.tag(WorkBook.OPENAI, "key", "gpt-6-luna", false, true);
        check(tag.startsWith("100만 토큰 $0.1"), "its price said · " + tag);
        check(Prices.of(OpenAiDecisions.MODEL) != null, "GPT 디시전's model priced");
    }

    /** One model offered by both GPTs: "API" said is OpenAI API's, a plain GPT the plan's; a name only the API has is the API's. */
    private static void spoken() {
        SpokenModels.Offer plan = new SpokenModels.Offer(WorkBook.CHATGPT, "gpt-6.1-sol", "GPT-6.1-Sol", List.of()),
            api = new SpokenModels.Offer(WorkBook.OPENAI, "gpt-6.1-sol", "GPT-6.1 Sol", List.of()),
            luna = new SpokenModels.Offer(WorkBook.OPENAI, "gpt-6-luna", "GPT-6 Luna", List.of());
        List<SpokenModels.Offer> offers = List.of(plan, api, luna);
        SpokenModels.Result r = SpokenModels.match("지피티 루나로 바꿔 줘", offers, plan);
        check(r.kind() == SpokenModels.Kind.CHANGED && r.offer() == luna, "luna by name · " + r.kind());
        for (String said : new String[]{"에이피아이 솔로 바꿔 줘", "GPT API 솔로 바꿔줘"}) {
            r = SpokenModels.match(said, offers, luna);
            check(r.kind() == SpokenModels.Kind.CHANGED && r.offer() == api, said + " → " + r.kind() + " " + (r.offer() == null ? "" : r.offer().engine()));
        }
        r = SpokenModels.match("지피티 솔로 바꿔 줘", offers, luna);
        check(r.kind() == SpokenModels.Kind.CHANGED && r.offer() == plan, "plain GPT is the plan's → " + r.kind() + " " + (r.offer() == null ? "" : r.offer().engine()));
    }
}
