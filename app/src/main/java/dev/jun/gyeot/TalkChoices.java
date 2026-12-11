package dev.jun.gyeot;

import android.content.Context;
import android.content.Intent;
import dev.jun.gyeot.core.GeminiProtocol;
import dev.jun.gyeot.core.RealtimeVoice;
import dev.jun.gyeot.core.SpokenModels;
import dev.jun.gyeot.core.TalkSpoken;
import dev.jun.gyeot.core.WorkBook;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * The voice talk's quick choices in one place (준: "음성대화에서 바로바로 설정가능한것 음성모델, 그 음성의 목소리, 디시전 모델 /
 * 홈화면의 대화 버블에서 이런게 설정 가능해야돼 / 내가 음성지시를 내려도 모댈 변경을 해줘야하고"): its voice model (a Gemini Live
 * model and its thinking level, GPT 음성, Grok 음성), the voice it speaks with, and 폰 조작 디시전 (Decisions). The small voice
 * button's menu (TalkQuickActivity), words said in the talk (core/TalkSpoken, AssistantService.commitHeard) and 설정 → 음성 대화 ·
 * 조작 change the same settings. A model or voice change reaches a live call at once (applyNow: AssistantService's APPLY, a new
 * connection with the recent words, the new voice saying one short line); the decision counts from the next phone task.
 */
final class TalkChoices {
    private TalkChoices() {}

    /** The Gemini voices' names in the menus (GeminiProtocol.VOICES, in order). */
    static final String[] VOICE_LABELS = {"기본 (모델 선택)", "Aoede · 산뜻한 여성", "Leda · 젊고 밝은 여성", "Zephyr · 밝은 여성", "Kore · 단단한 여성", "Sulafat · 따뜻한 여성", "Achernar · 부드러운 여성", "Vindemiatrix · 다정한 여성", "Despina · 매끄러운 여성", "Callirrhoe · 느긋한 여성", "Autonoe · 밝은 여성", "Erinome · 맑은 여성", "Laomedeia · 경쾌한 여성", "Gacrux · 성숙한 여성", "Pulcherrima · 당찬 여성", "Puck · 경쾌한 남성", "Charon · 또렷한 남성", "Fenrir · 들뜬 남성", "Orus · 단단한 남성", "Enceladus · 숨결 섞인 남성", "Iapetus · 맑은 남성", "Umbriel · 느긋한 남성", "Algieba · 매끄러운 남성", "Algenib · 걸걸한 남성", "Rasalgethi · 또렷한 남성", "Alnilam · 단단한 남성", "Schedar · 차분한 남성", "Achird · 친근한 남성", "Zubenelgenubi · 편한 남성", "Sadachbia · 활기찬 남성", "Sadaltager · 박식한 남성"};
    /** The offers' ids for the realtime voices (their tokens let "지피티 라이브", "GPT 실시간" find GPT 음성). */
    static final String GPT_OFFER = "gpt-live-realtime-voice", GROK_OFFER = "grok-realtime-voice";

    /** The talk's models as spoken names read them: the Live models (with their thinking levels), then GPT 음성 and Grok 음성. */
    static List<SpokenModels.Offer> models(AppStore store) {
        List<SpokenModels.Offer> out = new ArrayList<>();
        for (String[] m : GeminiProtocol.LIVE_MODELS) out.add(new SpokenModels.Offer(WorkBook.GEMINI, m[0], m[1], depths(m[0])));
        out.add(new SpokenModels.Offer(WorkBook.CHATGPT, GPT_OFFER, AppStore.realtimeLabel(RealtimeVoice.Kind.GPT), List.of()));
        out.add(new SpokenModels.Offer(WorkBook.GROK, GROK_OFFER, AppStore.realtimeLabel(RealtimeVoice.Kind.GROK), List.of()));
        return out;
    }
    /** A Live model's thinking levels as SpokenModels reads them: {value in lower case, its name}. */
    static List<String[]> depths(String model) {
        List<String[]> out = new ArrayList<>();
        for (String level : GeminiProtocol.thinkingLevels(model)) out.add(new String[]{level.toLowerCase(Locale.ROOT), depthName(level)});
        return out;
    }
    static String depthName(String level) {
        return switch (level.toUpperCase(Locale.ROOT)) { case GeminiProtocol.MINIMAL -> "최소"; case "LOW" -> "낮음"; case "HIGH" -> "높음"; default -> "보통"; };
    }
    /** The offer in use. */
    static SpokenModels.Offer current(AppStore store) {
        RealtimeVoice.Kind kind = store.assistantRealtime();
        for (SpokenModels.Offer o : models(store)) {
            if (kind == RealtimeVoice.Kind.GPT ? GPT_OFFER.equals(o.id()) : kind == RealtimeVoice.Kind.GROK ? GROK_OFFER.equals(o.id()) : o.id().equals(store.liveModel())) return o;
        }
        return null;
    }
    /** The model as a menu's row shows it: "Gemini 4 Live · 보통", "GPT 음성". */
    static String modelLabel(AppStore store) {
        RealtimeVoice.Kind kind = store.assistantRealtime();
        if (kind != null) return VoiceModelMenu.current(store).name();
        String model = store.liveModel(), name = AppStore.modelLabel(model);
        return GeminiProtocol.thinks(model) ? name + " · " + depthName(GeminiProtocol.thinkingLevel(store.liveThinkingLevel(), model)) : name;
    }
    /**
     * Uses a model (and its level, when one was said): "" done, or why not (GPT·Grok without their sign-in or key: the choice
     * is not changed, so a call is not cut for a voice that cannot open).
     */
    static String pickModel(AppStore store, SpokenModels.Offer offer, String effort) {
        if (offer == null) return "그 모델이 없어요";
        RealtimeVoice.Kind kind = GPT_OFFER.equals(offer.id()) ? RealtimeVoice.Kind.GPT : GROK_OFFER.equals(offer.id()) ? RealtimeVoice.Kind.GROK : null;
        if (kind != null && !VoiceCredentials.usable(store, kind)) return VoiceCredentials.assistantMissing(store, kind);
        android.content.SharedPreferences.Editor edit = store.settings.edit().putString(AppStore.ASSISTANT_ENGINE, kind == null ? AppStore.GEMINI_ENGINE : kind.name());
        if (kind == null) {
            edit.putString("liveModel", offer.id());
            if (effort != null && !effort.isBlank()) edit.putString("liveThinkingLevel", effort.toUpperCase(Locale.ROOT));
        }
        edit.apply(); store.changed();
        return "";
    }
    /** The Live model's thinking level alone. */
    static void pickDepth(AppStore store, String effort) {
        if (effort == null || effort.isBlank()) return;
        store.settings.edit().putString("liveThinkingLevel", effort.toUpperCase(Locale.ROOT)).apply(); store.changed();
    }

    /** The voices of the engine in use, as the settings page offers them (GPT on an API key: no GPT-Live voices). */
    static List<TalkSpoken.Voice> voices(AppStore store) {
        List<TalkSpoken.Voice> out = new ArrayList<>();
        RealtimeVoice.Kind kind = store.assistantRealtime();
        if (kind == null) { for (int i = 0; i < GeminiProtocol.VOICES.length; i++) out.add(new TalkSpoken.Voice(GeminiProtocol.VOICES[i], VOICE_LABELS[i])); return out; }
        boolean onApi = kind == RealtimeVoice.Kind.GPT && store.gptVoiceOnApi();
        for (String[] v : RealtimeVoice.voiceChoices(kind)) if (!onApi || !RealtimeVoice.live(v[0])) out.add(new TalkSpoken.Voice(v[0], v[1]));
        return out;
    }
    static String voiceNow(AppStore store) { RealtimeVoice.Kind kind = store.assistantRealtime(); return kind == null ? store.voice() : store.pickedVoice(kind); }
    /** The voice as a menu's row shows it: "Kore", "한울", "기본". */
    static String voiceLabel(AppStore store) {
        String now = voiceNow(store);
        for (TalkSpoken.Voice v : voices(store)) if (v.id().equals(now)) { String l = v.label().split(" · ", 2)[0]; return l.startsWith("기본") ? "기본" : l; }
        return now.isBlank() ? "기본" : now;
    }
    static void pickVoice(AppStore store, String id) {
        RealtimeVoice.Kind kind = store.assistantRealtime();
        if (kind == null) { store.settings.edit().putString("voice", id).apply(); store.forgetVoiceRefusals(id); }
        else store.settings.edit().putString(AppStore.ASSISTANT_VOICE + kind.name(), id).apply();
        store.changed();
    }

    /** A live voice talk behind the settings now: reconnected with them at once (the recent words go along). */
    static void applyNow(Context context, AppStore store) {
        if (!store.voiceActive || !GeminiProtocol.ASSISTANT.equals(store.voiceMode) || !store.settingsBehind()) return;
        try { context.startService(new Intent(context, AssistantService.class).setAction(AssistantService.APPLY)); } catch (RuntimeException e) { store.error(e.getMessage()); }
    }
}
