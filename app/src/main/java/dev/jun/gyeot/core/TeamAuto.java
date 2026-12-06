package dev.jun.gyeot.core;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * 자동 for the agent team's roles (준: "에이전트팀에 왜 하나빼고 왜 다 네온만 쓰는거야? 자동인데", "그록 nim 하이드로젠 지피티 아스트라
 * 테라 등등은 다 어디가고"): 자동 used to seat the room's own model in every role (only 조사원 looked for one with web search), so
 * a room on Gemini 4 Neon had six Neons. Now each role gets a model that suits it from every free or subscription connection
 * the phone has, and the roles are spread over the connections, as mixdog seats its roles on different models:
 *
 * <ul>
 * <li>어려운 일꾼 and 조언자 the strongest models (조언자 on another connection than 어려운 일꾼's when one is as strong);</li>
 * <li>일꾼 a balanced model that writes code well; 검토자 one of another company than the 일꾼's and the lead's (a second
 *     opinion is worth more from another family);</li>
 * <li>조사원 one whose web search is on (Grok, which also searches X, first); 글쓴이 a lighter model, Claude when there is one;</li>
 * <li>탐색 the lightest and quickest (NVIDIA's free models, Hydrogen, Luna, Haiku).</li>
 * </ul>
 *
 * How strong a model is comes from its price (Prices: what a company charges follows the model's size) or, for a model the
 * table does not have, its name (Astra, Opus, Ultra … strong; mini, flash, lite, Hydrogen, Luna … light). A connection that
 * already plays a role (or leads) weighs against playing another, so one subscription's limits are not used up by the
 * whole team at once, and the same model twice weighs more. The roles the user chose themselves keep their models and count
 * as played. Pure Java (tools/TeamCrewRegression.autoSpread).
 */
public final class TeamAuto {
    private TeamAuto() {}

    /** A model one connection offers: its engine (WorkBook), id, name as the menus show it, and whether its web search is on. */
    public record Candidate(String engine, String model, String name, boolean searches) {}
    /** A role already played (the lead, a role the user chose): its engine and model count against playing more. */
    public record Seat(String role, String engine, String model) {}

    /** The order roles are seated in: the one with a hard need first, then the strong ones, then the rest. */
    public static final List<String> ORDER = List.of("researcher", "heavy", "advisor", "worker", "reviewer", "writer", "explore");
    /** The tier each role aims at: 3 strong, 2 balanced, 1 light. */
    static double aim(String role) {
        return switch (role) { case "heavy", "advisor" -> 3; case "reviewer" -> 2.5; case "writer" -> 1.5; case "explore" -> 1; default -> 2; };
    }

    /** Words that mark a model's size in its name, for one the price table does not know. */
    private static final List<String> STRONG = List.of("astra", "opus", "fable", "ultra", "neon", "-pro", " pro", "max", "heavy");
    private static final List<String> LIGHT = List.of("mini", "nano", "flash", "lite", "haiku", "hydrogen", "luna", "fast", "small", "-8b", "-20b", "-9b", "tiny");
    /** Models that are not chat models a member can be: judges, pictures, voices, embeddings. */
    private static final List<String> NOT_CHAT = List.of("decision", "image", "tts", "transcribe", "realtime", "live", "embed", "audio", "whisper", "moderation", "veo", "imagen", "lyria");

    /**
     * 3 strong, 2 balanced, 1.5 light-balanced, 1 light: from the price per million input tokens (Astra, Opus, Neon strong;
     * Sol, Sonnet, Grok 4.7 balanced; Terra, Hydrogen light-balanced; Luna, Haiku light), else the name, where a strong word
     * is less sure than a price (2.25: NVIDIA's free Ultra, which has no price, does not outrank a priced flagship).
     */
    public static double tier(String model, String name) {
        Prices.Price p = Prices.of(model);
        if (p == null) p = Prices.of(slug(name));
        if (p != null) return p.input() >= 3 ? 3 : p.input() >= 1.75 ? 2 : p.input() > 0.5 ? 1.5 : 1;
        String words = ((model == null ? "" : model) + " " + (name == null ? "" : name)).toLowerCase(Locale.ROOT);
        for (String w : LIGHT) if (words.contains(w)) return 1;
        for (String w : STRONG) if (words.contains(w)) return 2.25;
        return 2;
    }
    /** "Gemini 4 Neon" → "gemini-4-neon": a name as the price table writes ids. */
    static String slug(String name) {
        return name == null ? "" : name.strip().toLowerCase(Locale.ROOT).replaceAll("[^a-z0-9.]+", "-").replaceAll("^-|-$", "");
    }
    /** The company a model is from, whatever connection serves it (Antigravity serves Gemini and may serve Claude). */
    static String family(Candidate c) {
        String words = (c.model() + " " + c.name()).toLowerCase(Locale.ROOT);
        if (words.contains("claude") || words.contains("opus") || words.contains("sonnet") || words.contains("haiku") || words.contains("fable")) return "claude";
        if (words.contains("gemini") || words.contains("gemma")) return "gemini";
        if (words.contains("grok")) return "grok";
        if (words.contains("gpt") || words.startsWith("o3") || words.startsWith("o4")) return "gpt";
        if (words.contains("nemotron") || words.contains("nvidia")) return "nvidia";
        return c.engine();
    }
    /** Whether a model is one a member can be (not a judge, picture, voice or embedding model). */
    public static boolean chat(String model, String name) {
        String words = ((model == null ? "" : model) + " " + (name == null ? "" : name)).toLowerCase(Locale.ROOT);
        for (String w : NOT_CHAT) if (words.contains(w)) return false;
        return model != null && !model.isBlank();
    }

    /**
     * The models for the roles in roles (ids of TeamCrew's roles still 자동), given every candidate the free and subscription
     * connections offer and the seats already played (lead first, then the roles the user chose). Roles with no candidate are
     * left out. Same inputs, same answer.
     */
    public static Map<String, Candidate> spread(List<String> roles, List<Candidate> candidates, List<Seat> played) {
        Map<String, Candidate> out = new LinkedHashMap<>();
        List<Candidate> pool = new ArrayList<>();
        for (Candidate c : candidates) if (c != null && chat(c.model(), c.name())) pool.add(c);
        if (pool.isEmpty()) return out;
        List<Seat> seated = new ArrayList<>(played == null ? List.of() : played);
        String lead = seated.isEmpty() ? "" : seated.get(0).engine();
        String leadFamily = "";
        if (!seated.isEmpty()) for (Candidate c : pool) if (c.engine().equals(lead) && c.model().equals(seated.get(0).model())) { leadFamily = family(c); break; }
        for (String role : ORDER) {
            if (!roles.contains(role)) continue;
            boolean anySearch = false;
            for (Candidate c : pool) anySearch |= c.searches();
            Candidate best = null; double bestScore = Double.NEGATIVE_INFINITY;
            for (Candidate c : pool) {
                if ("researcher".equals(role) && anySearch && !c.searches()) continue;
                double s = score(role, c, seated, out, leadFamily, pool);
                if (s > bestScore + 1e-9) { best = c; bestScore = s; }
            }
            if (best == null) continue;
            out.put(role, best);
            seated.add(new Seat(role, best.engine(), best.model()));
        }
        return out;
    }

    private static double score(String role, Candidate c, List<Seat> seated, Map<String, Candidate> chosen, String leadFamily, List<Candidate> pool) {
        double tier = tier(c.model(), c.name()), aim = aim(role);
        // Strong roles take the strongest there is; the others how near they are to what they aim at.
        double s = aim >= 3 ? tier * 2 : -Math.abs(tier - aim) * 2;
        String family = family(c);
        switch (role) {
            case "researcher" -> { if ("grok".equals(family)) s += 1.5; else if ("gpt".equals(family)) s += 0.5; }
            case "writer" -> { if ("claude".equals(family)) s += 2; else if ("gpt".equals(family)) s += 0.5; }
            // GPT and Claude write code best; the implementer leans on that more than the strong roles, which are strong anyway.
            case "worker" -> { if ("gpt".equals(family) || "claude".equals(family)) s += 1; }
            case "heavy" -> { if ("gpt".equals(family) || "claude".equals(family)) s += 0.5; }
            case "explore" -> { if ("nvidia".equals(family)) s += 0.5; }
            case "reviewer" -> {
                Candidate worker = chosen.get("worker");
                if (worker != null && !family.equals(family(worker))) s += 1.5;
                if (!leadFamily.isEmpty() && !family.equals(leadFamily)) s += 1;
            }
            case "advisor" -> { Candidate heavy = chosen.get("heavy"); if (heavy != null && !c.engine().equals(heavy.engine())) s += 1; }
            default -> {}
        }
        double spread = 0;
        for (Seat seat : seated) {
            if (!seat.engine().equals(c.engine())) continue;
            // The same connection again (its limits are shared); the same model again more. The lead weighs half: it plans and
            // waits while the members work, and its model may well be the strongest there is for one hard role.
            boolean lead = "lead".equals(seat.role());
            spread += lead ? 0.6 : 1.2;
            if (seat.model().equals(c.model())) spread += lead ? 0.5 : 2.0;
        }
        s -= spread;
        // Ties go to the earlier candidate (the connections' order, then each connection's own list).
        return s - pool.indexOf(c) * 1e-6;
    }
}
