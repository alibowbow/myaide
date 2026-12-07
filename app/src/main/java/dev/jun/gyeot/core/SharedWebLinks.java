package dev.jun.gyeot.core;

import java.net.URI;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/** Candidate destinations from user-shared text. Extracted locally, with no prefetch or chat submission. */
public final class SharedWebLinks {
    private SharedWebLinks() {}

    public record Link(String url, String host, String warning, String refusal) {
        public boolean canOpen() { return refusal.isEmpty(); }
    }

    public static List<Link> from(String text) {
        Map<String, Link> seen = new LinkedHashMap<>();
        for (String raw : SecurityLink.links(text)) {
            if (seen.size() >= 5) break;
            Link link = check(raw);
            if (link != null) seen.putIfAbsent(link.url(), link);
        }
        return List.copyOf(seen.values());
    }

    private static Link check(String raw) {
        try {
            URI uri = new URI(raw);
            String scheme = uri.getScheme();
            if (scheme == null) return null;
            scheme = scheme.toLowerCase(Locale.ROOT);
            if (!"http".equals(scheme) && !"https".equals(scheme)) return null;
            String url = scheme + raw.substring(raw.indexOf(':'));
            SecurityLink.Result verdict = SecurityLink.inspect(url, "");
            if (verdict.verdict() == SecurityLink.Verdict.INVALID) return null;
            String refusal = SecurityLink.openRefusal(url);
            return new Link(url, verdict.host(),
                refusal.isEmpty() && verdict.verdict() == SecurityLink.Verdict.REVIEW ? verdict.reason() : "", refusal);
        } catch (java.net.URISyntaxException invalid) { return null; }
    }
}
