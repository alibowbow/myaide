package dev.jun.gyeot.core;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import org.json.JSONArray;
import org.json.JSONObject;
import static dev.jun.gyeot.core.Jsons.*;

/**
 * Newer models a provider lists, found without an app update. Each account reads its provider's model list at most once a
 * day (due), on its own background thread and only while connected: one small GET, nothing kept running between reads. What
 * is found here is only added to the pickers; a model the user chose stays chosen. Pure Java.
 */
public final class ModelWatch {
    private ModelWatch() {}
    public static final long DAY = 24L * 60 * 60 * 1000;
    /** Whether a list read at lastAt (wall clock) is to be read again now: never read, a clock that went back, or a day old. */
    public static boolean due(long lastAt, long now) { return lastAt <= 0 || now < lastAt || now - lastAt >= DAY; }

    /** The ids in a list response: OpenAI-style data[].id, or models[].id / models[].name ("models/…" dropped). */
    static List<String> ids(JSONObject body) {
        List<String> out = new ArrayList<>();
        if (body == null) return out;
        for (String key : new String[]{"data", "models"}) {
            JSONArray list = body.optJSONArray(key);
            for (int i = 0; list != null && i < list.length(); i++) {
                JSONObject item = list.optJSONObject(i); if (item == null) continue;
                String id = item.optString("id", item.optString("name")).replaceFirst("^models/", "").strip();
                if (!id.isEmpty() && !out.contains(id)) out.add(id);
            }
        }
        return out;
    }
    private static String words(String suffix) {
        StringBuilder out = new StringBuilder();
        for (String word : suffix.split("-")) if (!word.isEmpty()) out.append(' ').append(Character.toUpperCase(word.charAt(0))).append(word.substring(1));
        return out.toString();
    }

    private static final Pattern GROK = Pattern.compile("^grok-(\\d+)(?:[.-](\\d+))?(?:-([a-z][a-z0-9-]*))?$");
    /** Any xAI model id. */
    private static final Pattern GROK_ANY = Pattern.compile("^grok-[a-z0-9.-]+$");
    private static final Pattern NOT_CHAT = Pattern.compile("image|imagine|video|voice|embed|tts|audio|realtime|transcribe|speech");
    /**
     * Every chat model xAI lists (grok-…, not image, video, voice or other kinds; the -latest aliases folded into their model),
     * numbered ones newest first, then the others (grok-code-fast-1 …), builtIn always among them (준: "항상 모델 고르는
     * 메뉴들을 보면 모델들이 다 누락되고 있어": only builtIn's version and newer, at most 8, were kept, so grok-code, the fast
     * and mini models never showed).
     */
    public static JSONArray grok(JSONObject body, String builtIn, String builtInName) {
        record Found(String id, int version, String shown, String suffix) {}
        List<Found> found = new ArrayList<>();
        for (String id : ids(body)) {
            if (!id.equals(id.toLowerCase(Locale.ROOT)) || !GROK_ANY.matcher(id).matches() || NOT_CHAT.matcher(id).find() || id.endsWith("-latest")) continue;
            Matcher m = GROK.matcher(id);
            if (m.matches()) found.add(new Found(id, version(m), m.group(1) + (m.group(2) == null ? "" : "." + m.group(2)), m.group(3) == null ? "" : m.group(3)));
            else found.add(new Found(id, -1, "", id.substring("grok-".length())));
        }
        if (found.stream().noneMatch(f -> f.id.equals(builtIn))) { Matcher base = GROK.matcher(builtIn); found.add(new Found(builtIn, base.matches() ? version(base) : 0, "", "")); }
        found.sort((a, b) -> a.version != b.version ? Integer.compare(b.version, a.version) : a.suffix.isEmpty() != b.suffix.isEmpty() ? (a.suffix.isEmpty() ? -1 : 1) : a.id.compareTo(b.id));
        JSONArray out = arr();
        for (Found f : found) {
            String name = f.id.equals(builtIn) ? builtInName : f.version < 0 ? "Grok" + words(f.suffix) : "Grok " + f.shown + words(f.suffix);
            out.put(obj("id", f.id, "name", name));
        }
        return out;
    }
    /** xAI's voice models (grok-voice-…, …-realtime…) as {id, name}, for the voice pickers; builtIn first when it is listed or none is. */
    public static JSONArray grokVoice(JSONObject body, String builtIn) {
        JSONArray out = arr(); List<String> seen = new ArrayList<>();
        for (String id : ids(body)) {
            String low = id.toLowerCase(Locale.ROOT);
            if (!low.startsWith("grok-") || !(low.contains("voice") || low.contains("realtime")) || seen.contains(low)) continue;
            seen.add(low);
        }
        if (!seen.contains(builtIn)) seen.add(0, builtIn); else { seen.remove(builtIn); seen.add(0, builtIn); }
        for (String id : seen) out.put(obj("id", id, "name", "Grok" + words(id.substring("grok-".length()))));
        return out;
    }
    private static int version(Matcher m) { return Integer.parseInt(m.group(1)) * 100 + (m.group(2) == null ? 0 : Math.min(99, Integer.parseInt(m.group(2)))); }

    private static final Pattern NEMOTRON = Pattern.compile("^nvidia/nemotron-(\\d+)(?:\\.(\\d+))?-(ultra|super)(-[a-z0-9.-]+)?$");
    /**
     * What NVIDIA lists that does not chat: embeddings, rerankers, retrievers, guard and safety classifiers, reward models,
     * document and picture parsers, picture, video and speech models.
     */
    private static final Pattern NOT_NIM_CHAT = Pattern.compile("embed|rerank|retriev|guard|safety|reward|parse|pii|deplot|kosmos|fuyu|neva|cosmos|flux|stable-diffusion|sdxl|clip|"
        + "streampetr|riva|translate|parakeet|canary|whisper|tts|fastpitch|audio2face|bge-|nemoretriever|grounding|ocdr|ocr|topic-control|jailbreak|gliner|vista|bevformer|sparsedrive|"
        + "usdcode|usdsearch|usdvalidate|genmol|molmim|diffdock|esm|alphafold|openfold|proteinmpnn|rfdiffusion|evo2|msa-search|corrdiff|fourcastnet|maisi|vila-?|paligemma|segment|detect");
    /**
     * Every chat model NVIDIA lists (준: "항상 모델 고르는 메뉴들을 보면 모델들이 다 누락되고 있어": only the Nemotron Ultra and
     * Super of builtIn's line, at most 6, were kept, so DeepSeek, Qwen, Llama, Kimi, Mistral … never showed): the Nemotron
     * Ultra and Super first, newest first, then NVIDIA's own other models, then everyone else's by name; builtIn always among them.
     */
    public static JSONArray nim(JSONObject body, String builtIn, String builtInName) {
        record Found(String id, int version, boolean ultra, int group) {}
        List<Found> found = new ArrayList<>();
        for (String id : ids(body)) {
            String low = id.toLowerCase(Locale.ROOT);
            if (!low.contains("/") || NOT_NIM_CHAT.matcher(low).find()) continue;
            Matcher m = NEMOTRON.matcher(low);
            if (m.matches()) found.add(new Found(id, version(m), "ultra".equals(m.group(3)), 0));
            else found.add(new Found(id, 0, false, low.startsWith("nvidia/") ? 1 : 2));
        }
        if (found.stream().noneMatch(f -> f.id.equals(builtIn))) { Matcher base = NEMOTRON.matcher(builtIn); found.add(new Found(builtIn, base.matches() ? version(base) : 0, true, 0)); }
        found.sort((a, b) -> a.group != b.group ? Integer.compare(a.group, b.group) : a.version != b.version ? Integer.compare(b.version, a.version)
            : a.ultra != b.ultra ? (a.ultra ? -1 : 1) : a.id.compareToIgnoreCase(b.id));
        JSONArray out = arr();
        for (Found f : found) {
            String name;
            if (f.id.equals(builtIn)) name = builtInName;
            else if (f.group == 0) name = "Nemotron " + (f.version / 100) + (f.version % 100 == 0 ? "" : "." + (f.version % 100)) + (f.ultra ? " Ultra" : " Super")
                + (NEMOTRON.matcher(f.id.toLowerCase(Locale.ROOT)).replaceFirst("$4").isEmpty() ? "" : " " + NEMOTRON.matcher(f.id.toLowerCase(Locale.ROOT)).replaceFirst("$4").substring(1));
            else { int slash = f.id.indexOf('/'); name = f.id.substring(slash + 1) + " · " + f.id.substring(0, slash); }
            out.put(obj("id", f.id, "name", name));
        }
        return out;
    }

    private static final Pattern LIVE = Pattern.compile("^gemini-(\\d+)(?:\\.(\\d+))?-live(-extended-thinking)?$");
    /** Live models that are not for talking: they translate or write down what they hear (their own pickers). */
    private static final Pattern NOT_TALK = Pattern.compile("(?i)translate|transcribe");
    /**
     * Every Live model the key's list offers that is not built in (GeminiProtocol.BUILT_IN_LIVE), as {id, label}: first the
     * ones newer than newerThan by name (gemini-<version>-live and its -extended-thinking, "(새 모델)"), newest first, then
     * every other model the list says takes live audio (bidiGenerateContent), as the list names it (준: "저 모델들이 엄청
     * 많을텐데 다 누락", "항상 모델 고르는 메뉴들을 보면 모델들이 다 누락되고 있어": only the gemini-N-live names were kept, so
     * the native-audio and other Live models the key had never showed). Translate and Transcribe Live are not talk models.
     */
    public static List<String[]> geminiLive(JSONObject body, String newerThan) {
        Matcher floorMatch = LIVE.matcher(newerThan == null ? "" : newerThan); int floor = floorMatch.matches() ? version(floorMatch) : 0;
        record Found(String id, int version, boolean extended) {}
        List<Found> found = new ArrayList<>();
        List<String[]> others = new ArrayList<>();
        java.util.Set<String> builtIn = new java.util.HashSet<>();
        for (String[] m : GeminiProtocol.BUILT_IN_LIVE) builtIn.add(m[0]);
        JSONArray models = body == null ? null : body.optJSONArray("models");
        for (int i = 0; models != null && i < models.length(); i++) {
            JSONObject model = models.optJSONObject(i); if (model == null) continue;
            String id = model.optString("name").replaceFirst("^models/", "");
            if (id.isBlank() || builtIn.contains(id) || NOT_TALK.matcher(id).find()) continue;
            JSONArray methods = model.optJSONArray("supportedGenerationMethods");
            boolean live = methods != null && methods.toString().contains("\"bidiGenerateContent\"");
            if (methods != null && !live) continue;
            Matcher m = LIVE.matcher(id);
            if (m.matches() && version(m) > floor) { found.add(new Found(id, version(m), m.group(3) != null)); continue; }
            if (!live) continue;   // a list that does not say what a model takes: only the Live names are known to talk
            if (others.stream().anyMatch(o -> o[0].equals(id))) continue;
            String shown = model.optString("displayName", "").strip();
            others.add(new String[]{id, shown.isEmpty() ? id : shown});
        }
        found.sort((a, b) -> a.version != b.version ? Integer.compare(b.version, a.version) : a.extended != b.extended ? (a.extended ? -1 : 1) : 0);
        List<String[]> out = new ArrayList<>();
        for (Found f : found) out.add(new String[]{f.id, "Gemini " + (f.version / 100) + (f.version % 100 == 0 ? "" : "." + (f.version % 100)) + " Live" + (f.extended ? " Extended Thinking" : "") + " (새 모델)"});
        out.addAll(others);
        return out;
    }
    /** Whether a Live model's name says it is newer than newerThan (gemini-<version>-live …): it goes before the built-in ones. */
    public static boolean newerLive(String id, String newerThan) {
        Matcher floorMatch = LIVE.matcher(newerThan == null ? "" : newerThan), m = LIVE.matcher(id == null ? "" : id);
        return m.matches() && floorMatch.matches() && version(m) > version(floorMatch);
    }
}
