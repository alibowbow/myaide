package dev.jun.gyeot.core;

import java.util.List;
import org.json.JSONArray;
import org.json.JSONObject;

/**
 * 준 (2026-12-07): "음성대화 모댈 선택을 할 수가 없어", "왜 모델이 저거 밖에 없어?", "APi모델들은 다 어디가고", "저 모델들이 엄청
 * 많을텐데 다 누락", "항상 모델 고르는 메뉴들을 보면 모델들이 다 누락되고 있어". The voice conversation's models by how they are
 * paid for (core/VoiceModels: API = Gemini's free key, GPT's paid key; 구독 = GPT and Grok over their sign-ins), every one a list
 * offers (OpenAiProtocol.voiceModels, ModelWatch.grokVoice, ModelWatch.geminiLive), and the readers that kept only some of a
 * list's models (ModelWatch.grok's floor, NVIDIA's cap, OpenAI's order). Run by tools/build.py.
 */
public final class VoiceModelsRegression {
    private static int checks;
    private static void check(boolean yes, String message) { if (!yes) throw new AssertionError(message); checks++; }

    public static void main(String[] args) throws Exception {
        openai();
        groups();
        current();
        change();
        grok();
        gemini();
        nim();
        System.out.println("VoiceModelsRegression: " + checks + " checks passed");
    }

    private static List<String> ids(JSONArray a) {
        List<String> out = new java.util.ArrayList<>();
        for (int i = 0; i < a.length(); i++) out.add(a.optJSONObject(i).optString("id"));
        return out;
    }

    /** OpenAI's voice models from either list shape: GPT-Live and every realtime talk model, snapshots folded, not translate or transcribe. */
    private static void openai() throws Exception {
        JSONObject api = new JSONObject().put("data", new JSONArray()
            .put(new JSONObject().put("id", "gpt-realtime-2.1")).put(new JSONObject().put("id", "gpt-realtime-2.1-mini"))
            .put(new JSONObject().put("id", "gpt-realtime")).put(new JSONObject().put("id", "gpt-realtime-2025-08-28"))
            .put(new JSONObject().put("id", "gpt-4o-realtime-preview")).put(new JSONObject().put("id", "gpt-4o-mini-realtime-preview"))
            .put(new JSONObject().put("id", "gpt-realtime-translate")).put(new JSONObject().put("id", "gpt-4o-transcribe"))
            .put(new JSONObject().put("id", "gpt-realtime-whisper")).put(new JSONObject().put("id", "gpt-6-luna")).put(new JSONObject().put("id", "tts-1")));
        List<String> got = ids(OpenAiProtocol.voiceModels(api));
        check(got.containsAll(List.of("gpt-realtime-2.1", "gpt-realtime-2.1-mini", "gpt-realtime", "gpt-4o-realtime-preview", "gpt-4o-mini-realtime-preview")), "every realtime model kept · " + got);
        check(!got.contains("gpt-realtime-2025-08-28"), "a dated snapshot folded into its model · " + got);
        check(!got.contains("gpt-realtime-translate") && !got.contains("gpt-4o-transcribe") && !got.contains("gpt-realtime-whisper") && !got.contains("gpt-6-luna") && !got.contains("tts-1"), "no translator, transcriber, chat or speech model · " + got);
        check(got.indexOf("gpt-realtime-2.1") < got.indexOf("gpt-realtime") && got.indexOf("gpt-realtime") < got.indexOf("gpt-4o-realtime-preview"), "newer first · " + got);
        check(got.indexOf("gpt-realtime-2.1") < got.indexOf("gpt-realtime-2.1-mini"), "mini after its model · " + got);
        JSONObject plan = new JSONObject().put("models", new JSONArray()
            .put(new JSONObject().put("slug", "gpt-live-1.1-codex").put("display_name", "GPT-Live 1.1").put("visibility", "list"))
            .put(new JSONObject().put("slug", "gpt-realtime-2.1").put("display_name", "GPT Realtime 2.1").put("visibility", "list"))
            .put(new JSONObject().put("slug", "gpt-realtime-old").put("visibility", "hide"))
            .put(new JSONObject().put("slug", "gpt-6.1-sol").put("visibility", "list")));
        List<String> signIn = ids(OpenAiProtocol.voiceModels(plan));
        check(signIn.equals(List.of("gpt-live-1.1-codex", "gpt-realtime-2.1")), "the plan's: GPT-Live first, hidden and chat models out · " + signIn);
        check(OpenAiProtocol.voiceModels(null).length() == 0, "no list, none");
        check(OpenAiVoice.realtimeName("gpt-4o-mini-realtime-preview").equals("GPT-4o mini Realtime preview"), "a name from the id · " + OpenAiVoice.realtimeName("gpt-4o-mini-realtime-preview"));
    }

    /** The menu's groups: every listed model, the built-in ones kept, GPT-Live only on the sign-in. */
    private static void groups() throws Exception {
        List<VoiceModels.Pick> gemini = VoiceModels.gemini(GeminiProtocol.LIVE_MODELS);
        check(gemini.size() == GeminiProtocol.LIVE_MODELS.length && gemini.stream().allMatch(p -> p.group() == VoiceModels.Group.GEMINI), "every Gemini Live model");
        JSONArray listed = new JSONArray().put(new JSONObject().put("id", "gpt-4o-realtime-preview").put("name", "GPT-4o Realtime preview"))
            .put(new JSONObject().put("id", "gpt-live-1.1-codex").put("name", "GPT-Live"));
        List<VoiceModels.Pick> key = VoiceModels.gptKey(listed);
        check(key.stream().anyMatch(p -> p.id().equals("gpt-4o-realtime-preview")), "a listed realtime model on the key");
        check(key.stream().noneMatch(p -> p.id().startsWith("gpt-live")), "no GPT-Live on a key");
        check(key.stream().anyMatch(p -> p.id().equals(OpenAiVoice.REALTIME)) && key.stream().anyMatch(p -> p.id().equals(OpenAiVoice.REALTIME_MINI)), "the built-in ones stay");
        check(VoiceModels.gptKey(null).size() == OpenAiVoice.REALTIME_MODELS.length, "no list read yet: the built-in ones");
        List<VoiceModels.Pick> signIn = VoiceModels.gptSignIn(listed);
        check(signIn.get(0).id().equals(VoiceModels.GPT_LIVE) && signIn.get(0).group() == VoiceModels.Group.GPT_SIGNIN, "GPT-Live first on the sign-in");
        check(signIn.stream().filter(p -> p.id().startsWith("gpt-live")).count() == 1, "GPT-Live once");
        List<VoiceModels.Pick> grok = VoiceModels.grok(new JSONArray().put(new JSONObject().put("id", "grok-voice-2").put("name", "Grok voice 2")));
        check(grok.get(0).id().equals(RealtimeVoice.Kind.GROK.model) && grok.stream().anyMatch(p -> p.id().equals("grok-voice-2")), "Grok's voice models with the default first · " + grok);
        check(VoiceModels.Group.GEMINI.api && VoiceModels.Group.GPT_KEY.api && !VoiceModels.Group.GPT_SIGNIN.api && !VoiceModels.Group.GROK.api, "API and 구독");
        check(new VoiceModels.Pick(VoiceModels.Group.GPT_KEY, "gpt-realtime-2.1-mini", "GPT Realtime 2.1 mini").shown().equals("GPT Realtime 2.1 mini · 유료 API 키"), "shown on the key");
        check(new VoiceModels.Pick(VoiceModels.Group.GROK, "grok-voice-latest", "Grok Voice").shown().equals("Grok Voice · 구독"), "shown on a sign-in");
    }

    private static void current() {
        List<VoiceModels.Pick> all = new java.util.ArrayList<>();
        all.addAll(VoiceModels.gemini(GeminiProtocol.LIVE_MODELS));
        all.addAll(VoiceModels.gptKey(null)); all.addAll(VoiceModels.gptSignIn(null)); all.addAll(VoiceModels.grok(null));
        VoiceModels.Pick g = VoiceModels.current(all, "gemini", false, false, "", GeminiProtocol.LIVE_MODELS[0][0], "");
        check(g.group() == VoiceModels.Group.GEMINI && g.id().equals(GeminiProtocol.LIVE_MODELS[0][0]), "Gemini Live in use");
        VoiceModels.Pick live = VoiceModels.current(all, "GPT", false, true, OpenAiVoice.REALTIME, "", "");
        check(live.id().equals(VoiceModels.GPT_LIVE), "a GPT-Live voice on the sign-in is GPT-Live");
        VoiceModels.Pick onKey = VoiceModels.current(all, "GPT", true, true, OpenAiVoice.REALTIME_MINI, "", "");
        check(onKey.group() == VoiceModels.Group.GPT_KEY && onKey.id().equals(OpenAiVoice.REALTIME_MINI), "the key is never GPT-Live");
        VoiceModels.Pick rt = VoiceModels.current(all, "GPT", false, false, OpenAiVoice.REALTIME, "", "");
        check(rt.group() == VoiceModels.Group.GPT_SIGNIN && rt.id().equals(OpenAiVoice.REALTIME), "realtime on the sign-in");
        VoiceModels.Pick grok = VoiceModels.current(all, "GROK", false, false, "", "", "grok-voice-latest");
        check(grok.group() == VoiceModels.Group.GROK, "Grok");
        VoiceModels.Pick unknown = VoiceModels.current(all, "GPT", true, false, "gpt-4o-realtime-preview", "", "");
        check(unknown.id().equals("gpt-4o-realtime-preview") && !unknown.name().isEmpty(), "one not listed (yet) is still named · " + unknown);
    }

    /** A pick sets the engine, the link and its model; GPT-Live and the realtime models speak only in their own voices. */
    private static void change() {
        VoiceModels.Change live = VoiceModels.change(new VoiceModels.Pick(VoiceModels.Group.GPT_SIGNIN, VoiceModels.GPT_LIVE, "GPT-Live"), "marin");
        check(live.engine().equals("GPT") && live.link().equals(OpenAiVoice.LINK_CODEX) && live.gptVoice().equals(RealtimeVoice.LIVE_VOICES[0][0]), "GPT-Live swaps a realtime voice for its own");
        VoiceModels.Change keep = VoiceModels.change(new VoiceModels.Pick(VoiceModels.Group.GPT_SIGNIN, VoiceModels.GPT_LIVE, "GPT-Live"), RealtimeVoice.LIVE_VOICES[0][0]);
        check(keep.gptVoice().isEmpty(), "a GPT-Live voice stays");
        VoiceModels.Change mini = VoiceModels.change(new VoiceModels.Pick(VoiceModels.Group.GPT_KEY, OpenAiVoice.REALTIME_MINI, "mini"), RealtimeVoice.LIVE_VOICES[0][0]);
        check(mini.link().equals(OpenAiVoice.LINK_API) && mini.realtimeModel().equals(OpenAiVoice.REALTIME_MINI) && mini.gptVoice().equals(RealtimeVoice.Kind.GPT.voice), "the key's model with a realtime voice");
        VoiceModels.Change gem = VoiceModels.change(new VoiceModels.Pick(VoiceModels.Group.GEMINI, "gemini-4-live", "Gemini 4 Live"), "marin");
        check(gem.engine().equals("gemini") && gem.liveModel().equals("gemini-4-live") && gem.link().isEmpty() && gem.gptVoice().isEmpty(), "Gemini leaves GPT's settings");
        VoiceModels.Change grok = VoiceModels.change(new VoiceModels.Pick(VoiceModels.Group.GROK, "grok-voice-2", "Grok voice 2"), "marin");
        check(grok.engine().equals("GROK") && grok.grokModel().equals("grok-voice-2"), "Grok's model");
        check(RealtimeVoice.Kind.GROK.url("grok-voice-2").endsWith("grok-voice-2") || RealtimeVoice.Kind.GROK.url("grok-voice-2").contains("grok-voice-2"), "Grok's socket names its model · " + RealtimeVoice.Kind.GROK.url("grok-voice-2"));
    }

    /** xAI's list: every chat model (no version floor, no cap), and the voice models apart. */
    private static void grok() throws Exception {
        JSONArray data = new JSONArray();
        for (String id : new String[]{"grok-4.7", "grok-4.7-fast-reasoning", "grok-4.5", "grok-3", "grok-3-mini", "grok-2-vision", "grok-code-fast-1", "grok-imagine-image", "grok-voice-latest", "grok-voice-2", "grok-2-image", "grok-4-latest", "Grok-Bad"})
            data.put(new JSONObject().put("id", id));
        JSONObject body = new JSONObject().put("data", data);
        List<String> chat = ids(ModelWatch.grok(body, "grok-4.7", "Grok 4.7"));
        check(chat.containsAll(List.of("grok-4.7", "grok-4.7-fast-reasoning", "grok-4.5", "grok-3", "grok-3-mini", "grok-code-fast-1")), "every chat model, old ones too · " + chat);
        check(!chat.contains("grok-imagine-image") && !chat.contains("grok-voice-latest") && !chat.contains("grok-2-image") && !chat.contains("grok-4-latest") && !chat.contains("Grok-Bad"), "no image, voice, alias or odd id · " + chat);
        check(chat.indexOf("grok-4.7") < chat.indexOf("grok-3") && chat.indexOf("grok-3") < chat.indexOf("grok-code-fast-1"), "newest first, unnumbered after · " + chat);
        List<String> voice = ids(ModelWatch.grokVoice(body, "grok-voice-latest"));
        check(voice.get(0).equals("grok-voice-latest") && voice.contains("grok-voice-2"), "the voice models, the default first · " + voice);
        check(!voice.contains("grok-4.7"), "no chat model among the voices");
    }

    private static void gemini() throws Exception {
        JSONArray models = new JSONArray()
            .put(new JSONObject().put("name", "models/gemini-5-live").put("displayName", "Gemini 5 Live").put("supportedGenerationMethods", new JSONArray().put("bidiGenerateContent")))
            .put(new JSONObject().put("name", "models/gemini-live-2.5-flash-native-audio").put("displayName", "Gemini 2.5 Flash Native Audio").put("supportedGenerationMethods", new JSONArray().put("bidiGenerateContent")))
            .put(new JSONObject().put("name", "models/gemini-4-live-translate").put("displayName", "Translate").put("supportedGenerationMethods", new JSONArray().put("bidiGenerateContent")))
            .put(new JSONObject().put("name", "models/gemini-4.1-flash").put("displayName", "Flash").put("supportedGenerationMethods", new JSONArray().put("generateContent")));
        List<String[]> live = ModelWatch.geminiLive(new JSONObject().put("models", models), GeminiProtocol.LIVE_4);
        List<String> got = new java.util.ArrayList<>(); for (String[] m : live) got.add(m[0]);
        check(got.contains("gemini-5-live") && got.contains("gemini-live-2.5-flash-native-audio"), "every Live model the key lists · " + got);
        check(!got.contains("gemini-4-live-translate") && !got.contains("gemini-4.1-flash"), "no translator, no text model · " + got);
        check(got.indexOf("gemini-5-live") == 0, "a newer Live first · " + got);
        check(ModelWatch.newerLive("gemini-5-live", GeminiProtocol.LIVE_4) && !ModelWatch.newerLive("gemini-3.8-live", GeminiProtocol.LIVE_4), "newer than 4 Live");
    }

    /** NVIDIA's list: no cap; tools that are not chat models (embedders, rerankers, guards) out. */
    private static void nim() throws Exception {
        JSONArray data = new JSONArray();
        for (int i = 0; i < 30; i++) data.put(new JSONObject().put("id", "meta/llama-3." + i + "-70b-instruct"));
        for (String id : new String[]{"nvidia/llama-3.1-nemotron-ultra-253b-v1", "nvidia/nv-embedqa-e5-v5", "nvidia/llama-3.2-nv-rerankqa-1b-v2", "meta/llama-guard-4-12b", "nvidia/nemoretriever-parse"})
            data.put(new JSONObject().put("id", id));
        List<String> got = ids(ModelWatch.nim(new JSONObject().put("data", data), "nvidia/llama-3.1-nemotron-ultra-253b-v1", "Nemotron Ultra"));
        check(got.size() >= 31, "no cap: " + got.size());
        check(got.get(0).equals("nvidia/llama-3.1-nemotron-ultra-253b-v1"), "Nemotron first · " + got.get(0));
        check(got.stream().noneMatch(id -> id.contains("embed") || id.contains("rerank") || id.contains("guard") || id.contains("parse")), "no embedder, reranker, guard or parser · " + got);
    }
}
