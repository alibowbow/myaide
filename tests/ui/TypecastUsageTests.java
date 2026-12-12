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
            // The 321 were counted by an earlier version (준's phone began this month's count with the update after the 26th):
            // it is not said to run from the 26th (TypecastUsageRegression.since).
            assertFalse("not claimed to be counted from the 26th: " + why.getText(), why.getText().toString().contains("26일부터"));
            assertTrue("the phone's own count, which may miss days: " + why.getText(), why.getText().toString().contains("이 폰에서 센 값(빠진 날이 있을 수 있음)"));
            assertNotNull("the phone's count, in credits", starting(a.getWindow().getDecorView(), "321 / 15,000 크레딧"));
            assertEquals(321, store.typecast.used());
            shot(a, "usage-typecast-own-count");
        } finally { TypecastAccount.subscription = before; }
    }

    /** Until done holds, 5 s at most (Typecast is asked on its own thread). */
    private static void until(java.util.function.BooleanSupplier done, String why) throws Exception {
        for (int i = 0; i < 250 && !done.getAsBoolean(); i++) { shadowOf(Looper.getMainLooper()).idle(); Thread.sleep(20); }
        assertTrue(why, done.getAsBoolean());
    }
    /** What a one-line TextView shows before its "…". */
    private static String shown(TextView t) {
        android.text.Layout l = t.getLayout(); String all = t.getText().toString();
        if (l == null || l.getLineCount() == 0) return all;
        int cut = l.getEllipsisCount(0) > 0 ? l.getEllipsisStart(0) : l.getLineEnd(0);
        return all.substring(0, Math.min(all.length(), cut));
    }
    private static long answeredAt(TypecastAccount t) { dev.jun.gyeot.core.TypecastUsage.Reading r = t.reading(); return r == null ? 0 : r.at(); }

    /**
     * The ask after speaking is not lost when 사용량 opened a little after 퍼레 spoke (검토: the planned ask came 59.5 s after
     * that ask, was not due, and nothing asked again, so the last sentences stayed added on top of Typecast's number).
     */
    @Test public void theAskAfterSpeakingIsNotLost() throws Exception {
        AtomicInteger asked = new AtomicInteger(); java.util.concurrent.atomic.AtomicReference<String> answer = new java.util.concurrent.atomic.AtomicReference<>(DASHBOARD);
        TypecastAccount.Subscription before = TypecastAccount.subscription; java.util.function.LongSupplier clock = TypecastAccount.clock;
        long t0 = System.currentTimeMillis(); java.util.concurrent.atomic.AtomicLong now = new java.util.concurrent.atomic.AtomicLong(t0);
        TypecastAccount.subscription = key -> { asked.incrementAndGet(); return answer.get(); }; TypecastAccount.clock = now::get;
        TypecastAccount t = null;
        try {
            t = connected().typecast;
            t.count(65); // 퍼레's last sentence, at T
            now.set(t0 + 90_500); t.refresh(false); // 사용량 opens at T + 90.5 s
            TypecastAccount account = t;
            until(() -> answeredAt(account) == t0 + 90_500, "asked as 사용량 opened");
            assertEquals("the 65 Typecast may not have counted yet stay added", 4179 + 65, t.used());
            answer.set(DASHBOARD.replace("4179", "4244")); // Typecast counts them meanwhile
            now.set(t0 + 150_000); t.settleNow(); // the ask planned after speaking: 59.5 s after the last one
            assertTrue("asked now, or planned for once it may ask: planned " + (t.settleWhen - t0), asked.get() == 2 || t.settleWhen > now.get());
            now.set(Math.max(t.settleWhen, now.get())); t.settleNow();
            until(() -> answeredAt(account) >= t0 + 150_000 && account.settleWhen == -1, "asked once the last sentence settled, nothing more planned: " + t.settleWhen);
            assertEquals("Typecast's number alone: nothing added twice", 4244, t.used());
        } finally { TypecastAccount.subscription = before; TypecastAccount.clock = clock; if (t != null) t.remove(); }
    }

    /** An ask after speaking that failed (no network, 429) is tried again later, until the last sentences settle. */
    @Test public void aFailedAskAfterSpeakingIsTriedAgain() throws Exception {
        AtomicInteger asked = new AtomicInteger();
        TypecastAccount.Subscription before = TypecastAccount.subscription; java.util.function.LongSupplier clock = TypecastAccount.clock;
        long t0 = System.currentTimeMillis(); java.util.concurrent.atomic.AtomicLong now = new java.util.concurrent.atomic.AtomicLong(t0);
        TypecastAccount.subscription = key -> { if (asked.incrementAndGet() == 1) throw new java.io.IOException("offline"); return DASHBOARD.replace("4179", "4244"); };
        TypecastAccount.clock = now::get;
        TypecastAccount t = null;
        try {
            t = connected().typecast; TypecastAccount account = t;
            t.count(65);
            now.set(t0 + 150_000); t.settleNow();
            until(() -> !account.problem().isBlank() && account.settleWhen > now.get(), "the ask after speaking failed and is tried again later: planned " + (t.settleWhen - t0));
            assertEquals("the phone's count meanwhile", 386, t.used());
            now.set(t.settleWhen); t.settleNow();
            until(() -> answeredAt(account) == now.get() && account.settleWhen == -1, "asked again, and settled");
            assertEquals(4244, t.used());
        } finally { TypecastAccount.subscription = before; TypecastAccount.clock = clock; if (t != null) t.remove(); }
    }

    /** 설정 → 타입캐스트's "방금 확인" ages while the page stays open (검토: it said "방금" for an answer fifteen minutes old). */
    @Test @Config(qualifiers="w411dp-h891dp-xxhdpi") public void typecastPageSaysHowOld() throws Exception {
        TypecastAccount.Subscription before = TypecastAccount.subscription; java.util.function.LongSupplier clock = TypecastAccount.clock;
        java.util.concurrent.atomic.AtomicLong now = new java.util.concurrent.atomic.AtomicLong(System.currentTimeMillis());
        TypecastAccount.subscription = key -> DASHBOARD; TypecastAccount.clock = now::get;
        try {
            connected();
            Activity a = Robolectric.buildActivity(MainActivity.class, new Intent().putExtra(MainActivity.SETTINGS_PAGE, "typecast")).setup().get();
            assertNotNull(await(a, "4,179 / 15,000 크레딧"));
            assertNotNull(having(a.getWindow().getDecorView(), "타입캐스트에서 방금 확인"));
            now.addAndGet(3 * 60_000 + 5_000); // 준 leaves the page open and checks the dashboard
            shadowOf(Looper.getMainLooper()).idleFor(java.time.Duration.ofSeconds(61)); settle(a);
            TextView line = having(a.getWindow().getDecorView(), " 갱신(");
            assertNotNull("the answer's age moves on: " + (line == null ? "" : line.getText()), having(a.getWindow().getDecorView(), "타입캐스트에서 3분 전 확인"));
        } finally { TypecastAccount.subscription = before; TypecastAccount.clock = clock; }
    }

    /**
     * 설정's list row says whose number it is (검토: it showed "321 / 15,000 크레딧" bare, the phone's count, while the dashboard
     * said 4,179), and opening 설정 asks Typecast (a minute apart) so the row comes to show its number.
     */
    @Test @Config(qualifiers="w411dp-h891dp-xxhdpi") public void settingsListSaysWhoseNumber() throws Exception {
        AtomicInteger asked = new AtomicInteger();
        TypecastAccount.Subscription before = TypecastAccount.subscription; java.util.function.LongSupplier clock = TypecastAccount.clock;
        java.util.concurrent.atomic.AtomicLong now = new java.util.concurrent.atomic.AtomicLong(System.currentTimeMillis());
        TypecastAccount.subscription = key -> { if (asked.incrementAndGet() == 1) throw new java.io.IOException("offline"); return DASHBOARD; };
        TypecastAccount.clock = now::get;
        try {
            connected();
            Activity a = Robolectric.buildActivity(MainActivity.class, new Intent().putExtra("tab", 2)).setup().get();
            TextView own = null;
            for (int i = 0; i < 250 && (own == null || !own.getText().toString().contains("이 폰에서 센 값")); i++) {
                shadowOf(Looper.getMainLooper()).idleFor(java.time.Duration.ofMillis(120)); settle(a); own = starting(a.getWindow().getDecorView(), "321 / 15,000 크레딧 · "); Thread.sleep(20);
            }
            assertNotNull("the phone's count, said to be the phone's", own);
            assertTrue("whose number, in the line's visible part: " + own.getText(), shown(own).contains("321 / 15,000 크레딧 · 이 폰에서 센 값"));
            assertEquals("asked as 설정 opened", 1, asked.get());
            now.addAndGet(61_000);
            Activity b = Robolectric.buildActivity(MainActivity.class, new Intent().putExtra("tab", 2)).setup().get();
            TextView typecasts = await(b, "4,179 / 15,000 크레딧 · 타입캐스트");
            assertNotNull("Typecast's number once it answers", typecasts);
            settle(b);
            assertTrue("Typecast's, just asked, in the line's visible part: " + shown(typecasts), shown(typecasts).contains("4,179 / 15,000 크레딧 · 타입캐스트 방금"));
            // The row in view for the screenshot: the page's scroll moved to it.
            int top = 0; View at = row(typecasts);
            while (at != null && !(at instanceof android.widget.ScrollView)) { top += at.getTop(); at = at.getParent() instanceof View p ? p : null; }
            if (at != null) at.scrollTo(0, Math.max(0, top - at.getHeight() / 2));
            shot(b, "settings-typecast-row");
            float dp = b.getResources().getDisplayMetrics().density;
            assertTrue("a compact row: " + row(typecasts).getHeight() / dp + "dp", row(typecasts).getHeight() / dp <= 80);
        } finally { TypecastAccount.subscription = before; TypecastAccount.clock = clock; }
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
