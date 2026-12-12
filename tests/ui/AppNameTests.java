package dev.jun.gyeot;

import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.content.pm.ActivityInfo;
import android.content.pm.ApplicationInfo;
import android.content.pm.LauncherActivityInfo;
import android.content.pm.LauncherApps;
import android.content.pm.PackageInfo;
import android.os.Process;
import android.os.UserHandle;
import org.json.JSONObject;
import org.junit.After;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.annotation.Config;
import org.robolectric.util.ReflectionHelpers;
import org.robolectric.util.ReflectionHelpers.ClassParameter;
import static org.junit.Assert.*;
import static org.robolectric.Shadows.shadowOf;

/**
 * Apps told apart by the names said (2026-12-11, 준: "클로드앱과 클로드듀엣앱을 구분못해", "클로드듀엣앱을 자꾸 클로드를 열어서
 * 음성대화를 켜"): with Claude and Claude Duet installed, the phone's own launcher list (LauncherApps) and BuddyActs —
 * "클로드 듀엣" finds Claude Duet, "클로드" Claude; the model's open_app "Claude" for "클로드 듀엣 열어 줘" opens Claude Duet;
 * and two apps shown by one name are told apart by their packages.
 */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = 35, application = GyeotApp.class)
public class AppNameTests {
    private static final String CLAUDE = "com.anthropic.claude", DUET = "com.anthropic.duet";

    /** A launchable app as LauncherApps lists it (its hidden constructors, as the system builds it; TaskbarTests.app). */
    private static LauncherActivityInfo app(Context context, String pkg, String cls, String label) throws Exception {
        ActivityInfo ai = new ActivityInfo(); ai.packageName = pkg; ai.name = cls; ai.nonLocalizedLabel = label; ai.exported = true; ai.enabled = true;
        ai.applicationInfo = new ApplicationInfo(); ai.applicationInfo.packageName = pkg; ai.applicationInfo.nonLocalizedLabel = label; ai.applicationInfo.enabled = true;
        Class<?> statesClass = Class.forName("android.content.pm.IncrementalStatesInfo"), internalClass = Class.forName("android.content.pm.LauncherActivityInfoInternal");
        Object states = ReflectionHelpers.callConstructor(statesClass, ClassParameter.from(boolean.class, false), ClassParameter.from(float.class, 1f), ClassParameter.from(long.class, 0L));
        Object internal = ReflectionHelpers.callConstructor(internalClass, ClassParameter.from(ActivityInfo.class, ai), ClassParameter.from(statesClass, states), ClassParameter.from(UserHandle.class, Process.myUserHandle()));
        return ReflectionHelpers.callConstructor(LauncherActivityInfo.class, ClassParameter.from(Context.class, context), ClassParameter.from(internalClass, internal));
    }
    /** The phone's apps: each in the package manager under its label (LauncherActivityInfo.getLabel reads it there) and in the launcher list. */
    private static Context install(String duetLabel) throws Exception {
        GyeotApp c = (GyeotApp) RuntimeEnvironment.getApplication();
        c.store().appVisible = true;   // starts go straight through, as with 들퍼레 in front (DeviceActionRunner.route)
        while (shadowOf(c).getNextStartedActivity() != null) { }
        LauncherApps launcher = c.getSystemService(LauncherApps.class);
        java.util.Map<String, String> names = new java.util.HashMap<>();
        // The label a phone shows (Robolectric's LauncherActivityInfo.getLabel gives the package: its invisible-label trim).
        BuddyActs.labels = info -> names.getOrDefault(info.getComponentName().getPackageName(), info.getComponentName().getPackageName());
        String[][] apps = {{"com.android.chrome", "Chrome"}, {CLAUDE, "Claude"}, {DUET, duetLabel}, {"com.google.android.youtube", "YouTube"},
            {"com.google.android.apps.youtube.music", "YouTube Music"}};
        for (String[] a : apps) {
            PackageInfo info = new PackageInfo(); info.packageName = a[0]; info.applicationInfo = new ApplicationInfo();
            info.applicationInfo.packageName = a[0]; info.applicationInfo.nonLocalizedLabel = a[1]; names.put(a[0], a[1]);
            shadowOf(c.getPackageManager()).installPackage(info);
            ComponentName main = new ComponentName(a[0], a[0] + ".MainActivity");
            shadowOf(c.getPackageManager()).addActivityIfNotPresent(main);
            shadowOf(launcher).addActivity(Process.myUserHandle(), app(c, a[0], main.getClassName(), a[1]));
        }
        return c;
    }
    @After public void tearDown() {
        ((GyeotApp) RuntimeEnvironment.getApplication()).store().appVisible = false;
        BuddyActs.labels = info -> String.valueOf(info.getLabel());
    }
    private static String pkg(LauncherActivityInfo info) { return info == null ? null : info.getComponentName().getPackageName(); }

    @Test public void claudeDuetIsNotClaude() throws Exception {
        Context c = install("Claude Duet");
        for (String said : new String[]{"클로드 듀엣", "클로드듀엣", "클로드 듀엣 앱", "Claude 듀엣", "듀엣"})
            assertEquals(said, DUET, pkg(BuddyActs.findApp(c, said)));
        for (String said : new String[]{"클로드", "클로드 앱", "Claude"}) assertEquals(said, CLAUDE, pkg(BuddyActs.findApp(c, said)));
        assertEquals("YouTube Music", pkg(BuddyActs.findApp(c, "유튜브 뮤직")), "com.google.android.apps.youtube.music");
        // 기기 안 (퍼레's LocalAnswers): opened with no model only by the very name, which "클로드 듀엣" now is.
        assertEquals(DUET, pkg(BuddyActs.exactApp(c, "클로드 듀엣")));
        assertNull("half the name is not the very name", BuddyActs.exactApp(c, "듀엣"));
        // 음성조작's "<앱> 열어 줘" with no model.
        assertEquals("Claude Duet", BuddyActs.oneApp(c, "클로드 듀엣 앱", false));
        assertEquals("Claude Duet", BuddyActs.oneApp(c, "클로드 듀엣", true));
        assertEquals("Claude", BuddyActs.oneApp(c, "클로드", false));
    }

    @Test public void theModelsClaudeIsTheOwnersClaudeDuet() throws Exception {
        Context c = install("Claude Duet");
        BuddyVoice.Outcome o = BuddyActs.run(c, new JSONObject("{\"tool\":\"open_app\",\"app\":\"Claude\"}"), "클로드 듀엣 앱 열어 줘", true);
        assertNotNull(o);
        Intent started = shadowOf(RuntimeEnvironment.getApplication()).getNextStartedActivity();
        assertNotNull("an app was opened", started);
        assertEquals("the app the owner named, not the model's", DUET, started.getComponent().getPackageName());
        assertTrue(((GyeotApp) c).store().phoneLogText().contains("앱 열기 ‘Claude’ → 들은 말 ‘클로드 듀엣 앱’은 ‘Claude Duet’"));
        // "클로드 열어 줘": Claude stays.
        BuddyActs.run(c, new JSONObject("{\"tool\":\"open_app\",\"app\":\"Claude\"}"), "클로드 열어 줘", true);
        assertEquals(CLAUDE, shadowOf(RuntimeEnvironment.getApplication()).getNextStartedActivity().getComponent().getPackageName());
        // Nothing the owner said to open: the act's app.
        BuddyActs.run(c, new JSONObject("{\"tool\":\"open_app\",\"app\":\"Claude\"}"), "", true);
        assertEquals(CLAUDE, shadowOf(RuntimeEnvironment.getApplication()).getNextStartedActivity().getComponent().getPackageName());
    }

    @Test public void twoAppsShownAsOneNameGoByTheirPackages() throws Exception {
        Context c = install("Claude");
        assertEquals(DUET, pkg(BuddyActs.findApp(c, "클로드 듀엣")));
        assertEquals("by its package's name", CLAUDE, pkg(BuddyActs.findApp(c, "클로드")));
        BuddyActs.run(c, new JSONObject("{\"tool\":\"open_app\",\"app\":\"Claude\"}"), "클로드 듀엣 열어 줘", true);
        assertEquals(DUET, shadowOf(RuntimeEnvironment.getApplication()).getNextStartedActivity().getComponent().getPackageName());
    }

    @Test public void shownAsDuetItIsFoundByTheMakersNameToo() throws Exception {
        Context c = install("Duet");
        for (String said : new String[]{"클로드 듀엣", "클로드듀엣", "듀엣"}) assertEquals(said, DUET, pkg(BuddyActs.findApp(c, said)));
        assertEquals(CLAUDE, pkg(BuddyActs.findApp(c, "클로드")));
        assertEquals("Duet", BuddyActs.oneApp(c, "클로드 듀엣", false));
    }
}
