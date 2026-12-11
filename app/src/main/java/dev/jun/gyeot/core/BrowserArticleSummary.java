package dev.jun.gyeot.core;

import static dev.jun.gyeot.core.Jsons.obj;
import java.net.URI;
import java.util.LinkedHashSet;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import org.json.JSONArray;
import org.json.JSONObject;

/** Collect the bodies of an explicitly numbered latest-post summary through observed ordinary GET links. */
public final class BrowserArticleSummary {
    private static final Pattern LATEST = Pattern.compile("(?:최신|최근)\\s*(?:뉴스|게시글|게시물|글|기사)\\s*(?:중\\s*)?(열|아홉|여덟|일곱|여섯|다섯|네|세|두|한|10|[1-9])\\s*(?:개|건|편)");
    private long revision = -1;
    private String list = "", pending = "";
    private final LinkedHashSet<String> opened = new LinkedHashSet<>();
    private boolean stopped;

    public void stop() { stopped = true; }

    public JSONObject next(String words, long turn, JSONObject page) {
        if (revision != turn) { revision = turn; list = ""; pending = ""; opened.clear(); stopped = false; }
        if (stopped || page == null || !page.optBoolean("ok") || page.optBoolean("requires_user") || page.optBoolean("automation_refused")) return null;
        Matcher m = LATEST.matcher(words == null ? "" : words);
        if (!m.find() || !(words.contains("요약") || words.contains("정리")) || !AutomationGate.pureRead(words)) return null;
        String number = m.group(1);
        int count = Character.isDigit(number.charAt(0)) ? Integer.parseInt(number) : java.util.List.of("한","두","세","네","다섯","여섯","일곱","여덟","아홉","열").indexOf(number) + 1;
        String url = page.optString("url");
        if (!pending.isEmpty()) {
            if (!pending.equals(url)) { stop(); return null; }
            if (page.optString("article_text").isBlank()) {
                stop();
                // The planner must see this post before writing its note or moving to the next one.
                return page.optInt("article_images") > 0 ? obj("action", "look") : null;
            }
            pending = "";
            if (opened.size() >= count) { stop(); return null; }
            return obj("action", "back");
        }
        if (!list.isEmpty() && !list.equals(url)) { stop(); return null; }
        if (!BrowserReadNavigation.safeHref(url)) return null;
        URI current = URI.create(url);
        JSONObject selected = null;
        long newest = -1;
        JSONArray links = page.optJSONArray("elements");
        for (int i = 0; links != null && i < links.length(); i++) {
            JSONObject link = links.optJSONObject(i);
            if (link == null || !link.optBoolean("article_entry") || link.optBoolean("disabled")) continue;
            String href = link.optString("href"), ref = link.optString("ref");
            if (ref.isBlank() || opened.contains(href) || !BrowserReadNavigation.allowed(page, page.optString("document"), href)) continue;
            URI dest = URI.create(href);
            if (!current.getHost().equalsIgnoreCase(dest.getHost()) || href.equals(url)) continue;
            long published = link.optLong("article_published", 0);
            boolean galleryPost = "m.dcinside.com".equals(dest.getHost())
                    && dest.getPath().matches("/board/[A-Za-z0-9_]+/[0-9]+")
                    && current.getPath().equals(dest.getPath().substring(0, dest.getPath().lastIndexOf('/')));
            if (!galleryPost && published <= 0) continue;
            if (published > newest) { selected = link; newest = published; }
        }
        if (selected != null) {
            list = url;
            pending = selected.optString("href");
            opened.add(pending);
            return obj("action", "click", "ref", selected.optString("ref"), "document", page.optString("document"));
        }
        if (!list.isEmpty()) stop();
        return null;
    }
}
