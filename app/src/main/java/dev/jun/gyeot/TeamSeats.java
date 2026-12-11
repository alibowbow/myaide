package dev.jun.gyeot;

import dev.jun.gyeot.core.*;
import java.util.ArrayList;
import java.util.List;
import org.json.JSONArray;
import org.json.JSONObject;
import static dev.jun.gyeot.core.Jsons.*;

/**
 * Who plays each role of the agent team (core/TeamCrew), for every 작업창: a role is 자동 (the app's pick) or the model the user
 * chose for it, with its 생각 깊이 (or 자동, core/EffortJudge), its 실패하면 (자동: the free and subscription connections, 넘기지
 * 않음, or one AI), and may be turned off. 자동 never spends a paid key (Claude's or OpenAI's API key, Gemini): those play a
 * role only when the user picks them for it. The room's own model leads; its 실패하면 is the 팀장 row's.
 */
final class TeamSeats {
    static final String OWN = "teamOwn:", OFF = "teamOff:", FALLBACK = "teamFallback:", MODE = "teamMode", NONE = "none";
    /** The 실패하면 order while it is 자동: free first, subscriptions next; a paid connection never. */
    static final List<String> ORDER = List.of(WorkBook.NIM, WorkBook.CHATGPT, WorkBook.GROK, WorkBook.ANTIGRAVITY, WorkBook.CLAUDE, WorkBook.GEMINI, WorkBook.OPENAI);
    private final AppStore store;
    TeamSeats(AppStore store) { this.store = store; }

    static String mode(AppStore store) { return TeamCrew.mode(store.settings.getString(MODE, TeamCrew.DEFAULT_MODE)); }
    static void mode(AppStore store, String mode) { store.settings.edit().putString(MODE, TeamCrew.mode(mode)).apply(); }
    boolean own(String role) { return store.settings.getBoolean(OWN + role, false); }
    void own(String role, boolean picked) { store.settings.edit().putBoolean(OWN + role, picked).apply(); store.changed(); }
    boolean off(String role) { return store.settings.getBoolean(OFF + role, false); }
    void off(String role, boolean off) { store.settings.edit().putBoolean(OFF + role, off).apply(); store.changed(); }
    /** "" for 자동, NONE for 넘기지 않음, else an engine. */
    String fallback(String role) { return store.settings.getString(FALLBACK + role, ""); }
    void fallback(String role, String value) { store.settings.edit().putString(FALLBACK + role, value == null ? "" : value).apply(); store.changed(); }

    /** A connection that costs money per request: the user's own pick only (Gemini, as elsewhere: its free tier may use what is sent). */
    static boolean paid(AppStore store, String engine) {
        Prices.Billing billing = Prices.billing(engine, store.usageRoute(engine), "", false, false);
        return WorkBook.GEMINI.equals(engine) || WorkBook.OPENAI.equals(engine) || billing != Prices.Billing.PLAN && billing != Prices.Billing.FREE;
    }
    /** Groq answers 작업창 without tools (TeamModels.groq): fine when chosen, never the app's pick for a role that reads or writes. */
    private static boolean toolless(String engine) { return WorkBook.GROQ.equals(engine); }

    /**
     * The app's pick for a role (core/TeamAuto, 준: "에이전트팀에 왜 하나빼고 왜 다 네온만 쓰는거야? 자동인데"): a model that suits
     * the role from every free or subscription connection, the roles spread over them (it used to be the room's own model in
     * every role but 조사원). When no connection offers one, the room's own model or the first AI connected, as before.
     */
    String[] auto(String role, ScopedModels room) { return auto(role, room, spread(room)); }
    private String[] auto(String role, ScopedModels room, java.util.Map<String, TeamAuto.Candidate> spread) {
        TeamAuto.Candidate c = spread.get(role);
        if (c != null) return new String[]{c.engine(), c.model()};
        TeamCrew.Role r = TeamCrew.role(role);
        boolean searches = r != null && r.search();
        String[] pick = searches ? pick(room, true) : null;
        return pick != null ? pick : pick(room, false);
    }
    /** The connections 자동 takes models from, in the order ties go: free and subscription only, never a paid key. */
    static final List<String> AUTO_ENGINES = List.of(WorkBook.CHATGPT, WorkBook.CLAUDE, WorkBook.ANTIGRAVITY, WorkBook.GROK, WorkBook.NIM);
    /** Every model those connections offer now (settings and saved catalogs only; never a request). */
    List<TeamAuto.Candidate> candidates() {
        TeamRoster roster = new TeamRoster(store);
        List<TeamAuto.Candidate> out = new ArrayList<>();
        for (String e : AUTO_ENGINES) {
            if (!store.ready(e) || paid(store, e) || toolless(e)) continue;
            boolean searches = store.webSearch(e);
            JSONArray models = roster.catalog(e);
            for (int i = 0; i < models.length(); i++) {
                JSONObject m = models.optJSONObject(i); if (m == null || m.optString("id").isBlank()) continue;
                out.add(new TeamAuto.Candidate(e, m.optString("id"), roster.label(e, m.optString("id")), searches));
            }
        }
        return out;
    }
    /** The models of the roles still 자동 (not turned off, not the user's own working pick), the lead and the user's picks counted as played. */
    java.util.Map<String, TeamAuto.Candidate> spread(ScopedModels room) {
        List<TeamAuto.Seat> played = new ArrayList<>();
        String lead = room == null ? "" : room.engine();
        if (!lead.isBlank()) played.add(new TeamAuto.Seat(TeamCrew.LEAD, lead, room.model(lead)));
        List<String> roles = new ArrayList<>();
        for (TeamCrew.Role r : TeamCrew.ROLES) {
            if (off(r.id())) continue;
            ScopedModels mine = own(r.id()) ? ScopedModels.teamIfSet(store, r.id()) : null;
            String e = mine == null ? "" : mine.engine(), m = mine == null ? "" : mine.model(e);
            if (!e.isBlank() && store.ready(e) && m != null && !m.isBlank()) played.add(new TeamAuto.Seat(r.id(), e, m));
            else roles.add(r.id());
        }
        return TeamAuto.spread(roles, candidates(), played);
    }
    private String[] pick(ScopedModels room, boolean searching) {
        String lead = room == null ? "" : room.engine();
        if (!lead.isBlank() && store.ready(lead) && !paid(store, lead) && !toolless(lead) && (!searching || store.webSearch(lead))) {
            String model = room.model(lead); if (model != null && !model.isBlank()) return new String[]{lead, model};
        }
        ScopedModels main = ScopedModels.main(store);
        for (String e : List.of(WorkBook.CHATGPT, WorkBook.CLAUDE, WorkBook.GROK, WorkBook.ANTIGRAVITY, WorkBook.NIM)) {
            if (!store.ready(e) || paid(store, e) || searching && !store.webSearch(e)) continue;
            String model = room != null && !room.model(e).isBlank() ? room.model(e) : main.model(e);
            if (model != null && !model.isBlank()) return new String[]{e, model};
        }
        return null;
    }
    /** The role's choice as a selection the model menu edits (seeded with the app's pick while it is 자동). */
    ScopedModels choice(String role, ScopedModels room) {
        String[] pick = auto(role, room);
        return ScopedModels.team(store, role, pick == null ? "" : pick[0], pick == null ? "" : pick[1], !own(role));
    }

    /** One role ready to play: its profile (TeamPlan.profile + autoEffort), its 실패하면 profiles, whether the user chose it, and a word when it fell back to 자동. */
    record Seat(TeamCrew.Role role, JSONObject profile, List<JSONObject> fallbacks, boolean picked, String note) {
        String engine() { return profile.optString("engine"); }
        String model() { return profile.optString("model"); }
    }
    /** Who plays this role now, or null (turned off, or no AI to play it). Reads settings only; never a request. */
    Seat seat(TeamCrew.Role role, ScopedModels room) { return seat(role, room, null); }
    private Seat seat(TeamCrew.Role role, ScopedModels room, java.util.Map<String, TeamAuto.Candidate> spread) {
        if (off(role.id())) return null;
        TeamRoster roster = new TeamRoster(store);
        String engine = "", model = "", effort = "", note = ""; boolean auto = false, picked = own(role.id());
        if (picked) {
            ScopedModels mine = ScopedModels.teamIfSet(store, role.id());
            if (mine != null) { engine = mine.engine(); model = mine.model(engine); effort = mine.effort(engine, model); auto = mine.autoEffort(); }
            if (engine.isBlank() || !store.ready(engine) || model == null || model.isBlank()) { note = (engine.isBlank() ? "고른 모델" : WorkBook.author(engine)) + " 연결이 없어 자동으로 골랐어요"; picked = false; engine = ""; }
        }
        if (!picked) {
            String[] pick = auto(role.id(), room, spread != null ? spread : spread(room));
            if (pick == null) return null;
            engine = pick[0]; model = pick[1];
            ScopedModels mine = ScopedModels.teamIfSet(store, role.id());
            auto = mine != null && mine.autoEffort();
            Reasoning.Profile p = roster.profile(engine, model);
            effort = !role.effort().isEmpty() && p.efforts.contains(role.effort()) ? role.effort() : "";
        }
        JSONObject profile;
        try {
            profile = TeamPlan.profile(obj("id", role.id(), "name", role.label(), "engine", engine, "model", model, "effort", effort, "enabled", true));
        } catch (IllegalArgumentException unusable) { return null; }
        put(profile, "autoEffort", auto);
        return new Seat(role, profile, chain(role.id(), engine, room), picked, note);
    }
    /** The roles ready to play, in TeamCrew's order (the room's model leads them). */
    List<Seat> plan(ScopedModels room) {
        List<Seat> out = new ArrayList<>();
        java.util.Map<String, TeamAuto.Candidate> spread = spread(room);
        for (TeamCrew.Role r : TeamCrew.ROLES) { Seat s = seat(r, room, spread); if (s != null) out.add(s); }
        return out;
    }
    /** A role's (or the lead's, role LEAD) 실패하면 profiles after the one that failed: 자동, 넘기지 않음, or one AI. */
    List<JSONObject> chain(String role, String primary, ScopedModels room) {
        String setting = fallback(role);
        List<JSONObject> out = new ArrayList<>();
        if (NONE.equals(setting)) return out;
        ScopedModels main = ScopedModels.main(store);
        List<String> engines = setting.isBlank() ? ORDER : List.of(setting);
        for (String e : engines) {
            if (e.equals(primary) || !store.ready(e) || setting.isBlank() && (paid(store, e) || toolless(e))) continue;
            String model = room != null && !room.model(e).isBlank() ? room.model(e) : main.model(e);
            if (model == null || model.isBlank()) continue;
            try { out.add(TeamPlan.profile(obj("id", role + "_" + e, "name", WorkBook.author(e), "engine", e, "model", model, "effort", "", "enabled", true))); }
            catch (IllegalArgumentException unusable) { /* a model the connection no longer offers */ }
        }
        return out;
    }
    /** The lead's 실패하면 as ModelRouting takes it (its alternatives after the room's model). */
    JSONArray leadChain(ScopedModels room, String engine) {
        JSONArray out = new JSONArray(); for (JSONObject p : chain(TeamCrew.LEAD, engine, room)) out.put(p);
        return out;
    }
    /** What the 실패하면 row says. */
    String fallbackWord(String role) {
        String f = fallback(role);
        return f.isBlank() ? "자동" : NONE.equals(f) ? "넘기지 않음" : WorkBook.author(f);
    }

    /**
     * Once, from the team before it was rebuilt: a model the user had put on the old list by hand plays the role its name says
     * (검토 → 검토자 …), else 일꾼; the old list itself stays as it was saved.
     */
    void migrate() {
        if (store.settings.getBoolean("teamRolesMoved", false)) return;
        store.settings.edit().putBoolean("teamRolesMoved", true).apply();
        try {
            JSONArray old = store.teamProfiles();
            if (store.settings.getBoolean("workTeamAutomatic", false)) return;
            List<String> taken = new ArrayList<>();
            List<String> all = new ArrayList<>(); for (TeamCrew.Role r : TeamCrew.ROLES) all.add(r.id());
            for (int i = 0; i < old.length(); i++) {
                JSONObject p = old.optJSONObject(i); if (p == null || !p.optBoolean("enabled", true)) continue;
                TeamCrew.Role role = p.optBoolean("customName") ? TeamCrew.written(p.optString("name"), all) : null;
                if (role == null && !taken.contains(TeamCrew.WORKER.id())) role = TeamCrew.WORKER;
                if (role == null || taken.contains(role.id())) continue;
                taken.add(role.id());
                ScopedModels mine = ScopedModels.team(store, role.id(), p.optString("engine"), p.optString("model"), true);
                if (!p.optString("effort").isBlank()) try { mine.effort(p.optString("engine"), p.optString("model"), p.optString("effort")); } catch (Exception ignored) {}
                store.settings.edit().putBoolean(OWN + role.id(), true).apply();
            }
        } catch (Exception unreadable) { /* the roles stay 자동 */ }
    }
}
