package dev.jun.gyeot.core;

import java.util.ArrayList;
import java.util.List;
import org.json.JSONArray;
import org.json.JSONObject;

/**
 * The voice conversation's models, by how they are paid for (준: "Api / Gemini 무료 api키 음성모델들 / Gpt 유료 api키 음성
 * 모델들 / 구독 / Gpt ouath 음성 / 그록 ouath 음성", "저 모델들이 엄청 많을텐데 다 누락"): every Live model the Gemini key's
 * list offers (GeminiProtocol.LIVE_MODELS, ModelWatch.geminiLive), every realtime model the OpenAI API key's list offers, and on
 * the subscriptions GPT-Live and the realtime models over the ChatGPT sign-in, and xAI's voice models over the Grok sign-in.
 * Before a list was read, its built-in names. Plain Java (tools/VoiceModelsRegression).
 */
public final class VoiceModels {
    private VoiceModels() {}

    /** A group of the menu: its name, and whether it is an API key's (paid or free) or a subscription's sign-in. */
    public enum Group {
        GEMINI("Gemini · 무료 API 키", true), GPT_KEY("GPT · 유료 API 키", true), GPT_SIGNIN("GPT · ChatGPT 구독", false), GROK("Grok · 구독", false);
        public final String label; public final boolean api;
        Group(String label, boolean api) { this.label = label; this.api = api; }
    }
    /** One model to pick: its group, the id the socket takes, and how the menu names it. */
    public record Pick(Group group, String id, String name) {
        /** The menu's line for it when chosen: "GPT Realtime 2.1 · 유료 API 키". */
        public String shown() { return name + " · " + (group == Group.GEMINI ? "무료 API 키" : group == Group.GPT_KEY ? "유료 API 키" : "구독"); }
    }
    /** GPT-Live, the ChatGPT apps' newest voices: on the Codex sign-in only (its own protocol, RealtimeVoice.LIVE_MODEL). */
    public static final String GPT_LIVE = RealtimeVoice.LIVE_MODEL;

    /** Every Live model the Gemini key offers, as the voice page has them ({id, name}). */
    public static List<Pick> gemini(String[][] live) {
        List<Pick> out = new ArrayList<>();
        for (String[] m : live == null ? new String[0][] : live) if (m != null && m.length >= 2 && !m[0].isBlank()) out.add(new Pick(Group.GEMINI, m[0], m[1]));
        return out;
    }
    /** The realtime models an OpenAI API key's list offered (GPT-Live is not on a key), else the built-in ones. */
    public static List<Pick> gptKey(JSONArray listed) { return realtime(Group.GPT_KEY, listed); }
    /** On the ChatGPT sign-in: GPT-Live first, then the realtime models its list offered, else the built-in ones. */
    public static List<Pick> gptSignIn(JSONArray listed) {
        List<Pick> out = new ArrayList<>();
        out.add(new Pick(Group.GPT_SIGNIN, GPT_LIVE, "GPT-Live · 최신 목소리"));
        out.addAll(realtime(Group.GPT_SIGNIN, listed));
        return out;
    }
    private static List<Pick> realtime(Group group, JSONArray listed) {
        List<Pick> out = new ArrayList<>();
        for (int i = 0; listed != null && i < listed.length(); i++) {
            JSONObject m = listed.optJSONObject(i); if (m == null) continue;
            String id = m.optString("id");
            if (!OpenAiVoice.talkModel(id) || out.stream().anyMatch(p -> p.id().equals(id))) continue;
            String name = m.optString("name", "");
            out.add(new Pick(group, id, name.isBlank() || name.equals(id) ? OpenAiVoice.realtimeName(id) : name));
        }
        // The built-in ones stay among them: a list that did not show them (an older read, a plan that hides them) leaves them usable.
        for (String[] m : OpenAiVoice.REALTIME_MODELS) if (out.stream().noneMatch(p -> p.id().equals(m[0]))) out.add(new Pick(group, m[0], m[1]));
        return out;
    }
    /** xAI's voice models the Grok sign-in's list offered, else grok-voice-latest. */
    public static List<Pick> grok(JSONArray listed) {
        List<Pick> out = new ArrayList<>();
        for (int i = 0; listed != null && i < listed.length(); i++) {
            JSONObject m = listed.optJSONObject(i); if (m == null) continue;
            String id = m.optString("id");
            if (id.isBlank() || out.stream().anyMatch(p -> p.id().equals(id))) continue;
            out.add(new Pick(Group.GROK, id, m.optString("name", id)));
        }
        if (out.stream().noneMatch(p -> p.id().equals(RealtimeVoice.Kind.GROK.model))) out.add(0, new Pick(Group.GROK, RealtimeVoice.Kind.GROK.model, "Grok Voice"));
        return out;
    }

    /**
     * Which pick is in use: engine is the assistant's (gemini, GPT, GROK); on GPT the link (API key or the sign-in), whether its
     * voice is one of GPT-Live's and its realtime model; on Gemini the Live model; on Grok its voice model.
     */
    public static Pick current(List<Pick> all, String engine, boolean gptOnApi, boolean gptLiveVoice, String gptRealtime, String liveModel, String grokModel) {
        Group group; String id;
        if ("GPT".equals(engine)) { group = gptOnApi ? Group.GPT_KEY : Group.GPT_SIGNIN; id = !gptOnApi && gptLiveVoice ? GPT_LIVE : gptRealtime; }
        else if ("GROK".equals(engine)) { group = Group.GROK; id = grokModel; }
        else { group = Group.GEMINI; id = liveModel; }
        for (Pick p : all) if (p.group() == group && p.id().equals(id)) return p;
        String name = group == Group.GEMINI ? id : group == Group.GROK ? "Grok Voice" : GPT_LIVE.equals(id) ? "GPT-Live · 최신 목소리" : OpenAiVoice.realtimeName(id);
        return new Pick(group, id == null ? "" : id, name);
    }

    /**
     * What picking a model changes: the engine, and on GPT its link, its realtime model and (when the kind of voice changes) the
     * voice: GPT-Live speaks only in its own voices and the realtime models only in theirs, so a voice of the other kind is
     * swapped for that kind's first. Values are the settings' ("" leaves it).
     */
    public record Change(String engine, String link, String realtimeModel, String liveModel, String grokModel, String gptVoice) {}
    public static Change change(Pick pick, String gptVoiceNow) {
        boolean liveVoice = RealtimeVoice.live(gptVoiceNow);
        return switch (pick.group()) {
            case GEMINI -> new Change("gemini", "", "", pick.id(), "", "");
            case GROK -> new Change("GROK", "", "", "", pick.id(), "");
            case GPT_KEY -> new Change("GPT", OpenAiVoice.LINK_API, pick.id(), "", "", liveVoice ? RealtimeVoice.Kind.GPT.voice : "");
            case GPT_SIGNIN -> GPT_LIVE.equals(pick.id())
                ? new Change("GPT", OpenAiVoice.LINK_CODEX, "", "", "", liveVoice ? "" : RealtimeVoice.LIVE_VOICES[0][0])
                : new Change("GPT", OpenAiVoice.LINK_CODEX, pick.id(), "", "", liveVoice ? RealtimeVoice.Kind.GPT.voice : "");
        };
    }
}
