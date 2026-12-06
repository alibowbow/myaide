package dev.jun.gyeot;

import android.content.Intent;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.os.Looper;
import android.view.View;
import android.view.ViewGroup;
import android.widget.TextView;
import dev.jun.gyeot.core.WorkBook;
import java.io.File;
import java.io.FileOutputStream;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.function.Predicate;
import org.json.JSONArray;
import org.json.JSONObject;
import org.junit.After;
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
 * 메인 대화 keeps what each answer was made from (준's 스샷: GPT-6.2-Sol analysed NET "TradingView … 기준", then "트레이딩뷰 mcp
 * 사용한거야?" got "MCP를 실제로 사용했는지는 확인할 수 없어요 · 기록에는 MCP 호출이나 조회 결과가 없어요" and "어떤 원본 데이터를
 * 썼는지 확인할 수 없어요 … 정정할게요"): the history held only the answers' words. Here a fake AI calls TradingView's
 * functions in its first answer; the next question's request says so after that answer's quoted text, an answer that ran none
 * says none, and the answer's foot names TradingView. The AI and the connector are fakes: never the network.
 */
@RunWith(RobolectricTestRunner.class)
@Config(sdk=35, application=GyeotApp.class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
public class MainChatToolsTests {
    private MainChatEngine engine;
    @After public void tearDown() {
        if (engine != null) engine.close();
        AppStore store = ((GyeotApp) RuntimeEnvironment.getApplication()).store();
        store.saveConnectors(new JSONArray()); store.mainChat.clear();
    }
    private static void idle() { shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(200)); }
    private static View find(View view, Predicate<View> match) {
        if (match.test(view)) return view;
        if (view instanceof ViewGroup g) for (int i = 0; i < g.getChildCount(); i++) { View c = find(g.getChildAt(i), match); if (c != null) return c; }
        return null;
    }
    private static List<String> texts(View root) { List<String> out = new ArrayList<>(); find(root, v -> { if (v instanceof TextView t) out.add(t.getText().toString()); return false; }); return out; }
    private static void settle(android.app.Activity a) {
        View d = a.getWindow().getDecorView(); var m = d.getResources().getDisplayMetrics();
        for (int i = 0; i < 3; i++) {
            d.measure(View.MeasureSpec.makeMeasureSpec(m.widthPixels, View.MeasureSpec.EXACTLY), View.MeasureSpec.makeMeasureSpec(m.heightPixels, View.MeasureSpec.EXACTLY));
            d.layout(0, 0, d.getMeasuredWidth(), d.getMeasuredHeight()); idle();
        }
    }
    private static void shot(View v, String name) throws Exception {
        Bitmap b = Bitmap.createBitmap(v.getWidth(), v.getHeight(), Bitmap.Config.ARGB_8888);
        Canvas c = new Canvas(b); c.drawColor(Ui.BG); v.draw(c);
        File dir = new File(System.getProperty("ui.output", "build/ui-verification"), "main-chat-tools"); dir.mkdirs();
        try (FileOutputStream out = new FileOutputStream(new File(dir, name + ".png"))) { b.compress(Bitmap.CompressFormat.PNG, 100, out); }
    }
    private void done(AppStore store, long reply) throws Exception {
        for (int i = 0; i < 200 && !"done".equals(store.mainChat.message(reply).optString("state")); i++) { Thread.sleep(25); idle(); }
        assertEquals("answered: " + store.mainChat.message(reply), "done", store.mainChat.message(reply).optString("state"));
    }

    @Test @Config(qualifiers = "w411dp-h891dp-xxhdpi") public void whatAnAnswerRanIsKeptOnThePhone() throws Exception { kept("phone"); }
    @Test @Config(qualifiers = "w841dp-h701dp") public void whatAnAnswerRanIsKeptOnTheFold() throws Exception { kept("fold"); }
    private void kept(String size) throws Exception {
        GyeotApp app = (GyeotApp) RuntimeEnvironment.getApplication();
        AppStore store = BrowserModelTests.antigravity();
        store.settings.edit().putString("mainChatModels", new JSONObject().put("engine", WorkBook.ANTIGRAVITY).put("models", new JSONObject().put(WorkBook.ANTIGRAVITY, "gemini-4-neon-high"))
            .put("efforts", new JSONObject()).put("speeds", new JSONObject()).put("team", new JSONObject().put("enabled", false).put("profiles", new JSONArray())).toString()).commit();
        JSONArray listed = new JSONArray();
        for (String name : new String[] {"get_ohlcv", "get_symbol_data", "get_technicals_rating"})
            listed.put(new JSONObject().put("name", name).put("description", "TradingView " + name).put("inputSchema", new JSONObject().put("type", "object")).put("annotations", new JSONObject().put("readOnlyHint", true)));
        store.saveConnectors(new JSONArray().put(new JSONObject().put("id", "tv1").put("name", "TradingView").put("host", "mcp.tradingview.com").put("auth", "oauth").put("slug", "tradingview")
            .put("tools", dev.jun.gyeot.core.Mcp.tools("TradingView", "tradingview", listed))));
        List<String> inputs = new CopyOnWriteArrayList<>(), instructions = new CopyOnWriteArrayList<>(), ran = new CopyOnWriteArrayList<>();
        MainChatEngine.Provider fake = new MainChatEngine.Provider() {
            @Override public String complete(JSONObject selection, String i, String input, Runnable guard, java.util.concurrent.atomic.AtomicReference<Runnable> cancel) { return "요약"; }
            @Override public WorkTools tools(JSONObject selection, java.util.concurrent.atomic.AtomicReference<Runnable> cancel, java.util.function.BooleanSupplier stopped) {
                return new WorkTools() {
                    @Override JSONArray declarations() { return store.connectorDeclarations(); }
                    @Override JSONObject run(String name, Object arguments) {
                        ran.add(name);
                        try { return name.endsWith("get_symbol_data") ? new JSONObject().put("error", "TradingView 하루 호출 한도") : new JSONObject().put("ok", true).put("close", 373.65); }
                        catch (org.json.JSONException e) { throw new IllegalStateException(e); }
                    }
                };
            }
            @Override public MainAdapters.Reply reply(JSONObject selection, dev.jun.gyeot.core.MainRequest request, WorkTools tools, Runnable guard, java.util.concurrent.atomic.AtomicReference<Runnable> cancel) {
                inputs.add(request.input()); instructions.add(request.instructions());
                if (inputs.size() == 1) {
                    // The first answer really reads the chart: two candles reads and one that fails.
                    tools.run("tradingview__get_ohlcv", new JSONObject()); tools.run("tradingview__get_ohlcv", new JSONObject()); tools.run("tradingview__get_symbol_data", new JSONObject());
                    return new MainAdapters.Reply("NET 종가는 $373.65예요.", new JSONArray(), "");
                }
                return new MainAdapters.Reply(inputs.size() == 2 ? "네, 직전 답은 TradingView의 get_ohlcv로 읽었어요." : "그 답은 도구 없이 썼어요.", new JSONArray(), "");
            }
        };
        engine = new MainChatEngine(app, store, store.mainChat, fake);

        long first = engine.enqueue("나스닥 net 차트분석해줘"); done(store, first);
        assertEquals("the functions really ran", List.of("tradingview__get_ohlcv", "tradingview__get_ohlcv", "tradingview__get_symbol_data"), ran);
        JSONArray record = new JSONObject(store.mainChat.message(first).optString("usage")).getJSONArray("tools");
        assertEquals("kept with the answer, under its connector and the server's tool: " + record, 2, record.length());
        assertEquals("TradingView", record.getJSONObject(0).optString("label"));
        assertEquals("get_ohlcv", record.getJSONObject(0).optString("tool"));
        assertEquals(2, record.getJSONObject(0).optInt("n"));
        assertEquals("a failed run is kept as failed", 1, record.getJSONObject(1).optInt("failed"));
        assertTrue("the model is told to name only sources it used: " + instructions.get(0), instructions.get(0).contains("Name a data source (a connector such as TradingView"));

        long second = engine.enqueue("트레이딩뷰 mcp 사용한거야?"); done(store, second);
        String asked = inputs.get(1);
        assertTrue("the next request says what the answer ran, after its quoted text: " + asked.substring(Math.max(0, asked.indexOf("NET 종가") - 80), Math.min(asked.length(), asked.indexOf("NET 종가") + 200)),
            asked.contains("NET 종가는 $373.65예요.\" [tools used: TradingView (get_ohlcv ×2; get_symbol_data ×1, failed 1)]"));
        assertTrue("and what the record means", asked.contains("[tools used: …] lists the functions it really ran"));
        assertEquals("an answer that ran none is kept as none", 0, new JSONObject(store.mainChat.message(second).optString("usage")).getJSONArray("tools").length());

        engine.enqueue("그럼 어떤데이터로 분석한거야?");
        for (int i = 0; i < 200 && inputs.size() < 3; i++) { Thread.sleep(25); idle(); }
        assertTrue("an answer that ran none says so: " + inputs.get(2).substring(Math.max(0, inputs.get(2).indexOf("직전 답은") - 40)),
            inputs.get(2).contains("get_ohlcv로 읽었어요.\" [tools used: none]"));

        // The answer's foot names it, beside its time and model; 이 답의 정보 lists each tool.
        MainActivity a = Robolectric.buildActivity(MainActivity.class, new Intent().putExtra(MainNavigation.TARGET, "chat")).setup().get();
        settle(a); Thread.sleep(200); settle(a);
        View decor = a.getWindow().getDecorView();
        TextView foot = (TextView) find(decor, v -> v instanceof TextView t && t.getText().toString().contains("TradingView 3회(실패 1)"));
        assertNotNull("the first answer's foot names TradingView: " + texts(decor), foot);
        assertTrue("one small line, inside the screen", foot.getLineCount() <= 1 && foot.getRight() <= decor.getWidth());
        String said = foot.getText().toString(); int shownTo = foot.getLayout().getEllipsisCount(0) > 0 ? foot.getLayout().getEllipsisStart(0) : said.length();
        assertTrue("TradingView is never the part a narrow line cuts: " + said.substring(0, shownTo) + "…", said.substring(0, shownTo).contains("TradingView 3회(실패 1)"));
        foot.requestRectangleOnScreen(new android.graphics.Rect(0, -foot.getHeight() * 6, foot.getWidth(), foot.getHeight() * 8), true); settle(a);
        shot(decor, "foot_" + size);
        assertEquals("the answers that ran none name nothing", 1, texts(decor).stream().filter(t -> t.contains("회(") || t.contains("TradingView 3회")).count());
        assertEquals("쓴 도구 · TradingView get_ohlcv 2회, get_symbol_data 1회(실패 1)", dev.jun.gyeot.core.ToolsUsed.info(record));
    }
}
