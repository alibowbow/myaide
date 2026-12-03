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
        Engine.Fetch f = Engine.collect(s, net, evening, MetaRadarRegression.NOW);
        Radar.Input in = Engine.input(s, f, evening);
        Radar.Run r = Radar.run(in);
        Engine.after(s, in, r, 16, evening);
        Engine.sec(s, net, Set.of("LAES"), "", evening, MetaRadarRegression.NOW);
        String answer = new JSONObject().put("summary", "NIST가 PQC 전환 일정을 발표했고, 칩 업체의 인증 소식이 이어짐")
                .put("findings", new JSONArray().put(new JSONObject().put("claim", "NIST finalizes PQC migration timeline").put("stage", "law").put("kind", "fact")
                        .put("sources", new JSONArray().put("https://www.nist.gov/news/pqc")).put("published_at", "2026-12-01").put("themes", new JSONArray().put("pqc")))
                        .put(new JSONObject().put("claim", "X에서 대형 계약설 (출처 확인 안 됨)").put("kind", "rumor").put("sources", new JSONArray().put("https://x.com/a/status/1"))))
                .put("new_themes", new JSONArray().put(new JSONObject().put("name", "Quantum Key Distribution Satellites").put("tickers", new JSONArray().put("ARQQ"))
                        .put("sources", new JSONArray().put("https://www.reuters.com/a"))))
                .put("counter", new JSONArray().put("희석 위험: 최근 S-3 등록")).toString();
        Engine.absorb(s, new Events.Ask("policy", List.of("pqc"), "PQC 발화", "a_policy_pqc_1"), answer, new JSONArray().put("https://www.nist.gov/news/pqc"), "chatgpt", "ChatGPT · GPT", evening);
        Engine.failed(s, new Events.Ask("social", List.of("pqc"), "PQC 발화", "a_social_pqc_1"), "grok", "Grok", "한도에 닿았어요 (429)", evening);
        r = Radar.run(Engine.input(s, f, evening));

        put(out, "overview", Pages.overview(s, r, f.notes, evening));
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
        put(out, "status", new JSONObject().put("running", false).put("doing", "").put("started", evening - 60_000).put("finished", evening).put("error", "")
                .put("notes", new JSONArray(f.notes)).put("next", Engine.nextRun(evening, 30)).put("enabled", true));

        // In the session (Dec 3, 11:00 ET): a provisional run on delayed numbers.
        long session = MetaRadarRegression.et(2026, 12, 3, 11, 0);
        Engine.Fetch live = Engine.collect(s, net, session, MetaRadarRegression.NOW);
        Radar.Run pr = Radar.run(Engine.input(s, live, session));
        put(out, "overview_live", Pages.overview(s, pr, live.notes, session));
        System.out.println("MetaRadarSample: " + r.themes.size() + " themes, provisional run " + pr.provisional + " → " + out);
    }
    static void put(Path dir, String name, JSONObject o) throws Exception { Files.writeString(dir.resolve(name + ".json"), o.toString(1)); }
}
