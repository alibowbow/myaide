package dev.jun.gyeot.core;

import java.util.List;
import java.util.Locale;
import org.json.JSONObject;
import static dev.jun.gyeot.core.Jsons.*;

/**
 * 지금 재생: what plays on the phone, as the media sessions of the apps playing it say (MediaNow reads them), for the voice
 * assistant's media_status and media tools. While the user drove with 네이버 지도 in front and YouTube behind it, the assistant
 * could not tell what played: "다음 곡" went out as a bare media key answered "신호를 보냈어요", "계속 재생 중이야" and "그 다음
 * 있나" were answered by reading the screen in front, which was the map. Whether that key reached YouTube is not known (the log
 * shows only that it was sent). So a command goes to the playing app's own session, and its answer says what plays after it
 * or that nothing changed; "다음 곡 있어?" is answered only from what the app shares (its queue's next title, only that it can
 * skip, or neither), never invented. Pure, so tools/MediaRegression checks it.
 */
public final class NowPlaying {
    public static final String FUNCTION = "media_status";
    /** A session's play state, from android.media.session.PlaybackState (state()). */
    public static final String PLAYING = "playing", PAUSED = "paused", BUFFERING = "buffering", STOPPED = "stopped", NONE = "none";
    /**
     * A command took effect when the same track is back near its start (이전 곡 on most players restarts the track first):
     * it was further in than this before, and is within this of the start after. Not a limit on anything the user asks.
     */
    static final long RESTART_MS = 3000;
    private NowPlaying() {}

    /**
     * One app's session as it is now. app: the name to say (its label; this app's own LP page as "들퍼레 LP"). position and
     * duration in ms, -1 when the app does not say. queueShared: the app shares its queue and the playing item is in it;
     * nextTitle is the item after it then ("" when it is the last).
     */
    public record Snapshot(String pkg, String app, String title, String artist, String state, long positionMs, long durationMs,
                           boolean canNext, boolean canPrevious, boolean queueShared, String nextTitle) {
        public Snapshot {
            pkg = pkg == null ? "" : pkg; app = app == null || app.isBlank() ? pkg : app.strip();
            title = clean(title); artist = clean(artist); nextTitle = clean(nextTitle); state = state == null ? NONE : state;
        }
        /** Playing, or about to (buffering, skipping): sound is on its way. */
        public boolean moving() { return PLAYING.equals(state) || BUFFERING.equals(state); }
        public boolean titled() { return !title.isEmpty(); }
    }

    /** android.media.session.PlaybackState's STATE_* number as one of five words (MediaNowTests checks the numbers). */
    public static String state(int playbackState) {
        return switch (playbackState) {
            case 3, 4, 5 -> PLAYING;            // playing, fast forwarding, rewinding
            case 6, 8, 9, 10, 11 -> BUFFERING;  // buffering, connecting, skipping to previous, next, a queue item
            case 2 -> PAUSED;
            case 1, 7 -> STOPPED;               // stopped, error
            default -> NONE;
        };
    }
    /**
     * Where the track is now: the position the session last said, moved on by the time since then at its speed while it
     * plays (PlaybackState reports a position only when something changes). -1 when unknown; never past the end.
     */
    public static long position(long said, long saidAt, float speed, long now, String state, long durationMs) {
        if (said < 0) return -1;
        long at = said;
        if (PLAYING.equals(state) && saidAt > 0 && now > saidAt) at += (long) ((now - saidAt) * (double) speed);
        if (durationMs > 0) at = Math.min(at, durationMs);
        return Math.max(0, at);
    }
    /** "1:12", "1:02:03"; "" when unknown. */
    public static String clock(long ms) {
        if (ms < 0) return "";
        long s = ms / 1000, h = s / 3600, m = s % 3600 / 60, r = s % 60;
        return h > 0 ? String.format(Locale.ROOT, "%d:%02d:%02d", h, m, r) : String.format(Locale.ROOT, "%d:%02d", m, r);
    }

    /** The apps a song or video is played in, by the words for them (퍼레's 찾아 틀기 and the assistant's app hint alike). */
    public static final String[][] PLAYERS = {
        {"com.google.android.apps.youtube.music", "유튜브뮤직", "youtubemusic", "ytmusic", "유튜브음악"},
        {"com.google.android.youtube", "유튜브", "youtube"},
        {"com.iloen.melon", "멜론", "melon"},
        {"com.spotify.music", "스포티파이", "spotify"},
        {"com.ktmusic.geniemusic", "지니", "지니뮤직", "genie"},
        {"com.sec.android.app.music", "삼성뮤직", "samsungmusic"}};
    /** The player's package for the words that name it, "" for none: the name as said first (유튜브뮤직 is not 유튜브), then one inside the words (유튜브에서). */
    /** Whether a package is one of the players known (NowPlaying.PLAYERS). */
    public static boolean isPlayer(String pkg) {
        for (String[] p : PLAYERS) if (p[0].equals(pkg)) return true;
        return false;
    }
    /**
     * The player a play request with no player named goes to: the one named in the words, else a music player that is in front
     * now (2026-12-03 기록: "유튜브 뮤직 앱으로" opened YT Music, then "…입춘 틀어 줘" played in the YouTube app), else "" (the
     * default: YouTube Music, PlayRequest.app). The YouTube app in front is no reason (준: "기본적으로 노래는 유튜브뮤직에서 틀고 /
     * 앞에 유튜브라고 붙이면 유튜브에서 노래틀기").
     */
    public static String playerFor(String named, String front) { return playerFor(named, front, List.of()); }
    /**
     * With the phone's media sessions: a music player that plays now (or was paused on a song) when none is named or in front
     * (2026-12-05 01:35 기록: YouTube Music played 입춘 behind Naver Maps, "안너로 사랑하게 될 거야 틀어줘" went to the YouTube app).
     * The YouTube app's own session is no reason, nor the YouTube app in front: only "유튜브에서 …" plays a song there.
     */
    public static String playerFor(String named, String front, List<Snapshot> sessions) {
        if (named != null && !named.isEmpty()) return named;
        if (front != null && music(front)) return front;
        if (sessions == null) return "";
        for (Snapshot s : sessions) if (s != null && s.moving() && music(s.pkg())) return s.pkg();
        for (Snapshot s : sessions) if (s != null && PAUSED.equals(s.state()) && s.titled() && music(s.pkg())) return s.pkg();
        return "";
    }
    private static boolean music(String pkg) { return isPlayer(pkg) && !PlayRequest.YOUTUBE.equals(pkg); }
    /** The player's own first word for a package ("유튜브뮤직" for YouTube Music), the package itself when it is no player known. */
    public static String label(String pkg) {
        for (String[] p : PLAYERS) if (p[0].equals(pkg)) return p[1];
        return pkg == null ? "" : pkg;
    }
    public static String player(String said) {
        String named = key(said);
        if (named.isEmpty()) return "";
        for (String[] p : PLAYERS) for (int i = 1; i < p.length; i++) if (named.equals(p[i])) return p[0];
        for (String[] p : PLAYERS) for (int i = 1; i < p.length; i++) if (named.contains(p[i])) return p[0];
        return "";
    }

    /**
     * The session to tell about or to command, as an index into sessions (Android's order: the one that would get a media key
     * first), -1 for none. An app named (its package, or words for it, or its label) wins whatever it is doing; then the first
     * one playing; then the first paused one with a title; then any with a title (stopped). Sessions that say nothing are left.
     * A player named (named()) that has no session is -1: "정지된 유튜브 재생시켜줘" with YouTube's session gone started Melon
     * paused behind it, and the answer called that done.
     */
    public static int pick(List<Snapshot> sessions, String hint) {
        if (sessions == null || sessions.isEmpty()) return -1;
        String wanted = hint == null ? "" : hint.strip(), named = player(wanted), words = key(wanted);
        if (!wanted.isEmpty()) {
            for (int i = 0; i < sessions.size(); i++) if (sessions.get(i).pkg().equals(wanted) || sessions.get(i).pkg().equals(named)) return i;
            for (int i = 0; i < sessions.size(); i++) { String label = key(sessions.get(i).app()); if (!label.isEmpty() && !words.isEmpty() && (label.contains(words) || words.contains(label))) return i; }
            if (named(wanted)) return -1;
        }
        for (int i = 0; i < sessions.size(); i++) if (sessions.get(i).moving()) return i;
        for (int i = 0; i < sessions.size(); i++) if (PAUSED.equals(sessions.get(i).state()) && sessions.get(i).titled()) return i;
        for (int i = 0; i < sessions.size(); i++) if (sessions.get(i).titled() && !NONE.equals(sessions.get(i).state())) return i;
        return -1;
    }
    public static Snapshot picked(List<Snapshot> sessions, String hint) { int i = pick(sessions, hint); return i < 0 ? null : sessions.get(i); }
    /** Whether the hint names a player: one of PLAYERS by its words, or an app's package. */
    public static boolean named(String hint) { String h = hint == null ? "" : hint.strip(); return !player(h).isEmpty() || h.matches("[a-zA-Z][\\w]*(?:\\.[\\w]+)+"); }
    /**
     * The media tool's answer when the app the user named shows no playback: nothing was sent to another app, and the way
     * on is to open it (play_media) or play there.
     */
    public static JSONObject notFound(String command, String app) {
        String say = "‘" + app + "’에서 재생하던 게 보이지 않아요(그 앱이 재생 정보를 알려 주지 않아요). 다른 앱에는 ‘" + DeviceActions.mediaLabel(command) + "’ 신호를 보내지 않았어요.";
        return obj("ok", false, "tool", DeviceActions.MEDIA, "outcome", "not_found", "readback", DeviceActions.mediaLabel(command), "app", app, "say", say,
            "next", "To play something there, call play_media with that app and what to play.");
    }

    /** media_status's answer: what plays (or that nothing does), say for it, and up_next for "다음 곡 있어?". */
    public static JSONObject json(Snapshot s) {
        if (s == null) return obj("ok", true, "state", NONE, "say", "지금 폰에서 재생 중인 음악이나 영상이 없어요.", "up_next", upNext(null));
        JSONObject value = obj("ok", true, "app", s.app(), "title", s.title(), "artist", s.artist(), "state", s.state(),
            "can_next", s.canNext(), "can_previous", s.canPrevious(), "queue_shared", s.queueShared(), "say", say(s), "up_next", upNext(s));
        if (s.positionMs() >= 0) put(value, "position", clock(s.positionMs()));
        if (s.durationMs() > 0) put(value, "duration", clock(s.durationMs()));
        if (!s.nextTitle().isEmpty()) put(value, "next", s.nextTitle());
        return value;
    }
    /** "YouTube에서 한로로 ‘입춘’ 재생 중이에요 (1:12 / 3:40)." No particle after a title (it may end in anything). */
    public static String say(Snapshot s) {
        if (s == null) return "지금 폰에서 재생 중인 음악이나 영상이 없어요.";
        String time = s.positionMs() < 0 ? "" : " (" + clock(s.positionMs()) + (s.durationMs() > 0 ? " / " + clock(s.durationMs()) : "") + ")";
        if (!s.titled()) return s.app() + "에서 " + (s.moving() ? "무언가 재생 중이에요" : "재생하던 것이 멈춰 있어요") + time + ". 제목은 앱이 알려 주지 않아요.";
        String where = s.app() + "에서 " + what(s);
        return switch (s.state()) {
            case PLAYING -> where + " 재생 중이에요" + time + ".";
            case BUFFERING -> where + " 불러오는 중이에요" + time + ".";
            case PAUSED -> where + " 일시정지 상태예요" + time + ".";
            default -> where + " 멈춤 상태예요" + time + ".";
        };
    }
    /**
     * The honest answer to "그 다음 있나": the next title when the app shares its queue; otherwise only whether it takes 다음
     * (YouTube shares no queue), or that it takes neither. Never a guessed title.
     */
    public static String upNext(Snapshot s) {
        if (s == null) return "지금 재생 중인 게 없어서 다음 곡도 알 수 없어요.";
        if (s.queueShared() && !s.nextTitle().isEmpty()) return "재생 목록에서 다음은 ‘" + s.nextTitle() + "’ 차례예요.";
        if (s.queueShared()) return "재생 목록에서 지금 곡이 마지막이에요." + (s.canNext() ? " 다음으로 넘기면 앱이 고른 곡이 나올 수 있어요." : "");
        if (s.canNext()) return "다음으로 넘길 수는 있어요. 다만 " + s.app() + " 앱이 다음 곡 제목은 알려 주지 않아요.";
        return s.app() + " 앱이 다음 곡을 알려 주지 않고, 지금은 다음으로 넘기기도 받지 않아요. 이 곡이 마지막일 수 있어요.";
    }

    /** Whether the state asked for is already there, so the command changes nothing (재생 while it plays). */
    public static boolean already(String command, Snapshot before) {
        if (before == null) return false;
        return "play".equals(command) && before.moving() || "pause".equals(command) && !before.moving();
    }
    /**
     * Whether a command took effect, comparing the session before and after: 다음·이전 when the title changed (or the same track
     * started over), 재생 when it plays (or is loading to), 일시정지 when it does not. A session gone after 일시정지 counts.
     * As the final answer (the wait is over), a track that started over counts; see done(…, settled) while still watching.
     */
    public static boolean done(String command, Snapshot before, Snapshot after) { return done(command, before, after, true); }
    /**
     * done while the command is still watched. settled: the app said its item since the command (a metadata callback), or
     * the wait is over. Until then the same title back at its start is not 다음·이전 yet: many players (ExoPlayer/Media3
     * among them) say the position went to 0 before they say the next item, so the first callback after 다음 holds the old
     * title at 0, and the answer named the song that had just ended ("다음 곡으로 넘겼어요: 한로로 ‘입춘’").
     */
    public static boolean done(String command, Snapshot before, Snapshot after, boolean settled) {
        if (after == null) return "pause".equals(command);
        return switch (command == null ? "" : command) {
            case "play" -> after.moving();
            case "pause" -> !after.moving();
            case "next", "previous" -> before != null && after.pkg().equals(before.pkg())
                && (after.titled() && !after.title().equals(before.title()) || settled && restarted(before, after));
            default -> false;
        };
    }
    private static boolean restarted(Snapshot before, Snapshot after) {
        return after.positionMs() >= 0 && after.positionMs() < RESTART_MS && before.positionMs() > after.positionMs() + RESTART_MS;
    }
    /**
     * The media tool's answer after a command. route: "session" (sent to that app's own session, before and after are its
     * snapshots) or "key" (a media key, as a headset sends it, when no app says what it plays; nothing can be checked then).
     * access: 알림 접근 is allowed (without it nothing is known). The outcome is changed, already, unchanged or sent, and the
     * say sentence names what plays now; an unchanged one never says it worked.
     */
    public static JSONObject result(String command, Snapshot before, Snapshot after, String route, boolean access) {
        String label = DeviceActions.mediaLabel(command);
        if (!"session".equals(route)) {
            String say = "‘" + label + "’ 신호를 보냈어요. " + (access ? "재생 정보를 알려 주는 앱이 없어서 어느 앱이 받았는지, 무엇이 나오는지는 확인하지 못했어요."
                : Brand.NAME + "에 ‘알림 접근’을 허용하면 어느 앱이 받았는지, 지금 무엇이 나오는지 확인해 드릴 수 있어요.");
            JSONObject sent = obj("ok", true, "tool", DeviceActions.MEDIA, "outcome", "sent", "readback", label, "route", route == null ? "key" : route, "say", say);
            if (!access) put(sent, "notification_access", false);
            return sent;
        }
        String outcome = already(command, before) ? "already" : done(command, before, after) ? "changed" : "unchanged";
        Snapshot now = after != null ? after : before;
        String say = switch (outcome) {
            case "already" -> ("play".equals(command) ? "이미 재생 중이에요: " : "이미 멈춰 있어요: ") + named(before) + ".";
            case "changed" -> switch (command) {
                case "next" -> "다음 곡으로 넘겼어요: " + named(after) + ".";
                case "previous" -> (after.title().equals(before.title()) ? "처음부터 다시 틀었어요: " : "이전 곡으로 돌렸어요: ") + named(after) + ".";
                case "play" -> "재생했어요: " + named(after) + ".";
                default -> after == null ? "일시정지했어요." : "일시정지했어요: " + named(after) + ".";
            };
            default -> after == null ? "‘" + label + "’ 신호를 보냈지만 재생하던 " + before.app() + " 앱의 재생 정보가 사라졌어요."
                : switch (command) {
                    case "next", "previous" -> "‘" + label + "’ 신호를 보냈지만 곡이 그대로예요: " + named(after) + ", " + stateWord(after) + "."
                        + ("next".equals(command) && !before.canNext() ? " " + before.app() + " 앱이 지금은 다음으로 넘기기를 받지 않아요."
                            : "previous".equals(command) && !before.canPrevious() ? " " + before.app() + " 앱이 지금은 이전 곡으로 돌리기를 받지 않아요." : "");
                    case "play" -> "재생 신호를 보냈지만 아직 멈춰 있어요: " + named(after) + ".";
                    default -> "일시정지 신호를 보냈지만 계속 나오고 있어요: " + named(after) + ".";
                };
        };
        JSONObject value = obj("ok", !"unchanged".equals(outcome), "tool", DeviceActions.MEDIA, "outcome", outcome, "readback", label, "route", route, "say", say);
        if (now != null) { put(value, "app", now.app()); put(value, "title", now.title()); put(value, "state", now.state()); }
        else put(value, "state", NONE);
        return value;
    }

    /**
     * media_status without 알림 접근: Android shows another app's sessions only to an app the user allowed to read
     * notifications. notified: a tap-to-open notification for that setting is up.
     */
    public static JSONObject accessOff(boolean notified) {
        return obj("ok", false, "error_code", "notification_access", "say", "지금 나오는 곡을 알려면 " + Brand.NAME + "에 ‘알림 접근’을 허용해야 해요. "
            + (notified ? "알림을 누르면 허용 화면이 열려요." : "설정의 알림 접근(기기 및 앱 알림)에서 " + Brand.EUL + " 켜 주세요."));
    }

    /**
     * The silent context line for the voice (a note, no reply): what plays when the call starts, and again when it changed
     * otherwise than by the media tool, whose own answer said it (the user pressed 다음 on the player, the track ended, a phone
     * task started one). Who changed it is not known, so it is not said. Titles go to the model, never to the phone log.
     */
    public static String line(Snapshot s, boolean changed) {
        String head = "[지금 재생 · 앱이 알려 주는 상황이에요, 대답하지 마세요] ";
        if (s == null) return head + (changed ? "재생이 끝났어요(재생하던 앱이 닫혔어요)." : "재생 중인 음악이나 영상이 없어요.");
        return head + s.app() + " · " + (s.titled() ? what(s) : "제목 없음") + " · " + stateWord(s)
            + (changed ? " · 방금 바뀌었어요" : "");
    }
    /**
     * Whether a media or play answer already told what plays now (its app, title and playing or not), so a change the watch
     * reports soon after it is that answer's, and no note follows. Anything else is told as a change: the drive's "다음 곡"
     * on weak data answered "곡이 그대로예요" at the wait's end, the next title came half a second later, and the note that
     * would have said so was dropped as the command's own, so the user asked again and skipped the song they wanted; a 재생
     * answered at BUFFERING that paused again a moment later was never told either. answer null: nothing was told.
     */
    public static boolean told(JSONObject answer, Snapshot now) {
        if (answer == null) return false;
        // Gone: what it said when nothing plays, or a pause that took effect (its session went with it).
        if (now == null) return NONE.equals(answer.optString("state")) || answer.optBoolean("ok") && DeviceActions.mediaLabel("pause").equals(answer.optString("readback"));
        if (!now.app().equals(answer.optString("app")) || !now.title().equals(answer.optString("title"))) return false;
        String state = answer.optString("state");
        boolean moving = state.isEmpty() ? answer.optBoolean("playing") : PLAYING.equals(state) || BUFFERING.equals(state);
        return moving == now.moving();
    }
    /** Two snapshots tell the same thing (app, title, playing or not): a position that moves on makes no note. */
    public static boolean same(Snapshot a, Snapshot b) {
        if (a == null || b == null) return a == b;
        return a.pkg().equals(b.pkg()) && a.title().equals(b.title()) && a.moving() == b.moving();
    }

    /** The tool for the voice assistant (Live's form): no arguments, the result says it. */
    public static JSONObject declaration() {
        return obj("name", FUNCTION, "description", "What music or video plays on the phone now, read from the player itself (it is usually behind another app such as the map): "
            + "app, title, artist, playing or paused, position and length, and up_next (the next title when the app shares its queue, otherwise whether it can skip to the next). "
            + "For 지금 뭐 나와, 아직 나오고 있어, 다음 곡 있어, or after the user changed the song themselves. Never phone_screen for this. Say its say sentence, or up_next for what comes next.");
    }

    /** "한로로 ‘입춘’", or the title alone when the artist is in it already (YouTube titles often hold the channel's name). */
    /**
     * What plays now, for 퍼레 to talk about it (준: "음악틀어주면 그 노래에 대해 이야기 나눌 수도 있고"): the title and artist the
     * player itself says, never guessed, and how to talk of it (only what is surely known of the song or the singer, nothing
     * made up, not brought up at length unasked). "" when nothing titled is playing.
     */
    public static String talkLine(Snapshot s) {
        if (s == null || !s.titled() || !s.moving()) return "";
        String time = s.positionMs() < 0 ? "" : ", " + clock(s.positionMs()) + (s.durationMs() > 0 ? " / " + clock(s.durationMs()) : "");
        return "지금 폰에서 나오는 것: " + what(s) + " (" + s.app() + time + "). 사용자가 '이 노래'·'지금 노래'·가수·가사 이야기를 하면 이 곡이야."
            + " 이 곡이나 가수에 대해 확실히 아는 것만 말하고, 모르는 건(발매일·가사 뜻·뒷이야기) 지어내지 말고 모른다고 해. 묻지 않으면 먼저 길게 꺼내지 말고, 노래 이야기가 나오면 같이 즐겁게 나눠.\n";
    }
    private static String what(Snapshot s) {
        if (!s.titled()) return "제목 없는 항목";
        boolean inTitle = !s.artist().isEmpty() && s.title().toLowerCase(Locale.ROOT).contains(s.artist().toLowerCase(Locale.ROOT));
        return (s.artist().isEmpty() || inTitle ? "" : s.artist() + " ") + "‘" + s.title() + "’";
    }
    private static String named(Snapshot s) { return s == null ? "" : what(s) + " (" + s.app() + ")"; }
    private static String stateWord(Snapshot s) {
        return switch (s.state()) { case PLAYING -> "재생 중"; case BUFFERING -> "불러오는 중"; case PAUSED -> "일시정지"; default -> "멈춤"; };
    }
    private static String clean(String text) { return text == null ? "" : text.replaceAll("\\p{Cntrl}", " ").replaceAll("\\s+", " ").strip(); }
    /** Lower case without spaces or punctuation, as words for an app are matched. */
    static String key(String text) { return text == null ? "" : text.toLowerCase(Locale.ROOT).replaceAll("[\\s\\p{Punct}·]", ""); }
}
