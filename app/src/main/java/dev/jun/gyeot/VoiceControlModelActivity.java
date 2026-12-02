package dev.jun.gyeot;

import android.app.Activity;
import android.graphics.Color;
import android.graphics.drawable.ColorDrawable;
import android.os.Bundle;
import android.view.Gravity;
import android.view.View;
import android.widget.FrameLayout;

/**
 * 음성조작 모드's model, from the edge handle itself (준: "음성조작 버튼에 모델변경 할 수 있는 ui가 없어"): a long press on the handle
 * while the mode runs opens this see-through window with the one model menu (VoiceControlUi.popover: ModelLine's ModelPopover on
 * ScopedModels.voiceControl) beside the handle, over whatever app is in front; a choice is used from the next utterance, the
 * bubble says so, and the window closes with the menu. A pull still turns the mode on and off.
 */
public final class VoiceControlModelActivity extends Activity {
    static final String RIGHT = "right", Y = "y", HEIGHT = "height";
    private ModelPopover menu;

    @Override protected void onCreate(Bundle state) {
        super.onCreate(state);
        getWindow().setBackgroundDrawable(new ColorDrawable(Color.TRANSPARENT));
        AppStore store = ((GyeotApp) getApplication()).store();
        FrameLayout root = new FrameLayout(this);
        root.setOnClickListener(v -> finish());
        // An anchor where the handle is: the menu opens beside it (above or below, as ModelPopover places itself).
        View anchor = new View(this);
        boolean right = getIntent().getBooleanExtra(RIGHT, true);
        int y = getIntent().getIntExtra(Y, getResources().getDisplayMetrics().heightPixels / 3), h = getIntent().getIntExtra(HEIGHT, Math.round(76 * getResources().getDisplayMetrics().density));
        FrameLayout.LayoutParams at = new FrameLayout.LayoutParams(Math.round(40 * getResources().getDisplayMetrics().density), h, Gravity.TOP | (right ? Gravity.END : Gravity.START));
        at.topMargin = y;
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
