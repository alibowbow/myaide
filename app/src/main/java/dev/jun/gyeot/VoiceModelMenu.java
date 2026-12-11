package dev.jun.gyeot;

import android.app.Activity;
import android.widget.LinearLayout;
import dev.jun.gyeot.core.GeminiProtocol;
import dev.jun.gyeot.core.OpenAiVoice;
import dev.jun.gyeot.core.RealtimeVoice;
import dev.jun.gyeot.core.VoiceModels;
import java.util.ArrayList;
import java.util.List;

/**
 * 음성 대화's model menu, one for 설정 → 음성 대화 · 조작 and the talk's own card (TalkQuickActivity): API (Gemini's free key,
 * GPT's paid key) and 구독 (GPT and Grok over their sign-ins), each a card beside it with every model its list offers
 * (core/VoiceModels; 준: "Api / Gemini 무료 api키 음성모델들 / Gpt 유료 api키 음성 모델들 / 구독 / Gpt ouath 음성 / 그록 ouath
 * 음성", "저 모델들이 엄청 많을텐데 다 누락"). A pick sets the engine with its model (and on GPT its link, and a voice of the
 * right kind); one that cannot open yet (no key, no sign-in) changes nothing and says what it needs.
 */
final class VoiceModelMenu {
    private VoiceModelMenu() {}

    /** Every model of every group, as the menu lists them. */
    static List<VoiceModels.Pick> all(AppStore store) {
        List<VoiceModels.Pick> out = new ArrayList<>();
        out.addAll(VoiceModels.gemini(GeminiProtocol.LIVE_MODELS));
        out.addAll(VoiceModels.gptKey(store.openaiApi.voiceModels()));
        out.addAll(VoiceModels.gptSignIn(store.openai.voiceModels()));
        out.addAll(VoiceModels.grok(store.grok.voiceModels()));
        return out;
    }
    static VoiceModels.Pick current(AppStore store) {
        RealtimeVoice.Kind kind = store.assistantRealtime();
        return VoiceModels.current(all(store), store.assistantEngine(), store.gptVoiceOnApi(), RealtimeVoice.live(store.pickedVoice(RealtimeVoice.Kind.GPT)),
            store.gptRealtimeModel(), store.liveModel(), store.grokVoiceModel());
    }
    /** The row's value: "Gemini 4 Live · 무료 API 키". */
    static String label(AppStore store) { return current(store).shown(); }

    /** Whether a group can open now (its key or sign-in), and what it needs when not. */
    static String missing(AppStore store, VoiceModels.Group group) {
        return switch (group) {
            case GEMINI -> store.secrets.hasKey() ? "" : "Gemini API 키가 필요해요 · 설정 → AI 연결 → Gemini";
            case GPT_KEY -> OpenAiVoices.usable(store) ? "" : "OpenAI API 키가 필요해요 · 설정 → AI 연결 → OpenAI API";
            case GPT_SIGNIN -> store.codexImages.connected() || store.secrets.has(SecretStore.OPENAI_VOICE) ? "" : "ChatGPT 구독(Codex) 로그인이 필요해요";
            case GROK -> store.grok.connected() || store.secrets.has(SecretStore.XAI_VOICE) ? "" : "Grok 구독 로그인이 필요해요";
        };
    }

    /** Uses a model: "" done, or what it needs (nothing is changed then, so a talk is not cut for a voice that cannot open). */
    static String pick(AppStore store, VoiceModels.Pick pick) {
        String need = missing(store, pick.group());
        if (!need.isEmpty()) return need;
        VoiceModels.Change c = VoiceModels.change(pick, store.pickedVoice(RealtimeVoice.Kind.GPT));
        android.content.SharedPreferences.Editor edit = store.settings.edit().putString(AppStore.ASSISTANT_ENGINE, c.engine());
        if (!c.link().isEmpty()) edit.putString(AppStore.GPT_VOICE_LINK, c.link());
        if (!c.realtimeModel().isEmpty()) edit.putString(AppStore.GPT_REALTIME_MODEL, c.realtimeModel());
        if (!c.liveModel().isEmpty()) edit.putString("liveModel", c.liveModel());
        if (!c.grokModel().isEmpty()) edit.putString(AppStore.GROK_VOICE_MODEL, c.grokModel());
        if (!c.gptVoice().isEmpty()) edit.putString(AppStore.ASSISTANT_VOICE + RealtimeVoice.Kind.GPT.name(), c.gptVoice());
        edit.apply(); store.changed();
        return "";
    }

    /**
     * Fills a menu with the groups (API: Gemini, GPT; 구독: GPT, Grok), each row opening its models beside it. picked runs after
     * a model was used (the caller redraws, or reconnects a talk). A group's list a day old is read again as the menu opens.
     */
    static void groups(Ui ui, Activity activity, AppStore store, Ui.Menu menu, Runnable picked) {
        try { store.refreshModelListsIfDue(); } catch (RuntimeException ignored) {}
        if (store.openai.connected() && store.openai.voiceModels().length() == 0) try { store.openai.refreshModelsAsync(); } catch (RuntimeException ignored) {}
        if (store.openaiApi.connected() && store.openaiApi.voiceModels().length() == 0) try { store.openaiApi.refreshModelsAsync(); } catch (RuntimeException ignored) {}
        List<VoiceModels.Pick> all = all(store);
        VoiceModels.Pick now = current(store);
        menu.section("API");
        group(ui, activity, store, menu, all, now, VoiceModels.Group.GEMINI, picked);
        group(ui, activity, store, menu, all, now, VoiceModels.Group.GPT_KEY, picked);
        menu.section("구독");
        group(ui, activity, store, menu, all, now, VoiceModels.Group.GPT_SIGNIN, picked);
        group(ui, activity, store, menu, all, now, VoiceModels.Group.GROK, picked);
    }
    private static void group(Ui ui, Activity activity, AppStore store, Ui.Menu menu, List<VoiceModels.Pick> all, VoiceModels.Pick now, VoiceModels.Group group, Runnable picked) {
        List<VoiceModels.Pick> mine = new ArrayList<>();
        for (VoiceModels.Pick p : all) if (p.group() == group) mine.add(p);
        String need = missing(store, group);
        String value = now.group() == group ? now.name() : !need.isEmpty() ? (group.api ? "키 필요" : "로그인 필요") : mine.size() + "개";
        String title = group == VoiceModels.Group.GEMINI ? "Gemini · 무료 키" : group == VoiceModels.Group.GPT_KEY ? "GPT · 유료 키" : group == VoiceModels.Group.GPT_SIGNIN ? "GPT · 로그인" : "Grok · 로그인";
        menu.more(title, value, row -> {
            Ui.Menu card = ui.menu(group.label, need.isEmpty() ? mine.size() + "개 모델" : need);
            for (VoiceModels.Pick p : mine) card.choice(p.name(), now.group() == group && now.id().equals(p.id()), () -> {
                String failed = pick(store, p);
                if (!failed.isEmpty()) { store.error(failed); open(activity, store, group); return; }
                Ui.Menu.value(row, null, p.name());
                if (picked != null) picked.run();
            });
            card.show(row);
        });
    }
    /** What a group needs, opened: the key's page or the sign-in. */
    private static void open(Activity activity, AppStore store, VoiceModels.Group group) {
        try {
            switch (group) {
                case GPT_KEY -> OpenAiApiUi.keySheet(activity, new Ui(activity), store);
                case GPT_SIGNIN -> store.codexImages.signIn();
                case GROK -> store.grok.signIn();
                case GEMINI -> activity.startActivity(new android.content.Intent(activity, MainActivity.class).putExtra(MainActivity.SETTINGS_PAGE, "key"));
            }
        } catch (RuntimeException ignored) { /* the line said what it needs */ }
    }
    /** For the GPT realtime model's name where a line names it. */
    static String realtimeName(String id) { return OpenAiVoice.realtimeName(id); }
}
