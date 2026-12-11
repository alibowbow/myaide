package dev.jun.gyeot;

import android.content.Context;
import android.content.res.Configuration;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Path;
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

import dev.jun.gyeot.core.ClipHistory;
import dev.jun.gyeot.core.Emojis;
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
        /** 클립보드 기록(최근 것부터). */
        default List<String> clips() { return new ArrayList<>(); }
        /** 글을 그대로 넣는다(클립·이모지). */
        default void paste(String text) { }
        /** 클립 하나 지우기, null이면 모두(고정한 글은 남음). */
        default void forgetClip(String text) { }
        /** 고정(📌)한 클립인지, 고정하거나 풀기. */
        default boolean clipPinned(String text) { return false; }
        default void pinClip(String text, boolean on) { }
        /** 지금 복사된 글을 입력창 앱이 직접 붙이게 한다(자판이 클립보드를 못 읽는 폰에서도 된다). */
        default void pasteSystem() { }
        /** 클립보드를 못 읽은 까닭(읽었으면 null). */
        default String clipWhy() { return null; }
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
        laidWidth = -1; haptic = KeyboardSettings.haptic(getContext()); buzzAt = KeyboardSettings.buzzIndex(getContext()); touch.dead = KeyboardSettings.dead(getContext());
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
        KeyLayout.place(layout, mode, width, stripHeight(), density, scale, KeyboardSettings.tall(getContext()),
            KeyboardSettings.padShown(getContext(), true, mode) * density, KeyboardSettings.padShown(getContext(), false, mode) * density,
            KeyboardSettings.gapDp(getContext()) < 0 ? -1 : KeyboardSettings.gapDp(getContext()) * density);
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

    /**
     * 자판은 폰 조작(접근성)·가장자리 막대와 한 프로세스에서 돈다: 자판의 오류 하나가 앱 전체를 끝내면 폰 조작이 끊기고 막대가 사라진다.
     * 그래서 그리기·손가락·되풀이 지우기의 오류는 여기서 받아 진단 기록과 폰 기록(오류 종류만)에 남기고 그 한 번만 건너뛴다.
     */
    static void survived(Context context, String where, RuntimeException error) {
        try {
            DiagnosticsExport.record(context, "keyboard", error);
            if (warned.add(where)) ((GyeotApp) context.getApplicationContext()).store().phoneLog("들퍼레 자판 오류 · " + where + " · " + error.getClass().getSimpleName() + " · 그 한 번만 건너뜀");
        } catch (RuntimeException ignored) { }
    }
    private static final java.util.Set<String> warned = java.util.Collections.synchronizedSet(new java.util.HashSet<>());

    @Override protected void onDraw(Canvas canvas) {
        try { drawAll(canvas); } catch (RuntimeException e) { survived(getContext(), "그리기", e); }
    }

    private void drawAll(Canvas canvas) {
        relayout(getWidth());
        boolean dark = dark();
        int background = dark ? 0xff1c1c1e : 0xffe8e9ec, letter = dark ? 0xff3a3a3d : 0xffffffff, function = dark ? 0xff2a2a2d : 0xffc9ccd3;
        int text = dark ? 0xfff2f2f4 : 0xff17171a, muted = dark ? 0xff9a9aa0 : 0xff6b6e76, accent = 0xffd9774b;
        canvas.drawColor(background);
        drawStrip(canvas, text, muted);
        if (panel != null) { drawPanel(canvas, dark, text, muted, letter, function, accent); return; }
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
    private final RectF stripMode = new RectF(), stripSettings = new RectF(), stripHide = new RectF(), stripClip = new RectF(), stripEmoji = new RectF();

    private void drawStripButton(Canvas canvas, RectF r, String glyph, boolean on, int muted) {
        if (on) {
            paint.setColor(dark() ? 0xff3a3a3d : 0xffd3d6dc);
            box.set(r.left + 4 * density, 4 * density, r.right - 4 * density, r.bottom - 4 * density);
            canvas.drawRoundRect(box, 8 * density, 8 * density, paint);
        }
        paint.setTextSize(17 * density); paint.setColor(muted); paint.setTextAlign(Paint.Align.CENTER);
        canvas.drawText(glyph, r.centerX(), r.centerY() - (paint.descent() + paint.ascent()) / 2, paint);
    }

    /**
     * 클립보드 아이콘(준: "클립보드 버튼 … 이모지같은 촌스런 그림버튼 빼고", "벡터로 그린걸로"): 24칸 격자의 선 그림 — 둥근 판, 위의 집게,
     * 글 두 줄. 📋 이모지는 폰마다 색 그림이라 다른 회색 선 버튼(☺ ⚙ ⌄)과 어울리지 않았다.
     */
    private final Path icon = new Path();
    private void drawClipIcon(Canvas canvas, float cx, float cy, float size, int color) {
        float u = size / 24f, l = cx - size / 2, t = cy - size / 2;
        Paint.Style was = paint.getStyle(); float stroke = paint.getStrokeWidth(); Paint.Cap cap = paint.getStrokeCap(); Paint.Join join = paint.getStrokeJoin();
        paint.setStyle(Paint.Style.STROKE); paint.setStrokeWidth(1.8f * u); paint.setStrokeCap(Paint.Cap.ROUND); paint.setStrokeJoin(Paint.Join.ROUND); paint.setColor(color);
        // 판: 집게 양옆에서 시작해 둥근 네모로 돈다.
        icon.reset();
        icon.moveTo(l + 15.5f * u, t + 4.5f * u);
        icon.lineTo(l + 17f * u, t + 4.5f * u);
        icon.quadTo(l + 19f * u, t + 4.5f * u, l + 19f * u, t + 6.5f * u);
        icon.lineTo(l + 19f * u, t + 19.5f * u);
        icon.quadTo(l + 19f * u, t + 21.5f * u, l + 17f * u, t + 21.5f * u);
        icon.lineTo(l + 7f * u, t + 21.5f * u);
        icon.quadTo(l + 5f * u, t + 21.5f * u, l + 5f * u, t + 19.5f * u);
        icon.lineTo(l + 5f * u, t + 6.5f * u);
        icon.quadTo(l + 5f * u, t + 4.5f * u, l + 7f * u, t + 4.5f * u);
        icon.lineTo(l + 8.5f * u, t + 4.5f * u);
        canvas.drawPath(icon, paint);
        // 집게
        box.set(l + 8.5f * u, t + 2.5f * u, l + 15.5f * u, t + 6.5f * u);
        canvas.drawRoundRect(box, 1.2f * u, 1.2f * u, paint);
        // 글 두 줄
        canvas.drawLine(l + 8.5f * u, t + 12f * u, l + 15.5f * u, t + 12f * u, paint);
        canvas.drawLine(l + 8.5f * u, t + 16f * u, l + 13.5f * u, t + 16f * u, paint);
        paint.setStyle(was); paint.setStrokeWidth(stroke); paint.setStrokeCap(cap); paint.setStrokeJoin(join);
    }

    /** 핀 아이콘(선 그림, 고정이면 채움): 머리 둥근 판, 몸, 바늘. */
    private void drawPinIcon(Canvas canvas, float cx, float cy, float size, int color, boolean filled) {
        float u = size / 24f, l = cx - size / 2, t = cy - size / 2;
        Paint.Style was = paint.getStyle(); float stroke = paint.getStrokeWidth(); Paint.Cap cap = paint.getStrokeCap(); Paint.Join join = paint.getStrokeJoin();
        paint.setStrokeWidth(1.8f * u); paint.setStrokeCap(Paint.Cap.ROUND); paint.setStrokeJoin(Paint.Join.ROUND); paint.setColor(color);
        icon.reset();
        icon.moveTo(l + 9f * u, t + 3.5f * u); icon.lineTo(l + 15f * u, t + 3.5f * u);
        icon.lineTo(l + 14f * u, t + 10f * u); icon.lineTo(l + 17.5f * u, t + 14f * u);
        icon.lineTo(l + 6.5f * u, t + 14f * u); icon.lineTo(l + 10f * u, t + 10f * u); icon.close();
        paint.setStyle(filled ? Paint.Style.FILL_AND_STROKE : Paint.Style.STROKE);
        canvas.drawPath(icon, paint);
        paint.setStyle(Paint.Style.STROKE);
        canvas.drawLine(l + 12f * u, t + 14f * u, l + 12f * u, t + 20.5f * u, paint);
        paint.setStyle(was); paint.setStrokeWidth(stroke); paint.setStrokeCap(cap); paint.setStrokeJoin(join);
    }

    /**
     * 키 진동(준, 2026-12-11: "키보드에서 진동이 안 나와"): performHapticFeedback(KEYBOARD_TAP)은 폰의 '터치할 때 진동'(시스템 진동)이
     * 꺼져 있으면 울리지 않아서, 다른 키보드처럼 진동 장치를 직접 짧게 울린다(설정의 세기). 진동 장치가 없거나 막히면 터치 피드백으로.
     */
    private int buzzAt = 1;
    private android.os.Vibrator vibrator;
    private void buzz() {
        try {
            if (vibrator == null) {
                android.os.VibratorManager vm = getContext().getSystemService(android.os.VibratorManager.class);
                vibrator = vm != null ? vm.getDefaultVibrator() : null;
            }
            if (vibrator != null && vibrator.hasVibrator()) {
                int[] b = KeyboardSettings.BUZZ[Math.max(0, Math.min(2, buzzAt))];
                vibrator.vibrate(android.os.VibrationEffect.createOneShot(b[0], vibrator.hasAmplitudeControl() ? b[1] : android.os.VibrationEffect.DEFAULT_AMPLITUDE));
                return;
            }
        } catch (RuntimeException blocked) { /* 아래 터치 피드백으로 */ }
        performHapticFeedback(HapticFeedbackConstants.KEYBOARD_TAP);
    }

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
        stripClip.set(w - 148 * density, 0, w - 100 * density, h);
        stripEmoji.set(w - 196 * density, 0, w - 148 * density, h);
        paint.setTextSize(17 * density); paint.setColor(muted);
        drawStripButton(canvas, stripEmoji, "☺", "emoji".equals(panel), muted);
        drawStripButton(canvas, stripClip, "", "clip".equals(panel), muted);
        drawClipIcon(canvas, stripClip.centerX(), stripClip.centerY(), 19 * density, muted);
        paint.setTextSize(17 * density); paint.setColor(muted);
        canvas.drawText("⚙", stripSettings.centerX(), h / 2 - (paint.descent() + paint.ascent()) / 2, paint);
        canvas.drawText("⌄", stripHide.centerX(), h / 2 - (paint.descent() + paint.ascent()) / 2 - 3 * density, paint);
    }

    private String stripAt(float x, float y) {
        if (y > stripHeight()) return null;
        if (stripMode.contains(x, y)) return "mode";
        if (stripSettings.contains(x, y)) return "settings";
        if (stripClip.contains(x, y)) return "clip";
        if (stripEmoji.contains(x, y)) return "emoji";
        if (stripHide.contains(x, y)) return "hide";
        return "";
    }

    // ── 손가락 ───────────────────────────────────────────────────────────

    private final Runnable repeat = new Runnable() { @Override public void run() {
        try {
            if (!deleteHeld()) return;
            keys.delete(); main.postDelayed(this, 55);
        } catch (RuntimeException e) { survived(getContext(), "지우기", e); }
    } };

    private boolean deleteHeld() {
        for (int i = 0; i < presses.size(); i++) { KeyLayout.Key k = presses.valueAt(i).key; if (k != null && k.code.equals(KeyLayout.DEL)) return true; }
        return false;
    }

    @Override public boolean onTouchEvent(MotionEvent event) {
        try { return touched(event); }
        catch (RuntimeException e) { presses.clear(); main.removeCallbacksAndMessages(null); survived(getContext(), "손가락", e); return true; }
    }

    private boolean touched(MotionEvent event) {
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
        if (panel != null) {
            p.strip = "#panel"; presses.put(id, p);
            Hit hit = hitAt(x, y);
            if (hit != null && hit.repeats) { hit.run.run(); main.postDelayed(() -> repeatHit(id, hit), 420); }
            if (haptic && hit != null) buzz();
            invalidate();
            return;
        }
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
            trace(String.format(java.util.Locale.ROOT, "배치 %s · 폭 %ddp · 키 크기 %.2f · 높이 %.2f · 여백 왼 %ddp 오른 %ddp · 손버릇 왼 %+.0f%%,%+.0f%% 오른 %+.0f%%,%+.0f%%", mode, Math.round(getWidth() / density), scale,
                KeyboardSettings.tall(getContext()), KeyboardSettings.padShown(getContext(), true, mode), KeyboardSettings.padShown(getContext(), false, mode), touch.dx[0] * 100, touch.dy[0] * 100, touch.dx[1] * 100, touch.dy[1] * 100));
        }
        if (tracing()) trace(dev.jun.gyeot.core.KeyTrace.down(p.finger, others, x, y, touch.lastRaw, touch.lastShifted, p.key, touch.lastBoundary, touch.lastDead, layout));
        if (p.key == null) return;
        presses.put(id, p);
        if (haptic) buzz();
        switch (p.key.code) {
            case KeyLayout.DEL -> { pendingKey = null; keys.delete(); main.postDelayed(repeat, 420); }
            case KeyLayout.SHIFT -> { keys.key(p.key); presses.remove(id); }
            case KeyLayout.LANG -> main.postDelayed(() -> { try { Press held = presses.get(id); if (held == p) { p.longFired = true; keys.pickKeyboard(); } } catch (RuntimeException e) { survived(getContext(), "자판 고르기", e); } }, 480);
            default -> { }
        }
        invalidate();
    }

    private void up(int id, float x, float y) {
        Press p = presses.get(id);
        if (p == null) return;
        presses.remove(id);
        if ("#panel".equals(p.strip)) {
            Hit start = hitAt(p.x, p.y), end = hitAt(x, y);
            if (start != null && start == end && !start.repeats) start.run.run();
        } else if (p.strip != null) {
            if (!p.strip.isEmpty() && p.strip.equals(stripAt(x, y))) {
                if (p.strip.equals("clip") || p.strip.equals("emoji")) open(p.strip.equals(panel) ? null : p.strip);
                else keys.toolbar(p.strip);
            }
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

    // ── 이모지·클립보드 판(키 자리에) ──────────────────────────────────────

    /** 열린 판: null(키), "emoji", "clip". */
    private String panel;
    private int page, emojiGroup = -1;
    private List<String> clipList = new ArrayList<>();
    /** 최근 쓴 이모지(메모리에만). */
    private static final List<String> recentEmoji = new ArrayList<>();
    private static final class Hit { final RectF r; final Runnable run; final boolean repeats; Hit(RectF r, Runnable run, boolean repeats) { this.r = r; this.run = run; this.repeats = repeats; } }
    private final List<Hit> hits = new ArrayList<>();

    void open(String which) {
        panel = which; page = 0;
        if ("clip".equals(which)) clipList = keys.clips();
        if ("emoji".equals(which) && emojiGroup < 0) emojiGroup = recentEmoji.isEmpty() ? 1 : 0;
        invalidate();
    }
    /** 판을 닫는다(새 입력창·키보드로). */
    void closePanel() { if (panel != null) { panel = null; invalidate(); } }
    /** 클립보드가 바뀜(서비스가 부른다). */
    void clipsChanged() { if ("clip".equals(panel)) { clipList = keys.clips(); invalidate(); } }
    String panel() { return panel; }

    private Hit hitAt(float x, float y) {
        for (Hit h : hits) if (h.r.contains(x, y)) return h;
        return null;
    }
    private void repeatHit(int id, Hit hit) {
        try {
            Press held = presses.get(id);
            if (held == null || hitAt(held.x, held.y) != hit) return;
            hit.run.run();
            main.postDelayed(() -> repeatHit(id, hit), 55);
        } catch (RuntimeException e) { survived(getContext(), "판 지우기", e); }
    }
    private void hit(float l, float t, float r, float b, Runnable run) { hits.add(new Hit(new RectF(l, t, r, b), run, false)); }

    private void drawPanel(Canvas canvas, boolean dark, int text, int muted, int letter, int function, int accent) {
        hits.clear();
        float top = stripHeight(), bottom = getHeight() - bottomInset - 3 * density, w = getWidth();
        float side = Math.max(8 * density, Math.min(KeyboardSettings.padShown(getContext(), true, mode), 60) * density);
        float sideR = Math.max(8 * density, Math.min(KeyboardSettings.padShown(getContext(), false, mode), 60) * density);
        float barH = 44 * density, barTop = bottom - barH;
        // 아래 줄: 키보드로 · ‹ · 쪽 · › · (⌫ 또는 모두 지우기)
        int pages = 1;
        float areaTop = top, areaBottom = barTop - 4 * density;
        if ("emoji".equals(panel)) {
            float tabH = 40 * density;
            int tabs = Emojis.GROUPS.length + 1;
            float tw = (w - side - sideR) / tabs;
            for (int i = 0; i < tabs; i++) {
                float l = side + i * tw;
                String label = i == 0 ? "🕘" : Emojis.GROUPS[i - 1][0];
                if (i == emojiGroup) { paint.setColor(function); box.set(l + 2 * density, top + 3 * density, l + tw - 2 * density, top + tabH - 3 * density); canvas.drawRoundRect(box, 8 * density, 8 * density, paint); }
                paint.setTextSize(19 * density); paint.setTextAlign(Paint.Align.CENTER); paint.setColor(text);
                canvas.drawText(label, l + tw / 2, top + tabH / 2 - (paint.descent() + paint.ascent()) / 2, paint);
                final int g = i;
                hit(l, top, l + tw, top + tabH, () -> { emojiGroup = g; page = 0; invalidate(); });
            }
            areaTop = top + tabH + 2 * density;
            List<String> list = emojiGroup == 0 ? new ArrayList<>(recentEmoji) : Emojis.of(emojiGroup - 1);
            float cell = 46 * density;
            int cols = Math.max(1, (int) ((w - side - sideR) / cell)), rows = Math.max(1, (int) ((areaBottom - areaTop) / cell));
            float cw = (w - side - sideR) / cols, ch = (areaBottom - areaTop) / rows;
            int per = cols * rows;
            pages = Math.max(1, (list.size() + per - 1) / per);
            page = Math.min(page, pages - 1);
            if (list.isEmpty()) {
                paint.setTextSize(14 * density); paint.setColor(muted);
                canvas.drawText("최근 쓴 이모지가 여기 모여요", w / 2, (areaTop + areaBottom) / 2, paint);
            }
            paint.setTextSize(Math.min(28 * density, ch * 0.62f));
            for (int i = page * per; i < Math.min(list.size(), (page + 1) * per); i++) {
                int at = i - page * per;
                float l = side + (at % cols) * cw, t = areaTop + (at / cols) * ch;
                String e = list.get(i);
                paint.setColor(text);
                canvas.drawText(e, l + cw / 2, t + ch / 2 - (paint.descent() + paint.ascent()) / 2, paint);
                hit(l, t, l + cw, t + ch, () -> { keys.paste(e); Emojis.used(recentEmoji, e); if (emojiGroup == 0) invalidate(); });
            }
        } else {
            List<String> list = clipList;
            float gap = 6 * density, cardH = 54 * density;
            // 맨 위 한 줄: 지금 복사된 글을 입력창 앱이 붙인다(자판이 클립보드를 못 읽어도 된다).
            float rowH = 40 * density;
            box.set(side, top + gap, w - sideR, top + gap + rowH);
            paint.setColor(function); canvas.drawRoundRect(box, 9 * density, 9 * density, paint);
            paint.setTextSize(14 * density); paint.setColor(text); paint.setTextAlign(Paint.Align.CENTER);
            canvas.drawText("지금 복사된 글 붙여넣기", box.centerX(), box.centerY() - (paint.descent() + paint.ascent()) / 2, paint);
            hit(side, top + gap, w - sideR, top + gap + rowH, () -> { keys.pasteSystem(); open(null); });
            areaTop = top + gap + rowH;
            int cols = w / density >= 600 ? 3 : 2, rows = Math.max(1, (int) ((areaBottom - areaTop - gap) / (cardH + gap)));
            float cw = (w - side - sideR - gap * (cols - 1)) / cols;
            int per = cols * rows;
            pages = Math.max(1, (list.size() + per - 1) / per);
            page = Math.min(page, pages - 1);
            if (list.isEmpty()) {
                paint.setTextSize(14 * density); paint.setColor(muted); paint.setTextAlign(Paint.Align.CENTER);
                String why = keys.clipWhy();
                canvas.drawText(why == null ? "복사한 글이 여기 쌓여요" : why, w / 2, (areaTop + areaBottom) / 2 - 8 * density, paint);
                paint.setTextSize(12 * density);
                canvas.drawText(why == null ? "복사한 글만 · 오른쪽 핀을 누르면 지울 때까지 남아요" : "위의 '지금 복사된 글 붙여넣기'는 그래도 돼요", w / 2, (areaTop + areaBottom) / 2 + 14 * density, paint);
            }
            for (int i = page * per; i < Math.min(list.size(), (page + 1) * per); i++) {
                int at = i - page * per;
                float l = side + (at % cols) * (cw + gap), t = areaTop + gap + (at / cols) * (cardH + gap);
                box.set(l, t, l + cw, t + cardH);
                paint.setColor(letter); canvas.drawRoundRect(box, 9 * density, 9 * density, paint);
                String clip = list.get(i);
                paint.setTextSize(13.5f * density); paint.setColor(text); paint.setTextAlign(Paint.Align.LEFT);
                String one = ClipHistory.shown(clip, 200);
                boolean pinnedClip = keys.clipPinned(clip);
                float pinW = 34 * density, inner = cw - 20 * density - pinW;
                int n1 = paint.breakText(one, true, inner, null);
                String line1 = one.substring(0, n1), rest = one.substring(n1).trim();
                canvas.drawText(line1, l + 10 * density, t + 22 * density, paint);
                if (!rest.isEmpty()) {
                    int n2 = paint.breakText(rest, true, inner - paint.measureText("…"), null);
                    String line2 = n2 < rest.length() ? rest.substring(0, n2) + "…" : rest;
                    canvas.drawText(line2, l + 10 * density, t + 42 * density, paint);
                }
                // 오른쪽 핀: 누르면 고정·풀기(카드의 나머지는 붙여넣기). 핀 칸을 먼저 둬야 hitAt이 그것을 먼저 찾는다.
                drawPinIcon(canvas, l + cw - pinW / 2 - 2 * density, t + cardH / 2, 16 * density, pinnedClip ? accent : muted, pinnedClip);
                hit(l + cw - pinW - 4 * density, t, l + cw, t + cardH, () -> { keys.pinClip(clip, !pinnedClip); clipList = keys.clips(); invalidate(); });
                hit(l, t, l + cw, t + cardH, () -> { keys.paste(clip); open(null); });
            }
        }
        // 아래 줄
        paint.setTextAlign(Paint.Align.CENTER);
        float bw = Math.min(110 * density, (w - side - sideR) / 5);
        float y = barTop + 4 * density, yb = bottom;
        String back = backLabel == null || backLabel.isEmpty() ? "가" : backLabel;
        drawBarKey(canvas, side, y, side + bw, yb, back.equals("가") ? "가" : "ABC", function, text);
        hit(side, y, side + bw, yb, () -> open(null));
        float mid = w / 2;
        if (pages > 1) {
            drawBarKey(canvas, mid - bw * 1.5f, y, mid - bw * 0.5f, yb, "‹", function, text);
            hit(mid - bw * 1.5f, y, mid - bw * 0.5f, yb, () -> { page = Math.max(0, page - 1); invalidate(); });
            drawBarKey(canvas, mid + bw * 0.5f, y, mid + bw * 1.5f, yb, "›", function, text);
            final int last = pages - 1;
            hit(mid + bw * 0.5f, y, mid + bw * 1.5f, yb, () -> { page = Math.min(last, page + 1); invalidate(); });
            paint.setTextSize(13 * density); paint.setColor(muted);
            canvas.drawText((page + 1) + " / " + pages, mid, (y + yb) / 2 - (paint.descent() + paint.ascent()) / 2, paint);
        }
        float rl = w - sideR - bw;
        if ("emoji".equals(panel)) {
            drawBarKey(canvas, rl, y, w - sideR, yb, "⌫", function, text);
            hits.add(new Hit(new RectF(rl, y, w - sideR, yb), keys::delete, true));
        } else if (!clipList.isEmpty()) {
            drawBarKey(canvas, rl, y, w - sideR, yb, "모두 지우기", function, muted);
            hit(rl, y, w - sideR, yb, () -> { keys.forgetClip(null); clipList = keys.clips(); page = 0; invalidate(); });
        }
    }

    private void drawBarKey(Canvas canvas, float l, float t, float r, float b, String label, int fill, int color) {
        box.set(l + 2 * density, t, r - 2 * density, b - 2 * density);
        paint.setColor(fill); canvas.drawRoundRect(box, 8 * density, 8 * density, paint);
        paint.setTextSize((label.length() > 3 ? 13 : 17) * density); paint.setColor(color); paint.setTextAlign(Paint.Align.CENTER);
        canvas.drawText(label, box.centerX(), box.centerY() - (paint.descent() + paint.ascent()) / 2, paint);
    }
}
