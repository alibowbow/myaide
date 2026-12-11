package dev.jun.gyeot;

import android.content.Intent;
import android.view.View;
import android.view.ViewGroup;
import android.widget.TextView;
import java.util.ArrayList;
import java.util.List;
import org.json.JSONObject;
import org.junit.After;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;
import org.robolectric.annotation.GraphicsMode;
import org.robolectric.shadows.ShadowLooper;
import static org.junit.Assert.*;
import static org.robolectric.Shadows.shadowOf;

/**
 * 퍼레 공략집 (준: "홈화면 설정에서 퍼레 메뉴에 퍼레의 모든 패턴 소품 의상 등을 정리해줘", "마치공략집같이"): its row in 화면
 * 꾸미기's 퍼레 group opens BuddyGuideActivity; the page gets the app's words (every toy, piece and play BuddyBoard knows, each
 * id with its names, the first one shown), its own files and nothing else; and its 시키기 asks the home screen's 퍼레 only for
 * what the app knows (now, or kept for when the home screen is shown). The page itself: tests/browser/guide.test.js.
 */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = 35, application = GyeotApp.class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
public class BuddyGuideTests {
    @After public void away() { BuddyBoard.away(); BuddyBoard.shown(null); }

    static View withText(View v, String text) {
        if (v instanceof TextView t && text.equals(t.getText().toString())) return v;
        if (v instanceof ViewGroup g) for (int i = 0; i < g.getChildCount(); i++) { View f = withText(g.getChildAt(i), text); if (f != null) return f; }
        return null;
    }
    static View rowOf(View label) {
        for (View v = label; v != null; v = v.getParent() instanceof View p ? p : null) if (v.isClickable()) return v;
        return null;
    }

    @Test public void theRowInDecorOpensTheGuide() {
        DecorActivity decor = Robolectric.buildActivity(DecorActivity.class).setup().get();
        ShadowLooper.idleMainLooper();
        View label = withText(decor.getWindow().getDecorView(), "퍼레 공략집");
        assertNotNull("화면 꾸미기 → 퍼레 has 퍼레 공략집", label);
        View summary = withText(decor.getWindow().getDecorView(), BuddyGuideActivity.summary());
        assertNotNull("its line says what is in it: " + BuddyGuideActivity.summary(), summary);
        assertTrue(BuddyGuideActivity.summary(), BuddyGuideActivity.summary().matches("의상·소품 \\d+ · 장난감 \\d+ · 놀이 \\d+ · 표정 · 반응"));
        rowOf(label).performClick();
        Intent next = shadowOf(decor).getNextStartedActivity();
        assertNotNull("a tap opens it", next);
        assertEquals(BuddyGuideActivity.class.getName(), next.getComponent().getClassName());
    }

    @Test public void thePageGetsTheAppsWordsAndItsOwnFilesOnly() throws Exception {
        JSONObject g = BuddyGuideActivity.guide();
        JSONObject toys = g.getJSONObject("toys"), clothes = g.getJSONObject("clothes"), plays = g.getJSONObject("plays");
        assertFalse("치우기 is not a toy", toys.has("away"));
        assertFalse("기본 and 아무거나 are not pieces", clothes.has("") || clothes.has("any"));
        assertEquals("고양이 귀", clothes.getJSONArray("catears").getString(0));
        assertEquals("볼링", toys.getJSONArray("bowling").getString(0));
        assertTrue("its other names come too", clothes.getJSONArray("witch").length() >= 1 && toys.getJSONArray("hoop").length() >= 3);
        assertEquals(new java.util.HashSet<>(BuddyBoard.PLAYS.values()).size(), plays.length());
        BuddyGuideActivity a = Robolectric.buildActivity(BuddyGuideActivity.class).setup().get();
        String html = new String(a.serve("/guide.html").getData().readAllBytes(), "UTF-8");
        assertTrue("the words are in the page", html.contains("window.GUIDE={") && html.contains("고양이 귀"));
        assertTrue("and the app's theme", html.contains("dataset.theme="));
        assertTrue(new String(a.serve("/guide.js").getData().readAllBytes(), "UTF-8").contains("WEAR_PARTS"));
        assertTrue(new String(a.serve("/board.js").getData().readAllBytes(), "UTF-8").contains("const BUDDY"));
        for (String other : new String[]{"/launcher.html", "/../../secret", "/mascot.png", "/x.js"}) assertEquals(other + " is not served", 404, a.serve(other).getStatusCode());
    }

    @Test public void itsAskIsTheHomeScreensOnlyForWhatTheAppKnows() {
        BuddyGuideActivity a = Robolectric.buildActivity(BuddyGuideActivity.class).setup().get();
        BuddyGuideActivity.Bridge bridge = a.new Bridge();
        // the home screen away: kept for when it is shown
        BuddyBoard.away();
        assertEquals("later", bridge.ask("{\"wear\":[\"catears\"]}"));
        List<String> got = new ArrayList<>();
        BuddyBoard.shown(got::add);
        assertEquals(List.of("launcher.self({\"wear\":[\"catears\"]})"), got);
        // in front: at once
        assertEquals("now", bridge.ask("{\"toy\":\"bowling\"}"));
        assertEquals("now", bridge.ask("{\"play\":\"fishing\"}"));
        assertEquals(List.of("launcher.self({\"wear\":[\"catears\"]})", "launcher.self({\"toy\":\"bowling\"})", "launcher.self({\"play\":\"fishing\"})"), got);
        // anything else: nothing
        for (String bad : new String[]{"{\"wear\":[\"notathing\"]}", "{\"wear\":[\"catears\",\"witch\"]}", "{\"toy\":\"away\"}", "{\"play\":\"x');alert(1);('\"}", "{\"dice\":[6]}", "not json", ""}) {
            assertEquals(bad, "", bridge.ask(bad));
        }
        assertEquals("nothing more reached the home screen", 3, got.size());
    }
}
