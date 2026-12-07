package dev.jun.gyeot;

import android.content.Intent;
import android.net.Uri;
import android.util.Patterns;
import java.util.Set;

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
    static void inText(CharSequence text, Set<String> urls) {
        var m = Patterns.WEB_URL.matcher(text);
        while (m.find()) {
            if (text instanceof android.text.Spanned spans && spans.getSpans(m.start(), m.end(), android.text.style.URLSpan.class).length > 0) continue;
            String raw = m.group();
            if (!raw.regionMatches(true, 0, "https://", 0, 8) && !raw.regionMatches(true, 0, "http://", 0, 7)) {
                if (m.start() > 0 && "@:/".indexOf(text.charAt(m.start() - 1)) >= 0) continue;
                raw = "https://" + raw;
            }
            if (raw.endsWith("...") || (m.end() < text.length() && m.end() + 3 <= text.length() && text.subSequence(m.end(), m.end() + 3).toString().equals("..."))) continue;
            int end = raw.length();
            while (end > 0 && ".,!?;:，。！？".indexOf(raw.charAt(end - 1)) >= 0) end--;
            if (end > 0 && raw.charAt(end - 1) == ')' && raw.indexOf('(') < 0) end--;
            if (m.end() < text.length() && text.charAt(m.end()) == '…') continue;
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
