package dev.jun.gyeot.core;

import java.util.List;
import java.util.Locale;
import java.util.regex.Pattern;
import org.json.JSONArray;
import org.json.JSONObject;

/**
 * What a phone run clears from its way by itself (폰월드 1라운드, 2026-12-04): an app's own notice over the screen it opened on
 * (a new version, today's event, a rating ask, tips) is closed with the button that only closes it, and a list is scrolled to
 * find a row below the fold. Before, a macro stopped at "‘디스플레이’를 찾지 못했어요" under KakaoTalk's event popup or a
 * settings list that grew, and a phone_batch stopped there for the model to do it. Nothing that may confirm, update, allow,
 * save, discard, buy or cancel is pressed: only the exact closing labels below, never on a reading that speaks of unsaved or
 * deleted work or holds typed text, and each tap still goes through the gate as every step does. Pure Java: MacroPlay and
 * PhoneBatch use it.
 */
public final class ScreenClear {
    private ScreenClear() {}

    /** Labels (squashed) that only close a notice, the ones that keep it from coming back first. */
    static final List<String> CLOSERS = List.of(
        "오늘하루보지않기", "오늘하루그만보기", "오늘그만보기", "오늘은그만보기", "오늘하루열지않기", "하루동안보지않기", "24시간동안보지않기", "일주일간보지않기",
        "일주일동안보지않기", "7일간보지않기", "7일동안보지않기", "다시보지않기", "다시보지않음", "다시는보지않기", "다시표시하지않음",
        "나중에", "나중에하기", "나중에할게요", "다음에", "다음에하기", "다음에할게요", "나중에업데이트", "다음에업데이트", "괜찮아요", "괜찮습니다",
        "아니요괜찮아요", "아니요괜찮습니다", "건너뛰기", "넘어가기", "닫기", "팝업닫기", "광고닫기", "창닫기", "안내닫기", "x닫기",
        "notnow", "later", "maybelater", "remindmelater", "nothanks", "nothankyou", "skip", "close", "dismiss", "closepopup", "closead", "dontshowagain");
    /** A reading that speaks of work that may be lost or undone: nothing on it is closed without someone looking. */
    private static final Pattern WORK = Pattern.compile("(?i)작성|저장하지|저장\\s*안|저장되지|삭제|버리|버릴|변경\\s*사항|변경한|입력한|나가시겠|나갈까|취소하시겠|취소할까|중단|"
        + "discard|unsaved|unsent|delete|lose your|lose changes");

    /** The words a control shows, squashed (no case, spaces or marks), the way CLOSERS are written. */
    static String squash(String value) {
        return value == null ? "" : value.toLowerCase(Locale.ROOT).replaceAll("[\\s\\p{Punct}’‘“”·•…×✕✖]+", "");
    }

    /** Whether leaving reading could lose work: a field holds typed text, or it speaks of unsaved or deleted work (WORK). */
    /**
     * Whether a field holds typed words: an empty field on Android reads its hint back as its text (TextView's text for
     * accessibility is the hint when it is empty), so text that is the hint is no typing.
     */
    static boolean typed(JSONObject e) {
        if (!e.optString("flags").contains("edit")) return false;
        String text = e.optString("text").strip();
        return !text.isEmpty() && !text.equals(e.optString("hint").strip());
    }
    public static boolean keepsWork(JSONObject reading) {
        JSONArray all = reading == null ? null : reading.optJSONArray("elements");
        for (int i = 0; all != null && i < all.length(); i++) {
            JSONObject e = all.optJSONObject(i);
            if (e == null) continue;
            if (typed(e)) return true;
            if (WORK.matcher(e.optString("text") + " " + e.optString("desc")).find()) return true;
        }
        return false;
    }

    /**
     * The id of the control on reading that closes an app's notice and does nothing else, or null: a control that can be
     * pressed whose text (or, with no text, description) is one of CLOSERS, the earliest in CLOSERS first; none when the reading
     * speaks of work that may be lost (WORK) or a field holds typed text.
     */
    public static String closer(JSONObject reading) {
        JSONArray all = reading == null ? null : reading.optJSONArray("elements");
        if (all == null) return null;
        String found = null; int rank = Integer.MAX_VALUE;
        for (int i = 0; i < all.length(); i++) {
            JSONObject e = all.optJSONObject(i);
            if (e == null) continue;
            String flags = e.optString("flags");
            if (typed(e)) return null;
            if (WORK.matcher(e.optString("text") + " " + e.optString("desc")).find()) return null;
            if (e.optString("id").isEmpty() || !(flags.contains("click") || "button".equals(e.optString("role")))) continue;
            String words = squash(e.optString("text"));
            if (words.isEmpty()) words = squash(e.optString("desc"));
            int at = CLOSERS.indexOf(words);
            if (at >= 0 && at < rank) { rank = at; found = e.optString("id"); }
        }
        return found;
    }

    /**
     * Whether reading is Android's own permission dialog over an app ("‘카카오톡’에서 알림을 보내도록 허용하시겠습니까?", the
     * map's location ask: 폰월드 5라운드): the permission controller's window with its allow or deny buttons. A run grants
     * nothing nobody asked for and refuses nothing either: it backs out of the dialog (Android takes back as no answer; the app
     * may ask again another time), and only from a dialog, never from the permission controller's settings pages.
     */
    public static boolean permissionAsk(JSONObject reading) {
        if (reading == null || !PERMISSION_APP.matcher(reading.optString("app")).matches()) return false;
        JSONArray all = reading.optJSONArray("elements");
        for (int i = 0; all != null && i < all.length(); i++) {
            JSONObject e = all.optJSONObject(i);
            if (e == null) continue;
            if (e.optString("vid").matches(".*:id/permission_(?:allow|deny)\\w*_button")) return true;
            if (DENY.contains(squash(e.optString("text")))) return true;
        }
        return false;
    }
    private static final Pattern PERMISSION_APP = Pattern.compile("com\\.(?:google\\.)?android\\.permissioncontroller");
    /** The dialog's refusing button (squashed), which only a permission dialog shows. */
    private static final List<String> DENY = List.of("허용안함", "허용하지않음", "허용안하기", "dontallow", "donotallow", "deny");

    /** The id of the list a row below the fold is looked for in: the largest element that scrolls up and down, or null. */
    public static String list(JSONObject reading) {
        JSONArray all = reading == null ? null : reading.optJSONArray("elements");
        String found = null; long biggest = 0;
        for (int i = 0; all != null && i < all.length(); i++) {
            JSONObject e = all.optJSONObject(i);
            if (e == null || e.optString("id").isEmpty() || !e.optString("flags").contains("scroll")) continue;
            JSONArray b = e.optJSONArray("bounds");
            if (b == null || b.length() != 4) continue;
            long w = Math.max(0, b.optInt(2) - b.optInt(0)), h = Math.max(0, b.optInt(3) - b.optInt(1));
            // A row of chips that scrolls sideways holds no row below the fold.
            if (h < 300 || w * h <= biggest) continue;
            biggest = w * h; found = e.optString("id");
        }
        return found;
    }

    /** The words of element id on reading, for the log ("" when not there). */
    public static String label(JSONObject reading, String id) {
        JSONArray all = reading == null ? null : reading.optJSONArray("elements");
        for (int i = 0; all != null && id != null && i < all.length(); i++) {
            JSONObject e = all.optJSONObject(i);
            if (e != null && id.equals(e.optString("id"))) return e.optString("text").isBlank() ? e.optString("desc") : e.optString("text");
        }
        return "";
    }
}
