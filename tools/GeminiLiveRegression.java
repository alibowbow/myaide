package dev.jun.gyeot.core;

import java.util.List;
import org.json.JSONArray;
import org.json.JSONObject;

/**
 * 준: "구글 Ai studio 무료키에 제미나이 4 라이브와 트랜슬레이트가 출시됐어 적용해줘" (2026-12-03). Gemini 4 Live (gemini-4-live) takes
 * the place of 3.8 Live and 3.8 Live Extended Thinking and keeps the thinking level; Gemini 4 Live Translate (gemini-4-live-translate)
 * is the interpreter's model, with 3.5 Live Translate behind it when this key cannot open it. Later that day: with a level
 * (LOW · MEDIUM · HIGH) 4 Live takes background calls only, so every function goes NON_BLOCKING then; MINIMAL is its fast mode.
 */
public final class GeminiLiveRegression {
    private static int checks;
    private static void check(boolean yes, String message) { if (!yes) throw new AssertionError(message); checks++; }
    private static JSONObject setup(String mode, GeminiProtocol.Options options) { return GeminiProtocol.setup(mode, options, "").getJSONObject("setup"); }
    private static GeminiProtocol.Options options(String model, String depth) {
        GeminiProtocol.Options options = new GeminiProtocol.Options(); options.model = model; options.thinkingLevel = depth; options.search = false; return options;
    }
    private static boolean nonBlocking(JSONObject setup) {
        JSONArray tools = setup.optJSONArray("tools");
        for (int i = 0; tools != null && i < tools.length(); i++) {
            JSONArray declared = tools.getJSONObject(i).optJSONArray("functionDeclarations");
            for (int j = 0; declared != null && j < declared.length(); j++) if ("NON_BLOCKING".equals(declared.getJSONObject(j).optString("behavior"))) return true;
        }
        return false;
    }
    /** Every declared function (there are some) is NON_BLOCKING. */
    private static boolean allNonBlocking(JSONObject setup) {
        JSONArray tools = setup.optJSONArray("tools"); int seen = 0;
        for (int i = 0; tools != null && i < tools.length(); i++) {
            JSONArray declared = tools.getJSONObject(i).optJSONArray("functionDeclarations");
            for (int j = 0; declared != null && j < declared.length(); j++) { seen++; if (!"NON_BLOCKING".equals(declared.getJSONObject(j).optString("behavior"))) return false; }
        }
        return seen > 5;
    }
    private static JSONObject models(String... ids) {
        JSONArray list = new JSONArray();
        for (String id : ids) list.put(new JSONObject().put("name", "models/" + id).put("supportedGenerationMethods", new JSONArray().put("bidiGenerateContent")));
        return new JSONObject().put("models", list);
    }

    public static void main(String[] args) {
        // The default and the choices: 4 Live first and named 기본; the 3.8 two stay, without 기본.
        check(GeminiProtocol.DEFAULT_LIVE.equals("gemini-4-live"), "default " + GeminiProtocol.DEFAULT_LIVE);
        check(GeminiProtocol.BUILT_IN_LIVE[0][0].equals("gemini-4-live") && GeminiProtocol.BUILT_IN_LIVE[0][1].contains("(기본)"), "4 Live first and the default");
        int defaults = 0; boolean has38 = false, hasExtended = false;
        for (String[] model : GeminiProtocol.BUILT_IN_LIVE) {
            if (model[1].contains("기본")) defaults++;
            has38 |= model[0].equals("gemini-3.8-live"); hasExtended |= model[0].equals("gemini-3.8-live-extended-thinking");
        }
        check(defaults == 1 && has38 && hasExtended, "one default, the 3.8 two still offered");
        check(GeminiProtocol.liveModel("") .equals("gemini-4-live") && GeminiProtocol.liveModel("gemini-3.8-live").equals("gemini-3.8-live"), "unknown → 4 Live, 3.8 kept when chosen");

        // Thinking level: 4 Live and Extended Thinking take it, 3.8 Live and 2.5 Flash do not.
        check(GeminiProtocol.thinks("gemini-4-live") && GeminiProtocol.thinks("gemini-3.8-live-extended-thinking"), "4 Live and Extended Thinking think");
        check(!GeminiProtocol.thinks("gemini-3.8-live") && !GeminiProtocol.thinks(GeminiProtocol.FLASH_25) && !GeminiProtocol.thinks("gemini-3.1-flash-live-preview"), "3.8 Live, 3.1, 2.5 do not");
        check(!GeminiProtocol.extended("gemini-4-live"), "4 Live is not Extended Thinking: no NON_BLOCKING, no v1alpha");

        JSONObject four = setup(GeminiProtocol.ASSISTANT, options("gemini-4-live", "HIGH"));
        check(four.getString("model").equals("models/gemini-4-live"), "model " + four.getString("model"));
        JSONObject thinking = four.getJSONObject("generationConfig").optJSONObject("thinkingConfig");
        check(thinking != null && "HIGH".equals(thinking.optString("thinkingLevel")) && !thinking.has("thinkingBudget"), "4 Live sends the chosen depth: " + thinking);
        // 준 2026-12-03: on 4 Live with a level the phone tools were declared waiting (as 3.8 Live) and it never called one
        // ("유튜브 뮤직 켜 드릴게요", nothing opened). Thinking with a level, 4 Live takes background calls only (Google's page).
        check(allNonBlocking(four), "4 Live with a level declares every function NON_BLOCKING");
        check(GeminiProtocol.deep(options("gemini-4-live", "LOW")) && GeminiProtocol.deep(options("gemini-4-live", "HIGH")), "LOW and HIGH are deep");
        JSONObject fast = setup(GeminiProtocol.ASSISTANT, options("gemini-4-live", "MINIMAL"));
        check(!fast.getJSONObject("generationConfig").has("thinkingConfig") && !nonBlocking(fast) && !GeminiProtocol.deep(options("gemini-4-live", "MINIMAL")),
            "MINIMAL is 4 Live's fast mode: no thinking level, waiting calls as 3.8 Live");
        check(java.util.Arrays.equals(GeminiProtocol.thinkingLevels("gemini-4-live"), new String[]{"MINIMAL", "LOW", "MEDIUM", "HIGH"}), "4 Live offers MINIMAL first");
        check(java.util.Arrays.equals(GeminiProtocol.thinkingLevels("gemini-3.8-live-extended-thinking"), new String[]{"LOW", "MEDIUM", "HIGH"}) && GeminiProtocol.thinkingLevels("gemini-3.8-live").length == 0,
            "Extended Thinking has no MINIMAL; 3.8 Live no level");
        GeminiProtocol.Options minimalOnExtended = options("gemini-3.8-live-extended-thinking", "MINIMAL");
        check("LOW".equals(setup(GeminiProtocol.ASSISTANT, minimalOnExtended).getJSONObject("generationConfig").getJSONObject("thinkingConfig").getString("thinkingLevel")),
            "MINIMAL saved, Extended Thinking chosen: LOW");
        check(!GeminiProtocol.deep(options("gemini-3.8-live", "HIGH")) && GeminiProtocol.deep(options("gemini-3.8-live-extended-thinking", "LOW")), "3.8 Live waits, Extended Thinking is deep");
        JSONObject narrator = setup(GeminiProtocol.NARRATOR, options("gemini-4-live", "HIGH"));
        check(!narrator.getJSONObject("generationConfig").has("thinkingConfig"), "a script read aloud on 4 Live: fast mode");
        check(narrator.getJSONObject("systemInstruction").getJSONArray("parts").getJSONObject(0).getString("text").equals(GeminiProtocol.NARRATION), "판서's narrator keeps its teacher's instructions");
        // 음성조작's voice (준: "꼭 음성으로 말해야되는 경우엔 gemini4 live로 … 그 말만 하고", "음성 합성기는 별로라"): 4 Live, Sulafat, fast
        // mode, its own instructions (say the line only), no tools, no transcription, no thinking.
        GeminiProtocol.Options announcer = options("gemini-4-live", "HIGH"); announcer.voice = "Sulafat"; announcer.narration = GeminiProtocol.ANNOUNCER;
        JSONObject spoken = setup(GeminiProtocol.NARRATOR, announcer);
        check(spoken.getString("model").equals("models/gemini-4-live"), "음성조작's voice is 4 Live: " + spoken.optString("model"));
        check(spoken.getJSONObject("systemInstruction").getJSONArray("parts").getJSONObject(0).getString("text").equals(GeminiProtocol.ANNOUNCER), "its own instructions");
        check(GeminiProtocol.ANNOUNCER.contains("exactly as written") && GeminiProtocol.ANNOUNCER.contains("do not answer"), "the line only, never answered");
        check(!spoken.getJSONObject("generationConfig").has("thinkingConfig") && !spoken.has("tools") && !spoken.has("outputAudioTranscription"), "fast mode, no tools, no transcription");
        check("Sulafat".equals(spoken.getJSONObject("generationConfig").getJSONObject("speechConfig").getJSONObject("voiceConfig").getJSONObject("prebuiltVoiceConfig").getString("voiceName")), "in Sulafat");
        JSONArray modalities = spoken.getJSONObject("generationConfig").getJSONArray("responseModalities");
        check(modalities.length() == 1 && "AUDIO".equals(modalities.getString(0)), "audio only");
        check(setup(GeminiProtocol.ASSISTANT, options("gemini-4-live", "nonsense")).getJSONObject("generationConfig").getJSONObject("thinkingConfig").getString("thinkingLevel").equals("MEDIUM"), "an unknown depth is MEDIUM");
        GeminiProtocol.Options refused = options("gemini-4-live", "LOW"); refused.depthRefused = true;
        check(!setup(GeminiProtocol.ASSISTANT, refused).getJSONObject("generationConfig").has("thinkingConfig"), "a refused depth goes without thinkingConfig");
        check(!GeminiProtocol.depth(refused) && GeminiProtocol.depth(options("gemini-4-live", "LOW")), "depth() follows the refusal");
        check(!nonBlocking(setup(GeminiProtocol.ASSISTANT, refused)) && !GeminiProtocol.deep(refused), "a refused level is fast mode: waiting calls");
        GeminiProtocol.Options extendedRefused = options("gemini-3.8-live-extended-thinking", "LOW"); extendedRefused.depthRefused = true;
        check(GeminiProtocol.depth(extendedRefused), "Extended Thinking always sends its depth (its own refusal path)");
        check(!setup(GeminiProtocol.ASSISTANT, options("gemini-3.8-live", "HIGH")).getJSONObject("generationConfig").has("thinkingConfig"), "3.8 Live: no thinkingConfig (as before)");
        JSONObject extended = setup(GeminiProtocol.ASSISTANT, options("gemini-3.8-live-extended-thinking", "LOW"));
        check("LOW".equals(extended.getJSONObject("generationConfig").getJSONObject("thinkingConfig").optString("thinkingLevel")) && nonBlocking(extended), "Extended Thinking as before");
        JSONObject browser = setup(GeminiProtocol.ASSISTANT, browserOnly(options("gemini-4-live", "HIGH")));
        check(browser.getJSONObject("generationConfig").has("thinkingConfig") && nonBlocking(browser), "the browser's Live control on 4 Live with a level: depth, background");
        JSONObject browserFast = setup(GeminiProtocol.ASSISTANT, browserOnly(options("gemini-4-live", "MINIMAL")));
        check(!browserFast.getJSONObject("generationConfig").has("thinkingConfig") && !nonBlocking(browserFast), "the browser's Live control on fast 4 Live: waiting");

        // Newer Live models the key's list shows: above 4 Live only (4 Live is built in, its Translate is not a conversation model).
        List<String[]> found = ModelWatch.geminiLive(models("gemini-4-live", "gemini-4-live-translate", "gemini-3.8-live", "gemini-4.1-live", "gemini-5-live"), GeminiProtocol.LIVE_4);
        check(found.size() == 2 && found.get(0)[0].equals("gemini-5-live") && found.get(1)[0].equals("gemini-4.1-live"), "newer than 4 Live: " + found.size());
        GeminiProtocol.detectedLive(found);
        check(GeminiProtocol.thinks("gemini-5-live") && GeminiProtocol.thinks("gemini-4.1-live"), "later Live models think too");
        check(GeminiProtocol.LIVE_MODELS.length == GeminiProtocol.BUILT_IN_LIVE.length + 2, "found ones join the built-in list");
        GeminiProtocol.detectedLive(List.of());

        // The interpreter: 4 Live Translate, target and echo as before; 연결 확인 names its model.
        GeminiProtocol.Options interpreter = new GeminiProtocol.Options(); interpreter.translationTargetCode = "ja";
        JSONObject translate = setup(GeminiProtocol.INTERPRETER, interpreter);
        check(translate.getString("model").equals("models/gemini-4-live-translate"), "interpreter model " + translate.getString("model"));
        JSONObject translation = translate.getJSONObject("generationConfig").getJSONObject("translationConfig");
        check(translation.getString("targetLanguageCode").equals("ja") && !translation.getBoolean("echoTargetLanguage"), "target and echo: " + translation);
        check(!translate.has("systemInstruction") && !translate.has("tools") && !translate.getJSONObject("generationConfig").has("thinkingConfig"), "Translate takes audio only");
        GeminiProtocol.Options named = new GeminiProtocol.Options(); named.translate = GeminiProtocol.TRANSLATE_35;
        check(setup(GeminiProtocol.INTERPRETER, named).getString("model").equals("models/gemini-3.5-live-translate-preview"), "연결 확인 opens the one it names");

        // Refusals: the model itself (not found, not offered for Live) and not a key problem.
        String notFound = "1008 models/gemini-4-live-translate is not found for API version v1beta, or is not supported for bidiGenerateContent.";
        check(GeminiProtocol.modelRefused(notFound) && GeminiProtocol.modelRefused("Requested entity was not found. (404)"), "not found is the model's");
        check(!GeminiProtocol.modelRefused("API key not valid. Please pass a valid API key.") && !GeminiProtocol.modelRefused("429 RESOURCE_EXHAUSTED quota") && !GeminiProtocol.modelRefused("1011 internal error"), "key, quota, server are not");
        check(!GeminiProtocol.translateRefused("API key not valid. Please pass a valid API key.") && GeminiProtocol.translateModel().equals(GeminiProtocol.TRANSLATE), "a key problem keeps 4 Live Translate (said as it is)");
        check(!GeminiProtocol.translateRefused("1011 internal error") && GeminiProtocol.translateModel().equals(GeminiProtocol.TRANSLATE), "a server hiccup keeps it");
        check(GeminiProtocol.translateRefused(notFound) && GeminiProtocol.translateModel().equals(GeminiProtocol.TRANSLATE_35), "not found → 3.5 Live Translate");
        check(setup(GeminiProtocol.INTERPRETER, interpreter).getString("model").equals("models/gemini-3.5-live-translate-preview"), "the next connection opens 3.5");
        check(!GeminiProtocol.translateRefused(notFound) && !GeminiProtocol.translateRefused("RESOURCE_EXHAUSTED limit: 0"), "only once: 3.5's own refusal is said as it is");

        // 받아쓰기 (준, 2026-12-10: "음성조작 퍼레 음성대화 받아쓰기 등 기본을 다 1 라이브로 하자"): every dictation connection opens
        // Gemini Transcribe Live 1 with the language and text only; a key that cannot open it moves to 3.5 Transcribe Live once.
        GeminiProtocol.Options heard = new GeminiProtocol.Options(); heard.speechLanguage = GeminiProtocol.KOREAN;
        JSONObject dictation = setup(GeminiProtocol.DICTATION, heard);
        check(dictation.getString("model").equals("models/gemini-transcribe-live-1"), "dictation model " + dictation.getString("model"));
        check(dictation.getJSONObject("inputAudioTranscription").getJSONArray("languageCodes").getString(0).equals("ko-KR")
            && dictation.getJSONObject("generationConfig").getJSONArray("responseModalities").getString(0).equals("TEXT")
            && !dictation.getJSONObject("generationConfig").has("thinkingConfig") && !dictation.has("tools"), "Live 1 takes the language and writes text, as 3.5 did: " + dictation);
        check(GeminiProtocol.transcribeLabel().equals("Gemini Transcribe Live 1"), "said as Gemini Transcribe Live 1");
        GeminiProtocol.Options probe35 = new GeminiProtocol.Options(); probe35.transcribe = GeminiProtocol.TRANSCRIBE_35;
        check(setup(GeminiProtocol.DICTATION, probe35).getString("model").equals("models/gemini-3.5-transcribe-live"), "연결 확인 opens 3.5 by its id");
        String transcribeNotFound = "1008 models/gemini-transcribe-live-1 is not found for API version v1beta, or is not supported for bidiGenerateContent.";
        check(!GeminiProtocol.transcribeRefused("API key not valid. Please pass a valid API key.") && GeminiProtocol.transcribeModel().equals(GeminiProtocol.TRANSCRIBE), "a key problem keeps Live 1 (handled as it is)");
        check(!GeminiProtocol.transcribeRefused("1011 internal error") && !GeminiProtocol.transcribeRefused("Unsupported language code: ko-KR") && GeminiProtocol.transcribeModel().equals(GeminiProtocol.TRANSCRIBE), "a server hiccup or a refused language keeps it");
        check(GeminiProtocol.transcribeRefused(transcribeNotFound) && GeminiProtocol.transcribeModel().equals(GeminiProtocol.TRANSCRIBE_35), "not found → 3.5 Transcribe Live");
        check(setup(GeminiProtocol.DICTATION, heard).getString("model").equals("models/gemini-3.5-transcribe-live") && GeminiProtocol.transcribeLabel().equals("Gemini 3.5 Transcribe Live"), "the next connection opens 3.5 and says so");
        check(!GeminiProtocol.transcribeRefused(transcribeNotFound) && !GeminiProtocol.transcribeRefused("RESOURCE_EXHAUSTED limit: 0"), "only once: 3.5's own refusal is handled as it always was");
        check(GeminiProtocol.transcribeMoved(transcribeNotFound).startsWith("Gemini Transcribe Live 1을 이 키로 열 수 없어 3.5 Transcribe Live로"), "the phone log's line");
        GeminiProtocol.transcribeAgain();
        check(GeminiProtocol.transcribeRefused("429 RESOURCE_EXHAUSTED: You exceeded your current quota for gemini-transcribe-live-1, limit: 0") && GeminiProtocol.transcribeModel().equals(GeminiProtocol.TRANSCRIBE_35), "a free-tier limit of the new model → 3.5 too");
        GeminiProtocol.transcribeAgain();

        // 녹음 파일 받아쓰기 (준: "녹음파일 받아쓰기는 트랜스크라이브1으로"): Gemini Transcribe 1 first, 3.5 Transcribe next, then Flash-Lite.
        check(GeminiAudio.MODELS[0].equals("gemini-transcribe-1") && GeminiAudio.MODELS[1].equals("gemini-3.5-transcribe") && GeminiAudio.MODELS[2].equals(GeminiWork.FLASH_LITE[0]),
            "recordings: " + String.join(", ", GeminiAudio.MODELS));
        check(GeminiQuota.label("gemini-transcribe-1").equals("Gemini Transcribe 1") && GeminiQuota.label("gemini-3.5-transcribe").equals("Gemini 3.5 Transcribe"), "both said by name");
        check(GeminiSearch.tryNext(404, "models/gemini-transcribe-1 is not found for API version v1beta") && GeminiSearch.tryNext(429, "RESOURCE_EXHAUSTED"), "a key that cannot open it, or its limit, goes on to 3.5");

        // The same calls: promises with no call ("켜 드릴게요", "알려 드릴게요") and an English greeting answered in English.
        String told = GeminiProtocol.instructions(GeminiProtocol.ASSISTANT, options("gemini-4-live", "MEDIUM"));
        check(told.contains(GeminiProtocol.DO_NOT_PROMISE) && told.contains("Speak Korean, also when the user greets you in English"), "every assistant call: no promise without the call, Korean");
        check(told.contains("give the content itself now at the length it needs"), "taught at the length it needs");
        System.out.println("Gemini Live regression checks passed: " + checks);
    }
    private static GeminiProtocol.Options browserOnly(GeminiProtocol.Options options) { options.browserOnly = true; return options; }
}
