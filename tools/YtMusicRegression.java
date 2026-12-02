package dev.jun.gyeot.core;

import java.util.ArrayList;
import java.util.List;
import org.json.JSONObject;

/**
 * The LP page showing and driving 준's YouTube Music (준: "우측페이지 lp 카세트를 유튜브 뮤직과 연동시켜줘", "나의 구독중인 유튜브
 * 뮤직을"; core/YtMusic, core/LpPlayback): what YouTube Music's session says becomes the page's state (the track and its place
 * moved on by the session's speed between its words, playing only when it really plays, the keys it takes, its queue only
 * when the playing item is in it), the one line and the one tap when it cannot show anything, the commands the page may send,
 * the VOLUME knob as the media volume, the VU meters from the Visualizer (silence read while it plays is no level), the ways
 * to start his music, the source kept, and the page's own sound silent while it shows YouTube Music: no second notification,
 * no audio focus taken from the app it shows. Run by tools/build.py; it does not compile on the code before it.
 */
final class YtMusicRegression {
    private static int checked;
    private static void check(boolean condition, String why) { if (!condition) throw new AssertionError(why); checked++; }
    private static void same(Object want, Object got, String why) { check(java.util.Objects.equals(want, got), why + ": want <" + want + "> got <" + got + ">"); }

    static final int PLAYING = 3, PAUSED = 2, BUFFERING = 6, STOPPED = 1;
    static final long ALL = YtMusic.PLAY | YtMusic.PAUSE | YtMusic.STOP | YtMusic.NEXT | YtMusic.PREVIOUS | YtMusic.SEEK | YtMusic.QUEUE_ITEM | YtMusic.PLAY_PAUSE;
    static List<YtMusic.Item> q3() { return List.of(new YtMusic.Item(11, "좋은 날", "아이유"), new YtMusic.Item(12, "밤편지", "아이유"), new YtMusic.Item(13, "Love wins all", "아이유")); }
    static YtMusic.Session session(int state, long pos, long at, float speed, long actions, long active, List<YtMusic.Item> queue) {
        return new YtMusic.Session(true, true, true, state, pos, at, speed, actions, 233_000, "밤편지", "아이유", "Palette", "vid-123", "a1", active, queue, "좋아요 표시한 음악");
    }

    public static void main(String[] args) {
        source();
        state();
        position();
        queue();
        need();
        commands();
        volumeAndLevels();
        starts();
        silentPage();
        rowsPlay();
        tone();
        texture();
        library();
        review();
        System.out.println("YtMusicRegression: " + checked + " checks passed");
    }

    static void source() {
        same("ytm", YtMusic.source("ytm"), "YouTube Music when the page says so");
        same("page", YtMusic.source(""), "the page's own music otherwise");
        same("page", YtMusic.source(null), "nothing kept: the page's own");
        same("page", YtMusic.source("YouTube"), "only the exact word");
        same("ytm", YtMusic.source(" ytm "), "spaces do not matter");
    }

    static void state() {
        JSONObject p = YtMusic.page(session(PLAYING, 60_000, 1_000, 1f, ALL, 12, q3()), 3_000);
        same(true, p.optBoolean("playing"), "playing when the session plays");
        same("밤편지", p.optString("title"), "its title"); same("아이유", p.optString("artist"), "its artist");
        same(233.0, p.optDouble("dur"), "its length in seconds");
        same(62.0, p.optDouble("pos"), "its place moved on by the 2 s since the session said it");
        same(1.0, p.optDouble("rate"), "moving at its speed");
        same("a1", p.optString("art"), "its picture's key");
        same(true, p.getJSONObject("can").optBoolean("next"), "the keys it takes");
        same(true, p.getJSONObject("can").optBoolean("queue"), "its queue can be picked from");
        same("", p.optString("line"), "nothing to say while it plays");
        same(false, p.optString("id").isEmpty(), "a key the page knows the track by");
        // paused: not playing, its place where it said, nothing moving
        JSONObject paused = YtMusic.page(session(PAUSED, 60_000, 1_000, 1f, ALL, 12, q3()), 9_000);
        same(false, paused.optBoolean("playing"), "paused is not playing");
        same(60.0, paused.optDouble("pos"), "paused stays where it was");
        same(0.0, paused.optDouble("rate"), "nothing moves while paused");
        // buffering (a skip on its way): the record turns, the place waits for the new track's first word
        JSONObject buf = YtMusic.page(session(BUFFERING, 0, 1_000, 1f, ALL, 13, q3()), 5_000);
        same(true, buf.optBoolean("playing"), "buffering is sound on its way");
        same(0.0, buf.optDouble("pos"), "a buffering place does not run ahead");
        // the same song is the same key; another one another
        String a = YtMusic.trackKey(session(PLAYING, 0, 0, 1f, ALL, 12, q3()));
        YtMusic.Session other = new YtMusic.Session(true, true, true, PLAYING, 0, 0, 1f, ALL, 200_000, "좋은 날", "아이유", "", "vid-9", "", 11, q3(), "");
        same(a, YtMusic.trackKey(session(PAUSED, 90_000, 0, 1f, 0, 12, null)), "one song, one key whatever it does");
        check(!a.equals(YtMusic.trackKey(other)), "another song, another key");
        // what it cannot do is not offered
        JSONObject bare = YtMusic.page(session(PLAYING, 0, 0, 1f, YtMusic.PLAY_PAUSE, 12, null), 0);
        same(false, bare.getJSONObject("can").optBoolean("next"), "no next where the session takes none");
        same(true, bare.getJSONObject("can").optBoolean("pause"), "play·pause covers pause");
        same(false, bare.getJSONObject("can").optBoolean("queue"), "no queue to pick from");
    }

    static void position() {
        YtMusic.Session s = session(PLAYING, 10_000, 1_000, 2f, ALL, 12, null);
        same(18_000L, YtMusic.position(s, 5_000), "at its speed (2× for 4 s)");
        same(233_000L, YtMusic.position(s, 1_000_000), "never past its end");
        same(-1L, YtMusic.position(session(PLAYING, -1, 0, 1f, ALL, 12, null), 5_000), "unknown stays unknown");
        same(-1L, YtMusic.position(YtMusic.Session.NONE, 5_000), "no session, no place");
        same(10_000L, YtMusic.position(session(PAUSED, 10_000, 1_000, 1f, ALL, 12, null), 99_000), "paused does not move");
    }

    static void queue() {
        YtMusic.Queue q = YtMusic.queue(q3(), 12);
        same(1, q.at(), "the playing item's place"); check(q.shared(), "shared when the playing item is in it");
        same(List.of(11L, 12L, 13L), YtMusic.ids(q), "every item, in order");
        same(-1, YtMusic.queue(q3(), 99).at(), "the playing item not in it: not shared");
        same(-1, YtMusic.queue(q3(), -1).at(), "no active item: not shared");
        same(-1, YtMusic.queue(null, 12).at(), "no queue: not shared");
        JSONObject none = YtMusic.page(session(PLAYING, 0, 0, 1f, ALL, 12, null), 0);
        same(0, none.getJSONArray("queue").length(), "no queue: the page shows the track alone (and says so)");
        same(false, none.optBoolean("shared"), "and knows it is not shared");
        List<YtMusic.Item> many = new ArrayList<>();
        for (int i = 0; i < 300; i++) many.add(new YtMusic.Item(i, "곡 " + i, ""));
        same(300, YtMusic.page(session(PLAYING, 0, 0, 1f, ALL, 250, many), 0).getJSONArray("queue").length(), "no limit on the queue (the page draws 40 at a time)");
        same(250, YtMusic.page(session(PLAYING, 0, 0, 1f, ALL, 250, many), 0).optInt("at"), "its place deep in it");
    }

    static void need() {
        YtMusic.Session noApp = new YtMusic.Session(false, true, false, 0, -1, 0, 1, 0, -1, "", "", "", "", "", -1, null, "");
        same("store", YtMusic.need(noApp).fix(), "no app: the Play Store");
        YtMusic.Session noAccess = new YtMusic.Session(true, false, false, 0, -1, 0, 1, 0, -1, "", "", "", "", "", -1, null, "");
        same("notices", YtMusic.need(noAccess).fix(), "no 알림 접근: its settings, one tap");
        check(YtMusic.need(noAccess).line().contains("알림 접근"), "and says so");
        same("menu", YtMusic.need(YtMusic.Session.NONE).fix(), "nothing there: what to play");
        same("", YtMusic.need(session(PAUSED, 1, 1, 1, ALL, 12, null)).line(), "paused with a track: nothing to say");
        same("notices", YtMusic.page(noAccess, 0).optString("fix"), "the page gets the fix");
    }

    static void commands() {
        for (String c : new String[] {"play", "pause", "toggle", "stop", "next", "previous", "seek", "queue"}) same(c, YtMusic.command(c), "a key it takes");
        same("previous", YtMusic.command("prev"), "prev is previous");
        same("", YtMusic.command("rm"), "anything else is nothing");
        same("", YtMusic.command(null), "nothing is nothing");
        same(90_000L, YtMusic.millis("90000"), "a seek's place");
        same(-1L, YtMusic.millis("-5"), "never below zero");
        same(-1L, YtMusic.millis("x"), "not a number");
        same("pause", YtMusic.resolve("toggle", session(PLAYING, 0, 0, 1, ALL, 12, null)), "toggle while it plays pauses");
        same("play", YtMusic.resolve("toggle", session(PAUSED, 0, 0, 1, ALL, 12, null)), "toggle while paused plays");
        // ■ is a tape's stop: a pause, even where the session could stop (YouTube Music's stop ends its session, and ▶ could not resume)
        same("pause", YtMusic.stopAs(session(PLAYING, 0, 0, 1, ALL, 12, null)), "■ pauses even where it could stop (the session kept for ▶)");
        same("pause", YtMusic.stopAs(session(PLAYING, 0, 0, 1, YtMusic.PLAY_PAUSE, 12, null)), "■ pauses where it cannot stop");
        // no session: ▶ goes to the app itself as a play key (it resumes what it had); nothing else, and not where it is unknown
        YtMusic.Session gone = new YtMusic.Session(true, true, false, 0, -1, 0, 1, 0, -1, "", "", "", "", "", -1, null, "");
        check(YtMusic.resumes(gone, "play"), "no session: ▶ is a play key to YouTube Music");
        check(YtMusic.resumes(gone, "toggle"), "and toggle");
        check(!YtMusic.resumes(gone, "next"), "no other key to an app with no session");
        check(!YtMusic.resumes(new YtMusic.Session(true, false, false, 0, -1, 0, 1, 0, -1, "", "", "", "", "", -1, null, ""), "play"), "without 알림 접근 a session is not known gone");
        check(!YtMusic.resumes(new YtMusic.Session(false, true, false, 0, -1, 0, 1, 0, -1, "", "", "", "", "", -1, null, ""), "play"), "no app: nothing");
        check(!YtMusic.resumes(session(PAUSED, 0, 0, 1, ALL, 12, null), "play"), "a session takes its own play");
        // a start sent through the session took: another track, or playing where it was paused; the same paused track did not
        YtMusic.Session paused = session(PAUSED, 1, 1, 1, ALL, 12, null), playing = session(PLAYING, 1, 1, 1, ALL, 12, null);
        String before = YtMusic.trackKey(paused);
        check(!YtMusic.started(paused, before, false), "ignored: the same track, still paused");
        check(YtMusic.started(playing, before, false), "it plays now");
        check(!YtMusic.started(playing, before, true), "ignored while it played: the same track playing on");
        YtMusic.Session other = new YtMusic.Session(true, true, true, PLAYING, 0, 0, 1, ALL, 200_000, "좋은 날", "아이유", "", "vid-9", "", -1, null, "");
        check(YtMusic.started(other, before, true), "another track: it took");
        check(!YtMusic.started(gone, before, false), "no session: nothing took");
    }

    static void volumeAndLevels() {
        same(8, YtMusic.volumeIndex(0.5, 15), "the knob's half is the media volume's half (rounded)");
        same(15, YtMusic.volumeIndex(1.4, 15), "never past the top");
        same(0, YtMusic.volumeIndex(-1, 15), "never below the bottom");
        same(0.6, YtMusic.volumeOf(9, 15), "and back");
        same(-96.0, YtMusic.levelDb(-9600), "silence");
        same(-18.5, YtMusic.levelDb(-1850), "millibels to dB");
        List<Double> quiet = new ArrayList<>(); for (int i = 0; i < 60; i++) quiet.add(-96.0);
        check(YtMusic.silentWhilePlaying(quiet, 60), "silence read for 3 s while it plays: no level (the phone keeps the sound from capture)");
        quiet.set(30, -20.0);
        check(!YtMusic.silentWhilePlaying(quiet, 60), "one real level: it reads levels");
        check(!YtMusic.silentWhilePlaying(quiet.subList(0, 10), 60), "too soon to say");
    }

    static void starts() {
        same("https://music.youtube.com/watch?list=LM", YtMusic.start("liked").uri(), "좋아요 표시한 음악: his liked songs, in his app");
        same("https://music.youtube.com/watch?list=RTM", YtMusic.start("supermix").uri(), "내 슈퍼믹스");
        check(!YtMusic.start("library").plays(), "보관함 opens, it does not play");
        same(null, YtMusic.start("../x"), "nothing else");
        for (YtMusic.Start s : YtMusic.STARTS) check(s.uri().startsWith("https://music.youtube.com/"), "only YouTube Music's own addresses: " + s.uri());
        JSONObject refused = YtMusic.menu("refused", "유튜브 뮤직이 이 앱에는 둘러보기를 열어 주지 않아요", null);
        same(3, refused.getJSONArray("links").length(), "refused: the ways that work without it");
        same("refused", refused.optString("browse"), "and says it was refused");
        JSONObject ok = YtMusic.menu("ok", "", List.of(new YtMusic.Node("root/liked", "좋아요", "", true, false), new YtMusic.Node("mix:1", "My Supermix", "Mix", false, true),
            new YtMusic.Node("", "빈 것", "", true, false), new YtMusic.Node("x", "nothing to do", "", false, false)));
        same(2, ok.getJSONArray("items").length(), "the browse tree's items it can open or play");
        same("browse", ok.getJSONArray("items").getJSONObject(0).optString("kind"), "a folder opens");
        same("play", ok.getJSONArray("items").getJSONObject(1).optString("kind"), "an item plays");
        same("none", YtMusic.menu(null, null, null).optString("browse"), "no browse service said plainly");
    }

    static void silentPage() {
        LpPlayback.State ytm = new LpPlayback.State(true, "밤편지", "아이유", "YouTube Music", false, 1000, "tape", "ytm");
        check(ytm.ytm(), "the page shows YouTube Music");
        check(!ytm.playing(), "the page itself plays nothing then");
        check(!LpPlayback.playing(ytm, 1500), "nothing of the page's plays (no notification, 퍼레 hears the app's own session)");
        check(!LpPlayback.serviceWanted(ytm, 1500, false), "no second media notification");
        same("page", new LpPlayback.State(true, "a", "", "Tidewater Hours", false, 1).source(), "a word from before: the page's own");
        check(new LpPlayback.State(true, "a", "", "Tidewater Hours", false, 1, "lp", "page").playing(), "the page's own music plays as before");
        same("page", new LpPlayback.State(true, "a", "", "", false, 1, "lp", "../ytm").source(), "only the exact word");
    }

    /**
     * A row of the queue tapped plays that item (준: "리스트 눌러도 재생이 안돼": skipToQueueItem alone, which YouTube Music took
     * without a word). The ways, in order, and when one has landed.
     */
    static void rowsPlay() {
        List<YtMusic.Item> q = new ArrayList<>();
        for (int i = 0; i < 14; i++) q.add(new YtMusic.Item(100 + i, "곡 " + i, "가수", i == 12 ? "" : "vid" + i));
        long every = ALL | YtMusic.FROM_MEDIA_ID | YtMusic.FROM_SEARCH;
        YtMusic.Pick p = YtMusic.pick(session(PLAYING, 0, 0, 1, every, 103, q), 112);
        check(p != null, "a row of its queue can be played");
        same(List.of("queue", "skip", "search"), p.ways(), "its queue item first, then a skip at a time, then (no media id) a search");
        same(3, p.from(), "from the playing item"); same(12, p.to(), "to the row");
        same(9, p.steps(), "nine songs on"); same("next", p.skip(), "forwards");
        YtMusic.Pick back = YtMusic.pick(session(PLAYING, 0, 0, 1, every, 109, q), 102);
        same("previous", back.skip(), "a row before the playing one: back"); same(7, back.steps(), "seven songs back");
        same(List.of("queue", "skip", "media", "search"), back.ways(), "its media id when it has one");
        YtMusic.Pick noQueueKey = YtMusic.pick(session(PLAYING, 0, 0, 1, YtMusic.NEXT | YtMusic.PREVIOUS | YtMusic.PLAY_PAUSE, 103, q), 105);
        same(List.of("skip"), noQueueKey.ways(), "a session that takes no queue item: skipping still gets there");
        YtMusic.Pick lost = YtMusic.pick(session(PLAYING, 0, 0, 1, every, 999, q), 105);
        same(-1, lost.from(), "the playing item not in the queue");
        same(List.of("queue", "media", "search"), lost.ways(), "no skipping from an unknown place");
        same(null, YtMusic.pick(session(PLAYING, 0, 0, 1, every, 103, q), 7), "an id not in its queue: nothing");
        same(null, YtMusic.pick(YtMusic.Session.NONE, 103), "no session: nothing");
        // landed: the active item is the row's, or its title and artist play (a renumbered queue, a start by search)
        YtMusic.Item t = q.get(12);
        YtMusic.Session there = new YtMusic.Session(true, true, true, PLAYING, 0, 0, 1, every, 1, "곡 12", "가수", "", "", "", 112, q, "");
        check(YtMusic.landed(there, t), "its item plays");
        YtMusic.Session sameTitle = new YtMusic.Session(true, true, true, PLAYING, 0, 0, 1, every, 1, "곡 12", "가수", "", "x", "", -1, null, "");
        check(YtMusic.landed(sameTitle, t), "its title and artist play (by search)");
        YtMusic.Session stillOld = new YtMusic.Session(true, true, true, PLAYING, 0, 0, 1, every, 1, "곡 3", "가수", "", "", "", 103, q, "");
        check(!YtMusic.landed(stillOld, t), "the same song playing on: not landed (what the old code called done)");
        YtMusic.Session idOnly = new YtMusic.Session(true, true, true, PLAYING, 0, 0, 1, every, 1, "곡 3", "가수", "", "", "", 112, q, "");
        check(!YtMusic.landed(idOnly, t), "its id said while another song's words play: not yet");
        same(9, YtMusic.at(new YtMusic.Session(true, true, true, PLAYING, 0, 0, 1, every, 1, "곡 9", "가수", "", "", "", 109, q, "")), "a skip step's place");
        same("곡 12 가수", YtMusic.searchWords(t), "the search: its title and artist");
        check(YtMusic.pickFailed(t).contains("곡 12"), "the one line when nothing played it");
    }

    /**
     * 준: "유튜브뮤직은 턴테이블 효과가 안돼". The tone on YouTube Music's own sound (core/VinylTone): never louder, the cassette's
     * narrower than the turntable's, BASS that is heard, and the session it goes on.
     */
    static void tone() {
        same("lp", VinylTone.mode("lp"), "the turntable's"); same("tape", VinylTone.mode(" TAPE "), "the cassette's"); same("off", VinylTone.mode("x"), "anything else: off");
        for (String m : new String[] {"lp", "tape"}) for (double bass : new double[] {0, 0.5, 1}) {
            double[] g = VinylTone.bands(m, bass, VinylTone.CUTOFFS);
            double top = -99; for (double x : g) top = Math.max(top, x);
            check(top <= 0, m + " bass " + bass + ": no band above 0 dB (it never gets louder): " + top);
            check(top > -0.05, m + " bass " + bass + ": the top band at 0 dB (no needless loss): " + top);
            short[] eq = VinylTone.levels(m, bass, new int[] {60_000, 230_000, 910_000, 3_600_000, 14_000_000}, (short) -1500, (short) 1500);
            for (short l : eq) check(l <= 0 && l >= -1500, m + ": an equalizer level at or under 0 and in range: " + l);
        }
        double[] lp = VinylTone.bands("lp", 0.5, VinylTone.CUTOFFS), tape = VinylTone.bands("tape", 0.5, VinylTone.CUTOFFS);
        int c25 = 0, c63 = 2, c250 = 5, c2k = 9, c3k = 10, c10k = 13, c15k = 15;
        check(lp[c25] < -8, "the turntable cuts the rumble under 35 Hz: " + lp[c25]);
        check(lp[c250] == 0, "its warm low-mids on top: " + lp[c250]);
        check(lp[c3k] < lp[c250] - 1.5 && lp[c3k] < lp[c10k] + 0.5, "a slight presence dip around 3 kHz: " + lp[c3k] + " vs " + lp[c10k]);
        check(lp[c3k] > -4, "slight, not a broken record: " + lp[c3k]);
        check(lp[c15k] < -4, "the top rolled off above about 11 kHz: " + lp[c15k]);
        check(tape[c10k] < lp[c10k] - 1.5, "the cassette narrower at the top (from about 9 kHz): " + tape[c10k] + " vs " + lp[c10k]);
        check(tape[3] == 0 || tape[3] > tape[c2k] + 1, "the cassette's head bump at 100 Hz: " + tape[3]);
        double[] up = VinylTone.bands("tape", 1, VinylTone.CUTOFFS), down = VinylTone.bands("tape", 0, VinylTone.CUTOFFS);
        check(up[c63] - up[c2k] > tape[c63] - tape[c2k] + 3, "BASS up: the bottom over the rest by more (the rest down, nothing up)");
        check(down[c63] - down[c2k] < tape[c63] - tape[c2k] - 3, "BASS down: the bottom under");
        check(java.util.Arrays.equals(VinylTone.bands("lp", 0, VinylTone.CUTOFFS), VinylTone.bands("lp", 1, VinylTone.CUTOFFS)), "the turntable has no BASS knob");
        // the session: its own when known; the output mix only while chosen, in use and playing; never once refused
        VinylTone.Want on = new VinylTone.Want("lp", 0.5, true, true, true), paused = new VinylTone.Want("lp", 0.5, true, true, false);
        same(4242, VinylTone.target(on, 4242, false), "YouTube Music's own session when its broadcast said it");
        same(4242, VinylTone.target(paused, 4242, false), "kept while it is paused");
        same(0, VinylTone.target(on, -1, false), "no session known: the output mix while it plays");
        same(-1, VinylTone.target(paused, -1, false), "and not a moment longer (it colours every app)");
        same(-1, VinylTone.target(on, -1, true), "the phone refused the mix: nothing");
        same(-1, VinylTone.target(new VinylTone.Want("lp", 0.5, false, true, true), 4242, false), "back to 레코드: let go");
        same(-1, VinylTone.target(new VinylTone.Want("lp", 0.5, true, false, true), 4242, false), "the page out of use (30 s): let go");
        same(-1, VinylTone.target(new VinylTone.Want("off", 0.5, true, true, true), 4242, false), "효과 off: let go");
        // the broadcast: YouTube Music's own, a real session
        same("open", VinylTone.heard(VinylTone.OPEN, YtMusic.PACKAGE, 77), "its session opened");
        same("close", VinylTone.heard(VinylTone.CLOSE, YtMusic.PACKAGE, 77), "and closed");
        same("", VinylTone.heard(VinylTone.OPEN, "com.spotify.music", 77), "another app's session is not YouTube Music's");
        same("", VinylTone.heard(VinylTone.OPEN, null, 77), "no package named: not taken as YouTube Music's");
        same("", VinylTone.heard(VinylTone.OPEN, YtMusic.PACKAGE, 0), "session 0 is no app's own");
        same("", VinylTone.line(VinylTone.SESSION), "on its own session: nothing to say");
        check(VinylTone.line(VinylTone.MIX).contains("길안내") && VinylTone.line(VinylTone.MIX).length() <= 16, "the mix: a few words, that it reaches directions too");
        check(VinylTone.line(VinylTone.REFUSED).contains("판 소리만") && VinylTone.line(VinylTone.REFUSED).length() <= 16, "refused: a few words");
        check(VinylTone.line(VinylTone.LOST).contains("이퀄라이저") && VinylTone.line(VinylTone.LOST).length() <= 20, "another equalizer holding it: a few words");
        check(!VinylTone.line(VinylTone.MIX).contains("번호"), "준: \"소리번호 … 메세지가 어색하고 너무 길어\": no session number talk");
    }

    /** The page's texture is set against YouTube Music's own level (the Visualizer's), within a safe range. */
    static void texture() {
        same(VinylTone.MUSIC_DB, VinylTone.musicDb(null, 0), "nothing read: a −14 LUFS song's level");
        same(VinylTone.MUSIC_DB, VinylTone.musicDb(List.of(-96.0, -96.0, -96.0, -96.0, -96.0, -96.0), 0), "silence read (kept from capture): the same");
        same(-20.0, VinylTone.musicDb(List.of(-21.0, -20.0, -19.0, -20.0, -96.0, -20.5, -19.5), 0), "the median of what it read");
        same(-20.0, VinylTone.musicDb(List.of(-31.0, -30.0, -29.0, -30.0, -30.5, -29.5), -10), "the phone's volume taken back out");
        same(VinylTone.MUSIC_HIGH, VinylTone.musicDb(List.of(-3.0, -2.0, -3.0, -2.5, -2.0), 0), "never set against a louder level (the texture stays tasteful)");
        same(VinylTone.MUSIC_LOW, VinylTone.musicDb(List.of(-70.0, -70.0, -70.0, -70.0, -70.0), 0), "nor lost under a very quiet one");
    }

    /** 찾기 and 보관함 (준: "유튜브 뮤직 가져오는게 어렵고"): a found song plays by its own address; a refused library says what is missing. */
    static void library() {
        same("https://music.youtube.com/watch?v=dQw4w9WgXcQ", YtMusic.videoUri("dQw4w9WgXcQ"), "a found song's address in YouTube Music");
        same("", YtMusic.videoUri("../../x"), "nothing else");
        same("", YtMusic.videoUri("abc"), "only YouTube's 11-letter ids");
        JSONObject f = YtMusic.found(List.of(new String[] {"dQw4w9WgXcQ", "밤편지", "아이유"}, new String[] {"bad", "x", ""}, new String[] {"AAAAAAAAAAA", "", ""}), "");
        same(1, f.getJSONArray("items").length(), "only songs with a real id and a title");
        same("v:dQw4w9WgXcQ", f.getJSONArray("items").getJSONObject(0).optString("key"), "played by its key");
        JSONObject refused = YtMusic.menu("refused", "유튜브 뮤직이 이 앱에는 둘러보기를 열어 주지 않아요", null);
        check(refused.optString("line").contains("보관함의 재생목록"), "refused: what is missing and the one tap that opens it: " + refused.optString("line"));
        same("", YtMusic.menu("ok", "", List.of()).optString("line"), "answered: nothing to say");
    }

    /**
     * The review of the list rows and the tone: a row reached by its queue whose song's words lag is reached (waited out, not a
     * miss), a renumbered queue is not; the page's asks taken in its own order (an ask that arrives after a later one dropped).
     */
    static void review() {
        List<YtMusic.Item> q = new ArrayList<>();
        for (int i = 0; i < 6; i++) q.add(new YtMusic.Item(100 + i, "곡 " + i, "가수", "vid" + i));
        YtMusic.Item t = q.get(4);
        long every = ALL | YtMusic.FROM_MEDIA_ID | YtMusic.FROM_SEARCH;
        YtMusic.Session lagging = new YtMusic.Session(true, true, true, PLAYING, 0, 0, 1, every, 1, "곡 3", "가수", "", "", "", 104, q, "");
        check(YtMusic.reached(lagging, t), "its queue says the row (the old song's words still there): reached, waited out");
        check(!YtMusic.landed(lagging, t), "not landed by its words yet");
        List<YtMusic.Item> renumbered = new ArrayList<>(q);
        renumbered.set(4, new YtMusic.Item(104, "다른 곡", "가수", "x"));
        check(!YtMusic.reached(new YtMusic.Session(true, true, true, PLAYING, 0, 0, 1, every, 1, "곡 3", "가수", "", "", "", 104, renumbered, ""), t),
            "a renumbered queue whose id 104 is another song: not reached");
        check(!YtMusic.reached(new YtMusic.Session(true, true, true, PLAYING, 0, 0, 1, every, 1, "곡 3", "가수", "", "", "", 103, q, ""), t), "another item active: not reached");
        check(!YtMusic.reached(YtMusic.Session.NONE, t), "no session: not reached");
        // the page's asks: one numbered below the last taken is dropped; none numbered, or a clock set far back, taken
        check(VinylTone.stale(1_700_000_000_100L, 1_700_000_000_200L), "an ask sent before 레코드 was chosen, taken after it: dropped");
        check(!VinylTone.stale(1_700_000_000_300L, 1_700_000_000_200L), "a later ask: taken");
        check(!VinylTone.stale(0, 1_700_000_000_200L), "an ask with no number (an older page): taken");
        check(!VinylTone.stale(1_700_000_000_200L - 3_600_000, 1_700_000_000_200L), "the phone's clock set back an hour: taken (a new start)");
    }
}
