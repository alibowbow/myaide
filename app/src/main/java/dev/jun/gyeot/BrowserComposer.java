package dev.jun.gyeot;

import android.app.Activity;
import android.text.InputType;
import android.view.Gravity;
import android.view.View;
import android.widget.EditText;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;
import dev.jun.gyeot.core.WorkBook;
import org.json.JSONArray;
import org.json.JSONObject;
import static dev.jun.gyeot.Ui.*;

/**
 * The AI 브라우저's composer as every chat has it: the field and the round send button, and right under it the model line
 * (ModelLine: the model in bold, its thinking level quiet, ⌄) whose tap opens the one model menu (ModelPopover) on the
 * browser's own choice (ScopedModels.browser, BrowserModels). 준: "Ai브라우저에 안티그래비티 모델 선택이 안돼 그리고 모델 선택
 * ui가 너무 불편해 다른 대화창이랑 똑같이 수정": the line opened a sheet of the browser's own (BrowserModelUi) with six AI pills
 * (no Antigravity, no Groq), 세부 모델 | 생각 깊이 chips, a search box and an apply button, where a choice took three or four
 * taps. Now a model is one tap, 생각 깊이 and 다른 AI open beside it, and 모델 설정 (all of an AI's models, GPT's speed, the
 * browser's two Gemini switches, the connections) drops from the line as the browser's small cards do. Built apart from
 * Gecko, so the screen tests draw it.
 */
final class BrowserComposer {
    final LinearLayout box;
    final EditText request;
    final ImageView send;
    final TextView modelLine;
    final LinearLayout modelRow;
    private final Activity activity; private final Ui ui; private final AppStore store; private final BrowserModels models;
    private final Runnable changed, connect;
    /** What 모델 설정 opens with (the browser keeps the cards it shows, to close them with the screen). */
    private java.util.function.Consumer<Ui.Sheet> shown = sheet -> {};

    /**
     * send: the send button's tap; changed: a choice was made (the line and the browser redraw); connect: the app's AI
     * connections (설정 → 연결), for an AI still to be connected.
     */
    BrowserComposer(Activity activity, Ui ui, AppStore store, boolean wide, int limit, Runnable send, Runnable changed, Runnable connect) {
        this.activity = activity; this.ui = ui; this.store = store; this.changed = changed; this.connect = connect; models = new BrowserModels(store);
        box = ui.row(); box.setGravity(Gravity.BOTTOM); box.setPadding(ui.dp(4), ui.dp(4), ui.dp(4), ui.dp(4));
        android.graphics.drawable.GradientDrawable surface = ui.shape(FILL, 18); surface.setStroke(Math.max(1, ui.dp(.6f)), DARK ? 0x24ffffff : 0x14000000); box.setBackground(surface);
        request = ui.input("이 페이지에서 할 일", 2, limit); request.setTextSize(15.5f); request.setMinLines(1); request.setMinimumHeight(0); request.setMinHeight(0); request.setMaxLines(wide ? 6 : 4); request.setBackgroundColor(android.graphics.Color.TRANSPARENT); request.setContentDescription("브라우저 AI에게 지시할 내용");
        request.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_MULTI_LINE | InputType.TYPE_TEXT_FLAG_CAP_SENTENCES); request.setPadding(ui.dp(6), ui.dp(12), ui.dp(6), ui.dp(12)); request.setGravity(Gravity.CENTER_VERTICAL | Gravity.START);
        box.addView(request, new LinearLayout.LayoutParams(0, -2, 1));
        // The round send/voice button as in the other chats: a smaller disc inside the same 48dp target.
        this.send = ui.sendButton("지시 실행", send); box.addView(this.send, new LinearLayout.LayoutParams(ui.dp(48), ui.dp(48)));
        modelLine = ModelLine.make(activity, ui, v -> chooseModel());
        modelRow = ModelLine.row(ui, modelLine);
        showModel();
    }
    /**
     * The field into pane, and right under it the model line across the pane (the line itself at its end): the one place they
     * are put, by the browser and by the screen tests alike, so nothing comes between them.
     */
    void addTo(LinearLayout pane) {
        pane.addView(box);
        pane.addView(modelRow, new LinearLayout.LayoutParams(-1, -2));
    }
    /** Where 모델 설정's card goes once open (the browser keeps it, to close it with the screen). */
    BrowserComposer onShown(java.util.function.Consumer<Ui.Sheet> shown) { this.shown = shown == null ? sheet -> {} : shown; return this; }

    /** The line: the browser's model and level, or "AI 연결·선택" while its AI is not connected. */
    void showModel() { ModelLine.show(modelLine, models.line(), "AI 브라우저"); }

    /**
     * The model menu every chat opens over its model line (ModelPopover): the chosen AI's models (Antigravity's all of them),
     * 생각 깊이 and 다른 AI beside it, 모델 설정; what the browser cannot do with an AI said under its name (BrowserModels.note).
     * With no AI connected at all, the connections open instead.
     */
    void chooseModel() {
        ScopedModels selection; try { selection = models.scope(); } catch (Exception e) { store.error(e.getMessage()); return; }
        boolean any = false; for (String engine : dev.jun.gyeot.core.TeamPlan.ENGINES) any |= store.ready(engine);
        if (!any) { connect.run(); return; }
        try { if (store.openai.connected()) store.openai.refreshModelsIfDue(); store.antigravity.refreshModelsIfDue(); } catch (RuntimeException ignored) {}
        new ModelPopover(activity, ui, store, selection, models.catalog(), engine -> {
            // An AI still to be connected opens the connections, as in 메인 대화; it is not chosen meanwhile.
            if (!store.ready(engine)) { connect.run(); return; }
            try { selection.chooseEngine(engine); } catch (Exception failed) { store.error(failed.getMessage()); return; }
            applied();
        }, this::settings, null, this::applied).show(modelLine);
    }
    private void applied() { showModel(); changed.run(); }

    /**
     * 모델 설정, dropping from the model line as the browser's small cards do: every model of the chosen AI (a pick keeps it and
     * closes the card), GPT's speed, what the browser cannot do with this AI, the browser's two Gemini switches (Decision for
     * routine steps, YouTube transcripts from Gemini's site) and the connections.
     */
    Ui.Sheet settings() {
        ScopedModels selection; try { selection = models.scope(); } catch (Exception e) { store.error(e.getMessage()); return null; }
        String engine = selection.engine(), current = selection.model(engine);
        Ui.Menu menu = ui.menu("모델 설정", "AI 브라우저에만 · 다음 지시부터");
        JSONArray list = models.models(engine);
        for (int i = 0; i < list.length(); i++) {
            JSONObject item = list.optJSONObject(i); if (item == null || item.optString("id").isBlank()) continue;
            String id = item.optString("id");
            menu.choice(models.label(engine, id), id.equals(current), () -> {
                if (id.equals(selection.model(engine))) return;
                try { selection.model(engine, id); } catch (Exception e) { store.error(e.getMessage()); return; }
                applied();
            });
        }
        LinearLayout body = menu.sheet.body;
        TextView who = ui.footer(WorkBook.author(engine) + (store.ready(engine) ? "" : " · 연결 필요")
            + (BrowserModels.note(engine).isEmpty() ? "" : " · " + BrowserModels.note(engine)));
        body.addView(who, 0);
        if (WorkBook.CHATGPT.equals(engine) && !current.isBlank()) GptSpeedUi.add(activity, ui, body, store.openai, current, selection.speed(current), value -> {
            try { selection.speed(current, value); } catch (Exception e) { store.error(e.getMessage()); return; }
            applied();
        });
        LinearLayout switches = ui.group();
        // Gemini Decision picks routine steps before the chosen AI (off by default); Live deciding by itself has no use for it.
        if (!BrowserModels.LIVE.equals(BrowserModels.brain(store))) {
            boolean hasKey = store.secrets.has(SecretStore.GEMINI);
            ui.addRow(switches, toggle("Gemini 디시전 (실험)", "누르기·스크롤을 0.2초에 · Gemini 키 요금", hasKey && store.settings.getBoolean("browserDecisions", false), on -> {
                if (on && !store.secrets.has(SecretStore.GEMINI)) {
                    android.widget.Toast.makeText(activity, "Gemini 디시전은 Gemini API 키로 써요. 설정 → Gemini에서 키를 먼저 넣어 주세요.", android.widget.Toast.LENGTH_LONG).show();
                    return false;
                }
                store.settings.edit().putBoolean("browserDecisions", on).apply(); return true;
            }), false);
        }
        // A YouTube transcript the app could not read itself is asked of Gemini's own site, in a tab in the background.
        ui.addRow(switches, toggle("유튜브 대본은 Gemini에서", "자막을 못 읽은 영상만 Gemini 사이트로", store.youtubeGeminiWeb(), on -> {
            store.settings.edit().putBoolean("youtubeGeminiWeb", on).apply(); return true;
        }), false);
        ui.addRow(switches, ui.listRow(0, MUTED, "AI 연결 설정", null, ui.chevron(), () -> { menu.sheet.dismiss(); connect.run(); }), false);
        LinearLayout.LayoutParams at = new LinearLayout.LayoutParams(-1, -2); at.topMargin = ui.dp(6); body.addView(switches, at);
        Ui.Sheet sheet = menu.show(modelLine); shown.accept(sheet);
        return sheet;
    }
    /** A switch row; save answers whether the change was kept (else the switch goes back). */
    private View toggle(String title, String subtitle, boolean checked, java.util.function.Predicate<Boolean> save) {
        android.widget.Switch[] toggle = {null};
        toggle[0] = ui.toggle("", checked, on -> { if (!save.test(on)) toggle[0].setChecked(!on); });
        toggle[0].setPadding(0, 0, 0, 0); toggle[0].setContentDescription(title);
        LinearLayout row = ui.listRow(0, MUTED, title, subtitle, toggle[0], toggle[0]::toggle);
        // One line each, its title and the words under it alike, as a menu's rows are (cut with … when the words are long): on a
        // 411dp phone the line under 유튜브 대본은 Gemini에서 left "에" alone on a third.
        for (TextView line : new TextView[]{((Ui.ListRow) row).parts.title(), ((Ui.ListRow) row).parts.subtitle()}) {
            if (line == null) continue;
            line.setSingleLine(true); line.setEllipsize(android.text.TextUtils.TruncateAt.END);
        }
        return row;
    }
}
