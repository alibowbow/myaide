package dev.jun.gyeot;

import android.os.Looper;
import android.view.View;
import android.widget.PopupWindow;
import dev.jun.gyeot.core.WorkBook;
import dev.jun.gyeot.core.radar.Agents;
import java.time.Duration;
import java.util.List;
import java.util.Set;
import org.json.JSONArray;
import org.json.JSONObject;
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
 * 메타 레이더 AI 데스크 (준: "각각 내가 직접 모델을 설정가능하게 해줘(모든 리스트)", 2026-12-03): a role's line on the page opens the
 * app's one model menu (ModelPopover) at that line; a model picked there is the role's own (the main chat's choice untouched) and
 * is what the role goes to first; 실패하면 is chosen in the same menu (자동, 넘기지 않음, one AI); 자동 (앱이 고름) gives the role back
 * to the app. The engine's roles (quant, evaluator) have nothing to choose. The page's line itself is drawn in radar.test.js.
 */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = 35, application = GyeotApp.class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
public class MetaRadarModelTests {
    private static void idle() { shadowOf(Looper.getMainLooper()).idle(); shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(100)); }
    private static JSONObject line(AppStore store, String role) throws Exception {
        JSONArray routing = RadarAgents.routing(store, RadarEngine.get(RuntimeEnvironment.getApplication()).store, Set.of());
        for (int i = 0; i < routing.length(); i++) if (role.equals(routing.getJSONObject(i).optString("role"))) return routing.getJSONObject(i);
        throw new AssertionError("no line for " + role + ": " + routing);
    }
    private static View card(PopupWindow menu) { View card = menu.getContentView(); BrowserModelTests.lay(card, menu.getWidth()); return card; }

    @Test @Config(qualifiers = PopupMenuTests.PHONE) public void eachRolesModelIsChosenFromItsLine() throws Exception {
        AppStore store = ((GyeotApp) RuntimeEnvironment.getApplication()).store();
        BrowserModelTests.groq(store);
        String mainModel = ScopedModels.main(store).model(WorkBook.GROQ);
        String other = "openai/gpt-oss-120b".equals(mainModel) ? "llama-3.3-70b-versatile" : "openai/gpt-oss-120b";
        String otherName = new TeamRoster(store).label(WorkBook.GROQ, other);
        MetaRadarActivity a = Robolectric.buildActivity(MetaRadarActivity.class).setup().get();
        idle();
        float dp = a.getResources().getDisplayMetrics().density;

        // 자동: the app's pick (Groq, the one connected) with its model and level apart, as the model line shows them.
        JSONObject strategist = line(store, "strategist");
        assertFalse("자동 at first " + strategist, strategist.optBoolean("own"));
        assertEquals(WorkBook.author(WorkBook.GROQ), strategist.optString("author"));
        assertFalse("its model named " + strategist, strategist.optString("model").isBlank());
        assertEquals("엔진 (AI 없이 계산)", line(store, "quant").optString("by"));

        // A tap on the line: the one model menu at the line, a small card with the role's 자동 and 실패하면.
        a.new Bridge().pickModel("strategist", 120, 300, 180, 20);
        idle();
        PopupWindow menu = BrowserModelTests.latest();
        assertNotNull("the model menu", menu); assertTrue(menu.isShowing());
        int[] at = new int[2]; a.lastAnchor.getLocationInWindow(at);
        assertTrue("at the tapped line (CSS px × density) " + at[0] + "," + at[1], Math.abs(a.lastAnchor.getWidth() - Math.round(180 * dp)) <= 1 && at[1] >= Math.round(300 * dp));
        View card = card(menu);
        for (String row : new String[]{otherName, "생각 깊이", "다른 AI", "모델 설정", "자동 (앱이 고름)", "실패하면"}) assertNotNull(row, BrowserModelTests.row(card, row));
        assertTrue("a small card, not a sheet " + menu.getWidth() / dp, menu.getWidth() <= Math.round(265 * dp));
        BrowserModelTests.shot(card, "radar_role_model_menu");

        // Another model: the role's own, the main chat's choice untouched, and the role goes to it first.
        assertTrue(BrowserModelTests.row(card, otherName).performClick()); idle();
        assertFalse("a pick closes it", menu.isShowing());
        assertNull("the anchor goes with the menu", a.lastAnchor.getParent());
        assertTrue("picked: the role's own", RadarAgents.own(store, "strategist"));
        assertEquals(other, ScopedModels.radarIfSet(store, "strategist").model(WorkBook.GROQ));
        assertEquals("the main chat's choice untouched", mainModel, ScopedModels.main(store).model(WorkBook.GROQ));
        strategist = line(store, "strategist");
        assertTrue(strategist.optBoolean("own")); assertEquals(otherName, strategist.optString("model"));
        Agents.Option first = RadarAgents.plan(store, Agents.role("strategist"), RadarAgents.options(store, Set.of(), null), Set.of(), List.of(), System.currentTimeMillis()).get(0);
        assertEquals("the role asks the model picked for it", other, first.model());
        assertNotEquals("another role is still 자동", other, ScopedModels.radarIfSet(store, "macro") == null ? other + "-" : ScopedModels.radarIfSet(store, "macro").model(WorkBook.GROQ));

        // 실패하면 → 넘기지 않음: nobody after it.
        a.new Bridge().pickModel("strategist", 120, 300, 180, 20); idle();
        menu = BrowserModelTests.latest(); card = card(menu);
        assertTrue(BrowserModelTests.row(card, "실패하면").performClick()); idle();
        PopupWindow side = BrowserModelTests.latest(); assertNotSame(menu, side);
        View picks = card(side);
        for (String row : new String[]{"자동", "넘기지 않음", WorkBook.author(WorkBook.GROQ)}) assertNotNull(row, BrowserModelTests.row(picks, row));
        BrowserModelTests.shot(picks, "radar_role_fallback");
        assertTrue(BrowserModelTests.row(picks, "넘기지 않음").performClick()); idle();
        assertEquals(Agents.FALLBACK_NONE, RadarAgents.fallback(store, "strategist"));
        assertEquals("넘기지 않음", line(store, "strategist").optString("fallback_label"));
        assertEquals(0, line(store, "strategist").optJSONArray("then").length());

        // 자동 (앱이 고름): the role is the app's again.
        a.new Bridge().pickModel("strategist", 120, 300, 180, 20); idle();
        card = card(BrowserModelTests.latest());
        assertTrue(BrowserModelTests.row(card, "자동 (앱이 고름)").performClick()); idle();
        assertFalse(RadarAgents.own(store, "strategist"));
        assertFalse(line(store, "strategist").optBoolean("own"));

        // The engine's roles: no menu.
        PopupWindow before = BrowserModelTests.latest();
        a.new Bridge().pickModel("quant", 120, 300, 180, 20); idle();
        assertSame("quant computes without an AI: nothing to choose", before, BrowserModelTests.latest());
    }
}
