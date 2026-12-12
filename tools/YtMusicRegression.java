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
        artist();
        window0430();
        offWhy();
        System.out.println("YtMusicRegression: " + checked + " checks passed");
    }

    /** 준 (2026-12-09): "19 59에 뜬금 유튜브뮤직은 머야" over "LP · 유튜브 뮤직 음색 놓음 · 끔": the log now says why, in words. */
    static void offWhy() {
        same("효과를 끔", VinylTone.offWhy(new VinylTone.Want("off", 0.5, true, true, true), false), "the 효과 chip off");
        same("레코드를 고름", VinylTone.offWhy(new VinylTone.Want("lp", 0.5, false, true, true), false), "레코드 chosen");
        same("LP 페이지를 30초 넘게 안 봄", VinylTone.offWhy(new VinylTone.Want("lp", 0.5, true, false, true), false), "the page not asking (hidden)");
        same("유튜브 뮤직이 멈춤", VinylTone.offWhy(new VinylTone.Want("tape", 0.5, true, true, false), false), "the output mix while nothing plays");
        same("폰이 효과를 거절", VinylTone.offWhy(new VinylTone.Want("lp", 0.5, true, true, true), true), "the mix refused");
        same("효과를 끔", VinylTone.offWhy(null, false), "nothing asked");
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
    // ── 찾기 by an artist's name (core/YtMusicArtist): YouTube Music's own artist and the list of its songs ──
    /** A list item as YouTube Music's answers write it: title, artist runs (linking the artist's page), video id. */
    static String item(String id, String title, String artist, boolean grey) {
        return "{\"musicResponsiveListItemRenderer\":{" + (grey ? "\"musicItemRendererDisplayPolicy\":\"MUSIC_ITEM_RENDERER_DISPLAY_POLICY_GREY_OUT\"," : "")
            + "\"overlay\":{\"musicItemThumbnailOverlayRenderer\":{\"content\":{\"musicPlayButtonRenderer\":{\"playNavigationEndpoint\":{\"watchEndpoint\":{\"videoId\":\"" + id + "\",\"playlistId\":\"OLAK5uy_hanroroSongs01\"}}}}}},"
            + "\"flexColumns\":[{\"musicResponsiveListItemFlexColumnRenderer\":{\"text\":{\"runs\":[{\"text\":\"" + title + "\",\"navigationEndpoint\":{\"watchEndpoint\":{\"videoId\":\"" + id + "\"}}}]}}},"
            + "{\"musicResponsiveListItemFlexColumnRenderer\":{\"text\":{\"runs\":[{\"text\":\"" + artist + "\",\"navigationEndpoint\":{\"browseEndpoint\":{\"browseId\":\"UCabcdefghijklmnopqrstuv\",\"browseEndpointContextSupportedConfigs\":{\"browseEndpointContextMusicConfig\":{\"pageType\":\"MUSIC_PAGE_TYPE_ARTIST\"}}}}},{\"text\":\" • \"},{\"text\":\"자처\"}]}}}],"
            + (grey ? "" : "\"playlistItemData\":{\"videoId\":\"" + id + "\"}") + "}}";
    }
    static String artistHit(String id, String name) {
        return "{\"musicResponsiveListItemRenderer\":{\"flexColumns\":[{\"musicResponsiveListItemFlexColumnRenderer\":{\"text\":{\"runs\":[{\"text\":\"" + name + "\"}]}}},"
            + "{\"musicResponsiveListItemFlexColumnRenderer\":{\"text\":{\"runs\":[{\"text\":\"아티스트\"},{\"text\":\" • \"},{\"text\":\"구독자 31.2만명\"}]}}}],"
            + "\"navigationEndpoint\":{\"browseEndpoint\":{\"browseId\":\"" + id + "\",\"browseEndpointContextSupportedConfigs\":{\"browseEndpointContextMusicConfig\":{\"pageType\":\"MUSIC_PAGE_TYPE_ARTIST\"}}}}}}";
    }
    static JSONObject search(String... hits) {
        return new JSONObject("{\"contents\":{\"tabbedSearchResultsRenderer\":{\"tabs\":[{\"tabRenderer\":{\"title\":\"YT Music\",\"selected\":true,\"content\":{\"sectionListRenderer\":{\"contents\":[{\"itemSectionRenderer\":{\"contents\":[{\"showingResultsForRenderer\":{}}]}},"
            + "{\"musicShelfRenderer\":{\"title\":{\"runs\":[{\"text\":\"아티스트\"}]},\"contents\":[" + String.join(",", hits) + "]}}]}}}}]}}}");
    }
    static final String HANRORO = "UCxR7aXiPZ0ATJ0J2tJR8B1A";
    static JSONObject artistPage(boolean withList, boolean withShuffle) {
        String songs = String.join(",", item("AAAAAAAAAA1", "입춘", "한로로", false), item("AAAAAAAAAA2", "사랑하게 될 거야", "한로로", false),
            item("AAAAAAAAAA3", "0+0", "한로로", false), item("AAAAAAAAAA4", "금지된 곡", "한로로", true), item("AAAAAAAAAA5", "자처", "한로로", false));
        String title = withList ? "{\"runs\":[{\"text\":\"노래\",\"navigationEndpoint\":{\"browseEndpoint\":{\"browseId\":\"VLOLAK5uy_hanroroSongs01\"}}}]}" : "{\"runs\":[{\"text\":\"노래\"}]}";
        String buttons = "\"startRadioButton\":{\"buttonRenderer\":{\"icon\":{\"iconType\":\"MIX\"},\"navigationEndpoint\":{\"watchPlaylistEndpoint\":{\"playlistId\":\"RDEMhanroroRadio\"}}}}"
            + (withShuffle ? ",\"playButton\":{\"buttonRenderer\":{\"icon\":{\"iconType\":\"MUSIC_SHUFFLE\"},\"navigationEndpoint\":{\"watchEndpoint\":{\"playlistId\":\"RDAOhanroroShuffle\"}}}}" : "");
        return new JSONObject("{\"header\":{\"musicImmersiveHeaderRenderer\":{\"title\":{\"runs\":[{\"text\":\"한로로\"}]}," + buttons
            + ",\"subscriptionButton\":{\"subscribeButtonRenderer\":{\"channelId\":\"" + HANRORO + "\"}}}},"
            + "\"contents\":{\"singleColumnBrowseResultsRenderer\":{\"tabs\":[{\"tabRenderer\":{\"content\":{\"sectionListRenderer\":{\"contents\":["
            + "{\"musicShelfRenderer\":{\"title\":" + title + ",\"contents\":[" + songs + "]}},"
            + "{\"musicCarouselShelfRenderer\":{\"header\":{\"musicCarouselShelfBasicHeaderRenderer\":{\"title\":{\"runs\":[{\"text\":\"앨범\",\"navigationEndpoint\":{\"browseEndpoint\":{\"browseId\":\"MPADUCxR7aXiPZ0ATJ0J2tJR8B1A\"}}}]}}},\"contents\":[]}}"
            + "]}}}}]}}}");
    }
    static JSONObject listPage(int n, boolean more) {
        List<String> items = new ArrayList<>();
        for (int i = 0; i < n; i++) items.add(item(String.format("BBBBBBBBB%02d", i), "한로로 곡 " + i, "한로로", false));
        return new JSONObject("{\"contents\":{\"twoColumnBrowseResultsRenderer\":{\"secondaryContents\":{\"sectionListRenderer\":{\"contents\":[{\"musicPlaylistShelfRenderer\":{\"playlistId\":\"OLAK5uy_hanroroSongs01\",\"contents\":["
            + String.join(",", items) + (more ? ",{\"continuationItemRenderer\":{\"continuationEndpoint\":{\"continuationCommand\":{\"token\":\"x\"}}}}" : "") + "]}}]}}}}}");
    }

    static void artist() {
        // the requests: YouTube Music's web player, artists only, in Korean, nothing but the words
        JSONObject body = new JSONObject(new String(YtMusicArtist.searchBody(" 한로로 ", "1.20261201.01.00"), java.nio.charset.StandardCharsets.UTF_8));
        same("한로로", body.optString("query"), "the words, trimmed");
        same("EgWKAQIgAWoMEA4QChADEAQQCRAF", body.optString("params"), "the 아티스트 filter of its own search");
        same("WEB_REMIX", body.getJSONObject("context").getJSONObject("client").optString("clientName"), "as its web player asks");
        same("ko", body.getJSONObject("context").getJSONObject("client").optString("hl"), "names as shown in Korea");
        same(2, body.getJSONObject("context").length(), "a client and an empty user: no account");
        same(0, body.getJSONObject("context").getJSONObject("user").length(), "no account sent");
        same("VLOLAK5uy_x", new JSONObject(new String(YtMusicArtist.browseBody("VLOLAK5uy_x", "1.2"), java.nio.charset.StandardCharsets.UTF_8)).optString("browseId"), "a page by its id");
        same("1.20261202.01.00", YtMusicArtist.clientVersion("ytcfg.set({\"INNERTUBE_CLIENT_VERSION\":\"1.20261202.01.00\",\"VISITOR_DATA\":\"CgtVaXNpdG9yMTIzKP%3D%3D\"});", 0), "the page's own version");
        same("CgtVaXNpdG9yMTIzKP%3D%3D", YtMusicArtist.visitor("ytcfg.set({\"VISITOR_DATA\":\"CgtVaXNpdG9yMTIzKP%3D%3D\"})"), "the visitor id the page gives");
        same("1.20261203.01.00", YtMusicArtist.clientVersion(null, 1_796_256_000_000L), "unread: today's (UTC) as it writes it");
        same("", YtMusicArtist.visitor(null), "unread: no visitor id");

        // which artist: the first one named by the words, either spelling
        YtMusicArtist.Artist a = YtMusicArtist.artist(search(artistHit("UCzzzzzzzzzzzzzzzzzzzzzz", "로로"), artistHit(HANRORO, "한로로")), "한로로");
        check(a != null && a.id().equals(HANRORO) && a.name().equals("한로로"), "한로로, not 로로 above it: " + a);
        check(YtMusicArtist.artist(search(artistHit(HANRORO, "한로로")), "한로로 노래") != null, "한로로 노래 names her");
        check(YtMusicArtist.artist(search(artistHit(HANRORO, "한로로")), "한로로 입춘") != null, "한로로 입춘 names her too (her songs, 입춘 among them)");
        check(YtMusicArtist.artist(search(artistHit(HANRORO, "HANRORO")), "한로로") != null, "한로로 for HANRORO: by how it sounds");
        check(YtMusicArtist.artist(search(artistHit(HANRORO, "한로로")), "hanroro") != null, "hanroro for 한로로");
        check(YtMusicArtist.artist(search(artistHit(HANRORO, "아이유 (IU)")), "아이유") != null, "아이유 for 아이유 (IU)");
        check(YtMusicArtist.artist(search(artistHit(HANRORO, "아이유 (IU)")), "IU") != null, "IU for 아이유 (IU)");
        check(YtMusicArtist.artist(search(artistHit(HANRORO, "한로로")), "입춘") == null, "a song's name: no artist (its search still finds the song)");
        check(YtMusicArtist.artist(search(artistHit(HANRORO, "한로로")), "로로") == null, "a part of a longer name: no artist");
        check(YtMusicArtist.artist(search(artistHit(HANRORO, "아이유")), "아이") == null, "아이 is not 아이유");
        check(YtMusicArtist.artist(search(artistHit("PLnotachannel", "한로로")), "한로로") == null, "only an artist's page (UC…)");
        check(YtMusicArtist.artist(new JSONObject("{}"), "한로로") == null, "an empty answer: none");
        check(YtMusicArtist.artist(null, "한로로") == null, "no answer: none");

        // her page: the 노래 shelf's list (모두 보기), its songs, greyed-out ones left out
        YtMusicArtist.Songs s = YtMusicArtist.page(artistPage(true, true), a);
        same("한로로", s.artist(), "the header's name");
        same("OLAK5uy_hanroroSongs01", s.list(), "the list of her songs, without VL");
        same(false, s.shuffled(), "her songs in their order");
        same(4, s.songs().size(), "the shelf's songs, the greyed-out one left out");
        same("입춘", s.songs().get(0)[1], "titles"); same("AAAAAAAAAA1", s.songs().get(0)[0], "ids"); same("한로로", s.songs().get(0)[2], "the artist's runs, not the album");
        YtMusicArtist.Songs shuffle = YtMusicArtist.page(artistPage(false, true), a);
        check(shuffle.list().equals("RDAOhanroroShuffle") && shuffle.shuffled(), "no list linked: her shuffle (her songs too), never the radio (MIX): " + shuffle.list());
        YtMusicArtist.Songs bare = YtMusicArtist.page(artistPage(false, false), a);
        same("", bare.list(), "neither: no list (never the radio of her and others)");
        same(4, bare.songs().size(), "her shelf's songs still");
        same(30, YtMusicArtist.listSongs(listPage(30, false)).size(), "the list's own page: all its songs");
        check(!YtMusicArtist.hasMore(listPage(30, false)) && YtMusicArtist.hasMore(listPage(100, true)), "more when YouTube Music holds more than one answer");
        same(0, YtMusicArtist.page(new JSONObject("{}"), null).songs().size(), "an empty page: nothing");

        // the 찾기 rows: ≡ all her songs, each of hers with her list after it, then the search's not among hers
        YtMusicArtist.Songs full = s.with(YtMusicArtist.listSongs(listPage(3, false)), false);
        List<String[]> searched = List.of(new String[] {"BBBBBBBBB01", "한로로 곡 1 (Official MV)", "HANRORO"}, new String[] {"CCCCCCCCCC1", "입춘 라이브", "KBS"});
        JSONObject f = YtMusicArtist.found(full, searched, "");
        same(5, f.getJSONArray("items").length(), "the list row, three songs, one more of the search (its MV id already among hers once)");
        JSONObject all = f.getJSONArray("items").getJSONObject(0);
        same("l:OLAK5uy_hanroroSongs01", all.optString("key"), "≡ plays the list"); same("≡", all.optString("mark"), "marked as the whole");
        same("한로로 노래 전체", all.optString("title"), "her songs, all of them");
        check(all.optString("sub").startsWith("3곡 · ") && all.optString("sub").contains("한로로 노래만 이어서"), "how many and what it does: " + all.optString("sub"));
        same("a:BBBBBBBBB00.OLAK5uy_hanroroSongs01", f.getJSONArray("items").getJSONObject(1).optString("key"), "a song of hers with her list after it");
        same("v:CCCCCCCCCC1", f.getJSONArray("items").getJSONObject(4).optString("key"), "the search's own, one by one as before");
        same("", f.optString("why"), "nothing to say");
        check(YtMusicArtist.found(full.with(full.songs(), true), List.of(), "").getJSONArray("items").getJSONObject(0).optString("sub").startsWith("3곡 넘게"), "more than it read: 넘게");
        JSONObject sh = YtMusicArtist.found(shuffle, List.of(), "");
        same(1, sh.getJSONArray("items").length(), "her shuffle: one row (no song of it can be started at its place)");
        same("한로로 노래 셔플", sh.getJSONArray("items").getJSONObject(0).optString("title"), "said as a shuffle");
        JSONObject single = YtMusicArtist.found(bare, searched, "");
        same("v:AAAAAAAAAA1", single.getJSONArray("items").getJSONObject(0).optString("key"), "no list: her shelf's songs one by one");
        check(single.optString("why").contains("곡 목록을 주지 않아"), "and said plainly: " + single.optString("why"));
        JSONObject none = YtMusicArtist.found(null, searched, "");
        same(2, none.getJSONArray("items").length(), "no artist: the search's rows as before");
        same("v:BBBBBBBBB01", none.getJSONArray("items").getJSONObject(0).optString("key"), "as before");
        same("'x'(으)로 찾은 곡이 없어요", YtMusicArtist.found(null, List.of(), "'x'(으)로 찾은 곡이 없어요").optString("why"), "nothing found: said");
        same("", YtMusicArtist.found(full, List.of(), "찾지 못했어요 · 인터넷 연결을 확인해 주세요").optString("why"), "the search failed but her songs came: nothing to say");

        // what the keys play: the list, a song of it with the list after it; nothing else
        same("https://music.youtube.com/watch?list=OLAK5uy_hanroroSongs01", YtMusicArtist.start("l:OLAK5uy_hanroroSongs01").uri(), "the list from its start");
        same("https://music.youtube.com/watch?v=BBBBBBBBB00&list=OLAK5uy_hanroroSongs01", YtMusicArtist.start("a:BBBBBBBBB00.OLAK5uy_hanroroSongs01").uri(), "the song, her list after it");
        check(YtMusicArtist.start("a:BBBBBBBBB00.OLAK5uy_hanroroSongs01").plays(), "it plays (not opened only)");
        check(YtMusicArtist.start("l:x&v=evil") == null && YtMusicArtist.start("a:short.LIST") == null && YtMusicArtist.start("a:BBBBBBBBB00") == null
            && YtMusicArtist.start("l:") == null && YtMusicArtist.start(null) == null && YtMusicArtist.start("v:BBBBBBBBB00") == null, "only YouTube's ids, nothing added to the address");
    }

    /**
     * 12/6 04:30 녹화: ‘ㅈㅣㅂ’, four rows down, stopped one short at ‘올라!’. YouTube Music's queue starts at the playing song,
     * so the row's place moved up one at each skip: the walk now goes by the song changing (playingKey) and by where the row
     * stands in the queue as it is now (ahead), with or without the ids counted afresh, and waits out a queue it shares not
     * while it skips (walk).
     */
    static void window0430() {
        long every = ALL | YtMusic.FROM_MEDIA_ID | YtMusic.FROM_SEARCH;
        String[][] songs = {{"流線", "Tsuredure Shokan"}, {"섬광", "전지선"}, {"올라!", "단감자"}, {"ㅈㅣㅂ", "한로로"}, {"What I've Done", "Linkin Park"}};
        java.util.function.BiFunction<Integer, Boolean, List<YtMusic.Item>> window = (from, renumber) -> {
            List<YtMusic.Item> w = new java.util.ArrayList<>();
            for (int i = from; i < songs.length; i++) w.add(new YtMusic.Item(renumber ? i - from : 40 + i, songs[i][0], songs[i][1]));
            return w;
        };
        java.util.function.BiFunction<Integer, Boolean, YtMusic.Session> at = (i, renumber) -> new YtMusic.Session(true, true, true, PLAYING, 0, 0, 1, every, 200_000,
            songs[i][0], songs[i][1], "", "v" + i, "", renumber ? 0 : 40 + i, window.apply(i, renumber), "");
        for (boolean renumber : new boolean[]{false, true}) {
            String how = renumber ? " (ids counted afresh)" : " (ids kept)";
            YtMusic.Session first = at.apply(0, renumber);
            YtMusic.Pick p = YtMusic.pick(first, renumber ? 3 : 43);
            same(3, p.steps(), "three songs on" + how);
            YtMusic.Item t = p.target();
            same("ㅈㅣㅂ", t.title(), "the row tapped" + how);
            same(3, YtMusic.ahead(first, t, 3), "three ahead at first" + how);
            YtMusic.Session one = at.apply(1, renumber), two = at.apply(2, renumber), three = at.apply(3, renumber);
            check(!YtMusic.playingKey(one).equals(YtMusic.playingKey(first)), "a step is seen by the song changing" + how);
            same(2, YtMusic.ahead(one, t, 2), "two ahead after one step, the queue starting at the new song" + how);
            same(1, YtMusic.ahead(two, t, 1), "one ahead after two" + how);
            // the old walk: the second step's landing (place 0, from place 1) was a step the wrong way
            same(YtMusic.Walk.STEP, YtMusic.walk(true, YtMusic.ahead(two, t, 1), true, 2, 3, false), "after the second step, a third" + how);
            check(YtMusic.landed(three, t), "there after three" + how);
            same(0, YtMusic.ahead(three, t, 0), "nothing ahead once it plays" + how);
        }
        // while it skips: no active item, so no queue to read; waited for, and at the end of the wait the count decides
        YtMusic.Session skipping = new YtMusic.Session(true, true, true, BUFFERING, 0, 0, 1, ALL, -1, "섬광", "전지선", "", "", "", -1, window.apply(0, false), "");
        YtMusic.Item zib = new YtMusic.Item(43, "ㅈㅣㅂ", "한로로");
        same(YtMusic.UNKNOWN, YtMusic.ahead(skipping, zib, 2), "no active item: the queue says nothing");
        same(YtMusic.Walk.WAIT, YtMusic.walk(true, YtMusic.UNKNOWN, true, 1, 3, false), "a silent queue is waited for");
        same(YtMusic.Walk.STEP, YtMusic.walk(true, YtMusic.UNKNOWN, true, 1, 3, true), "at the end of the wait, the count: on");
        same(YtMusic.Walk.GIVE_UP, YtMusic.walk(true, YtMusic.UNKNOWN, true, 3, 3, true), "the count spent: this way is given up");
        same(YtMusic.Walk.WAIT, YtMusic.walk(false, 2, true, 1, 3, false), "the song not changed yet: wait");
        same(YtMusic.Walk.GIVE_UP, YtMusic.walk(false, 2, true, 1, 3, true), "a skip it ignored: this way is given up");
        same(YtMusic.Walk.GIVE_UP, YtMusic.walk(true, -1, true, 2, 3, false), "gone past the row: no more steps");
        same(YtMusic.Walk.STEP, YtMusic.walk(true, -2, false, 1, 3, false), "back towards a row before: on");
        same(YtMusic.Walk.GIVE_UP, YtMusic.walk(true, 1, true, 5, 3, false), "never far past the planned count");
        // the same title twice in a queue that counts afresh: the one where the walk expects it
        List<YtMusic.Item> twice = List.of(new YtMusic.Item(0, "A", "x"), new YtMusic.Item(1, "봄", "y"), new YtMusic.Item(2, "B", "x"), new YtMusic.Item(3, "봄", "y"));
        YtMusic.Session s2 = new YtMusic.Session(true, true, true, PLAYING, 0, 0, 1, ALL, -1, "A", "x", "", "", "", 0, twice, "");
        same(3, YtMusic.ahead(s2, new YtMusic.Item(9, "봄", "y"), 3), "the 봄 three on, as expected");
        same(1, YtMusic.ahead(s2, new YtMusic.Item(9, "봄", "y"), 1), "the 봄 one on, as expected");
        same(YtMusic.UNKNOWN, YtMusic.ahead(s2, new YtMusic.Item(9, "봄", "z"), 1), "another artist's 봄 is not it");
        // titles compared without spaces and in one Unicode form (‘ㅈ ㅣ ㅂ’ as one side may give it)
        YtMusic.Session spaced = new YtMusic.Session(true, true, true, PLAYING, 0, 0, 1, ALL, -1, "ㅈ ㅣ ㅂ", "한로로", "", "", "", -1, null, "");
        check(YtMusic.landed(spaced, zib), "‘ㅈ ㅣ ㅂ’ is ‘ㅈㅣㅂ’");
        YtMusic.Session conjoining = new YtMusic.Session(true, true, true, PLAYING, 0, 0, 1, ALL, -1, "\u110C\u1175\u1107", "한로로", "", "", "", -1, null, "");
        check(YtMusic.landed(conjoining, zib), "the conjoining jamo ‘ㅈㅣㅂ’ is the compatibility one");
        check(!YtMusic.landed(new YtMusic.Session(true, true, true, PLAYING, 0, 0, 1, ALL, -1, "집", "한로로", "", "", "", -1, null, ""), zib), "but ‘집’ is another title");
        same("", YtMusic.playingKey(YtMusic.Session.NONE), "no session: no song");
    }
}
