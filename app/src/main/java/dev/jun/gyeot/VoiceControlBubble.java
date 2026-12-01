package dev.jun.gyeot;

import android.content.Context;
import android.graphics.PixelFormat;
import android.graphics.drawable.GradientDrawable;
import android.os.Handler;
import android.os.Looper;
import android.text.TextUtils;
import android.view.Gravity;
import android.view.View;
import android.view.WindowManager;
import android.widget.LinearLayout;
import android.widget.TextView;

/**
 * 음성조작 모드's only answer (준: "답은 간결하게 말풍선만으로만"): a small pill beside the edge handle, drawn as EdgeButton draws
 * its menu (the accessibility service's overlay, the same warm dark), never over the handle and never taking a touch. A dot
 * says it hears (terracotta while sound comes; the words heard are never shown: lyrics, radio and navigation prompts would
 * scroll by the handle while driving); an answer is a short line (two at most, so the close model names and how to fix it
 * are not cut off), the model's name tiny after it, and it stays its full time whatever is heard meanwhile (a question
 * waiting for "응" stays until its answer is due), then fades back to the dot. Ignored speech shows nothing. No sound.
 * Main thread.
 */
final class VoiceControlBubble implements AutoCloseable {
    /** EdgeButton's warm dark menu, its terracotta handle and light text. */
    static final int PANEL = 0xf2262522, TEXT = 0xfff2f0ea, QUIET = 0x99f2f0ea, HEARING = 0xffeb9b7d, IDLE = 0x99c4643f;
    /** How long an answer stays before it fades to the dot. */
    static final long SHOWN_MS = 4500;
    /** The widest the answer's line gets (two lines of it at most). */
    static final int MAX_DP = 240;
    private final Context context;
    private final WindowManager manager;
    private final WindowManager.LayoutParams params;
    private final LinearLayout pill;
    private final View dot;
    private final TextView line, model;
    private final Handler main = new Handler(Looper.getMainLooper());
    private final Runnable fade = this::quiet;
    /** An answer is showing (until its time is up, nothing heard replaces it). */
    private boolean answering;
    private final float density;
    private boolean attached;

    /** type: TYPE_ACCESSIBILITY_OVERLAY from the accessibility service, TYPE_APPLICATION_OVERLAY with the overlay permission. */
    VoiceControlBubble(Context context, int type) {
        this.context = context; manager = context.getSystemService(WindowManager.class);
        density = context.getResources().getDisplayMetrics().density;
        pill = new LinearLayout(context); pill.setOrientation(LinearLayout.HORIZONTAL); pill.setGravity(Gravity.CENTER_VERTICAL);
        pill.setPadding(dp(9), dp(5), dp(9), dp(5));
        GradientDrawable panel = new GradientDrawable(); panel.setColor(PANEL); panel.setCornerRadius(dp(16)); pill.setBackground(panel); pill.setElevation(dp(8));
        dot = new View(context); GradientDrawable round = new GradientDrawable(); round.setShape(GradientDrawable.OVAL); round.setColor(IDLE); dot.setBackground(round);
        pill.addView(dot, new LinearLayout.LayoutParams(dp(8), dp(8)));
        line = new TextView(context); line.setTextSize(13); line.setTextColor(TEXT); line.setTypeface(Ui.weight(600));
        line.setSingleLine(false); line.setMaxLines(2); line.setEllipsize(TextUtils.TruncateAt.END); line.setMaxWidth(dp(MAX_DP)); line.setLineSpacing(0, 1.05f);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-2, -2); lp.setMarginStart(dp(7)); pill.addView(line, lp);
        model = new TextView(context); model.setTextSize(10); model.setTextColor(QUIET); model.setSingleLine(true); model.setEllipsize(TextUtils.TruncateAt.END); model.setMaxWidth(dp(56));
        LinearLayout.LayoutParams mp = new LinearLayout.LayoutParams(-2, -2); mp.setMarginStart(dp(6)); pill.addView(model, mp);
        pill.setContentDescription("음성조작 모드");
        WindowManager.LayoutParams made = new WindowManager.LayoutParams(WindowManager.LayoutParams.WRAP_CONTENT, WindowManager.LayoutParams.WRAP_CONTENT, type,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE | WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE | WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN,
            PixelFormat.TRANSLUCENT);
        params = made;
        quiet();
    }
    private int dp(float v) { return Math.round(v * density); }
    View view() { return pill; }
    TextView line() { return line; }
    WindowManager.LayoutParams params() { return params; }

    /**
     * Beside the handle (EdgeButton.spot: its side, top and size), at its middle; the handle's own window is never covered: the
     * pill starts a little inside the screen past the handle's strip.
     */
    void beside(boolean right, int handleY, int handleWidth, int handleHeight) {
        params.gravity = Gravity.TOP | (right ? Gravity.END : Gravity.START);
        params.x = handleWidth + dp(4);
        spotY = handleY; spotHeight = handleHeight;
        relayout();
    }
    private int spotY = -1, spotHeight;
    /** Its middle on the handle's middle, whatever it holds now. */
    private void center() {
        if (spotY < 0) return;
        pill.measure(View.MeasureSpec.UNSPECIFIED, View.MeasureSpec.UNSPECIFIED);
        params.y = Math.max(0, spotY + (spotHeight - pill.getMeasuredHeight()) / 2);
    }
    /** Shown (added to the screen) or not; false when Android refused the window. */
    boolean show() {
        if (attached) return true;
        try { manager.addView(pill, params); attached = true; } catch (RuntimeException refused) { attached = false; }
        return attached;
    }
    boolean shown() { return attached; }

    /** Hearing: the dot lights, nothing more (an answer showing stays, its time running). */
    void hearing() {
        tint(HEARING);
        if (answering) return;
        main.removeCallbacks(fade);
        line.setText(""); line.setVisibility(View.GONE); model.setVisibility(View.GONE);
        relayout();
        main.postDelayed(fade, SHOWN_MS);
    }
    /** An answer: a short line, the model's name tiny after it ("" none), then back to the dot. */
    void say(String words, String who) { say(words, who, SHOWN_MS); }
    /** shownMs: how long it stays, whatever is heard meanwhile. */
    void say(String words, String who, long shownMs) {
        main.removeCallbacks(fade);
        answering = true;
        tint(HEARING);
        line.setTextColor(TEXT); line.setText(words == null ? "" : words.strip()); line.setVisibility(View.VISIBLE);
        model.setText(who == null ? "" : who); model.setVisibility(who == null || who.isBlank() ? View.GONE : View.VISIBLE);
        pill.setContentDescription(words);
        relayout();
        main.postDelayed(fade, Math.max(SHOWN_MS, shownMs));
    }
    boolean answering() { return answering; }
    /** Back to the quiet dot (ignored speech leaves nothing more); an answer still within its time stays. */
    void rest() {
        if (answering) return;
        quiet();
    }
    /** The quiet dot now (an answer's time is up). */
    private void quiet() {
        main.removeCallbacks(fade);
        answering = false;
        tint(IDLE); line.setText(""); line.setVisibility(View.GONE); model.setVisibility(View.GONE);
        pill.setContentDescription("음성조작 모드 · 듣는 중");
        relayout();
    }
    private void tint(int color) { ((GradientDrawable) dot.getBackground()).setColor(color); }
    private void relayout() {
        center();
        if (!attached) return;
        try { manager.updateViewLayout(pill, params); } catch (RuntimeException ignored) {}
    }
    @Override public void close() {
        main.removeCallbacksAndMessages(null);
        if (attached) try { manager.removeView(pill); } catch (RuntimeException ignored) {}
        attached = false;
    }
}
