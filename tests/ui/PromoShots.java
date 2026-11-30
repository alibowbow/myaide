package dev.jun.gyeot;

import android.app.Activity;
import android.app.Dialog;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.os.Looper;
import android.view.View;
import android.view.ViewGroup;
import android.widget.TextView;
import java.io.File;
import java.io.FileOutputStream;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.util.function.Predicate;
import org.json.JSONArray;
import org.json.JSONObject;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;
import org.robolectric.annotation.GraphicsMode;
import static org.robolectric.Shadows.shadowOf;

/**
 * Renders real app screens with demo data to PNG for promo material (ui.output/promo). Nothing is asserted beyond the
 * screens opening, and the name does not end in Tests, so pull request checks skip it. Run it on its own:
 * python3 tools/ui_verify.py --tests dev.jun.gyeot.PromoShots
 */
@RunWith(RobolectricTestRunner.class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = 35, qualifiers = "w360dp-h744dp-xxhdpi")
public class PromoShots {
    static File out() {
        File dir = new File(System.getProperty("ui.output", "build/ui-verification"), "promo"); dir.mkdirs(); return dir;
    }
    static void idle() { for (int i = 0; i < 6; i++) { shadowOf(Looper.getMainLooper()).idle(); } }
    static void layout(View decor, int width, int height) {
        decor.measure(View.MeasureSpec.makeMeasureSpec(width, View.MeasureSpec.EXACTLY), View.MeasureSpec.makeMeasureSpec(height, View.MeasureSpec.EXACTLY));
        decor.layout(0, 0, decor.getMeasuredWidth(), decor.getMeasuredHeight());
    }
    static Bitmap draw(Activity a) {
        View decor = a.getWindow().getDecorView(); var m = decor.getResources().getDisplayMetrics();
        idle(); layout(decor, m.widthPixels, m.heightPixels); idle(); layout(decor, m.widthPixels, m.heightPixels);
        Bitmap b = Bitmap.createBitmap(m.widthPixels, m.heightPixels, Bitmap.Config.ARGB_8888);
        decor.draw(new Canvas(b)); return b;
    }
    static void save(Bitmap b, String name) throws Exception {
        try (FileOutputStream o = new FileOutputStream(new File(out(), name + ".png"))) { b.compress(Bitmap.CompressFormat.PNG, 100, o); }
    }
    static void shot(Activity a, String name) throws Exception { save(draw(a), name); }
    /** A dialog over its activity: the activity, the dim, then the dialog's window at its gravity. */
    static void shotWithDialog(Activity a, Dialog d, String name, int x, int y, int width) throws Exception {
        Bitmap b = draw(a); Canvas c = new Canvas(b);
        c.drawColor(0x38000000);
        View decor = d.getWindow().getDecorView(); var m = decor.getResources().getDisplayMetrics();
        decor.measure(View.MeasureSpec.makeMeasureSpec(width, View.MeasureSpec.EXACTLY), View.MeasureSpec.makeMeasureSpec(m.heightPixels - y, View.MeasureSpec.AT_MOST));
        decor.layout(0, 0, decor.getMeasuredWidth(), decor.getMeasuredHeight());
        c.save(); c.translate(x, y); decor.draw(c); c.restore();
        save(b, name);
    }
    static Object get(Object o, String name) throws Exception { Field f = field(o.getClass(), name); f.setAccessible(true); return f.get(o); }
    static void set(Object o, String name, Object value) throws Exception { Field f = field(o.getClass(), name); f.setAccessible(true); f.set(o, value); }
    static Field field(Class<?> c, String name) throws Exception {
        for (Class<?> k = c; k != null; k = k.getSuperclass()) { try { return k.getDeclaredField(name); } catch (NoSuchFieldException ignored) {} }
        throw new NoSuchFieldException(name);
    }
    static Object call(Object o, String name, Class<?>[] types, Object... args) throws Exception {
        for (Class<?> k = o.getClass(); k != null; k = k.getSuperclass()) {
            try { Method m = k.getDeclaredMethod(name, types); m.setAccessible(true); return m.invoke(o, args); } catch (NoSuchMethodException ignored) {}
        }
        throw new NoSuchMethodException(name);
    }
    static View find(View view, Predicate<View> match) {
        if (match.test(view)) return view;
        if (view instanceof ViewGroup g) for (int i = 0; i < g.getChildCount(); i++) { View child = find(g.getChildAt(i), match); if (child != null) return child; }
        return null;
    }
    static AppStore store(Activity a) { return ((GyeotApp) a.getApplication()).store(); }
    static void seedWorks(AppStore store) throws Exception {
        String[][] items = {{"w1", "이번 주 일정 정리해서 캘린더에 넣기", "done"}, {"w2", "블로그 글 초안 쓰고 페이지로 저장", "running"}, {"w3", "GitHub 저장소 README 다듬기", "done"}};
        store.changeWorks(list -> {
            try {
                for (String[] item : items) {
                    JSONObject w = new JSONObject(); w.put("id", item[0]); w.put("title", item[1]); w.put("state", item[2]);
                    w.put("updatedAt", System.currentTimeMillis()); w.put("createdAt", System.currentTimeMillis()); w.put("messages", new JSONArray());
                    list.put(w);
                }
            } catch (Exception e) { throw new RuntimeException(e); }
            return null;
        });
    }
    /** A set-up phone: AI accounts present (names only, nothing is called) and the microphone allowed, so no setup nags show. */
    @org.junit.Before public void setUp() {
        android.app.Application app = org.robolectric.RuntimeEnvironment.getApplication();
        app.getSharedPreferences("secret", android.content.Context.MODE_PRIVATE).edit()
            .putString("gemini", "x").putString("openai", "x").putString("claude", "x").putString("github", "x").commit();
        // No update check from a test: the banner would show whatever the network says today.
        app.getSharedPreferences("settings", android.content.Context.MODE_PRIVATE).edit().putLong("updateCheckedAt", System.currentTimeMillis()).commit();
        shadowOf(app).grantPermissions(android.Manifest.permission.RECORD_AUDIO, android.Manifest.permission.POST_NOTIFICATIONS, android.Manifest.permission.CAMERA);
    }
    static void seedSessions(AppStore s) {
        String[][][] calls = {
            {{"assistant"}, {"나", "이번 주말 부산 날씨 어때?"}, {"들퍼레", "토요일은 맑고 일요일 오후에 비가 와요."}},
            {{"interpreter"}, {"나", "체크인은 몇 시부터예요?"}, {"들퍼레", "What time does check-in start?"}},
            {{"assistant"}, {"나", "엄마 생신 선물 추천해 줘"}, {"들퍼레", "요즘 인기 있는 안마기와 꽃 구독을 골라 봤어요."}},
            {{"dictation"}, {"나", "회의 메모: 다음 주까지 시안 두 개 준비"}},
        };
        for (String[][] call : calls) {
            s.startSession(call[0][0], "ko");
            for (int i = 1; i < call.length; i++) s.transcript(call[i][0], call[i][1]);
            s.endSession();
        }
        s.clearConversation();
    }
    static MainActivity main(int tab) throws Exception {
        android.content.Intent intent = new android.content.Intent(org.robolectric.RuntimeEnvironment.getApplication(), MainActivity.class).putExtra("tab", tab);
        return Robolectric.buildActivity(MainActivity.class, intent).setup().get();
    }
    static void refresh(MainActivity a) throws Exception { call(a, "refresh", new Class<?>[0]); idle(); }
    static void tab(MainActivity a, int tab) throws Exception { call(a, "showTab", new Class<?>[]{int.class}, tab); idle(); }

    @Test public void homeIdle() throws Exception {
        MainActivity a = main(0); seedWorks(store(a)); tab(a, 0); shot(a, "home_idle");
        // The page below the fold: doors and recent work.
        android.widget.ScrollView scroll = (android.widget.ScrollView) get(a, "scroll"); draw(a); scroll.scrollTo(0, 100000); shot(a, "home_idle_scrolled");
    }
    @Test public void homeCall() throws Exception {
        MainActivity a = main(0); AppStore s = store(a);
        s.voiceActive = true; s.serviceActive = true; s.voiceMode = "assistant"; s.appliedSettings = s.sessionSettings();
        s.transcript("나", "내일 오전 10시에 치과 예약 일정 넣어 줘");
        s.transcript("들퍼레", "내일(목) 오전 10시에 ‘치과 예약’ 일정을 캘린더에 넣었어요. 30분 전에 알려 드릴게요.");
        s.transcript("나", "그리고 오늘 저녁 비 와?");
        s.outputDraft = "오늘 저녁 7시부터 비 소식이 있어요. 강수확률 70%라 우산을 챙기세요 ☔";
        tab(a, 0); refresh(a); shot(a, "home_call");
    }
    @Test public void homeInterpreter() throws Exception {
        MainActivity a = main(0); set(a, "mode", "interpreter"); tab(a, 0); shot(a, "home_interpreter");
    }
    @Test public void homeInterpreterCall() throws Exception {
        MainActivity a = main(0); AppStore s = store(a); set(a, "mode", "interpreter");
        s.voiceActive = true; s.serviceActive = true; s.voiceMode = "interpreter"; s.appliedSettings = s.sessionSettings();
        s.transcript("나", "이 근처에 맛있는 라멘집 있나요?");
        s.transcript("들퍼레", "Is there a good ramen place around here?");
        s.transcript("상대", "Yes, there's one just around the corner.");
        s.outputDraft = "네, 바로 모퉁이를 돌면 하나 있어요.";
        tab(a, 0); refresh(a); shot(a, "home_interpreter_call");
    }
    @Test public void homeDictation() throws Exception {
        MainActivity a = main(0); set(a, "mode", "dictation"); tab(a, 0); shot(a, "home_dictation");
    }
    @Test public void homeRecorder() throws Exception {
        MainActivity a = main(0); set(a, "recordingPage", true); tab(a, 0); shot(a, "home_recorder");
    }
    @Test public void appMenu() throws Exception {
        MainActivity a = main(0); seedWorks(store(a)); tab(a, 0); draw(a);
        MainNavigation nav = (MainNavigation) find(a.getWindow().getDecorView(), v -> v instanceof MainNavigation);
        nav.open(); idle();
        Dialog d = (Dialog) get(nav, "drawer");
        var m = a.getResources().getDisplayMetrics();
        int width = Math.min(Math.round(320 * m.density), Math.round(m.widthPixels * .82f));
        shotWithDialog(a, d, "app_menu", 0, Math.round(12 * m.density), width);
    }
    @Test public void workTab() throws Exception {
        MainActivity a = main(3); seedWorks(store(a)); call(a, "chooseEngine", new Class<?>[]{String.class}, "claude"); tab(a, 3); shot(a, "tab_work");
    }
    @Test public void galleryTab() throws Exception { MainActivity a = main(4); tab(a, 4); shot(a, "tab_gallery"); }
    @Test public void settingsTab() throws Exception { MainActivity a = main(2); tab(a, 2); shot(a, "tab_settings"); }
    @Test public void recordsTab() throws Exception {
        MainActivity a = main(1); seedSessions(store(a)); call(a, "showRecords", new Class<?>[]{int.class}, 1); idle(); shot(a, "tab_records");
    }
    @Test public void phoneControl() throws Exception {
        MainActivity a = main(2); set(a, "settingsPage", "phone"); tab(a, 2); shot(a, "phone_control");
    }
    @Test public void mainChat() throws Exception { MainActivity a = main(0); a.navigateMenu("chat"); idle(); shot(a, "main_chat"); }
    @Test public void pages() throws Exception { shot(Robolectric.buildActivity(PagesActivity.class).setup().get(), "pages"); }
    @Test public void files() throws Exception { shot(Robolectric.buildActivity(FileExplorerActivity.class).setup().get(), "files"); }
    @Test public void board() throws Exception { shot(Robolectric.buildActivity(BoardActivity.class).setup().get(), "board"); }
    @Test public void myTube() throws Exception { shot(Robolectric.buildActivity(MyTubeActivity.class).setup().get(), "mytube"); }
    @Test public void security() throws Exception { shot(Robolectric.buildActivity(PhoneSecurityActivity.class).setup().get(), "security"); }
    @Test public void navigation() throws Exception { shot(Robolectric.buildActivity(NavigationActivity.class).setup().get(), "navigation"); }
}
