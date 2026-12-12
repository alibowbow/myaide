package dev.jun.gyeot;

import dev.jun.gyeot.core.KakaoChatPreview.Message;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.regex.Pattern;

/** One hit per literal occurrence, including repeated words in a single bubble. */
final class KakaoTextSearch {
    record Hit(Message message, int start, int end) {
        CharSequence highlighted() {
            var text = new android.text.SpannableString(message.text());
            text.setSpan(new android.text.style.StyleSpan(android.graphics.Typeface.BOLD), start, end, android.text.Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
            return text;
        }
        String excerpt() {
            String text = message.text();
            int from = Math.max(0, start - 40), to = Math.min(text.length(), end + 60);
            return (from > 0 ? "…" : "") + text.substring(from, to) + (to < text.length() ? "…" : "");
        }
    }
    private final Pattern pattern;
    KakaoTextSearch(String term) {
        if (term.isBlank()) throw new IllegalArgumentException("검색어를 입력해 주세요.");
        pattern = Pattern.compile(Pattern.quote(term.strip()), Pattern.CASE_INSENSITIVE | Pattern.UNICODE_CASE);
    }
    void appendNewestFirst(Message message, List<Hit> out) {
        if (message.photo()) return;
        var matcher = pattern.matcher(message.text());
        int before = out.size();
        while (matcher.find()) out.add(new Hit(message, matcher.start(), matcher.end()));
        Collections.reverse(out.subList(before, out.size()));
    }
    List<Hit> fromLines(List<String> lines) {
        List<Hit> out = new ArrayList<>();
        for (int i = lines.size() - 1; i >= 0; i--) {
            if (Thread.currentThread().isInterrupted()) return List.of();
            appendNewestFirst(new Message(i, lines.get(i)), out);
        }
        return out;
    }
}
