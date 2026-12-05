package dev.jun.gyeot.core.radar;

import java.time.Instant;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import org.json.JSONArray;
import org.json.JSONObject;

/**
 * What each tab of the Meta Radar screen reads, as JSON: the overview (also the heatmap, rotation map and emerging list), a
 * theme in full, the theme graph, the scanner, the AI research desk, the forecast journal, the backtest lab and the settings.
 * Every page carries where its numbers came from and how old they are. Plain Java (tools/MetaRadarRegression).
 */
public final class Pages {
    private Pages() {}

    public static final String DATA_NOTE = "시세: Nasdaq(지연·마감 일봉), 없을 때만 Yahoo · 공시: SEC · AI 판단은 출처가 있을 때만 데이터가 돼요 · 투자 권유가 아니에요.";

    /** Defaults the settings page starts from (the user's own settings.json wins key by key). */
    public static JSONObject settings(RadarStore store) {
        JSONObject s = store.settings();
        JSONObject out = ThemeMath.Jsonish.obj("enabled", true, "every", 30, "ai_per_day", Events.LOOKS_PER_DAY, "ai_calls_per_day", Events.CALLS_PER_DAY,
                "ai_user_per_day", Events.USER_PER_DAY, "paid_ok", new JSONArray(), "sec_contact", "",
                "alerts", Events.Settings.standard().toJson());
        for (String k : Bars.keys(s)) Bars.put(out, k, s.opt(k));
        JSONObject a = Events.Settings.of(s.optJSONObject("alerts")).toJson();
        Bars.put(out, "alerts", a);
        // The themes for the 관심 테마 chips (also before the first refresh, when the overview has none), and the archived ones, which
        // no other tab shows: each can be watched again from here (it was a dead end: archived themes left every list).
        long now = System.currentTimeMillis();
        ThemeBook book = store.themes(now);
        JSONArray watched = new JSONArray(), archived = new JSONArray();
        for (ThemeBook.Theme t : book.themes) {
            if (t.status.equals("merged")) continue;
            JSONObject x = ThemeMath.Jsonish.obj("id", t.id, "name", t.name, "group", t.group, "members", t.active(now).size());
            if (t.status.equals("archived")) { Bars.put(x, "since", MarketClock.both(t.changedAt)); archived.put(x); }
            else watched.put(x);
        }
        Bars.put(out, "themes", watched); Bars.put(out, "archived", archived);
        return out;
    }
    /**
     * Settings as the user sent them, kept only where they make sense (numbers in range, known engines); the rest stays as it
     * was. Returns what was saved.
     */
    public static JSONObject saveSettings(RadarStore store, JSONObject sent, Set<String> engines, long now) throws java.io.IOException {
        JSONObject s = Engine.copy(store.settings());
        if (sent.has("enabled")) Bars.put(s, "enabled", sent.optBoolean("enabled", true));
        if (sent.has("every")) { int e = sent.optInt("every", 30); Bars.put(s, "every", e == 0 || e == 15 || e == 30 || e == 60 ? e : 30); }
        if (sent.has("ai_per_day")) Bars.put(s, "ai_per_day", Math.max(0, Math.min(200, sent.optInt("ai_per_day", Events.LOOKS_PER_DAY))));
        if (sent.has("ai_calls_per_day")) Bars.put(s, "ai_calls_per_day", Math.max(0, Math.min(600, sent.optInt("ai_calls_per_day", Events.CALLS_PER_DAY))));
        if (sent.has("ai_user_per_day")) Bars.put(s, "ai_user_per_day", Math.max(0, Math.min(200, sent.optInt("ai_user_per_day", Events.USER_PER_DAY))));
        if (sent.has("sec_contact")) {
            String c = sent.optString("sec_contact").replaceAll("[\\r\\n\\t]", " ").trim();
            Bars.put(s, "sec_contact", c.length() > 120 ? c.substring(0, 120) : c);
        }
        if (sent.has("paid_ok")) {
            JSONArray ok = new JSONArray(), a = sent.optJSONArray("paid_ok");
            if (a != null) for (int i = 0; i < a.length(); i++) if (engines.contains(a.optString(i))) ok.put(a.optString(i));
            Bars.put(s, "paid_ok", ok);
        }
        if (sent.optJSONObject("alerts") != null) {
            JSONObject a = sent.optJSONObject("alerts");
            Events.Settings d = Events.Settings.of(s.optJSONObject("alerts"));
            JSONArray watch = a.optJSONArray("watch");
            List<String> w = new ArrayList<>();
            if (watch != null) for (int i = 0; i < watch.length(); i++) if (!watch.optString(i).isBlank()) w.add(watch.optString(i));
            Events.Settings x = new Events.Settings(Math.max(0, Math.min(100, a.optDouble("min_score", d.minScore()))),
                    (long) (Math.max(1, Math.min(168, a.optDouble("cooldown_hours", d.cooldownMs() / 3_600_000.0))) * 3_600_000L),
                    a.optBoolean("watch_only", d.watchOnly()), watch == null ? d.watch() : new java.util.LinkedHashSet<>(w),
                    Math.floorMod(a.optInt("quiet_from", d.quietFrom()), 24), Math.floorMod(a.optInt("quiet_to", d.quietTo()), 24), a.optBoolean("enabled", d.enabled()));
            Bars.put(s, "alerts", x.toJson());
        }
        store.putSettings(s);
        store.audit("settings", s, now);
        return settings(store);
    }

    // ---- how fresh the screen is ----

    /**
     * Whether the radar is up to date, said at the top of every tab (준: "제대로 최신으로 갱신중인지 알 수가 없어"): what the
     * numbers are (a session's provisional quotes and their newest trade, else a closed session and whether it is the latest one),
     * the last refresh (when, by whom, failed and why), the next one asked of the system (or that it is off, or late), and one
     * level: ok, warn (in a session on the last close; not the latest close; refresh off) or bad (the last refresh failed; the
     * planned one did not come). Times are epoch ms (the page counts the minutes); nothing here claims real time.
     */
    public static JSONObject freshness(RadarStore store, Radar.Run r, long now) {
        JSONObject sch = store.read("schedule.json"), live = store.read("live.json"), set = store.settings();
        Instant at = Instant.ofEpochMilli(now);
        MarketClock.Phase p = MarketClock.phase(at);
        LocalDate closed = MarketClock.lastClosed(at);
        int today = (int) at.atZone(MarketClock.ET).toLocalDate().toEpochDay();
        boolean auto = set.optBoolean("started") && set.optBoolean("enabled", true);
        long last = Math.max(sch.optLong("last_finished"), live.optInt("day") == today ? live.optLong("at") : 0);
        boolean lastOk = !sch.has("last_ran_ok") || sch.optBoolean("last_ran_ok");
        long planned = sch.optLong("planned");
        boolean overdue = auto && planned > 0 && now - planned > 20 * 60_000L && sch.optLong("last_started") < planned;
        JSONObject fresh = live.optJSONObject("fresh");
        List<String> detail = new ArrayList<>();
        List<String> flags = new ArrayList<>();
        String basis, level = "ok";
        long basisAt;
        boolean latest;
        if (r.closing) {
            // the closed session from its last quotes: Nasdaq's daily bars for it are not in yet
            basis = "closing";
            LocalDate d = LocalDate.ofEpochDay(r.asOf);
            basisAt = d.atTime(MarketClock.close(d)).atZone(MarketClock.ET).toInstant().toEpochMilli();
            latest = r.asOf >= closed.toEpochDay();
            flags.add(d.getMonthValue() + "/" + d.getDayOfMonth() + " 마감 시세 · 일봉 전");
            detail.add("마감 시세 잠정: 감시 종목 " + live.optInt("traded") + "개의 " + d + " 종가·거래량 (Nasdaq 종목 시세) · Nasdaq 일봉에 " + d
                    + "이 아직 없어요 (마감 몇 시간 뒤에 올라와요) · 1시간 안에 다시 받아 오면 확정 · 상태 전환·저널은 그때");
            level = "warn";
        } else if (r.provisional) {
            basis = "live";
            long stocks = fresh == null ? 0 : fresh.optLong("stocks_at"), bench = fresh == null ? 0 : fresh.optLong("quote_at");
            basisAt = stocks > 0 ? stocks : bench;
            latest = true;
            detail.add("장중 잠정: 감시 종목 " + live.optInt("traded") + "개의 오늘 시세 · 마지막 거래 " + (basisAt > 0 ? MarketClock.both(basisAt) : "시각 모름")
                    + " · 실시간 아님 (Nasdaq 시세는 몇 분 늦을 수 있어요)");
        } else {
            basis = "close";
            LocalDate d = LocalDate.ofEpochDay(r.asOf);
            basisAt = d.atTime(MarketClock.close(d)).atZone(MarketClock.ET).toInstant().toEpochMilli();
            latest = r.asOf >= closed.toEpochDay();
            detail.add("마감 일봉 " + d + " (" + MarketClock.both(basisAt) + ")" + (latest ? " · 지금 받을 수 있는 가장 최근 마감" : " · " + closed + " 마감은 아직 못 받았어요"));
            if (!latest) {
                flags.add(closed.getMonthValue() + "/" + closed.getDayOfMonth() + " 마감 아직"); level = "warn";
                // why not yet: the daily bars are posted hours after the close, and the close from quotes was not usable
                boolean due = sch.optInt("bars_due", -1) == (int) closed.toEpochDay();
                String skip = live.optBoolean("closing") && live.optInt("close_day") == (int) closed.toEpochDay() && !live.optBoolean("provisional")
                        ? live.optJSONObject("fresh") == null ? "" : live.optJSONObject("fresh").optString("why") : "";
                if (due) detail.add("Nasdaq 일봉에 " + closed + "이 아직 없어요 (마감 몇 시간 뒤에 올라와요) · 1시간 안에 다시 받아요"
                        + (skip.isEmpty() ? "" : " · 마감 시세로도 못 함: " + skip));
            }
            if (p == MarketClock.Phase.REGULAR) {
                boolean readToday = live.optInt("day") == today;
                String why = fresh != null && readToday && fresh.optBoolean("stale") ? fresh.optString("why")
                        : readToday && live.has("quoted") && !live.optBoolean("provisional") ? "장중 종목 시세를 " + live.optInt("watched") + "개 중 " + live.optInt("quoted") + "개만 받았어요"
                        : MarketClock.volumeShare(at) < Engine.MIN_SHARE ? "장 초반(하루 거래량의 10% 전)이라 아직 장중 계산을 하지 않아요"
                        : "오늘 장중 시세를 아직 받지 않았어요";
                flags.add("장중 반영 안 됨");
                detail.add("정규장인데 장중 잠정 계산이 없어요: " + why);
                level = "warn";
            }
        }
        if (last > 0) detail.add("마지막 새로 고침 " + MarketClock.both(last) + ("user".equals(sch.optString("last_by")) ? " · 직접" : "job".equals(sch.optString("last_by")) ? " · 자동" : "")
                + (lastOk ? "" : " · 실패: " + sch.optString("last_error")));
        else detail.add("아직 새로 고친 적이 없어요");
        if (!auto) detail.add(set.optBoolean("started") ? "저절로 새로 고침이 꺼져 있어요 (설정 › 새로 고침)" : "시작을 누르면 저절로 새로 고쳐요");
        else if (overdue) detail.add("다음 예정 " + MarketClock.both(planned) + "이 지났는데 아직 안 돌았어요 · 폰이 배터리 절약으로 미뤘을 수 있어요 · 새로 고침을 누르면 바로 해요");
        else if (planned > 0) detail.add("다음 자동 새로 고침 " + MarketClock.both(planned));
        if (!lastOk || overdue) level = "bad";
        else if (!auto && "ok".equals(level)) level = "warn";
        int failures = sch.optInt("failures");
        if (!lastOk && failures > 1) detail.add("연달아 " + failures + "번 실패했어요 · 다음은 " + Math.round(Math.min(Closing.retryAfter(failures), Math.max(0, planned - now)) / 60_000.0) + "분 안에 다시 해요");
        return ThemeMath.Jsonish.obj("level", level, "basis", basis, "flags", new JSONArray(flags), "basis_at", basisAt, "as_of_date", LocalDate.ofEpochDay(r.asOf).toString(),
                "latest", latest, "phase", p.name(), "last_at", last, "last_ok", lastOk, "last_error", lastOk ? "" : sch.optString("last_error"),
                "last_by", sch.optString("last_by"), "auto", auto, "next_at", auto ? planned : 0, "overdue", overdue, "detail", new JSONArray(detail));
    }

    // ---- overview ----

    public static JSONObject overview(RadarStore store, Radar.Run r, List<String> notes, long now) {
        JSONObject o = Radar.overview(r);
        Bars.put(o, "as_of_date", LocalDate.ofEpochDay(r.asOf).toString());
        Bars.put(o, "now_label", MarketClock.both(now));
        MarketClock.Phase p = MarketClock.phase(Instant.ofEpochMilli(now));
        Bars.put(o, "phase", p.name());
        Bars.put(o, "phase_label", switch (p) { case PRE -> "프리마켓"; case REGULAR -> "정규장"; case AFTER -> "애프터마켓"; default -> "장 닫힘"; });
        JSONObject live = store.read("live.json");
        if (r.provisional && live.length() > 0) Bars.put(o, "live", ThemeMath.Jsonish.obj("at", live.optLong("at"), "at_label", MarketClock.both(live.optLong("at")),
                "share", live.optDouble("share"), "x", live.optDouble("x", Double.NaN), "share_from", live.optJSONObject("share_from"),
                "fresh", live.optJSONObject("fresh"), "real_time", false, "closing", r.closing, "traded", live.optInt("traded"), "watched", live.optInt("watched")));
        // a session read that was too stale to use today (the run fell back to the last close): said, with why
        JSONObject fresh = live.optJSONObject("fresh");
        if (!r.provisional && fresh != null && fresh.optBoolean("stale") && live.optInt("day") == (int) MarketClock.etDay(now).toEpochDay())
            Bars.put(o, "live_stale", ThemeMath.Jsonish.obj("at_label", MarketClock.both(live.optLong("at")), "why", fresh.optString("why"), "closing", live.optBoolean("closing")));
        List<Detections.Detection> seen = Detections.read(store.read("detections.json"));
        Bars.put(o, "detections", Detections.view(seen, null, now - 4L * 86_400_000L, 30));
        Bars.put(o, "detection_tally", Detections.tally(seen, now - 30L * 86_400_000L));
        Bars.put(o, "detection_note", Detections.NOTE);
        Bars.put(o, "freshness", freshness(store, r, now));
        JSONObject state = store.read("state.json");
        Bars.put(o, "refreshed_at", state.optLong("at"));
        Bars.put(o, "refreshed_label", MarketClock.both(state.optLong("at")));
        Bars.put(o, "feeds", feeds(store));
        Bars.put(o, "notes", new JSONArray(notes == null ? List.of() : notes));
        Bars.put(o, "alerts", newest(store.lines("alerts.jsonl"), 40));
        JSONArray states = new JSONArray();
        for (Lifecycle.State s : Lifecycle.State.values()) {
            Lifecycle.Guide g = Lifecycle.GUIDE.get(s);
            states.put(ThemeMath.Jsonish.obj("id", s.name(), "label", s.label, "meaning", g.meaning(), "when", g.when(), "then", g.then()));
        }
        Bars.put(o, "states", states);
        Bars.put(o, "state_note", Lifecycle.GUIDE_NOTE);
        Bars.put(o, "data_note", DATA_NOTE);
        Bars.put(o, "provisional_note", r.closing ? "Nasdaq 일봉이 아직 없어 종가·하루 거래량으로 계산 (시가·고가·저가 없음) · 일봉이 오면 확정 · 상태 전환·저널 기록은 그때"
                : "잠정: 장중 지연 시세로 계산 · 점수의 거래량은 지금까지 실제 거래량을 이 시각까지의 장중 비율로 나눈 하루 추정 · 상태 전환·저널 기록은 마감 뒤에만 (장중에 처음 본 신호는 감지 기록에 남아요)");
        Bars.put(o, "discovery_method", Discovery.METHOD);
        // the whole market's panel: how many sessions it has and how far the backfill of stocks' own histories got
        JSONObject idx = store.read("panel_index.json");
        Bars.put(o, "panel", ThemeMath.Jsonish.obj("days", Panel.daysOn(store.dir()).size(), "keep", Panel.KEEP, "need", Early.MIN_DAYS,
                "backfill_left", idx.has("left") ? idx.optInt("left") : null, "backfill_at_label", idx.optLong("at") > 0 ? MarketClock.both(idx.optLong("at")) : null,
                "backfill_per_run", Engine.BACKFILL));
        // news, policy, papers and filings (News): the narratives found outside the themes, counts, each source's state
        JSONObject nar = store.read("narratives.json");
        if (nar.length() > 0) {
            JSONArray found = nar.optJSONArray("found"), few = new JSONArray();
            for (int i = 0; found != null && i < found.length() && few.length() < 12; i++) few.put(found.opt(i));
            Bars.put(o, "narratives", ThemeMath.Jsonish.obj("at", nar.optLong("at"), "at_label", MarketClock.both(nar.optLong("at")), "docs", nar.optInt("docs"),
                    "stories", nar.optInt("stories"), "events", nar.optInt("events"), "by_source", nar.optJSONObject("by_source"), "found", few, "registered", nar.optJSONArray("registered"), "method", nar.optString("method")));
        }
        int candidates = 0;
        for (ThemeBook.Theme t : store.themes(now).themes) if (t.status.equals("candidate")) candidates++;
        Bars.put(o, "candidates", candidates);
        // The first five of 추천 종목, for the overview's card (the 추천 tab reads them all).
        JSONArray top = picks(store, r, now).optJSONArray("picks");
        JSONArray five = new JSONArray();
        for (int i = 0; top != null && i < Math.min(5, top.length()); i++) five.put(top.opt(i));
        Bars.put(o, "picks", five);
        return o;
    }

    // ---- 추천 종목 ----

    /** The watched themes' stocks ranked (Picks), with names and market caps from the last market list and filings' risk. */
    public static JSONObject picks(RadarStore store, Radar.Run r, long now) {
        List<Feeds.Listing> market = new ArrayList<>();
        Engine.market(store, market);
        Map<String, String> names = new HashMap<>();
        Map<String, Double> caps = new HashMap<>();
        for (Feeds.Listing l : market) {
            names.put(l.symbol(), l.name());
            if (Bars.good(l.marketCap()) && l.marketCap() > 0) caps.put(l.symbol(), l.marketCap());
        }
        Map<String, Double> risk = new HashMap<>();
        JSONObject filings = store.read("risk.json");
        for (String k : Bars.keys(filings)) { JSONObject x = filings.optJSONObject(k); if (x != null) risk.put(k, x.optDouble("risk", 0)); }
        Picks.Ranking ranking = Picks.rank(r, risk, caps, now);
        JSONArray list = new JSONArray();
        for (Picks.Pick p : ranking.picks()) list.put(p.toJson(names.get(p.symbol)));
        JSONObject o = new JSONObject();
        Bars.put(o, "as_of_date", LocalDate.ofEpochDay(r.asOf).toString()); Bars.put(o, "provisional", r.provisional); Bars.put(o, "closing", r.closing);
        Bars.put(o, "picks", list);
        Bars.put(o, "considered", ranking.considered()); Bars.put(o, "no_quote", ranking.noQuote()); Bars.put(o, "penny", ranking.penny());
        Bars.put(o, "thin_themes", ranking.thinThemes());
        Bars.put(o, "method", Picks.METHOD);
        Bars.put(o, "note", "테마 분석으로 고른 관찰 후보예요 · 매수·매도 신호가 아니고 주문하지 않아요 · 시세는 지연"
                + (r.closing ? " · 마감 시세 잠정이라 일봉이 오면 조금 바뀔 수 있어요" : r.provisional ? " · 장중 잠정 시세라 마감 뒤에 바뀔 수 있어요" : ""));
        return o;
    }
    /** Each feed with its state in words (no keys or tokens are ever in it). */
    static JSONArray feeds(RadarStore store) {
        JSONObject f = store.read("feeds.json");
        JSONArray out = new JSONArray();
        Map<String, String> names = Map.of("nasdaq_screener", "Nasdaq 시장 전체", "nasdaq_history", "Nasdaq 일봉", "nasdaq_quote", "Nasdaq 장중 시세",
                "yahoo", "Yahoo (보조)", "sec", "SEC 공시");
        for (String k : List.of("nasdaq_screener", "nasdaq_history", "nasdaq_quote", "yahoo", "sec")) {
            JSONObject x = f.optJSONObject(k);
            if (x == null) continue;
            out.put(ThemeMath.Jsonish.obj("id", k, "name", names.get(k), "ok", x.optBoolean("ok"), "at", x.optLong("at"), "at_label", MarketClock.both(x.optLong("at")),
                    "delay", x.optString("delay"), "error", x.optString("error"), "failures", x.optInt("failures"), "last_ok_label", MarketClock.both(x.optLong("last_ok"))));
        }
        // each news source on its own clock (asked at least once), what it gave and why it failed
        JSONObject st = store.read("news_state.json").optJSONObject("sources");
        for (News.Source src : News.SOURCES) {
            JSONObject x = st == null ? null : st.optJSONObject(src.id());
            if (x == null || x.optLong("asked_at") == 0) continue;
            String unit = src.id().equals("gdelt_volume") ? "개 테마" : src.id().equals("sec_fts") ? "개 서사" : "건";
            out.put(ThemeMath.Jsonish.obj("id", "news_" + src.id(), "name", src.label(), "ok", x.optBoolean("ok"), "at", x.optLong("asked_at"),
                    "at_label", MarketClock.both(x.optLong("asked_at")), "delay", src.everyMs() / 3_600_000L + "시간마다 · " + x.optInt("n") + unit, "error", x.optString("error"),
                    "failures", 0, "last_ok_label", x.optLong("last_ok") > 0 ? MarketClock.both(x.optLong("last_ok")) : ""));
        }
        return out;
    }
    static JSONArray newest(List<JSONObject> rows, int n) {
        JSONArray out = new JSONArray();
        for (int i = rows.size() - 1; i >= 0 && out.length() < n; i--) {
            JSONObject x = Engine.copy(rows.get(i));
            if (x.has("at")) Bars.put(x, "at_label", MarketClock.both(x.optLong("at")));
            out.put(x);
        }
        return out;
    }

    // ---- one theme ----

    public static JSONObject detail(RadarStore store, Radar.Run r, String id, long now) {
        JSONObject o = Radar.detail(r, id, store.catalysts(), store.forecasts(), now);
        if (o.length() == 0) return o;
        Bars.put(o, "as_of_date", LocalDate.ofEpochDay(r.asOf).toString()); Bars.put(o, "provisional", r.provisional); Bars.put(o, "closing", r.closing);
        JSONObject rel = new JSONObject();
        for (int i = 0; i < ThemeBook.RELATIONS.size(); i++) Bars.put(rel, ThemeBook.RELATIONS.get(i), ThemeBook.RELATION_LABELS.get(i));
        Bars.put(o, "relation_labels", rel);
        Bars.put(o, "verified_labels", new JSONObject(ThemeBook.VERIFIED_LABELS));
        JSONObject stages = new JSONObject();
        for (int i = 0; i < Catalysts.STAGES.size(); i++) Bars.put(stages, Catalysts.STAGES.get(i), Catalysts.STAGE_LABELS.get(i));
        Bars.put(o, "stage_labels", stages);
        JSONObject risk = store.read("risk.json"), filings = new JSONObject();
        JSONArray ms = o.optJSONArray("member_list");
        if (ms != null) for (int i = 0; i < ms.length(); i++) {
            String s = ms.optJSONObject(i).optString("symbol");
            if (risk.optJSONObject(s) != null) Bars.put(filings, s, risk.optJSONObject(s));
        }
        Bars.put(o, "filings", filings);
        // corporate actions of its members (splits rescaled, a split suspected, a ticker followed) and what the prices are
        List<Actions.Action> acts = Actions.read(store.read("actions.json"));
        JSONObject actions = new JSONObject();
        if (ms != null) for (int i = 0; i < ms.length(); i++) {
            String s = ms.optJSONObject(i).optString("symbol");
            JSONArray mine = new JSONArray();
            for (Actions.Action a : Actions.of(acts, s)) if (!a.kind().equals("conflict")) mine.put(a.toJson());
            if (mine.length() > 0) Bars.put(actions, s, mine);
        }
        Bars.put(o, "actions", actions);
        Bars.put(o, "price_basis", Actions.BASIS);
        // in a session: each member's shares so far (actual) apart from the whole day's estimate, and against its own same time
        if (r.provisional && !r.closing && ms != null) {
            JSONObject stocks = store.read("live.json").optJSONObject("stocks"), mine = new JSONObject();
            if (stocks != null) for (int i = 0; i < ms.length(); i++) {
                String sym = ms.optJSONObject(i).optString("symbol");
                if (stocks.optJSONObject(sym) != null) Bars.put(mine, sym, stocks.optJSONObject(sym));
            }
            Bars.put(o, "intraday", mine);
            Bars.put(o, "intraday_note", "장중 실제: 지금까지 거래된 주식 수(지연 시세) · 하루 추정: 그 수를 이 시각까지의 장중 비율로 나눈 값 · 같은 시각: 그 종목이 지난 거래일 같은 시각까지 거래한 평균의 몇 배인지 (앱이 장중 기록을 "
                    + Intraday.SAME_DAYS + "거래일 넘게 모은 종목만)");
        }
        Bars.put(o, "detections", Detections.view(Detections.read(store.read("detections.json")), id, now - 60L * 86_400_000L, 20));
        // its attention and what it was made of (News.attention: articles, sites, authors, novelty; 자료 부족 when too little)
        JSONObject att = store.read("narratives.json").optJSONObject("attention");
        if (att != null && att.optJSONObject(id) != null) Bars.put(o, "attention", att.optJSONObject(id));
        List<JSONObject> moves = new ArrayList<>();
        for (JSONObject t : store.lines("transitions.jsonl")) if (t.optString("theme").equals(id)) moves.add(t);
        Bars.put(o, "transitions", newest(moves, 30));
        List<JSONObject> runs = new ArrayList<>();
        for (JSONObject a : store.lines("agent_runs.jsonl")) if (has(a.optJSONArray("themes"), id)) runs.add(a);
        Bars.put(o, "research", newest(runs, 20));
        ThemeBook book = store.themes(now);
        JSONArray edges = new JSONArray();
        for (ThemeBook.Edge e : book.allEdges(now)) {
            if (!e.from().equals(id) && !e.to().equals(id)) continue;
            String other = e.from().equals(id) ? e.to() : e.from();
            ThemeBook.Theme t = book.theme(other);
            JSONObject x = e.toJson();
            Bars.put(x, "other", other); Bars.put(x, "other_name", t == null ? other : t.name);
            edges.put(x);
        }
        Bars.put(o, "edges", edges);
        ThemeBook.Theme t = book.theme(id);
        if (t != null) { Bars.put(o, "aliases", new JSONArray(t.aliases)); Bars.put(o, "status", t.status); Bars.put(o, "origin", t.origin); }
        return o;
    }
    static boolean has(JSONArray a, String id) {
        if (a == null) return false;
        for (int i = 0; i < a.length(); i++) if (a.optString(i).equals(id)) return true;
        return false;
    }

    // ---- the theme graph ----

    public static JSONObject graph(RadarStore store, Radar.Run r, long now) {
        ThemeBook book = store.themes(now);
        JSONArray nodes = new JSONArray(), edges = new JSONArray();
        Map<String, Radar.ThemeView> views = new HashMap<>();
        if (r != null) for (Radar.ThemeView v : r.themes) views.put(v.theme.id, v);
        for (ThemeBook.Theme t : book.watched()) {
            Radar.ThemeView v = views.get(t.id);
            nodes.put(ThemeMath.Jsonish.obj("id", t.id, "name", t.name, "group", t.group, "status", t.status, "origin", t.origin,
                    "state", v == null ? "UNDISCOVERED" : v.track.state.name(), "state_label", v == null ? "" : v.track.state.label,
                    "e", v == null ? null : Bars.num(round1(v.score("emerging"))), "members", t.active(now).size()));
        }
        for (ThemeBook.Edge e : book.allEdges(now)) edges.put(e.toJson());
        return ThemeMath.Jsonish.obj("nodes", nodes, "edges", edges, "note", "선은 원인·공급·공통 종목·대체 관계 · 시드 관계는 출처 확인 전 가설");
    }
    static double round1(double x) { return Bars.good(x) ? Math.round(x * 10) / 10.0 : x; }

    // ---- the scanner ----

    /** The run's unusual movers and industry clusters, and the market's biggest moves (from the last screener), delayed. */
    public static JSONObject scanner(RadarStore store, Radar.Run r, long now) {
        JSONObject o = new JSONObject();
        JSONObject ov = Radar.overview(r);
        Bars.put(o, "movers", ov.optJSONArray("movers"));
        Bars.put(o, "clusters", ov.optJSONArray("clusters"));
        List<Feeds.Listing> market = new ArrayList<>();
        long at = Engine.market(store, market);
        Bars.put(o, "market_at", at); Bars.put(o, "market_label", MarketClock.both(at));
        // the screen is a finished session's (Nasdaq renews it some time after the close), never the session going on
        int screenDay = store.read("market.json").optInt("screen_day", -1);
        if (screenDay > 0) Bars.put(o, "market_day", LocalDate.ofEpochDay(screenDay).toString());
        ThemeBook book = store.themes(now);
        List<Feeds.Listing> up = new ArrayList<>();
        for (Feeds.Listing l : market) if (Bars.good(l.changePct()) && Bars.good(l.last()) && l.last() >= 1 && l.volume() > 0 && l.last() * l.volume() >= 2e6) up.add(l);
        up.sort(Comparator.comparingDouble((Feeds.Listing l) -> -l.changePct()));
        JSONArray gain = new JSONArray(), lose = new JSONArray();
        for (int i = 0; i < Math.min(60, up.size()); i++) gain.put(listing(up.get(i), book, now));
        Collections.reverse(up);
        for (int i = 0; i < Math.min(30, up.size()); i++) lose.put(listing(up.get(i), book, now));
        Bars.put(o, "gainers", gain); Bars.put(o, "losers", lose);
        Bars.put(o, "count", market.size());
        Bars.put(o, "note", "Nasdaq 시장 전체 목록" + (screenDay > 0 ? " · " + LocalDate.ofEpochDay(screenDay) + " 장" : "") + " (끝난 장의 목록이라 장중에는 바뀌지 않아요)"
                + " · 거래대금 200만 달러 이상, 1달러 이상 · 상대 거래량은 앱이 모은 마감 화면 평균(5일 이상 모인 종목만)");
        return o;
    }
    static JSONObject listing(Feeds.Listing l, ThemeBook book, long now) {
        return ThemeMath.Jsonish.obj("symbol", l.symbol(), "name", l.name(), "chg", Bars.num(l.changePct()), "last", Bars.num(l.last()),
                "dollars", Bars.num(l.last() * l.volume()), "cap", Bars.num(l.marketCap()), "industry", l.industry(), "themes", new JSONArray(book.themesOf(l.symbol(), now)));
    }

    // ---- the AI research desk ----

    /** routing: what the app chose for each role now (role → label, or why none), from the connected AIs. */
    public static JSONObject desk(RadarStore store, JSONArray routing, int perDay, long now) {
        List<JSONObject> runs = store.lines("agent_runs.jsonl"), calls = store.lines("agent_calls.jsonl");
        JSONObject settings = store.settings();
        int callsPerDay = settings.optInt("ai_calls_per_day", Events.CALLS_PER_DAY), userPerDay = settings.optInt("ai_user_per_day", Events.USER_PER_DAY);
        JSONObject o = new JSONObject();
        Bars.put(o, "routing", routing);
        Bars.put(o, "runs", newest(runs, 80));
        Bars.put(o, "per_day", perDay);
        Bars.put(o, "left_today", Events.budgetLeft(perDay, runs, now));
        // Questions (looks) and requests (model calls) apart: one look may take up to three models.
        Bars.put(o, "calls_per_day", callsPerDay); Bars.put(o, "calls_left", Events.callsLeft(callsPerDay, calls, now));
        Bars.put(o, "user_per_day", userPerDay); Bars.put(o, "user_left", Events.userLeft(userPerDay, runs, now));
        Bars.put(o, "calls", newest(calls, 60));
        Bars.put(o, "usage_today", usageToday(calls, now));
        JSONArray cands = new JSONArray();
        Map<String, List<JSONObject>> by = new HashMap<>();
        for (JSONObject d : store.lines("discoveries.jsonl")) by.computeIfAbsent(d.optString("theme"), k -> new ArrayList<>()).add(d);
        for (ThemeBook.Theme t : store.themes(now).themes) {
            if (!t.origin.equals("discovery") && !t.origin.equals("user")) continue;
            List<JSONObject> ds = by.getOrDefault(t.id, List.of());
            JSONArray engines = new JSONArray(), urls = new JSONArray();
            for (JSONObject d : ds) {
                if (!has(engines, d.optString("by"))) engines.put(d.optString("by"));
                JSONArray u = d.optJSONArray("urls");
                if (u != null) for (int i = 0; i < u.length(); i++) if (!has(urls, u.optString(i))) urls.put(u.optString(i));
            }
            List<String> syms = new ArrayList<>();
            for (ThemeBook.Membership m : t.members) syms.add(m.symbol);
            cands.put(ThemeMath.Jsonish.obj("id", t.id, "name", t.name, "status", t.status, "origin", t.origin, "note", t.note, "symbols", new JSONArray(syms),
                    "found_by", engines, "urls", urls, "promoted", t.status.equals("active")));
        }
        Bars.put(o, "candidates", cands);
        Bars.put(o, "rule", "새 테마 후보는 서로 다른 AI 둘이 출처와 함께 확인하고 출처가 '검증'일 때만 감시 테마가 돼요 · 표 대결로 정하지 않아요 · 출처 없는 주장은 '미확인'으로만 남아요");
        return o;
    }

    /** Today's model calls (KST) by what they came to, the tokens the providers reported, and the calls on a paid key. */
    static JSONObject usageToday(List<JSONObject> calls, long now) {
        java.time.LocalDate today = Instant.ofEpochMilli(now).atZone(MarketClock.KST).toLocalDate();
        int n = 0, ok = 0, invalid = 0, errors = 0, paid = 0; long in = 0, out = 0; boolean unknown = false;
        for (JSONObject c : calls) {
            if (!Instant.ofEpochMilli(c.optLong("at")).atZone(MarketClock.KST).toLocalDate().equals(today)) continue;
            n++;
            String r = c.optString("result");
            if (r.equals("ok") || r.equals("partial")) ok++; else if (r.equals("parse") || r.equals("schema")) invalid++; else if (!r.equals("stopped")) errors++;
            if (c.optBoolean("paid")) paid++;
            if (c.has("tokens_in")) in += c.optLong("tokens_in"); else unknown = true;
            if (c.has("tokens_out")) out += c.optLong("tokens_out");
        }
        return ThemeMath.Jsonish.obj("calls", n, "ok", ok, "invalid", invalid, "errors", errors, "paid_calls", paid, "tokens_in", in, "tokens_out", out,
                "tokens_partial", unknown);
    }

    // ---- the forecast journal ----

    public static JSONObject journal(RadarStore store, long now) {
        List<Journal.Forecast> all = store.forecasts();
        all.sort(Comparator.comparingLong((Journal.Forecast f) -> -f.createdAt));
        JSONArray list = new JSONArray();
        int judged = 0;
        ThemeBook book = store.themes(now);
        for (Journal.Forecast f : all) {
            JSONObject x = f.toJson();
            ThemeBook.Theme t = book.theme(f.theme);
            Bars.put(x, "theme_name", t == null ? f.theme : t.name);
            Bars.put(x, "date", LocalDate.ofEpochDay(f.day).toString());
            list.put(x);
            if (f.judged()) judged++;
        }
        return ThemeMath.Jsonish.obj("forecasts", list, "judged", judged, "open", all.size() - judged,
                "by_kind", Journal.summary(all, "kind"), "by_theme", Journal.summary(all, "theme"), "by_source", Journal.summary(all, "by"),
                "method", "신호를 낸 날의 구성 종목을 다음 거래일 시가에 사서 1·3·5·10·20·60거래일째 종가까지의 동일가중 수익률 − SPY (같은 시각) · 마감에서 읽은 신호라 그 종가로는 살 수 없어요 (이 규칙 전에 매긴 기록은 신호일 종가 기준으로 남겨 두고 표시해요) · 확률은 보정 전이라 적지 않아요 · 왕복 비용 " + Math.round(Engine.COST_BPS) + "bp는 늘 신호에 불리하게 (상승 신호는 빼고 하락 경고는 더해서) · 20거래일에 적중 판정 · 실패한 신호도 지우지 않아요");
    }

    // ---- the backtest lab ----

    /** One theme replayed over [from, to] with the stored bars, a walk-forward check, and the biases it cannot remove. */
    public static JSONObject backtest(RadarStore store, String id, int from, int to, double threshold, long now) {
        return backtest(store, id, from, to, threshold, "then", now);
    }
    /**
     * members: "then" (default: each day the members the radar had then, 지시서 §15) or "today" (today's list for every day,
     * survivorship said so: what the lab did before, kept for comparison).
     */
    public static JSONObject backtest(RadarStore store, String id, int from, int to, double threshold, String members, long now) {
        ThemeBook book = store.themes(now);
        ThemeBook.Theme t = book.theme(id);
        if (t == null) return ThemeMath.Jsonish.obj("error", "테마를 찾지 못했어요.");
        boolean today = "today".equals(members);
        Map<String, Bars> bars = new HashMap<>();
        for (String s : List.of("SPY", "QQQ", "IWM")) bars.put(s, store.bars(s));
        List<ThemeMath.Member> now_ = new ArrayList<>();
        for (ThemeBook.Membership m : t.active(now)) now_.add(new ThemeMath.Member(m.symbol, m.relation, Double.NaN));
        Journal.Links links = Journal.Links.of(Actions.read(store.read("actions.json")));
        Backtest.Composition comp = today ? Backtest.Composition.today(now_) : Backtest.Composition.of(t, links);
        for (String s : comp.symbols()) bars.put(s, store.bars(s));
        Bars spy = bars.get("SPY");
        if (spy == null || spy.size < 80) return ThemeMath.Jsonish.obj("error", "SPY 일봉이 아직 부족해요 (새로 고침을 먼저 해 주세요).");
        int a = from > 0 ? from : spy.day[Math.max(0, spy.size - 260)], b = to > 0 ? to : spy.lastDay();
        ThemeMath.Bench bench = new ThemeMath.Bench(spy, bars.get("QQQ"), bars.get("IWM"));
        Backtest.Config cfg = Backtest.Config.standard(a, b).withThreshold(threshold > 0 ? threshold : 60);
        List<Catalysts.Catalyst> cats = store.catalysts();
        Backtest.Result res = Backtest.run(id, comp, bars, bench, cats, cfg);
        JSONObject o = res.toJson();
        Bars.put(o, "walk_forward", Backtest.walkForward(id, comp, bars, bench, cats, cfg, new double[]{50, 55, 60, 65, 70, 75}, 4));
        Bars.put(o, "config", cfg.toJson());
        Bars.put(o, "members", today ? "today" : "then");
        Bars.put(o, "members_label", today ? "오늘의 구성 종목 (생존 편향)" : "그날의 구성 종목");
        Bars.put(o, "theme", id); Bars.put(o, "theme_name", t.name);
        Bars.put(o, "from_date", LocalDate.ofEpochDay(a).toString()); Bars.put(o, "to_date", LocalDate.ofEpochDay(b).toString());
        return o;
    }
}
