package dev.jun.gyeot;

import android.content.Intent;
import android.net.Uri;
import android.util.Patterns;
import java.util.Set;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.regex.Pattern;
import android.text.Spanned;
import android.text.style.URLSpan;

/** Local destinations from a tapped chat or its native address bar. No network request precedes the user's choice. */
final class KakaoDeskLinks {
    private KakaoDeskLinks() {}
    static void add(Set<String> links, String raw) {
        if (raw == null || raw.isBlank() || raw.length() > 8192 || raw.contains("…") || raw.endsWith("...")
                || raw.indexOf('\\') >= 0 || raw.codePoints().anyMatch(c -> Character.isWhitespace(c) || Character.isISOControl(c))) return;
        Uri u = Uri.parse(raw).normalizeScheme();
        String scheme = u.getScheme();
        if (!("https".equals(scheme) || "http".equals(scheme)) || !u.isHierarchical() || u.getHost() == null
                || u.getHost().isBlank() || u.getUserInfo() != null) return;
        links.add(u.toString());
    }
    // A visual wrap is normally absent from accessibility text. Some reply layouts expose a
    // newline after '='. Join it only when the next line itself contains a query continuation.
    private static final Pattern QUERY_WRAP = Pattern.compile("(?<==)[ \\t]*[\\r\\n]+[ \\t]*(?=[A-Za-z0-9%_.~+-]+&[A-Za-z0-9_.~-]+=)");
    private static final Pattern FORMAT = Pattern.compile("[\\u00ad\\u200b\\u2060\\ufeff]");
    static List<String> links(CharSequence text) {
        Set<String> result = new LinkedHashSet<>();
        inText(text, result);
        return List.copyOf(result);
    }
    static List<String> clipLinks(android.content.ClipData.Item item) {
        var targets = new LinkedHashSet<String>();
        if (item.getUri() != null) add(targets, item.getUri().toString());
        Intent nested = item.getIntent();
        if (nested != null && Intent.ACTION_VIEW.equals(nested.getAction())) add(targets, nested.getDataString());
        String html = item.getHtmlText();
        if (html != null && html.length() <= 128_000)
            inText(android.text.Html.fromHtml(html, android.text.Html.FROM_HTML_MODE_COMPACT), targets);
        var plain = links(item.getText());
        for (String address : plain) {
            boolean label = KakaoLinkScreen.homeOnly(address) && targets.stream().anyMatch(full ->
                !KakaoLinkScreen.homeOnly(full) && Uri.parse(address).getHost().equalsIgnoreCase(Uri.parse(full).getHost()));
            if (!label) targets.add(address);
        }
        return List.copyOf(targets);
    }
    static void inText(CharSequence text, Set<String> urls) {
        if (text == null || text.length() == 0) return;
        if (text instanceof Spanned spans) {
            URLSpan[] destinations = spans.getSpans(0, spans.length(), URLSpan.class);
            if (destinations.length > 0) {
                // Read actual link destinations first. Do not turn an anchor label such as x.com into another URL.
                StringBuilder plain = new StringBuilder(text);
                for (URLSpan span : destinations) {
                    String target = span.getURL();
                    if (target == null || target.isBlank()) continue;
                    add(urls, target.strip());
                    int from = spans.getSpanStart(span), to = spans.getSpanEnd(span);
                    if (from >= 0 && to <= plain.length()) for (int i=from; i<to; i++) plain.setCharAt(i, ' ');
                }
                plainText(plain, urls); return;
            }
        }
        plainText(text, urls);
    }
    private static void plainText(CharSequence text, Set<String> urls) {
        String value = QUERY_WRAP.matcher(FORMAT.matcher(text).replaceAll("")).replaceAll("");
        var m = Patterns.WEB_URL.matcher(value);
        while (m.find()) {
            String raw = m.group();
            if (!raw.regionMatches(true, 0, "https://", 0, 8) && !raw.regionMatches(true, 0, "http://", 0, 7)) {
                if (m.start() > 0 && "@:/".indexOf(value.charAt(m.start() - 1)) >= 0) continue;
                raw = "https://" + raw;
            }
            if (raw.endsWith("...") || value.startsWith("...",m.end()) || value.startsWith("…",m.end())) continue;
            int end = raw.length();
            while (end > 0 && ".,!?;:，。！？".indexOf(raw.charAt(end - 1)) >= 0) end--;
            if (end > 0 && raw.charAt(end - 1) == ')' && raw.indexOf('(') < 0) end--;
            add(urls, raw.substring(0, end));
        }
    }
    static Intent intent(String url, boolean chrome) {
        Intent go = new Intent(Intent.ACTION_VIEW, Uri.parse(url)).addCategory(Intent.CATEGORY_BROWSABLE)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
        if (chrome) go.setPackage("com.android.chrome");
        else go.addFlags(Intent.FLAG_ACTIVITY_REQUIRE_NON_BROWSER);
        return go;
    }
}
