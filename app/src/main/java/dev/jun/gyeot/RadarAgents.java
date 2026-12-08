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

    /** The AIs 실패하면 can name: every connection the app has, Antigravity too (the user's choice; minutes per run). */
    static final List<String> FALLBACKS = List.of(WorkBook.CHATGPT, WorkBook.GROK, WorkBook.CLAUDE, WorkBook.GEMINI, WorkBook.NIM, WorkBook.GROQ, WorkBook.ANTIGRAVITY);
    /** 설정 (AppStore.settings): a role whose model the user picked (its menu on the AI 데스크), and its 실패하면 choice. */
    static final String OWN = "radarModelOwn:", FALLBACK = "radarFallback:";
    static boolean own(AppStore store, String role) { return store.settings.getBoolean(OWN + role, false); }
    static void own(AppStore store, String role, boolean picked) { store.settings.edit().putBoolean(OWN + role, picked).apply(); }
    /** "" the app's order (자동), Agents.FALLBACK_NONE nobody, or one engine. */
    static String fallback(AppStore store, String role) { return store.settings.getString(FALLBACK + role, Agents.FALLBACK_AUTO); }
    static void fallback(AppStore store, String role, String value) { store.settings.edit().putString(FALLBACK + role, value == null ? "" : value).apply(); }

    /** The AIs the radar may use, in no order: the main chat's model for each connected engine (Antigravity never by itself: minutes per run). */
    static List<Agents.Option> options(AppStore store, Set<String> paidOk, RadarStore radar) {
        List<Agents.Option> out = new ArrayList<>();
        ScopedModels main = ScopedModels.main(store);
        long now = System.currentTimeMillis();
        List<JSONObject> runs = radar == null ? List.of() : radar.lines("agent_runs.jsonl");
        List<dev.jun.gyeot.core.radar.Catalysts.Catalyst> cats = radar == null ? List.of() : radar.catalysts();
        for (String engine : List.of(WorkBook.CHATGPT, WorkBook.GROK, WorkBook.CLAUDE, WorkBook.GEMINI, WorkBook.NIM, WorkBook.GROQ)) {
            try {
                if (!store.ready(engine)) continue;
                String model = main.model(engine);
                if (model == null || model.isBlank()) continue;
                out.add(option(store, engine, model, main, paidOk, runs, cats, now));
            } catch (RuntimeException unreadable) { /* that one is left out */ }
        }
        return out;
    }
    /** One AI as the radar sees it: what it can do, whether it costs money the user did not allow for the radar, its record. */
    static Agents.Option option(AppStore store, String engine, String model, ScopedModels source, Set<String> paidOk, List<JSONObject> runs, long now) {
        return option(store, engine, model, source, paidOk, runs, List.of(), now);
    }
    static Agents.Option option(AppStore store, String engine, String model, ScopedModels source, Set<String> paidOk, List<JSONObject> runs,
                                List<dev.jun.gyeot.core.radar.Catalysts.Catalyst> cats, long now) {
        Set<MainRequest.Option> can = MainRequest.supported(engine);
        Prices.Billing billing = Prices.billing(engine, store.usageRoute(engine), "", false, false);
        // Gemini is the user's choice only (its free tier may use what is sent); any key that bills per request too.
        boolean paid = WorkBook.GEMINI.equals(engine) || billing != Prices.Billing.PLAN && billing != Prices.Billing.FREE;
        Double share = SpareQuotas.share(store, engine, store.usageRoute(engine), now);
        int[] record = Agents.record(runs, cats, engine);
        boolean fast = WorkBook.GROQ.equals(engine) || WorkBook.NIM.equals(engine);
        return new Agents.Option(engine, model, new ScopedModels.Answer(engine, model, source, false).label(store), can.contains(MainRequest.Option.SEARCH),
                WorkBook.GROK.equals(engine), !fast, fast, paid && !paidOk.contains(engine), share == null ? 1.0 : share,
                record[1] == 0 ? Double.NaN : (double) record[0] / record[1], record[1]);
    }
    /** The model the user picked for a role, while its AI is connected; null for 자동 (or a pick whose AI is not connected now). */
    static Agents.Option own(AppStore store, Agents.Role role, Set<String> paidOk, List<JSONObject> runs, long now) {
        if (!own(store, role.id())) return null;
        ScopedModels picked = ScopedModels.radarIfSet(store, role.id());
        if (picked == null) return null;
        String engine = picked.engine();
        if (engine == null || engine.isBlank() || !store.ready(engine)) return null;
        String model = picked.model(engine);
        return model == null || model.isBlank() ? null : option(store, engine, model, picked, paidOk, runs, now);
    }
    /** The one AI the user named for 실패하면 (the main chat's model for it), while connected. */
    static Agents.Option named(AppStore store, String fallback, Set<String> paidOk, List<JSONObject> runs, long now) {
        if (fallback == null || fallback.isEmpty() || Agents.FALLBACK_NONE.equals(fallback) || !store.ready(fallback)) return null;
        ScopedModels main = ScopedModels.main(store);
        String model = main.model(fallback);
        return model == null || model.isBlank() ? null : option(store, fallback, model, main, paidOk, runs, now);
    }
    /** Who a role goes to now, in order (Agents.plan with the user's picks). */
    static List<Agents.Option> plan(AppStore store, Agents.Role role, List<Agents.Option> options, Set<String> paidOk, List<JSONObject> runs, long now) {
        String fb = fallback(store, role.id());
        return Agents.plan(role, options, own(store, role, paidOk, runs, now), fb, named(store, fb, paidOk, runs, now));
    }

    /**
     * What each role would go to now (the desk shows it): role → the AI's label, its model and thinking level apart (the model
     * line's look), whether the user picked it, what it cannot do as the role needs, and who comes next, or why none.
     */
    static JSONArray routing(AppStore store, RadarStore radar, Set<String> paidOk) {
        List<Agents.Option> options = options(store, paidOk, radar);
        List<JSONObject> runs = radar == null ? List.of() : radar.lines("agent_runs.jsonl");
        long now = System.currentTimeMillis();
        JSONArray out = new JSONArray();
        for (Agents.Role role : Agents.ROLES) {
            JSONObject x = new JSONObject();
            try {
                x.put("role", role.id()).put("label", role.label()).put("need", role.need().name());
                if (role.need() == Agents.Need.NONE) { x.put("by", "엔진 (AI 없이 계산)"); out.put(x); continue; }
                Agents.Option mine = own(store, role, paidOk, runs, now);
                String fb = fallback(store, role.id());
                List<Agents.Option> plan = Agents.plan(role, options, mine, fb, named(store, fb, paidOk, runs, now));
                x.put("own", mine != null).put("fallback", fb)
                    .put("fallback_label", fb.isEmpty() ? "자동" : Agents.FALLBACK_NONE.equals(fb) ? "넘기지 않음" : WorkBook.author(fb));
                if (plan.isEmpty()) x.put("by", "").put("why", why(role));
                else {
                    Agents.Option first = plan.get(0);
                    ScopedModels source = mine != null ? ScopedModels.radarIfSet(store, role.id()) : ScopedModels.main(store);
                    x.put("by", first.label()).put("author", WorkBook.author(first.engine()))
                        .put("model", new TeamRoster(store, source).label(first.engine(), first.model())).put("depth", depth(store, source, first));
                    JSONArray next = new JSONArray();
                    for (int i = 1; i < plan.size(); i++) next.put(plan.get(i).label());
                    x.put("then", next);
                }
                List<String> notes = new ArrayList<>();
                if (own(store, role.id()) && mine == null) notes.add("고른 AI가 연결돼 있지 않아 자동으로 맡겨요");
                String limits = Agents.limits(role, mine);
                if (!limits.isEmpty()) notes.add(limits);
                if (mine != null && WorkBook.ANTIGRAVITY.equals(mine.engine())) notes.add("한 번에 몇 분 걸릴 수 있어요");
                if (!fb.isEmpty() && !Agents.FALLBACK_NONE.equals(fb)) {
                    Agents.Option next = named(store, fb, paidOk, runs, now);
                    if (next == null) notes.add("실패하면 쓸 " + WorkBook.author(fb) + "가 연결돼 있지 않아요");
                    else if (next.paid()) notes.add("실패하면 쓸 " + WorkBook.author(fb) + "는 API 키 요금이 들어요");
                }
                if (!notes.isEmpty()) x.put("note", String.join(" · ", notes));
            } catch (Exception ignored) { }
            out.put(x);
        }
        return out;
    }
    /** The thinking level the role's model answers with, in the menu's words ("" for a model without levels). */
    static String depth(AppStore store, ScopedModels source, Agents.Option o) {
        try {
            dev.jun.gyeot.core.Reasoning.Profile profile = new TeamRoster(store).profile(o.engine(), o.model());
            if (profile.efforts.isEmpty()) return "";
            String level = ModelPopover.shown(o.engine(), profile, source.effort(o.engine(), o.model()));
            return level.isEmpty() ? "" : MyTubeChat.effortWord(o.engine(), level);
        } catch (Exception unknown) { return ""; }
    }
    static String why(Agents.Role role) {
        return switch (role.need()) {
            case WEB -> "웹 검색이 되는 무료·구독 AI가 없어요 (ChatGPT·Grok·Claude 구독을 연결하거나 설정에서 유료 키를 허용)";
            case X -> "X 검색이 되는 Grok이나 웹 검색 AI가 없어요";
            default -> "연결된 무료·구독 AI가 없어요";
        };
    }

    /**
     * Runs the asks in order while stopped says no: each on the best AI for its role, then the next on a failure another AI can
     * help with, or on an answer that is not the JSON (Engine.look: every model call logged, the day's call budget asked before
     * each). A stop aborts the request in flight (stop.cancel). Returns how many answered.
     */
    static int research(AppStore store, RadarStore radar, Radar.Run run, List<Events.Ask> asks, Set<String> paidOk, Stop stop,
                        java.util.function.Consumer<String> doing) {
        int answered = 0;
        List<Agents.Option> options = options(store, paidOk, radar);
        List<JSONObject> runs = radar.lines("agent_runs.jsonl");
        int callsPerDay = radar.settings().optInt("ai_calls_per_day", Events.CALLS_PER_DAY);
        for (Events.Ask ask : asks) {
            if (stop.stopped()) break;
            Agents.Role role = Agents.role(ask.role());
            if (role == null || role.need() == Agents.Need.NONE) continue;
            long now = System.currentTimeMillis();
            Agents.Option mine = own(store, role, paidOk, runs, now);
            String fb = fallback(store, role.id());
            List<Agents.Option> ranked = Agents.plan(role, options, mine, fb, named(store, fb, paidOk, runs, now));
            if (ranked.isEmpty()) continue;
            if (mine==null && fb.isEmpty() && ask.key().startsWith(Events.USER_KEY))
                ranked=breakTie(store,role,ranked,stop);
            ThemeBook book = radar.themes(now);
            String instructions = Agents.instructions(role), input = Engine.brief(ask, role, run, book, now);
            boolean user = ask.key().startsWith(Events.USER_KEY);
            try {
                JSONObject row = Engine.look(radar, ask, ranked, 3,
                        // the user's own looks have their own count (checked before they start); the radar's stop at the day's calls
                        () -> user ? 1 : Events.callsLeft(callsPerDay, radar.lines("agent_calls.jsonl"), System.currentTimeMillis()),
                        by -> {
                            // The user's pick answers with its own thinking level; the others with the main chat's.
                            ScopedModels source = by == mine ? ScopedModels.radarIfSet(store, role.id()) : ScopedModels.main(store);
                            return ask(store, by, role, instructions, input, stop, source == null ? ScopedModels.main(store) : source, by == mine);
                        },
                        (a, reply, by, at) -> Engine.read(radar, a, reply.text(), reply.citations(), by.engine(), by.label(), at),
                        FAILURES, stop::stopped, who -> doing.accept(role.label() + " · " + who), System::currentTimeMillis);
                if (row.optBoolean("ok")) answered++;
                if (row.optBoolean("stopped")) break;
            } catch (java.io.IOException unsaved) { /* asked again next time */ }
        }
        return answered;
    }
    /** Consult a judge only for equally ranked research candidates in a user-started job. */
    private static List<Agents.Option> breakTie(AppStore store,Agents.Role role,List<Agents.Option> ranked,Stop stop) {
        var config=Decisions.resolveQuiet(store);
        if(stop.stopped() || ranked.size()<2 || !config.on())return ranked;
        double highest=Agents.merit(role,ranked.get(0));
        var choices=dev.jun.gyeot.core.Jsons.obj();
        var tied=new java.util.LinkedHashMap<String,Agents.Option>();
        for(var option:ranked) {
            if(Double.compare(highest,Agents.merit(role,option))!=0)break;
            String id="m"+tied.size();
            tied.put(id,option);dev.jun.gyeot.core.Jsons.put(choices,id,option.model()+" web="+option.web()+" deep="+option.deep()+" fast="+option.fast());
        }
        if(tied.size()<2)return ranked;
        try {
            var body=dev.jun.gyeot.core.Jsons.obj("model",dev.jun.gyeot.core.DecisionPhone.MODEL,
                "input",role.task(),"questions",dev.jun.gyeot.core.Jsons.obj("next",dev.jun.gyeot.core.Jsons.obj("type","choice","criteria",choices)));
            var task=dev.jun.gyeot.core.DecisionTaskContext.from("model_selection",body,0,config.preference());
            var response=store.intelligence.dispatch(task,config.id(),body,UsageLedger.WORK,"테마 레이더",stop.inFlight,java.util.UUID.randomUUID().toString());
            var move=response.getJSONObject("answers").getJSONObject("next");
            var selected=tied.get(move.optString("choice"));
            if(selected!=null && move.optDouble("confidence",0)>=dev.jun.gyeot.core.DecisionPhone.CONFIDENT) {
                var order=new java.util.ArrayList<>(ranked);order.remove(selected);order.add(0,selected);return order;
            }
        } catch(Exception unavailable) { /* The original role-aware plan remains available. */ }
        return ranked;
    }

    /** A stop for one run of looks: the flag, and the request in flight aborted (RequestAbort) so a long answer does not run on. */
    static final class Stop {
        private final BooleanSupplier also;
        private final java.util.concurrent.atomic.AtomicBoolean flag = new java.util.concurrent.atomic.AtomicBoolean();
        final AtomicReference<Runnable> inFlight = new AtomicReference<>();
        Stop(BooleanSupplier also) { this.also = also == null ? () -> false : also; }
        boolean stopped() { return flag.get() || also.getAsBoolean(); }
        void stop() { flag.set(true); dev.jun.gyeot.core.RequestAbort.cancel(inFlight); }
    }
    static final Engine.Failures FAILURES = new Engine.Failures() {
        @Override public boolean cancelled(Exception e) { return Fallback.cancelled(e) || e instanceof CancellationException; }
        @Override public boolean refused(Exception e) { return Fallback.refused(e); }
    };

    /**
     * The 환승 분석's AI look (the user asked: outside the daily count): the 환승 분석 role's AI (the user's pick first, then the
     * role's order), the next one on a failure another AI can help with or an answer that is not the JSON. The answer is data only
     * (Switch.readAi); the run is logged like the others. Returns readAi's object, or {ok: false, error} saying why.
     */
    static JSONObject switchLook(AppStore store, RadarStore radar, JSONObject result, Set<String> paidOk, Stop stop,
                                 java.util.function.Consumer<String> doing) {
        Agents.Role role = Agents.role("switcher");
        long now = System.currentTimeMillis();
        List<JSONObject> runs = radar.lines("agent_runs.jsonl");
        Agents.Option mine = own(store, role, paidOk, runs, now);
        String fb = fallback(store, role.id());
        List<Agents.Option> ranked = Agents.plan(role, options(store, paidOk, radar), mine, fb, named(store, fb, paidOk, runs, now));
        Events.Ask ask = new Events.Ask(role.id(), List.of(), "환승 분석: " + result.optString("a") + " → " + result.optString("b"),
                Events.USER_KEY + "switch_" + result.optString("id"));
        if (ranked.isEmpty()) return dev.jun.gyeot.core.radar.Switch.aiFailed(why(role), now);
        if(mine==null && fb.isEmpty())ranked=breakTie(store,role,ranked,stop);
        String instructions = dev.jun.gyeot.core.radar.Switch.instructions(), input = dev.jun.gyeot.core.radar.Switch.brief(result);
        JSONObject[] answer = {null};
        try {
            JSONObject row = Engine.look(radar, ask, ranked, 3, () -> 1,
                    by -> {
                        ScopedModels source = by == mine ? ScopedModels.radarIfSet(store, role.id()) : ScopedModels.main(store);
                        return ask(store, by, role, instructions, input, stop, source == null ? ScopedModels.main(store) : source, by == mine);
                    },
                    (a, reply, by, at) -> {
                        JSONObject ai = dev.jun.gyeot.core.radar.Switch.readAi(reply.text(), reply.citations(), result, by.label(), at);
                        if (!ai.optBoolean("ok")) return new JSONObject(java.util.Map.of("ok", false, "stage", "parse", "error", ai.optString("error")));
                        answer[0] = ai;
                        return dev.jun.gyeot.core.radar.Switch.runRow(a.key(), role.id(), a.why(), by.engine(), by.label(), ai, at);
                    },
                    FAILURES, stop::stopped, doing, System::currentTimeMillis);
            if (row.optBoolean("ok") && answer[0] != null) return answer[0];
            return dev.jun.gyeot.core.radar.Switch.aiFailed((row.optString("by").isEmpty() ? "" : row.optString("by") + ": ") + row.optString("error", "멈췄어요"), System.currentTimeMillis());
        } catch (java.io.IOException unsaved) {
            return answer[0] != null ? answer[0] : dev.jun.gyeot.core.radar.Switch.aiFailed("기록하지 못했어요: " + unsaved.getMessage(), System.currentTimeMillis());
        }
    }

    /** Why a look the user asked for did not answer, in words: the AI and its error from the run's log, or that no AI could take it. */
    static String failure(RadarStore radar, String key, Agents.Role role) {
        List<JSONObject> runs = radar.lines("agent_runs.jsonl");
        for (int i = runs.size() - 1; i >= 0; i--) {
            JSONObject x = runs.get(i);
            if (!key.equals(x.optString("key"))) continue;
            String by = x.optString("by", x.optString("engine"));
            return "조사하지 못했어요" + (by.isEmpty() ? "" : " · " + by) + ": " + x.optString("error", "답이 없었어요");
        }
        return "조사하지 못했어요: " + (role == null ? "모르는 역할이에요" : why(role));
    }

    /** One request: Grok with web and X search for the social role, else the main chat's client with web search where it can. */
    static Engine.AiReply ask(AppStore store, Agents.Option by, Agents.Role role, String instructions, String input, Stop stop) throws Exception {
        return ask(store, by, role, instructions, input, stop, ScopedModels.main(store), false);
    }
    /**
     * The same with the choice the model comes from (picked: the role's own, whose thinking level is used for Grok's X search too).
     * The request's abort is the stop's in-flight one, so a stop ends the answer being written, not only the next request.
     */
    static Engine.AiReply ask(AppStore store, Agents.Option by, Agents.Role role, String instructions, String input, Stop stop, ScopedModels source, boolean picked) throws Exception {
        AtomicReference<Runnable> cancel = stop.inFlight;
        cancel.set(null);
        Runnable guard = () -> { if (stop.stopped()) throw new CancellationException("stopped"); };
        guard.run();
        if (WorkBook.GROK.equals(by.engine()) && role.need() == Agents.Need.X) {
            String level = picked ? source.effectiveEffort(by.engine(), by.model()) : "";
            WorkClient.Result r = GrokWorkClient.searchWebAndX(store.grok, by.model(), instructions, input, level == null || level.isBlank() ? "low" : level, guard, cancel);
            UsageLedger.count(store, dev.jun.gyeot.core.BrainRoutes.RADAR, WorkBook.GROK, by.model(), r.usage);
            if (r.text == null || r.text.isBlank()) throw new IllegalStateException("빈 답을 보냈어요.");
            return new Engine.AiReply(r.text, r.sources == null ? new JSONArray() : r.sources, tokensIn(r.usage), tokensOut(r.usage));
        }
        ScopedModels.Answer who = new ScopedModels.Answer(by.engine(), by.model(), source, false);
        boolean web = by.web() && role.need() != Agents.Need.FAST;
        dev.jun.gyeot.core.Usage[] used = {null};
        MainRequest request = MainRequest.of(instructions, input).tools(web, false).searchAlways(web).onUsage(u -> used[0] = u);
        MainAdapters.Reply r = MainAdapters.send(store, who.selection(), request, guard, cancel);
        dev.jun.gyeot.core.Usage usage = used[0] == null ? r.usage() : used[0];
        UsageLedger.count(store, dev.jun.gyeot.core.BrainRoutes.RADAR, by.engine(), by.model(), usage);
        if (r.text() == null || r.text().isBlank()) throw new IllegalStateException("빈 답을 보냈어요.");
        return new Engine.AiReply(r.text(), r.sources(), tokensIn(usage), tokensOut(usage));
    }
    /** The prompt's tokens as the provider counted them (cached reads too), −1 when it said nothing. */
    static long tokensIn(dev.jun.gyeot.core.Usage u) {
        if (u == null || u.input() == null && u.cacheRead() == null) return -1;
        return (u.input() == null ? 0 : u.input()) + (u.cacheRead() == null ? 0 : u.cacheRead()) + (u.cacheWrite() == null ? 0 : u.cacheWrite());
    }
    static long tokensOut(dev.jun.gyeot.core.Usage u) { return u == null || u.output() == null ? -1 : u.output(); }
}
