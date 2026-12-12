package dev.jun.gyeot;

import android.content.Context;
import android.content.res.ColorStateList;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.PixelFormat;
import android.graphics.RectF;
import android.graphics.drawable.GradientDrawable;
import android.os.Handler;
import android.os.Looper;
import android.text.TextUtils;
import android.view.Gravity;
import android.view.View;
import android.view.WindowManager;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;
import dev.jun.gyeot.core.VoiceSteps;

/**
 * 음성조작 모드's only answer (준: "답은 간결하게 말풍선만으로만", "듣고 있는지 생각 중인지 조작 준비중인지 등등 알 수가 없어", "말풍선 크기가
 * 작아"): a pill beside the edge handle, drawn as EdgeButton draws its menu (the accessibility service's overlay, the same warm
 * dark), a tap on the pill opens the keyboard, leaving the edge handle free. It always says what the mode is doing with an icon and a word or two:
 * 듣는 중 (the microphone with the live level: bars that move with the sound, so 준 sees it hears), 받아쓰는 중, 생각 중 (the AI's
 * short name after it), 하는 중, then the result line (two lines at most, the model's name small after it); ignored speech
 * goes quietly back to 듣는 중. The words heard are never shown (lyrics, radio and navigation prompts would scroll by the handle
 * while driving). A result stays its full time whatever is heard meanwhile (a question waiting for "응" stays until its
 * answer is due). Bigger than before: the line 15.5sp (13sp before), the model 12sp (10sp), up to 300dp wide on a phone and
 * 360dp on a wide screen (240dp before). No sound. Main thread.
 */
final class VoiceControlBubble implements AutoCloseable {
    /** EdgeButton's warm dark menu, its terracotta handle and light text. */
    static final int PANEL = 0xf2262522, TEXT = 0xfff2f0ea, QUIET = 0xb3f2f0ea, HEARING = 0xffeb9b7d, IDLE = 0x99c4643f, BLOCKED = 0xffe5735a;
    /** How long an answer stays before it goes back to 듣는 중. */
    static final long SHOWN_MS = 4500;
    /** The widest the answer's line gets on a phone, and on a wide screen (an unfolded Fold); two lines of it at most. */
    static final int MAX_DP = 300, WIDE_DP = 360;
    /** The line's and the model name's sizes (sp). */
    static final float LINE_SP = 15.5f, MODEL_SP = 12f;
    private final Context context;
    private final WindowManager manager;
    private final WindowManager.LayoutParams params;
    private final LinearLayout pill;
    private final ImageView icon;
    private final Level level;
    private final TextView line, model;
    private final Handler main = new Handler(Looper.getMainLooper());
    /** An answer's time is up: what the utterance now does shows again (or 듣는 중). */
    private final Runnable expire = this::quiet;
    /** A stage nothing followed for long goes back to 듣는 중 (a lost answer never leaves 생각 중 up). */
    private final Runnable stale = () -> { stage = VoiceSteps.Stage.LISTENING; who = ""; quiet(); };
    /** An answer is showing (until its time is up, nothing heard replaces it). */
    private boolean answering;
    /** The stage the utterance is in, and the AI's name with it, kept while an answer shows: shown when its time is up. */
    private VoiceSteps.Stage stage = VoiceSteps.Stage.LISTENING;
    private String who = "";
    /**
     * The microphone is held by another app (its capture silenced): instead of 듣는 중, the bubble keeps 마이크 막힘 with the
     * microphone crossed out until the sound is back (before, it went back to 듣는 중 with still bars while nothing was heard).
     */
    private boolean blocked;
    private final float density;
    private boolean attached;

    /** type: TYPE_ACCESSIBILITY_OVERLAY from the accessibility service, TYPE_APPLICATION_OVERLAY with the overlay permission. */
    VoiceControlBubble(Context context, int type) {
        this.context = context; manager = context.getSystemService(WindowManager.class);
        density = context.getResources().getDisplayMetrics().density;
        pill = new LinearLayout(context); pill.setOrientation(LinearLayout.HORIZONTAL); pill.setGravity(Gravity.CENTER_VERTICAL);
        pill.setPadding(dp(12), dp(8), dp(14), dp(8));
        GradientDrawable panel = new GradientDrawable(); panel.setColor(PANEL); panel.setCornerRadius(dp(20)); pill.setBackground(panel); pill.setElevation(dp(8));
        icon = new ImageView(context); icon.setImageResource(R.drawable.ic_mic); icon.setImageTintList(ColorStateList.valueOf(HEARING));
        pill.addView(icon, new LinearLayout.LayoutParams(dp(18), dp(18)));
        level = new Level(context);
        LinearLayout.LayoutParams vp = new LinearLayout.LayoutParams(dp(16), dp(16)); vp.setMarginStart(dp(4)); pill.addView(level, vp);
        line = new TextView(context); line.setTextSize(LINE_SP); line.setTextColor(TEXT); line.setTypeface(Ui.weight(600));
        line.setSingleLine(false); line.setMaxLines(2); line.setEllipsize(TextUtils.TruncateAt.END); line.setMaxWidth(dp(widest(0))); line.setLineSpacing(0, 1.08f);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-2, -2); lp.setMarginStart(dp(8)); pill.addView(line, lp);
        model = new TextView(context); model.setTextSize(MODEL_SP); model.setTextColor(QUIET); model.setSingleLine(true); model.setEllipsize(TextUtils.TruncateAt.END); model.setMaxWidth(dp(96));
        LinearLayout.LayoutParams mp = new LinearLayout.LayoutParams(-2, -2); mp.setMarginStart(dp(8)); pill.addView(model, mp);
        pill.setTooltipText("글로 조작");
        WindowManager.LayoutParams made = new WindowManager.LayoutParams(WindowManager.LayoutParams.WRAP_CONTENT, WindowManager.LayoutParams.WRAP_CONTENT, type,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE | WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL | WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN,
            PixelFormat.TRANSLUCENT);
        params = made;
        quiet();
    }
    /**
     * The line's widest: 300dp on a phone, 360dp on a screen 600dp wide or more, and never past what is left beside the handle
     * with the icon, the padding and the model's name (modelDp, 0 with none) on the screen.
     */
    private int widest(int modelDp) {
        int screenDp = Math.round(context.getResources().getDisplayMetrics().widthPixels / density);
        int most = screenDp >= 600 ? WIDE_DP : MAX_DP;
        return Math.max(140, Math.min(most, screenDp - 92 - modelDp));
    }
    /** The line's width for what the model's name now takes beside it. */
    private void fit() {
        int modelDp = 0;
        if (model.getVisibility() == View.VISIBLE) { model.measure(View.MeasureSpec.UNSPECIFIED, View.MeasureSpec.UNSPECIFIED); modelDp = Math.round(model.getMeasuredWidth() / density) + 8; }
        line.setMaxWidth(dp(widest(modelDp)));
    }
    private int dp(float v) { return Math.round(v * density); }
    View view() { return pill; }
    TextView line() { return line; }
    TextView model() { return model; }
    VoiceSteps.Stage stage() { return stage; }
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
    /** Shown again after it was away (the lock screen, the model menu): with what goes on now, not the line it left with. */
    boolean back() { if (!answering) draw(); return show(); }

    /** Hearing a voice now: 듣는 중 lit (an answer showing stays, its time running). */
    void hearing() { stage(VoiceSteps.Stage.HEARING, ""); }
    /** The live level (dB below full scale) for the bars; any thread's value, drawn here. */
    void level(double db) { level.set(db); }
    /**
     * A stage of the utterance (받아쓰는 중, 생각 중 with the AI's short name, 하는 중; 듣는 중 again): an icon and its word. A result
     * showing stays until its time is up; then the stage the utterance reached meanwhile shows (not 듣는 중 over a model still
     * thinking).
     */
    void stage(VoiceSteps.Stage next, String who) {
        stage = next; this.who = who == null ? "" : who;
        if (answering) return;
        draw();
    }
    /** The microphone held by another app (true) or back (false): 마이크 막힘 stays until then. */
    void blocked(boolean on) {
        if (blocked == on) return;
        blocked = on;
        if (!answering) draw();
    }
    boolean blocked() { return blocked; }
    /** Draws the kept stage (마이크 막힘 instead of 듣는 중 while blocked). */
    private void draw() {
        main.removeCallbacks(stale);
        VoiceSteps.Stage next = stage;
        boolean listening = next == VoiceSteps.Stage.LISTENING || next == VoiceSteps.Stage.HEARING;
        if (listening && blocked) next = VoiceSteps.Stage.BLOCKED;
        boolean off = next == VoiceSteps.Stage.BLOCKED;
        icon.setImageResource(switch (next) {
            case TRANSCRIBING -> R.drawable.ic_text;
            case THINKING -> R.drawable.ic_sparkle;
            case DOING -> R.drawable.ic_bolt;
            case BLOCKED -> R.drawable.ic_mic_off;
            default -> R.drawable.ic_mic;
        });
        icon.setImageTintList(ColorStateList.valueOf(off ? BLOCKED : next == VoiceSteps.Stage.LISTENING ? IDLE : HEARING));
        level.setVisibility(listening && !off ? View.VISIBLE : View.GONE);
        level.lit(next == VoiceSteps.Stage.HEARING);
        String word = VoiceSteps.word(next, who);
        line.setTextColor(off ? TEXT : listening ? QUIET : TEXT);
        line.setText(word); line.setVisibility(word.isEmpty() ? View.GONE : View.VISIBLE);
        boolean named = next == VoiceSteps.Stage.THINKING && !who.isBlank();
        model.setText(named ? who : ""); model.setVisibility(named ? View.VISIBLE : View.GONE);
        pill.setContentDescription("음성조작 · " + word + " · 탭해서 글로 조작");
        relayout();
        if (!listening) main.postDelayed(stale, 20_000);
    }
    /** What the bubble shows now (its stage, BLOCKED while held, RESULT while an answer shows). */
    VoiceSteps.Stage showing() {
        if (answering) return VoiceSteps.Stage.RESULT;
        boolean listening = stage == VoiceSteps.Stage.LISTENING || stage == VoiceSteps.Stage.HEARING;
        return listening && blocked ? VoiceSteps.Stage.BLOCKED : stage;
    }
    /** An answer: a short line, the model's name small after it ("" none), then back to 듣는 중. */
    void say(String words, String who) { say(words, who, SHOWN_MS); }
    /** shownMs: how long it stays, whatever is heard meanwhile. */
    void say(String words, String who, long shownMs) { say(words, who, shownMs, false); }
    /** Words of a line that says something was not done: its mark is ⓘ, not ✓. */
    private static final java.util.regex.Pattern FAILED = java.util.regex.Pattern.compile("못 |못했|못해|안 돼|안 됐|없어요|실패|막혔|거절");
    private static final int MUTED_MARK = 0xff9a938a;
    /** blocked: the line says why it cannot hear (the microphone icon in red). */
    void say(String words, String who, long shownMs, boolean blocked) {
        main.removeCallbacks(expire); main.removeCallbacks(stale);
        answering = true;
        // The answer ends this utterance: after it, 듣는 중 (unless a new one began meanwhile: stage() keeps that).
        stage = VoiceSteps.Stage.LISTENING; this.who = "";
        // A check is a thing done: a question waits for 응 (the microphone), and what could not be done is no check either.
        String said = words == null ? "" : words;
        boolean asks = said.contains("까요?"), failed = FAILED.matcher(said).find();
        icon.setImageResource(blocked ? R.drawable.ic_mic_off : asks ? R.drawable.ic_mic : failed ? R.drawable.ic_info : R.drawable.ic_check);
        icon.setImageTintList(ColorStateList.valueOf(blocked ? BLOCKED : failed && !asks ? MUTED_MARK : HEARING));
        level.setVisibility(View.GONE);
        line.setTextColor(TEXT); line.setText(words == null ? "" : words.strip()); line.setVisibility(View.VISIBLE);
        model.setText(who == null ? "" : who); model.setVisibility(who == null || who.isBlank() ? View.GONE : View.VISIBLE);
        pill.setContentDescription(said + " · 탭해서 글로 조작");
        relayout();
        main.postDelayed(expire, Math.max(SHOWN_MS, shownMs));
    }
    boolean answering() { return answering; }
    /** Back to 듣는 중 (ignored speech leaves nothing more); an answer still within its time stays, 듣는 중 after it. */
    void rest() {
        stage = VoiceSteps.Stage.LISTENING; who = "";
        if (answering) return;
        draw();
    }
    /** An answer's time is up: the stage the utterance is in (듣는 중 when none). */
    private void quiet() {
        main.removeCallbacks(expire);
        answering = false;
        draw();
    }
    private void relayout() {
        fit();
        center();
        if (!attached) return;
        try { manager.updateViewLayout(pill, params); } catch (RuntimeException ignored) {}
    }
    @Override public void close() {
        // Its answer's time ends with it (the timer is removed here: left "answering", it came back with that line for good).
        main.removeCallbacksAndMessages(null); answering = false;
        if (attached) try { manager.removeView(pill); } catch (RuntimeException ignored) {}
        attached = false;
    }

    /** Four bars that follow the microphone's level (−60 dB empty, −15 dB full), terracotta while a voice is heard. */
    static final class Level extends View {
        private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final RectF bar = new RectF();
        private volatile double db = -100;
        private boolean lit;
        private long drawnAt;
        Level(Context context) { super(context); }
        void lit(boolean on) { lit = on; invalidate(); }
        void set(double value) {
            db = value;
            long now = android.os.SystemClock.uptimeMillis();
            // About ten frames a second at most (the microphone gives ten); off the main thread it asks for a draw there.
            if (now - drawnAt < 90) return;
            drawnAt = now; postInvalidate();
        }
        double share() { return Math.max(0, Math.min(1, (db + 60) / 45.0)); }
        @Override protected void onDraw(Canvas c) {
            float w = getWidth(), h = getHeight(), gap = w / 9f, bw = (w - gap * 3) / 4f;
            double s = share();
            for (int i = 0; i < 4; i++) {
                float shape = (float) (0.35 + 0.65 * Math.min(1, Math.max(0, s * 1.4 - i * 0.18)));
                float bh = Math.max(h * 0.18f, h * shape * (i == 1 || i == 2 ? 1f : 0.75f));
                float x = i * (bw + gap), top = (h - bh) / 2;
                bar.set(x, top, x + bw, top + bh);
                paint.setColor(lit ? HEARING : IDLE);
                c.drawRoundRect(bar, bw / 2, bw / 2, paint);
            }
        }
    }
}
