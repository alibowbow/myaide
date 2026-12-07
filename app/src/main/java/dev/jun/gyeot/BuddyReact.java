package dev.jun.gyeot;

import android.content.Context;
import dev.jun.gyeot.core.DecisionPhone;
import dev.jun.gyeot.core.Jsons;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Random;
import java.util.regex.Pattern;
import org.json.JSONArray;
import org.json.JSONObject;

/**
 * 퍼레's own reactions — what it wears or holds, the toy it takes out or puts away, the dice it rolls, the play it does — picked
 * from the user's words by a Decisions model, not written by the talking AI (준, 2026-12-07: "도구 및 리액션은 디시전 모델이
 * 판별해서 수행해도 되지 않을까? 모자를 쓴다던지 복장을 바꾼다던지 낚시를 한다던지", "원하는대로 하라하면 랜덤으로해도되고").
 * That night GPT-6-Luna said "마녀 모자 눌러쓰고 주사위를 던졌어!" twice and wrote no 할일 line: nothing happened.
 *
 * <p>Before the chosen AI answers: three choice questions (wear, toy, play) over every thing 퍼레 has (BuddyBoard), each with
 * none and random; the user's Gemini key (Gemini Decisions), else OpenAI API's (GPT 디시전); with neither, or an answer not sure
 * enough or too slow, the names said with a verb (local). What was picked is done at once and handed to the AI as a fact, so its
 * words say what really happened (the die's number too); the same kind written by the AI as a 할일 line is not done twice.
 */
final class BuddyReact {
    private BuddyReact() {}

    /** The decision waits this long at most before the AI answers without it (local names then). */
    static final long WAIT_MS = 2500;
    /** Below this a question's choice is not taken (DecisionPhone's own bar). */
    static final double SURE = DecisionPhone.CONFIDENT;

    /** One thing done: the act, its kind (wear, toy, play), how it is told to the AI, and whether 퍼레 chose it itself. */
    record Did(JSONObject act, String kind, String fact) {}
    /** What came of a turn: the things done, and the phone log's line of how they were picked. */
    record Done(List<Did> did, String how) {
        static final Done NONE = new Done(List.of(), "");
        boolean any() { return !did.isEmpty(); }
        /** The kinds done ("wear", "toy", "play"). */
        java.util.Set<String> kinds() { java.util.Set<String> k = new java.util.HashSet<>(); for (Did d : did) k.add(d.kind()); return k; }
        /** The facts for the AI's instructions, "" when nothing was done. */
        String line() {
            if (did.isEmpty()) return "";
            List<String> f = new ArrayList<>(); for (Did d : did) f.add(d.fact());
            return "방금 앱이 퍼레(너)에게 한 일(사실, 이미 했어): " + String.join(" · ", f)
                + ". 네가 한 것처럼 자연스럽게 말해(숫자는 이대로). 이 일은 할일 줄로 다시 쓰지 마.\n";
        }
    }

    // ── which words may ask for one (no request otherwise: most turns are talk) ──
    private static final Pattern WEAR_VERB = Pattern.compile("써|쓰고|쓸래|입어|입고|입혀|입을래|갈아입|껴|끼고|걸어 ?봐|걸고|걸쳐|들고|들어 ?봐|차고|달아|벗어|벗고|원래대로|꾸며|변신|코디");
    private static final Pattern TOY_VERB = Pattern.compile("꺼내|굴려|굴리|던져|던지|갖고 ?놀|가지고 ?놀|놀아|놀자|보여 ?줘|넣어|치워|정리해");
    private static final Pattern PLAY_VERB = Pattern.compile("해 ?봐|해 ?줘|하자|할래|해 ?볼래|춰|추자|춤|놀아|놀자|보여 ?줘|하고 ?놀");
    private static final Pattern RANDOM = Pattern.compile("아무 ?거나|아무거|아무\\s*[가-힣]{1,4}나|맘대로|마음대로|원하는 ?(?:대로|거|걸)|알아서|하고 ?싶은 ?(?:거|걸)|네가 ?골라|골라 ?봐|랜덤");
    private static final Pattern TAKE_OFF = Pattern.compile("벗어|벗고|원래대로|다 ?빼|맨몸");
    private static final Pattern DICE_ROLL = Pattern.compile("주사위\\S*\\s*(?:\\S+\\s*)?(?:굴려|굴리|던져|던지)");
    private static final Pattern WEAR_WORD = Pattern.compile("모자|옷|의상|소품|안경|목도리|후드|머리띠|코디|복장");
    private static final Pattern TOY_WORD = Pattern.compile("장난감|놀잇감");
    private static final Pattern PLAY_WORD = Pattern.compile("놀이|놀아|놀자|춤|묘기|재주|운동");

    /** Words that may ask 퍼레 for a reaction: a thing of its own named, or a verb of wearing, a toy or a play. */
    static boolean mayAsk(String said, String before) {
        if (said == null || said.isBlank()) return false;
        if (BuddyTools.groups(said, before).contains("self")) return true;
        String t = said;
        return WEAR_VERB.matcher(t).find() || TOY_VERB.matcher(t).find() || PLAY_VERB.matcher(t).find() && (RANDOM.matcher(t).find() || PLAY_WORD.matcher(t).find());
    }

    // ── the options: one per thing (BuddyBoard's words → the page's own key) ──
    private static Map<String, List<String>> names(Map<String, String> words) {
        Map<String, List<String>> out = new LinkedHashMap<>();
        for (Map.Entry<String, String> e : words.entrySet()) {
            if (e.getValue().isEmpty() || "any".equals(e.getValue())) continue;
            out.computeIfAbsent(e.getValue(), k -> new ArrayList<>()).add(e.getKey());
        }
        return out;
    }
    static final Map<String, List<String>> WEAR = names(BuddyBoard.CLOTHES);
    static final Map<String, List<String>> TOY = names(BuddyBoard.TOYS);
    /** Plays, without the dice's (the toy question rolls it, the number said) and the toys' own (that is the toy). */
    static final Map<String, List<String>> PLAY;
    static {
        Map<String, List<String>> p = names(BuddyBoard.PLAYS);
        for (String toy : List.of("rolldice", "dice", "ball", "bubbles", "balloon", "butterfly", "meteors", "marbles", "blocks", "rocket", "musicbox", "beachball")) p.remove(toy);
        PLAY = p;
    }
    /** A thing's first name, as told. */
    static String first(Map<String, List<String>> m, String key) { List<String> n = m.get(key); return n == null || n.isEmpty() ? key : n.get(0); }
    private static String meaning(List<String> n) { return String.join(", ", n.subList(0, Math.min(3, n.size()))); }

    private static final String WHO = "퍼레 is a small character living on the owner's phone home screen; the owner talks to it (spoken or typed, "
        + "so names may be misheard or misspelled: choose the closest thing, e.g. 마냥 모자 is the witch hat). Choose only what the owner's words "
        + "ask 퍼레 to do now. Talk about a thing, a question about it, or something said before that is already done is none. "
        + "random: the owner leaves the choice of this kind to 퍼레 (아무거나, 네 맘대로, 원하는 대로, 알아서, 하고 싶은 거).";

    /** The Decisions request: the words (and the last exchange, for a yes to 퍼레's own offer), three choice questions. */
    static JSONObject request(String said, String before) {
        String input = "The owner just said: " + VoiceDecisionClip.clip(said, 600)
            + (before == null || before.isBlank() ? "" : "\nThe talk just before (퍼레's offer may be what a yes answers): " + VoiceDecisionClip.clip(before, 600));
        JSONObject wear = Jsons.obj("none", "nothing to wear or hold is asked", "random", "the owner lets 퍼레 pick what to wear", "plain", "take everything off, back to plain (벗어, 원래대로)");
        for (Map.Entry<String, List<String>> e : WEAR.entrySet()) put(wear, e.getKey(), meaning(e.getValue()));
        JSONObject toy = Jsons.obj("none", "no toy is asked", "random", "the owner lets 퍼레 pick a toy to take out", "away", "put the toys away (넣어, 치워, 정리해)",
            "roll_dice", "roll or throw the dice now (굴려, 던져): a number comes up");
        for (Map.Entry<String, List<String>> e : TOY.entrySet()) if (!"away".equals(e.getKey())) put(toy, e.getKey(), "take out " + meaning(e.getValue()));
        JSONObject play = Jsons.obj("none", "no play or move is asked", "random", "the owner lets 퍼레 pick something to play or do");
        for (Map.Entry<String, List<String>> e : PLAY.entrySet()) put(play, e.getKey(), meaning(e.getValue()));
        JSONObject questions = Jsons.obj(
            "wear", Jsons.obj("type", "choice", "instructions", WHO + " This question: the one thing to wear, put on or hold (a hat, clothes, glasses, a prop).", "criteria", wear),
            "toy", Jsons.obj("type", "choice", "instructions", WHO + " This question: the toy to take out or play with, rolling the dice, or putting toys away.", "criteria", toy),
            "play", Jsons.obj("type", "choice", "instructions", WHO + " This question: a play or move to do (dance, jump, fishing, yoga …); none when only something to wear or a toy is asked.", "criteria", play));
        return Jsons.obj("model", DecisionPhone.MODEL, "input", new JSONArray().put(Jsons.obj("type", "text", "text", input)), "questions", questions);
    }
    private static void put(JSONObject criteria, String name, String meaning) {
        if (criteria.length() >= DecisionPhone.OPTIONS || criteria.has(name)) return;
        try { criteria.put(name, meaning); } catch (Exception skip) { /* left out */ }
    }

    /** One question's answer: its choice and how sure, "" when none came. */
    record Pick(String choice, double sure) {}
    static Pick pick(JSONObject response, String question) {
        JSONObject answers = response == null ? null : response.optJSONObject("answers");
        JSONObject a = answers == null ? null : answers.optJSONObject(question);
        return a == null ? new Pick("", 0) : new Pick(a.optString("choice"), a.optDouble("confidence", 0));
    }

    /** The act a question's choice stands for, null for none (or not one of its options). */
    static JSONObject act(String kind, String choice, Random r) {
        if (choice == null || choice.isEmpty() || "none".equals(choice)) return null;
        switch (kind) {
            case "wear" -> {
                if ("plain".equals(choice)) return Jsons.obj("tool", "buddy_outfit", "items", new JSONArray().put("기본"));
                String key = "random".equals(choice) ? any(WEAR, r) : choice;
                if (!WEAR.containsKey(key)) return null;
                return Jsons.obj("tool", "buddy_outfit", "items", new JSONArray().put(first(WEAR, key)), "random", "random".equals(choice));
            }
            case "toy" -> {
                if ("roll_dice".equals(choice)) return Jsons.obj("tool", "dice");
                if ("away".equals(choice)) return Jsons.obj("tool", "buddy_toy", "toy", "치우기");
                String key = "random".equals(choice) ? any(TOY, r, "away") : choice;
                if (!TOY.containsKey(key) || "away".equals(key)) return null;
                return Jsons.obj("tool", "buddy_toy", "toy", first(TOY, key), "random", "random".equals(choice));
            }
            case "play" -> {
                String key = "random".equals(choice) ? any(PLAY, r) : choice;
                if (!PLAY.containsKey(key)) return null;
                return Jsons.obj("tool", "buddy_move", "play", first(PLAY, key), "random", "random".equals(choice));
            }
            default -> { return null; }
        }
    }
    private static String any(Map<String, List<String>> m, Random r, String... not) {
        List<String> keys = new ArrayList<>(m.keySet()); keys.removeAll(List.of(not));
        return keys.isEmpty() ? "" : keys.get(r.nextInt(keys.size()));
    }
    /** The kind an act is of ("wear", "toy", "play"), "" for any other tool. */
    static String kind(JSONObject act) {
        if (act == null) return "";
        return switch (act.optString("tool")) {
            case "buddy_outfit" -> "wear"; case "buddy_toy", "dice" -> "toy"; case "buddy_move" -> "play"; default -> "";
        };
    }

    /**
     * The things asked, read from the words alone (no key, or the decision unsure of a kind): a name of 퍼레's with a verb of its
     * kind ("고양이 귀 써 봐", "공 꺼내", "낚시 해 봐"), the dice rolled, toys put away, everything taken off, and a kind left
     * to 퍼레 ("아무 옷이나 입어", "알아서 놀아") picked at random.
     */
    static Map<String, JSONObject> local(String said, Random r) {
        Map<String, JSONObject> out = new LinkedHashMap<>();
        if (said == null || said.isBlank()) return out;
        String t = said.strip(), bare = t.replaceAll("\\s+", "");
        boolean random = RANDOM.matcher(t).find();
        // toys
        if (dev.jun.gyeot.core.LocalAnswers.putsAway(t)) out.put("toy", act("toy", "away", r));
        else if (DICE_ROLL.matcher(t).find()) out.put("toy", act("toy", "roll_dice", r));
        else if (TOY_VERB.matcher(t).find()) {
            String key = named(BuddyBoard.TOYS, bare, 2);
            if (key != null && !"away".equals(key)) out.put("toy", act("toy", key, r));
            else if (random && TOY_WORD.matcher(t).find()) out.put("toy", act("toy", "random", r));
        }
        // wear
        if (TAKE_OFF.matcher(t).find() && (WEAR_WORD.matcher(t).find() || !TOY_VERB.matcher(t).find())) out.put("wear", act("wear", "plain", r));
        else if (WEAR_VERB.matcher(t).find()) {
            String key = named(BuddyBoard.CLOTHES, bare, 2);
            if (key != null && !key.isEmpty() && !"any".equals(key)) out.put("wear", act("wear", key, r));
            else if (random && (WEAR_WORD.matcher(t).find() || "any".equals(key))) out.put("wear", act("wear", "random", r));
        }
        // plays (not a toy's own name already taken: "볼링 하자" is the toy)
        if (PLAY_VERB.matcher(t).find() && !out.containsKey("toy")) {
            String key = named(BuddyBoard.PLAYS, bare, 2);
            if (key != null && PLAY.containsKey(key)) out.put("play", act("play", key, r));
            else if (key == null && random && PLAY_WORD.matcher(t).find() && !out.containsKey("wear")) out.put("play", act("play", "random", r));
        }
        out.values().removeIf(java.util.Objects::isNull);
        return out;
    }
    /** The page key of the longest name (min letters, no spaces) in the words, null when none. */
    private static String named(Map<String, String> words, String bare, int min) {
        String best = null; int len = 0;
        for (Map.Entry<String, String> e : words.entrySet()) {
            String k = e.getKey().replace(" ", "");
            if (k.length() >= min && k.length() > len && bare.contains(k)) { best = e.getValue(); len = k.length(); }
        }
        return best;
    }

    /** A thing done, as told to the AI. */
    static String fact(JSONObject act, String outcome) {
        String tool = act.optString("tool"), mine = act.optBoolean("random") ? " (퍼레가 골랐어)" : "";
        String later = outcome != null && outcome.contains("홈 화면에 가면") ? " (홈 화면에 가면 해)" : "";
        return switch (tool) {
            case "buddy_outfit" -> {
                String item = act.optJSONArray("items") == null ? "" : act.optJSONArray("items").optString(0);
                yield "기본".equals(item) ? "옷·소품을 다 벗고 원래대로" + later : "입은 것: " + item + mine + later;
            }
            case "buddy_toy" -> "치우기".equals(act.optString("toy")) ? "장난감을 다 치움" + later : "꺼낸 장난감: " + act.optString("toy") + mine + later;
            case "dice" -> "주사위를 굴림" + (outcome == null || outcome.isBlank() ? "" : ": " + outcome.strip());
            case "buddy_move" -> "하는 놀이: " + act.optString("play") + mine + later;
            default -> "";
        };
    }

    // ── on the phone ──
    /** Asks Decisions; tests set their own. Null when no key is saved (the words alone then). */
    interface Decider { JSONObject decide(JSONObject body) throws Exception; }
    static volatile java.util.function.Function<AppStore, Map.Entry<String, Decider>> deciders = BuddyReact::decider;
    private static Map.Entry<String, Decider> decider(AppStore store) {
        String gemini = "";
        try { String k = store.secrets.get(); gemini = k == null || k.isBlank() ? store.secrets.workKey() : k; } catch (Exception unreadable) { /* none */ }
        if (gemini != null && !gemini.isBlank()) { String key = gemini; return Map.entry("Gemini 디시전", body -> GeminiDecisions.decide(key, body, null)); }
        if (GptDecisions.usable(store)) {
            String key = GptDecisions.key(store);
            if (!key.isBlank()) return Map.entry("GPT 디시전", body -> {
                JSONObject response = GptDecisions.decide(key, body, null);
                // Its input tokens go on OpenAI API's bill (VoiceControlService the same way; the output is free).
                JSONObject told = response.optJSONObject("usage"); long in = told == null ? -1 : told.optLong("input_tokens", -1);
                if (in >= 0) UsageLedger.count(store, UsageLedger.BUDDY, dev.jun.gyeot.core.WorkBook.OPENAI, dev.jun.gyeot.core.OpenAiDecisions.MODEL, new dev.jun.gyeot.core.Usage(in, 0L, null, 0L, null, in));
                return response;
            });
        }
        return null;
    }
    /** Runs an act (tests count them). */
    static volatile java.util.function.BiFunction<Context, JSONObject, String> runner = (c, a) -> {
        BuddyVoice.Outcome o = BuddyActs.run(c, a, "네", false);
        return o == null || o.say() == null ? "" : o.say();
    };

    /**
     * What the words ask of 퍼레 itself, picked and done now (before the AI answers): Done.NONE when they ask nothing of it.
     * Not for a guest, nor a dry run (퍼레 자동 점검).
     */
    static Done now(Context c, AppStore store, String said, String before) {
        if (!mayAsk(said, before)) return Done.NONE;
        long from = System.currentTimeMillis();
        Random r = new java.util.Random();
        Map<String, JSONObject> chose = new LinkedHashMap<>();
        StringBuilder how = new StringBuilder();
        Map.Entry<String, Decider> d = null;
        try { d = deciders.apply(store); } catch (RuntimeException none) { /* the words alone */ }
        if (d != null) {
            JSONObject response = ask(d.getValue(), request(said, before));
            how.append(d.getKey());
            if (response == null) how.append(" 답 없음");
            for (String q : List.of("wear", "toy", "play")) {
                Pick p = pick(response, q);
                if (response != null) how.append(" · ").append(q).append(' ').append(p.choice().isEmpty() ? "-" : p.choice()).append(' ').append(Math.round(p.sure() * 100)).append('%');
                if (p.sure() >= SURE) { JSONObject a = act(q, p.choice(), r); if (a != null) chose.put(q, a); }
            }
        }
        // A kind the decision was not sure of (or no decision): the names said, when the words are that plain.
        Map<String, JSONObject> plain = local(said, r);
        for (Map.Entry<String, JSONObject> e : plain.entrySet()) if (!chose.containsKey(e.getKey())) { chose.put(e.getKey(), e.getValue()); how.append(how.length() == 0 ? "" : " · ").append("말에서 ").append(e.getKey()); }
        if (chose.isEmpty()) {
            if (how.length() > 0) store.phoneLog("  · 퍼레 반응 없음 · " + how + " · " + seconds(from));
            return new Done(List.of(), how.toString());
        }
        List<Did> did = new ArrayList<>();
        for (Map.Entry<String, JSONObject> e : chose.entrySet()) {
            String outcome;
            try { outcome = runner.apply(c, e.getValue()); } catch (RuntimeException failed) { continue; }
            did.add(new Did(e.getValue(), e.getKey(), fact(e.getValue(), outcome)));
        }
        List<String> facts = new ArrayList<>(); for (Did x : did) facts.add(x.fact());
        store.phoneLog("  · 퍼레 반응 · " + String.join(" · ", facts) + " · " + how + " · " + seconds(from));
        return new Done(did, how.toString());
    }
    private static String seconds(long from) { return String.format(Locale.ROOT, "%.1f초", (System.currentTimeMillis() - from) / 1000.0); }
    /** The decision within WAIT_MS, null past it or on a refusal. */
    private static JSONObject ask(Decider d, JSONObject body) {
        java.util.concurrent.FutureTask<JSONObject> f = new java.util.concurrent.FutureTask<>(() -> d.decide(body));
        Thread t = new Thread(f, "gyeot-buddy-react"); t.setDaemon(true); t.start();
        try { return f.get(WAIT_MS, java.util.concurrent.TimeUnit.MILLISECONDS); }
        catch (Exception slowOrRefused) { f.cancel(true); return null; }
    }

    /**
     * The AI's answer without the things of a kind already done (not done twice): its words, then its other 할일 lines.
     * Unchanged when nothing was done or it wrote none of those kinds.
     */
    static String withoutDone(String text, Done done) {
        if (text == null || done == null || !done.any()) return text;
        List<JSONObject> acts = BuddyPrompt.allActs(text);
        java.util.Set<String> kinds = done.kinds();
        List<JSONObject> left = new ArrayList<>(); boolean dropped = false;
        for (JSONObject a : acts) { if (kinds.contains(kind(a))) dropped = true; else left.add(a); }
        if (!dropped) return text;
        String words = BuddyPrompt.withoutActs(text);
        StringBuilder out = new StringBuilder(words == null ? "" : words);
        for (JSONObject a : left) out.append(out.length() == 0 ? "" : "\n").append("할일: ").append(a);
        return out.toString();
    }

    /** VoiceDecision's clip, shared. */
    private static final class VoiceDecisionClip { static String clip(String s, int most) { return s == null ? "" : s.length() <= most ? s : s.substring(0, most) + "…"; } }
}
