package dev.jun.gyeot;

import dev.jun.gyeot.core.radar.Engine;
import dev.jun.gyeot.core.radar.Events;
import dev.jun.gyeot.core.radar.Radar;
import dev.jun.gyeot.core.radar.RadarStore;
import dev.jun.gyeot.core.radar.Switch;
import java.io.IOException;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.concurrent.atomic.AtomicReference;
import java.util.function.BiConsumer;
import org.json.JSONObject;

/**
 * 메타 레이더's 환승 분석 run (준: "A주식 B주식 티커를 각각 입력하면 환승하는게 어떤지 평가해주고 / B가 아닌 다른 주식들
 * 추천목록도 같이 표시해줘"): one at a time, off the main thread, and it finishes if the screen closes (the user asked). The two
 * stocks' and the benchmarks' daily bars (fetched once, kept), the engine's comparison (core/radar/Switch) saved at once, then the
 * 환승 분석 role's AI for news and dates, saved again with its answer. The page is told after each (done: id, words).
 */
final class RadarSwitch {
    private RadarSwitch() {}

    /** What is running now ({a, b, stage, at}), null when nothing: the page shows it, and a second start waits. */
    private static final AtomicReference<JSONObject> RUNNING = new AtomicReference<>();

    static JSONObject running() { return RUNNING.get(); }

    /** Words for a start that cannot run (bad tickers, one already running), or "" when it started. */
    static String start(AppStore app, RadarStore store, java.util.function.Supplier<Radar.Run> run, String rawA, String rawB,
                        BiConsumer<String, String> told) {
        String a = ticker(rawA), b = ticker(rawB);
        if (a.isEmpty() || b.isEmpty()) return "티커를 영문으로 적어 주세요 (예: NVDA, AMD)";
        if (a.equals(b)) return "A와 B가 같은 종목이에요";
        JSONObject now = stage(a, b, "시세 받는 중");
        if (!RUNNING.compareAndSet(null, now)) {
            JSONObject r = RUNNING.get();
            return r == null ? "잠시 뒤 다시 눌러 주세요" : r.optString("a") + " → " + r.optString("b") + " 분석이 아직 진행 중이에요";
        }
        RadarAgents.Stop stop = new RadarAgents.Stop(null);
        STOP.set(stop);
        new Thread(() -> {
            String id = "", said;
            try {
                long at = System.currentTimeMillis();
                List<String> notes = new ArrayList<>();
                Engine.Net net = net();
                Engine.Pace pace = () -> { Thread.sleep(250); if (stop.stopped()) throw new InterruptedException("stopped"); };
                Set<String> wanted = new LinkedHashSet<>(List.of(a, b, "SPY", "QQQ", "IWM"));
                for (String sym : wanted) {
                    try { Engine.ensure(store, net, sym, at, pace, notes); }
                    catch (IOException e) { notes.add(sym + " 시세를 받지 못했어요: " + (e.getMessage() == null ? e.getClass().getSimpleName() : e.getMessage())); }
                }
                RUNNING.set(stage(a, b, "비교 계산 중"));
                Switch.Input in = Switch.inputFrom(store, a, b, run.get(), at, notes);
                JSONObject result = Switch.analyze(in);
                id = Switch.save(store, result);
                if (!result.optString("error").isEmpty()) {
                    said = result.optString("error");
                } else {
                    told.accept(id, "");
                    // The user's looks have their own count a day (ai_user_per_day), apart from the radar's own.
                    int left = Events.userLeft(store.settings().optInt("ai_user_per_day", Events.USER_PER_DAY), store.lines("agent_runs.jsonl"), System.currentTimeMillis());
                    if (left <= 0) {
                        said = "AI 의견은 받지 않았어요 · 오늘 직접 시키는 AI 조사 횟수를 다 썼어요 (설정에서 바꿀 수 있어요)";
                    } else {
                        RUNNING.set(stage(a, b, "AI가 뉴스·일정 찾는 중"));
                        JSONObject ai = RadarAgents.switchLook(app, store, result, RadarEngine.paidOk(store.settings()), stop,
                                who -> RUNNING.set(stage(a, b, "AI가 뉴스·일정 찾는 중 · " + who)));
                        Switch.withAi(result, ai);
                        Switch.save(store, result);
                        said = ai.optBoolean("ok") ? "" : "AI 의견은 받지 못했어요 · " + ai.optString("error");
                    }
                }
            } catch (InterruptedException e) {
                said = "멈췄어요";
            } catch (Exception e) {
                said = "분석하지 못했어요: " + (e.getMessage() == null ? e.getClass().getSimpleName() : e.getMessage());
            } finally {
                RUNNING.set(null);
                STOP.compareAndSet(stop, null);
            }
            told.accept(id, said);
        }, "meta-radar-switch").start();
        return "";
    }

    private static final AtomicReference<RadarAgents.Stop> STOP = new AtomicReference<>();
    /** Stops the analysis that runs (its fetching between requests, its AI look in the middle of the answer). */
    static void stop() { RadarAgents.Stop s = STOP.get(); if (s != null) s.stop(); }

    private static JSONObject stage(String a, String b, String stage) {
        return Switch.stage(a, b, stage, System.currentTimeMillis());
    }

    static String ticker(String s) {
        String t = s == null ? "" : s.trim().toUpperCase(Locale.ROOT).replace('/', '.');
        return t.matches("[A-Z][A-Z0-9.\\-]{0,9}") ? t : "";
    }

    /** Its own fetching (the radar's refresh has its own): the app's HTTP, 25 s a request. */
    private static Engine.Net net() {
        AtomicReference<Runnable> cancel = new AtomicReference<>();
        return (url, headers) -> {
            cancel.set(null);
            try (OpenAiAccount.Http.Exchange ex = OpenAiAccount.Http.open("GET", url, headers, null, 25_000, cancel)) {
                return new Engine.Reply(ex.status, OpenAiAccount.Http.read(ex.body, 24 * 1024 * 1024));
            }
        };
    }
}
