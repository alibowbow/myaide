package dev.jun.gyeot;

import android.content.Context;
import android.graphics.Canvas;
import android.os.SystemClock;
import android.view.HapticFeedbackConstants;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewConfiguration;

/**
 * The avatar on a stage, touched as 퍼레 is (a tap: it hops and says a line; three quick taps: dizzy; rubbing the head: it
 * likes it; dragging a finger: its eyes and head follow; holding it: 음성조작 to talk with it). It runs only while it is on
 * the screen.
 */
final class LiveAvatarView extends View {
    interface Touched { void tapped(boolean head); void held(); void petted(); void dizzy(); }
    private LiveAvatarDrawable avatar;
    private Touched touched;
    private final int slop;
    private float downX, downY, lastX, lastY, travel;
    private long downAt;
    private boolean moved, longDone;
    private int taps; private long lastTap;
    private final Runnable longPress = () -> { longDone = true; performHapticFeedback(HapticFeedbackConstants.LONG_PRESS); if (touched != null) touched.held(); };

    LiveAvatarView(Context context) {
        super(context);
        slop = ViewConfiguration.get(context).getScaledTouchSlop();
        setFocusable(true); setClickable(true);
    }
    void avatar(LiveAvatarDrawable next) {
        if (avatar == next) return;
        if (avatar != null) { avatar.setCallback(null); avatar.recycle(); }
        avatar = next;
        if (avatar != null) { avatar.setCallback(this); avatar.setBounds(getPaddingLeft(), getPaddingTop(), getWidth() - getPaddingRight(), getHeight() - getPaddingBottom()); if (isAttachedToWindow() && getVisibility() == VISIBLE) avatar.start(); }
        setContentDescription(avatar == null ? "아바타 없음" : avatar.name + " 아바타. 두 번 눌러 반응을 봐요. 길게 누르면 말을 걸어요.");
        invalidate();
    }
    LiveAvatarDrawable avatar() { return avatar; }
    void onTouched(Touched t) { touched = t; }

    @Override protected boolean verifyDrawable(android.graphics.drawable.Drawable who) { return who == avatar || super.verifyDrawable(who); }
    @Override protected void onSizeChanged(int w, int h, int ow, int oh) { if (avatar != null) avatar.setBounds(getPaddingLeft(), getPaddingTop(), w - getPaddingRight(), h - getPaddingBottom()); }
    /** The room the activity leaves the avatar (above the dock and its open panel) can change with no change of size. */
    @Override public void setPadding(int left, int top, int right, int bottom) {
        boolean same = left == getPaddingLeft() && top == getPaddingTop() && right == getPaddingRight() && bottom == getPaddingBottom();
        super.setPadding(left, top, right, bottom);
        if (!same && avatar != null && getWidth() > 0) { avatar.setBounds(left, top, getWidth() - right, getHeight() - bottom); invalidate(); }
    }
    @Override protected void onAttachedToWindow() { super.onAttachedToWindow(); if (avatar != null) avatar.start(); }
    @Override protected void onDetachedFromWindow() { if (avatar != null) avatar.stop(); super.onDetachedFromWindow(); }
    @Override protected void onVisibilityChanged(View changed, int visibility) {
        super.onVisibilityChanged(changed, visibility);
        if (avatar == null) return;
        if (visibility == VISIBLE && isShown()) avatar.start(); else avatar.stop();
    }
    @Override protected void onDraw(Canvas canvas) { if (avatar != null) avatar.draw(canvas); }
    /** Frees the pictures (the screen is closing). */
    void release() { if (avatar != null) { avatar.setCallback(null); avatar.recycle(); avatar = null; } }

    @Override public boolean onTouchEvent(MotionEvent e) {
        if (avatar == null) return super.onTouchEvent(e);
        long now = SystemClock.uptimeMillis();
        float x = e.getX(), y = e.getY();
        switch (e.getActionMasked()) {
            case MotionEvent.ACTION_DOWN -> {
                downX = lastX = x; downY = lastY = y; downAt = now; moved = longDone = false; travel = 0;
                follow(x, y, true, now);
                postDelayed(longPress, ViewConfiguration.getLongPressTimeout() + 150);
                getParent().requestDisallowInterceptTouchEvent(true);
            }
            case MotionEvent.ACTION_MOVE -> {
                travel += (float) Math.hypot(x - lastX, y - lastY); lastX = x; lastY = y;
                if (!moved && Math.hypot(x - downX, y - downY) > slop) { moved = true; removeCallbacks(longPress); }
                follow(x, y, true, now);
                // rubbing back and forth on the head: it likes it (each ~3 screen-widths of rubbing once)
                if (moved && avatar.onHead(x, y) && travel > getWidth() * 0.9f) {
                    travel = 0; avatar.motion().pet(now);
                    performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK);
                    if (touched != null) touched.petted();
                }
            }
            case MotionEvent.ACTION_UP -> {
                removeCallbacks(longPress);
                follow(x, y, false, now);
                if (!moved && !longDone && avatar.onCharacter(x, y)) {
                    taps = now - lastTap < 450 ? taps + 1 : 1; lastTap = now;
                    if (taps >= 3) { taps = 0; avatar.motion().dizzy(now); if (touched != null) touched.dizzy(); }
                    else if (touched != null) touched.tapped(avatar.onHead(x, y));
                    performClick();
                }
            }
            case MotionEvent.ACTION_CANCEL -> { removeCallbacks(longPress); follow(x, y, false, now); }
            default -> {}
        }
        return true;
    }
    @Override public boolean performClick() { return super.performClick(); }
    private void follow(float x, float y, boolean down, long now) {
        float[] f = avatar.toFace(x, y);
        avatar.motion().touch(f[0], f[1], down, now);
    }
}
