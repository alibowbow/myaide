package dev.jun.gyeot;

import android.content.Context;
import android.content.res.ColorStateList;
import android.graphics.PixelFormat;
import android.graphics.Rect;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.InsetDrawable;
import android.text.TextUtils;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.View;
import android.view.WindowManager;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;
import dev.jun.gyeot.core.EdgeSpot;
import java.util.List;

/**
 * 음성조작 모드's model, as a button of its own (준: "버튼 만들어"; "바는 당기는 용도 외엔 사용x": a long press on the handle
 * failed dozens of times, the finger sliding inward read as a pull; "알림같은 비효율적인 방법 쓰지마"). A small pill with the
 * model's short name and ⌄, shown while the mode runs: under the edge handle in the bubble's column (above it when there is no
 * room below), never on the handle and never where the bubble is, so it does not move when the bubble's line changes. Drawn 30dp
 * tall inside a touch window 44dp tall that takes touches only on itself; a tap (a finger that moves a little is still a tap)
 * opens the one model menu there (VoiceControlModelActivity → VoiceControlUi.popover: ModelPopover on
 * ScopedModels.voiceControl). The accessibility service's overlay as the bubble is. Main thread.
 */
final class VoiceControlModelButton implements AutoCloseable {
    /** The touch window's height, the pill drawn in it, the gap to the handle, and the name's widest (dp). */
    static final int TOUCH_DP = 44, PILL_DP = 30, GAP_DP = 2, LABEL_MAX_DP = 120;
    static final float LABEL_SP = 13f;
    private final WindowManager manager;
    private final WindowManager.LayoutParams params;
    private final LinearLayout pill;
    private final TextView name;
    private final float density;
    private final Context context;
    private boolean attached;

    /** type: TYPE_ACCESSIBILITY_OVERLAY from the accessibility service, TYPE_APPLICATION_OVERLAY with the overlay permission. */
    VoiceControlModelButton(Context context, int type, Runnable tap) {
        manager = context.getSystemService(WindowManager.class);
        density = context.getResources().getDisplayMetrics().density;
        this.context = context;
        pill = new LinearLayout(context); pill.setOrientation(LinearLayout.HORIZONTAL); pill.setGravity(Gravity.CENTER_VERTICAL);
        pill.setMinimumWidth(dp(64));
        GradientDrawable panel = new GradientDrawable(); panel.setColor(VoiceControlBubble.PANEL); panel.setCornerRadius(dp(PILL_DP / 2f));
        int inset = dp((TOUCH_DP - PILL_DP) / 2f);
        pill.setBackground(new InsetDrawable(panel, 0, inset, 0, inset));
        // After the background: an inset drawable's own padding replaces the view's.
        pill.setPadding(dp(12), 0, dp(9), 0);
        name = new TextView(context); name.setTextSize(LABEL_SP); name.setTextColor(VoiceControlBubble.TEXT); name.setTypeface(Ui.weight(600));
        name.setSingleLine(true); name.setEllipsize(TextUtils.TruncateAt.END); name.setMaxWidth(dp(LABEL_MAX_DP));
        pill.addView(name, new LinearLayout.LayoutParams(-2, -2));
        ImageView more = new ImageView(context); more.setImageResource(R.drawable.ic_chevron_down); more.setImageTintList(ColorStateList.valueOf(VoiceControlBubble.QUIET));
        LinearLayout.LayoutParams mp = new LinearLayout.LayoutParams(dp(14), dp(14)); mp.setMarginStart(dp(3)); pill.addView(more, mp);
        pill.setClickable(true);
        pill.setOnClickListener(v -> tap.run());
        // Only a dim while pressed; the click is View's own (a finger moving inside the pill is still a tap).
        pill.setOnTouchListener((v, e) -> {
            int a = e.getActionMasked();
            if (a == MotionEvent.ACTION_DOWN) v.setAlpha(0.7f); else if (a == MotionEvent.ACTION_UP || a == MotionEvent.ACTION_CANCEL) v.setAlpha(1f);
            return false;
        });
        // Gesture navigation would otherwise take a touch near the edge for "back".
        pill.addOnLayoutChangeListener((v, l, t, r, b, ol, ot, or, ob) -> v.setSystemGestureExclusionRects(List.of(new Rect(0, 0, r - l, b - t))));
        // An explicit size: the window is exactly the pill's width and the 44dp touch height, taking touches only there.
        params = new WindowManager.LayoutParams(dp(64), dp(TOUCH_DP), type,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE | WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL | WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN, PixelFormat.TRANSLUCENT);
        label("");
    }
    private int dp(float v) { return Math.round(v * density); }
    View view() { return pill; }
    TextView name() { return name; }
    WindowManager.LayoutParams params() { return params; }

    /** The model's short name ("AI 고르기" with none). */
    void label(String model) {
        String shown = model == null || model.isBlank() ? "AI 고르기" : model.strip();
        name.setText(shown);
        pill.setContentDescription("음성조작 모델 바꾸기, 지금 " + shown);
        pill.measure(View.MeasureSpec.UNSPECIFIED, View.MeasureSpec.makeMeasureSpec(dp(TOUCH_DP), View.MeasureSpec.EXACTLY));
        params.width = Math.max(dp(64), pill.getMeasuredWidth()); params.height = dp(TOUCH_DP);
        if (attached) try { manager.updateViewLayout(pill, params); } catch (RuntimeException ignored) {}
    }
    /**
     * Beside the handle (EdgeButton.spot: its side, top and size): in the bubble's column (inset past the handle's strip), under
     * the handle's bottom, or above its top when there is no room below (core/EdgeSpot.companionTop).
     */
    void beside(boolean right, int handleY, int handleWidth, int handleHeight) {
        params.gravity = Gravity.TOP | (right ? Gravity.END : Gravity.START);
        params.x = handleWidth + dp(4);
        int screenHeight;
        try { screenHeight = manager.getCurrentWindowMetrics().getBounds().height(); } catch (RuntimeException unknown) { screenHeight = context.getResources().getDisplayMetrics().heightPixels; }
        params.y = EdgeSpot.companionTop(handleY, handleHeight, dp(TOUCH_DP), screenHeight, dp(24), dp(24), dp(GAP_DP));
        if (attached) try { manager.updateViewLayout(pill, params); } catch (RuntimeException ignored) {}
    }
    /** Where the pill's window is on the screen now (the model menu's anchor), from where it was placed. */
    Rect onScreen(int screenWidth) {
        boolean right = (params.gravity & Gravity.END) == Gravity.END;
        int left = right ? screenWidth - params.x - params.width : params.x;
        return new Rect(left, params.y, left + params.width, params.y + params.height);
    }
    boolean show() {
        if (attached) return true;
        try { manager.addView(pill, params); attached = true; } catch (RuntimeException refused) { attached = false; }
        return attached;
    }
    void hide() {
        if (attached) try { manager.removeView(pill); } catch (RuntimeException ignored) {}
        attached = false; pill.setAlpha(1f);
    }
    boolean shown() { return attached; }
    @Override public void close() { hide(); }
}
