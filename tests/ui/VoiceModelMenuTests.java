package dev.jun.gyeot;

import android.app.Activity;
import android.content.Intent;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.os.Looper;
import android.view.View;
import android.app.Dialog;
import org.robolectric.shadows.ShadowDialog;
import android.widget.TextView;
import dev.jun.gyeot.core.OpenAiVoice;
import dev.jun.gyeot.core.RealtimeVoice;
import java.io.File;
import java.io.FileOutputStream;
import org.json.JSONObject;
import org.junit.After;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.annotation.Config;
import org.robolectric.annotation.GraphicsMode;
import org.robolectric.util.ReflectionHelpers;
import static org.junit.Assert.*;
import static org.robolectric.Shadows.shadowOf;

/**
 * 음성 대화's model menu (준: "음성대화 모댈 선택을 할 수가 없어", "APi모델들은 다 어디가고", "Api / Gemini 무료 api키 음성모델들 /
 * Gpt 유료 api키 음성 모델들 / 구독 / Gpt ouath 음성 / 그록 ouath 음성"): 설정 → 음성 대화 · 조작's one 음성 모델 row opens API
 * (Gemini · 무료 키, GPT · 유료 키) and 구독 (GPT · 로그인, Grok · 로그인); each opens its models beside it. A model on a key that
 * is not there changes nothing; one on the sign-in is used, with the voice of its kind. Phone and an unfolded Fold.
 */
@RunWith(RobolectricTestRunner.class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = 35, application = GyeotApp.class, qualifiers = PopupMenuTests.PHONE)
public class VoiceModelMenuTests {
    private static AppStore store() { return ((GyeotApp) RuntimeEnvironment.getApplication()).store(); }
    private static void idle() { shadowOf(Looper.getMainLooper()).idle(); }

    @After public void restore() {
        RuntimeEnvironment.getApplication().getSharedPreferences("secret", 0).edit().remove(SecretStore.CODEX_IMAGES).remove(SecretStore.OPENAI_VOICE).remove(SecretStore.OPENAI_API).commit();
        store().settings.edit().remove(AppStore.ASSISTANT_ENGINE).remove(AppStore.GPT_VOICE_LINK).remove(AppStore.GPT_REALTIME_MODEL).remove(AppStore.ASSISTANT_VOICE + "GPT").commit();
    }
    private static void settle(Activity a) {
        View d = a.getWindow().getDecorView(); var m = d.getResources().getDisplayMetrics();
        for (int i = 0; i < 3; i++) {
            d.measure(View.MeasureSpec.makeMeasureSpec(m.widthPixels, View.MeasureSpec.EXACTLY), View.MeasureSpec.makeMeasureSpec(m.heightPixels, View.MeasureSpec.EXACTLY));
            d.layout(0, 0, d.getMeasuredWidth(), d.getMeasuredHeight()); idle();
        }
    }
    private static void click(View v) { while (!v.isClickable() && v.getParent() instanceof View p) v = p; assertTrue(v.performClick()); idle(); }
    private static void shot(View v, String name) throws Exception {
        Bitmap b = Bitmap.createBitmap(Math.max(1, v.getWidth()), Math.max(1, v.getHeight()), Bitmap.Config.ARGB_8888);
        Canvas c = new Canvas(b); c.drawColor(Ui.BG); v.draw(c);
        File dir = new File(System.getProperty("ui.output", "build/ui-verification")); dir.mkdirs();
        try (FileOutputStream out = new FileOutputStream(new File(dir, name + ".png"))) { b.compress(Bitmap.CompressFormat.PNG, 100, out); }
    }

    private static View card(Dialog d) { return d.getWindow().getDecorView(); }
    private void menu(String suffix) throws Exception {
        AppStore store = store();
        // Signed in to ChatGPT (Codex) for its voices; no OpenAI API key (the voice's own key, OPENAI_VOICE, is a key too).
        RuntimeEnvironment.getApplication().getSharedPreferences("secret", 0).edit().putString(SecretStore.CODEX_IMAGES, "iv:sealed").commit();
        MainActivity a = Robolectric.buildActivity(MainActivity.class, new Intent().putExtra(MainActivity.SETTINGS_PAGE, "voice")).setup().get();
        settle(a);
        View row = PopupMenuTests.text(a.getWindow().getDecorView(), "음성 모델");
        assertNotNull("one 음성 모델 row", row);
        click(row);
        Dialog menu = ShadowDialog.getLatestDialog(); assertNotNull("the menu", menu); assertTrue(menu.isShowing());
        for (String words : new String[]{"API", "구독", "Gemini · 무료 키", "GPT · 유료 키", "GPT · 로그인", "Grok · 로그인"})
            assertNotNull(words, PopupMenuTests.text(card(menu), words));
        PopupMenuTests.shot(a, menu, "voice_model_menu" + suffix);
        // The paid key's models: there, and none used without the key.
        click(PopupMenuTests.text(card(menu), "GPT · 유료 키"));
        Dialog keyCard = ShadowDialog.getLatestDialog(); assertNotSame(menu, keyCard);
        View mini = PopupMenuTests.text(card(keyCard), "GPT Realtime 2.1 mini");
        assertNotNull("the key's models listed", mini);
        PopupMenuTests.shot(a, keyCard, "voice_model_key" + suffix);
        click(mini);
        assertNotEquals("no key: GPT on the key is not used", OpenAiVoice.LINK_API, store.settings.getString(AppStore.GPT_VOICE_LINK, ""));
        // The sign-in's: GPT-Live first; picked, it is the talk's, with one of its own voices.
        store.settings.edit().putString(AppStore.ASSISTANT_VOICE + "GPT", RealtimeVoice.Kind.GPT.voice).commit();
        for (Dialog d : ShadowDialog.getShownDialogs()) if (d.isShowing()) d.dismiss();
        idle();
        click(row);
        menu = ShadowDialog.getLatestDialog();
        click(PopupMenuTests.text(card(menu), "GPT · 로그인"));
        Dialog signIn = ShadowDialog.getLatestDialog(); assertNotSame(menu, signIn);
        View live = PopupMenuTests.text(card(signIn), "GPT-Live · 최신 목소리");
        assertNotNull("GPT-Live on the sign-in", live);
        PopupMenuTests.shot(a, signIn, "voice_model_signin" + suffix);
        click(live);
        assertEquals("GPT", store.assistantEngine());
        assertEquals(OpenAiVoice.LINK_CODEX, store.settings.getString(AppStore.GPT_VOICE_LINK, ""));
        assertTrue("a GPT-Live voice now", RealtimeVoice.live(store.pickedVoice(RealtimeVoice.Kind.GPT)));
        assertEquals("GPT-Live · 최신 목소리 · 구독", VoiceModelMenu.label(store));
    }
    @Test public void theMenuOnAPhone() throws Exception { menu(""); }
    @Config(qualifiers = PopupMenuTests.FOLD)
    @Test public void theMenuOnAnUnfoldedFold() throws Exception { menu("_fold"); }
}
