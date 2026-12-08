package dev.jun.gyeot;

import android.app.Activity;
import android.content.Intent;
import android.graphics.Color;
import android.graphics.drawable.ColorDrawable;
import android.os.Bundle;
import android.view.View;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import dev.jun.gyeot.core.DecisionChoice;
import dev.jun.gyeot.core.GeminiProtocol;
import dev.jun.gyeot.core.RealtimeVoice;
import dev.jun.gyeot.core.SpokenModels;
import dev.jun.gyeot.core.TalkSpoken;

/**
 * The voice talk's quick menu at its small voice button (FloatingButton's '모델 · 목소리 · 디시전'; 준: "음성대화에서 바로바로
 * 설정가능한것 음성모델, 그 음성의 목소리, 디시전 모델 / 홈화면의 대화 버블에서 이런게 설정 가능해야돼"): a see-through window over
 * whatever app is in front, holding one small menu card (Ui.Menu) at the button: 음성 모델 › (the Live models, GPT 음성, Grok
 * 음성), 생각 깊이 › (a Live model that thinks), 목소리 ›, 폰 조작 디시전 ›, and 설정 열기. Each row opens its own small card
 * beside it (Menu.more). The talk catches up when the menu closes (TalkChoices.applyNow: one new connection for everything
 * changed, the new voice saying one short line); the decision counts from the next phone task. As VoiceControlModelActivity.
 */
public final class TalkQuickActivity extends Activity {
    /** The button's place on the screen: {left, top, width, height} (px). */
    static final String AT = "at";
    static volatile TalkQuickActivity open;
    private Ui.Sheet sheet;
    private AppStore store;

    @Override protected void onCreate(Bundle state) {
        super.onCreate(state);
        getWindow().setBackgroundDrawable(new ColorDrawable(Color.TRANSPARENT));
        store = ((GyeotApp) getApplication()).store();
        FrameLayout root = new FrameLayout(this);
        root.setOnClickListener(v -> finish());
        float d = getResources().getDisplayMetrics().density;
        int[] at = getIntent().getIntArrayExtra(AT);
        if (at == null || at.length < 4) at = new int[]{getResources().getDisplayMetrics().widthPixels - Math.round(90 * d), Math.round(220 * d), Math.round(60 * d), Math.round(60 * d)};
        int[] spot = at;
        View anchor = new View(this);
        root.addView(anchor, new FrameLayout.LayoutParams(Math.max(1, spot[2]), Math.max(1, spot[3])));
        setContentView(root);
        open = this;
        root.post(() -> {
            if (isFinishing()) return;
            int[] origin = new int[2]; root.getLocationOnScreen(origin);
            anchor.setTranslationX(spot[0] - origin[0]); anchor.setTranslationY(spot[1] - origin[1]);
            sheet = menu(new Ui(this)).show(anchor);
            sheet.setOnDismissListener(dialog -> finish());
        });
    }

    /** The card: each row opens its own beside it, and shows the value now. */
    private Ui.Menu menu(Ui ui) {
        Ui.Menu menu = ui.menu("음성 대화");
        menu.more("음성 모델", TalkChoices.modelLabel(store), row -> models(ui, row));
        if (store.assistantRealtime() == null && GeminiProtocol.thinks(store.liveModel()))
            menu.more("생각 깊이", TalkChoices.depthName(GeminiProtocol.thinkingLevel(store.liveThinkingLevel(), store.liveModel())), row -> depths(ui, row));
        menu.more("목소리", TalkChoices.voiceLabel(store), row -> voices(ui, row));
        menu.more("폰 조작 디시전", decisionLabel(), row -> decisions(ui, row));
        menu.line();
        menu.item(R.drawable.ic_settings, "설정 열기", () -> {
            try { startActivity(new Intent(this, MainActivity.class).putExtra(MainActivity.SETTINGS_PAGE, "voice").addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_SINGLE_TOP)); } catch (RuntimeException ignored) {}
        });
        return menu;
    }
    private String decisionLabel() {
        return DecisionChoice.shown(Decisions.chosen(store), Decisions.resolve(store, store.assistantRealtime()));
    }
    /** The models: Gemini Live's, then GPT 음성 and Grok 음성 (with what they need when they cannot open). */
    private void models(Ui ui, LinearLayout row) {
        Ui.Menu card = ui.menu("음성 모델");
        SpokenModels.Offer now = TalkChoices.current(store);
        for (SpokenModels.Offer o : TalkChoices.models(store)) {
            RealtimeVoice.Kind kind = TalkChoices.GPT_OFFER.equals(o.id()) ? RealtimeVoice.Kind.GPT : TalkChoices.GROK_OFFER.equals(o.id()) ? RealtimeVoice.Kind.GROK : null;
            String label = o.label() + (kind != null && !VoiceCredentials.usable(store, kind) ? " · 로그인 필요" : "");
            card.choice(label, now != null && now.id().equals(o.id()), () -> {
                String failed = TalkChoices.pickModel(store, o, "");
                if (!failed.isEmpty()) { store.error(failed); return; }
                Ui.Menu.value(row, null, TalkChoices.modelLabel(store));
                refresh();
            });
        }
        card.show(row);
    }
    private void depths(Ui ui, LinearLayout row) {
        Ui.Menu card = ui.menu("생각 깊이");
        String model = store.liveModel(), now = GeminiProtocol.thinkingLevel(store.liveThinkingLevel(), model);
        for (String level : GeminiProtocol.thinkingLevels(model)) card.choice(TalkChoices.depthName(level), level.equals(now), () -> {
            TalkChoices.pickDepth(store, level);
            Ui.Menu.value(row, null, TalkChoices.depthName(level));
        });
        card.show(row);
    }
    private void voices(Ui ui, LinearLayout row) {
        Ui.Menu card = ui.menu("목소리", "말투는 목소리마다 따로예요 · 설정에서 바꿔요");
        String now = TalkChoices.voiceNow(store);
        for (TalkSpoken.Voice v : TalkChoices.voices(store)) card.choice(v.label(), v.id().equals(now), () -> {
            TalkChoices.pickVoice(store, v.id());
            Ui.Menu.value(row, null, TalkChoices.voiceLabel(store));
        });
        card.show(row);
    }
    private void decisions(Ui ui, LinearLayout row) {
        Ui.Menu card = ui.menu("폰 조작 디시전", "음성 대화·퍼레·음성조작의 폰 작업이 같이 써요");
        String chosen = Decisions.chosen(store);
        for (String id : DecisionChoice.IDS) card.choice(DecisionChoice.label(id) + " · " + DecisionChoice.about(id), id.equals(chosen), () -> {
            Decisions.choose(store, id);
            if (DecisionChoice.GPT.equals(id) && !GptDecisions.usable(store)) store.error("GPT 디시전은 OpenAI API 키로 써요 · 설정 → OpenAI API에서 넣어 주세요");
            Ui.Menu.value(row, null, decisionLabel());
        });
        card.show(row);
    }
    /** After a model change the rows that hang on it (생각 깊이, 목소리) are another engine's: the card is drawn again in place. */
    private void refresh() {
        Ui.Sheet old = sheet; if (old == null) return;
        View anchor = old.anchor;
        old.setOnDismissListener(null); old.dismiss();
        sheet = menu(new Ui(this)).show(anchor);
        sheet.setOnDismissListener(dialog -> finish());
    }
    @Override public void finish() {
        // The talk catches up once, with everything changed here (model, level, voice).
        if (store != null) TalkChoices.applyNow(this, store);
        super.finish();
    }
    @Override protected void onDestroy() {
        if (open == this) open = null;
        Ui.Sheet s = sheet; sheet = null;
        if (s != null) { s.setOnDismissListener(null); s.dismiss(); }
        super.onDestroy();
    }
}
