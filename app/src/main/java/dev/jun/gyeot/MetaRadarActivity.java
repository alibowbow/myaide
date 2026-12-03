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
import android.view.View;
import dev.jun.gyeot.core.WorkBook;
import dev.jun.gyeot.core.radar.Agents;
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
    private FrameLayout root;
    private Ui ui;
    private RadarEngine engine;
    private boolean destroyed, ready;
    private final Runnable changed = () -> main.post(this::pushStatus);
    private final java.util.concurrent.atomic.AtomicBoolean asking = new java.util.concurrent.atomic.AtomicBoolean();

    @Override public void onCreate(Bundle state) {
        super.onCreate(state);
        ui = new Ui(this);
        engine = RadarEngine.get(this);
        root = new FrameLayout(this); root.setBackgroundColor(BG);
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
            if (what.equals("switch")) {
                // 환승 분석 works before the first 시작 (the two stocks' bars are fetched for it); the radar's themes come in once it has run.
                JSONObject o = dev.jun.gyeot.core.radar.Switch.page(store, u.getQueryParameter("id") == null ? "" : u.getQueryParameter("id"), now);
                JSONObject running = RadarSwitch.running();
                if (running != null) o.put("running", running);
                o.put("has_radar", hasData(store));
                return o;
            }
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
                case "picks" -> Pages.picks(store, r, now);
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
                synchronized (engine.store.themesLock) {
                    ThemeBook book = engine.store.themes(now);
                    ThemeBook.Theme t = book.theme(id);
                    if (t == null) return "테마를 찾지 못했어요.";
                    String before = t.status;
                    if (!book.setStatus(id, status, now)) return "";
                    engine.store.putThemes(book);
                    engine.store.audit("theme_status", new JSONObject().put("theme", id).put("from", before).put("to", status).put("by", "user"), now);
                }
                recompute();
                return "";
            } catch (Exception e) { return "바꾸지 못했어요: " + e.getMessage(); }
        }
        /** A theme the user names: watched from now, its tickers as unverified members until a source says how they relate. */
        @JavascriptInterface public String addTheme(String name, String keywords, String symbols) {
            if (name == null || name.isBlank()) return "이름을 적어 주세요.";
            try {
                long now = System.currentTimeMillis();
                String id;
                synchronized (engine.store.themesLock) {
                    ThemeBook book = engine.store.themes(now);
                    List<String> words = split(keywords, false), syms = split(symbols, true);
                    id = book.addCandidate(name.trim(), words, syms, "직접 추가", now);
                    if (id.isEmpty()) return "같은 이름의 테마가 이미 있어요.";
                    ThemeBook.Theme t = book.theme(id);
                    t.origin = "user"; t.status = "active"; t.group = "직접 추가";
                    for (ThemeBook.Membership m : t.members) m.basis = "직접 추가 (출처 확인 전)";
                    engine.store.putThemes(book);
                    engine.store.audit("theme_added", new JSONObject().put("theme", id).put("name", t.name).put("by", "user"), now);
                }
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
                String said = "조사하지 못했어요.";
                try {
                    Events.Ask ask = new Events.Ask(r, List.of(id), "직접 요청: " + t.name, Events.USER_KEY + r + "_" + id + "_" + now);
                    Radar.Run run = engine.current();
                    AppStore app = ((GyeotApp) getApplication()).store();
                    // The user asked: it finishes even if the screen closes.
                    int answered = RadarAgents.research(app, engine.store, run, List.of(ask), RadarEngine.paidOk(engine.store.settings()), () -> false, what -> {});
                    said = answered > 0 ? "조사를 마쳤어요" : RadarAgents.failure(engine.store, ask.key(), dev.jun.gyeot.core.radar.Agents.role(r));
                    recompute();
                } catch (RuntimeException e) {
                    said = "조사하지 못했어요: " + (e.getMessage() == null ? e.getClass().getSimpleName() : e.getMessage());
                } finally {
                    asking.set(false);
                    String told = said;
                    main.post(() -> { if (web != null && !destroyed) web.evaluateJavascript("window.radarResearched&&radarResearched(" + JSONObject.quote(id) + "," + JSONObject.quote(told) + ")", null); });
                }
            }, "meta-radar-ask").start();
            return "";
        }
        /**
         * 환승 분석 asked (준: "A주식 B주식 티커를 각각 입력하면 환승하는게 어떤지 평가해주고"): runs off this thread and finishes if the
         * screen closes; the page hears radarSwitched(id, words) once the numbers are saved and again when the AI answered.
         */
        @JavascriptInterface public String switchStart(String a, String b) {
            AppStore app = ((GyeotApp) getApplication()).store();
            return RadarSwitch.start(app, engine.store, () -> hasData(engine.store) ? engine.current() : null, a, b, (id, said) ->
                    main.post(() -> { if (web != null && !destroyed) web.evaluateJavascript("window.radarSwitched&&radarSwitched(" + JSONObject.quote(id) + "," + JSONObject.quote(said) + ")", null); }));
        }
        /**
         * A role's line on the AI 데스크 tapped (준: "각각 내가 직접 모델을 설정가능하게 해줘(모든 리스트)"): the one model menu
         * (ModelPopover) on that role's own choice, at the line (x, y, w, h: the line's box in the page's CSS pixels). The files and
         * the choice are read here, off the main thread; the menu opens on it.
         */
        @JavascriptInterface public void pickModel(String roleId, float x, float y, float w, float h) {
            Agents.Role role = Agents.role(roleId);
            if (role == null || role.need() == Agents.Need.NONE) return;
            try {
                ModelChoice c = modelChoice(role);
                main.post(() -> showModels(c, x, y, w, h));
            } catch (Exception e) {
                String why = e.getMessage() == null ? "모델 메뉴를 열지 못했어요." : e.getMessage();
                main.post(() -> { if (!destroyed) android.widget.Toast.makeText(MetaRadarActivity.this, why, android.widget.Toast.LENGTH_LONG).show(); });
            }
        }
        @JavascriptInterface public void open(String url) {
            if (url != null && (url.startsWith("https://") || url.startsWith("http://"))) MetaRadarActivity.this.open(url);
        }
        @JavascriptInterface public void back() { main.post(MetaRadarActivity.this::leave); }
    }
    /** What a role's menu shows: its choice (the app's pick put in while it is 자동), the app's pick, the 실패하면 rows. */
    record ModelChoice(Agents.Role role, ScopedModels selection, boolean picked, String auto, String fallback, List<ModelPopover.Pick> fallbacks) {}
    ModelChoice modelChoice(Agents.Role role) {
        AppStore app = ((GyeotApp) getApplication()).store();
        java.util.Set<String> paidOk = RadarEngine.paidOk(engine.store.settings());
        // The app's pick for the role (Agents.plan without the user's): what 자동 means, and what the menu opens on while it is 자동.
        List<Agents.Option> plan = Agents.plan(role, RadarAgents.options(app, paidOk, engine.store), null, Agents.FALLBACK_AUTO, null);
        Agents.Option auto = plan.isEmpty() ? null : plan.get(0);
        boolean picked = RadarAgents.own(app, role.id());
        ScopedModels selection = ScopedModels.radar(app, role.id(), auto == null ? "" : auto.engine(), auto == null ? "" : auto.model(), !picked);
        String fallback = RadarAgents.fallback(app, role.id());
        List<ModelPopover.Pick> rows = new ArrayList<>();
        Runnable reload = this::reloadModels;
        rows.add(new ModelPopover.Pick("자동", "이 역할에 맞는 순서대로", fallback.isEmpty(), () -> { RadarAgents.fallback(app, role.id(), Agents.FALLBACK_AUTO); reload.run(); }));
        rows.add(new ModelPopover.Pick("넘기지 않음", "실패로 남겨요", Agents.FALLBACK_NONE.equals(fallback), () -> { RadarAgents.fallback(app, role.id(), Agents.FALLBACK_NONE); reload.run(); }));
        ScopedModels mainChoice = ScopedModels.main(app);
        TeamRoster roster = new TeamRoster(app, mainChoice);
        for (String e : RadarAgents.FALLBACKS) {
            if (!app.ready(e)) continue;
            String model = mainChoice.model(e);
            if (model == null || model.isBlank()) continue;
            rows.add(new ModelPopover.Pick(WorkBook.author(e), roster.label(e, model), e.equals(fallback), () -> { RadarAgents.fallback(app, role.id(), e); reload.run(); }));
        }
        return new ModelChoice(role, selection, picked, auto == null ? "연결된 AI 없음" : auto.label(), fallback, rows);
    }
    private void showModels(ModelChoice c, float x, float y, float w, float h) {
        if (destroyed || web == null || root == null) return;
        AppStore app = ((GyeotApp) getApplication()).store();
        String roleId = c.role().id();
        Runnable mine = () -> { RadarAgents.own(app, roleId, true); reloadModels(); };
        Runnable all = () -> FileExplorerModelUi.show(this, app, () -> ScopedModels.radar(app, roleId, "", "", false), c.role().label(), "이 역할에 적용",
                () -> !isDestroyed(), dialog -> dialog.show(), mine);
        String engineNow = c.selection().engine();
        if (engineNow == null || engineNow.isBlank() || !app.ready(engineNow)) { all.run(); return; }
        TeamRoster roster = new TeamRoster(app, c.selection());
        ModelPopover menu = new ModelPopover(this, ui, app, c.selection(), new ModelPopover.Catalog() {
            @Override public JSONArray models(String e) { return roster.catalog(e); }
            @Override public String label(String e, String m) { return roster.label(e, m); }
            @Override public dev.jun.gyeot.core.Reasoning.Profile profile(String e, String m) { return new TeamRoster(app).profile(e, m); }
            @Override public String effortLabel(String e, String effort) { return MyTubeChat.effortWord(e, effort); }
            @Override public String effortHint(String effort, String fallback) { return MainActivity.effortHint(effort, fallback); }
            @Override public String team() { return ""; }
        }, e -> {
            try { c.selection().chooseEngine(e); } catch (Exception failed) { android.widget.Toast.makeText(this, failed.getMessage(), android.widget.Toast.LENGTH_LONG).show(); return; }
            if (!app.ready(e)) android.widget.Toast.makeText(this, WorkBook.author(e) + "를 설정에서 먼저 연결해 주세요.", android.widget.Toast.LENGTH_LONG).show();
            mine.run();
        }, all, null, mine)
            .onSame(mine)
            .extra("자동 (앱이 고름)", c.auto(), !c.picked(), () -> { RadarAgents.own(app, roleId, false); reloadModels(); })
            .extraSide("실패하면", c.fallback().isEmpty() ? "자동" : Agents.FALLBACK_NONE.equals(c.fallback()) ? "넘기지 않음" : WorkBook.author(c.fallback()), c.fallbacks());
        View anchor = anchorAt(x, y, w, h);
        menu.onDismiss(() -> { if (root != null) root.removeView(anchor); });
        // Opened once the anchor has its place on the screen (the menu falls from it).
        anchor.addOnLayoutChangeListener(new View.OnLayoutChangeListener() {
            @Override public void onLayoutChange(View v, int l, int t, int r, int b, int ol, int ot, int or, int ob) {
                v.removeOnLayoutChangeListener(this);
                if (!destroyed) menu.show(v); else root.removeView(v);
            }
        });
        lastAnchor = anchor;
    }
    /** The menu's anchor (tests): a see-through box over the tapped line. */
    View lastAnchor;
    /** An invisible box over the page at the line's place (CSS pixels to the screen's: the page is width=device-width). */
    private View anchorAt(float x, float y, float w, float h) {
        float d = getResources().getDisplayMetrics().density;
        View a = new View(this);
        a.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
        FrameLayout.LayoutParams lp = new FrameLayout.LayoutParams(Math.max(1, Math.round(w * d)), Math.max(1, Math.round(h * d)));
        lp.leftMargin = Math.max(0, Math.round(x * d)); lp.topMargin = Math.max(0, Math.round(y * d));
        root.addView(a, lp);
        return a;
    }
    /** The desk again with what changed (the page keeps its scroll). */
    private void reloadModels() { if (!destroyed && web != null) web.evaluateJavascript("window.radarModels&&radarModels()", null); }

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
