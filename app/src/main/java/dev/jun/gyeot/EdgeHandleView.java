package dev.jun.gyeot;

import android.animation.ValueAnimator;
import android.content.Context;
import android.graphics.Canvas;
import android.graphics.LinearGradient;
import android.graphics.Shader;
import android.graphics.CornerPathEffect;
import android.graphics.Paint;
import android.graphics.Path;
import android.view.View;

/**
 * The edge handle's shape (EdgeButton): a flat trapezoid with rounded corners, its long side against the screen's edge and
 * its short side toward the screen. Pulled inward it stretches like melted cheese: the tip follows the finger, the middle
 * thins into a neck, and let go it springs back with a soft wobble.
 */
final class EdgeHandleView extends View {
    private final float density;
    private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG), rim = new Paint(Paint.ANTI_ALIAS_FLAG);
    /**
     * 은은한 웜 그래파이트(준, 2026-12-11: "색상을 좀 더 고급스럽고 은은하게": 전에는 반투명 테라코타 한 색): 위아래로 살짝 밝아졌다
     * 어두워지는 그라데이션, 둘레에 얇은 샴페인 골드 선(밝은 바탕에서는 몸이, 어두운 바탕에서는 선이 보인다).
     */
    private static final int TOP = 0xd9524c47, MID = 0xe03a3633, BOTTOM = 0xd92c2926, RIM_LIGHT = 0xff6e5432, RIM_DARK = 0xb3b39b74;
    private float shadedFor = -1;
    private final Path path = new Path();
    private boolean right = true;
    /** How far the tip is pulled into the screen (px), and the height the finger is at (px, -1: the middle). */
    private float pull, fingerY = -1;
    private ValueAnimator settle;

    EdgeHandleView(Context context, int color) {
        super(context);
        density = context.getResources().getDisplayMetrics().density;
        paint.setColor(color); paint.setStyle(Paint.Style.FILL); paint.setPathEffect(new CornerPathEffect(4 * density));
        rim.setStyle(Paint.Style.STROKE); rim.setStrokeWidth(Math.max(2f, 1.7f * density)); rim.setPathEffect(new CornerPathEffect(4 * density));
    }
    private float dp(float value) { return value * density; }
    @Override protected void onConfigurationChanged(android.content.res.Configuration c) { super.onConfigurationChanged(c); invalidate(); }
    void side(boolean right) { this.right = right; invalidate(); }
    float pull() { return pull; }
    /** The finger pulls the tip to this depth, at this height. */
    void pull(float depth, float y) { if (settle != null) settle.cancel(); pull = Math.max(0, depth); fingerY = y; invalidate(); }
    /** Let go: back to its flat shape with a damped wobble, like a strand of cheese snapping back. done runs at rest. */
    void release(Runnable done) {
        if (settle != null) settle.cancel();
        float from = pull;
        if (from <= 0.5f) { pull = 0; invalidate(); if (done != null) done.run(); return; }
        settle = ValueAnimator.ofFloat(0f, 1f); settle.setDuration(520);
        settle.addUpdateListener(a -> {
            float t = (float) a.getAnimatedValue();
            // A damped spring: overshoots past flat a little (the handle bulges outward), then settles.
            pull = (float) (from * Math.exp(-5.5 * t) * Math.cos(13 * t));
            invalidate();
        });
        settle.addListener(new android.animation.AnimatorListenerAdapter() {
            @Override public void onAnimationEnd(android.animation.Animator a) { pull = 0; fingerY = -1; invalidate(); if (done != null) done.run(); }
        });
        settle.start();
    }

    @Override protected void onDraw(Canvas canvas) {
        // 다른 앱 위에 따로 뜬 창이라 밑 화면 색을 알 수 없어, 폰의 라이트·다크로 진하기를 바꾼다(준: "밝은곳에선 너무 연하고 어두운 곳에선 너무 진해").
        boolean night = (android.content.res.Resources.getSystem().getConfiguration().uiMode & android.content.res.Configuration.UI_MODE_NIGHT_MASK) == android.content.res.Configuration.UI_MODE_NIGHT_YES;
        rim.setColor(night ? RIM_DARK : RIM_LIGHT);
        float w = getWidth(), h = getHeight();
        // The resting trapezoid: 76dp along the edge, 46dp on the inner side, 6dp thick, in the window's middle.
        float base = Math.min(h - dp(8), dp(76)), thick = dp(6);
        if (shadedFor != h) { shadedFor = h; paint.setShader(new LinearGradient(0, (h - base) / 2, 0, (h + base) / 2, new int[]{TOP, MID, BOTTOM}, new float[]{0f, 0.5f, 1f}, Shader.TileMode.CLAMP)); }
        float top = (h - base) / 2, bottom = top + base;
        float stretch = pull / dp(40);
        // Pulled, the tip narrows and leans toward the finger; the sides hug the edge, then reach out (a neck, like cheese).
        float tipHalf = dp(23) / (1 + stretch * 1.6f);
        float lean = fingerY < 0 ? 0 : Math.max(-base / 3, Math.min(base / 3, fingerY - h / 2)) * Math.min(1, stretch);
        float tipTop = h / 2 + lean - tipHalf, tipBottom = h / 2 + lean + tipHalf, depth = thick + pull;
        path.reset();
        // At rest the sides are straight (a plain trapezoid); pulled, they bend into a neck that hugs the edge, and the tip
        // rounds into a blob, as a strand of melted cheese does. k blends the two.
        float k = Math.min(1, stretch), ax = 0, cx = depth;
        float c1x = lerp((cx - ax) / 3, depth * 0.12f, k), c1y = lerp(top + (tipTop - top) / 3, top + (tipTop - top) * 0.85f, k);
        float c2x = lerp(2 * (cx - ax) / 3, depth * 0.7f, k), c2y = lerp(top + 2 * (tipTop - top) / 3, tipTop, k);
        path.moveTo(x(0, w), top);
        path.cubicTo(x(c1x, w), c1y, x(c2x, w), c2y, x(depth, w), tipTop);
        path.quadTo(x(depth + tipHalf * 0.9f * k, w), (tipTop + tipBottom) / 2, x(depth, w), tipBottom);
        // The lower side mirrors the upper one: from the tip back to the edge.
        float span = bottom - tipBottom;
        path.cubicTo(x(c2x, w), lerp(tipBottom + span / 3, tipBottom, k), x(c1x, w), lerp(tipBottom + 2 * span / 3, bottom - span * 0.85f, k), x(0, w), bottom);
        // 화면 가장자리 쪽 변은 닫지 않는다(그 선은 안 보이게: 준 "우변과 닿는부분 선은 없애줘").
        // 안은 투명, 테두리만(준, 2026-12-11: "음성조작바 테두리만 보이게하고 내부색상은 투명하게").
        canvas.drawPath(path, rim);
    }
    private static float lerp(float a, float b, float t) { return a + (b - a) * t; }
    private float x(float fromEdge, float w) { return right ? w - fromEdge : fromEdge; }
}
