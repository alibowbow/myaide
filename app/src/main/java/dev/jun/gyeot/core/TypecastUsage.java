package dev.jun.gyeot.core;

import java.time.LocalDate;
import java.util.Locale;
import org.json.JSONObject;

/**
 * 타입캐스트's month as Typecast itself counts it (준, with its dashboard "월 정기 크레딧: 4,179 크레딧 사용 / 15,000 크레딧 기본
 * 제공": "타입캐스트는 26일 기준으로 카운팅해야지"). The app used to show only what it had counted on this phone since the 26th,
 * which began when that version came and never saw the rest. Typecast tells the key's own count: GET /v1/users/me/subscription
 * answers {"plan":"free","credits":{"plan_credits":15000,"used_credits":4179},…} (typecast.ai/docs/api-reference/subscription/
 * get-subscription), and speech costs one credit a character of the text sent (typecast.ai/pricing/api: "1 credit per
 * character"; the API reference: "Credits consumed based on text length"). So the app shows Typecast's number, adds what it
 * sent after asking (and in the minutes just before, which Typecast may not have counted yet), and checks each sentence
 * against it; its own count (TypecastCycle, from the 26th) is shown only while Typecast has not answered in this month, and
 * says so. Voice samples (the voice list's preview_url) are ready-made files: no speech is made, nothing is counted. Pure Java.
 */
public final class TypecastUsage {
    private TypecastUsage() {}
    /** Typecast's answer for this key's plan and month (sent only to api.typecast.ai with the key in X-API-KEY). */
    public static final String PATH = "/v1/users/me/subscription";
    /** The free plan's credits a month, until Typecast says what the plan has. */
    public static final int FREE = 15_000;
    /** Typecast is asked at most once a minute (the 사용량 page opening, after speaking). */
    public static final long EVERY_MS = 60_000;
    /** After speaking it is asked this long after the last sentence: Typecast's dashboard takes 1–2 minutes to count a call. */
    public static final long SETTLE_MS = 150_000;

    /**
     * What Typecast said: credits used and the plan's credits a month, the plan's name, when it was asked (ms), the month it
     * belongs to (TypecastCycle.key on the day asked) and the app's own count when it asked (what was sent after it is added).
     */
    public record Reading(int used, int plan, String tier, long at, String cycle, int base) {
        public JSONObject json() {
            try { return new JSONObject().put("used", used).put("plan", plan).put("tier", tier).put("at", at).put("cycle", cycle).put("base", base); }
            catch (org.json.JSONException impossible) { return new JSONObject(); }
        }
        /** As kept by json(); null for nothing kept or something unreadable. */
        public static Reading of(String kept) {
            if (kept == null || kept.isBlank()) return null;
            try {
                JSONObject o = new JSONObject(kept);
                if (!o.has("used") || o.optString("cycle").isBlank()) return null;
                return new Reading(o.getInt("used"), o.optInt("plan"), o.optString("tier"), o.optLong("at"), o.getString("cycle"), o.optInt("base"));
            } catch (org.json.JSONException unreadable) { return null; }
        }
    }

    /** Typecast's answer to PATH as a Reading; says what is missing when the credits are not in it. */
    public static Reading parse(String body, long at, LocalDate day, int base) {
        JSONObject o;
        try { o = new JSONObject(body == null ? "" : body.strip()); } catch (org.json.JSONException notJson) { throw new IllegalArgumentException("타입캐스트 답을 읽지 못했어요"); }
        JSONObject credits = o.optJSONObject("credits");
        if (credits == null || !(credits.opt("used_credits") instanceof Number used)) throw new IllegalArgumentException("타입캐스트 답에 사용량이 없어요");
        int plan = credits.opt("plan_credits") instanceof Number p ? p.intValue() : 0;
        if (used.intValue() < 0 || plan < 0) throw new IllegalArgumentException("타입캐스트 답의 사용량이 이상해요");
        return new Reading(used.intValue(), plan, o.optString("plan"), at, TypecastCycle.key(day), Math.max(0, base));
    }

    /**
     * What is shown and checked: used of limit. typecasts: Typecast's number, read at, plus sent (what the app sent after
     * asking); else the app's own count since the 26th (sent is all of it).
     */
    public record Shown(int used, int limit, boolean typecasts, long at, int sent) {
        public boolean full() { return used >= limit; }
        public boolean fits(int credits) { return used + Math.max(0, credits) <= limit; }
    }
    /**
     * reading: Typecast's last answer (null: none); local: the app's own count of this month (TypecastCycle); day: today. A
     * reading of another month (before the 26th filled the credits again) is not this month's number, but its plan still is.
     */
    public static Shown shown(Reading reading, int local, LocalDate day) {
        int limit = reading != null && reading.plan() > 0 ? reading.plan() : FREE;
        if (reading != null && reading.cycle().equals(TypecastCycle.key(day))) {
            int sent = Math.max(0, local - reading.base());
            return new Shown(reading.used() + sent, limit, true, reading.at(), sent);
        }
        return new Shown(Math.max(0, local), limit, false, 0, Math.max(0, local));
    }

    /**
     * The credits of what was sent in the last SETTLE_MS before asking at: Typecast may not have counted them yet (its
     * dashboard takes 1–2 minutes), so they stay added to its answer until it is asked again once they have settled.
     * sends: {when (ms), credits} each.
     */
    public static int unsettled(Iterable<long[]> sends, long at) {
        long sum = 0;
        for (long[] s : sends) if (s != null && s.length >= 2 && s[0] > at - SETTLE_MS && s[0] <= at) sum += Math.max(0, s[1]);
        return (int) Math.min(Integer.MAX_VALUE, sum);
    }
    /** What a line costs: one credit a character of the text sent (code points: an emoji is never sent, a letter is one). */
    public static int credits(String text) { return text == null ? 0 : text.codePointCount(0, text.length()); }
    /** Whether Typecast is asked now: forced (준 asked), never asked, or a minute since the last time. */
    public static boolean due(long tried, long now, boolean force) { return force || tried <= 0 || now - tried >= EVERY_MS; }
    /**
     * When it is asked after speaking, so that the last sentences settle into Typecast's number: never (-1) once its answer was
     * asked SETTLE_MS or more after the last sentence (answered: when the answer kept was asked, 0 for none); else SETTLE_MS
     * after the last sentence and a minute after the last ask at the soonest, and after asks that failed in a row (no network,
     * 429) longer each time: 1, 2, 4 … 32 minutes after the last. An ask that comes too early, or fails, leaves the next one
     * planned (검토: an ask 59.5 s after 사용량 opened was not due and nothing asked again, so the sentences stayed added twice).
     */
    public static long settleAt(long lastSent, long answered, long tried, int failures) {
        if (lastSent <= 0 || answered >= lastSent + SETTLE_MS) return -1;
        long gap = EVERY_MS << Math.min(Math.max(0, failures - 1), 5);
        return Math.max(lastSent + SETTLE_MS, tried <= 0 ? 0 : tried + gap);
    }
    /**
     * Since when the phone's own count of this month runs, for the row's "이 폰에서 센 값(… 부터)": kept is the key the count is
     * kept under (TypecastCycle), since the day kept with it when it began (ISO, blank when a version before this one began it),
     * counting the day this phone began counting what it sends (ISO, this version's first run). With nothing kept this month
     * the count is 0 since the 26th, or since counting began when that is later; a count kept by the calendar month runs from
     * its 1st; one begun by an earlier version is not known (null: 준's phone began this month's with the update after the 26th,
     * not on the 26th, 검토).
     */
    public static LocalDate since(String kept, String since, String counting, LocalDate day) {
        LocalDate start = TypecastCycle.start(day);
        if (TypecastCycle.current(kept, day)) {
            LocalDate began = date(since);
            if (began == null && kept.length() == 7) began = java.time.YearMonth.parse(kept).atDay(1);
            return began == null ? null : began.isBefore(start) ? start : began;
        }
        LocalDate began = date(counting);
        if (began == null || began.isAfter(day)) return day;
        return began.isAfter(start) ? began : start;
    }
    private static LocalDate date(String value) {
        try { return value == null || value.isBlank() ? null : LocalDate.parse(value.strip()); } catch (java.time.format.DateTimeParseException unreadable) { return null; }
    }

    /** Why Typecast did not answer, by its status (never the key). */
    public static String refused(int status) {
        if (status == 401 || status == 403) return "키를 받지 않았어요(HTTP " + status + ")";
        if (status == 429) return "요청이 많다고 해요(HTTP 429)";
        if (status >= 500) return "타입캐스트 서버 오류(HTTP " + status + ")";
        return "HTTP " + status;
    }

    /** "4,179 / 15,000 크레딧". */
    public static String amount(Shown s) { return String.format(Locale.KOREA, "%,d / %,d 크레딧", s.used(), s.limit()); }
    /**
     * The amount with whose number it is, for 설정's one-line list row: "4,179 / 15,000 크레딧 · 타입캐스트 3분 전", "… · 타입캐스트
     * 3분 전 + 이 폰 120", "321 / 15,000 크레딧 · 이 폰에서 센 값" (검토: the list showed the phone's count bare while the dashboard
     * differed).
     */
    public static String brief(Shown s, long now) {
        if (!s.typecasts()) return amount(s) + " · 이 폰에서 센 값";
        return amount(s) + " · 타입캐스트 " + ago(s.at(), now) + (s.sent() > 0 ? String.format(Locale.KOREA, " + 이 폰 %,d", s.sent()) : "");
    }
    /** "방금", "3분 전", "2시간 전", "3일 전". */
    public static String ago(long at, long now) {
        long s = Math.max(0, now - at) / 1000;
        return s < 60 ? "방금" : s < 3600 ? s / 60 + "분 전" : s < 86_400 ? s / 3600 + "시간 전" : s / 86_400 + "일 전";
    }
    /**
     * The row's line under the amount: when the credits fill again, then whose number it is and since when: "12월 26일
     * 갱신(26일 뒤) · 타입캐스트에서 방금 확인", "… · 타입캐스트에서 3분 전 확인 + 이 폰 120", or "… · 이 폰에서 센 값(11월 26일부터)
     * · 타입캐스트 확인 못 함: 키를 받지 않았어요(HTTP 401) 2분 전". asking: Typecast is being asked now; problem: why the last
     * ask failed (blank when it did not), at problemAt; since: since when the phone's own count runs (since(), null when not
     * known: "이 폰에서 센 값(빠진 날이 있을 수 있음)").
     */
    public static String detail(Shown s, LocalDate day, long now, boolean asking, String problem, long problemAt, LocalDate since) {
        long days = TypecastCycle.daysLeft(day);
        StringBuilder b = new StringBuilder();
        if (s.full()) b.append("다 썼어요 · ");
        b.append(TypecastCycle.renewsWords(day)).append(" 갱신(").append(days <= 1 ? "내일" : days + "일 뒤").append(") · ");
        boolean failed = problem != null && !problem.isBlank();
        if (s.typecasts()) {
            b.append("타입캐스트에서 ").append(ago(s.at(), now)).append(" 확인");
            if (s.sent() > 0) b.append(" + 이 폰 ").append(String.format(Locale.KOREA, "%,d", s.sent()));
            if (!asking && failed && problemAt > s.at()) b.append(" · 다시 묻지 못함: ").append(problem);
        } else {
            b.append("이 폰에서 센 값(").append(since == null ? "빠진 날이 있을 수 있음" : since.getMonthValue() + "월 " + since.getDayOfMonth() + "일부터").append(')');
            if (asking) b.append(" · 타입캐스트에 묻는 중");
            else if (failed) b.append(" · 타입캐스트 확인 못 함: ").append(problem).append(' ').append(ago(problemAt, now));
        }
        return b.toString();
    }
}
