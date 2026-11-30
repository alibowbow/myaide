package dev.jun.gyeot;

import android.app.Activity;
import android.content.Intent;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.os.Looper;
import android.view.View;
import android.view.ViewGroup;
import android.widget.TextView;
import java.io.File;
import java.io.FileOutputStream;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.function.Predicate;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;
import org.robolectric.annotation.GraphicsMode;
import static org.junit.Assert.*;
import static org.robolectric.Shadows.shadowOf;

/**
 * 타입캐스트's row shows what Typecast's dashboard shows, counted from the 26th (준, with "월 정기 크레딧: 4,179 크레딧 사용 /
 * 15,000 크레딧 기본 제공": "타입캐스트는 26일 기준으로 카운팅해야지"). The app showed only the characters it had counted on this
 * phone; opening 사용량 now asks Typecast (GET /v1/users/me/subscription, a fake answer here) and shows its number, which each
 * sentence is checked against; when Typecast does not answer, the phone's own count is shown and said to be the phone's.
 */
@RunWith(RobolectricTestRunner.class)
@Config(sdk=35, application=GyeotApp.class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
public class TypecastUsageTests {
    static final String DASHBOARD = "{\"plan\":\"free\",\"limits\":{\"concurrency_limit\":2,\"custom_voice_slot\":0},"
        + "\"credits\":{\"plan_credits\":15000,\"used_credits\":4179},\"professional_clone_generations\":{\"plan_generations\":0,\"used_generations\":0}}";

    private static View find(View view, Predicate<View> match) {
        if (match.test(view)) return view;
        if (view instanceof ViewGroup g) for (int i = 0; i < g.getChildCount(); i++) { View c = find(g.getChildAt(i), match); if (c != null) return c; }
        return null;
    }
    private static TextView starting(View root, String start) { return (TextView) find(root, x -> x instanceof TextView t && x.isShown() && t.getText().toString().startsWith(start)); }
    private static TextView having(View root, String part) { return (TextView) find(root, x -> x instanceof TextView t && x.isShown() && t.getText().toString().contains(part)); }
    private static void settle(Activity a) {
        View d = a.getWindow().getDecorView(); var m = d.getResources().getDisplayMetrics();
        for (int i = 0; i < 3; i++) {
            d.measure(View.MeasureSpec.makeMeasureSpec(m.widthPixels, View.MeasureSpec.EXACTLY), View.MeasureSpec.makeMeasureSpec(m.heightPixels, View.MeasureSpec.EXACTLY));
            d.layout(0, 0, d.getMeasuredWidth(), d.getMeasuredHeight()); shadowOf(Looper.getMainLooper()).idle();
        }
    }
    /** Until the page shows text starting with start (Typecast is asked on its own thread, the page read on another), 5 s at most. */
    private static TextView await(Activity a, String start) throws Exception {
        for (int i = 0; i < 250; i++) {
            shadowOf(Looper.getMainLooper()).idleFor(java.time.Duration.ofMillis(120)); settle(a);
            TextView t = starting(a.getWindow().getDecorView(), start); if (t != null) return t;
            Thread.sleep(20);
        }
        return null;
    }
    private static void shot(Activity a, String name) throws Exception {
        View decor = a.getWindow().getDecorView(); settle(a);
        Bitmap b = Bitmap.createBitmap(decor.getWidth(), decor.getHeight(), Bitmap.Config.ARGB_8888);
        Canvas c = new Canvas(b); c.drawColor(Ui.BG); decor.draw(c);
        File dir = new File(System.getProperty("ui.output", "build/ui-verification")); dir.mkdirs();
        try (FileOutputStream out = new FileOutputStream(new File(dir, name + ".png"))) { b.compress(Bitmap.CompressFormat.PNG, 100, out); }
    }
    /**
     * A Typecast key on the phone (sealed: the fake answer does not need it) and 321 credits the phone counted itself earlier
     * this month (kept, not just sent: what was sent in the minutes before asking stays added, TypecastUsageRegression).
     */
    private static AppStore connected() {
        GyeotApp app = (GyeotApp) org.robolectric.RuntimeEnvironment.getApplication();
        app.getSharedPreferences("secret", android.content.Context.MODE_PRIVATE).edit().putString(SecretStore.TYPECAST, "iv:sealed").commit();
        app.getSharedPreferences("settings", android.content.Context.MODE_PRIVATE).edit()
            .putString("typecastMonth", dev.jun.gyeot.core.TypecastCycle.key(java.time.LocalDate.now())).putInt("typecastUsed", 321).commit();
        AppStore store = app.store();
        assertEquals("the phone's own count", 321, store.typecast.own());
        return store;
    }
    private static Activity usage() { return Robolectric.buildActivity(MainActivity.class, new Intent().putExtra(MainActivity.SETTINGS_PAGE, "usage")).setup().get(); }
    private static View row(TextView title) { View row = title; while (!(row instanceof Ui.ListRow) && row.getParent() instanceof View p) row = p; return row; }

    @Test @Config(qualifiers="w411dp-h891dp-xxhdpi") public void showsTypecastsOwnCount() throws Exception {
        AtomicInteger asked = new AtomicInteger();
        TypecastAccount.Subscription before = TypecastAccount.subscription;
        TypecastAccount.subscription = key -> { asked.incrementAndGet(); return DASHBOARD; };
        try {
            AppStore store = connected();
            Activity a = usage();
            TextView amount = await(a, "4,179 / 15,000 크레딧");
            assertNotNull("opening 사용량 asks Typecast and shows its number, not the 321 the phone counted", amount);
            String renews = dev.jun.gyeot.core.TypecastCycle.renewsWords(java.time.LocalDate.now()) + " 갱신";
            TextView detail = having(a.getWindow().getDecorView(), "타입캐스트에서 방금 확인");
            assertNotNull("whose number it is, and when it was asked", detail);
            assertTrue("when it fills again (the 26th): " + detail.getText(), detail.getText().toString().startsWith(renews));
            assertEquals("asked once", 1, asked.get());
            float dp = a.getResources().getDisplayMetrics().density;
            assertTrue("a compact row: " + row(amount).getHeight() / dp + "dp", row(amount).getHeight() / dp <= 80);
            shot(a, "usage-typecast-credits");
            // Each sentence is checked against Typecast's number (BuddyVoice, VoicePresets).
            assertTrue("what is left fits", store.typecast.fits(15_000 - 4_179));
            assertFalse("one more does not", store.typecast.fits(15_000 - 4_179 + 1));
            // At most once a minute: the page opened again does not ask again.
            UsageUi.check(store, false, store::changed);
            Activity again = usage(); assertNotNull(await(again, "4,179 / 15,000 크레딧"));
            assertEquals("not asked twice in a minute", 1, asked.get());
            // What 퍼레 says after asking is added until Typecast is asked again.
            store.typecast.count(100); store.changed();
            assertNotNull("Typecast's number and the 100 sent after it", await(again, "4,279 / 15,000 크레딧"));
            assertNotNull("and the row says so", having(again.getWindow().getDecorView(), "+ 이 폰 100"));
        } finally { TypecastAccount.subscription = before; }
    }

    @Test @Config(qualifiers="w411dp-h891dp-xxhdpi") public void saysWhenTypecastDidNotAnswer() throws Exception {
        TypecastAccount.Subscription before = TypecastAccount.subscription;
        TypecastAccount.subscription = key -> { throw new IllegalStateException(dev.jun.gyeot.core.TypecastUsage.refused(401)); };
        try {
            AppStore store = connected();
            Activity a = usage();
            TextView why = null;
            for (int i = 0; i < 250 && why == null; i++) { shadowOf(Looper.getMainLooper()).idleFor(java.time.Duration.ofMillis(120)); settle(a); why = having(a.getWindow().getDecorView(), "타입캐스트 확인 못 함"); Thread.sleep(20); }
            assertNotNull("why Typecast's number is not shown", why);
            assertTrue(why.getText().toString(), why.getText().toString().contains("키를 받지 않았어요(HTTP 401)"));
            java.time.LocalDate start = dev.jun.gyeot.core.TypecastCycle.start(java.time.LocalDate.now());
            assertTrue("the phone's own count, since the 26th: " + why.getText(), why.getText().toString().contains("이 폰에서 센 값(" + start.getMonthValue() + "월 26일부터)"));
            assertNotNull("the phone's count, in credits", starting(a.getWindow().getDecorView(), "321 / 15,000 크레딧"));
            assertEquals(321, store.typecast.used());
            shot(a, "usage-typecast-own-count");
        } finally { TypecastAccount.subscription = before; }
    }

    /** 설정 → 타입캐스트 shows the same row, and asks Typecast too. */
    @Test @Config(qualifiers="w411dp-h891dp-xxhdpi") public void typecastPageShowsTheSameRow() throws Exception {
        TypecastAccount.Subscription before = TypecastAccount.subscription;
        TypecastAccount.subscription = key -> DASHBOARD;
        try {
            connected();
            Activity a = Robolectric.buildActivity(MainActivity.class, new Intent().putExtra(MainActivity.SETTINGS_PAGE, "typecast")).setup().get();
            assertNotNull("Typecast's number on its own page", await(a, "4,179 / 15,000 크레딧"));
            assertNotNull(having(a.getWindow().getDecorView(), "타입캐스트에서 방금 확인"));
            shot(a, "typecast-page-credits");
        } finally { TypecastAccount.subscription = before; }
    }
}
