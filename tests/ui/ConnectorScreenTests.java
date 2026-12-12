package dev.jun.gyeot;

import android.app.Activity;
import android.app.Dialog;
import android.content.Intent;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.os.Looper;
import android.text.Layout;
import android.view.View;
import android.view.ViewGroup;
import android.widget.TextView;
import java.io.File;
import java.io.FileOutputStream;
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
import org.robolectric.shadows.ShadowDialog;
import static org.junit.Assert.*;
import static org.robolectric.Shadows.shadowOf;

/**
 * 커넥터 추가 (준: "들퍼레앱을 트레이딩뷰 mcp 연결해줘", "커넥터당 16개 제한을 없애면 되잖아"): the sheet offers TradingView beside
 * Runpod as a compact list row that signs in through the browser, each row leaving once its server is added; a TradingView
 * connector keeps all 38 tools (reads first, so a request with room for only part keeps every connector's reads); the
 * teacher's connectors fill only the room its own functions leave. The sign-in itself needs 준's TradingView account.
 */
@RunWith(RobolectricTestRunner.class)
@Config(sdk=35, application=GyeotApp.class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
public class ConnectorScreenTests {
    @After public void tearDown() { store().saveConnectors(new JSONArray()); }

    private static AppStore store() { return ((GyeotApp) RuntimeEnvironment.getApplication()).store(); }
    private static View find(View view, Predicate<View> match) {
        if (match.test(view)) return view;
        if (view instanceof ViewGroup g) for (int i = 0; i < g.getChildCount(); i++) { View c = find(g.getChildAt(i), match); if (c != null) return c; }
        return null;
    }
    private static TextView text(View root, String exact) { return (TextView) find(root, x -> x instanceof TextView t && x.isShown() && t.getText().toString().equals(exact)); }
    private static TextView starts(View root, String start) { return (TextView) find(root, x -> x instanceof TextView t && x.isShown() && t.getText().toString().startsWith(start)); }
    private static void settle(Activity a) {
        View d = a.getWindow().getDecorView(); var m = d.getResources().getDisplayMetrics();
        for (int i = 0; i < 3; i++) {
            d.measure(View.MeasureSpec.makeMeasureSpec(m.widthPixels, View.MeasureSpec.EXACTLY), View.MeasureSpec.makeMeasureSpec(m.heightPixels, View.MeasureSpec.EXACTLY));
            d.layout(0, 0, d.getMeasuredWidth(), d.getMeasuredHeight()); shadowOf(Looper.getMainLooper()).idle();
        }
    }
    private static View sheetView(Dialog d) {
        View decor = d.getWindow().getDecorView(); var m = decor.getResources().getDisplayMetrics();
        int width = Math.min(m.widthPixels - Math.round(24 * m.density), Math.round(480 * m.density));
        for (int i = 0; i < 2; i++) {
            decor.measure(View.MeasureSpec.makeMeasureSpec(width, View.MeasureSpec.EXACTLY), View.MeasureSpec.makeMeasureSpec(Math.round(m.heightPixels * .9f), View.MeasureSpec.AT_MOST));
            decor.layout(0, 0, decor.getMeasuredWidth(), decor.getMeasuredHeight()); shadowOf(Looper.getMainLooper()).idle();
        }
        return decor;
    }
    private static void shot(View v, String name) throws Exception {
        Bitmap b = Bitmap.createBitmap(v.getWidth(), v.getHeight(), Bitmap.Config.ARGB_8888);
        Canvas c = new Canvas(b); c.drawColor(Ui.BG); v.draw(c);
        File dir = new File(System.getProperty("ui.output", "build/ui-verification"), "connectors"); dir.mkdirs();
        try (FileOutputStream out = new FileOutputStream(new File(dir, name + ".png"))) { b.compress(Bitmap.CompressFormat.PNG, 100, out); }
    }
    private static View clickable(View v) { while (!v.isClickable() && v.getParent() instanceof View p) v = p; return v; }
    /** 설정 → 커넥터 → 커넥터 추가, and the sheet it opens. */
    private static View addSheet(Activity a) {
        settle(a);
        TextView add = text(a.getWindow().getDecorView(), "커넥터 추가"); assertNotNull("커넥터 추가 row", add);
        assertTrue(clickable(add).performClick()); shadowOf(Looper.getMainLooper()).idle();
        return sheetView(ShadowDialog.getLatestDialog());
    }
    private static Activity connectorsPage() { return Robolectric.buildActivity(MainActivity.class, new Intent().putExtra(MainActivity.SETTINGS_PAGE, "connectors")).setup().get(); }
    /** TradingView's tools as its docs list them: 38, the 13 that may change data marked so by the server. */
    static JSONArray tradingViewListed() throws Exception {
        String[] writes = {"get_active_watchlist", "create_watchlist", "delete_watchlist", "add_to_watchlist", "remove_from_watchlist", "update_watchlist",
            "create_alert", "update_alert", "delete_alert", "stop_alerts", "restart_alerts", "create_pine_script", "update_pine_script"};
        String[] all = {"list_watchlists", "get_watchlist", "get_active_watchlist", "create_watchlist", "delete_watchlist", "add_to_watchlist", "remove_from_watchlist",
            "update_watchlist", "get_ohlcv", "get_economic_data", "get_economic_symbols", "search_symbols", "get_symbol_data", "run_screener", "get_symbol_data_batch",
            "get_screener_columns", "get_technicals_rating", "get_news", "get_news_story", "get_documents", "get_document_view", "get_economic_calendar", "create_alert",
            "update_alert", "delete_alert", "stop_alerts", "restart_alerts", "list_alerts", "get_alerts", "get_alerts_log", "search_pine_scripts", "get_pine_script_info",
            "get_pine_script_source", "validate_pine_script", "create_pine_script", "update_pine_script", "run_pine_indicator", "run_pine_backtest"};
        java.util.Set<String> w = java.util.Set.of(writes);
        JSONArray out = new JSONArray();
        for (String name : all) out.put(new JSONObject().put("name", name).put("description", "TradingView " + name).put("inputSchema", new JSONObject().put("type", "object"))
            .put("annotations", new JSONObject().put("readOnlyHint", !w.contains(name))));
        return out;
    }
    private static void addTradingView() throws Exception {
        JSONArray tools = dev.jun.gyeot.core.Mcp.tools("TradingView", "tradingview", tradingViewListed());
        store().saveConnectors(new JSONArray().put(new JSONObject().put("id", "tv1").put("name", "TradingView").put("host", "mcp.tradingview.com").put("auth", "oauth").put("slug", "tradingview").put("tools", tools)));
    }

    @Test @Config(qualifiers="w411dp-h891dp") public void tradingViewSignsInFromTheSheet() throws Exception { offers("phone"); }
    @Test @Config(qualifiers="w841dp-h701dp") public void tradingViewSignsInFromTheSheetOnTheFold() throws Exception { offers("fold"); }
    private void offers(String size) throws Exception {
        store().saveConnectors(new JSONArray());
        Activity a = connectorsPage();
        View sheet = addSheet(a);
        float dp = sheet.getResources().getDisplayMetrics().density;
        for (String name : new String[]{"Runpod", "TradingView"}) {
            TextView title = text(sheet, name); assertNotNull(name + " row", title);
            View row = clickable(title);
            // A list row in a group like 설정's own (title and a two-line subtitle), not a tile or a 48dp bar across the sheet.
            assertTrue(name + " row is a list row, not a big card: " + row.getHeight() / dp + "dp", row.getHeight() <= 88 * dp);
            assertTrue(name + " row fits the sheet", row.getWidth() <= sheet.getWidth());
        }
        TextView about = starts(sheet, "시세·차트·스크리너");
        assertNotNull("what TradingView does and how it signs in", about);
        Layout l = about.getLayout();
        assertTrue("whole in two lines, not cut", l != null && l.getLineCount() <= 2 && l.getEllipsisCount(l.getLineCount() - 1) == 0);
        assertTrue("says it needs its paid plan", about.getText().toString().contains("유료 플랜"));
        assertNotNull("no cap per connector any more", starts(sheet, "주소·토큰·로그인은 이 기기에 암호화해 두고 그 서버로만 보내요. 서버의 도구를 모두 써요."));
        assertNull("the old 16 is gone", find(sheet, x -> x instanceof TextView t && t.getText().toString().contains("16개까지")));
        shot(sheet, "add_" + size);
    }

    @Test @Config(qualifiers="w411dp-h891dp") public void anAddedTradingViewKeepsEveryToolAndLeavesTheSheet() throws Exception {
        addTradingView();
        assertEquals("all 38 saved (before: 16)", 38, store().connectors().getJSONObject(0).getJSONArray("tools").length());
        // Reads first, so a request with room for only part keeps the reads.
        JSONArray declared = store().connectorDeclarations();
        assertEquals(38, declared.length());
        assertEquals("tradingview__list_watchlists", declared.getJSONObject(0).getString("name"));
        assertEquals("the first write after the 25 reads", "tradingview__get_active_watchlist", declared.getJSONObject(25).getString("name"));
        Activity a = connectorsPage(); settle(a);
        assertNotNull("its row says all its tools", starts(a.getWindow().getDecorView(), "도구 38개 · mcp.tradingview.com"));
        View sheet = addSheet(a);
        assertNull("TradingView leaves 커넥터 추가 once added", text(sheet, "TradingView"));
        assertNotNull("Runpod still offered", text(sheet, "Runpod"));
        // The teacher's connectors: every one that fits beside its own; a small room keeps the reads.
        MainTools.Connectors fitted = new MainTools.Connectors(store(), () -> false, 10);
        assertEquals(10, fitted.declarations().length());
        assertEquals("tradingview__list_watchlists", fitted.declarations().getJSONObject(0).getString("name"));
        assertEquals("all where they fit", 38, new MainTools.Connectors(store(), () -> false).declarations().length());
        WorkTools teacher = TeacherTools.build(RuntimeEnvironment.getApplication(), store(), "t1", () -> false);
        assertTrue("the teacher's request stays within one request's ceiling", teacher.declarations().length() <= dev.jun.gyeot.core.Mcp.FUNCTIONS_MAX - dev.jun.gyeot.core.Mcp.PROVIDER_TOOLS);
        assertTrue("and has TradingView's tools", teacher.declarations().toString().contains("tradingview__get_ohlcv"));
    }
}
