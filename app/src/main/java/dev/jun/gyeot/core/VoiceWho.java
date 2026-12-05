package dev.jun.gyeot.core;

import java.util.regex.Pattern;

/**
 * Whose voice 퍼레 hears in its talk, as far as the phone can tell, and what 퍼레 says of it (준, 2026-12-06, a screenshot:
 * "내 목소리가 누구게?" played the song '나는 누구', and "대장님이야 아니야?" got a guess: 퍼레's brain was told only "a guest"
 * or nothing, so asked whose voice it was it made something up; the phone's log of the same minute says "내 목소리가 아님
 * 0.01 (기준 0.30 · 목소리 0.9초)" for the user's own short words over the song). Three things:
 *  - of(): the turn's verdict from 음성조작's 내 목소리 (OwnerVoice). Another voice is called so only when the phone could
 *    really tell: a voice long enough (OTHER_MIN_VOICED_MS), with no music playing over it and not through the call's
 *    microphone; else it is UNSURE and the talk goes on with whoever it was before (a second of the user's own voice over a
 *    song scored 0.01, and 퍼레 said "우리 대장님 목소리가 아니네", dropped the talk so far and would do nothing on the phone).
 *  - asks(): the user asking whose voice this is; answer(): 퍼레's own answer from the verdict, with no brain (a brain with
 *    tools took "누구게" for a song to play).
 *  - line(): the verdict for the brain's input, for the same question in other words.
 * Pure: no Android.
 */
public final class VoiceWho {
    private VoiceWho() {}

    /** OWNER: the enrolled voice. OTHER: another voice. UNSURE: could not be told this time. NONE: no voice is enrolled. DEAF: heard without its sound (the phone's recognizer). */
    public enum Kind { OWNER, OTHER, UNSURE, NONE, DEAF }

    /** How much voice (ms) a turn needs before 퍼레 calls it someone else's; under it only "it is the user" is believed. */
    public static final int OTHER_MIN_VOICED_MS = 1400;

    /** The turn's kind from 음성조작's verdict; overMusic: music plays over the talk; overMic: heard by the call's microphone (it sounds unlike the enrolled one). */
    public static Kind of(OwnerVoice.Who who, int voicedMs, boolean overMusic, boolean overMic) {
        if (who == null) return Kind.NONE;
        return switch (who) {
            case OWNER -> Kind.OWNER;
            case OTHER -> overMic || overMusic || voicedMs < OTHER_MIN_VOICED_MS ? Kind.UNSURE : Kind.OTHER;
            case SHORT -> Kind.UNSURE;
            default -> Kind.NONE;
        };
    }
    /** The kind from 퍼레's own fingerprint (VoicePrint), used when 내 목소리 is not enrolled. */
    public static Kind of(VoicePrint.Who who) {
        if (who == null) return Kind.NONE;
        return switch (who) { case OWNER -> Kind.OWNER; case STRANGER -> Kind.OTHER; default -> Kind.UNSURE; };
    }

    // A thing to play or sing is not this question ("나는 누구 틀어 줘": the song), nor a question about a singer.
    private static final Pattern MEDIA = Pattern.compile("틀어|들려|재생|불러|노래|음악|가수|곡|라디오|영상|유튜브");
    // "이 목소리 누구야" is left to the brain: with a song playing it asks about the singer.
    private static final Pattern MY_VOICE = Pattern.compile("(내|제)목소리.{0,8}(누구|누군|누굴|알아|알겠|기억|맞춰|맞혀|맞아|맞지|맞는|인식|구별|구분)");
    // At the start of what was said (after a call or a filler): "나 누구게", "그럼 내가 누군지 맞춰 봐"; not "하나 누구…".
    private static final Pattern WHO_AM_I = Pattern.compile("^(퍼레야|퍼레|지금|그럼|그러면|자|음|야)*(나|내가|난|저|제가|전)(는|가)?누(구게|군지|구인지|구야|구일까|구같|군줄|구냐|구니|구지|구$)");
    private static final Pattern WHO_SPEAKS = Pattern.compile("(지금)?(말하는|얘기하는|이야기하는)(사람|게|거|건)(이|가|은|는)?누(구|군)");
    private static final Pattern KNOW_ME = Pattern.compile("^(퍼레야|퍼레|지금|그럼|그러면|자|음|야)*(나|내가|날|저|제가)(를|가)?(누군지|누구인지|누군줄)?(알아보|알아봐|알아맞|못알아)");

    /**
     * Whether said asks whose voice this is: "내 목소리가 누구게?", "내 목소리 알아?", "나 누구게?", "내가 누군지 맞춰 봐",
     * "지금 말하는 사람 누구야?", "나 알아보겠어?", and with the user's title "대장님이야 아니야?", "나 대장님 맞아?". Not a
     * song or a singer asked for ("나는 누구 틀어 줘", "이 노래 누구 목소리야"), not a long sentence that only holds the words.
     */
    public static boolean asks(String said, String title) {
        if (said == null) return false;
        String t = said.replaceAll("[\\s\\p{Punct}…~！？。、]+", "");
        if (t.isEmpty() || t.length() > 24 || MEDIA.matcher(t).find()) return false;
        if (MY_VOICE.matcher(t).find() || WHO_AM_I.matcher(t).find() || WHO_SPEAKS.matcher(t).find() || KNOW_ME.matcher(t).find()) return true;
        String name = title == null ? "" : title.replaceAll("\\s+", "");
        for (String who : name.isEmpty() ? new String[] {"대장님", "주인"} : new String[] {name, "대장님", "주인"}) {
            String q = Pattern.quote(who);
            // "대장님이야 아니야", "대장님 맞아 아니야", "나 대장님 맞아?", "내가 대장님 같아?", "나 대장님인지 알아?"; a bare
            // "대장님 아니야" is a thing said, not asked.
            if (Pattern.compile(q + "(이야|야|이게|일까|맞아|맞지|같아)(아니야|아냐|아닌가|아닐까)").matcher(t).find()) return true;
            if (Pattern.compile("(나|내가|난|저|제가|지금|이게|이거)(는|가)?" + q + "(이)?(맞아|맞지|맞는|같아|인지|인거|일까|이게|게)").matcher(t).find()) return true;
            if (Pattern.compile(q + "목소리(가)?(맞아|맞지|맞는|같아|아니야|아냐|인지)").matcher(t).find()) return true;
        }
        return false;
    }

    /**
     * 퍼레's answer when asked whose voice it hears (n: any number, for one of a few ways to say it). kind: this turn's;
     * before: the last turn the phone was sure of (null: none in this talk), told when this turn could not be told.
     */
    public static String answer(Kind kind, Kind before, String title, int n) {
        String t = title == null || title.isBlank() ? "대장님" : title.strip();
        int i = Math.floorMod(n, 3);
        return switch (kind == null ? Kind.NONE : kind) {
            case OWNER -> new String[] {t + " 목소리 맞아! 딱 알아봤지~", "당연히 " + t + "이지! 목소리만 들어도 알아.", t + "이야! 내가 " + t + " 목소리를 모를 리 없지."}[i];
            case OTHER -> new String[] {"음, 내가 아는 " + t + " 목소리랑은 다르게 들려. " + t + " 맞으면 조금 더 길게 말해 줘!", "어라, " + t + " 목소리가 아닌 것 같은데? 맞다면 한 번만 더 말해 줘.",
                "내 귀엔 " + t + " 목소리랑 달라. 혹시 " + t + "이면 다시 말해 줄래?"}[i];
            case UNSURE -> before == Kind.OWNER ? "방금은 잘 못 가렸는데, 아까 들은 걸로는 " + t + " 맞아!"
                : before == Kind.OTHER ? "방금은 잘 못 가렸어. 아까는 " + t + " 목소리랑 다르게 들렸어."
                : "방금은 너무 짧거나 다른 소리가 섞여서 못 가렸어. 조금만 길게 말해 줘!";
            case DEAF -> "지금은 휴대폰 인식기로 듣고 있어서 목소리는 못 가려.";
            case NONE -> "아직 " + t + " 목소리를 등록 안 해서 몰라. 설정의 음성조작 모드에서 내 목소리 등록을 해 주면 알아볼게!";
        };
    }

    /** The verdict as a line of the brain's input ("" for none to tell). */
    public static String line(Kind kind, String title) {
        String t = title == null || title.isBlank() ? "대장님" : title.strip();
        if (kind == null) return "";
        return switch (kind) {
            case OWNER -> "목소리: 방금 말은 등록된 " + t + " 목소리와 같아.";
            case OTHER -> "목소리: 방금 말은 등록된 " + t + " 목소리와 달라.";
            case UNSURE -> "목소리: 방금 말은 누구 목소리인지 가리지 못했어(짧거나 다른 소리가 섞임).";
            case DEAF -> "목소리: 휴대폰 인식기로 들어서 누구 목소리인지 몰라.";
            case NONE -> "목소리: 등록된 목소리가 없어서 누가 말하는지 몰라.";
        };
    }
}
