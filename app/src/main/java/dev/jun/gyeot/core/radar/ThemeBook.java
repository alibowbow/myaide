package dev.jun.gyeot.core.radar;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import org.json.JSONArray;
import org.json.JSONObject;

/**
 * The themes, their members and the links between them: a many-to-many graph (a company sits in several themes; a theme
 * links to others by cause, supply, overlap or substitution). Every membership carries its relation (direct, core supplier,
 * supply chain, customer, competitor, substitute, indirect, speculative, unverified), its basis, its sources, a confidence,
 * when it was last checked and until when it holds. The seeds below are the app's starting list from general knowledge:
 * they are marked "seed" (출처 확인 전) and stay low-confidence until a research run attaches sources; a name that only
 * shares a keyword is listed as excluded with why (Quantum Corporation is storage, not quantum computing). Plain Java
 * (tools/MetaRadarRegression).
 */
public final class ThemeBook {
    public static final List<String> RELATIONS = List.of("direct", "core_supplier", "supply_chain", "customer", "competitor", "substitute",
            "indirect", "speculative", "unverified");
    public static final List<String> RELATION_LABELS = List.of("직접 수혜", "핵심 기술 공급자", "공급망 수혜", "고객사", "경쟁사", "대체재",
            "간접 수혜", "투기적 연관", "연관성 미확인");
    public static String relationLabel(String r) {
        int i = RELATIONS.indexOf(r);
        return i < 0 ? "연관성 미확인" : RELATION_LABELS.get(i);
    }
    public static final Map<String, String> VERIFIED_LABELS = Map.of("seed", "시드 · 출처 확인 전", "ai_sourced", "AI 조사 · 출처 있음",
            "official", "공식 자료 확인", "refuted", "반박됨");

    public static final class Membership {
        public String symbol = "", relation = "unverified", basis = "", verified = "seed", excludedWhy = "";
        public final List<String> sources = new ArrayList<>();
        public double confidence = 0.3;
        public long checkedAt, validFrom, validUntil;
        public boolean excluded;

        public boolean activeAt(long t) { return !excluded && !verified.equals("refuted") && (validFrom == 0 || validFrom <= t) && (validUntil == 0 || t <= validUntil); }
        public JSONObject toJson() {
            JSONObject o = new JSONObject();
            Bars.put(o, "symbol", symbol); Bars.put(o, "relation", relation); Bars.put(o, "basis", basis); Bars.put(o, "verified", verified);
            Bars.put(o, "sources", new JSONArray(sources)); Bars.put(o, "confidence", confidence); Bars.put(o, "checked_at", checkedAt);
            Bars.put(o, "valid_from", validFrom); Bars.put(o, "valid_until", validUntil); Bars.put(o, "excluded", excluded); Bars.put(o, "excluded_why", excludedWhy);
            return o;
        }
        static Membership fromJson(JSONObject o) {
            Membership m = new Membership();
            m.symbol = o.optString("symbol"); m.relation = o.optString("relation", "unverified"); m.basis = o.optString("basis");
            m.verified = o.optString("verified", "seed"); m.confidence = o.optDouble("confidence", 0.3); m.checkedAt = o.optLong("checked_at");
            m.validFrom = o.optLong("valid_from"); m.validUntil = o.optLong("valid_until"); m.excluded = o.optBoolean("excluded");
            m.excludedWhy = o.optString("excluded_why");
            Catalysts.strings(o.optJSONArray("sources"), m.sources);
            return m;
        }
    }

    public static final class Theme {
        public String id = "", name = "", group = "", status = "active", etf = "", origin = "seed", mergedInto = "", note = "";
        public final List<String> keywords = new ArrayList<>(), aliases = new ArrayList<>();
        public final List<Membership> members = new ArrayList<>();
        public int version = 1;
        public long createdAt, changedAt;

        public List<Membership> active(long t) {
            List<Membership> out = new ArrayList<>();
            for (Membership m : members) if (m.activeAt(t)) out.add(m);
            return out;
        }
        public Membership member(String symbol) {
            for (Membership m : members) if (m.symbol.equalsIgnoreCase(symbol)) return m;
            return null;
        }
        /** Share of active members whose link has a source (AI research with sources, or official). */
        public double verifiedShare(long t) {
            List<Membership> a = active(t);
            if (a.isEmpty()) return Double.NaN;
            int n = 0;
            for (Membership m : a) if (m.verified.equals("ai_sourced") || m.verified.equals("official")) n++;
            return (double) n / a.size();
        }
        public JSONObject toJson() {
            JSONObject o = new JSONObject();
            Bars.put(o, "id", id); Bars.put(o, "name", name); Bars.put(o, "group", group); Bars.put(o, "status", status); Bars.put(o, "etf", etf);
            Bars.put(o, "origin", origin); Bars.put(o, "merged_into", mergedInto); Bars.put(o, "note", note);
            Bars.put(o, "keywords", new JSONArray(keywords)); Bars.put(o, "aliases", new JSONArray(aliases)); Bars.put(o, "version", version);
            Bars.put(o, "created_at", createdAt); Bars.put(o, "changed_at", changedAt);
            JSONArray ms = new JSONArray();
            for (Membership m : members) ms.put(m.toJson());
            Bars.put(o, "members", ms);
            return o;
        }
        static Theme fromJson(JSONObject o) {
            Theme t = new Theme();
            t.id = o.optString("id"); t.name = o.optString("name"); t.group = o.optString("group"); t.status = o.optString("status", "active");
            t.etf = o.optString("etf"); t.origin = o.optString("origin", "seed"); t.mergedInto = o.optString("merged_into"); t.note = o.optString("note");
            t.version = o.optInt("version", 1); t.createdAt = o.optLong("created_at"); t.changedAt = o.optLong("changed_at");
            Catalysts.strings(o.optJSONArray("keywords"), t.keywords); Catalysts.strings(o.optJSONArray("aliases"), t.aliases);
            JSONArray ms = o.optJSONArray("members");
            if (ms != null) for (int i = 0; i < ms.length(); i++) if (ms.optJSONObject(i) != null) t.members.add(Membership.fromJson(ms.optJSONObject(i)));
            return t;
        }
    }

    /** A link between two themes: cause, supply, overlap or substitute; seeded ones are hypotheses until a source backs them. */
    public record Edge(String from, String to, String kind, String basis, List<String> sources, double confidence, long checkedAt) {
        public JSONObject toJson() {
            JSONObject o = new JSONObject();
            Bars.put(o, "from", from); Bars.put(o, "to", to); Bars.put(o, "kind", kind); Bars.put(o, "basis", basis);
            Bars.put(o, "sources", new JSONArray(sources)); Bars.put(o, "confidence", confidence); Bars.put(o, "checked_at", checkedAt);
            return o;
        }
        static Edge fromJson(JSONObject o) {
            List<String> s = new ArrayList<>();
            Catalysts.strings(o.optJSONArray("sources"), s);
            return new Edge(o.optString("from"), o.optString("to"), o.optString("kind"), o.optString("basis"), s, o.optDouble("confidence", 0.3), o.optLong("checked_at"));
        }
    }

    public final List<Theme> themes = new ArrayList<>();
    public final List<Edge> edges = new ArrayList<>();
    /** The seed themes this book has had (saved): a seed added in a later version is added once, never again after that. */
    public final Set<String> seenSeeds = new LinkedHashSet<>();

    public Theme theme(String id) {
        for (Theme t : themes) if (t.id.equals(id)) return t;
        return null;
    }
    /** Themes that are watched: active, candidate and latent (dormant ones are still computed, merged and archived are not). */
    public List<Theme> watched() {
        List<Theme> out = new ArrayList<>();
        for (Theme t : themes) if (!t.status.equals("merged") && !t.status.equals("archived")) out.add(t);
        return out;
    }
    /** Every symbol any watched theme holds, plus the benchmarks and the themes' reference ETFs. */
    public Set<String> symbols(long t) {
        Set<String> out = new LinkedHashSet<>(List.of("SPY", "QQQ", "IWM"));
        for (Theme th : watched()) {
            for (Membership m : th.active(t)) out.add(m.symbol);
            if (!th.etf.isEmpty()) out.add(th.etf);
        }
        return out;
    }
    public List<String> themesOf(String symbol, long t) {
        List<String> out = new ArrayList<>();
        for (Theme th : watched()) { Membership m = th.member(symbol); if (m != null && m.activeAt(t)) out.add(th.id); }
        return out;
    }

    public JSONObject toJson() {
        JSONObject o = new JSONObject();
        JSONArray t = new JSONArray(), e = new JSONArray();
        for (Theme th : themes) t.put(th.toJson());
        for (Edge ed : edges) e.put(ed.toJson());
        Bars.put(o, "themes", t); Bars.put(o, "edges", e); Bars.put(o, "seen_seeds", new JSONArray(seenSeeds));
        return o;
    }
    public static ThemeBook fromJson(JSONObject o) {
        ThemeBook b = new ThemeBook();
        if (o == null) return b;
        JSONArray t = o.optJSONArray("themes"), e = o.optJSONArray("edges");
        if (t != null) for (int i = 0; i < t.length(); i++) if (t.optJSONObject(i) != null) b.themes.add(Theme.fromJson(t.optJSONObject(i)));
        if (e != null) for (int i = 0; i < e.length(); i++) if (e.optJSONObject(i) != null) b.edges.add(Edge.fromJson(e.optJSONObject(i)));
        JSONArray seen = o.optJSONArray("seen_seeds");
        if (seen != null) for (int i = 0; i < seen.length(); i++) b.seenSeeds.add(seen.optString(i));
        // A book saved before seen_seeds: themes are never deleted (only archived or merged), so every seed it lacks came later.
        else for (Theme th : b.themes) b.seenSeeds.add(th.id);
        return b;
    }
    /**
     * The seeds of this version that the book has never had, added once (with their links to themes it has), and every seed marked
     * seen. Returns how many themes were added. A seed the user archived or merged stays as they left it.
     */
    public int addNewSeeds(ThemeBook seeds) {
        int added = 0;
        for (Theme s : seeds.themes) {
            if (seenSeeds.contains(s.id)) continue;
            seenSeeds.add(s.id);
            if (theme(s.id) != null) continue;
            themes.add(s); added++;
        }
        if (added > 0) for (Edge ed : seeds.edges) {
            if (theme(ed.from()) == null || theme(ed.to()) == null) continue;
            boolean has = false;
            for (Edge x : edges) if (x.from().equals(ed.from()) && x.to().equals(ed.to()) && x.kind().equals(ed.kind())) { has = true; break; }
            if (!has) edges.add(ed);
        }
        return added;
    }

    // ---- changes (each one bumps the theme's version; the store keeps the old version and an audit line) ----

    /**
     * A research finding about a company and a theme. Only a finding with at least one usable source changes a membership;
     * an official or filing source makes it "official". A finding that a company is not related (refuted) excludes it with the
     * reason. Returns what changed in words, "" when nothing did.
     */
    public String applyFinding(String themeId, String symbol, String relation, String basis, List<String> urls, double confidence, boolean refuted, long now) {
        Theme th = theme(themeId);
        if (th == null || symbol == null || symbol.isBlank()) return "";
        List<String> usable = new ArrayList<>();
        for (String u : urls) if (!Catalysts.host(u).isEmpty()) usable.add(u);
        if (usable.isEmpty()) return "";
        String sym = symbol.trim().toUpperCase(Locale.ROOT);
        Membership m = th.member(sym);
        boolean added = m == null;
        if (added) { m = new Membership(); m.symbol = sym; m.validFrom = now; th.members.add(m); }
        String before = m.relation + "/" + m.verified;
        if (refuted) {
            m.excluded = true; m.excludedWhy = basis; m.verified = "refuted";
        } else {
            if (RELATIONS.contains(relation)) m.relation = relation;
            m.basis = basis == null ? "" : basis.trim();
            m.verified = hasOfficial(usable) ? "official" : "ai_sourced";
            m.excluded = false; m.excludedWhy = "";
        }
        for (String u : usable) if (!m.sources.contains(u)) m.sources.add(u);
        m.confidence = Math.max(0.05, Math.min(0.95, confidence));
        m.checkedAt = now;
        m.validUntil = now + 180L * 86_400_000L;
        th.version++; th.changedAt = now;
        String after = m.relation + "/" + m.verified;
        if (added) return sym + " → " + th.name + " 추가 (" + relationLabel(m.relation) + ")";
        return before.equals(after) ? sym + " · " + th.name + " 근거 갱신" : sym + " · " + th.name + " " + before + " → " + after;
    }
    static boolean hasOfficial(List<String> urls) {
        for (String u : urls) { String k = Catalysts.kind(u); if (k.equals("official") || k.equals("filing")) return true; }
        return false;
    }

    /** A new candidate theme from discovery (status candidate, origin discovery); "" if one with that id exists already. */
    public String addCandidate(String name, List<String> keywords, List<String> symbols, String why, long now) {
        String id = "c_" + slug(name);
        if (theme(id) != null) return "";
        Theme t = new Theme();
        t.id = id; t.name = name.trim(); t.group = "신규 후보"; t.status = "candidate"; t.origin = "discovery"; t.note = why == null ? "" : why;
        t.keywords.addAll(keywords); t.createdAt = now; t.changedAt = now;
        for (String s : symbols) {
            Membership m = new Membership();
            m.symbol = s.trim().toUpperCase(Locale.ROOT); m.relation = "unverified"; m.verified = "seed"; m.basis = "신규 테마 후보 탐지 (검증 전)";
            m.confidence = 0.2; m.validFrom = now;
            if (!m.symbol.isEmpty()) t.members.add(m);
        }
        themes.add(t);
        return id;
    }
    /** Promotes a candidate (independently verified) or demotes; merges one theme into another (its members join, its id stays as alias). */
    public boolean setStatus(String id, String status, long now) {
        Theme t = theme(id);
        if (t == null || t.status.equals(status)) return false;
        t.status = status; t.version++; t.changedAt = now;
        return true;
    }
    public boolean merge(String fromId, String intoId, long now) {
        Theme from = theme(fromId), into = theme(intoId);
        if (from == null || into == null || from == into) return false;
        for (Membership m : from.members) if (into.member(m.symbol) == null) into.members.add(m);
        into.aliases.add(from.name); into.keywords.addAll(from.keywords);
        from.status = "merged"; from.mergedInto = intoId; from.version++; from.changedAt = now;
        into.version++; into.changedAt = now;
        return true;
    }
    /**
     * A ticker change (followed by the company's SEC CIK): every theme holding `from` now also holds `to` with the same link
     * (relation, basis, sources, how it was verified), and `from` ends now: its valid_until, not an exclusion, so a backtest of
     * the days before still has it (point-in-time membership). Returns how many themes changed.
     */
    public int follow(String from, String to, String why, long now) {
        int n = 0;
        for (Theme t : themes) {
            Membership old = t.member(from);
            if (old == null || !old.activeAt(now)) continue;
            if (t.member(to) == null) {
                Membership m = new Membership();
                m.symbol = to; m.relation = old.relation; m.basis = old.basis; m.verified = old.verified; m.sources.addAll(old.sources);
                m.confidence = old.confidence; m.checkedAt = old.checkedAt; m.validFrom = now; m.validUntil = old.validUntil;
                t.members.add(m);
            }
            old.validUntil = now; old.excludedWhy = why;
            t.version++; t.changedAt = now; n++;
        }
        return n;
    }
    /** A security gone from the market (delisted or acquired): its memberships end now and stay for the days before. */
    public int end(String symbol, String why, long now) {
        int n = 0;
        for (Theme t : themes) {
            Membership m = t.member(symbol);
            if (m == null || !m.activeAt(now)) continue;
            m.validUntil = now; m.excludedWhy = why;
            t.version++; t.changedAt = now; n++;
        }
        return n;
    }
    public boolean rename(String id, String name, long now) {
        Theme t = theme(id);
        if (t == null || name == null || name.isBlank() || t.name.equals(name.trim())) return false;
        t.aliases.add(t.name); t.name = name.trim(); t.version++; t.changedAt = now;
        return true;
    }
    static String slug(String s) {
        String x = s.toLowerCase(Locale.ROOT).replaceAll("[^a-z0-9가-힣]+", "_").replaceAll("^_+|_+$", "");
        if (x.length() > 32) x = x.substring(0, 32);
        return x.isEmpty() ? Long.toHexString(s.hashCode() & 0xffffffffL) : x;
    }

    /** Edges plus overlaps computed from shared members (two themes sharing two or more active members are linked). */
    public List<Edge> allEdges(long t) {
        List<Edge> out = new ArrayList<>(edges);
        List<Theme> w = watched();
        for (int i = 0; i < w.size(); i++) for (int j = i + 1; j < w.size(); j++) {
            Set<String> a = new LinkedHashSet<>();
            for (Membership m : w.get(i).active(t)) a.add(m.symbol);
            List<String> shared = new ArrayList<>();
            for (Membership m : w.get(j).active(t)) if (a.contains(m.symbol)) shared.add(m.symbol);
            if (shared.size() >= 2) out.add(new Edge(w.get(i).id, w.get(j).id, "shared", "공통 종목 " + String.join(", ", shared), List.of(), 0.5, 0));
        }
        return out;
    }

    // ---- seeds ----

    /** Relation codes in the seed table. */
    static final Map<String, String> CODES = Map.of("d", "direct", "c", "core_supplier", "s", "supply_chain", "cu", "customer", "co", "competitor",
            "sb", "substitute", "i", "indirect", "sp", "speculative", "u", "unverified");

    /** id | group | name | keywords | reference ETF | members (SYMBOL:code) */
    static final String[] SEEDS = {
        "gpu|AI·컴퓨팅|GPU|gpu, graphics processor, ai accelerator, cuda, data center gpu|SMH|NVDA:d AMD:d INTC:co",
        "hbm|AI·컴퓨팅|HBM|high bandwidth memory, hbm, hbm4, dram|SMH|MU:d AMAT:s LRCX:s KLAC:s ONTO:s",
        "asic|AI·컴퓨팅|맞춤형 AI 반도체(ASIC)|asic, custom silicon, xpu, tpu, custom accelerator|SMH|AVGO:d MRVL:d ALAB:s CRDO:s ARM:i SNPS:c CDNS:c",
        "ai_inference|AI·컴퓨팅|AI 추론 반도체|inference chip, inference accelerator, inference compute|SMH|NVDA:d AMD:d QCOM:i GSIT:sp",
        "edge_ai|AI·컴퓨팅|엣지·온디바이스 AI|edge ai, on-device ai, npu, ai pc, edge inference||QCOM:d ARM:c AMBA:d LSCC:d CEVA:c SYNA:d NXPI:i",
        "photonics|AI·컴퓨팅|광반도체·실리콘 포토닉스|silicon photonics, co-packaged optics, optical interconnect, optical transceiver, photonic computing||COHR:d LITE:d AAOI:d CIEN:d FN:s MRVL:i CRDO:i POET:sp LWLG:sp",
        "neuromorphic|AI·컴퓨팅|뉴로모픽·메모리 내 연산|neuromorphic, compute-in-memory, in-memory computing, analog ai||IBM:i INTC:i GSIT:sp",
        "ai_agents|AI·컴퓨팅|AI 에이전트|ai agent, agentic ai, autonomous agent, agent platform|IGV|CRM:d NOW:d PLTR:d PATH:d MSFT:i AI:sp",
        "physical_ai|AI·컴퓨팅|피지컬 AI·월드 모델|physical ai, world model, embodied ai, robot foundation model|BOTZ|TSLA:d SYM:d NVDA:c TER:i",
        "quantum_computing|보안·양자|양자컴퓨터|quantum computer, qubit, quantum processor, quantum advantage, error correction|QTUM|IONQ:d RGTI:d QBTS:d QUBT:d INFQ:d XNDU:d IBM:i GOOGL:i HON:i",
        "pqc|보안·양자|양자내성암호(PQC)|post-quantum, pqc, quantum-safe, quantum resistant, ml-kem, ml-dsa, cnsa 2.0, fips 203, harvest now decrypt later||LAES:d ARQQ:d BTQ:d RMBS:c PANW:i",
        "quantum_security_chips|보안·양자|양자보안 반도체|post-quantum chip, quantum-safe secure element, qs7001, pqc hardware, secure microcontroller||LAES:d RMBS:c NXPI:i MCHP:i",
        "quantum_network|보안·양자|양자통신·센서·난수|quantum key distribution, qkd, quantum network, quantum sensing, qrng, quantum random number||IONQ:d QUBT:d ARQQ:i LAES:sp",
        "agent_security|보안·양자|AI 에이전트 보안|ai agent security, agentic security, llm security, prompt injection, ai firewall, ai governance|CIBR|PANW:d CRWD:d ZS:d S:d NET:i OKTA:i",
        "machine_identity|보안·양자|디지털 인증·머신 아이덴티티|machine identity, digital certificate, pki, non-human identity, passkey, identity security|CIBR|OKTA:d SAIL:d PANW:i LAES:i",
        "root_of_trust|보안·양자|하드웨어 신뢰점·기밀 컴퓨팅|hardware root of trust, confidential computing, trusted execution environment, hsm||RMBS:d LSCC:d AMD:i INTC:i NVDA:i",
        "cybersecurity|보안·양자|사이버보안|cybersecurity, ransomware, zero trust, endpoint security, siem, cyberattack|CIBR|CRWD:d PANW:d ZS:d FTNT:d S:d NET:d CHKP:d QLYS:d TENB:d RPD:d VRNS:d OKTA:d",
        "data_sovereignty|보안·양자|데이터 주권·소버린 AI|data sovereignty, sovereign ai, sovereign cloud, data localization||NBIS:d ORCL:i SNOW:i",
        "humanoid|로봇·자동화|휴머노이드|humanoid, humanoid robot, optimus, bipedal robot|BOTZ|TSLA:d XPEV:d NVDA:c TER:i RR:sp",
        "service_robots|로봇·자동화|서비스 로봇|service robot, delivery robot, security robot, sidewalk robot||SERV:d RR:d KSCP:d",
        "industrial_robots|로봇·자동화|산업용 로봇·자율 제조|industrial robot, factory automation, cobot, autonomous manufacturing, warehouse automation|ROBO|ROK:d TER:d SYM:d CGNX:d",
        "medical_robots|로봇·자동화|의료 로봇|surgical robot, medical robot, robotic surgery||ISRG:d PRCT:d MBOT:sp",
        "autonomous_driving|로봇·자동화|자율주행|autonomous driving, robotaxi, self-driving, lidar, adas||TSLA:d MBLY:d PONY:d WRD:d AUR:d HSAI:s OUST:s INVZ:s GOOGL:i",
        "drones_defense|로봇·자동화|자율 드론·무인 방산|drone, unmanned, uav, loitering munition, counter-drone, autonomous weapons||AVAV:d KTOS:d RCAT:d UMAC:d ONDS:d AIRO:d PLTR:i DPRO:sp PDYN:sp",
        "robot_parts|로봇·자동화|로봇 액추에이터·센서·반도체|actuator, robot joint, harmonic reducer, robot sensor, robot chip||RRX:s RBC:s TKR:s OUST:s AMBA:s NVDA:c",
        "dc_power|에너지|AI 데이터센터 전력|data center power, power purchase agreement, behind-the-meter, gigawatt data center, ai power demand||VST:d CEG:d TLN:d NRG:d BE:d GEV:s",
        "grid|에너지|전력망·변압기|power grid, transmission, transformer, switchgear, grid modernization|GRID|PWR:d ETN:d HUBB:d POWL:d GEV:d MYRG:d",
        "cooling|에너지|데이터센터 냉각|liquid cooling, data center cooling, immersion cooling, thermal management||VRT:d MOD:d NVT:d TT:i JCI:i",
        "smr|에너지|소형모듈원전·초소형원자로|small modular reactor, smr, microreactor, advanced reactor, haleu|NLR|OKLO:d SMR:d NNE:d BWXT:d LEU:s GEV:i LTBR:sp",
        "uranium|에너지|우라늄|uranium, enrichment, nuclear fuel, yellowcake|URA|CCJ:d UEC:d UUUU:d DNN:d NXE:d URG:d LEU:d",
        "fusion|에너지|핵융합|fusion energy, nuclear fusion, tokamak, stellarator||",
        "storage|에너지|에너지 저장장치|battery energy storage, bess, grid storage, long-duration storage||FLNC:d EOSE:d TSLA:i",
        "next_battery|에너지|전고체·차세대 고밀도 배터리|solid-state battery, sodium-ion, silicon anode, lithium metal battery|LIT|QS:d SLDP:d AMPX:d ENVX:d SES:d",
        "hydrogen|에너지|수소|hydrogen, fuel cell, electrolyzer, green hydrogen||PLUG:d BE:d BLDP:d FCEL:d APD:i",
        "geothermal|에너지|지열|geothermal, enhanced geothermal||ORA:d",
        "launch|우주|발사체|launch vehicle, rocket launch, reusable rocket|ARKX|RKLB:d FLY:d",
        "satcom|우주|위성통신|satellite communication, direct-to-device, satellite broadband, leo constellation|UFO|ASTS:d IRDM:d GSAT:d VSAT:d SATS:d",
        "earth_obs|우주|지구 관측|earth observation, satellite imagery, geospatial intelligence||PL:d BKSY:d SPIR:d SATL:d",
        "orbital_infra|우주|궤도 인프라·우주 제조|orbital infrastructure, lunar lander, commercial space station, in-space manufacturing||LUNR:d RDW:d VOYG:d KRMN:s SIDU:sp",
        "space_dc|우주|우주 데이터센터·우주 태양광|space data center, orbital data center, space-based solar power||",
        "space_defense|우주|우주 방산|space force, missile defense, golden dome, space domain awareness||KRMN:d RDW:i LUNR:i VOYG:i BKSY:i PL:i KTOS:i",
        "ai_drug|바이오|AI 신약개발·단백질 설계|ai drug discovery, protein design, generative biology||RXRX:d SDGR:d ABSI:d ABCL:d",
        "genomics|바이오|유전체·유전자 편집|genomics, sequencing, gene editing, crispr, base editing|ARKG|ILMN:d PACB:d TXG:d CRSP:d NTLA:d BEAM:d EDIT:d PRME:d",
        "synbio|바이오|합성생물학|synthetic biology, dna synthesis, biofoundry||TWST:d DNA:d",
        "precision_med|바이오|맞춤형 의료·재생의학|precision medicine, liquid biopsy, regenerative medicine, cell therapy||GH:d NTRA:d TEM:d MESO:d VCEL:d",
        "bci|바이오|뇌컴퓨터 인터페이스|brain-computer interface, bci, neural implant||",
        "longevity|바이오|장수 기술|longevity, anti-aging, senolytic, healthspan||",
        "rare_earths|소재·인프라|희토류·전략광물|rare earth, critical minerals, antimony, gallium, germanium, permanent magnet|REMX|MP:d USAR:d UAMY:d NB:d CRML:d LAC:i ALB:i TMC:sp",
        "superconductors|소재·인프라|초전도체|superconductor, high-temperature superconducting, hts wire||AMSC:d",
        "water|소재·인프라|담수화·산업용 수처리|desalination, water treatment, water reuse, pfas||XYL:d ERII:d WTS:d VLTO:d",
        "carbon_capture|소재·인프라|탄소 포집|carbon capture, direct air capture, ccs, ccus||LNZA:d OXY:i",
        "new_materials|소재·인프라|차세대 신소재|advanced materials, graphene, metamaterial||",
    };
    /** Keyword look-alikes kept out on purpose, with why: a keyword alone does not make a beneficiary. */
    static final String[] EXCLUDED = {
        "quantum_computing|QMCO|이름만 Quantum: Quantum Corporation은 데이터 저장장치 회사 (양자컴퓨터 사업 아님)",
    };
    /** Seeded links (hypotheses): from | to | kind | why. */
    static final String[] SEED_EDGES = {
        "gpu|hbm|supply|GPU 한 장마다 HBM이 들어감", "gpu|photonics|supply|GPU 클러스터의 광 연결", "gpu|asic|substitute|빅테크 자체 칩이 GPU 일부를 대체",
        "gpu|cooling|causal|고발열 랙의 액체 냉각", "gpu|dc_power|causal|AI 데이터센터의 전력 수요", "dc_power|grid|causal|송전·변압기 증설",
        "dc_power|smr|causal|데이터센터 전용 원전 계약", "smr|uranium|supply|원전 연료", "dc_power|storage|causal|전력 피크 대응",
        "dc_power|geothermal|causal|24시간 무탄소 전력", "fusion|dc_power|substitute|장기 전력원", "superconductors|fusion|supply|초전도 자석",
        "quantum_computing|pqc|causal|양자컴퓨터가 기존 공개키 암호를 깰 위험 → 암호 교체", "pqc|quantum_security_chips|supply|PQC를 하드웨어로 넣는 보안 칩",
        "pqc|machine_identity|causal|인증서·디지털 서명 교체", "root_of_trust|quantum_security_chips|overlap|보안 칩",
        "quantum_computing|quantum_network|overlap|양자 기술 공급망", "ai_agents|agent_security|causal|에이전트가 권한을 가지면 공격면 확대",
        "agent_security|machine_identity|causal|에이전트도 신원이 필요함", "cybersecurity|agent_security|overlap|보안 업체의 확장",
        "physical_ai|humanoid|causal|로봇 두뇌 모델", "physical_ai|industrial_robots|causal|공장 자동화", "humanoid|robot_parts|supply|관절·센서",
        "rare_earths|robot_parts|supply|모터용 영구자석", "rare_earths|drones_defense|supply|방산 공급망", "drones_defense|space_defense|overlap|방산 예산",
        "launch|satcom|supply|위성 발사", "launch|orbital_infra|supply|궤도 인프라 발사", "space_dc|dc_power|substitute|궤도 데이터센터",
        "edge_ai|ai_inference|overlap|추론 칩", "neuromorphic|edge_ai|substitute|저전력 추론", "ai_drug|genomics|overlap|바이오 데이터",
    };

    /** The seed list as a fresh book (every member "seed", low confidence, basis says so). */
    public static ThemeBook seeds(long now) {
        ThemeBook b = new ThemeBook();
        for (String line : SEEDS) {
            String[] p = line.split("\\|", -1);
            Theme t = new Theme();
            t.id = p[0]; t.group = p[1]; t.name = p[2]; t.etf = p[4].trim(); t.createdAt = now; t.changedAt = now;
            for (String k : p[3].split(",")) if (!k.isBlank()) t.keywords.add(k.trim());
            for (String m : p[5].trim().split("\\s+")) {
                if (m.isBlank()) continue;
                String[] sc = m.split(":");
                Membership ms = new Membership();
                ms.symbol = sc[0]; ms.relation = CODES.getOrDefault(sc.length > 1 ? sc[1] : "u", "unverified"); ms.verified = "seed";
                ms.basis = "초기 시드 (앱의 기본 목록, 출처 확인 전)"; ms.validFrom = 0;
                ms.confidence = ms.relation.equals("direct") || ms.relation.equals("core_supplier") ? 0.4 : ms.relation.equals("speculative") ? 0.15 : 0.25;
                t.members.add(ms);
            }
            if (t.members.isEmpty()) { t.status = "latent"; t.note = "관련 상장사 미발굴: 촉매만 감시"; }
            b.themes.add(t);
        }
        for (String line : EXCLUDED) {
            String[] p = line.split("\\|", -1);
            Theme t = b.theme(p[0]);
            Membership ms = new Membership();
            ms.symbol = p[1]; ms.relation = "unverified"; ms.verified = "refuted"; ms.excluded = true; ms.excludedWhy = p[2]; ms.basis = p[2]; ms.confidence = 0.9;
            t.members.add(ms);
        }
        for (String line : SEED_EDGES) {
            String[] p = line.split("\\|", -1);
            b.edges.add(new Edge(p[0], p[1], p[2], "가설: " + p[3], List.of(), 0.3, 0));
        }
        for (Theme t : b.themes) b.seenSeeds.add(t.id);
        return b;
    }
    /** Seeds the app gained in an update join a book made before, once (addNewSeeds; the user's and research's changes stay). */
    public int addMissingSeeds(long now) { return addNewSeeds(seeds(now)); }
    public static Map<String, String> groups(ThemeBook b) {
        Map<String, String> m = new LinkedHashMap<>();
        for (Theme t : b.themes) m.put(t.id, t.group);
        return m;
    }
}
