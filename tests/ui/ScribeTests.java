package dev.jun.gyeot;

import android.Manifest;
import android.app.Activity;
import android.app.Application;
import android.app.Dialog;
import android.content.Intent;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.os.Looper;
import android.view.View;
import android.view.ViewGroup;
import android.widget.TextView;
import dev.jun.gyeot.core.Scribe;
import dev.jun.gyeot.core.VoiceControl;
import java.io.File;
import java.io.FileOutputStream;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.function.Predicate;
import org.junit.After;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.annotation.Config;
import org.robolectric.annotation.GraphicsMode;
import org.robolectric.shadows.ShadowDialog;
import org.robolectric.util.ReflectionHelpers;
import static org.junit.Assert.*;
import static org.robolectric.Shadows.shadowOf;

/**
 * ElevenLabs Scribe (준: "일레븐랩스 스크라이브를 추가하자"): 음성조작 모드 hears by Scribe on 준's own key. With a fake ElevenLabs
 * (ElevenLabsAccount.net): one utterance goes up as one multipart request (scribe_v3, Korean, the WAV) and its words act like
 * any recognizer's ("다음 곡" by the fast path, no AI); a key ElevenLabs refuses ends Scribe for the run, says why and hears by
 * the next recognizer (Whisper here); a busy answer is said and the next utterance goes to Scribe again. The settings page (its
 * key sheet, 연결 확인 · 키 바꾸기 · 연결 해제) and the 음성조작 page's key row on a phone and an unfolded Fold. Pictures in
 * build/ui-verification/scribe_*.png.
 */
@RunWith(RobolectricTestRunner.class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = 35, application = GyeotApp.class, qualifiers = PopupMenuTests.PHONE)
public class ScribeTests {
    private static void idle() { shadowOf(Looper.getMainLooper()).idle(); }
    private static long now = 7_000_000;
    private final ElevenLabsAccount.Net realNet = ElevenLabsAccount.net;
    private final GroqWork.Net realGroq = GroqWork.net;

    @After public void restore() {
        ElevenLabsAccount.net = realNet; GroqWork.net = realGroq; ElevenLabsAccount.oldModel = false;
        RuntimeEnvironment.getApplication().getSharedPreferences("secret", 0).edit().remove(SecretStore.ELEVENLABS).commit();
    }
    /**
     * Scribe v3 is asked first (준: "일레븐랩스는 Scribe v3 live자나 이걸 호출해야지"); a key ElevenLabs will not give v3 (a 400
     * that names the model) has the same words asked of Scribe v2 at once, said once in the phone log, and v2 from then on.
     * A refused key is not a refused model: no second request.
     */
    @Test public void scribeV3IsAskedAndV2WhenAKeyCannotUseIt() throws Exception {
        Application app = RuntimeEnvironment.getApplication(); AppStore store = ((GyeotApp) app).store();
        keyed();
        List<String> models = java.util.Collections.synchronizedList(new ArrayList<>());
        java.util.concurrent.atomic.AtomicInteger status = new java.util.concurrent.atomic.AtomicInteger(200);
        ElevenLabsAccount.net = (method, url, key, headers, body, timeoutMs, cancel) -> {
            if (url.contains("subscription") || body == null) return new ElevenLabsAccount.Reply(200, "{}");
            String text = new String(body, StandardCharsets.ISO_8859_1), field = "name=\"model_id\"\r\n\r\n";
            String model = text.substring(text.indexOf(field) + field.length()).split("\r\n")[0];
            models.add(model);
            if (status.get() == 401) return new ElevenLabsAccount.Reply(401, "{\"detail\":{\"status\":\"invalid_api_key\",\"message\":\"Invalid API key\"}}");
            if (model.equals("scribe_v3")) return new ElevenLabsAccount.Reply(400, "{\"detail\":{\"status\":\"invalid_model\",\"message\":\"Model scribe_v3 is not available for this key\"}}");
            return new ElevenLabsAccount.Reply(200, "{\"text\":\"다음 곡\"}");
        };
        ElevenLabsAccount.oldModel = false;
        byte[] wav = "RIFF....WAVEfmt ".getBytes(java.nio.charset.StandardCharsets.ISO_8859_1);
        assertEquals("v2's words when v3 is refused", "다음 곡", store.elevenlabs.transcribe(wav, new java.util.concurrent.atomic.AtomicReference<>()));
        assertEquals("v3 first, then the same words of v2: " + models, List.of("scribe_v3", "scribe_v2"), models.subList(0, 2));
        assertTrue("said once: " + store.phoneLogText(), store.phoneLogText().contains("ElevenLabs · 이 키로 Scribe v3를 쓸 수 없어 Scribe v2로 받아써요 (HTTP 400 · Model scribe_v3 is not available for this key)"));
        models.clear();
        assertEquals("다음 곡", store.elevenlabs.transcribe(wav, new java.util.concurrent.atomic.AtomicReference<>()));
        assertEquals("v2 from then on: " + models, "scribe_v2", models.get(0));
        // A key refused: no model switch, no second request.
        ElevenLabsAccount.oldModel = false; models.clear(); status.set(401);
        try { store.elevenlabs.transcribe(wav, new java.util.concurrent.atomic.AtomicReference<>()); fail("a refused key throws"); }
        catch (Scribe.Refused r) { assertEquals(Scribe.Refusal.KEY, r.kind); }
        assertEquals("one request for a refused key: " + models, List.of("scribe_v3"), models.subList(0, 1));
        assertFalse("not taken for the model", ElevenLabsAccount.oldModel);
    }

    /** Robolectric has no AndroidKeyStore: a sealed placeholder, as the other screen tests keep their keys. */
    private static void keyed() {
        RuntimeEnvironment.getApplication().getSharedPreferences("secret", 0).edit().putString(SecretStore.ELEVENLABS, "iv:sealed").commit();
    }

    private static View find(View view, Predicate<View> match) {
        if (match.test(view)) return view;
        if (view instanceof ViewGroup g) for (int i = 0; i < g.getChildCount(); i++) { View c = find(g.getChildAt(i), match); if (c != null) return c; }
        return null;
    }
    private static View text(View root, String start) { return find(root, x -> x instanceof TextView t && x.isShown() && t.getText().toString().startsWith(start)); }
    private static void click(View v) { while (!v.isClickable() && v.getParent() instanceof View p) v = p; assertTrue(v.performClick()); idle(); }
    private static void settle(Activity a) {
        View d = a.getWindow().getDecorView(); var m = d.getResources().getDisplayMetrics();
        for (int i = 0; i < 3; i++) {
            d.measure(View.MeasureSpec.makeMeasureSpec(m.widthPixels, View.MeasureSpec.EXACTLY), View.MeasureSpec.makeMeasureSpec(m.heightPixels, View.MeasureSpec.EXACTLY));
            d.layout(0, 0, d.getMeasuredWidth(), d.getMeasuredHeight()); idle();
        }
    }
    private static void shot(View decor, String name) throws Exception {
        Bitmap b = Bitmap.createBitmap(Math.max(1, decor.getWidth()), Math.max(1, decor.getHeight()), Bitmap.Config.ARGB_8888);
        Canvas c = new Canvas(b); c.drawColor(Ui.BG); decor.draw(c);
        File dir = new File(System.getProperty("ui.output", "build/ui-verification")); dir.mkdirs();
        try (FileOutputStream out = new FileOutputStream(new File(dir, name + ".png"))) { b.compress(Bitmap.CompressFormat.PNG, 100, out); }
    }
    private static View sheetView(Dialog d) {
        View decor = d.getWindow().getDecorView();
        var m = decor.getResources().getDisplayMetrics();
        int width = Math.min(m.widthPixels - Math.round(24 * m.density), Math.round(480 * m.density));
        decor.measure(View.MeasureSpec.makeMeasureSpec(width, View.MeasureSpec.EXACTLY), View.MeasureSpec.makeMeasureSpec(Math.round(m.heightPixels * .86f), View.MeasureSpec.AT_MOST));
        decor.layout(0, 0, decor.getMeasuredWidth(), decor.getMeasuredHeight());
        return decor;
    }

    private void pages(String suffix) throws Exception {
        Activity a = Robolectric.buildActivity(MainActivity.class, new Intent().putExtra(MainActivity.SETTINGS_PAGE, "elevenlabs")).setup().get();
        settle(a);
        View decor = a.getWindow().getDecorView();
        assertNotNull("not connected yet", text(decor, "연결 안 됨"));
        assertNotNull("how to make the key, said on the page", text(decor, "키는 ElevenLabs → Developers → API Keys"));
        shot(decor, "scribe_page" + suffix);
        click(text(decor, "API 키 넣기"));
        Dialog sheet = ShadowDialog.getLatestDialog(); assertNotNull("the key sheet", sheet); assertTrue(sheet.isShowing());
        View s = sheetView(sheet);
        assertNotNull("its title", text(s, "ElevenLabs API 키"));
        assertNotNull("where a key is made", text(s, "ElevenLabs에서 키 만들기"));
        shot(s, "scribe_key_sheet" + suffix);
        sheet.dismiss(); idle();

        keyed();
        ElevenLabsAccount.net = (method, url, key, headers, body, t, c) -> new ElevenLabsAccount.Reply(200, CREDITS);
        a = Robolectric.buildActivity(MainActivity.class, new Intent().putExtra(MainActivity.SETTINGS_PAGE, "elevenlabs")).setup().get();
        decor = await(a, "남은 크레딧 28,766 / 30,000");
        for (String row : new String[]{"남은 크레딧 28,766 / 30,000", "키 바꾸기", "연결 해제"}) assertNotNull(row, text(decor, row));
        shot(decor, "scribe_page_connected" + suffix);

        // 음성조작 모드 with Scribe chosen: the key's own row right there.
        RuntimeEnvironment.getApplication().getSharedPreferences("secret", 0).edit().remove(SecretStore.ELEVENLABS).commit();
        ((GyeotApp) RuntimeEnvironment.getApplication()).store().settings.edit().putString(VoiceControlService.STT_FIRST, VoiceControl.STT_SCRIBE).commit();
        a = Robolectric.buildActivity(MainActivity.class, new Intent().putExtra(MainActivity.SETTINGS_PAGE, "control")).setup().get();
        settle(a); decor = a.getWindow().getDecorView();
        View row = text(decor, "ElevenLabs 키 넣기"); assertNotNull("the key row under 받아쓰기", row);
        row.getParent().requestChildFocus(row, row); settle(a);
        shot(decor, "scribe_control_row" + suffix);
        click(row);
        View s2 = sheetView(ShadowDialog.getLatestDialog());
        assertNotNull("the same key sheet", text(s2, "ElevenLabs API 키"));
        ((GyeotApp) RuntimeEnvironment.getApplication()).store().settings.edit().remove(VoiceControlService.STT_FIRST).commit();
    }
    /** A subscription as ElevenLabs answers it: 1,234 of 30,000 used, filled again on 2026-12-31 (KST). */
    static final String CREDITS = "{\"tier\":\"starter\",\"character_count\":1234,\"character_limit\":30000,\"next_character_count_reset_unix\":"
        + java.time.ZonedDateTime.of(2026, 12, 31, 0, 0, 0, 0, java.time.ZoneId.of("Asia/Seoul")).toEpochSecond() + "}";
    /** The page drawn again until a line starting with start shows (the credits are read on the account's own thread). */
    private static View await(Activity a, String start) throws InterruptedException {
        View decor = a.getWindow().getDecorView();
        for (int i = 0; i < 200; i++) {
            shadowOf(Looper.getMainLooper()).idleFor(java.time.Duration.ofMillis(120)); settle(a);
            if (text(decor, start) != null) return decor;
            Thread.sleep(15);
        }
        StringBuilder seen = new StringBuilder();
        find(decor, x -> { if (x instanceof TextView t && x.isShown()) seen.append(" | ").append(t.getText()); return false; });
        throw new AssertionError("never shown: " + start + " · shown:" + seen);
    }

    /**
     * 준: "일레븐랩스 남은 크레딧이 안떠". A key without the User permission keeps saying so on the page (not only the moment it
     * was saved) with the way to the key's settings; once ElevenLabs answers, what is left shows there and in 사용량, and the
     * row asks again when tapped. At most one read in two minutes otherwise.
     */
    @Test public void theCreditsLeftOrWhyNotStayOnThePages() throws Exception {
        AppStore store = ((GyeotApp) RuntimeEnvironment.getApplication()).store();
        keyed();
        java.util.concurrent.atomic.AtomicInteger asked = new java.util.concurrent.atomic.AtomicInteger();
        java.util.concurrent.atomic.AtomicReference<String> answer = new java.util.concurrent.atomic.AtomicReference<>(
            "{\"detail\":{\"status\":\"missing_permissions\",\"message\":\"The API key you used is missing the permission user_read to execute this operation.\"}}");
        java.util.concurrent.atomic.AtomicInteger status = new java.util.concurrent.atomic.AtomicInteger(401);
        ElevenLabsAccount.net = (method, url, key, headers, body, t, c) -> {
            assertEquals("only the subscription is read", dev.jun.gyeot.core.Scribe.SUBSCRIPTION, url);
            asked.incrementAndGet(); return new ElevenLabsAccount.Reply(status.get(), answer.get());
        };
        Activity a = Robolectric.buildActivity(MainActivity.class, new Intent().putExtra(MainActivity.SETTINGS_PAGE, "elevenlabs")).setup().get();
        View decor = await(a, "남은 크레딧을 못 읽어요");
        assertNotNull("why, kept on the page", text(decor, "이 키에는 User 권한이 없어"));
        assertNotNull("the way to the key's settings", text(decor, "ElevenLabs 키 설정 열기"));
        assertEquals(1, asked.get());
        shot(decor, "scribe_credits_no_permission");
        // 준 gives the key the User permission and taps the row: what is left shows.
        status.set(200); answer.set(CREDITS);
        click(text(decor, "남은 크레딧을 못 읽어요"));
        decor = await(a, "남은 크레딧 28,766 / 30,000");
        assertNotNull("when it fills again and the plan", text(decor, "12월 31일에 다시 채워져요 · starter"));
        assertNull("no permission row once it reads", text(decor, "ElevenLabs 키 설정 열기"));
        assertEquals(2, asked.get());
        shot(decor, "scribe_credits");
        assertTrue("the settings row too: " + store.elevenlabs.state(), store.elevenlabs.state().contains("남은 크레딧 28,766 / 30,000"));
        // 사용량 shows it too, without asking again within two minutes.
        Activity usage = Robolectric.buildActivity(MainActivity.class, new Intent().putExtra(MainActivity.SETTINGS_PAGE, "usage")).setup().get();
        View u = await(usage, "남은 크레딧 28,766 / 30,000");
        assertNotNull("its section", text(u, "ElevenLabs · 음성조작 받아쓰기"));
        assertEquals("not asked again within two minutes", 2, asked.get());
        shot(u, "scribe_credits_usage");
        store.elevenlabs.remove();
    }

    @Test public void pagesOnAPhone() throws Exception { pages(""); }
    @Config(qualifiers = PopupMenuTests.FOLD)
    @Test public void pagesOnAnUnfoldedFold() throws Exception { pages("_fold"); }

    private static byte[] tone(int amplitude, int seed) {
        byte[] out = new byte[3200];
        for (int i = 0; i < 1600; i++) { int v = (int) (amplitude * Math.sin((seed * 1600 + i) * 2 * Math.PI * 220 / 16000.0)); out[2 * i] = (byte) v; out[2 * i + 1] = (byte) (v >> 8); }
        return out;
    }
    private static void say(VoiceControlTests.FakeEar e, int voiceFrames) {
        for (int i = 0; i < 6; i++) { e.sink.audio(tone(40, i)); now += 100; }
        for (int i = 0; i < voiceFrames; i++) { e.sink.audio(tone(9000, i)); now += 100; }
        for (int i = 0; i < 12; i++) { e.sink.audio(tone(40, i)); now += 100; }
        idle();
    }
    private static boolean waitFor(AppStore store, String words) throws InterruptedException {
        for (int i = 0; i < 400; i++) { if (store.phoneLogText().contains(words)) return true; Thread.sleep(10); idle(); }
        return false;
    }
    record Sent(String method, String url, String body) {}

    @Test public void theModeHearsByScribe() throws Exception {
        Application app = RuntimeEnvironment.getApplication(); AppStore store = ((GyeotApp) app).store();
        shadowOf(app).grantPermissions(Manifest.permission.RECORD_AUDIO);
        BrowserModelTests.groq(store);
        keyed();
        store.settings.edit().putString(VoiceControlService.STT, VoiceControl.STT_SCRIBE).commit();
        // Scribe per utterance (the way it hears when its stream cannot be used; LiveTranscribeTests has the stream).
        StreamEar.enabled = false;
        List<Sent> sent = Collections.synchronizedList(new ArrayList<>());
        List<ElevenLabsAccount.Reply> replies = Collections.synchronizedList(new ArrayList<>(List.of(
            new ElevenLabsAccount.Reply(200, "{\"language_code\":\"kor\",\"language_probability\":0.99,\"text\":\"다음 곡\",\"words\":[]}"),
            new ElevenLabsAccount.Reply(429, "{\"detail\":{\"status\":\"too_many_concurrent_requests\",\"message\":\"Too many concurrent requests\"}}"),
            new ElevenLabsAccount.Reply(200, "{\"text\":\"(음악)\"}"),
            new ElevenLabsAccount.Reply(401, "{\"detail\":{\"status\":\"invalid_api_key\",\"message\":\"Invalid API key\"}}"))));
        ElevenLabsAccount.net = (method, url, key, headers, body, timeoutMs, cancel) -> {
            sent.add(new Sent(method, url, new String(body, StandardCharsets.ISO_8859_1)));
            assertTrue("multipart with its boundary: " + headers, headers.getOrDefault("Content-Type", "").startsWith("multipart/form-data; boundary="));
            assertFalse("the key never in the headers handed over (read on the way out)", headers.containsKey("xi-api-key"));
            return replies.remove(0);
        };
        List<String> groq = Collections.synchronizedList(new ArrayList<>());
        GroqWork.net = (url, type, body, timeoutMs, cancel) -> { groq.add(url); return new GroqWork.Reply(200, java.util.Map.of(),
            url.contains("transcriptions") ? new org.json.JSONObject().put("text", "소리 줄여").toString()
                : "{\"choices\":[{\"message\":{\"content\":\"{\\\"act\\\":\\\"ignore\\\"}\"}}]}"); };
        List<VoiceControlTests.FakeEar> ears = new ArrayList<>();
        VoiceControlService.clock = () -> now;
        VoiceControlService.ears = source -> { VoiceControlTests.FakeEar e = new VoiceControlTests.FakeEar(source); ears.add(e); return e; };
        VoiceControlVoice.maker = null;
        VoiceControlService service = Robolectric.buildService(VoiceControlService.class, new Intent(app, VoiceControlService.class).setAction(VoiceControlService.START)).create().startCommand(0, 1).get();
        idle();
        try {
            assertEquals("one microphone", 1, ears.size());
            VoiceControlTests.FakeEar e = ears.get(0);
            say(e, 15);
            assertTrue("Scribe's words heard: " + store.phoneLogText(), waitFor(store, "음성조작 들림 · 다음 곡"));
            assertEquals("one request for one utterance", 1, sent.size());
            Sent first = sent.get(0);
            assertEquals("POST", first.method()); assertEquals(Scribe.URL, first.url());
            assertTrue("scribe_v3 asked: " + first.body().substring(0, 200), first.body().contains("name=\"model_id\"\r\n\r\nscribe_v3\r\n"));
            assertTrue("Korean", first.body().contains("name=\"language_code\"\r\n\r\nko"));
            assertTrue("the utterance as a WAV", first.body().contains("filename=\"voice.wav\"") && first.body().contains("RIFF") && first.body().contains("WAVEfmt "));
            assertTrue("no Groq request for the words or the act (다음 곡 is the fast path): " + groq, groq.isEmpty());

            // Busy: said, and the next utterance goes to Scribe again.
            say(e, 15);
            assertTrue("busy said: " + store.phoneLogText(), waitFor(store, "ElevenLabs가 지금 바빠요 (HTTP 429)"));
            say(e, 15);
            for (int i = 0; i < 300 && sent.size() < 3; i++) { Thread.sleep(10); idle(); }
            assertEquals("Scribe asked again after busy", 3, sent.size());
            Thread.sleep(50); idle();
            assertFalse("an audio event alone is nothing said", store.phoneLogText().contains("음성조작 들림 · (음악)"));

            // A key ElevenLabs refuses: said once, and Whisper hears from now on.
            say(e, 15);
            assertTrue("the refusal and the next recognizer said: " + store.phoneLogText(), waitFor(store, "ElevenLabs가 이 키를 받지 않아요 · 설정 → AI 연결 → ElevenLabs에서 키를 확인해 주세요 · Whisper로 들어요"));
            assertEquals(4, sent.size());
            for (int i = 0; i < 100 && ears.size() < 2; i++) { Thread.sleep(10); idle(); }
            VoiceControlTests.FakeEar next = ears.get(ears.size() - 1);
            say(next, 15);
            assertTrue("Whisper heard the next one: " + store.phoneLogText(), waitFor(store, "음성조작 들림 · 소리 줄여"));
            assertEquals("Scribe not asked again this run", 4, sent.size());
            assertTrue("it went to Groq's transcriptions", groq.stream().anyMatch(u -> u.contains("transcriptions")));
        } finally { service.onDestroy(); StreamEar.enabled = true; store.settings.edit().remove(VoiceControlService.STT).commit(); }
    }
    /**
     * 받아쓰기 힌트와 비교 (준: "왜 최신모델이 받아쓰기를 항상틀려?", "위스퍼로 가자", 2026-12-06: in front of TradingView Gemini wrote
     * "일봉으로 바꿔줘" as "일본어로 바꿔줘."): Whisper is told the app in front and a chart app's candles, Gemini's utterance is
     * heard by Whisper beside it and both are written in the phone's log (never acted on), and the phone's recognizer leans
     * toward the same words.
     */
    @Test public void whisperIsToldTheScreenInFrontAndHearsBesideGemini() throws Exception {
        Application app = RuntimeEnvironment.getApplication(); AppStore store = ((GyeotApp) app).store();
        shadowOf(app).grantPermissions(Manifest.permission.RECORD_AUDIO);
        BrowserModelTests.groq(store);
        store.settings.edit().putString(VoiceControlService.STT, VoiceControl.STT_WHISPER).commit();
        String tv = "com.tradingview.tradingviewapp";
        android.content.pm.PackageInfo info = new android.content.pm.PackageInfo(); info.packageName = tv; info.applicationInfo = new android.content.pm.ApplicationInfo();
        info.applicationInfo.packageName = tv; info.applicationInfo.nonLocalizedLabel = "TradingView";
        shadowOf(app.getPackageManager()).installPackage(info);
        PhoneService.fronts = () -> tv;
        List<String> prompts = Collections.synchronizedList(new ArrayList<>()), llm = Collections.synchronizedList(new ArrayList<>());
        String[] whisperSays = {"일봉으로 바꿔줘"};
        GroqWork.net = (url, type, body, timeoutMs, cancel) -> {
            if (!url.contains("transcriptions")) { llm.add(url); return new GroqWork.Reply(200, java.util.Map.of(), "{\"choices\":[{\"message\":{\"content\":\"{\\\"act\\\":\\\"ignore\\\"}\"}}]}"); }
            String form = new String(body, StandardCharsets.UTF_8);
            java.util.regex.Matcher m = java.util.regex.Pattern.compile("name=\"prompt\"\\r\\n\\r\\n([^\\r]*)\\r\\n").matcher(form);
            prompts.add(m.find() ? m.group(1) : "(no prompt)");
            assertTrue("Korean asked", form.contains("name=\"language\"\r\n\r\nko"));
            return new GroqWork.Reply(200, java.util.Map.of(), new org.json.JSONObject().put("text", whisperSays[0]).toString());
        };
        List<VoiceControlTests.FakeEar> ears = new ArrayList<>();
        VoiceControlService.clock = () -> now;
        VoiceControlService.ears = source -> { VoiceControlTests.FakeEar e = new VoiceControlTests.FakeEar(source); ears.add(e); return e; };
        VoiceControlVoice.maker = null;
        VoiceControlService service = Robolectric.buildService(VoiceControlService.class, new Intent(app, VoiceControlService.class).setAction(VoiceControlService.START)).create().startCommand(0, 1).get();
        idle();
        try {
            // Whisper chosen: told TradingView and its candles, so "일봉" is written as the chart's word.
            say(ears.get(0), 15);
            assertTrue("Whisper's words heard: " + store.phoneLogText(), waitFor(store, "음성조작 들림 · 일봉으로 바꿔줘"));
            assertEquals(1, prompts.size());
            assertTrue("the app in front and its candles told: " + prompts.get(0), prompts.get(0).startsWith("TradingView, 일봉, 주봉, 월봉"));
            assertFalse("never a whole command in the prompt: " + prompts.get(0), prompts.get(0).contains("줘"));

            // Gemini heard (its words, its sound): Whisper hears the same beside it, both in the log, nothing done twice.
            assertTrue("the first utterance is done with: " + store.phoneLogText(), waitFor(store, "음성조작 ⏱"));
            Thread.sleep(50); idle();
            int before = prompts.size(), asked = llm.size();
            byte[] pcm = new byte[16000 * 2 * 2];
            for (int i = 0; i < pcm.length / 2; i++) { short v = (short) (9000 * Math.sin(i * 2 * Math.PI * 220 / 16000.0)); pcm[2 * i] = (byte) v; pcm[2 * i + 1] = (byte) (v >> 8); }
            ReflectionHelpers.callInstanceMethod(service, "compare", ReflectionHelpers.ClassParameter.from(String.class, "일본어로 바꿔줘."), ReflectionHelpers.ClassParameter.from(byte[].class, pcm));
            assertTrue("both side by side: " + store.phoneLogText(), waitFor(store, "음성조작 · 받아쓰기 비교 · Gemini ‘일본어로 바꿔줘.’ · Whisper ‘일봉으로 바꿔줘’ · 다름"));
            assertEquals("Whisper told the same words", before + 1, prompts.size());
            assertTrue(prompts.get(before).startsWith("TradingView, 일봉"));
            Thread.sleep(50); idle();
            assertEquals("the comparison is never acted on", asked, llm.size());
            assertFalse("Whisper's words beside Gemini's are not heard as said", store.phoneLogText().split("음성조작 들림 · 일봉으로 바꿔줘", -1).length > 2);
            // Three seconds apart: the next utterance right away is not sent again.
            ReflectionHelpers.callInstanceMethod(service, "compare", ReflectionHelpers.ClassParameter.from(String.class, "다음 곡"), ReflectionHelpers.ClassParameter.from(byte[].class, pcm));
            Thread.sleep(50); idle();
            assertEquals("not again within three seconds", before + 1, prompts.size());
            // Nothing written by either: no line.
            shadowOf(Looper.getMainLooper()).idleFor(java.time.Duration.ofSeconds(4)); whisperSays[0] = "";
            ReflectionHelpers.callInstanceMethod(service, "compare", ReflectionHelpers.ClassParameter.from(String.class, ""), ReflectionHelpers.ClassParameter.from(byte[].class, pcm));
            for (int i = 0; i < 100 && prompts.size() < before + 2; i++) { Thread.sleep(10); idle(); }
            assertEquals("three seconds later: sent", before + 2, prompts.size());
            Thread.sleep(50); idle();
            assertFalse("silence by both is no line", store.phoneLogText().contains("둘 다 없음"));

            // The phone's recognizer leans toward the same words (EXTRA_BIASING_STRINGS).
            SpeechInput.Ear ear = SpeechInput.DEVICE.open(app, VoiceControl.hints("TradingView", true, List.of()));
            List<String> leaned = ReflectionHelpers.getField(ear, "hints");
            assertEquals("TradingView", leaned.get(0));
            assertTrue(leaned.contains("일봉"));
            assertEquals(leaned, SpeechInput.intent(leaned).getStringArrayListExtra(android.speech.RecognizerIntent.EXTRA_BIASING_STRINGS));
        } finally { service.onDestroy(); PhoneService.fronts = null; store.settings.edit().remove(VoiceControlService.STT).commit(); }
    }
}
