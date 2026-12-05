package dev.jun.gyeot.core.radar;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import org.json.JSONArray;
import org.json.JSONObject;

/**
 * Writes what MetaRadarActivity's /api/* would answer for the fixtures (an evening after the Dec 2 close, one AI look absorbed,
 * a mid-session provisional run for the overview) into a folder, so the screen (assets/radar/radar.html) can be drawn and checked
 * without a phone: tests/browser/radar.test.js serves these files as the app would.
 *   java ... dev.jun.gyeot.core.radar.MetaRadarSample <out dir>
 */
public final class MetaRadarSample {
    public static void main(String[] args) throws Exception {
        Path out = Path.of(args.length > 0 ? args[0] : "build/radar-sample");
        Files.createDirectories(out);
        Map<String, Bars> bars = new HashMap<>();
        JSONObject all = MetaRadarRegression.json("bars.json");
        for (String k : Bars.keys(all)) bars.put(k, Bars.fromJson(all.getJSONObject(k)));
        RadarStore s = new RadarStore(Files.createTempDirectory("radar-sample"));
        MetaRadarRegression.FakeNet net = new MetaRadarRegression.FakeNet(bars, MetaRadarRegression.day(2026, 12, 2));
        long evening = MetaRadarRegression.et(2026, 12, 2, 20, 30);
        // The session of Dec 2 first (11:00 ET, 42% of the close's volumes traded): its sightings are kept and the close settles them.
        long morning = MetaRadarRegression.et(2026, 12, 2, 11, 0);
        net.scale = 0.42; net.tradeAt = "Dec 2, 2026 10:55 AM ET";
        Engine.Fetch m = Engine.collect(s, net, morning, MetaRadarRegression.NOW);
        Radar.Input mi = Engine.input(s, m, morning);
        Engine.after(s, mi, Radar.run(mi), 0, morning);
        net.scale = 1; net.tradeAt = "";
        // started by the user, the job planned and run as the schedule has it (the top line says when it last ran and runs next)
        s.putSettings(new JSONObject(s.settings().toString()).put("started", true).put("enabled", true));
        Engine.planned(s, Engine.nextRun(morning, 30), morning);
        Engine.ran(s, "job", morning, morning + 40_000, true, "", 30);
        Engine.planned(s, MetaRadarRegression.et(2026, 12, 2, 20, 15), evening - 3_600_000L);
        Engine.Fetch f = Engine.collect(s, net, evening, MetaRadarRegression.NOW);
        Engine.ran(s, "job", evening - 60_000, evening, true, "", 30);
        Engine.planned(s, Engine.nextRun(evening, 30), evening);
        Radar.Input in = Engine.input(s, f, evening);
        Radar.Run r = Radar.run(in);
        Engine.after(s, in, r, 16, evening);
        Engine.sec(s, net, Set.of("LAES"), "", evening, MetaRadarRegression.NOW);
        // News, policy, papers and filings from the regression's fixtures (each API's documented format): stories, catalysts, the
        // glass-substrate narrative, its companies from SEC full-text search and the candidate theme they make.
        Engine.news(s, new MetaRadarRegression.NewsNet(), "준 radar@example.com", evening, MetaRadarRegression.NOW);
        String answer = new JSONObject().put("summary", "NIST가 PQC 전환 일정을 발표했고, 칩 업체의 인증 소식이 이어짐")
                .put("findings", new JSONArray().put(new JSONObject().put("claim", "NIST finalizes PQC migration timeline").put("stage", "law").put("kind", "fact")
                        .put("sources", new JSONArray().put("https://www.nist.gov/news/pqc")).put("published_at", "2026-12-01").put("themes", new JSONArray().put("pqc")))
                        .put(new JSONObject().put("claim", "X에서 대형 계약설 (출처 확인 안 됨)").put("kind", "rumor").put("sources", new JSONArray().put("https://x.com/a/status/1"))))
                .put("new_themes", new JSONArray().put(new JSONObject().put("name", "Quantum Key Distribution Satellites").put("tickers", new JSONArray().put("ARQQ"))
                        .put("sources", new JSONArray().put("https://www.reuters.com/a"))))
                .put("counter", new JSONArray().put("희석 위험: 최근 S-3 등록")).toString();
        Engine.absorb(s, new Events.Ask("policy", List.of("pqc"), "PQC 발화", "a_policy_pqc_1"), answer, new JSONArray().put("https://www.nist.gov/news/pqc"), "chatgpt", "ChatGPT · GPT", evening);
        Engine.failed(s, new Events.Ask("social", List.of("pqc"), "PQC 발화", "a_social_pqc_1"), "grok", "Grok", "한도에 닿았어요 (429)", evening);
        // The same event from another AI (one catalyst, two reports), and a claim whose address leads nowhere; then the pages read.
        String again = new JSONObject().put("summary", "NIST 일정 확정")
                .put("findings", new JSONArray().put(new JSONObject().put("claim", "NIST finalized its PQC migration timeline").put("stage", "law").put("kind", "fact")
                        .put("quote", "NIST finalized the timeline for federal agencies to migrate to post-quantum cryptography.")
                        .put("sources", new JSONArray().put("https://www.reuters.com/technology/nist-pqc-2026-12-01/?utm_source=x")).put("published_at", "2026-12-01").put("themes", new JSONArray().put("pqc")))
                        .put(new JSONObject().put("claim", "SEALSQ wins $120 million Pentagon PQC chip order").put("stage", "contract").put("kind", "fact")
                        .put("sources", new JSONArray().put("https://www.reuters.com/made-up-sealsq-order")).put("themes", new JSONArray().put("pqc")).put("tickers", new JSONArray().put("LAES"))))
                .toString();
        Engine.absorb(s, new Events.Ask("corporate", List.of("pqc"), "PQC 발화", "a_corporate_pqc_1"), again, new JSONArray(), "grok", "Grok · grok-4", evening + 600_000L);
        MetaRadarRegression.PageNet pages = new MetaRadarRegression.PageNet();
        pages.pages.put("https://www.nist.gov/news/pqc", new Engine.Reply(200, MetaRadarRegression.article("NIST finalizes PQC migration timeline", "2026-12-01T15:00:00Z",
                "<p>NIST finalized the timeline for federal agencies to migrate to post-quantum cryptography.</p><p>Agencies must inventory their systems by 2027.</p>")));
        pages.pages.put("https://www.reuters.com/technology/nist-pqc-2026-12-01/?utm_source=x", new Engine.Reply(200, MetaRadarRegression.article("US sets quantum-safe deadline", "2026-12-01T18:00:00Z",
                "<p>NIST finalized the timeline for federal agencies to migrate to post-quantum cryptography, the agency said on Monday.</p>")));
        Engine.checkSources(s, pages, 20, "", evening + 1_200_000L, MetaRadarRegression.NOW, () -> false);
        r = Radar.run(Engine.input(s, f, evening));

        put(out, "overview", Pages.overview(s, r, f.notes, evening));
        // The fixture's Dec 2 close has no early candidates (the quantum names had all run): the screen's early card is also drawn
        // from the regression's made market (planted co-moving stocks, an accumulating one, ones that ran), labelled as made.
        MetaRadarRegression.Market mk = MetaRadarRegression.market(7, 250, 45, true);
        MetaRadarRegression.add(mk, "ACCU", "Industrial Machinery", 0.015, i -> i >= -5 ? 9_000_000 : 3_000_000, i -> i >= -5 ? 0.0 : Double.NaN, 45, 45);
        MetaRadarRegression.add(mk, "RUNR", "EDP Services", 0.02, i -> 3_000_000, i -> i >= -20 ? 0.03 : Double.NaN, 45, 45);
        put(out, "early_example", Early.run(Panel.of(mk.bars, MetaRadarRegression.day(2026, 12, 2), Panel.KEEP), mk.list, mk.spy,
                Map.of("PLA", List.of("pqc")), Map.of("ACCU", 2)).toJson(40));
        // A narrative still outside the themes (no SEC contact, so not registered), for the card's own drawing.
        RadarStore s0 = new RadarStore(Files.createTempDirectory("radar-sample-news"));
        s0.putThemes(ThemeBook.seeds(0));
        Engine.news(s0, new MetaRadarRegression.NewsNet(), "", evening, MetaRadarRegression.NOW);
        put(out, "narratives_example", s0.read("narratives.json"));
        put(out, "graph", Pages.graph(s, r, evening));
        put(out, "scanner", Pages.scanner(s, r, evening));
        put(out, "picks", Pages.picks(s, r, evening));
        put(out, "journal", Pages.journal(s, evening));
        put(out, "settings", Pages.settings(s));
        JSONArray routing = new JSONArray();
        for (Agents.Role role : Agents.ROLES) {
            JSONObject x = new JSONObject().put("role", role.id()).put("label", role.label()).put("need", role.need().name());
            if (role.need() == Agents.Need.NONE) x.put("by", "엔진 (AI 없이 계산)");
            else if (role.need() == Agents.Need.X) x.put("by", "Grok · grok-4").put("then", new JSONArray().put("ChatGPT · gpt"));
            else x.put("by", "ChatGPT · gpt").put("then", new JSONArray().put("Grok · grok-4"));
            routing.put(x);
        }
        put(out, "desk", Pages.desk(s, routing, 16, evening));
        Path details = out.resolve("detail");
        Files.createDirectories(details);
        for (Radar.ThemeView v : r.themes) put(details, v.theme.id, Pages.detail(s, r, v.theme.id, evening));
        put(out, "backtest", Pages.backtest(s, "quantum_security_chips", 0, 0, 60, evening));
        // Corporate actions as the engine writes them (the screen test puts them on a member): a split, one suspected, a ticker change.
        put(out, "actions_example", Actions.write(List.of(), List.of(
                new Actions.Action("LAES", "split", MetaRadarRegression.day(2026, 11, 20), 0.1, "applied", evening, "nasdaq", "", "", 0),
                new Actions.Action("LAES", "split_suspected", MetaRadarRegression.day(2026, 12, 2), 0.2, "pending", evening, "nasdaq", "", "", 0),
                new Actions.Action("LAES", "ticker_change", MetaRadarRegression.day(2026, 12, 2), Double.NaN, "applied", evening, "sec", "", "LAESN", 1951222L))));

        // 환승 분석: a pair that cannot be compared, one without the AI, and IONQ → LAES with the AI's answer (the newest).
        Switch.save(s, Switch.analyze(Switch.inputFrom(s, "ZZZZ", "LAES", r, evening - 120_000, new java.util.ArrayList<>())));
        Switch.save(s, Switch.analyze(Switch.inputFrom(s, "QBTS", "NXPI", r, evening - 60_000, new java.util.ArrayList<>())));
        JSONObject sw = Switch.analyze(Switch.inputFrom(s, "IONQ", "LAES", r, evening, new java.util.ArrayList<>()));
        String swId = Switch.save(s, sw);
        String other = sw.getJSONArray("alternatives").getJSONObject(0).getString("symbol");
        String reply = new JSONObject().put("verdict", "partial").put("summary", "LAES는 PQC 일정으로 흐름이 붙었지만 20일선 위로 많이 올라 나눠 옮기는 편이 나아요")
                .put("for", new JSONArray().put("NIST PQC 전환 일정 발표 뒤 보안칩 수요 기대").put("B/A 비율이 50일 평균 위"))
                .put("against", new JSONArray().put("IONQ 실적 발표가 2주 안에 있어요").put("LAES 최근 S-3 등록 (희석 가능성)"))
                .put("watch", new JSONArray().put("LAES가 20일선을 지키는지"))
                .put("events", new JSONArray().put(new JSONObject().put("symbol", "IONQ").put("date", "2026-12-10").put("what", "분기 실적 발표").put("source", "https://investors.ionq.com/events")))
                .put("news", new JSONArray().put(new JSONObject().put("symbol", "LAES").put("title", "SEALSQ, PQC 칩 인증 획득 <b>굵게</b>").put("date", "2026-12-01").put("stance", "positive").put("url", "https://www.sealsq.com/news/pqc"))
                        .put(new JSONObject().put("symbol", "IONQ").put("title", "IonQ, 새 시스템 공개").put("date", "2026-11-28").put("stance", "mixed").put("url", "https://ionq.com/news/system")))
                .put("picks", new JSONArray().put(new JSONObject().put("symbol", other).put("why", "같은 흐름 안에서 덜 오른 종목"))
                        .put(new JSONObject().put("symbol", "NVDA").put("why", "레이더 밖이지만 양자 시뮬레이션 수요").put("sources", new JSONArray().put("https://nvidianews.nvidia.com/news/quantum")))).toString();
        Switch.withAi(sw, Switch.readAi(reply, new JSONArray().put("https://www.nist.gov/news/pqc"), sw, "ChatGPT · GPT", evening + 30_000));
        Switch.save(s, sw);
        put(out, "switch", Switch.page(s, "", evening));
        Path switches = out.resolve("switch");
        Files.createDirectories(switches);
        JSONArray items = Switch.page(s, "", evening).getJSONArray("items");
        for (int i = 0; i < items.length(); i++) put(switches, items.getJSONObject(i).getString("id"), Switch.page(s, items.getJSONObject(i).getString("id"), evening));
        System.out.println("MetaRadarSample: 환승 " + swId + " " + sw.optString("verdict_label") + " " + sw.opt("score"));
        put(out, "status", new JSONObject().put("running", false).put("doing", "").put("started", evening - 60_000).put("finished", evening).put("error", "")
                .put("notes", new JSONArray(f.notes)).put("next", Engine.nextRun(evening, 30)).put("enabled", true));

        // In the session (Dec 3, 11:00 ET): a provisional run on delayed numbers.
        long session = MetaRadarRegression.et(2026, 12, 3, 11, 0);
        net.scale = 0.42; net.tradeAt = "Dec 3, 2026 10:55 AM ET";
        Engine.Fetch live = Engine.collect(s, net, session, MetaRadarRegression.NOW);
        Engine.ran(s, "job", session - 30_000, session, true, "", 30);
        Engine.planned(s, Engine.nextRun(session, 30), session);
        Radar.Input li = Engine.input(s, live, session);
        Radar.Run pr = Radar.run(li);
        Engine.after(s, li, pr, 0, session);
        put(out, "overview_live", Pages.overview(s, pr, live.notes, session));
        String liveTheme = pr.themes.stream().filter(v -> v.snap.has()).findFirst().map(v -> v.theme.id).orElse("");
        put(out, "detail_live", Pages.detail(s, pr, liveTheme, session));
        // After that session's evening (Dec 3, 21:00 ET): Nasdaq's daily bars for 12/3 not posted yet, the close read from the
        // watchlist's quotes (the day with no time) as a provisional run of the closed session (core/radar/Closing).
        long night = MetaRadarRegression.et(2026, 12, 3, 21, 0);
        net.scale = 1; net.tradeAt = "Dec 3, 2026"; net.stockAt = "Dec 3, 2026";
        Engine.Fetch close = Engine.collect(s, net, night, MetaRadarRegression.NOW);
        Engine.due(s, close);
        Engine.ran(s, "job", night - 40_000, night, true, "", 30);
        Engine.planned(s, Engine.nextRun(s, night, 30), night);
        Radar.Input ci = Engine.input(s, close, night);
        Radar.Run cr = Radar.run(ci);
        Engine.after(s, ci, cr, 0, night);
        put(out, "overview_closing", Pages.overview(s, cr, close.notes, night));
        put(out, "picks_closing", Pages.picks(s, cr, night));
        put(out, "detail_closing", Pages.detail(s, cr, liveTheme, night));
        System.out.println("MetaRadarSample: " + r.themes.size() + " themes, provisional runs " + m.provisional + "/" + pr.provisional + ", closing " + cr.closing + ", detections "
                + Detections.tally(Detections.read(s.read("detections.json")), 0) + " → " + out);
    }
    static void put(Path dir, String name, JSONObject o) throws Exception { Files.writeString(dir.resolve(name + ".json"), o.toString(1)); }
}
