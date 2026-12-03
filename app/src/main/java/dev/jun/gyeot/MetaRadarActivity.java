package dev.jun.gyeot;

import android.app.Activity;
import android.content.Intent;
import android.graphics.Insets;
import android.net.Uri;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.view.WindowInsets;
import android.webkit.JavascriptInterface;
import android.webkit.WebResourceRequest;
import android.webkit.WebResourceResponse;
import android.webkit.WebSettings;
import android.webkit.WebView;
import android.webkit.WebViewClient;
import android.widget.FrameLayout;
import dev.jun.gyeot.core.radar.Engine;
import dev.jun.gyeot.core.radar.Events;
import dev.jun.gyeot.core.radar.Pages;
import dev.jun.gyeot.core.radar.Radar;
import dev.jun.gyeot.core.radar.RadarStore;
import dev.jun.gyeot.core.radar.ThemeBook;
import java.io.ByteArrayInputStream;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import org.json.JSONArray;
import org.json.JSONObject;
import static dev.jun.gyeot.Ui.*;

/**
 * 메타 레이더's screen: its own page (assets/radar/radar.html) in a web view, the app's colors put in, its data served at
 * /api/* from the radar's files (core/radar/Pages: no network on the way), and a few actions through one bridge (RadarApp:
 * refresh, stop, settings, a theme's status, a theme added, an AI look asked for one theme, a link opened in the app's browser).
 * The page shows text the AIs and web pages wrote: it puts all of it in as text, never as HTML. Nothing here trades.
 */
public final class MetaRadarActivity extends Activity {
    static final String THEME = "gyeot.radar_theme";
    static final String BASE = "https://radar.gyeot.invalid/";
    private final Handler main = new Handler(Looper.getMainLooper());
    private WebView web;
    private RadarEngine engine;
    private boolean destroyed, ready;
    private final Runnable changed = () -> main.post(this::pushStatus);
    private final java.util.concurrent.atomic.AtomicBoolean asking = new java.util.concurrent.atomic.AtomicBoolean();

    @Override public void onCreate(Bundle state) {
        super.onCreate(state);
        new Ui(this);
        engine = RadarEngine.get(this);
        FrameLayout root = new FrameLayout(this); root.setBackgroundColor(BG);
        root.setOnApplyWindowInsetsListener((v, insets) -> {
            Insets bars = insets.getInsets(WindowInsets.Type.systemBars() | WindowInsets.Type.displayCutout());
            v.setPadding(bars.left, bars.top, bars.right, Math.max(bars.bottom, insets.getInsets(WindowInsets.Type.ime()).bottom)); return insets;
        });
        setContentView(root); root.requestApplyInsets();
        try { web = web(); root.addView(web, new FrameLayout.LayoutParams(-1, -1)); }
        catch (RuntimeException unavailable) {
            android.widget.TextView none = new Ui(this).label("이 기기에서 웹 화면을 열지 못했어요.", 14, MUTED);
            none.setPadding(48, 80, 48, 0); root.addView(none); return;
        }
        String theme = getIntent().getStringExtra(THEME);
        web.loadUrl(BASE + (theme == null || theme.isBlank() ? "" : "#theme=" + Uri.encode(theme)));
    }
    @Override protected void onResume() { super.onResume(); engine.listen(changed); pushStatus(); }
    @Override protected void onPause() { engine.unlisten(changed); super.onPause(); }
    @Override protected void onDestroy() { destroyed = true; engine.unlisten(changed); if (web != null) { web.destroy(); web = null; } super.onDestroy(); }
    @Override protected void onNewIntent(Intent intent) {
        super.onNewIntent(intent); setIntent(intent);
        String theme = intent.getStringExtra(THEME);
        if (web != null && theme != null && !theme.isBlank()) web.evaluateJavascript("window.radarOpen&&radarOpen(" + JSONObject.quote(theme) + ")", null);
    }
    @Override public void onBackPressed() {
        if (web == null) { leave(); return; }
        web.evaluateJavascript("(function(){try{return window.radarBack&&window.radarBack()?1:0}catch(e){return 0}})()", r -> { if (!destroyed && !"1".equals(r)) leave(); });
    }
    private void leave() { if (!HtmlWallpaper.backHome(this)) finish(); }

    /** The engine's state to the page (running, what it is doing, notes): it redraws the bar, and the tab when a run ended. */
    private void pushStatus() {
        if (destroyed || web == null || !ready) return;
        String s = engine.status().toString();
        web.evaluateJavascript("window.radarStatus&&radarStatus(" + s + ")", null);
    }

    private WebView web() {
        WebView view = new WebView(this);
        WebSettings s = view.getSettings();
        s.setJavaScriptEnabled(true); s.setDomStorageEnabled(true);
        s.setAllowFileAccess(false); s.setAllowContentAccess(false); s.setMixedContentMode(WebSettings.MIXED_CONTENT_NEVER_ALLOW);
        s.setSupportMultipleWindows(false); s.setJavaScriptCanOpenWindowsAutomatically(false);
        s.setBlockNetworkLoads(false); s.setSupportZoom(false); s.setBuiltInZoomControls(false);
        try { s.setSafeBrowsingEnabled(true); } catch (RuntimeException ignored) {}
        view.setBackgroundColor(BG);
        view.addJavascriptInterface(new Bridge(), "RadarApp");
        view.setWebViewClient(new WebViewClient() {
            @Override public boolean shouldOverrideUrlLoading(WebView v, WebResourceRequest request) {
                String url = request.getUrl().toString();
                if (url.startsWith(BASE)) return false;
                if (request.isForMainFrame() && (url.startsWith("https://") || url.startsWith("http://"))) open(url);
                return true;
            }
            @Override public void onPageFinished(WebView v, String url) { ready = true; pushStatus(); }
            @Override public WebResourceResponse shouldInterceptRequest(WebView v, WebResourceRequest request) {
                Uri u = request.getUrl();
                if (!u.toString().startsWith(BASE)) return blocked();
                String path = u.getPath() == null ? "/" : u.getPath();
                if (path.equals("/") || path.equals("/index.html")) return page();
                if (path.startsWith("/api/")) return json(api(path.substring(5), u));
                return blocked();
            }
        });
        return view;
    }
    /** The page with the app's colors (light or dark as the app is) in its CSS variables. */
    private WebResourceResponse page() {
        try (java.io.InputStream in = getAssets().open("radar/radar.html")) {
            String html = new String(in.readAllBytes(), StandardCharsets.UTF_8).replace("/*APP_COLORS*/", colors());
            return new WebResourceResponse("text/html", "utf-8", new ByteArrayInputStream(html.getBytes(StandardCharsets.UTF_8)));
        } catch (Exception e) { return blocked(); }
    }
    static String colors() {
        return String.format(Locale.ROOT, ":root{--bg:%s;--card:%s;--raised:%s;--fill:%s;--text:%s;--muted:%s;--accent:%s;--accent-soft:%s;--on-accent:%s;--error:%s;--success:%s;--warning:%s;--line:%s;color-scheme:%s}",
                css(BG), css(CARD), css(RAISED), css(FILL), css(TEXT), css(MUTED), css(ACCENT), css(ACCENT_SOFT), css(ON_ACCENT), css(ERROR), css(SUCCESS), css(WARNING), css(SEPARATOR), DARK ? "dark" : "light");
    }
    static String css(int c) { return String.format(Locale.ROOT, "rgba(%d,%d,%d,%.3f)", (c >> 16) & 255, (c >> 8) & 255, c & 255, ((c >>> 24) & 255) / 255.0); }
    private static WebResourceResponse json(JSONObject o) {
        WebResourceResponse r = new WebResourceResponse("application/json", "utf-8", new ByteArrayInputStream(o.toString().getBytes(StandardCharsets.UTF_8)));
        r.setResponseHeaders(java.util.Map.of("Cache-Control", "no-store"));
        return r;
    }
    private static WebResourceResponse blocked() { return new WebResourceResponse("text/plain", "utf-8", 404, "Not Found", java.util.Map.of(), new ByteArrayInputStream(new byte[0])); }

    /** One /api/ answer (on the web view's loading thread: files only, never the network). */
    JSONObject api(String what, Uri u) {
        long now = System.currentTimeMillis();
        RadarStore store = engine.store;
        try {
            if (what.equals("status")) {
                JSONObject s = engine.status();
                s.put("started_radar", store.settings().optBoolean("started"));
                s.put("has_data", hasData(store));
                return s;
            }
            if (what.equals("settings")) return Pages.settings(store).put("engines", engines());
            if (what.equals("journal")) return Pages.journal(store, now);
            if (what.equals("desk")) return Pages.desk(store, engine.routing(), store.settings().optInt("ai_per_day", 16), now);
            if (what.equals("backtest")) {
                return Pages.backtest(store, u.getQueryParameter("id") == null ? "" : u.getQueryParameter("id"), number(u, "from"), number(u, "to"),
                        u.getQueryParameter("th") == null ? 60 : Double.parseDouble(u.getQueryParameter("th")), now);
            }
            // Nothing read from the market yet (before the first 시작): the page says what the radar does and offers 시작.
            Radar.Run r = hasData(store) ? engine.current() : null;
            if (r == null) return new JSONObject().put("empty", true);
            return switch (what) {
                case "overview" -> Pages.overview(store, r, engine.notes(), now);
                case "detail" -> Pages.detail(store, r, u.getQueryParameter("id") == null ? "" : u.getQueryParameter("id"), now);
                case "graph" -> Pages.graph(store, r, now);
                case "scanner" -> Pages.scanner(store, r, now);
                default -> new JSONObject().put("error", "모르는 요청이에요.");
            };
        } catch (Exception e) {
            try { return new JSONObject().put("error", e.getMessage() == null ? e.getClass().getSimpleName() : e.getMessage()); }
            catch (org.json.JSONException never) { return new JSONObject(); }
        }
    }
    static boolean hasData(RadarStore store) { return store.read("state.json").length() > 0 || store.read("market.json").length() > 0; }
    private static int number(Uri u, String k) {
        try { String v = u.getQueryParameter(k); return v == null || v.isBlank() ? 0 : Integer.parseInt(v); } catch (NumberFormatException e) { return 0; }
    }
    /** The connected AIs the settings can name, with whether each costs money on its own (paid_ok asks the user for those). */
    private JSONArray engines() {
        JSONArray out = new JSONArray();
        try {
            AppStore app = ((GyeotApp) getApplication()).store();
            for (dev.jun.gyeot.core.radar.Agents.Option o : RadarAgents.options(app, java.util.Set.copyOf(RadarEngine.engines()), null))
                out.put(new JSONObject().put("engine", o.engine()).put("label", o.label()).put("web", o.web()).put("x", o.x())
                        .put("paid", isPaid(app, o.engine())));
        } catch (Exception unreadable) { /* the settings page says none */ }
        return out;
    }
    private static boolean isPaid(AppStore app, String engine) {
        dev.jun.gyeot.core.Prices.Billing b = dev.jun.gyeot.core.Prices.billing(engine, app.usageRoute(engine), "", false, false);
        return "gemini".equals(engine) || b != dev.jun.gyeot.core.Prices.Billing.PLAN && b != dev.jun.gyeot.core.Prices.Billing.FREE;
    }

    private void open(String url) {
        main.post(() -> { try { BrowserActivity.open(this, url); } catch (Exception ignored) {} });
    }

    /** The page's few actions. Each runs off the main thread (a binder thread) and answers in words or JSON. */
    final class Bridge {
        @JavascriptInterface public String refresh() {
            try {
                JSONObject s = engine.store.settings();
                if (!s.optBoolean("started")) { s = new JSONObject(s.toString()).put("started", true); engine.store.putSettings(s); RadarJob.schedule(MetaRadarActivity.this); }
            } catch (Exception ignored) { }
            return engine.start(true) ? "" : "이미 새로 고치는 중이에요.";
        }
        @JavascriptInterface public void stop() { engine.stop(); }
        @JavascriptInterface public String saveSettings(String json) {
            try {
                JSONObject saved = Pages.saveSettings(engine.store, new JSONObject(json), RadarEngine.engines(), System.currentTimeMillis());
                RadarJob.schedule(MetaRadarActivity.this);
                return saved.toString();
            } catch (Exception e) { return "{\"error\":" + JSONObject.quote(e.getMessage() == null ? "저장하지 못했어요." : e.getMessage()) + "}"; }
        }
        /** A theme's status: active (watched), candidate, archived (kept, not computed). Never deleted. */
        @JavascriptInterface public String setStatus(String id, String status) {
            if (!List.of("active", "candidate", "archived").contains(status)) return "그 상태로는 바꿀 수 없어요.";
            try {
                long now = System.currentTimeMillis();
                ThemeBook book = engine.store.themes(now);
                ThemeBook.Theme t = book.theme(id);
                if (t == null) return "테마를 찾지 못했어요.";
                String before = t.status;
                if (!book.setStatus(id, status, now)) return "";
                engine.store.putThemes(book);
                engine.store.audit("theme_status", new JSONObject().put("theme", id).put("from", before).put("to", status).put("by", "user"), now);
                recompute();
                return "";
            } catch (Exception e) { return "바꾸지 못했어요: " + e.getMessage(); }
        }
        /** A theme the user names: watched from now, its tickers as unverified members until a source says how they relate. */
        @JavascriptInterface public String addTheme(String name, String keywords, String symbols) {
            if (name == null || name.isBlank()) return "이름을 적어 주세요.";
            try {
                long now = System.currentTimeMillis();
                ThemeBook book = engine.store.themes(now);
                List<String> words = split(keywords, false), syms = split(symbols, true);
                String id = book.addCandidate(name.trim(), words, syms, "직접 추가", now);
                if (id.isEmpty()) return "같은 이름의 테마가 이미 있어요.";
                ThemeBook.Theme t = book.theme(id);
                t.origin = "user"; t.status = "active"; t.group = "직접 추가";
                for (ThemeBook.Membership m : t.members) m.basis = "직접 추가 (출처 확인 전)";
                engine.store.putThemes(book);
                engine.store.audit("theme_added", new JSONObject().put("theme", id).put("name", t.name).put("by", "user"), now);
                recompute();
                return "ok:" + id;
            } catch (Exception e) { return "추가하지 못했어요: " + e.getMessage(); }
        }
        /** One AI look at a theme now (the user asked: outside the day's budget), by the best AI for the role. */
        @JavascriptInterface public String research(String id, String role) {
            if (!asking.compareAndSet(false, true)) return "다른 조사가 아직 진행 중이에요.";
            String r = role == null || role.isBlank() ? "corporate" : role;
            if (dev.jun.gyeot.core.radar.Agents.role(r) == null) { asking.set(false); return "모르는 역할이에요."; }
            long now = System.currentTimeMillis();
            ThemeBook.Theme t = engine.store.themes(now).theme(id);
            if (t == null) { asking.set(false); return "테마를 찾지 못했어요."; }
            new Thread(() -> {
                try {
                    Events.Ask ask = new Events.Ask(r, List.of(id), "직접 요청: " + t.name, "u_" + r + "_" + id + "_" + now);
                    Radar.Run run = engine.current();
                    AppStore app = ((GyeotApp) getApplication()).store();
                    // The user asked: it finishes even if the screen closes.
                    RadarAgents.research(app, engine.store, run, List.of(ask), RadarEngine.paidOk(engine.store.settings()), () -> false, what -> {});
                    recompute();
                } catch (RuntimeException ignored) {
                } finally {
                    asking.set(false);
                    main.post(() -> { if (web != null && !destroyed) web.evaluateJavascript("window.radarResearched&&radarResearched(" + JSONObject.quote(id) + ")", null); });
                }
            }, "meta-radar-ask").start();
            return "";
        }
        @JavascriptInterface public void open(String url) {
            if (url != null && (url.startsWith("https://") || url.startsWith("http://"))) MetaRadarActivity.this.open(url);
        }
        @JavascriptInterface public void back() { main.post(MetaRadarActivity.this::leave); }
    }
    /** After a change to the theme book or the catalysts: the run again from the files (pure), for the screen. */
    private void recompute() { engine.recompute(); }
    static List<String> split(String s, boolean symbols) {
        List<String> out = new ArrayList<>();
        if (s == null) return out;
        for (String p : s.split("[,\\n;]+|\\s{2,}" + (symbols ? "|\\s+" : ""))) {
            String x = p.trim();
            if (symbols) x = x.toUpperCase(Locale.ROOT).replaceAll("[^A-Z0-9.\\-]", "");
            if (!x.isEmpty() && !out.contains(x)) out.add(x);
        }
        return out;
    }
}
