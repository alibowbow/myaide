package dev.jun.gyeot.core;

import java.time.ZoneId;
import java.util.ArrayList;
import java.util.List;

/**
 * Groq's limits as its answers say them (준: "Groq gpt oss 20b 한도가 안 나와"): Groq counts each model on its own (requests a
 * day, tokens a minute) and says what is left in every answer's x-ratelimit-* headers, which the app never read: the usage
 * page's Groq card said 한도 모름 for every model, and the free-tier card listed only four fixed models (잡일's 120B, 퍼레's
 * Qwen, search, Whisper) plus those used today, so GPT OSS 20B chosen for 음성조작 모드 had no row. Here the key each model's
 * limits are kept under (the account's route and the model: one account, a row per model), the models shown, and each
 * model's line. Plain Java (tools/VoiceControlRegression).
 */
public final class GroqLimits {
    private GroqLimits() {}

    /** The ledger's route for one Groq model's limits (UsageLedger keeps one per company and route). */
    public static String route(String route, String model) { return (route == null ? "" : route) + "#" + (model == null ? "" : model.strip()); }

    /** The models shown: the fixed ones first, then each other in order, without repeats or blanks. */
    public static List<String> models(List<String> fixed, List<String> more) {
        List<String> out = new ArrayList<>();
        for (List<String> list : List.of(fixed == null ? List.<String>of() : fixed, more == null ? List.<String>of() : more))
            for (String m : list) if (m != null && !m.isBlank() && !out.contains(m.strip())) out.add(m.strip());
        return out;
    }

    /**
     * One model's line from its last answer's headers: "GPT OSS 20B · 하루 요청 남은 99% · 분당 토큰 남은 62% · 3분 전 기준" (Groq's
     * request limit is a day's, its token limit a minute's); "" when nothing current is known.
     */
    public static String line(String label, Limits limits, long now, ZoneId zone) {
        if (limits == null || limits.empty()) return "";
        StringBuilder b = new StringBuilder();
        for (Limits.Window w : limits.windows()) {
            if (w.reset() > 0 ? w.reset() <= now && !"요청".equals(w.name()) : now - limits.at() > Limits.FRESH_MS) continue;
            String name = switch (w.name()) { case "요청" -> "하루 요청"; case "토큰" -> "분당 토큰"; default -> w.name(); };
            b.append(" · ").append(name).append(" 남은 ").append((int) Math.floor(w.left() * 100 + 1e-9)).append('%');
        }
        if (b.length() == 0) return "";
        String seen = limits.seen(now);
        return label + b + (seen.isEmpty() ? "" : " · " + seen);
    }

    /**
     * About how many tokens text takes, on the high side (GroqModels counts the minute with it): a Hangul syllable (or any other
     * non-Latin letter) one, anything else a third.
     */
    public static int tokens(String text) {
        if (text == null || text.isEmpty()) return 0;
        long wide = 0;
        for (int i = 0; i < text.length(); i++) if (text.charAt(i) >= 0x0300) wide++;
        return (int) Math.min(Integer.MAX_VALUE, wide + (text.length() - wide + 2) / 3);
    }

    /**
     * The answer's tokens at most for one short JSON answer (음성조작 모드), reasoning included (max_completion_tokens counts it):
     * 600 when the model answers at once or thinks little (GPT OSS low, Qwen without thinking, the others), 1,500 at GPT OSS
     * medium or Qwen thinking, 3,000 at high. A flat 600 cut GPT OSS medium and high off mid-thought: the answer came back
     * empty and the command was lost. The same number is kept for the answer in the minute's count.
     */
    public static int brief(String model, String level) {
        String sent = SpareQuota.groqEffort(model == null ? "" : model, level == null || level.isBlank() ? "default" : level);
        String m = model == null ? "" : model.toLowerCase(java.util.Locale.ROOT);
        if (sent == null) return m.contains("qwen") ? 1_500 : 600;
        return switch (sent) { case "high" -> 3_000; case "medium", "default" -> 1_500; default -> 600; };
    }
}
