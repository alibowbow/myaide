package dev.jun.gyeot;

import android.app.Activity;
import android.graphics.Insets;
import android.net.Uri;
import android.os.Bundle;
import android.view.WindowInsets;
import android.webkit.JavascriptInterface;
import android.webkit.WebResourceRequest;
import android.webkit.WebResourceResponse;
import android.webkit.WebSettings;
import android.webkit.WebView;
import android.webkit.WebViewClient;
import android.widget.FrameLayout;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.util.LinkedHashMap;
import java.util.Map;

/**
 * 퍼레 공략집 (준: "홈화면 설정에서 퍼레 메뉴에 퍼레의 모든 패턴 소품 의상 등을 정리해줘", "마치공략집같이"): assets/decor/guide.html
 * with every piece 퍼레 wears and holds drawn on 퍼레, its toys, plays, faces, how to touch it and what it does by itself. The
 * words are the app's own (BuddyBoard's TOYS, CLOTHES and PLAYS: guide(): id → its names, the first one shown). The page is
 * served from an address of its own, so the home screen's storage (퍼레's needs, what it wears) is not read or written, and it
 * loads nothing from the network. Its 시키기 asks the home screen's 퍼레 (BuddyBoard.send: now, or when it is shown again).
 */
public final class BuddyGuideActivity extends Activity {
    static final String BASE = "https://guide.gyeot.invalid/";
    private WebView web;
    private boolean destroyed;

    @Override public void onCreate(Bundle state) {
        super.onCreate(state);
        Ui ui = new Ui(this);
        FrameLayout root = new FrameLayout(this); root.setBackgroundColor(Ui.DARK ? 0xff121117 : 0xfff6f4fb);
        root.setOnApplyWindowInsetsListener((v, insets) -> {
            Insets bars = insets.getInsets(WindowInsets.Type.systemBars() | WindowInsets.Type.displayCutout());
            v.setPadding(bars.left, bars.top, bars.right, Math.max(bars.bottom, insets.getInsets(WindowInsets.Type.ime()).bottom)); return insets;
        });
        setContentView(root); root.requestApplyInsets();
        try { web = web(); root.addView(web, new FrameLayout.LayoutParams(-1, -1)); }
        catch (RuntimeException unavailable) {
            android.widget.TextView none = ui.label("이 기기에서 웹 화면을 열지 못했어요.", 14, Ui.MUTED);
            none.setPadding(48, 80, 48, 0); root.addView(none); return;
        }
        web.loadUrl(BASE + "guide.html");
    }
    @Override protected void onDestroy() { destroyed = true; if (web != null) { web.destroy(); web = null; } super.onDestroy(); }
    @Override public void onBackPressed() {
        if (web == null) { finish(); return; }
        web.evaluateJavascript("(function(){try{return window.guideBack&&window.guideBack()?1:0}catch(e){return 0}})()", r -> { if (!destroyed && !"1".equals(r)) finish(); });
    }

    private WebView web() {
        WebView view = new WebView(this);
        WebSettings s = view.getSettings();
        s.setJavaScriptEnabled(true); s.setDomStorageEnabled(true);
        s.setAllowFileAccess(false); s.setAllowContentAccess(false); s.setMixedContentMode(WebSettings.MIXED_CONTENT_NEVER_ALLOW);
        s.setSupportMultipleWindows(false); s.setJavaScriptCanOpenWindowsAutomatically(false);
        s.setSupportZoom(false); s.setBuiltInZoomControls(false);
        view.setBackgroundColor(Ui.DARK ? 0xff121117 : 0xfff6f4fb);
        view.addJavascriptInterface(new Bridge(), "GuideApp");
        view.setWebViewClient(new WebViewClient() {
            @Override public boolean shouldOverrideUrlLoading(WebView v, WebResourceRequest request) { return !request.getUrl().toString().startsWith(BASE); }
            @Override public WebResourceResponse shouldInterceptRequest(WebView v, WebResourceRequest request) {
                Uri u = request.getUrl();
                if (!u.toString().startsWith(BASE)) return HtmlWallpaper.missing();
                String path = u.getPath() == null ? "/" : u.getPath();
                return serve(path);
            }
        });
        return view;
    }
    /** guide.html with the app's words and theme, guide.js, and the board's own files it draws 퍼레 with; nothing else. */
    WebResourceResponse serve(String path) {
        try {
            if (path.equals("/") || path.equals("/guide.html")) {
                String html;
                try (InputStream in = getAssets().open("decor/guide.html")) { html = new String(in.readAllBytes(), StandardCharsets.UTF_8); }
                String script = "window.GUIDE=" + guide().toString().replace("</", "<\\/") + ";document.documentElement.dataset.theme=" + (Ui.DARK ? "'dark'" : "'light'") + ";";
                return HtmlWallpaper.html(html.replace("/*GUIDE*/", script));
            }
            if (path.equals("/guide.js")) return new WebResourceResponse("text/javascript", "utf-8", getAssets().open("decor/guide.js"));
            if (path.equals("/board.css") || path.equals("/board.js") || path.equals("/talk.js") || path.equals("/life.js")) return HtmlWallpaper.asset(this, path);
        } catch (Exception unreadable) { /* missing */ }
        return HtmlWallpaper.missing();
    }

    /** 화면 꾸미기's row: how many of each it has ("의상·소품 141 · 장난감 36 · 놀이 142 · 표정 · 반응"). */
    static String summary() {
        return "의상·소품 " + count(BuddyBoard.CLOTHES) + " · 장난감 " + count(BuddyBoard.TOYS) + " · 놀이 " + count(BuddyBoard.PLAYS) + " · 표정 · 반응";
    }
    private static int count(Map<String, String> words) {
        java.util.Set<String> ids = new java.util.HashSet<>(words.values());
        ids.remove(""); ids.remove("any"); ids.remove("away");
        return ids.size();
    }
    /** The app's words for 퍼레's things: {toys, clothes, plays}, each id → its names (치우기, 기본, 아무거나 left out). */
    static JSONObject guide() {
        JSONObject out = new JSONObject();
        try {
            out.put("toys", names(BuddyBoard.TOYS));
            out.put("clothes", names(BuddyBoard.CLOTHES));
            out.put("plays", names(BuddyBoard.PLAYS));
        } catch (Exception broken) { /* an empty guide still draws */ }
        return out;
    }
    private static JSONObject names(Map<String, String> words) throws Exception {
        Map<String, JSONArray> by = new LinkedHashMap<>();
        for (Map.Entry<String, String> e : words.entrySet()) {
            String id = e.getValue();
            if (id.isEmpty() || id.equals("any") || id.equals("away")) continue;
            by.computeIfAbsent(id, k -> new JSONArray()).put(e.getKey());
        }
        JSONObject out = new JSONObject();
        for (Map.Entry<String, JSONArray> e : by.entrySet()) out.put(e.getKey(), e.getValue());
        return out;
    }

    /** What the page asks of the app: 퍼레 to wear, take out or do one thing ({"wear":[id]}, {"toy":id}, {"play":id}). */
    final class Bridge {
        @JavascriptInterface public String ask(String call) {
            JSONObject o;
            try { o = new JSONObject(call == null ? "" : call); } catch (Exception notJson) { return ""; }
            JSONObject clean = new JSONObject();
            try {
                JSONArray wear = o.optJSONArray("wear");
                if (wear != null && wear.length() == 1 && BuddyBoard.CLOTHES.containsValue(wear.optString(0)) && !wear.optString(0).isEmpty()) clean.put("wear", new JSONArray().put(wear.optString(0)));
                else if (BuddyBoard.TOYS.containsValue(o.optString("toy")) && !o.optString("toy").isEmpty() && !"away".equals(o.optString("toy"))) clean.put("toy", o.optString("toy"));
                else if (BuddyBoard.PLAYS.containsValue(o.optString("play")) && !o.optString("play").isEmpty()) clean.put("play", o.optString("play"));
                else return "";
            } catch (Exception broken) { return ""; }
            return BuddyBoard.send("launcher.self(" + clean + ")") ? "now" : "later";
        }
    }
}
