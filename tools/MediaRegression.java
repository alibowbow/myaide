package dev.jun.gyeot.core;

import java.time.ZonedDateTime;
import java.util.List;
import org.json.JSONObject;

/**
 * 지금 재생 (core/NowPlaying) as the drive's log needed it (준: 네이버 지도 in front, YouTube behind it): which session is told
 * of or commanded, what media_status says and what it says comes next (YouTube shares no queue), when a command took effect,
 * the media tool's answer after it (an unchanged "다음 곡" never says it worked; a key sent unchecked never says who got it),
 * the note for the voice, and the rules that send "그 다음 있나" to media_status instead of the map's screen. Run by tools/build.py.
 */
final class MediaRegression {
    private static int checked;
    private static void check(boolean condition, String why) {
        if (!condition) throw new AssertionError(why);
        checked++;
    }
    private static void same(Object want, Object got, String why) { check(java.util.Objects.equals(want, got), why + ": want <" + want + "> got <" + got + ">"); }

    static final String YT = "com.google.android.youtube", MELON = "com.iloen.melon", OWN = "dev.jun.gyeot";
    static NowPlaying.Snapshot yt(String title, String state, long at) { return new NowPlaying.Snapshot(YT, "YouTube", title, "한로로", state, at, 220_000, true, false, false, ""); }

    public static void main(String[] args) {
        states();
        picking();
        telling();
        whatComesNext();
        commands();
        answers();
        notes();
        rules();
        System.out.println("NowPlaying regression checks passed: " + checked);
    }

    static void states() {
        same(NowPlaying.PLAYING, NowPlaying.state(3), "STATE_PLAYING");
        same(NowPlaying.PAUSED, NowPlaying.state(2), "STATE_PAUSED");
        same(NowPlaying.BUFFERING, NowPlaying.state(6), "STATE_BUFFERING");
        same(NowPlaying.BUFFERING, NowPlaying.state(10), "skipping to next is on its way");
        same(NowPlaying.STOPPED, NowPlaying.state(1), "STATE_STOPPED");
        same(NowPlaying.STOPPED, NowPlaying.state(7), "an error plays nothing");
        same(NowPlaying.NONE, NowPlaying.state(0), "STATE_NONE");
        // A position is said when it changes; while it plays it moves on with the clock, at its speed, never past the end.
        same(72_000L, NowPlaying.position(70_000, 1_000, 1f, 3_000, NowPlaying.PLAYING, 220_000), "two seconds on");
        same(70_000L, NowPlaying.position(70_000, 1_000, 1f, 3_000, NowPlaying.PAUSED, 220_000), "paused: where it stopped");
        same(220_000L, NowPlaying.position(219_000, 1_000, 1f, 9_000, NowPlaying.PLAYING, 220_000), "not past the end");
        same(-1L, NowPlaying.position(-1, 1_000, 1f, 3_000, NowPlaying.PLAYING, 220_000), "unknown stays unknown");
        same("1:12", NowPlaying.clock(72_000), "m:ss"); same("3:40", NowPlaying.clock(220_000), "the length");
        same("1:02:03", NowPlaying.clock(3_723_000), "h:mm:ss"); same("", NowPlaying.clock(-1), "unknown");
    }

    static void picking() {
        NowPlaying.Snapshot melonPaused = new NowPlaying.Snapshot(MELON, "멜론", "밤양갱", "비비", NowPlaying.PAUSED, 10_000, 150_000, true, true, true, "");
        NowPlaying.Snapshot ytPlaying = yt("입춘", NowPlaying.PLAYING, 72_000);
        NowPlaying.Snapshot empty = new NowPlaying.Snapshot("com.other", "Other", "", "", NowPlaying.NONE, -1, -1, false, false, false, "");
        same(1, NowPlaying.pick(List.of(melonPaused, ytPlaying), ""), "the one playing, though a paused one comes first in Android's order");
        same(0, NowPlaying.pick(List.of(melonPaused, yt("입춘", NowPlaying.PAUSED, 72_000)), ""), "nothing plays: the first paused one with a title");
        same(1, NowPlaying.pick(List.of(empty, melonPaused), ""), "a session that says nothing is left");
        same(-1, NowPlaying.pick(List.of(empty), ""), "nothing to tell of");
        same(-1, NowPlaying.pick(List.of(), ""), "no sessions");
        same(0, NowPlaying.pick(List.of(melonPaused, ytPlaying), "멜론"), "the app the user named wins (멜론 다시 틀어 줘)");
        same(1, NowPlaying.pick(List.of(melonPaused, yt("입춘", NowPlaying.PAUSED, 0)), "유튜브"), "유튜브 → YouTube's package");
        same(1, NowPlaying.pick(List.of(melonPaused, yt("입춘", NowPlaying.PAUSED, 0)), "YouTube"), "or its label");
        same(1, NowPlaying.pick(List.of(melonPaused, yt("입춘", NowPlaying.PAUSED, 0)), YT), "or its package");
        same(YT, NowPlaying.player("유튜브에서"), "유튜브 inside the words");
        same("com.google.android.apps.youtube.music", NowPlaying.player("유튜브 뮤직"), "유튜브뮤직 is not 유튜브");
        same("", NowPlaying.player("카카오톡"), "not a player");
        // The log's 01:38:22 "지금 정지된 유튜브 재생시켜줘" with YouTube's session gone: Melon, paused behind it, is not the one named.
        same(-1, NowPlaying.pick(List.of(melonPaused), "유튜브"), "a player named with no session is none, not another app's");
        same(-1, NowPlaying.pick(List.of(melonPaused, ytPlaying), "스포티파이"), "nor the one playing");
        same(-1, NowPlaying.pick(List.of(melonPaused), YT), "nor by its package");
        same(0, NowPlaying.pick(List.of(melonPaused), "음악 앱"), "words that name no player choose as without a hint");
        check(NowPlaying.named("유튜브") && NowPlaying.named(YT) && !NowPlaying.named("음악 앱") && !NowPlaying.named(""), "which hints name a player");
        JSONObject missing = NowPlaying.notFound("play", "유튜브");
        check(!missing.optBoolean("ok") && "not_found".equals(missing.optString("outcome")) && missing.optString("say").contains("‘유튜브’") && !missing.optString("say").contains("재생했어요"),
            "said so, nothing claimed: " + missing);
        NowPlaying.Snapshot lp = new NowPlaying.Snapshot(OWN, Brand.NAME + " LP", "좋은 날", "아이유", NowPlaying.PLAYING, 1_000, -1, false, false, false, "");
        same(lp, NowPlaying.picked(List.of(melonPaused, lp), ""), "this app's own LP page counts");
    }

    static void telling() {
        JSONObject now = NowPlaying.json(yt("입춘", NowPlaying.PLAYING, 72_000));
        same("YouTube에서 한로로 ‘입춘’ 재생 중이에요 (1:12 / 3:40).", now.optString("say"), "what plays, in one sentence");
        same("1:12", now.optString("position"), "position"); same("3:40", now.optString("duration"), "length");
        same(true, now.optBoolean("can_next"), "can skip"); same(false, now.optBoolean("queue_shared"), "YouTube shares no queue");
        check(!now.has("next"), "no next title invented");
        same("YouTube에서 ‘한로로 - 입춘 (Official MV)’ 일시정지 상태예요 (1:12 / 3:40).",
            NowPlaying.say(yt("한로로 - 입춘 (Official MV)", NowPlaying.PAUSED, 72_000)), "paused; the artist in the title is not said twice");
        check(NowPlaying.say(new NowPlaying.Snapshot(YT, "YouTube", "", "", NowPlaying.PLAYING, -1, -1, false, false, false, "")).contains("제목은 앱이 알려 주지 않아요"),
            "no title: said so, nothing made up");
        JSONObject none = NowPlaying.json(null);
        same(NowPlaying.NONE, none.optString("state"), "nothing plays"); check(none.optString("say").contains("없어요"), "said: " + none);
        JSONObject off = NowPlaying.accessOff(true);
        same("notification_access", off.optString("error_code"), "no 알림 접근 is its own error");
        check(!off.optBoolean("ok") && off.optString("say").contains("알림 접근") && off.optString("say").contains("알림을 누르면"), "the way to allow it, one tap: " + off);
        check(NowPlaying.accessOff(false).optString("say").contains("설정"), "without the notification: where it is");
    }

    static void whatComesNext() {
        // The log's "그 다음 있나": YouTube shares no queue. It can skip, so the honest answer is that, without a title.
        String yt = NowPlaying.upNext(yt("입춘", NowPlaying.PLAYING, 72_000));
        check(yt.contains("넘길 수는 있어요") && yt.contains("제목은 알려 주지 않아요"), "skip only: " + yt);
        String stuck = NowPlaying.upNext(new NowPlaying.Snapshot(YT, "YouTube", "입춘", "", NowPlaying.PLAYING, 0, -1, false, false, false, ""));
        check(stuck.contains("넘기기도 받지 않아요") && stuck.contains("마지막일 수"), "neither: " + stuck);
        String queued = NowPlaying.upNext(new NowPlaying.Snapshot(MELON, "멜론", "밤양갱", "비비", NowPlaying.PLAYING, 0, -1, true, true, true, "사랑은 늘 도망가"));
        same("재생 목록에서 다음은 ‘사랑은 늘 도망가’ 차례예요.", queued, "a shared queue: its next title");
        check(NowPlaying.upNext(new NowPlaying.Snapshot(MELON, "멜론", "밤양갱", "비비", NowPlaying.PLAYING, 0, -1, false, true, true, "")).contains("마지막"), "the last in the queue");
        check(NowPlaying.upNext(null).contains("알 수 없어요"), "nothing plays");
        same(queued, NowPlaying.json(new NowPlaying.Snapshot(MELON, "멜론", "밤양갱", "비비", NowPlaying.PLAYING, 0, -1, true, true, true, "사랑은 늘 도망가")).optString("up_next"), "in media_status");
    }

    static void commands() {
        NowPlaying.Snapshot before = yt("입춘", NowPlaying.PLAYING, 72_000);
        check(NowPlaying.done("next", before, yt("사랑하게 될 거야", NowPlaying.BUFFERING, 0)), "next: a new title");
        check(!NowPlaying.done("next", before, yt("입춘", NowPlaying.PLAYING, 75_000)), "next: the same track playing on");
        check(NowPlaying.done("next", before, yt("입춘", NowPlaying.PLAYING, 500)), "next: the same track from its start (a repeated one), as the final answer");
        check(NowPlaying.done("previous", before, yt("입춘", NowPlaying.PLAYING, 200)), "previous: most players start the track over first");
        // While still watched: many players say the position went to 0 before they say the next item. That first callback
        // holds the old title at 0, and it answered "다음 곡으로 넘겼어요: 한로로 ‘입춘’", the song that had just ended.
        check(!NowPlaying.done("next", before, yt("입춘", NowPlaying.BUFFERING, 0), false), "next: the old title at 0 before the app said its item is not done yet");
        check(NowPlaying.done("next", before, yt("입춘", NowPlaying.PLAYING, 300), true), "next: the same title from its start once the app said its item (a repeated one)");
        check(NowPlaying.done("next", before, yt("사랑하게 될 거야", NowPlaying.BUFFERING, 0), false), "next: a new title is done at once");
        check(!NowPlaying.done("previous", before, yt("입춘", NowPlaying.BUFFERING, 0), false), "previous: '처음부터 다시' only once the app said its item, or at the wait's end");
        check(!NowPlaying.done("next", before, new NowPlaying.Snapshot(MELON, "멜론", "밤양갱", "", NowPlaying.PLAYING, 0, -1, true, true, false, "")),
            "another app's song is not this one's next");
        check(NowPlaying.done("play", yt("입춘", NowPlaying.PAUSED, 72_000), before), "play: playing");
        check(NowPlaying.done("play", yt("입춘", NowPlaying.PAUSED, 72_000), yt("입춘", NowPlaying.BUFFERING, 72_000)), "play: loading to play");
        check(!NowPlaying.done("play", yt("입춘", NowPlaying.PAUSED, 72_000), yt("입춘", NowPlaying.PAUSED, 72_000)), "play: still paused");
        check(NowPlaying.done("pause", before, yt("입춘", NowPlaying.PAUSED, 72_000)), "pause: paused");
        check(NowPlaying.done("pause", before, null), "pause: the session gone");
        check(!NowPlaying.done("pause", before, before), "pause: playing on");
        check(NowPlaying.already("play", before) && !NowPlaying.already("pause", before), "already playing");
        check(NowPlaying.already("pause", yt("입춘", NowPlaying.PAUSED, 1)) && !NowPlaying.already("play", null), "already paused; nothing known");
        same("next", DeviceActions.mediaCommand(DeviceActions.parse(DeviceActions.MEDIA, new JSONObject().put("command", "next"), "", ZonedDateTime.now())), "the command of a media call");
        same("pause", DeviceActions.mediaCommand(DeviceActions.parse(DeviceActions.MEDIA, new JSONObject().put("command", "pause").put("app", "유튜브"), "", ZonedDateTime.now())), "an app named is fine");
        same("다음 곡", DeviceActions.mediaLabel("next"), "its label");
    }

    static void answers() {
        NowPlaying.Snapshot before = yt("입춘", NowPlaying.PLAYING, 72_000);
        JSONObject changed = NowPlaying.result("next", before, yt("사랑하게 될 거야", NowPlaying.PLAYING, 0), "session", true);
        same("changed", changed.optString("outcome"), "it moved on");
        same("다음 곡으로 넘겼어요: 한로로 ‘사랑하게 될 거야’ (YouTube).", changed.optString("say"), "names what plays now");
        same("사랑하게 될 거야", changed.optString("title"), "and gives it");
        // The log's 01:34 "다음 곡": if the title stays, the answer says so (it was "‘다음 곡’ 신호를 보냈어요" before, whatever happened).
        JSONObject stayed = NowPlaying.result("next", before, yt("입춘", NowPlaying.PLAYING, 75_000), "session", true);
        same("unchanged", stayed.optString("outcome"), "nothing changed");
        check(!stayed.optBoolean("ok"), "not ok");
        check(stayed.optString("say").contains("그대로") && stayed.optString("say").contains("‘입춘’") && !stayed.optString("say").contains("넘겼어요"), "never says it worked: " + stayed);
        JSONObject cannot = NowPlaying.result("next", new NowPlaying.Snapshot(YT, "YouTube", "입춘", "", NowPlaying.PLAYING, 0, -1, false, false, false, ""),
            new NowPlaying.Snapshot(YT, "YouTube", "입춘", "", NowPlaying.PLAYING, 4_000, -1, false, false, false, ""), "session", true);
        check(cannot.optString("say").contains("넘기기를 받지 않아요"), "why: the app takes no 다음 now: " + cannot);
        JSONObject played = NowPlaying.result("play", yt("입춘", NowPlaying.PAUSED, 72_000), before, "session", true);
        same("changed", played.optString("outcome"), "the log's 01:38 '정지된 유튜브 재생시켜줘'"); check(played.optString("say").startsWith("재생했어요"), played.toString());
        JSONObject stillPaused = NowPlaying.result("play", yt("입춘", NowPlaying.PAUSED, 72_000), yt("입춘", NowPlaying.PAUSED, 72_000), "session", true);
        check(stillPaused.optString("say").contains("아직 멈춰"), "play that did not: " + stillPaused);
        same("already", NowPlaying.result("play", before, before, "session", true).optString("outcome"), "already playing");
        same("changed", NowPlaying.result("pause", before, null, "session", true).optString("outcome"), "paused, its session gone");
        same("처음부터 다시 틀었어요: 한로로 ‘입춘’ (YouTube).", NowPlaying.result("previous", before, yt("입춘", NowPlaying.PLAYING, 100), "session", true).optString("say"), "previous restarted it");
        // A media key (no app says what it plays): sent, and said to be unchecked, never "재생 중인 앱이 받아요".
        JSONObject key = NowPlaying.result("next", null, null, "key", true);
        same("sent", key.optString("outcome"), "a key"); check(key.optString("say").contains("확인하지 못했어요"), "unchecked: " + key);
        JSONObject noAccess = NowPlaying.result("next", null, null, "key", false);
        check(noAccess.optString("say").contains("알림 접근") && !noAccess.optBoolean("notification_access", true), "how to have it checked: " + noAccess);
        // 퍼레's media (sent, not checked) no longer claims who got it.
        String buddy = DeviceActions.result(DeviceActions.parse(DeviceActions.MEDIA, new JSONObject().put("command", "next"), "", ZonedDateTime.now()), null, "session").optString("say");
        check(!buddy.contains("받아요"), "who got the key is not known: " + buddy);
    }

    static void notes() {
        NowPlaying.Snapshot a = yt("입춘", NowPlaying.PLAYING, 72_000);
        check(NowPlaying.same(a, yt("입춘", NowPlaying.PLAYING, 90_000)), "a position moving on is no news");
        check(NowPlaying.same(a, yt("입춘", NowPlaying.BUFFERING, 90_000)), "nor a moment of loading");
        check(!NowPlaying.same(a, yt("입춘", NowPlaying.PAUSED, 90_000)), "paused is");
        check(!NowPlaying.same(a, yt("사랑하게 될 거야", NowPlaying.PLAYING, 0)), "another track is");
        check(!NowPlaying.same(a, null) && NowPlaying.same(null, null), "gone is; nothing and nothing is not");
        String start = NowPlaying.line(a, false), moved = NowPlaying.line(yt("사랑하게 될 거야", NowPlaying.PLAYING, 0), true);
        check(start.contains("YouTube") && start.contains("‘입춘’") && start.contains("재생 중") && start.contains("대답하지 마세요"), "the note: " + start);
        check(!start.contains("바뀌었어요") && moved.contains("방금 바뀌었어요"), "a change is marked: " + moved);
        check(NowPlaying.line(null, true).contains("끝났어요"), "it stopped");
        // A change soon after the media answer is that answer's only when it is what the answer said. On weak data "다음 곡"
        // timed out as unchanged and the next title came half a second later: that change is told.
        JSONObject unchanged = NowPlaying.result("next", a, yt("입춘", NowPlaying.PLAYING, 75_000), "session", true);
        check(!NowPlaying.told(unchanged, yt("사랑하게 될 거야", NowPlaying.BUFFERING, 0)), "a new title after '그대로예요' is news");
        check(NowPlaying.told(unchanged, yt("입춘", NowPlaying.PLAYING, 78_000)), "the same track playing on is what it said");
        JSONObject loading = NowPlaying.result("play", yt("입춘", NowPlaying.PAUSED, 72_000), yt("입춘", NowPlaying.BUFFERING, 72_000), "session", true);
        check(NowPlaying.told(loading, yt("입춘", NowPlaying.PLAYING, 72_500)), "재생했어요 at loading, then playing: said");
        check(!NowPlaying.told(loading, yt("입춘", NowPlaying.PAUSED, 72_500)), "재생했어요, then paused again a moment later: told");
        check(!NowPlaying.told(NowPlaying.result("next", null, null, "key", true), a), "a key told nothing of what plays");
        check(NowPlaying.told(NowPlaying.result("pause", a, null, "session", true), null) && !NowPlaying.told(null, a), "gone after a pause is what it said; no answer said nothing");
        JSONObject play = new JSONObject().put("ok", true).put("app", "YouTube").put("title", "입춘").put("playing", true);
        check(NowPlaying.told(play, a) && !NowPlaying.told(play, yt("입춘", NowPlaying.PAUSED, 72_000)), "a play_media answer, by its playing");
    }

    static void rules() {
        // "계속 재생 중이야", "그 다음 있나": the player, not the screen in front (the hands read 네이버지도 three times).
        check(DeviceActions.PHONE_RULE.contains(NowPlaying.FUNCTION) && DeviceActions.PHONE_RULE.contains("never phone_screen"), "the rule: " + DeviceActions.PHONE_RULE);
        check(PhoneTools.instructions(PhoneTools.CHATGPT).contains(NowPlaying.FUNCTION) && PhoneTools.instructions(PhoneTools.GEMINI).contains(NowPlaying.FUNCTION), "for either phone controller");
        check(PhoneTools.declarations().toString().contains("media_status"), "phone_screen points to it");
        JSONObject declared = NowPlaying.declaration();
        same(NowPlaying.FUNCTION, declared.optString("name"), "declared");
        check(declared.optString("description").contains("up_next") && declared.optString("description").contains("phone_screen"), "what it is for: " + declared);
        JSONObject media = null; org.json.JSONArray device = DeviceActions.declarations();
        for (int i = 0; i < device.length(); i++) if (DeviceActions.MEDIA.equals(device.optJSONObject(i).optString("name"))) media = device.optJSONObject(i);
        check(media != null && media.optJSONObject("parameters").optJSONObject("properties").has("app"), "media takes the player named: " + media);
        same("YouTube · 재생 중", VoiceToolLog.reply(NowPlaying.FUNCTION, NowPlaying.json(a()), -1, null).replace("← media_status ok · ", ""), "the log: app and state, never the title");
        check(!VoiceToolLog.reply("media", NowPlaying.result("next", a(), yt("사랑하게 될 거야", NowPlaying.PLAYING, 0), "session", true), 900, null).contains("사랑하게"),
            "no title in the phone log");
        check(VoiceToolLog.reply("media", NowPlaying.result("next", a(), yt("사랑하게 될 거야", NowPlaying.PLAYING, 0), "session", true), 900, null).startsWith("← media changed · YouTube"),
            "the log says it changed");
    }
    private static NowPlaying.Snapshot a() { return yt("입춘", NowPlaying.PLAYING, 72_000); }
}
