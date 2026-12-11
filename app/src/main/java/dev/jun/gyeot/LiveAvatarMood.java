package dev.jun.gyeot;

import android.content.Context;
import android.os.Handler;
import android.os.Looper;

import dev.jun.gyeot.core.DecisionPhone;
import dev.jun.gyeot.core.Jsons;
import dev.jun.gyeot.core.LiveMotion;

import org.json.JSONArray;
import org.json.JSONObject;

import java.util.Map;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.atomic.AtomicLong;

/**
 * The face and gesture the avatar makes for a line it says, picked by the decision model (폰 조작 디시전, as 퍼레's reactions
 * are: BuddyReact), the words' own guess (LiveMotion.guess) shown at once and kept when the model is not sure, slow (WAIT_MS),
 * or no key is saved. One line at a time: a newer line drops an older one's late answer.
 */
final class LiveAvatarMood {
    private LiveAvatarMood() {}
    static final long WAIT_MS = 2500;
    private static final ExecutorService ONE = Executors.newSingleThreadExecutor(r -> { Thread t = new Thread(r, "gyeot-live-avatar-mood"); t.setDaemon(true); return t; });
    private static final AtomicLong LATEST = new AtomicLong();
    private static Handler main;

    interface Chosen { void chose(String expression, String gesture); }
    /** Asks Decisions; tests set their own (null: no key, the words' guess alone). */
    interface Decider { JSONObject decide(JSONObject body) throws Exception; }
    static volatile java.util.function.Function<AppStore, Decider> deciders = LiveAvatarMood::decider;
    private static Decider decider(AppStore store) {
        dev.jun.gyeot.core.DecisionChoice.Resolved choice = Decisions.resolveQuiet(store);
        DecisionPhone.Client client = Decisions.client(store, choice, UsageLedger.VOICE, null, "native_action");
        return client == null ? null : client::decide;
    }

    /** The decision's pick for the line, on the main thread (nothing when it is not sure or a newer line came). Every
     *  avatar showing the same line (the header's face and the stage) waits for the one request. Main thread. */
    static void choose(Context context, String line, Chosen then) {
        if (line == null || line.isBlank() || then == null) return;
        if (line.equals(asking)) { waiting.add(then); return; }
        long mine = LATEST.incrementAndGet();
        asking = line; waiting = new java.util.ArrayList<>(); waiting.add(then);
        java.util.List<Chosen> mineWaiting = waiting;
        Context app = context.getApplicationContext();
        synchronized (LiveAvatarMood.class) { if (main == null) main = new Handler(Looper.getMainLooper()); }
        ONE.execute(() -> {
            String[] picked = LATEST.get() != mine ? null : pick(app, line);
            main.post(() -> {
                if (LATEST.get() == mine) asking = null;
                if (picked == null || LATEST.get() != mine) return;
                for (Chosen c : mineWaiting) c.chose(picked[0], picked[1]);
            });
        });
    }
    private static String asking;
    private static java.util.List<Chosen> waiting = new java.util.ArrayList<>();

    /** {expression, gesture} the model is sure of (either may be ""), or null. Worker thread. */
    static String[] pick(Context c, String line) {
        Decider d;
        try { d = deciders.apply(((GyeotApp) c.getApplicationContext()).store()); } catch (RuntimeException none) { return null; }
        if (d == null) return null;
        JSONObject body = request(line);
        java.util.concurrent.FutureTask<JSONObject> f = new java.util.concurrent.FutureTask<>(() -> d.decide(body));
        Thread t = new Thread(f, "gyeot-live-avatar-decide"); t.setDaemon(true); t.start();
        JSONObject response;
        try { response = f.get(WAIT_MS, java.util.concurrent.TimeUnit.MILLISECONDS); } catch (Exception slowOrRefused) { f.cancel(true); return null; }
        return read(response);
    }

    /** The Decisions request: the line, a choice of face and of gesture (the avatar's own names). */
    static JSONObject request(String line) {
        String who = "An animated 2D character (the user's assistant) is about to say this line out loud. Pick how it looks while saying it, "
            + "from the line's feeling and meaning only (not from what the user said).";
        JSONObject faces = new JSONObject(), moves = Jsons.obj("none", "no particular gesture; just talking");
        try {
            for (Map.Entry<String, String> e : LiveMotion.EXPRESSIONS.entrySet()) faces.put(e.getKey(), describe(e.getKey()));
            for (Map.Entry<String, String> e : LiveMotion.GESTURES.entrySet()) moves.put(e.getKey(), describe(e.getKey()));
        } catch (Exception never) { /* plain keys */ }
        JSONObject questions = Jsons.obj(
            "expression", Jsons.obj("type", "choice", "instructions", who + " This question: the facial expression.", "criteria", faces),
            "gesture", Jsons.obj("type", "choice", "instructions", who + " This question: one small body gesture, or none.", "criteria", moves));
        return Jsons.obj("model", DecisionPhone.MODEL, "input", new JSONArray().put(Jsons.obj("type", "text", "text", "Line: " + clip(line, 400))), "questions", questions);
    }
    static String[] read(JSONObject response) {
        JSONObject answers = response == null ? null : response.optJSONObject("answers");
        if (answers == null) return null;
        String face = sure(answers.optJSONObject("expression")), move = sure(answers.optJSONObject("gesture"));
        if (!LiveMotion.EXPRESSIONS.containsKey(face)) face = "";
        if (!LiveMotion.gesture(move)) move = "";
        return face.isEmpty() && move.isEmpty() ? null : new String[]{face, move};
    }
    private static String sure(JSONObject a) { return a == null || a.optDouble("confidence", 0) < DecisionPhone.CONFIDENT ? "" : a.optString("choice"); }
    private static String clip(String s, int n) { s = s.trim(); return s.length() <= n ? s : s.substring(0, n) + "…"; }
    static String describe(String key) {
        return switch (key) {
            case "neutral" -> "calm, plain information";
            case "smile" -> "friendly, gentle, agreeing";
            case "joy" -> "excited, glad news, something done well";
            case "sad" -> "sorry, bad news, could not do it";
            case "angry" -> "playfully sulky or annoyed";
            case "surprised" -> "surprised, unexpected";
            case "shy" -> "embarrassed, praised, bashful";
            case "thinking" -> "unsure, considering, asking back";
            case "wink" -> "playful, a little joke or tip";
            case "love" -> "affection, thanks, warm feelings";
            case "sleepy" -> "tired, late at night, good night";
            case "dizzy" -> "overwhelmed, confused";
            case "nod" -> "agreeing, yes";
            case "shake" -> "no, disagreeing";
            case "tilt" -> "a question, puzzled";
            case "hop" -> "cheerful little hop";
            case "bow" -> "greeting, thanks, apology";
            case "lean" -> "leaning in to tell something closely";
            case "look_around" -> "looking for something, searching";
            case "sway" -> "relaxed, humming along";
            case "jump" -> "startled";
            case "sigh" -> "a sigh, tired or disappointed";
            case "giggle" -> "laughing, funny";
            case "jelly" -> "wobbly, silly";
            case "nuzzle" -> "affectionate nuzzle";
            default -> key;
        };
    }
}
