package dev.jun.gyeot;

import android.app.Activity;
import android.graphics.Color;
import android.graphics.drawable.ColorDrawable;
import android.os.Bundle;
import android.view.Gravity;
import android.view.View;
import android.widget.FrameLayout;

/**
 * 음성조작 모드's model, from the mode's notification ('모델 바꾸기'; 준: "음성조작 버튼에 모델변경 할 수 있는 ui가 없어", then
 * "바는 당기는 용도 외엔 사용x": a long press on the thin edge handle failed dozens of times on the phone): this see-through window
 * opens the one model menu (VoiceControlUi.popover: ModelLine's ModelPopover on ScopedModels.voiceControl) near the top of the
 * screen, over whatever app is in front; a choice is used from the next utterance, the bubble says so, and the window closes with
 * the menu. The edge handle only turns the mode on and off.
 */
public final class VoiceControlModelActivity extends Activity {
    private ModelPopover menu;

    @Override protected void onCreate(Bundle state) {
        super.onCreate(state);
        getWindow().setBackgroundDrawable(new ColorDrawable(Color.TRANSPARENT));
        AppStore store = ((GyeotApp) getApplication()).store();
        FrameLayout root = new FrameLayout(this);
        root.setOnClickListener(v -> finish());
        // An anchor near the top, where the notification was tapped: the menu drops below it.
        View anchor = new View(this);
        float dp = getResources().getDisplayMetrics().density;
        FrameLayout.LayoutParams at = new FrameLayout.LayoutParams(Math.round(40 * dp), Math.round(8 * dp), Gravity.TOP | Gravity.CENTER_HORIZONTAL);
        at.topMargin = Math.round(56 * dp);
        root.addView(anchor, at);
        setContentView(root);
        if (!store.voiceControlActive) { finish(); return; }
        root.post(() -> {
            if (isFinishing()) return;
            ScopedModels selection;
            try { selection = ScopedModels.voiceControl(store); } catch (Exception e) { store.error(e.getMessage()); finish(); return; }
            Ui ui = new Ui(this);
            menu = VoiceControlUi.popover(this, ui, store, selection, () -> {
                startActivity(new android.content.Intent(this, MainActivity.class).putExtra(MainActivity.SETTINGS_PAGE, "control").addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK));
                finish();
            }, null);
            menu.onDismiss(this::finish);
            menu.show(anchor);
        });
    }
    ModelPopover menu() { return menu; }
    @Override protected void onDestroy() { if (menu != null) menu.dismiss(); super.onDestroy(); }
}
