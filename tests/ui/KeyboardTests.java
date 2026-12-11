package dev.jun.gyeot;

import android.app.Activity;
import android.content.Intent;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.os.Looper;
import android.os.SystemClock;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewGroup;
import android.widget.TextView;
import dev.jun.gyeot.core.Hangul;
import dev.jun.gyeot.core.KeyLayout;
import java.io.File;
import java.io.FileOutputStream;
import java.util.ArrayList;
import java.util.List;
import java.util.function.Predicate;
import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.annotation.Config;
import org.robolectric.annotation.GraphicsMode;
import static org.junit.Assert.*;
import static org.robolectric.Shadows.shadowOf;

/**
 * 들퍼레 자판: 설정 → 휴대폰 → 들퍼레 자판 쪽(켜기·바꾸기·배치·크기·진동·손버릇)이 폰 폭에 그려지고, 자판 화면(KeyboardView)이
 * 폰에서는 화면 가득, 펼친 폴드에서는 나눔(자음 왼쪽·모음 오른쪽)으로 그려지며, 손가락으로 친 키가 차례대로 들어간다.
 */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = 35, application = GyeotApp.class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
public class KeyboardTests {
    private GyeotApp app;

    @Before public void setUp() {
        app = (GyeotApp) RuntimeEnvironment.getApplication();
        KeyboardSettings.prefs(app).edit().clear().commit();
    }

    @Test @Config(qualifiers = "w411dp-h891dp") public void theSettingsPageFitsThePhone() throws Exception {
        Activity a = Robolectric.buildActivity(MainActivity.class, new Intent().putExtra(MainActivity.SETTINGS_PAGE, KeyboardSettings.PAGE)).setup().get();
        settle(a.getWindow().getDecorView());
        View decor = a.getWindow().getDecorView();
        assertNotNull("켜기", text(decor, "자판 켜기"));
        assertNotNull("바꾸기", text(decor, "들퍼레 자판으로 바꾸기"));
        assertNotNull("배치", text(decor, "넓은 화면 배치"));
        assertNotNull("크기", text(decor, "키 크기"));
        float d = a.getResources().getDisplayMetrics().density;
        View row = clickable(text(decor, "자판 켜기"));
        assertTrue("a list row: " + row.getHeight() / d, row.getHeight() <= Math.round(72 * d));
        shot(decor, "keyboard_page");
    }

    @Test @Config(qualifiers = "w411dp-h891dp") public void onThePhoneTheKeysFillTheWidth() throws Exception {
        Typed typed = new Typed();
        KeyboardView view = keyboard(typed);
        float d = app.getResources().getDisplayMetrics().density;
        assertTrue("five rows and the strip fit under half the screen: " + view.getHeight() / d, view.getHeight() < app.getResources().getDisplayMetrics().heightPixels / 2);
        tap(view, "ㄱ"); tap(view, "ㅏ"); tap(view, "ㄴ");
        assertEquals(List.of("ㄱ", "ㅏ", "ㄴ"), typed.codes);
        shot(view, "keyboard_phone");
    }

    @Test @Config(qualifiers = "w884dp-h1000dp") public void onTheUnfoldedFoldConsonantsAreLeftAndVowelsRight() throws Exception {
        Typed typed = new Typed();
        KeyboardView view = keyboard(typed);
        float middle = view.getWidth() / 2f;
        assertTrue("ㄱ on the left thumb", center(view, "ㄱ")[0] < middle);
        assertTrue("ㅏ on the right thumb", center(view, "ㅏ")[0] > middle);
        tap(view, "ㅎ"); tap(view, "ㅏ"); tap(view, "ㄴ");
        assertEquals(List.of("ㅎ", "ㅏ", "ㄴ"), typed.codes);
        shot(view, "keyboard_fold");
    }

    // ── helpers ──

    private static final class Typed implements KeyboardView.Keys {
        final List<String> codes = new ArrayList<>(); final Hangul hangul = new Hangul();
        @Override public void key(KeyLayout.Key key) { codes.add(key.code); if (Hangul.isJamo(key.code.charAt(0))) hangul.type(key.code.charAt(0)); }
        @Override public void delete() { hangul.backspace(); }
        @Override public Hangul.Expect expects() { return hangul.expects(); }
        @Override public void toolbar(String action) {}
        @Override public void pickKeyboard() {}
    }

    private KeyboardView keyboard(Typed typed) {
        KeyboardView view = new KeyboardView(app, typed);
        view.show(KeyLayout.Sheet.HANGUL, false, "⏎", "가", "한국어");
        var m = app.getResources().getDisplayMetrics();
        view.measure(View.MeasureSpec.makeMeasureSpec(m.widthPixels, View.MeasureSpec.EXACTLY), View.MeasureSpec.makeMeasureSpec(m.heightPixels, View.MeasureSpec.AT_MOST));
        view.layout(0, 0, view.getMeasuredWidth(), view.getMeasuredHeight());
        Bitmap b = Bitmap.createBitmap(view.getWidth(), view.getHeight(), Bitmap.Config.ARGB_8888);
        view.draw(new Canvas(b));
        return view;
    }

    private static float[] center(KeyboardView view, String code) {
        float d = view.getResources().getDisplayMetrics().density;
        boolean split = KeyboardSettings.mode(view.getContext(), view.getWidth(), d) == KeyLayout.Mode.SPLIT;
        List<KeyLayout.Key> keys = KeyLayout.keys(KeyLayout.Sheet.HANGUL, split);
        KeyLayout.place(keys, KeyboardSettings.mode(view.getContext(), view.getWidth(), d), view.getWidth(), view.stripHeight(), d, KeyboardSettings.scale(view.getContext()));
        for (KeyLayout.Key k : keys) if (k.code.equals(code)) return new float[]{k.centerX(), k.centerY()};
        throw new AssertionError("no key " + code);
    }

    private static void tap(KeyboardView view, String code) {
        float[] c = center(view, code);
        long t = SystemClock.uptimeMillis();
        MotionEvent down = MotionEvent.obtain(t, t, MotionEvent.ACTION_DOWN, c[0], c[1], 0);
        MotionEvent up = MotionEvent.obtain(t, t + 60, MotionEvent.ACTION_UP, c[0], c[1], 0);
        view.dispatchTouchEvent(down); view.dispatchTouchEvent(up);
        down.recycle(); up.recycle();
        shadowOf(Looper.getMainLooper()).idle();
    }

    private static View find(View view, Predicate<View> match) {
        if (match.test(view)) return view;
        if (view instanceof ViewGroup g) for (int i = 0; i < g.getChildCount(); i++) { View c = find(g.getChildAt(i), match); if (c != null) return c; }
        return null;
    }
    private static View text(View root, String start) { return find(root, x -> x instanceof TextView t && x.isShown() && t.getText().toString().startsWith(start)); }
    private static View clickable(View v) { View row = v; while (row != null && !row.isClickable() && row.getParent() instanceof View p) row = p; return row; }
    private static void settle(View d) {
        var m = d.getResources().getDisplayMetrics();
        for (int i = 0; i < 3; i++) {
            d.measure(View.MeasureSpec.makeMeasureSpec(m.widthPixels, View.MeasureSpec.EXACTLY), View.MeasureSpec.makeMeasureSpec(m.heightPixels, View.MeasureSpec.AT_MOST));
            d.layout(0, 0, d.getMeasuredWidth(), d.getMeasuredHeight()); shadowOf(Looper.getMainLooper()).idle();
        }
    }
    private static void shot(View view, String name) throws Exception {
        Bitmap b = Bitmap.createBitmap(Math.max(1, view.getWidth()), Math.max(1, view.getHeight()), Bitmap.Config.ARGB_8888);
        Canvas c = new Canvas(b); c.drawColor(Ui.BG); view.draw(c);
        File dir = new File(System.getProperty("ui.output", "build/ui-verification")); dir.mkdirs();
        try (FileOutputStream out = new FileOutputStream(new File(dir, name + ".png"))) { b.compress(Bitmap.CompressFormat.PNG, 100, out); }
    }
}
