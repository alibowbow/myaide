package dev.jun.gyeot;

import android.Manifest;
import android.app.Application;
import android.app.Dialog;
import android.content.ClipboardManager;
import android.content.Intent;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.os.Looper;
import android.view.View;
import android.view.ViewGroup;
import android.webkit.WebView;
import android.widget.TextView;
import dev.jun.gyeot.core.AgentPresets;
import dev.jun.gyeot.core.BuddyJobs;
import dev.jun.gyeot.core.Jsons;
import java.io.File;
import java.io.FileOutputStream;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.function.BooleanSupplier;
import java.util.function.Predicate;
import org.json.JSONArray;
import org.junit.After;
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
 * The home agent's result sheet (준, 2026-12-02, over a screenshot of it on the unfolded Fold: "바탕화면 에이전트 창 약간 더
 * 키우고 디자인을 가독성 좀 좋게 해줘 / 출처랑 마크다운 자동 제거해서 텍스트로 복사하는 버튼 붙여주고 / 팝업 열자마자 실행하기 말고 그냥
 * 단순 열람을 위해 팝업을 열어도 서치가 시작돼서 내가 원할때 조사 가능하게 해줘"): a preset's satellite opens its sheet with its
 * last result and how old it is and searches nothing; 찾기 · 다시 찾기 runs it once and the sheet follows it in place; each item
 * shows its time and source on a quiet line above its words; 복사 puts plain text on the clipboard; the sheet is wider on the
 * Fold than the 480dp it was. Pictures: build/agent-sheet (phone.png, fold.png, fold_empty.png).
 */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = 35, application = GyeotApp.class, qualifiers = "w411dp-h891dp-xxhdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
public class AgentSheetTests {
    private Application app;
    /**
     * 준's LAES answer as Grok wrote it (time, @handle link, words, xAI's citation), six items, each a few minutes to three hours
     * before the search found them ({0}..{5}: filled by laes(at), so the pictures never show items newer than their search).
     */
    static final String LAES_FORM = String.join("\n",
        "- {0} KST, [@keeithsimple31](https://x.com/keeithsimple31/status/1): 12월 1일 종가 $2.22(+27.59%), 시총 약 $496M. 12월 2일 유로넥스트 그로스 파리 2차 상장, 앤트로픽 격자암호 논문에 제품 실질 영향 없음, 현금성 자산 약 $463M·2026년 매출 가이던스 $27M–$36M을 정리. [[1]](https://x.com/keeithsimple31/status/1)",
        "- {1} KST, [@johnny63137](https://x.com/johnny63137/status/2): 12월 1일 종가 기준 스캔에서 SEALSQ(LAES)가 하루 +27.59%로 새로 과매수 구간에 오른 종목으로 언급. [[2]](https://x.com/johnny63137/status/2)",
        "- {2} KST, [@Stamolka](https://x.com/Stamolka/status/3): 본인 NYSE·나스닥 포트폴리오에서 $LAES가 당일 상승률 상위 3개 중 하나라고 적음. [[3]](https://x.com/Stamolka/status/3)",
        "- {3} KST, [@CeoPapi92](https://x.com/CeoPapi92/status/4): 곧 매수 후보로 $LAES를 $NXDR·$GRAB·$GENI와 함께 거론. [[4]](https://x.com/CeoPapi92/status/4)",
        "- {4} KST, [@DavidScottAdams](https://x.com/DavidScottAdams/status/5): 다음날 스윙 관심 종목에 $LAES를 포함. [[5]](https://x.com/DavidScottAdams/status/5)",
        "- {5} KST, [@conluenty](https://x.com/conluenty/status/6): QS7001의 원격 암호 전환과 현금 약 $463M, 다음 날 유로넥스트 파리 상장을 근거로 포스트양자 칩 논리를 게시. [[6]](https://x.com/conluenty/status/6)");

    @Before public void start() {
        app = RuntimeEnvironment.getApplication();
        app.getSharedPreferences(HomeActivity.PREFS, 0).edit().remove(AgentRunner.PRESETS).remove(AgentRunner.RUNS).remove(AgentRunner.LIVE_RUNS).commit();
        shadowOf(app).grantPermissions(Manifest.permission.POST_NOTIFICATIONS);
        AgentRunner.grok = null; BuddyJobs.clear(); HomeActivity.visible = false;
    }
    @After public void end() {
        for (BuddyJobs.Job j : BuddyJobs.running()) BuddyJobs.stop(j.id);
        AgentRunner.grok = null; BuddyJobs.clear();
    }
    /** The LAES answer for a search at `at`: its items 2, 53, 54, 100, 126 and 184 minutes before it (KST, as Grok writes). */
    static String laes(long at) {
        java.time.format.DateTimeFormatter f = java.time.format.DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm").withZone(AgentPresets.KST);
        long[] back = {2, 53, 54, 100, 126, 184};
        Object[] times = new Object[back.length];
        for (int i = 0; i < back.length; i++) times[i] = f.format(java.time.Instant.ofEpochMilli(at - back[i] * 60_000L));
        String text = LAES_FORM;
        for (int i = 0; i < times.length; i++) text = text.replace("{" + i + "}", (String) times[i]);
        return text;
    }
    /** A kept LAES result found three hours ago (the 24-hour window of the screenshot). */
    private long keepLaes() {
        long at = System.currentTimeMillis() - 3 * 3_600_000L;
        app.getSharedPreferences(HomeActivity.PREFS, 0).edit().putString(AgentRunner.RUNS, Jsons.obj(AgentPresets.STOCKS, Jsons.obj("id", AgentPresets.STOCKS, "name", "laes",
            "engine", "grok", "ok", true, "text", laes(at), "sources", new JSONArray(), "note", "", "by", "Grok · 웹·X 검색", "started", at, "at", at, "hours", 24)).toString()).commit();
        return at;
    }
    /** The first item's short time as the sheet shows it. */
    private static String firstTime(long at) { return dev.jun.gyeot.core.AgentItems.parts(laes(at), at).get(0).item().time(); }
    private long agentJobs() { return BuddyJobs.all().stream().filter(j -> BuddyJobs.AGENT.equals(j.kind)).count(); }

    /**
     * The satellite's tap on a preset with a result: its sheet with that result, its age, items laid out to read, 복사 and 다시
     * 찾기 in a short row, and nothing searched (no job, nothing asked); 복사 copies plain text; 다시 찾기 runs it exactly once and
     * the same sheet follows it to its new result.
     */
    @Test public void openingAPresetShowsItsLastResultAndSearchesOnlyWhenAsked() throws Exception {
        long found = keepLaes();
        AgentShortcutTests.FakeGrok grok = new AgentShortcutTests.FakeGrok("acct-1").answer(200, AgentShortcutTests.stream(AgentShortcutTests.ANSWER));
        AgentRunner.grok = grok;
        org.robolectric.android.controller.ActivityController<HomeActivity> shown = Robolectric.buildActivity(HomeActivity.class).setup();
        Intent opened;
        try {
            java.util.function.Consumer<String[]> tap = gate(shown.get());
            while (shadowOf(app).getNextStartedActivity() != null) { }
            tap.accept(new String[]{"agent", "[\"stocknews\"]"});
            Intent[] next = {null};
            await(() -> (next[0] = nextAgentSheet()) != null);
            opened = next[0];
            idle(300);
            assertEquals("opening searches nothing", 0, grok.asked.size());
            assertEquals("no job", 0, agentJobs());
        } finally { shown.pause().stop().destroy(); }

        AgentActivity a = Robolectric.buildActivity(AgentActivity.class, opened).setup().get();
        await(() -> a.sheet != null && exact(laid(a.sheet), "다시 찾기") != null);
        idle(300);
        assertEquals("still nothing searched with the sheet open", 0, grok.asked.size());
        assertEquals(0, agentJobs());
        View panel = laid(a.sheet);
        float d = app.getResources().getDisplayMetrics().density;
        assertNotNull(exact(panel, "laes"));
        TextView sub = (TextView) findView(panel, v -> v instanceof TextView t && t.getText().toString().contains("3시간 전"));
        assertNotNull("its age", sub);
        assertTrue(sub.getText().toString(), sub.getText().toString().matches("\\d{1,2}월 \\d{1,2}일 \\d{2}:\\d{2} · 3시간 전 · Grok · 웹·X 검색 · 최근 24시간"));
        // Each item: its time and source on a quiet line above its words, the citation at that line's end.
        TextView time = (TextView) exact(panel, firstTime(found)), source = (TextView) exact(panel, "@keeithsimple31"), cite = (TextView) exact(panel, "1");
        assertNotNull(time); assertNotNull(source); assertNotNull(cite);
        TextView words = (TextView) findView(panel, v -> v instanceof TextView t && t.getText().toString().startsWith("12월 1일 종가 $2.22"));
        assertNotNull("the words alone, without the time and the handle", words);
        assertTrue("time and source above the words", top(time) < top(words) && top(source) < top(words));
        assertTrue("the citation at the line's end", left(cite) > left(source) + source.getWidth());
        assertTrue("small citation: " + cite.getHeight() / d, cite.getHeight() <= 20 * d);
        assertTrue("quieter than the words", time.getTextSize() < words.getTextSize());
        float leading = words.getLineHeight() / words.getTextSize();
        assertTrue("comfortable leading, about 1.45: " + leading, leading >= 1.35f && leading <= 1.6f);
        assertEquals(6, all(panel, v -> v instanceof TextView t && t.getText().toString().matches("(\\d{1,2}월 \\d{1,2}일 )?\\d{2}:\\d{2}")).size());
        assertTrue("no item newer than its search", sub.getText().toString().startsWith(AgentActivity.when(found)));
        // A finger's target (review): the source and each citation take the 32dp line, drawn small; TalkBack skips the dot.
        assertTrue("source target: " + source.getHeight() / d, source.getHeight() >= 32 * d - 1);
        View citeTarget = (View) cite.getParent();
        assertTrue("citation target: " + citeTarget.getWidth() / d + "×" + citeTarget.getHeight() / d, citeTarget.getHeight() >= 32 * d - 1 && citeTarget.getWidth() >= 32 * d - 1);
        assertTrue(citeTarget.hasOnClickListeners());
        assertEquals("출처 1 열기", citeTarget.getContentDescription());
        View dot = exact(panel, "·");
        assertNotNull(dot);
        assertEquals(View.IMPORTANT_FOR_ACCESSIBILITY_NO, dot.getImportantForAccessibility());
        assertEquals(firstTime(found) + "에 나온 소식", time.getContentDescription());
        // A source opens from its name.
        while (shadowOf(app).getNextStartedActivity() != null) { }
        source.performClick();
        assertEquals("https://x.com/keeithsimple31/status/1", shadowOf(app).getNextStartedActivity().getDataString());
        // The buttons: one short row, 복사 beside 다시 찾기, no full-width bar.
        View again = exact(panel, "다시 찾기"), copy = exact(panel, "복사");
        assertNotNull(copy);
        assertSame("one row", again.getParent(), copy.getParent());
        assertTrue("a normal-height pill: " + again.getHeight() / d, again.getHeight() <= 42 * d);
        assertTrue("not the sheet's whole width: " + again.getWidth() / d, again.getWidth() < panel.getWidth() * 0.5f);
        save(panel, "phone");

        // 복사: plain text.
        copy.performClick();
        ClipboardManager clip = app.getSystemService(ClipboardManager.class);
        String copied = clip.getPrimaryClip().getItemAt(0).getText().toString();
        assertTrue(copied, copied.startsWith("• ") && copied.contains(" KST, @keeithsimple31: 12월 1일 종가 $2.22(+27.59%)"));
        assertFalse(copied, copied.contains("http") || copied.contains("[") || copied.contains("**") || copied.contains("]("));
        assertEquals("a blank line between six items", 5, copied.split("\n\n").length - 1);

        // 다시 찾기: one run, followed in this sheet to its new result.
        assertTrue(again.performClick());
        await(() -> grok.asked.size() == 1);
        await(() -> exact(laid(a.sheet), "다시 찾기") != null && findView(laid(a.sheet), v -> v instanceof TextView t && t.getText().toString().contains("코스피가 외국인 매수로")) != null);
        idle(300);
        assertEquals("exactly one run", 1, grok.asked.size());
        assertEquals(1, agentJobs());
        panel = laid(a.sheet);
        assertNotNull("its source from the item's end", exact(panel, "연합뉴스"));
        assertNotNull("another day's time with its day", exact(panel, "11월 29일 14:20"));
    }

    /**
     * 다시 찾기 that fails (review: the failed run replaced the news one could read a minute before): what failed, and under it the
     * result before, dimmed under 지난 결과; 복사 still copies it, and the next opening shows it too.
     */
    @Test public void aFailedSearchKeepsTheResultBeforeIt() throws Exception {
        long found = keepLaes();
        AgentShortcutTests.FakeGrok grok = new AgentShortcutTests.FakeGrok("acct-1").throwing(new IllegalStateException("서버가 바빠요"));
        AgentRunner.grok = grok;
        AgentActivity a = Robolectric.buildActivity(AgentActivity.class, AgentActivity.result(app, AgentPresets.STOCKS)).setup().get();
        await(() -> a.sheet != null && exact(laid(a.sheet), "다시 찾기") != null);
        assertTrue(exact(laid(a.sheet), "다시 찾기").performClick());
        await(() -> grok.asked.size() == 1);
        await(() -> findView(laid(a.sheet), v -> v instanceof TextView t && t.getText().toString().contains("에 막혔어요")) != null && exact(laid(a.sheet), "다시 찾기") != null);
        View panel = laid(a.sheet);
        assertNotNull("the result before, said as such", exact(panel, "지난 결과 · " + AgentActivity.when(found)));
        assertNotNull("its words still there", findView(panel, v -> v instanceof TextView t && t.getText().toString().startsWith("12월 1일 종가 $2.22")));
        exact(panel, "복사").performClick();
        String copied = app.getSystemService(ClipboardManager.class).getPrimaryClip().getItemAt(0).getText().toString();
        assertTrue(copied, copied.contains("@keeithsimple31: 12월 1일 종가 $2.22"));
        a.finish();
        // Opened again: still readable.
        AgentActivity again = Robolectric.buildActivity(AgentActivity.class, AgentActivity.result(app, AgentPresets.STOCKS)).setup().get();
        await(() -> again.sheet != null && exact(laid(again.sheet), "다시 찾기") != null);
        assertNotNull(findView(laid(again.sheet), v -> v instanceof TextView t && t.getText().toString().startsWith("12월 1일 종가 $2.22")));
        assertEquals(1, grok.asked.size());
    }

    /**
     * 다시 찾기 on a preset with a window keeps what it found before while that is still in it (준, 2026-12-02, over the 'laes'
     * sheet: "기존에 찾았던 24시간 내 뉴스가 없어지고 다섯개 밖에 안 떠.. 기존에 찾았던게 다시 찾기 한 시점부터 24시간 내면 남겨줘"):
     * the run three hours ago found six (and one from 25 hours ago is kept with them), the new one finds five; the sheet shows
     * eleven, newest first, says how many are new, and 복사 copies all eleven. Picture: build/agent-keep/merged.png.
     */
    @Test public void aNewSearchKeepsEarlierNewsStillInTheWindow() throws Exception {
        AgentRunner.save(app, List.of(new AgentPresets.Preset(AgentPresets.STOCKS, "laes", "LAES 관련 최신 소식", AgentPresets.GROK, 24)));
        long found = System.currentTimeMillis() - 3 * 3_600_000L;
        java.time.format.DateTimeFormatter f = java.time.format.DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm").withZone(AgentPresets.KST);
        String old = laes(found) + "\n- " + f.format(java.time.Instant.ofEpochMilli(System.currentTimeMillis() - 25 * 3_600_000L))
            + " KST, [@yesterday](https://x.com/yesterday/status/7): 25시간 전에 나온 소식. [[7]](https://x.com/yesterday/status/7)";
        app.getSharedPreferences(HomeActivity.PREFS, 0).edit().putString(AgentRunner.RUNS, Jsons.obj(AgentPresets.STOCKS, Jsons.obj("id", AgentPresets.STOCKS, "name", "laes",
            "engine", "grok", "ok", true, "text", old, "sources", new JSONArray(), "note", "", "by", "Grok · 웹·X 검색", "started", found, "at", found, "hours", 24)).toString()).commit();
        long now = System.currentTimeMillis();
        long[] back = {3, 38, 39, 76, 732};
        String[] who = {"Gul | AI • Quantum • Space Stocks", "Les Tontons Répliqueurs", "Kastriot", "Antonio Costa", "Michael Cole"};
        String[] said = {"Anthropic의 양자 공격 논문에도 $LAES가 27% 올라 2.22달러를 기록했다는 언급.", "SealSQ가 일주일 새 124% 올랐다는 언급.",
            "$LAES 2027년을 돌파의 해로 본다는 글.", "시간외 +8%, 유로넥스트 그로스 파리에서 기존 보통주가 LAES로 거래 시작이라는 글.", "당일 +27.6%에 2.22달러, 거래량 급증이라는 글."};
        StringBuilder fresh = new StringBuilder();
        for (int i = 0; i < back.length; i++) fresh.append(i == 0 ? "" : "\n").append("- ").append(f.format(java.time.Instant.ofEpochMilli(now - back[i] * 60_000L)))
            .append(" KST, [").append(who[i]).append("](https://x.com/p").append(i).append("/status/2").append(i).append("): ").append(said[i])
            .append(" [[").append(i + 1).append("]](https://x.com/p").append(i).append("/status/2").append(i).append(')');
        AgentShortcutTests.FakeGrok grok = new AgentShortcutTests.FakeGrok("acct-1").answer(200, AgentShortcutTests.stream(fresh.toString()));
        AgentRunner.grok = grok;
        AgentActivity a = Robolectric.buildActivity(AgentActivity.class, AgentActivity.result(app, AgentPresets.STOCKS)).setup().get();
        await(() -> a.sheet != null && exact(laid(a.sheet), "다시 찾기") != null);
        assertTrue(exact(laid(a.sheet), "다시 찾기").performClick());
        await(() -> grok.asked.size() == 1);
        await(() -> exact(laid(a.sheet), "다시 찾기") != null && findView(laid(a.sheet), v -> v instanceof TextView t && t.getText().toString().startsWith("Anthropic의 양자")) != null);
        idle(300);
        View panel = laid(a.sheet);
        List<View> times = all(panel, v -> v instanceof TextView t && t.getText().toString().matches("(\\d{1,2}월 \\d{1,2}일 )?\\d{2}:\\d{2}"));
        assertEquals("five new and six from before", 11, times.size());
        long ran = AgentRunner.result(app, AgentPresets.STOCKS).optLong("started");
        long last = Long.MAX_VALUE;
        for (View t : times) {
            long at = dev.jun.gyeot.core.AgentMerge.when(((TextView) t).getText().toString(), ran);
            assertTrue("newest first: " + ((TextView) t).getText(), at > 0 && at <= last);
            last = at;
        }
        assertNotNull("an earlier item kept", findView(panel, v -> v instanceof TextView t && t.getText().toString().startsWith("12월 1일 종가 $2.22")));
        assertNotNull("with its own source", exact(panel, "@keeithsimple31"));
        assertNull("the one from 25 hours ago went", findView(panel, v -> v instanceof TextView t && t.getText().toString().contains("25시간 전에 나온 소식")));
        TextView sub = (TextView) findView(panel, v -> v instanceof TextView t && t.getText().toString().contains("최근 24시간"));
        assertTrue(sub.getText().toString(), sub.getText().toString().endsWith("최근 24시간 · 새\u00a05\u00a0·\u00a0이전\u00a06"));
        // Citations numbered again over the list: eleven marks, 1..11, each opening its own item's address.
        for (int n = 1; n <= 11; n++) assertNotNull("mark " + n, exact(panel, String.valueOf(n)));
        View keeith = exact(panel, "@keeithsimple31");
        while (shadowOf(app).getNextStartedActivity() != null) { }
        keeith.performClick();
        assertEquals("https://x.com/keeithsimple31/status/1", shadowOf(app).getNextStartedActivity().getDataString());
        save(panel, "merged", "agent-keep");
        exact(panel, "복사").performClick();
        String copied = app.getSystemService(ClipboardManager.class).getPrimaryClip().getItemAt(0).getText().toString();
        assertEquals(copied, 11, copied.split("\n\n").length);
        assertFalse(copied, copied.contains("http") || copied.contains("25시간 전"));
        // Opened again later: the same eleven.
        a.finish();
        AgentActivity again = Robolectric.buildActivity(AgentActivity.class, AgentActivity.result(app, AgentPresets.STOCKS)).setup().get();
        await(() -> again.sheet != null && exact(laid(again.sheet), "다시 찾기") != null);
        assertEquals(11, all(laid(again.sheet), v -> v instanceof TextView t && t.getText().toString().matches("(\\d{1,2}월 \\d{1,2}일 )?\\d{2}:\\d{2}")).size());
    }

    /** A preset edited to another request keeps its id; what the old request found is not merged into the new one (review). */
    @Test public void anEditedRequestDoesNotKeepTheOldTopicsNews() throws Exception {
        AgentRunner.save(app, List.of(new AgentPresets.Preset(AgentPresets.STOCKS, "laes", "LAES 관련 최신 소식", AgentPresets.GROK, 24)));
        long found = System.currentTimeMillis() - 3 * 3_600_000L;
        app.getSharedPreferences(HomeActivity.PREFS, 0).edit().putString(AgentRunner.RUNS, Jsons.obj(AgentPresets.STOCKS, Jsons.obj("id", AgentPresets.STOCKS, "name", "증시 뉴스",
            "engine", "grok", "ok", true, "text", laes(found), "sources", new JSONArray(), "note", "", "by", "Grok · 웹·X 검색", "started", found, "at", found, "hours", 24,
            "asked", "한국 증시 최신 뉴스")).toString()).commit();
        java.time.format.DateTimeFormatter f = java.time.format.DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm").withZone(AgentPresets.KST);
        long now = System.currentTimeMillis();
        String fresh = "- " + f.format(java.time.Instant.ofEpochMilli(now - 3 * 60_000L)) + " KST, [@gul](https://x.com/gul/status/21): LAES 새 소식 하나.\n- "
            + f.format(java.time.Instant.ofEpochMilli(now - 40 * 60_000L)) + " KST, [@cole](https://x.com/cole/status/25): LAES 새 소식 둘.";
        AgentShortcutTests.FakeGrok grok = new AgentShortcutTests.FakeGrok("acct-1").answer(200, AgentShortcutTests.stream(fresh));
        AgentRunner.grok = grok;
        AgentActivity a = Robolectric.buildActivity(AgentActivity.class, AgentActivity.result(app, AgentPresets.STOCKS)).setup().get();
        await(() -> a.sheet != null && exact(laid(a.sheet), "다시 찾기") != null);
        assertTrue(exact(laid(a.sheet), "다시 찾기").performClick());
        await(() -> grok.asked.size() == 1);
        await(() -> exact(laid(a.sheet), "다시 찾기") != null && findView(laid(a.sheet), v -> v instanceof TextView t && t.getText().toString().startsWith("LAES 새 소식 하나")) != null);
        idle(300);
        View panel = laid(a.sheet);
        assertEquals("only the new request's two", 2, all(panel, v -> v instanceof TextView t && t.getText().toString().matches("(\\d{1,2}월 \\d{1,2}일 )?\\d{2}:\\d{2}")).size());
        assertNull("no count of earlier ones", findView(panel, v -> v instanceof TextView t && t.getText().toString().contains("이전")));
        assertEquals("LAES 관련 최신 소식", AgentRunner.result(app, AgentPresets.STOCKS).optString("asked"));
    }

    /** No result yet: 찾기, and opening runs nothing. */
    @Test public void withNoResultItSaysFindAndRunsNothing() throws Exception {
        AgentShortcutTests.FakeGrok grok = new AgentShortcutTests.FakeGrok("acct-1").answer(200, AgentShortcutTests.stream(AgentShortcutTests.ANSWER));
        AgentRunner.grok = grok;
        AgentActivity a = Robolectric.buildActivity(AgentActivity.class, AgentActivity.result(app, AgentPresets.STOCKS)).setup().get();
        await(() -> a.sheet != null && exact(laid(a.sheet), "찾기") != null);
        idle(300);
        View panel = laid(a.sheet);
        assertNotNull(exact(panel, "아직 찾은 결과가 없어요. 찾기를 누르면 시작해요."));
        assertNull("nothing to copy", exact(panel, "복사"));
        assertEquals(0, grok.asked.size());
        assertEquals(0, agentJobs());
    }

    /** On the unfolded Fold: wider than the 480dp it was (about 580), readable; the empty sheet too. */
    @Config(qualifiers = "w841dp-h701dp-xxhdpi")
    @Test public void onTheFoldItIsWider() throws Exception {
        AgentActivity empty = Robolectric.buildActivity(AgentActivity.class, AgentActivity.result(app, AgentPresets.STOCKS)).setup().get();
        await(() -> empty.sheet != null && exact(laid(empty.sheet), "찾기") != null);
        float d = app.getResources().getDisplayMetrics().density;
        View blank = laid(empty.sheet);
        assertEquals("wider than before (480dp)", AgentActivity.WIDE * d, blank.getWidth(), 2 * d);
        save(blank, "fold_empty");
        empty.finish();

        keepLaes();
        AgentActivity a = Robolectric.buildActivity(AgentActivity.class, AgentActivity.result(app, AgentPresets.STOCKS)).setup().get();
        await(() -> a.sheet != null && exact(laid(a.sheet), "다시 찾기") != null);
        View panel = laid(a.sheet);
        assertTrue("about a fifth wider than 480dp: " + panel.getWidth() / d, panel.getWidth() >= 560 * d && panel.getWidth() <= 600 * d);
        assertTrue("no taller than 88% of the window", panel.getHeight() <= app.getResources().getDisplayMetrics().heightPixels * 0.88f + 1);
        assertNotNull(exact(panel, "@conluenty"));
        save(panel, "fold");
        assertEquals(0, agentJobs());
    }

    // ── helpers ─────────────────────────────────────────────────────
    private Intent nextAgentSheet() {
        for (Intent i; (i = shadowOf(app).getNextStartedActivity()) != null; )
            if (i.getComponent() != null && AgentActivity.class.getName().equals(i.getComponent().getClassName())) return i;
        return null;
    }
    private static java.util.function.Consumer<String[]> gate(HomeActivity home) throws Exception {
        idle(100);
        WebView web = find(home.getWindow().getDecorView(), WebView.class);
        Object gate = shadowOf(web).getJavascriptInterface("Gyeot");
        Field secret = HomeActivity.class.getDeclaredField("secret"); secret.setAccessible(true);
        String token = (String) secret.get(home);
        Method call = gate.getClass().getDeclaredMethod("call", String.class, String.class, String.class); call.setAccessible(true);
        return a -> { try { call.invoke(gate, token, a[0], a[1]); idle(10); } catch (Exception e) { throw new AssertionError(e); } };
    }
    private static void idle(long ms) { shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(ms)); }
    private static void await(BooleanSupplier holds) throws Exception {
        for (int i = 0; i < 500; i++) { idle(10); if (holds.getAsBoolean()) return; Thread.sleep(20); }
        fail("did not happen in time");
    }
    /** The sheet as its window lays it out: the width it set (Ui.Sheet.show), at most its height share. */
    private static View laid(Dialog d) {
        View decor = d.getWindow().getDecorView();
        var m = decor.getResources().getDisplayMetrics();
        int width = d.getWindow().getAttributes().width;
        if (width <= 0) width = Math.min(m.widthPixels - Math.round(24 * m.density), Math.round(480 * m.density));
        decor.measure(View.MeasureSpec.makeMeasureSpec(width, View.MeasureSpec.EXACTLY), View.MeasureSpec.makeMeasureSpec(m.heightPixels, View.MeasureSpec.AT_MOST));
        decor.layout(0, 0, decor.getMeasuredWidth(), decor.getMeasuredHeight());
        return decor;
    }
    private static int top(View v) { int[] at = new int[2]; offset(v, at); return at[1]; }
    private static int left(View v) { int[] at = new int[2]; offset(v, at); return at[0]; }
    private static void offset(View v, int[] at) {
        for (View x = v; x != null; x = x.getParent() instanceof View p ? p : null) { at[0] += x.getLeft() - x.getScrollX(); at[1] += x.getTop() - x.getScrollY(); }
    }
    private static <T> T find(View v, Class<T> type) {
        if (type.isInstance(v)) return type.cast(v);
        if (v instanceof ViewGroup g) for (int i = 0; i < g.getChildCount(); i++) { T t = find(g.getChildAt(i), type); if (t != null) return t; }
        return null;
    }
    private static List<View> all(View v, Predicate<View> match) { List<View> out = new ArrayList<>(); collect(v, match, out); return out; }
    private static void collect(View v, Predicate<View> match, List<View> out) {
        if (match.test(v)) out.add(v);
        if (v instanceof ViewGroup g) for (int i = 0; i < g.getChildCount(); i++) collect(g.getChildAt(i), match, out);
    }
    private static View findView(View v, Predicate<View> match) { List<View> out = all(v, match); return out.isEmpty() ? null : out.get(0); }
    private static View exact(View root, String words) { return findView(root, x -> x instanceof TextView t && x.isShown() && t.getText().toString().equals(words)); }
    /** The sheet over a dimmed screen, at the bottom as it shows, to build/agent-sheet for 준. */
    private static void save(View panel, String name) throws Exception { save(panel, name, "agent-sheet"); }
    private static void save(View panel, String name, String folder) throws Exception {
        var m = panel.getResources().getDisplayMetrics();
        Bitmap b = Bitmap.createBitmap(m.widthPixels, Math.max(m.heightPixels, panel.getHeight() + 40), Bitmap.Config.ARGB_8888);
        Canvas c = new Canvas(b); c.drawColor(0xff2b2440); c.drawColor(0x66000000);
        c.save(); c.translate((b.getWidth() - panel.getWidth()) / 2f, b.getHeight() - panel.getHeight() - 24 * m.density); panel.draw(c); c.restore();
        File dir = new File(new File(System.getProperty("ui.output", "build/ui-verification")).getParentFile(), folder); dir.mkdirs();
        try (FileOutputStream out = new FileOutputStream(new File(dir, name + ".png"))) { b.compress(Bitmap.CompressFormat.PNG, 100, out); }
    }
}
