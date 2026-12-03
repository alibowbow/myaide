package dev.jun.gyeot;

import dev.jun.gyeot.core.Fallback;
import dev.jun.gyeot.core.MainRequest;
import dev.jun.gyeot.core.Prices;
import dev.jun.gyeot.core.WorkBook;
import dev.jun.gyeot.core.radar.Agents;
import dev.jun.gyeot.core.radar.Engine;
import dev.jun.gyeot.core.radar.Events;
import dev.jun.gyeot.core.radar.Radar;
import dev.jun.gyeot.core.radar.RadarStore;
import dev.jun.gyeot.core.radar.ThemeBook;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.concurrent.CancellationException;
import java.util.concurrent.atomic.AtomicReference;
import java.util.function.BooleanSupplier;
import org.json.JSONArray;
import org.json.JSONObject;

/**
 * 메타 레이더's research roles on the AIs this app has connected (core/radar/Agents: no model is named in code). Each role goes
 * to the connected AI that can do what it needs (web search for the source-reading roles, X for the social one), free and
 * subscription first, a paid API key (Claude's key, Gemini) only when the user allowed it for the radar. A role is tried on at
 * most three AIs; the answer is read as data (Engine.absorb) and counted in the usage ledger as 메타 레이더. Blocking.
 */
final class RadarAgents {
    private RadarAgents() {}

    /** The AIs the radar may use, in no order: the main chat's model for each connected engine (Antigravity never: minutes per run). */
    static List<Agents.Option> options(AppStore store, Set<String> paidOk, RadarStore radar) {
        List<Agents.Option> out = new ArrayList<>();
        ScopedModels main = ScopedModels.main(store);
        long now = System.currentTimeMillis();
        List<JSONObject> runs = radar == null ? List.of() : radar.lines("agent_runs.jsonl");
        for (String engine : List.of(WorkBook.CHATGPT, WorkBook.GROK, WorkBook.CLAUDE, WorkBook.GEMINI, WorkBook.NIM, WorkBook.GROQ)) {
            try {
                if (!store.ready(engine)) continue;
                String model = main.model(engine);
                if (model == null || model.isBlank()) continue;
                Set<MainRequest.Option> can = MainRequest.supported(engine);
                Prices.Billing billing = Prices.billing(engine, store.usageRoute(engine), "", false, false);
                // Gemini is the user's choice only (its free tier may use what is sent); any key that bills per request too.
                boolean paid = WorkBook.GEMINI.equals(engine) || billing != Prices.Billing.PLAN && billing != Prices.Billing.FREE;
                Double share = SpareQuotas.share(store, engine, store.usageRoute(engine), now);
                int[] record = record(runs, engine);
                boolean fast = WorkBook.GROQ.equals(engine) || WorkBook.NIM.equals(engine);
                out.add(new Agents.Option(engine, model, new ScopedModels.Answer(engine, model, main, false).label(store), can.contains(MainRequest.Option.SEARCH),
                        WorkBook.GROK.equals(engine), !fast, fast, paid && !paidOk.contains(engine), share == null ? 1.0 : share,
                        record[1] == 0 ? Double.NaN : (double) record[0] / record[1], record[1]));
            } catch (RuntimeException unreadable) { /* that one is left out */ }
        }
        return out;
    }
    /** An engine's record on the radar: runs that came back with at least one sourced finding, of all its finished runs. */
    static int[] record(List<JSONObject> runs, String engine) {
        int good = 0, all = 0;
        for (JSONObject r : runs) {
            if (!engine.equals(r.optString("engine"))) continue;
            all++;
            if (r.optBoolean("ok") && r.optInt("catalysts") > 0) good++;
        }
        return new int[]{good, all};
    }

    /** What each role would go to now (the desk shows it): role → the AI's label, or why none. */
    static JSONArray routing(AppStore store, RadarStore radar, Set<String> paidOk) {
        List<Agents.Option> options = options(store, paidOk, radar);
        JSONArray out = new JSONArray();
        for (Agents.Role role : Agents.ROLES) {
            JSONObject x = new JSONObject();
            try {
                x.put("role", role.id()).put("label", role.label()).put("need", role.need().name());
                if (role.need() == Agents.Need.NONE) { x.put("by", "엔진 (AI 없이 계산)"); out.put(x); continue; }
                List<Agents.Option> ranked = Agents.rank(role, options, false);
                if (ranked.isEmpty()) x.put("by", "").put("why", why(role));
                else {
                    x.put("by", ranked.get(0).label());
                    JSONArray next = new JSONArray();
                    for (int i = 1; i < Math.min(3, ranked.size()); i++) next.put(ranked.get(i).label());
                    x.put("then", next);
                }
            } catch (org.json.JSONException ignored) { }
            out.put(x);
        }
        return out;
    }
    static String why(Agents.Role role) {
        return switch (role.need()) {
            case WEB -> "웹 검색이 되는 무료·구독 AI가 없어요 (ChatGPT·Grok·Claude 구독을 연결하거나 설정에서 유료 키를 허용)";
            case X -> "X 검색이 되는 Grok이나 웹 검색 AI가 없어요";
            default -> "연결된 무료·구독 AI가 없어요";
        };
    }

    /**
     * Runs the asks in order while stopped says no: each on the best AI for its role, then the next on a failure that another
     * AI can help with (never a stop or a content refusal). Each answer, or the last failure, is logged. Returns how many answered.
     */
    static int research(AppStore store, RadarStore radar, Radar.Run run, List<Events.Ask> asks, Set<String> paidOk, BooleanSupplier stopped,
                        java.util.function.Consumer<String> doing) {
        int answered = 0;
        List<Agents.Option> options = options(store, paidOk, radar);
        for (Events.Ask ask : asks) {
            if (stopped.getAsBoolean()) break;
            Agents.Role role = Agents.role(ask.role());
            if (role == null || role.need() == Agents.Need.NONE) continue;
            List<Agents.Option> ranked = Agents.rank(role, options, false);
            if (ranked.isEmpty()) continue;
            long now = System.currentTimeMillis();
            ThemeBook book = radar.themes(now);
            String instructions = Agents.instructions(role), input = Engine.brief(ask, role, run, book, now);
            Exception last = null; Agents.Option lastBy = null;
            for (int i = 0; i < Math.min(3, ranked.size()); i++) {
                if (stopped.getAsBoolean()) return answered;
                Agents.Option by = ranked.get(i); lastBy = by;
                doing.accept(role.label() + " · " + by.label());
                try {
                    Answer a = ask(store, by, role, instructions, input, stopped);
                    Engine.absorb(radar, ask, a.text, a.sources, by.engine(), by.label(), System.currentTimeMillis());
                    answered++; last = null;
                    break;
                } catch (Exception e) {
                    if (stopped.getAsBoolean() || Fallback.cancelled(e)) return answered;
                    last = e;
                    if (Fallback.refused(e)) break;
                }
            }
            if (last != null && lastBy != null) {
                try { Engine.failed(radar, ask, lastBy.engine(), lastBy.label(), last.getMessage() == null ? last.getClass().getSimpleName() : last.getMessage(), System.currentTimeMillis()); }
                catch (Exception unsaved) { /* asked again next time */ }
            }
        }
        return answered;
    }

    record Answer(String text, JSONArray sources) {}
    /** One request: Grok with web and X search for the social role, else the main chat's client with web search where it can. */
    static Answer ask(AppStore store, Agents.Option by, Agents.Role role, String instructions, String input, BooleanSupplier stopped) throws Exception {
        AtomicReference<Runnable> cancel = new AtomicReference<>();
        Runnable guard = () -> { if (stopped.getAsBoolean()) throw new CancellationException("stopped"); };
        if (WorkBook.GROK.equals(by.engine()) && role.need() == Agents.Need.X) {
            WorkClient.Result r = GrokWorkClient.searchWebAndX(store.grok, by.model(), instructions, input, "low", guard, cancel);
            UsageLedger.count(store, dev.jun.gyeot.core.BrainRoutes.RADAR, WorkBook.GROK, by.model(), r.usage);
            if (r.text == null || r.text.isBlank()) throw new IllegalStateException("빈 답을 보냈어요.");
            return new Answer(r.text, r.sources == null ? new JSONArray() : r.sources);
        }
        ScopedModels.Answer who = new ScopedModels.Answer(by.engine(), by.model(), ScopedModels.main(store), false);
        boolean web = by.web() && role.need() != Agents.Need.FAST;
        dev.jun.gyeot.core.Usage[] used = {null};
        MainRequest request = MainRequest.of(instructions, input).tools(web, false).searchAlways(web).onUsage(u -> used[0] = u);
        MainAdapters.Reply r = MainAdapters.send(store, who.selection(), request, guard, cancel);
        UsageLedger.count(store, dev.jun.gyeot.core.BrainRoutes.RADAR, by.engine(), by.model(), used[0] == null ? r.usage() : used[0]);
        if (r.text() == null || r.text().isBlank()) throw new IllegalStateException("빈 답을 보냈어요.");
        return new Answer(r.text(), r.sources());
    }
}
