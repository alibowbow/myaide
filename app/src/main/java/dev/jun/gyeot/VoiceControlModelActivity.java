package dev.jun.gyeot;

import android.app.Activity;
import android.graphics.Color;
import android.graphics.drawable.ColorDrawable;
import android.os.Bundle;
import android.view.View;
import android.widget.FrameLayout;

/**
 * 음성조작 모드's model menu, from the mode's own model button (VoiceControlModelButton; 준: "버튼 만들어") or by saying "모델 변경
 * 메뉴 띄워줘": a see-through window over whatever app is in front with the one model menu (VoiceControlUi.popover: ModelLine's
 * ModelPopover on ScopedModels.voiceControl) at the button (AT: its place on the screen), above or below it. A choice is used
 * from the next utterance, the bubble says so, and the window closes with the menu. Never opened by the edge handle (it is only
 * pulled) nor from the notification.
 */
public final class VoiceControlModelActivity extends Activity {
    /** The button's place on the screen: {left, top, width, height} (px). */
    static final String AT = "at";
    /** The menu's window while it is open (the button's second tap closes it). */
    static volatile VoiceControlModelActivity open;
    private ModelPopover menu;

    @Override protected void onCreate(Bundle state) {
        super.onCreate(state);
        getWindow().setBackgroundDrawable(new ColorDrawable(Color.TRANSPARENT));
        AppStore store = ((GyeotApp) getApplication()).store();
        FrameLayout root = new FrameLayout(this);
        root.setOnClickListener(v -> finish());
        // An anchor where the button is: the menu opens above or below it (as ModelPopover places itself).
        float d = getResources().getDisplayMetrics().density;
        int[] at = getIntent().getIntArrayExtra(AT);
        if (at == null || at.length < 4) at = new int[]{getResources().getDisplayMetrics().widthPixels - Math.round(100 * d), getResources().getDisplayMetrics().heightPixels / 2, Math.round(68 * d), Math.round(44 * d)};
        int[] spot = at;
        View anchor = new View(this);
        root.addView(anchor, new FrameLayout.LayoutParams(Math.max(1, spot[2]), Math.max(1, spot[3])));
        setContentView(root);
        if (!store.voiceControlActive) { finish(); return; }
        open = this; VoiceControlService.menuOpen(true);
        root.post(() -> {
            if (isFinishing()) return;
            // Where the window's content begins on the screen (under the status bar or not), so the anchor is exactly on the button.
            int[] origin = new int[2]; root.getLocationOnScreen(origin);
            anchor.setTranslationX(spot[0] - origin[0]); anchor.setTranslationY(spot[1] - origin[1]);
            ScopedModels selection;
            try { selection = ScopedModels.voiceControl(store); } catch (Exception e) { store.error(e.getMessage()); finish(); return; }
            Ui ui = new Ui(this);
            menu = VoiceControlUi.popover(this, ui, store, selection, () -> {
                startActivity(new android.content.Intent(this, MainActivity.class).putExtra(MainActivity.SETTINGS_PAGE, "control").addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK));
                finish();
            }, null);
            menu.onDismiss(() -> { closed(); finish(); });
            menu.show(anchor);
        });
    }
    private void closed() { if (open == this) { open = null; VoiceControlService.menuOpen(false); } }
    /** Closed from the mode itself (a question that must be seen, the lock screen, the mode's end): gone at once for the next tap. */
    static void closeNow() { VoiceControlModelActivity a = open; if (a != null) { open = null; a.finish(); } }
    ModelPopover menu() { return menu; }
    @Override protected void onDestroy() { if (menu != null) menu.dismiss(); closed(); super.onDestroy(); }
}
