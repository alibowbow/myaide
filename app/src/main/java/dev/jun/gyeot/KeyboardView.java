package dev.jun.gyeot;

import android.content.Context;
import android.content.res.Configuration;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.RectF;
import android.graphics.Typeface;
import android.os.Handler;
import android.os.Looper;
import android.util.SparseArray;
import android.view.HapticFeedbackConstants;
import android.view.MotionEvent;
import android.view.View;
import android.view.WindowInsets;

import java.util.ArrayList;
import java.util.List;

import dev.jun.gyeot.core.Hangul;
import dev.jun.gyeot.core.KeyLayout;
import dev.jun.gyeot.core.KeyTouch;

/**
 * 들퍼레 자판의 화면: 위에 얇은 줄(배치 바꾸기 · 설정 · 내리기), 그 아래 키 다섯 줄. 키 자리는 core/KeyLayout, 손가락 → 키는
 * core/KeyTouch(가까운 키, ㄱ 다음 경계는 모음, 손버릇)가 정한다. 글자는 손을 뗄 때 들어가고(누른 자리로 읽는다: 떼면서
 * 미끄러진 손가락은 오타가 아니다), 다른 손가락이 먼저 내려오면 앞의 것을 먼저 넣어 양손 엄지로 빨리 쳐도 순서가 그대로다.
 * 지우기는 누르는 순간 하나, 누르고 있으면 되풀이; 한/영을 길게 누르면 다른 자판 고르기.
 */
final class KeyboardView extends View {
    /** 자판 서비스(JunKeyboard)가 받는 것. */
    interface Keys {
        void key(KeyLayout.Key key);
        void delete();
        Hangul.Expect expects();
        void toolbar(String action);
        void pickKeyboard();
        /** 터치 기록을 남겨도 되는 칸인지(비밀번호 칸은 아님). */
        default boolean traceable() { return true; }
    }

    private final Keys keys;
    private final KeyTouch touch = new KeyTouch();
    private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Handler main = new Handler(Looper.getMainLooper());
    private final float density;
    private List<KeyLayout.Key> layout = new ArrayList<>();
    private KeyLayout.Sheet sheet = KeyLayout.Sheet.HANGUL;
    private KeyLayout.Mode mode = KeyLayout.Mode.WIDE;
    private float scale = 1;
    private int laidWidth = -1, bottomInset;
    private String enterLabel = "⏎", backLabel = "가", spaceLabel = "";
    private boolean shiftLocked, haptic = true;

    /** 손가락마다: 누른 키, 누른 자리, 시각. */
    private static final class Press { KeyLayout.Key key; float x, y; String strip; boolean longFired; int correctedBefore; int finger; }
    /** 터치 기록의 손가락 번호(1부터, 입력창마다 다시). */
    private int fingers; private boolean told;
    private boolean tracing() { return KeyboardSettings.tracing() && keys.traceable(); }
    private void trace(String line) { KeyboardSettings.TRACE.add(System.currentTimeMillis(), line); }
    private final SparseArray<Press> presses = new SparseArray<>();
    /** 한 번 들어간 글자 키의 손가락(손버릇 배우기는 다음 키가 지우기가 아닐 때). */
    private KeyLayout.Key pendingKey, lastKey; private float pendingX, pendingY;

    KeyboardView(Context context, Keys keys) {
        super(context);
        this.keys = keys;
        density = context.getResources().getDisplayMetrics().density;
        loadHabit();
        touch.dead = KeyboardSettings.dead(context);
        setHapticFeedbackEnabled(true);
    }

    float stripHeight() { return 36 * density; }

    /** 자판 종류와 엔터·돌아가기 글을 바꾼다(서비스가 입력창마다·키마다 부른다). */
    void show(KeyLayout.Sheet sheet, boolean shiftLocked, String enterLabel, String backLabel, String spaceLabel) {
        boolean changed = sheet != this.sheet;
        this.sheet = sheet; this.shiftLocked = shiftLocked; this.enterLabel = enterLabel; this.backLabel = backLabel; this.spaceLabel = spaceLabel;
        if (changed) laidWidth = -1;
        relayout(getWidth());
        invalidate();
    }

    /** 설정이 바뀌었을 때(배치·크기·진동). 높이가 바뀔 수 있다. */
    void reloadSettings() {
        laidWidth = -1; haptic = KeyboardSettings.haptic(getContext()); touch.dead = KeyboardSettings.dead(getContext());
        if (clears != KeyboardSettings.habitClears(getContext())) loadHabit();
        fingers = 0; told = false;
        requestLayout(); invalidate();
    }

    /** 이 자판이 읽은 손버릇이 몇 번째 지우기 뒤의 것인지. */
    private int clears, unsaved;
    private void loadHabit() {
        clears = KeyboardSettings.habitClears(getContext());
        KeyboardSettings.loadHabit(getContext(), touch.dx, touch.dy, touch.seen);
        unsaved = 0;
    }

    KeyTouch touch() { return touch; }

    private void relayout(int width) {
        if (width <= 0 || width == laidWidth) return;
        laidWidth = width;
        scale = KeyboardSettings.scale(getContext());
        mode = KeyboardSettings.mode(getContext(), width, density);
        layout = KeyLayout.keys(sheet, mode == KeyLayout.Mode.SPLIT);
        KeyLayout.place(layout, mode, width, stripHeight(), density, scale, KeyboardSettings.tall(getContext()), KeyboardSettings.edge(getContext()));
    }

    @Override protected void onMeasure(int widthSpec, int heightSpec) {
        int width = MeasureSpec.getSize(widthSpec);
        scale = KeyboardSettings.scale(getContext());
        KeyLayout.Mode m = KeyboardSettings.mode(getContext(), width, density);
        int height = Math.round(stripHeight() + KeyLayout.height(m, density, scale, KeyboardSettings.tall(getContext())) + 6 * density) + bottomInset;
        setMeasuredDimension(width, height);
    }

    @Override public WindowInsets onApplyWindowInsets(WindowInsets insets) {
        int bottom = insets.getInsets(WindowInsets.Type.navigationBars()).bottom;
        if (bottom != bottomInset) { bottomInset = bottom; requestLayout(); }
        return super.onApplyWindowInsets(insets);
    }

    @Override protected void onSizeChanged(int w, int h, int oldw, int oldh) { laidWidth = -1; relayout(w); }

    private boolean dark() {
        return (getResources().getConfiguration().uiMode & Configuration.UI_MODE_NIGHT_MASK) == Configuration.UI_MODE_NIGHT_YES;
    }

    // ── 그리기 ──────────────────────────────────────────────────────────

    private final RectF box = new RectF();

    @Override protected void onDraw(Canvas canvas) {
        relayout(getWidth());
        boolean dark = dark();
        int background = dark ? 0xff1c1c1e : 0xffe8e9ec, letter = dark ? 0xff3a3a3d : 0xffffffff, function = dark ? 0xff2a2a2d : 0xffc9ccd3;
        int text = dark ? 0xfff2f2f4 : 0xff17171a, muted = dark ? 0xff9a9aa0 : 0xff6b6e76, accent = 0xffd9774b;
        canvas.drawColor(background);
        drawStrip(canvas, text, muted);
        float inset = 2.5f * density, radius = 7 * density;
        for (KeyLayout.Key k : layout) {
            boolean pressed = pressed(k);
            box.set(visualLeft(k) + inset, k.top + inset, visualRight(k) - inset, k.bottom - inset);
            int fill = k.letter() && !k.code.equals(KeyLayout.SPACE) ? letter : function;
            if (k.code.equals(KeyLayout.SPACE)) fill = letter;
            if (k.code.equals(KeyLayout.SHIFT) && shifted()) fill = shiftLocked ? accent : (dark ? 0xff55555a : 0xffffffff);
            if (k.code.equals(KeyLayout.ENTER)) fill = accent;
            if (pressed) fill = dark ? 0xff5a5a5f : 0xffb3b7c0;
            paint.setStyle(Paint.Style.FILL); paint.setColor(dark ? 0x40000000 : 0x30000000);
            canvas.drawRoundRect(box.left, box.top + density, box.right, box.bottom + density, radius, radius, paint);
            paint.setColor(fill);
            canvas.drawRoundRect(box, radius, radius, paint);
            drawLabel(canvas, k, k.code.equals(KeyLayout.ENTER) || (k.code.equals(KeyLayout.SHIFT) && shiftLocked) ? 0xffffffff : text, muted);
        }
        for (int i = 0; i < presses.size(); i++) {
            Press p = presses.valueAt(i);
            if (p.key != null && p.key.letter() && !p.key.code.equals(KeyLayout.SPACE)) drawPreview(canvas, p.key, dark ? 0xff4a4a4f : 0xffffffff, text);
        }
    }

    /** 보이는 키는 단위 자리(KeyLayout의 drawLeft/drawRight): 줄 끝 키의 누르는 칸은 넓어도 키는 같은 크기로 보인다. */
    private static float visualLeft(KeyLayout.Key k) { return k.drawLeft; }
    private static float visualRight(KeyLayout.Key k) { return k.drawRight; }

    private boolean shifted() { return sheet == KeyLayout.Sheet.HANGUL_SHIFT || sheet == KeyLayout.Sheet.ENGLISH_SHIFT; }

    private boolean pressed(KeyLayout.Key k) {
        for (int i = 0; i < presses.size(); i++) if (presses.valueAt(i).key == k) return true;
        return false;
    }

    private void drawLabel(Canvas canvas, KeyLayout.Key k, int color, int muted) {
        String label = switch (k.code) {
            case KeyLayout.SHIFT -> shiftLocked ? "⇪" : "⇧";
            case KeyLayout.SPACE -> spaceLabel;
            case KeyLayout.ENTER -> enterLabel;
            case KeyLayout.BACK -> backLabel;
            default -> k.code;
        };
        boolean small = k.function() || k.row == 0;
        float size = (k.code.equals(KeyLayout.DEL) || k.code.equals(KeyLayout.SHIFT) ? 21 : k.code.equals(KeyLayout.LANG) || label.length() > 1 ? 15 : k.row == 0 ? 18 : 22) * density * Math.min(1.1f, scale);
        paint.setTextSize(size); paint.setTextAlign(Paint.Align.CENTER);
        paint.setTypeface(Typeface.create(Typeface.DEFAULT, small ? Typeface.NORMAL : Typeface.NORMAL));
        paint.setColor(k.code.equals(KeyLayout.SPACE) ? muted : color);
        float cx = (visualLeft(k) + visualRight(k)) / 2, cy = k.centerY() - (paint.descent() + paint.ascent()) / 2;
        canvas.drawText(label, cx, cy, paint);
    }

    private void drawPreview(Canvas canvas, KeyLayout.Key k, int fill, int text) {
        float w = (visualRight(k) - visualLeft(k)) * 1.15f, h = (k.bottom - k.top) * 1.05f, cx = (visualLeft(k) + visualRight(k)) / 2;
        float top = Math.max(0, k.top - h - 2 * density);
        box.set(cx - w / 2, top, cx + w / 2, top + h);
        paint.setColor(0x40000000); canvas.drawRoundRect(box.left, box.top + 2 * density, box.right, box.bottom + 2 * density, 9 * density, 9 * density, paint);
        paint.setColor(fill); canvas.drawRoundRect(box, 9 * density, 9 * density, paint);
        paint.setColor(text); paint.setTextSize(28 * density); paint.setTextAlign(Paint.Align.CENTER);
        canvas.drawText(k.code, cx, box.centerY() - (paint.descent() + paint.ascent()) / 2, paint);
    }

    // ── 위의 얇은 줄 ─────────────────────────────────────────────────────

    /** 줄의 단추: 배치 바꾸기(넓은 화면에서만), 설정, 내리기. */
    private final RectF stripMode = new RectF(), stripSettings = new RectF(), stripHide = new RectF();

    private boolean wideScreen() { return getWidth() / density >= 600; }

    private void drawStrip(Canvas canvas, int text, int muted) {
        float h = stripHeight(), w = getWidth();
        paint.setTextSize(13.5f * density); paint.setTypeface(Typeface.DEFAULT); paint.setTextAlign(Paint.Align.CENTER);
        float cy = h / 2 - (paint.descent() + paint.ascent()) / 2;
        stripMode.setEmpty();
        if (wideScreen()) {
            String name = switch (mode) { case SPLIT -> "⇆  나눔"; case CENTER -> "⇆  가운데"; default -> "⇆  넓게"; };
            float tw = paint.measureText(name) + 28 * density;
            stripMode.set(8 * density, 0, 8 * density + tw, h);
            paint.setColor(muted); canvas.drawText(name, stripMode.centerX(), cy, paint);
        }
        stripHide.set(w - 52 * density, 0, w - 4 * density, h);
        stripSettings.set(w - 100 * density, 0, w - 52 * density, h);
        paint.setTextSize(17 * density); paint.setColor(muted);
        canvas.drawText("⚙", stripSettings.centerX(), h / 2 - (paint.descent() + paint.ascent()) / 2, paint);
        canvas.drawText("⌄", stripHide.centerX(), h / 2 - (paint.descent() + paint.ascent()) / 2 - 3 * density, paint);
    }

    private String stripAt(float x, float y) {
        if (y > stripHeight()) return null;
        if (stripMode.contains(x, y)) return "mode";
        if (stripSettings.contains(x, y)) return "settings";
        if (stripHide.contains(x, y)) return "hide";
        return "";
    }

    // ── 손가락 ───────────────────────────────────────────────────────────

    private final Runnable repeat = new Runnable() { @Override public void run() {
        if (!deleteHeld()) return;
        keys.delete(); main.postDelayed(this, 55);
    } };

    private boolean deleteHeld() {
        for (int i = 0; i < presses.size(); i++) { KeyLayout.Key k = presses.valueAt(i).key; if (k != null && k.code.equals(KeyLayout.DEL)) return true; }
        return false;
    }

    @Override public boolean onTouchEvent(MotionEvent event) {
        int action = event.getActionMasked(), index = event.getActionIndex(), id = event.getPointerId(index);
        switch (action) {
            case MotionEvent.ACTION_DOWN, MotionEvent.ACTION_POINTER_DOWN -> down(id, event.getX(index), event.getY(index));
            case MotionEvent.ACTION_UP, MotionEvent.ACTION_POINTER_UP -> up(id, event.getX(index), event.getY(index));
            case MotionEvent.ACTION_CANCEL -> { presses.clear(); main.removeCallbacksAndMessages(null); invalidate(); }
            default -> { }
        }
        return true;
    }

    private void down(int id, float x, float y) {
        relayout(getWidth());
        Press p = new Press(); p.x = x; p.y = y;
        String strip = stripAt(x, y);
        if (strip != null) { p.strip = strip; presses.put(id, p); return; }
        // 다른 손가락이 아직 떠 있으면 그 글자를 먼저 넣는다(양손으로 빨리 칠 때 순서).
        int others = presses.size();
        for (int i = presses.size() - 1; i >= 0; i--) {
            Press earlier = presses.valueAt(i);
            if (earlier.key != null && earlier.key.letter()) {
                presses.removeAt(i);
                if (tracing()) trace(dev.jun.gyeot.core.KeyTrace.up(earlier.finger, earlier.key, 0, 0, true, layout));
                fire(earlier);
            }
        }
        p.correctedBefore = touch.corrected;
        p.key = touch.resolve(layout, x, y, keys.expects(), lastKey);
        p.finger = ++fingers;
        if (tracing() && !told) {
            told = true;
            trace(String.format(java.util.Locale.ROOT, "배치 %s · 폭 %ddp · 키 크기 %.2f · 높이 %.2f · 여백 %.1f · 손버릇 왼 %+.0f%%,%+.0f%% 오른 %+.0f%%,%+.0f%%", mode, Math.round(getWidth() / density), scale,
                KeyboardSettings.tall(getContext()), KeyboardSettings.edge(getContext()), touch.dx[0] * 100, touch.dy[0] * 100, touch.dx[1] * 100, touch.dy[1] * 100));
        }
        if (tracing()) trace(dev.jun.gyeot.core.KeyTrace.down(p.finger, others, x, y, touch.lastRaw, touch.lastShifted, p.key, touch.lastBoundary, touch.lastDead, layout));
        if (p.key == null) return;
        presses.put(id, p);
        if (haptic) performHapticFeedback(HapticFeedbackConstants.KEYBOARD_TAP);
        switch (p.key.code) {
            case KeyLayout.DEL -> { pendingKey = null; keys.delete(); main.postDelayed(repeat, 420); }
            case KeyLayout.SHIFT -> { keys.key(p.key); presses.remove(id); }
            case KeyLayout.LANG -> main.postDelayed(() -> { Press held = presses.get(id); if (held == p) { p.longFired = true; keys.pickKeyboard(); } }, 480);
            default -> { }
        }
        invalidate();
    }

    private void up(int id, float x, float y) {
        Press p = presses.get(id);
        if (p == null) return;
        presses.remove(id);
        if (p.strip != null) {
            if (!p.strip.isEmpty() && p.strip.equals(stripAt(x, y))) keys.toolbar(p.strip);
        } else if (p.key != null && !p.key.code.equals(KeyLayout.DEL) && !p.longFired) {
            if (tracing()) trace(dev.jun.gyeot.core.KeyTrace.up(p.finger, p.key, x - p.x, y - p.y, false, layout));
            fire(p);
        }
        if (!deleteHeld()) main.removeCallbacks(repeat);
        invalidate();
    }

    private void fire(Press p) {
        // 손버릇은 다음 키가 지우기가 아닐 때 배운다(지운 글자의 손가락은 틀린 자리였다).
        if (pendingKey != null) {
            touch.learn(pendingKey, pendingX, pendingY, layout);
            // 입력이 끝날 때만 남기면 그 전에 프로세스가 닫히거나 설정에서 보면 배운 것이 안 보였다.
            if (++unsaved >= 12) saveHabit();
        }
        pendingKey = null;
        if (p.key.letter() && !p.key.code.equals(KeyLayout.SPACE) && touch.corrected == p.correctedBefore) { pendingKey = p.key; pendingX = p.x; pendingY = p.y; }
        lastKey = p.key;
        keys.key(p.key);
    }

    /** 배운 손버릇과 고친 횟수를 남긴다(입력이 끝날 때). */
    void saveHabit() {
        // 설정에서 지웠으면 옛 손버릇으로 덮지 않고 처음부터 다시.
        if (clears != KeyboardSettings.habitClears(getContext())) { loadHabit(); touch.corrected = 0; return; }
        KeyboardSettings.saveHabit(getContext(), touch.dx, touch.dy, touch.seen, touch.corrected); touch.corrected = 0; unsaved = 0;
    }

    @Override protected void onDetachedFromWindow() { main.removeCallbacksAndMessages(null); presses.clear(); super.onDetachedFromWindow(); }
}
