package dev.jun.gyeot;

import android.app.Dialog;
import android.content.Intent;
import android.view.View;
import android.view.ViewGroup;
import android.widget.TextView;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;
import org.robolectric.annotation.GraphicsMode;
import org.robolectric.shadows.ShadowDialog;
import static org.junit.Assert.*;
import static org.robolectric.Shadows.shadowOf;

@RunWith(RobolectricTestRunner.class)
@Config(sdk=35, application=GyeotApp.class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
public class SharedWebLinkTests {
    private static final String X = "https://x.com/example/status/123/video/1";

    private ShareActivity share(String value) {
        Intent intent = new Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT, value);
        return Robolectric.buildActivity(ShareActivity.class, intent).setup().get();
    }

    private View sheet() {
        Dialog d = ShadowDialog.getLatestDialog();
        assertNotNull(d);
        return d.getWindow().getDecorView();
    }

    private View word(View v, String name) {
        if (v instanceof TextView t && name.contentEquals(t.getText())) return t;
        if (v instanceof ViewGroup g) for (int i = 0; i < g.getChildCount(); i++) {
            View found = word(g.getChildAt(i), name);
            if (found != null) return found;
        }
        return null;
    }

    private void tap(String name) {
        View v = word(sheet(), name);
        assertNotNull(name, v);
        while (!v.isClickable() && v.getParent() instanceof View parent) v = parent;
        assertTrue(name, v.performClick());
    }

    @Test public void sharedLinkWaitsForTapAndThenOpensAnExactInAppTab() {
        ShareActivity a = share("이 글 봐 줘\n" + X);
        assertNull("sharing alone opens nothing", shadowOf(a).getNextStartedActivity());
        tap("들퍼레 새 탭에서 열기");
        Intent opened = shadowOf(a).getNextStartedActivity();
        assertNotNull(opened);
        assertEquals(BrowserActivity.class.getName(), opened.getComponent().getClassName());
        assertEquals(X, opened.getStringExtra(BrowserActivity.OPEN));
        assertNotNull(opened.getStringExtra(BrowserActivity.OPEN_ID));
        assertNull("the accompanying chat text is not included", opened.getStringExtra(Intent.EXTRA_TEXT));
    }

    @Test public void externalChoiceContainsOnlyTheLinkAndAlwaysShowsAChooser() {
        ShareActivity a = share("이 글 봐 줘\n" + X);
        tap("다른 앱에서 열기");
        Intent opened = shadowOf(a).getNextStartedActivity();
        assertNotNull(opened);
        assertEquals(Intent.ACTION_CHOOSER, opened.getAction());
        Intent target = opened.getParcelableExtra(Intent.EXTRA_INTENT, Intent.class);
        assertNotNull(target);
        assertEquals(X, target.getDataString());
        assertNull(target.getStringExtra(Intent.EXTRA_TEXT));
    }

    @Test public void unlaunchableLinkDoesNotOfferEitherShortcut() {
        ShareActivity a = share("https://example.org/app.apk");
        assertNotNull(word(sheet(), "바로 열 수 없는 링크"));
        assertNull(word(sheet(), "들퍼레 새 탭에서 열기"));
        assertNull(word(sheet(), "다른 앱에서 열기"));
        assertNull(shadowOf(a).getNextStartedActivity());
    }
}
