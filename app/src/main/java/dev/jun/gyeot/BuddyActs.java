package dev.jun.gyeot;

import android.content.Context;
import android.content.Intent;
import android.content.pm.LauncherActivityInfo;
import android.content.pm.LauncherApps;
import android.os.UserHandle;
import dev.jun.gyeot.core.BuddyTricks;
import dev.jun.gyeot.core.DeviceActions;
import java.util.HashMap;
import java.util.Locale;
import java.util.Map;
import org.json.JSONObject;

/**
 * What 퍼레 does on the phone when asked (준: "퍼레는 폰조작이 안되네"), from the home screen or over another app (준: "퍼레
 * 대화모드일때는 다른 앱 위에 그려지게 해줘"): an app opened by its name, a web search, and the edge assistant's own phone
 * actions (DeviceActions: a route, an alarm, a timer, music, the torch, a settings panel, the screen's rotation), the
 * volume and brightness, the apps' own ways (a share, a text, the dialer, the camera, an event, a memo, a mail, a translator,
 * the gallery, contacts, downloads, the recorder, an app's info), and 퍼레's own answers that need no app (BuddyTricks: a
 * coin, dice, a pick, a sum, the time elsewhere, days to a date, its stopwatch, its memory, its quiet), started the way Android allows from
 * where it is now (DeviceActionRunner.start: in front, the accessibility service, or the overlay). Any thread.
 */
final class BuddyActs {
    private BuddyActs() {}

    /*
     * heard: what the user said (an alarm or a timer runs at once when it says its time or length, else only after a yes);
     * overlay: 퍼레's window is over another app.
     */
    /** What failed in this act (fail()), kept by run() in BuddyMisses with the words that asked for it. */
    private static final ThreadLocal<String[]> MISS = new ThreadLocal<>();
    /** A failed act's words, with the tap that clears the way ("" none, BuddyMisses). */
    private static BuddyVoice.Outcome fail(String say, String fix) { MISS.set(new String[]{say, fix == null ? "" : fix}); return new BuddyVoice.Outcome(say, false, null); }
    private static final ThreadLocal<String> HEARD = new ThreadLocal<>();
    /** A thing done its way that may still go wrong later (no number found …): kept, while the act goes on. */
    private static void note(String why, String fix) { MISS.set(new String[]{why, fix == null ? "" : fix}); }
    /**
     * Who hears of an act that went wrong after it was started (BuddyVoice: 퍼레 says it once): what (the app's name) did not
     * come up, with the tap that clears the way ("" none).
     */
    interface Late { void notShown(String what, String fix); }
    private static final ThreadLocal<Late> LATE = new ThreadLocal<>();
    /**
     * The act was asked in 준's checked voice and is done with no question (core/OwnerReach.direct, decided by 음성조작 from the
     * words and the voice, never by a field a model wrote): a call is placed, not only dialed.
     */
    private static final ThreadLocal<Boolean> OWNER = new ThreadLocal<>();
    /** How an opened app is seen to come up (폰 조작: PhoneService.whenShown, on the main thread); tests put their own. */
    interface Watch { boolean on(); void whenShown(String pkg, long withinMs, java.util.function.Consumer<Boolean> shown); }
    static Watch watch = new Watch() {
        @Override public boolean on() { return PhoneService.connected(); }
        @Override public void whenShown(String pkg, long withinMs, java.util.function.Consumer<Boolean> shown) { PhoneService.whenShown(pkg, withinMs, shown); }
    };
    /**
     * With 폰 조작 connected, whether the app it opened came to the front (준: "4번" — 됐는지 확인까지); one that did not is kept
     * in BuddyMisses with the words that asked for it, and with the way through when it is this app's own (the overlay
     * permission lets it start apps from behind). name: the app's name to say it did not come up (Late; open_app and share
     * only: YouTube's search always shows, so nothing is said for it); null says nothing.
     */
    private static void verify(Context context, String pkg, String what, String name) {
        Watch w = watch;
        if (!w.on() || pkg == null) return;
        String heard = HEARD.get(); Late late = name == null ? null : LATE.get();
        new android.os.Handler(android.os.Looper.getMainLooper()).post(() -> w.whenShown(pkg, 4000, shown -> {
            if (shown) return;
            String fix = android.provider.Settings.canDrawOverlays(context) ? "" : "overlay";
            BuddyMisses.add(context, heard, what, "열었는데 화면에 안 떴어요", fix, BuddyMisses.NOT_SHOWN);
            ((GyeotApp) context.getApplicationContext()).store().phoneLog("  · 퍼레 · " + what + " 열었는데 안 보여요");
            if (late != null) late.notShown(name, fix);
        }));
    }
    static BuddyVoice.Outcome run(Context context, JSONObject act, String heard, boolean overlay) { return run(context, act, heard, overlay, false, null); }
    /**
     * answers: heard answers 퍼레's own read-back ("아니 8시로" to "…7:00에 알람 맞출까?"), so an alarm whose hour it says is
     * set without a second question; late: who hears of an app that did not come up (null: no one).
     */
    static BuddyVoice.Outcome run(Context context, JSONObject act, String heard, boolean overlay, boolean answers, Late late) { return run(context, act, heard, overlay, answers, late, false); }
    /** owner: asked in 준's checked voice for an act done with no question (OwnerReach.direct): a call is placed. */
    static BuddyVoice.Outcome run(Context context, JSONObject act, String heard, boolean overlay, boolean answers, Late late, boolean owner) {
        MISS.remove(); HEARD.set(heard); LATE.set(late); OWNER.set(owner);
        BuddyVoice.Outcome o;
        try { o = runOnce(context, act, heard, overlay, answers); } finally { LATE.remove(); OWNER.remove(); }
        String[] m = MISS.get(); MISS.remove();
        if (m != null) {
            String what = act.optString("tool") + " " + (act.optString("app") + " " + act.optString("destination") + " " + act.optString("query") + " " + act.optString("panel")).strip();
            BuddyMisses.add(context, heard, what.strip(), m[0], m[1]);
            ((GyeotApp) context.getApplicationContext()).store().phoneLog("  · 퍼레 · 못 함: " + what.strip() + " · " + m[0]);
            if (o != null) o = new BuddyVoice.Outcome(o.say(), o.leaves(), o.confirm(), true);
        }
        // 하루 기록: what 퍼레 did when asked, done or not (DayLog.buddy: none for a torch, a coin, a route or the asking itself).
        DayLogs.buddyAct(act, o, m != null);
        // 상황판: what was just done, and what "그거" points to now (not a dry run's, not one that failed, not one that only asked
        // "…맞출까?": the yes that follows records it).
        if (m == null && o != null && !o.missed() && o.confirm() == null) { String[] d = BuddyBlackboard.describe(act); if (!d[0].isEmpty()) BuddyBlackboard.did(context, d[0], d[1]); }
        return o;
    }
    /**
     * The acts that tell something of the user (a song, a place, what they looked up, a plan), with how the talk's learning
     * names them; a torch, the volume or a coin tells nothing (준: "필요없는것들이 다 기록이돼").
     */
    private static final Map<String, String> TELLING = Map.of("play", "노래", "navigate", "길 안내", "map_search", "장소 찾기", "search", "검색", "calendar_add", "일정");
    /**
     * An act done, as the voice talk's learning reads it (BuddyTalk.learnTalk): its time, what it was and about, and the app,
     * "22:10 노래 ‘아이유 좋은날’(멜론)"; "" for an act that tells nothing of the user.
     */
    static String line(JSONObject a, long at) {
        String name = a == null ? null : TELLING.get(a.optString("tool").strip());
        if (name == null) return "";
        String what = "";
        for (String key : new String[]{"query", "destination", "title", "text"}) {
            String v = a.optString(key).strip(); if (!v.isEmpty()) { what = " ‘" + (v.length() > 40 ? v.substring(0, 40) + "…" : v) + "’"; break; }
        }
        String app = a.optString("app").strip();
        return new java.text.SimpleDateFormat("HH:mm", Locale.KOREA).format(new java.util.Date(at)) + " " + name + what + (app.isEmpty() ? "" : "(" + app + ")");
    }
    /**
     * An act in a few words, for the brain's next answer and 퍼레가 못 한 일: its tool, then what it was about (the words to
     * find, the place, the time, the length, the panel), then the app: "play · ‘아이유 좋은날’ · YouTube", "alarm · 07:30",
     * "timer · 180초".
     */
    static String about(JSONObject a) {
        if (a == null) return "";
        String tool = a.optString("tool").strip();
        java.util.List<String> parts = new java.util.ArrayList<>(java.util.List.of(tool));
        switch (tool) {
            case "alarm" -> parts.add(String.format(Locale.ROOT, "%02d:%02d", a.optInt("hour"), a.optInt("minute")));
            case "timer" -> parts.add(a.optLong("seconds") + "초");
            default -> {
                for (String key : new String[]{"query", "request", "question", "when", "destination", "text", "who", "title", "toy", "play", "thing", "screen", "tab"}) {
                    String v = a.optString(key).strip(); if (v.isEmpty()) continue;
                    parts.add("‘" + (v.length() > 40 ? v.substring(0, 40) + "…" : v) + "’"); break;
                }
                for (String key : new String[]{"command", "panel", "mode", "direction", "deck"}) { String v = a.optString(key).strip(); if (!v.isEmpty()) { parts.add(v); break; } }
            }
        }
        String app = a.optString("app").strip(); if (!app.isEmpty()) parts.add(app);
        return String.join(" · ", parts);
    }
    private static BuddyVoice.Outcome runOnce(Context context, JSONObject act, String heard, boolean overlay, boolean answers) {
        String tool = act.optString("tool").strip().toLowerCase(Locale.ROOT);
        try {
            switch (tool) {
                case "open_app" -> {
                    String name = act.optString("app").strip();
                    // This app's own screen by a name only it goes by ("AI 브라우저", "들퍼레 브라우저", "마이튜브"): that screen, before any
                    // installed app of a like name; a bare 브라우저 only when no installed app is named exactly that.
                    String own = dev.jun.gyeot.core.AppNavigation.ownScreenNamed(name);
                    LauncherActivityInfo info = own.isEmpty() ? findApp(context, name) : dev.jun.gyeot.core.AppNavigation.ownFirst(name) ? null : exactApp(context, name);
                    // The owner said another app than the one chosen (2026-12-11: "클로드 듀엣 열어 줘", the model's open_app
                    // "Claude", Claude's voice chat on): the app their own words name, when the chosen one lacks their last word.
                    if (info != null) {
                        String saidName = heard == null ? "" : dev.jun.gyeot.core.VoiceWords.opens(heard);
                        String instead = dev.jun.gyeot.core.AppNames.insteadOf(label(info), saidName, labels(context), APP_ALIASES);
                        LauncherActivityInfo said = instead != null ? findApp(context, instead) : saidName.isEmpty() ? null : findApp(context, saidName);
                        // (Two apps shown by one name: the one the words said mean by its package; another app found only by sound is not taken.)
                        if (said != null && instead == null && !label(said).equals(label(info))) said = null;
                        if (said != null && !said.getComponentName().equals(info.getComponentName())) {
                            ((GyeotApp) context.getApplicationContext()).store().phoneLog("  · 퍼레 · 앱 열기 ‘" + label(info) + "’ → 들은 말 ‘" + saidName + "’은 ‘" + label(said) + "’");
                            info = said;
                        }
                    }
                    if (info == null && !own.isEmpty()) return ownScreen(context, own, overlay);
                    if (info == null) return fail("'" + name + "' 앱은 이 휴대폰에서 못 찾았어.", "store:" + name);
                    String route = open(context, info, overlay);
                    if (DeviceActionRunner.started(route)) verify(context, info.getComponentName().getPackageName(), "open_app " + name, label(info));
                    return started(context, route, label(info) + " 열었어", true);
                }
                case "search" -> {
                    String q = act.optString("query").strip(); if (q.isEmpty()) return null;
                    Intent search = new Intent(Intent.ACTION_WEB_SEARCH).putExtra(android.app.SearchManager.QUERY, q).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
                    if (search.resolveActivity(context.getPackageManager()) == null)
                        search = new Intent(Intent.ACTION_VIEW, android.net.Uri.parse("https://www.google.com/search?q=" + android.net.Uri.encode(q))).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
                    return started(context, DeviceActionRunner.start(context, search, overlay), "", true);
                }
                case "navigate" -> { return navigate(context, act, overlay); }
                case "navigate_end" -> { return endNavigation(context, overlay); }
                case "phone_key" -> { return phoneKey(context, act.optString("key").strip().toLowerCase(Locale.ROOT), overlay); }
                case "video_fullscreen" -> { return videoFullScreen(context, act.optBoolean("on", true), overlay); }
                case "split_screen" -> { return splitScreen(context, act); }
                case "screen_width" -> { return screenWidth(context, act); }
                case "play" -> { return play(context, act, overlay); }
                case "lp_song" -> {
                    String song = act.optString("query").strip();
                    if (song.isEmpty()) return fail("LP에서 찾을 곡 이름을 말해 줘.", "");
                    String route = DeviceActionRunner.start(context, HomeActivity.lpSongIntent(context, song), overlay);
                    if (!DeviceActionRunner.started(route)) return started(context, route, "", false);
                    return said("LP에서 ‘" + song + "’ 재생을 요청했어요.");
                }
                case "lp_deck" -> {
                    String deck = "tape".equals(act.optString("deck").strip()) ? "tape" : "lp";
                    String route = DeviceActionRunner.start(context, HomeActivity.lpDeckIntent(context, deck), overlay);
                    if (!DeviceActionRunner.started(route)) return started(context, route, "", false);
                    return said("tape".equals(deck) ? "카세트 모드로 바꿨어요." : "LP 턴테이블 모드로 바꿨어요.");
                }
                case "self_open" -> { return selfOpen(context, act.optString("screen").strip(), overlay); }
                case "browser_tab" -> {
                    String tab = act.optString("tab").strip();
                    if (tab.isEmpty()) return fail("어느 탭으로 갈지 말해 줘.", "");
                    if (!BrowserActivity.openSaying(context, tab + " 탭으로 가줘")) return fail("AI 브라우저를 열지 못했어.", "");
                    return said("AI 브라우저에서 ‘" + tab + "’ 탭으로 옮길게요.");
                }
                case "browser_panel" -> {
                    boolean open = act.optBoolean("open", true);
                    if (!BrowserActivity.openSaying(context, open ? "AI 대화창 열어줘" : "AI 대화창 닫아줘")) return fail("AI 브라우저 대화창을 조작하지 못했어.", "");
                    return said(open ? "AI 대화창을 열었어요." : "AI 대화창을 닫았어요.");
                }
                case "hifi" -> { return hifi(context, act, overlay); }
                case "share" -> { return share(context, act, overlay); }
                case "message" -> { return message(context, act, overlay); }
                case "call" -> { return call(context, act, overlay); }
                case "camera" -> { return camera(context, act, overlay); }
                case "calendar_add" -> { return calendarAdd(context, act, overlay); }
                case "open_url" -> { return openUrl(context, act, overlay); }
                case "youtube_channel" -> { return youtubeChannel(context, act.optString("name").strip(), overlay); }
                case "youtube_latest" -> { return youtubeLatest(context, overlay); }
                case "map_search" -> { String q = act.optString("query").strip(); if (q.isEmpty()) return fail("뭘 찾을지 알려 줘.", ""); JSONObject r = DeviceActionRunner.run(context, DeviceActions.search(q, true), overlay); return r.optBoolean("ok") ? new BuddyVoice.Outcome("", DeviceActionRunner.started(r.optString("route")), null) : fail(r.optString("say", "지도를 못 열었어."), ""); }
                case "phone_setting" -> { return phoneSetting(context, act, overlay); }
                case "volume" -> { return volume(context, act); }
                case "brightness" -> { return brightness(context, act, overlay); }
                case "show_timers" -> { return timers(context, overlay); }
                case "calendar_view" -> { return calendarView(context, act, overlay); }
                case "memo" -> { return memo(context, act, overlay); }
                case "recorder" -> { return recorder(context, overlay); }
                case "app_settings" -> { return appSettings(context, act, overlay); }
                case "downloads" -> { return downloads(context, overlay); }
                case "gallery" -> { return gallery(context, overlay); }
                case "contacts" -> { return contacts(context, act, overlay); }
                case "calculator" -> { return calculator(context, act, overlay); }
                case "email" -> { return email(context, act, overlay); }
                case "translate" -> { return translate(context, act, overlay); }
                // Music made there and then (Lyria RealTime, 준: "실시간 음악생성 lyria 연동 실패"): not a song looked up on YouTube.
                case "make_music" -> {
                    String mood = act.optString("mood", act.optString("query")).strip();
                    String why = LyriaPlayer.get(context).play(mood.isEmpty() ? "calm, warm, gentle" : mood, act.optInt("bpm", 0));
                    return why.isEmpty() ? said("") : fail(why, "");
                }
                // An app turned off (준: "유튜브 꺼줘 실패": it only paused): its sound stops and the home screen comes.
                case "close_app" -> { return closeApp(context, act, overlay); }
                // A page of the home screen (준: "우측 lp페이지 전환도 못알아들어"): at once when the home screen is in front, else it comes first.
                case "home_page" -> {
                    String call = "launcher.goPage(" + org.json.JSONObject.quote(act.optString("page", "홈").strip()) + ")";
                    if (!BuddyBoard.send(call)) {
                        Intent home = new Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_HOME).setPackage(context.getPackageName()).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_REORDER_TO_FRONT);
                        DeviceActionRunner.start(context, home, overlay);
                    }
                    return said("");
                }
                // 문 하나 (준): a job of many steps, handed to the engine that does it (BuddyHands), its line and 중지 in BuddyJobs.
                case "phone_job", "web_job", "work_job", "schedule_job", "research_job" -> {
                    BuddyHands.Started s = BuddyHands.start(context, act, heard);
                    return s.ok() ? said(s.say()) : fail(s.say(), s.fix());
                }
                // 매크로: recorded by hand, done again by name with no AI (MacroActs: record, stop, run, list, delete, save).
                case "macro" -> {
                    MacroActs.Said s = MacroActs.run(context, act, heard);
                    return s.ok() ? new BuddyVoice.Outcome(s.say(), s.leaves(), null) : fail(s.say(), s.fix());
                }
                // 사건 트리거 (stage 2): "…하면 …" made, listed, turned off or deleted by words (BuddyTriggers, core/Triggers).
                case "when_event" -> {
                    BuddyTriggers.Said s = BuddyTriggers.run(context, act, heard);
                    if (s.failed()) return fail(s.say(), s.fix());
                    if (!s.fix().isEmpty()) note(s.why(), s.fix());
                    return said(s.say());
                }
                // 퍼레's own, no app: the answer worked out here (BuddyTricks), never made up by the brain.
                case "stopwatch" -> { return stopwatch(context, act); }
                case "coin" -> { java.util.Random r = java.util.concurrent.ThreadLocalRandom.current(); return said(BuddyTricks.coinSay(BuddyTricks.heads(r), r)); }
                // Thrown on the home screen too when it is in front, landing on the number said (BuddyBoard.dice).
                case "dice" -> {
                    java.util.Random r = java.util.concurrent.ThreadLocalRandom.current(); int sides = act.optInt("sides", 6) < 2 ? 6 : act.optInt("sides", 6);
                    int[] rolls = BuddyTricks.dice(act.optInt("count", 1), sides, r); BuddyBoard.dice(rolls, sides);
                    return said(BuddyTricks.diceSay(rolls));
                }
                case "pick" -> { return pick(act); }
                case "world_time" -> { return worldTime(act); }
                case "count_days" -> { return countDays(act); }
                // 하루 타임라인: the past from the day's own lines (DayLogs.recall), with their time and app; off: how to turn it on.
                case "day_recall" -> {
                    // 기억 2.0: what was said in a talk ("지난번에 내가 뭐라고 했지?") from every talk kept, whatever 하루 기록 is set to.
                    String talk = BuddyTalks.recall(context, act, heard);
                    if (talk != null) return said(talk);
                    DayLogs.Recall r = DayLogs.recall(context, act, heard); return r.off() ? fail(r.say(), "daylog") : said(r.say());
                }
                case "remember" -> { return remember(context, act); }
                case "forget" -> { return forget(context, act); }
                case "call_me" -> {
                    String t = BuddyTricks.title(act.optString("title"));
                    if (t.isEmpty()) return fail("어떻게 부를지 열두 글자 안으로 알려 줘.", "");
                    BuddyTalk.title(context, t);
                    return said("");
                }
                case "quiet" -> { return quiet(context, act); }
                // 퍼레 itself on the home screen (BuddyBoard): at once while it is in front, else when it is shown again.
                case "buddy_wish" -> { BuddyTalk.wish(context, act.optString("thing", act.optString("toy"))); return new BuddyVoice.Outcome("", false, null); }
                case "buddy_toy", "buddy_outfit", "buddy_move" -> {
                    String call = BuddyBoard.call(act);
                    if (call == null) return fail("그건 나한테 없어.", "");
                    return new BuddyVoice.Outcome(BuddyBoard.send(call) ? "" : "홈 화면에 가면 바로 할게!", false, null);
                }
                default -> { /* the phone's own actions, below */ }
            }
            String name = switch (tool) {
                case "alarm" -> DeviceActions.ALARM; case "timer" -> DeviceActions.TIMER; case "navigate" -> DeviceActions.NAVIGATE;
                case "media" -> DeviceActions.MEDIA; case "torch" -> DeviceActions.TORCH; case "settings" -> DeviceActions.SETTINGS;
                case "show_alarms" -> DeviceActions.SHOW_ALARMS; case "rotation" -> DeviceActions.ROTATION; default -> "";
            };
            if (name.isEmpty()) return fail("그건 아직 내가 못 해.", "");
            // "음악 꺼/그만/멈춰" while 퍼레's own made music plays: that music stops.
            if (DeviceActions.MEDIA.equals(name) && LyriaPlayer.on() && !"play".equals(act.optString("command")) && !"next".equals(act.optString("command"))) { LyriaPlayer.stopIfPlaying(); return said(""); }
            JSONObject args = new JSONObject(act.toString()); args.remove("tool");
            if (DeviceActions.ALARM.equals(name) || DeviceActions.TIMER.equals(name)) {
                args.put("confirmed", true);
                // A time or a length the user said themselves is set at once and read back as it is set (준: "퍼레의 판단력");
                // only a guessed one waits for a yes: none said, another than said, or an hour without 오전·오후 (7 or 19).
                // Words that answer 퍼레's own read-back have heard the half of the day already.
                if (DeviceActions.stated(tool, args, heard) && (DeviceActions.TIMER.equals(name) || answers || !DeviceActions.halfDayUnsaid(args.optInt("hour"), heard))) heard = "네";
            }
            DeviceActions.Action action = DeviceActions.parse(name, args, heard == null ? "" : heard, java.time.ZonedDateTime.now());
            JSONObject r = DeviceActionRunner.run(context, action, overlay);
            if ("needs_confirmation".equals(r.optString("outcome")))
                return new BuddyVoice.Outcome(action.readback + (DeviceActions.ALARM.equals(name) ? "에 알람 맞출까?" : " 타이머 시작할까?"), false, act);
            if (!r.optBoolean("ok")) return fail(r.optString("say", "잘 안 됐어."), "");
            if (DeviceActions.ALARM.equals(name)) return new BuddyVoice.Outcome(action.readback + "에 알람 맞췄어!", false, null);
            if (DeviceActions.TIMER.equals(name)) return new BuddyVoice.Outcome(action.readback + " 타이머 시작!", false, null);
            // 준: "내 휴대폰 가로모드 세로모드 고정 바꾸는게 안돼"
            if (DeviceActions.ROTATION.equals(name)) { String m = r.optString("readback"); return new BuddyVoice.Outcome("auto".equals(m) ? "자동 회전 켰어!" : "landscape".equals(m) ? "가로로 고정했어!" : "세로로 고정했어!", false, null); }
            boolean leaves = DeviceActionRunner.started(r.optString("route")) && (DeviceActions.NAVIGATE.equals(name) || DeviceActions.SETTINGS.equals(name) || DeviceActions.SHOW_ALARMS.equals(name));
            return new BuddyVoice.Outcome("notification".equals(r.optString("outcome")) ? r.optString("say") : "", leaves, null);
        } catch (IllegalArgumentException unclear) { return fail(unclear.getMessage(), ""); }
        catch (Exception failed) { return fail("잘 안 됐어. 한 번만 다시 말해 줘.", ""); }
    }
    /** The phone's geocoder (swapped in tests). */
    static java.util.function.BiFunction<Context, String, java.util.List<dev.jun.gyeot.core.NaverPlaces.Place>> geocoder = PlaceLocator::geocode;
    /** How long a spoken destination waits for the geocoder: past it, Naver Map's own search finds the place (arriveThenStart). */
    static final long GEOCODE_MS = 1_500;
    /** The geocoder's places for the name, or null when it did not answer in GEOCODE_MS (it goes to the network: 15 s seen). */
    private static java.util.List<dev.jun.gyeot.core.NaverPlaces.Place> geocodeSoon(Context context, String text) {
        java.util.concurrent.FutureTask<java.util.List<dev.jun.gyeot.core.NaverPlaces.Place>> asked = new java.util.concurrent.FutureTask<>(() -> geocoder.apply(context, text));
        Thread worker = new Thread(asked, "geocode"); worker.setDaemon(true); worker.start();
        try { return asked.get(GEOCODE_MS, java.util.concurrent.TimeUnit.MILLISECONDS); }
        catch (Exception slow) { asked.cancel(true); return null; }
    }
    /**
     * 길안내 as the edge assistant does it (준: "우리앱에 네비게이션 설정해놓은것을 퍼레가 모르고 있어"): a saved place (내비게이션 →
     * 자주 가는 곳, with its own way of travel and stops) at once; an address by the phone's geocoder; a place by 네이버 지역 검색
     * (the saved key), navigation started on the one it is sure of; the maps app's own search otherwise. The way of travel is the
     * one said, else the app's setting; Naver Map's 안내 시작 is pressed when 폰 조작 allows it. Network: never on the main thread.
     */
    private static BuddyVoice.Outcome navigate(Context context, JSONObject act, boolean overlay) throws Exception {
        AppStore store = ((GyeotApp) context.getApplicationContext()).store();
        String destination = dev.jun.gyeot.core.VoiceWords.placeOnly(DeviceActions.destination(act)), said = act.optString("mode").strip();
        String mode = dev.jun.gyeot.core.NaverPlaces.mode(said.isEmpty() ? store.navigationMode() : said);
        DeviceActions.Action action; dev.jun.gyeot.core.NaverPlaces.Place place = null;
        java.util.List<dev.jun.gyeot.core.SavedPlaces.Saved> all = store.savedPlaces();
        // A saved place the user never said (준: "사천역 간이역 가자를 사천집 가자로 알아들어"): the place they named instead.
        String named = dev.jun.gyeot.core.VoiceWords.heardPlace(destination, HEARD.get(), all);
        if (named != null && !named.equals(destination)) { store.phoneLog("  · 퍼레 · 길안내 ‘" + destination + "’ → 들은 말은 ‘" + named + "’이라 자주 가는 곳이 아님"); destination = named; }
        dev.jun.gyeot.core.SavedPlaces.Saved saved = dev.jun.gyeot.core.SavedPlaces.match(destination, all);
        // 홈 · 홈 화면 · 바탕화면 is the launcher, never a place to drive to (준's "홈으로 가 줘" started guidance to ‘홈’), unless a
        // saved place is called that.
        if (saved == null && dev.jun.gyeot.core.VoiceWords.homeScreen(destination)) {
            store.phoneLog("  · 퍼레 · 길안내 ‘" + destination + "’ → 길이 아니라 홈 화면");
            BuddyVoice.Outcome home = phoneKey(context, "home", overlay);
            return MISS.get() != null ? home : said("홈 화면으로 갔어.");
        }
        store.phoneLog("  · 퍼레 · 길안내 ‘" + destination + "’ → " + (saved != null ? "자주 가는 곳 " + (saved.name().isEmpty() ? saved.address() : saved.name()) : "자주 가는 곳 아님 (저장 " + all.size() + "곳)"));
        // 집·회사 not saved yet: not a map search for the word 집 (준: "집으로 가자니깐 엉뚱한 걸 여는데?"), but where it is saved.
        if (saved == null && dev.jun.gyeot.core.SavedPlaces.own(destination)) {
            Intent add = new Intent(context, NavigationActivity.class).putExtra(NavigationActivity.ADD, destination.replaceAll("(으로|로|에|까지)$", "")).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
            DeviceActionRunner.start(context, add, overlay);
            return fail("‘" + destination + "’이 어딘지 아직 몰라. 여기 저장해 주면 다음부턴 바로 안내할게!", "place:" + destination.replaceAll("(으로|로|에|까지)$", ""));
        }
        if (saved != null) {
            place = saved.place();
            action = DeviceActions.navigateTo(place, said.isEmpty() && !saved.mode().isEmpty() ? saved.mode() : mode, saved.via());
        } else if (dev.jun.gyeot.core.NaverPlaces.address(destination)) {
            java.util.List<dev.jun.gyeot.core.NaverPlaces.Place> found = geocodeSoon(context, destination);
            if (found == null) store.phoneLog("  · 퍼레 · 길안내 ‘" + destination + "’ · 지도 위치가 " + GEOCODE_MS / 1000.0 + "초 안에 안 옴 · 지도 검색으로");
            if (found == null || found.isEmpty()) action = DeviceActions.search(destination, true);
            else { place = new dev.jun.gyeot.core.NaverPlaces.Place(destination, found.get(0).address(), found.get(0).lat(), found.get(0).lng()); action = DeviceActions.navigateTo(place, mode); }
        } else {
            java.util.List<dev.jun.gyeot.core.NaverPlaces.Place> found = java.util.List.of();
            NaverPlacesClient.Key key = NaverPlacesClient.key(store);
            if (key != null) try {
                found = NaverPlacesClient.search(key, destination, null);
                for (String shorter : dev.jun.gyeot.core.NaverPlaces.shorter(destination)) { if (!found.isEmpty()) break; found = NaverPlacesClient.search(key, shorter, null); }
            } catch (Exception unreachable) { found = java.util.List.of(); }
            place = dev.jun.gyeot.core.NaverPlaces.sure(destination, found);
            // No 지역 검색 key, or no sure place in it: the phone's geocoder, its answer taken only when its name is the one said.
            String how = key == null ? "지역 검색 키 없음" : "지역 검색 " + found.size() + "곳" + (place == null ? "에서 못 고름" : "");
            if (place == null) {
                java.util.List<dev.jun.gyeot.core.NaverPlaces.Place> located = geocodeSoon(context, destination);
                if (located == null) how += " · 지도 위치가 " + GEOCODE_MS / 1000.0 + "초 안에 안 옴";
                else place = dev.jun.gyeot.core.NaverPlaces.named(destination, located);
                if (place != null) how += " · 지도 위치 ‘" + place.name() + "’";
            }
            store.phoneLog("  · 퍼레 · 길안내 ‘" + destination + "’ · " + how + (place == null ? " · 지도 검색으로" : ""));
            action = place != null ? DeviceActions.navigateTo(place, mode) : DeviceActions.search(destination, true);
        }
        DayLogs.placeHint(place);
        JSONObject r = DeviceActionRunner.run(context, action, overlay);
        if (!r.optBoolean("ok")) return fail(r.optString("say", "지도를 못 열었어."), "");
        // Only Naver Map's search opened (no coordinates): its place for the name said, 도착, then 안내시작, as a finger would.
        if (place == null && "네이버 지도".equals(r.optString("app")) && "search".equals(r.optString("outcome"))) DeviceActionRunner.arriveThenStart(context, destination);
        // 안내 시작 is pressed by the runner (DeviceActionRunner.pressStart); said when 폰 조작 is not on to do it.
        boolean naver = "네이버 지도".equals(r.optString("app")), guided = "navigation".equals(r.optString("outcome")) || "route".equals(r.optString("outcome")) && !"public".equals(mode);
        if (naver && guided && store.pressNavigationStart() && !PhoneService.connected() && !"notification".equals(r.optString("outcome")))
            return new BuddyVoice.Outcome("‘들퍼레 폰 조작’을 켜 두면 안내 시작도 내가 눌러 줄게.", DeviceActionRunner.started(r.optString("route")), null);
        if ("notification".equals(r.optString("outcome"))) return new BuddyVoice.Outcome(r.optString("say"), false, null);
        return new BuddyVoice.Outcome("", DeviceActionRunner.started(r.optString("route")), null);
    }
    /**
     * A quick setting switched (준: "휴대폰 절전모드로 전환 같은거 수행을 못해", "다크모드 절전모드 이런 것 가능하게", "휴대폰 다크모드로
     * 바꾸는게 안돼"): from the phone's quick panel with 들퍼레 폰 조작 (DeviceActionRunner.quick, waited for: the brains call this
     * off the main thread), dark mode from 디스플레이 settings when the panel has no tile. 퍼레 already said "켤게!": done in the
     * panel says nothing more, already so or done elsewhere says so, and not done says why with the one tap forward (접근성의
     * 폰 조작, 디스플레이 settings).
     */
    private static BuddyVoice.Outcome phoneSetting(Context context, JSONObject act, boolean overlay) {
        DeviceActions.Action action;
        try { action = DeviceActions.quick(act.optString("setting"), act.has("on") ? act.optBoolean("on") : null); }
        catch (IllegalArgumentException unknown) { return fail("어떤 설정인지 모르겠어.", ""); }
        JSONObject r = DeviceActionRunner.quick(context, action, overlay, "퍼레 · ");
        String said = r.optString("casual", r.optString("say"));
        if (!r.optBoolean("ok")) return fail(said, r.optString("fix"));
        String how = r.optString("outcome");
        return new BuddyVoice.Outcome(dev.jun.gyeot.core.QuickToggles.PANEL.equals(how) && r.has("state") || "started".equals(how) ? "" : said, false, null);
    }
    // ── apps their own way (준: "4번" — 앱이 열어 둔 공식 길로): share, a text, the dialer, the camera, a new event, a page ──
    private static final String[][] SENDERS = {{"com.kakao.talk", "카카오톡", "카톡", "kakaotalk", "kakao"}, {"jp.naver.line.android", "라인", "line"},
        {"org.telegram.messenger", "텔레그램", "telegram"}, {"com.instagram.android", "인스타그램", "인스타", "instagram"}, {"com.facebook.orca", "메신저", "messenger"}};
    /** The package for an app as said (the common messengers by their names, else any app on the phone); null when none. */
    private static String packageFor(Context context, String app) {
        String k = appKey(app).replaceAll("(으로|로|에서|에게|한테)$", "");
        if (k.isEmpty()) return null;
        for (String[] s : SENDERS) for (int i = 1; i < s.length; i++) if (k.equals(s[i]) || k.contains(s[i])) return s[0];
        LauncherActivityInfo info = findApp(context, app); return info == null ? null : info.getComponentName().getPackageName();
    }
    private static Intent task(Intent i) { return i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK); }
    /** Text to someone through an app (KakaoTalk's own share: the user picks the friend), or Android's share sheet. */
    private static BuddyVoice.Outcome share(Context context, JSONObject act, boolean overlay) {
        String text = act.optString("text").strip(), app = act.optString("app").strip();
        if (text.isEmpty()) return fail("보낼 말을 같이 알려 줘.", "");
        Intent send = new Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT, text);
        String pkg = app.isEmpty() ? null : packageFor(context, app);
        if (!app.isEmpty() && pkg == null) return fail("'" + app + "' 앱이 이 휴대폰에 없어.", "store:" + app);
        if (pkg != null) { send.setPackage(pkg); if (send.resolveActivity(context.getPackageManager()) == null) return fail("그 앱으로는 보낼 수가 없어.", ""); }
        Intent go = task(pkg != null ? send : Intent.createChooser(send, "보낼 곳"));
        String route = DeviceActionRunner.start(context, go, overlay);
        if (DeviceActionRunner.started(route)) verify(context, pkg, "share " + app, app.isEmpty() ? null : app);
        return started(context, route, "", true);
    }
    /** The number for a name in the user's contacts (with the contacts permission), or null. Off the main thread. */
    static String numberOf(Context context, String who) {
        if (who == null || who.isBlank() || context.checkSelfPermission(android.Manifest.permission.READ_CONTACTS) != android.content.pm.PackageManager.PERMISSION_GRANTED) return null;
        android.net.Uri uri = android.net.Uri.withAppendedPath(android.provider.ContactsContract.CommonDataKinds.Phone.CONTENT_FILTER_URI, android.net.Uri.encode(who.strip().replaceAll("(한테|에게|께)$", "")));
        try (android.database.Cursor c = context.getContentResolver().query(uri, new String[]{android.provider.ContactsContract.CommonDataKinds.Phone.NUMBER}, null, null,
                android.provider.ContactsContract.CommonDataKinds.Phone.IS_SUPER_PRIMARY + " DESC")) {
            if (c != null && c.moveToFirst()) return c.getString(0);
        } catch (RuntimeException unreadable) { /* none */ }
        return null;
    }
    private static String number(Context context, JSONObject act) {
        String n = act.optString("number").replaceAll("[^0-9+]", "");
        return n.length() >= 3 ? n : numberOf(context, act.optString("who"));
    }
    /** A text message written in the phone's messages app (the user presses send). */
    private static BuddyVoice.Outcome message(Context context, JSONObject act, boolean overlay) {
        String who = act.optString("who").strip(), n = number(context, act), text = act.optString("text").strip();
        Intent sms = task(new Intent(Intent.ACTION_SENDTO, android.net.Uri.parse("smsto:" + (n == null ? "" : n))).putExtra("sms_body", text));
        if (sms.resolveActivity(context.getPackageManager()) == null) return fail("문자 앱을 못 찾았어.", "");
        if (n == null && !who.isEmpty()) note("‘" + who + "’ 번호를 몰라서 받는 사람은 비워 뒀어요", context.checkSelfPermission(android.Manifest.permission.READ_CONTACTS) == android.content.pm.PackageManager.PERMISSION_GRANTED ? "" : "contacts");
        BuddyVoice.Outcome o = started(context, DeviceActionRunner.start(context, sms, overlay), "", true);
        return n == null && !who.isEmpty() && o.say().isEmpty() ? new BuddyVoice.Outcome("‘" + who + "’ 번호를 몰라서 받는 사람은 비워 뒀어. 골라 줘!", o.leaves(), null) : o;
    }
    /**
     * How a call asked in 준's checked voice is placed once the dialer shows the number: 폰 조작 presses its call button
     * (PhoneService.pressCall). No 전화 권한 (CALL_PHONE): with it 0.4.748 was refused at install as a phishing app (core/DialCall).
     * Answers null once the call is on its way, else why. Off the main thread (it waits for the press); tests put their own.
     */
    interface Caller { String call(Context context, String number); }
    static Caller caller = (context, number) -> {
        if (android.os.Looper.myLooper() == android.os.Looper.getMainLooper()) return "기다릴 수 없는 곳에서 불려 누르지 않았어요";
        String pkg = dialerPackage(context);
        if (pkg == null) return "기본 전화 앱을 찾지 못했어요";
        java.util.concurrent.CountDownLatch over = new java.util.concurrent.CountDownLatch(1);
        String[] why = {"전화 앱이 답하지 않았어요"};
        new android.os.Handler(android.os.Looper.getMainLooper()).post(() -> PhoneService.pressCall(pkg, number, 8_000, w -> { why[0] = w; over.countDown(); }));
        try {
            if (!over.await(11, java.util.concurrent.TimeUnit.SECONDS)) return "전화 앱이 11초 안에 답하지 않았어요";
        } catch (InterruptedException stopped) { Thread.currentThread().interrupt(); return "멈췄어요"; }
        return why[0];
    };
    /** The phone's dialer: the default one (no permission needed to ask), else what opens a tel: number. */
    static String dialerPackage(Context context) {
        android.telecom.TelecomManager telecom = context.getSystemService(android.telecom.TelecomManager.class);
        String pkg = telecom == null ? null : telecom.getDefaultDialerPackage();
        if (pkg != null && !pkg.isEmpty()) return pkg;
        android.content.pm.ResolveInfo r = context.getPackageManager().resolveActivity(new Intent(Intent.ACTION_DIAL, android.net.Uri.parse("tel:")), 0);
        return r == null || r.activityInfo == null || "android".equals(r.activityInfo.packageName) ? null : r.activityInfo.packageName;
    }
    /**
     * The dialer with the number in (퍼레 never calls by itself: the user presses call), or, asked in 준's checked voice (OWNER,
     * 음성조작's 내 목소리만 듣기) with the number known, its call button pressed by 폰 조작 once it shows that number.
     */
    private static BuddyVoice.Outcome call(Context context, JSONObject act, boolean overlay) {
        String who = act.optString("who").strip(), n = number(context, act);
        Intent dial = task(new Intent(Intent.ACTION_DIAL, android.net.Uri.parse("tel:" + (n == null ? "" : android.net.Uri.encode(n)))));
        if (dial.resolveActivity(context.getPackageManager()) == null) return fail("전화 앱을 못 찾았어.", "");
        boolean allowed = context.checkSelfPermission(android.Manifest.permission.READ_CONTACTS) == android.content.pm.PackageManager.PERMISSION_GRANTED;
        if (n == null && !who.isEmpty()) note("‘" + who + "’ 번호를 몰라서 전화 앱만 열었어요", allowed ? "" : "contacts");
        BuddyVoice.Outcome o = started(context, DeviceActionRunner.start(context, dial, overlay), "", true);
        if (!o.say().isEmpty()) return o;
        if (Boolean.TRUE.equals(OWNER.get()) && n != null) {
            AppStore store = ((GyeotApp) context.getApplicationContext()).store();
            String why = caller.call(context, n);
            if (why == null) {
                store.phoneLog("  · 음성조작 · 내 목소리라 바로 전화 걸음 · " + (who.isEmpty() ? "번호" : who));
                return new BuddyVoice.Outcome((who.isEmpty() ? n : who) + "에게 전화 걸었어.", true, null);
            }
            store.phoneLog("  · 음성조작 · 전화 앱의 통화를 누르지 못함 · " + why);
            boolean off = !PhoneService.connected();
            if (off) note("접근성에서 폰 조작이 꺼져 있어서 번호만 눌러 놨어요", "accessibility");
            return new BuddyVoice.Outcome((who.isEmpty() ? "" : who + " ") + "번호 눌러 놨어, 통화만 눌러 줘."
                + (off ? " 접근성에서 ‘" + dev.jun.gyeot.core.Brand.NAME + " 폰 조작’을 켜 두면 바로 걸게!" : " 통화 버튼을 못 눌렀어."), o.leaves(), null);
        }
        return new BuddyVoice.Outcome(n != null ? (who.isEmpty() ? "" : who + " 번호 눌러 놨어, 통화만 눌러 줘!") : who.isEmpty() ? "" : "‘" + who + "’ 번호를 몰라서 전화 앱만 열었어." + (allowed ? "" : " 연락처를 허용해 주면 바로 찾아 줄게."), o.leaves(), null);
    }
    /** The camera: a photo, a selfie (front camera) or a video. */
    private static BuddyVoice.Outcome camera(Context context, JSONObject act, boolean overlay) {
        String mode = act.optString("mode", "photo");
        Intent cam = task(new Intent("video".equals(mode) ? android.provider.MediaStore.INTENT_ACTION_VIDEO_CAMERA : android.provider.MediaStore.INTENT_ACTION_STILL_IMAGE_CAMERA));
        if ("selfie".equals(mode)) cam.putExtra("android.intent.extras.CAMERA_FACING", 1).putExtra("android.intent.extras.LENS_FACING_FRONT", 1).putExtra("android.intent.extra.USE_FRONT_CAMERA", true);
        if (cam.resolveActivity(context.getPackageManager()) == null) return fail("카메라 앱을 못 찾았어.", "");
        return started(context, DeviceActionRunner.start(context, cam, overlay), "", true);
    }
    /** A new event in the calendar app, filled in (the user saves it): its name, day, time, length and place. */
    private static BuddyVoice.Outcome calendarAdd(Context context, JSONObject act, boolean overlay) {
        String title = act.optString("title").strip();
        if (title.isEmpty()) return fail("일정 이름을 알려 줘.", "");
        java.time.ZoneId zone = java.time.ZoneId.systemDefault(); java.time.LocalDate today = java.time.LocalDate.now(zone);
        String d = act.optString("date").strip().toLowerCase(Locale.ROOT);
        java.time.LocalDate day = d.isEmpty() || d.equals("today") || d.equals("오늘") ? today : d.equals("tomorrow") || d.equals("내일") ? today.plusDays(1) : d.equals("모레") ? today.plusDays(2) : null;
        if (day == null) try { day = java.time.LocalDate.parse(d); } catch (RuntimeException unclear) { day = BuddyTricks.day(d, today); if (day == null) day = today; }
        // A year the brain guessed wrong (2024-11-27 said "tomorrow" in 2026): the same day this year, or next year once past.
        if (day.isBefore(today)) { day = day.withYear(today.getYear()); if (day.isBefore(today)) day = day.plusYears(1); }
        boolean timed = act.has("hour");
        java.time.ZonedDateTime begin = timed ? java.time.ZonedDateTime.of(day, java.time.LocalTime.of(Math.max(0, Math.min(23, act.optInt("hour"))), Math.max(0, Math.min(59, act.optInt("minute")))), zone) : day.atStartOfDay(zone);
        if (timed && d.isEmpty() && begin.isBefore(java.time.ZonedDateTime.now(zone))) begin = begin.plusDays(1);
        long start = begin.toInstant().toEpochMilli(), end = timed ? start + Math.max(10, act.optInt("minutes", 60)) * 60_000L : begin.plusDays(1).toInstant().toEpochMilli();
        Intent add = PhoneCalendar.insert(title, start, end, !timed, act.optString("place"), "");
        if (add.resolveActivity(context.getPackageManager()) == null) return fail("캘린더 앱을 못 찾았어.", "");
        BuddyVoice.Outcome o = started(context, DeviceActionRunner.start(context, add, overlay), "", true);
        return o.say().isEmpty() ? new BuddyVoice.Outcome("‘" + title + "’ 일정 채워 놨어, 저장만 눌러 줘!", o.leaves(), null) : o;
    }
    /** A web page (https or http, as the AI browser opens either), as said ("네이버", "naver.com" …); never a look-alike or an installer link. */
    private static BuddyVoice.Outcome openUrl(Context context, JSONObject act, boolean overlay) {
        String url = act.optString("url").strip();
        if (url.matches("(?i)^[a-z0-9.-]+\\.[a-z]{2,}(?::\\d+)?(/.*)?$")) url = "https://" + url;
        if (!url.matches("(?i)^https?://\\S+$")) return fail("그 주소는 열 수가 없어. http나 https 웹 주소로 말해 줘.", "");
        String why = dev.jun.gyeot.core.SecurityLink.openRefusal(url);
        if (!why.isEmpty()) return fail(why + "라서 열지 않았어. 믿을 수 있는 주소면 직접 열어 줘.", "");
        Intent view = task(new Intent(Intent.ACTION_VIEW, android.net.Uri.parse(url)));
        // The browser said with it ("크롬에서 …"): that one, when it is on this phone; else the phone's own.
        String browser = act.optString("browser").strip(), note = "";
        if (!browser.isEmpty()) {
            Intent in = new Intent(view).setPackage(browser);
            if (in.resolveActivity(context.getPackageManager()) != null) view = in;
            else note = dev.jun.gyeot.core.WebSites.browserName(browser) + "이 없어서 기본 브라우저로 열었어.";
        }
        if (view.resolveActivity(context.getPackageManager()) == null) return fail("브라우저를 못 찾았어.", "");
        String site = act.optString("site").strip();
        if (!site.isEmpty() && context.getApplicationContext() instanceof GyeotApp app)
            app.store().phoneLog("  · 사이트 ‘" + site + "’ → " + (dev.jun.gyeot.core.WebSites.searched(url) ? "첫 검색 결과로" : android.net.Uri.parse(url).getHost()) + (browser.isEmpty() ? "" : " · " + dev.jun.gyeot.core.WebSites.browserName(browser)));
        return saying(context, DeviceActionRunner.start(context, view, overlay), note);
    }
    /** The channel a voice opened last (youtube_channel), for "최신 영상 틀어 줘" soon after (youtube_latest), and when. */
    record Opened(String id, String path, String title, long at) {}
    static volatile Opened lastChannel;
    /** How long after a channel opened "최신 영상 틀어 줘" means its newest video. */
    static final long CHANNEL_MS = 10 * 60_000L;
    static Opened channelLately() { Opened o = lastChannel; return o != null && System.currentTimeMillis() - o.at() < CHANNEL_MS ? o : null; }
    private static final String YOUTUBE = "com.google.android.youtube";
    /** YouTube's channel search (swapped in tests: no network). */
    static java.util.function.Function<String, java.util.List<dev.jun.gyeot.core.MyTube.Channel>> channelSearch = name -> MyTubeClient.channels(name, new java.util.concurrent.atomic.AtomicReference<>());
    /** A YouTube address in the YouTube app when it is on the phone, else wherever it opens. */
    private static Intent youtube(Context context, String url) {
        Intent view = task(new Intent(Intent.ACTION_VIEW, android.net.Uri.parse(url)));
        Intent app = new Intent(view).setPackage(YOUTUBE);
        return app.resolveActivity(context.getPackageManager()) != null ? app : view;
    }
    /**
     * A YouTube channel by its name (2026-12-06 11:32 기록: "백원자 채널 가죠", "배그원자 채널 들어가 줘" ignored, a phone job of 23
     * seconds for the third): YouTube's own channel search (MyTubeClient.channels, no login: only the name is sent), its first
     * channel opened in the YouTube app; none found, YouTube's search for the name. Off the main thread only (network).
     */
    private static BuddyVoice.Outcome youtubeChannel(Context context, String name, boolean overlay) {
        if (name.isEmpty()) return fail("어느 채널인지 다시 말해 줘.", "");
        if (android.os.Looper.myLooper() == android.os.Looper.getMainLooper()) {
            new Thread(() -> youtubeChannel(context, name, overlay), "youtube-channel").start();
            return said("‘" + name + "’ 채널 찾을게.");
        }
        java.util.List<dev.jun.gyeot.core.MyTube.Channel> found = channelSearch.apply(name);
        AppStore store = ((GyeotApp) context.getApplicationContext()).store();
        if (found.isEmpty()) {
            store.phoneLog("  · 유튜브 채널 ‘" + name + "’ 못 찾음 · 유튜브 검색으로");
            Intent search = youtube(context, "https://www.youtube.com/results?search_query=" + android.net.Uri.encode(name));
            return saying(context, DeviceActionRunner.start(context, search, overlay), "‘" + name + "’ 채널은 못 찾아서 유튜브 검색을 열었어.");
        }
        dev.jun.gyeot.core.MyTube.Channel c = found.get(0);
        String path = c.path().startsWith("/") ? c.path() : "/channel/" + c.id();
        store.phoneLog("  · 유튜브 채널 ‘" + name + "’ → ‘" + c.title() + "’" + (found.size() > 1 ? " (" + found.size() + "개 중 첫째)" : ""));
        String route = DeviceActionRunner.start(context, youtube(context, "https://www.youtube.com" + path), overlay);
        if (DeviceActionRunner.started(route)) lastChannel = new Opened(c.id(), path, c.title(), System.currentTimeMillis());
        return saying(context, route, "‘" + c.title() + "’ 채널 열었어.");
    }
    /** The newest video (not a broadcast) of the channel a voice opened in the last ten minutes, played in YouTube. */
    private static BuddyVoice.Outcome youtubeLatest(Context context, boolean overlay) {
        Opened o = channelLately();
        if (o == null) return fail("어느 채널인지 몰라서 못 틀었어.", "");
        if (android.os.Looper.myLooper() == android.os.Looper.getMainLooper()) {
            new Thread(() -> youtubeLatest(context, overlay), "youtube-latest").start();
            return said("‘" + o.title() + "’ 최신 영상 틀게.");
        }
        java.util.List<dev.jun.gyeot.core.MyTube.Video> videos;
        try { videos = MyTubeClient.channelVideos(o.path(), new java.util.concurrent.atomic.AtomicReference<>()); }
        catch (Exception unreadable) { return fail("‘" + o.title() + "’ 채널 영상을 못 읽었어.", ""); }
        dev.jun.gyeot.core.MyTube.Video newest = null;
        for (dev.jun.gyeot.core.MyTube.Video v : videos) if (!v.live()) { newest = v; break; }
        if (newest == null && !videos.isEmpty()) newest = videos.get(0);
        if (newest == null) return fail("‘" + o.title() + "’ 채널에 영상이 없어.", "");
        ((GyeotApp) context.getApplicationContext()).store().phoneLog("  · 유튜브 ‘" + o.title() + "’ 최신 영상 ‘" + newest.title() + "’");
        String route = DeviceActionRunner.start(context, youtube(context, "https://www.youtube.com/watch?v=" + newest.id()), overlay);
        return saying(context, route, "‘" + newest.title() + "’ 틀었어.");
    }

    // ── more of the apps' own ways (2026-11-26): the clock's timers, a day in the calendar, a memo, a recorder, an app's info,
    //    the downloads, the gallery, a person's card, a sum, a mail, a translator; each tells what is missing and how to get it ──
    private static BuddyVoice.Outcome said(String words) { return new BuddyVoice.Outcome(words == null ? "" : words, false, null); }
    /**
     * A screen of this app (AppNavigator: it answers once the screen is seen, or with the tap-to-open notice when Android would
     * not start it now), waited for off the main thread; on the main thread it is only asked for.
     */
    private static BuddyVoice.Outcome selfOpen(Context context, String id, boolean overlay) {
        String key = id == null ? "" : id.strip().toLowerCase(Locale.ROOT);
        if (!key.isEmpty() && dev.jun.gyeot.core.SelfControl.byId(key) == null) {
            // 음성조작's short tool line names no IDs: a model may send the screen's name (메타 레이더), read as a spoken open.
            dev.jun.gyeot.core.SelfControl.Destination named = dev.jun.gyeot.core.SelfControl.openSaid("들퍼레 " + id.strip() + " 열어줘", false);
            if (named != null) key = named.id();
        }
        String label = dev.jun.gyeot.core.SelfControl.label(key);
        if (label.isEmpty()) label = key.isEmpty() ? "화면" : key;
        Intent intent = switch (key) {
            case "radar" -> new Intent(context, MetaRadarActivity.class);
            case "security" -> new Intent(context, PhoneSecurityActivity.class);
            case "board" -> new Intent(context, SchoolActivity.class);
            case "lab" -> new Intent(context, LabActivity.class);
            case "browser" -> new Intent(context, BrowserActivity.class);
            case "mytube" -> new Intent(context, MyTubeActivity.class);
            case "pages" -> new Intent(context, PagesActivity.class);
            case "project" -> new Intent(context, PagesActivity.class).putExtra(PagesActivity.SECTION, 1);
            case "phone" -> new Intent(context, FileExplorerActivity.class);
            case "decor" -> new Intent(context, DecorActivity.class);
            case "navigation" -> new Intent(context, NavigationActivity.class);
            case "notices" -> new Intent(context, NoticeActivity.class);
            case "search" -> new Intent(context, SearchActivity.class);
            case "schedules" -> new Intent(context, MainActivity.class).putExtra(MainActivity.SCHEDULES, true);
            case "work" -> new Intent(context, MainActivity.class).putExtra(MainNavigation.TARGET, "work").putExtra("tab", 3);
            case "chat" -> new Intent(context, MainActivity.class).putExtra(MainNavigation.TARGET, "chat");
            case "voice" -> new Intent(context, MainActivity.class).putExtra(MainNavigation.TARGET, "voice").putExtra("tab", 0);
            case "gallery" -> new Intent(context, MainActivity.class).putExtra(MainNavigation.TARGET, "gallery").putExtra("tab", 4);
            case "settings" -> new Intent(context, MainActivity.class).putExtra(MainNavigation.TARGET, "settings").putExtra("tab", 2);
            default -> null;
        };
        if (intent == null) return fail("‘" + label + "’ 화면은 열 수 없어요.", "");
        intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_REORDER_TO_FRONT | Intent.FLAG_ACTIVITY_SINGLE_TOP);
        String route = DeviceActionRunner.start(context, intent, overlay);
        return started(context, route, label + " 열었어요.", true);
    }
    private static BuddyVoice.Outcome ownScreen(Context context, String screen, boolean overlay) {
        String label = dev.jun.gyeot.core.AppNavigation.label(screen);
        java.util.concurrent.CompletableFuture<JSONObject> shown = new java.util.concurrent.CompletableFuture<>();
        AppNavigator.open(context, screen, overlay, () -> true, shown::complete);
        if (android.os.Looper.myLooper() == android.os.Looper.getMainLooper()) return new BuddyVoice.Outcome(label + " 열게.", true, null);
        JSONObject r;
        try { r = shown.get(14, java.util.concurrent.TimeUnit.SECONDS); }
        catch (Exception slow) { return fail(label + " 화면이 뜨는지 확인하지 못했어.", ""); }
        if (r.optBoolean("ok")) return new BuddyVoice.Outcome(label + " 열었어.", true, null);
        if (r.optBoolean("tap_to_open")) return fail(label + " 화면은 알림을 눌러서 열어 줘. 지금은 안드로이드가 바로 못 열게 했어.", "");
        return fail(r.optString("error", label + " 화면을 못 열었어."), "");
    }
    /**
     * An app closed (core/AppClose; 준: "유튜브랑 유튜브뮤직을 구분 못하고", "유튜브가 파업창으로 띄워져있는걸 인식못해 종료도
     * 못시켜"): the app named told apart (유튜브 뮤직 is not 유튜브) and only its own sound paused, its picture-in-picture window
     * closed where it floats, the home screen only when it is the app in front. No name: a floating window is what is closed,
     * else what plays and home, as before. Off the main thread it waits for the window to be gone (on it, only begun).
     */
    private static BuddyVoice.Outcome closeApp(Context context, JSONObject act, boolean overlay) {
        String name = act.optString("app").strip();
        String pkg = appPackage(context, name);
        String label = pkg.isEmpty() ? "" : MediaNow.label(context, pkg);
        PhoneService.Pip pip = PhoneService.pip();
        boolean sees = PhoneService.sees();
        dev.jun.gyeot.core.AppClose.Screen screen = new dev.jun.gyeot.core.AppClose.Screen(sees ? PhoneService.frontApp() : "", pip == null ? null : pip.pkg(), pip == null ? null : pip.title(), sees);
        dev.jun.gyeot.core.AppClose.Plan plan = dev.jun.gyeot.core.AppClose.plan(name, pkg, label, screen);
        Boolean paused = false;   // null: its sound could not be seen (no notification access)
        if (plan.pause() != null && plan.pause().isEmpty()) {
            try {
                DeviceActions.Action pause = DeviceActions.parse(DeviceActions.MEDIA, new JSONObject().put("command", "pause"), "", java.time.ZonedDateTime.now());
                paused = DeviceActionRunner.run(context, pause, overlay).optBoolean("ok");
            } catch (Exception nothingPlaying) { /* nothing to stop */ }
        } else if (plan.pause() != null) paused = MediaNow.pauseOnly(context, plan.pause());
        // The app's own background music only when it is named: "닫아 줘" closes the app in front, nothing else that plays.
        if (name.contains("음악") || name.contains("배경")) LyriaPlayer.stopIfPlaying();
        String why = null;
        if (plan.pip()) {
            String whose = pkg.isEmpty() || dev.jun.gyeot.core.AppClose.meansPip(name) ? "" : pkg;
            String[] got = {null};
            java.util.concurrent.CountDownLatch done = new java.util.concurrent.CountDownLatch(1);
            Runnable go = () -> PhoneService.closePip(whose, label, w -> { got[0] = w; done.countDown(); });
            if (android.os.Looper.myLooper() == android.os.Looper.getMainLooper()) go.run();
            else {
                new android.os.Handler(android.os.Looper.getMainLooper()).post(go);
                try { if (!done.await(8, java.util.concurrent.TimeUnit.SECONDS)) got[0] = "8초 안에 끝나지 않았어요"; } catch (InterruptedException stopped) { Thread.currentThread().interrupt(); }
            }
            why = got[0];   // null: begun on the main thread, not known yet (the brain's "끌게!" says it)
        }
        if (plan.home() && !PhoneService.home()) {
            Intent home = new Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_HOME).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
            DeviceActionRunner.start(context, home, overlay);
        }
        try {
            ((GyeotApp) context.getApplicationContext()).store().phoneLog("  · 퍼레 · 앱 끄기" + (name.isEmpty() ? "" : " ‘" + name + "’") + (pkg.isEmpty() ? "" : " (" + pkg + ")")
                + (pip == null ? "" : " · 작은 창 " + (pip.pkg().isEmpty() ? pip.title() : pip.pkg())) + " · " + (plan.pip() ? (why == null ? "작은 창 닫는 중" : why.isEmpty() ? "작은 창 닫음" : "작은 창 못 닫음: " + why) : plan.home() ? "홈으로" : "소리만")
                + (paused == null ? " · 소리 모름(알림 접근 없음)" : paused ? " · 소리 멈춤" : ""));
        } catch (RuntimeException noStore) { /* tests */ }
        String line = plan.pip() && why == null ? "" : dev.jun.gyeot.core.AppClose.said(plan, name, why, paused);
        if (why != null && !why.isEmpty()) return fail(line, why.startsWith("접근성") ? "accessibility" : "");
        return said(line);
    }
    /**
     * The package of the app a name means: a player by its own words first (core/AppClose.player: 유튜브뮤직 is YouTube Music,
     * 유튜브 YouTube), else the launcher's app (findApp); "" for none or for the floating window itself ("팝업 꺼 줘").
     */
    static String appPackage(Context context, String name) {
        if (name == null || name.isBlank() || dev.jun.gyeot.core.AppClose.meansPip(name)) return "";
        String player = dev.jun.gyeot.core.AppClose.player(name);
        if (!player.isEmpty()) return player;
        LauncherActivityInfo info = findApp(context, name);
        return info == null ? "" : info.getApplicationInfo().packageName;
    }
    /**
     * One of the phone's own keys (홈 화면 가 줘, 뒤로 가기, 최근 앱, 알림창): pressed through 폰 조작's accessibility connection (no
     * reading of the screen, no 2단계 허용 needed, as closing an app). Home without it goes by the home intent; the others say
     * what to turn on.
     */
    private static BuddyVoice.Outcome phoneKey(Context context, String key, boolean overlay) {
        if ("screenshot".equals(key)) return screenshot(context);
        if (!java.util.Set.of("home", "back", "recents", "notifications").contains(key)) return fail("어떤 버튼인지 모르겠어.", "");
        if (PhoneService.key(key)) return said("");
        if ("home".equals(key)) {
            Intent home = new Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_HOME).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
            return started(context, DeviceActionRunner.start(context, home, overlay), "", true);
        }
        return fail(PhoneService.connected() ? "버튼을 누르지 못했어." : "그건 접근성에서 ‘" + dev.jun.gyeot.core.Brand.NAME + " 폰 조작’을 켜 주면 바로 할게.", PhoneService.connected() ? "" : "accessibility");
    }
    /**
     * 화면 캡처 (준, 2026-12-10: "음성조작으로 화면 캡쳐 할 수 있게해줘"): the phone's own screenshot with the voice's bubble out of
     * it (ScreenShot), said once taken and, where the Screenshots folder can be read, once the picture is there.
     */
    private static BuddyVoice.Outcome screenshot(Context context) {
        if (android.os.Looper.myLooper() == android.os.Looper.getMainLooper()) { ScreenShot.take(context, r -> { }); return said("화면 캡처할게."); }
        ScreenShot.Result[] got = {null};
        java.util.concurrent.CountDownLatch done = new java.util.concurrent.CountDownLatch(1);
        ScreenShot.take(context, r -> { got[0] = r; done.countDown(); });
        try { done.await(ScreenShot.LOOK_MS + 4000, java.util.concurrent.TimeUnit.MILLISECONDS); } catch (InterruptedException stop) { Thread.currentThread().interrupt(); }
        ScreenShot.Result r = got[0];
        if (r == null) return said("화면 캡처를 눌렀어.");
        return r.ok() ? said(r.line()) : fail(r.line(), r.fix());
    }
    /**
     * The video in front in full screen or out of it (PhoneService.videoFullScreen, core/VideoScreen; 2026-12-03 기록: "유튜브
     * 화면 전체 크기로 해 줘" was held in landscape twice, there being no such act). Why not, with the words the screen showed, goes
     * to the phone log; the line keeps only the why.
     */
    /**
     * 개발자 옵션의 '최소 너비' (준: "화면 최소 너비 조절하는게 있거든 그걸 음성조작으로 키우고 줄이게"): the width asked (core/SmallestWidth:
     * now ± a step, a width said, or the phone's own), set through developer options with 폰 조작 (SmallestWidthSwitch) and said
     * only once the screen shows it.
     */
    private static BuddyVoice.Outcome screenWidth(Context context, JSONObject act) {
        dev.jun.gyeot.core.SmallestWidth.Ask ask = new dev.jun.gyeot.core.SmallestWidth.Ask(act.optString("how"), act.optInt("value"));
        int[] widths;
        try { widths = SmallestWidthSwitch.widths.apply(context); } catch (RuntimeException unread) { return fail("지금 최소 너비를 읽지 못했어.", ""); }
        int stock = widths[1];
        if (!PhoneService.connected() && SmallestWidthSwitch.runner == SmallestWidthSwitch.PHONE)
            return fail("최소 너비는 접근성에서 ‘" + dev.jun.gyeot.core.Brand.NAME + " 폰 조작’을 켜 주면 바로 바꿀게.", "accessibility");
        // The width now is the setting's own number, read by the switch in developer options (the app's reading may be off).
        SmallestWidthSwitch.Result[] outcome = {null};
        java.util.concurrent.CountDownLatch done = new java.util.concurrent.CountDownLatch(1);
        Runnable go = () -> SmallestWidthSwitch.runner.run(context, ask, widths, r -> { outcome[0] = r; done.countDown(); });
        if (android.os.Looper.myLooper() == android.os.Looper.getMainLooper()) { go.run(); return said("최소 너비 바꿀게."); }
        new android.os.Handler(android.os.Looper.getMainLooper()).post(go);
        try { done.await(40, java.util.concurrent.TimeUnit.SECONDS); } catch (InterruptedException stopped) { Thread.currentThread().interrupt(); }
        SmallestWidthSwitch.Result r = outcome[0];
        AppStore store = ((GyeotApp) context.getApplicationContext()).store();
        if (r == null) { store.phoneLog("  · 최소 너비 · 40초 안에 끝나지 않음"); return fail("최소 너비를 다 바꾸지 못했어.", ""); }
        if (!r.why().isEmpty()) return fail(r.why(), r.why().startsWith("접근성") ? "accessibility" : "");
        if (!r.seen()) return said(dev.jun.gyeot.core.SmallestWidth.unseen(r.before(), r.after()));
        return said(dev.jun.gyeot.core.SmallestWidth.line(ask, r.before(), r.after(), stock));
    }
    /**
     * Two apps side by side (화면 분할), said by name (VoiceWords.splitSaid: apps, their labels; one: beside the app in front):
     * the phone's own split as the taskbar opens it (PhoneService.splitApps → Taskbar.voiceSplit), said once it split or why not.
     */
    private static BuddyVoice.Outcome splitScreen(Context context, JSONObject act) {
        org.json.JSONArray apps = act.optJSONArray("apps");
        if (apps == null || apps.length() == 0 || apps.length() > 2) return fail("나란히 띄울 앱을 말해 줘.", "");
        java.util.List<String> pkgs = new java.util.ArrayList<>(), names = new java.util.ArrayList<>();
        for (int i = 0; i < apps.length(); i++) {
            String label = apps.optString(i).strip();
            LauncherActivityInfo info = findApp(context, label);
            if (info == null) return fail("'" + label + "' 앱은 이 휴대폰에서 못 찾았어.", "store:" + label);
            pkgs.add(info.getComponentName().getPackageName()); names.add(String.valueOf(info.getLabel()));
        }
        if (!PhoneService.connected() && PhoneService.splits == null)
            return fail("화면 나누기는 접근성에서 ‘" + dev.jun.gyeot.core.Brand.NAME + " 폰 조작’을 켜 주면 바로 할게.", "accessibility");
        String[] outcome = {null};
        java.util.concurrent.CountDownLatch done = new java.util.concurrent.CountDownLatch(1);
        Runnable go = () -> PhoneService.splitApps(pkgs.get(0), pkgs.size() > 1 ? pkgs.get(1) : null, why -> { if (outcome[0] == null) { outcome[0] = why; done.countDown(); } });
        String both = String.join(" · ", names);
        // On the main thread its steps could not run while this waits: started, and said as begun.
        if (android.os.Looper.myLooper() == android.os.Looper.getMainLooper()) { go.run(); return said(both + " 화면 나눌게."); }
        new android.os.Handler(android.os.Looper.getMainLooper()).post(go);
        try { done.await(20, java.util.concurrent.TimeUnit.SECONDS); } catch (InterruptedException stopped) { Thread.currentThread().interrupt(); }
        String why = outcome[0];
        AppStore store = ((GyeotApp) context.getApplicationContext()).store();
        if (why == null) { store.phoneLog("  · 퍼레 · 화면 나누기 · " + both + " · 20초 안에 끝나지 않음"); return fail("화면 나누기가 끝나지 않았어.", ""); }
        if (why.isEmpty()) return said(names.size() > 1 ? both + " 나란히 띄웠어." : names.get(0) + " 옆에 띄웠어.");
        store.phoneLog("  · 퍼레 · 화면 나누기 못 함 · " + both + " · " + why);
        return fail(why + ". 최근 앱(|||)에서 앱 아이콘을 누르면 ‘분할 화면으로 열기’가 있어.", why.startsWith("접근성") ? "accessibility" : "");
    }
    private static BuddyVoice.Outcome videoFullScreen(Context context, boolean on, boolean overlay) {
        // "내비 전체 화면으로" (2026-12-11 13:14: from the home screen, "앞 화면에서 영상을 못 찾았어요"): the guidance's app, or the app
        // in a small window, comes back whole; a video in front is the video's full screen as before.
        String heard = HEARD.get();
        if (on && dev.jun.gyeot.core.VideoScreen.meansNavigation(heard)) { BuddyVoice.Outcome whole = bringWhole(context, heard, overlay); if (whole != null) return whole; }
        if (!PhoneService.connected() && PhoneService.videoScreens == null)
            return fail("영상 전체 화면은 접근성에서 ‘" + dev.jun.gyeot.core.Brand.NAME + " 폰 조작’을 켜 주면 바로 할게.", "accessibility");
        String[] outcome = {null};
        java.util.concurrent.CountDownLatch done = new java.util.concurrent.CountDownLatch(1);
        Runnable go = () -> PhoneService.videoFullScreen(on, why -> { outcome[0] = why; done.countDown(); });
        // On the main thread its steps could not run while this waits: started, and said as begun.
        if (android.os.Looper.myLooper() == android.os.Looper.getMainLooper()) { go.run(); return outcome[0] == null ? said("") : said(on ? "영상 전체 화면으로 할게." : "전체 화면에서 나올게."); }
        new android.os.Handler(android.os.Looper.getMainLooper()).post(go);
        try { done.await(6, java.util.concurrent.TimeUnit.SECONDS); } catch (InterruptedException stopped) { Thread.currentThread().interrupt(); }
        String why = outcome[0];
        AppStore store = ((GyeotApp) context.getApplicationContext()).store();
        if (why == null) { store.phoneLog("  · 퍼레 · 영상 전체 화면 " + (on ? "켜기" : "끄기") + " · 6초 안에 끝나지 않음"); return fail("영상 화면이 바뀌지 않았어.", ""); }
        if (why.isEmpty()) return said(on ? "영상 전체 화면으로 했어." : "전체 화면에서 나왔어.");
        if (dev.jun.gyeot.core.VideoScreen.ALREADY.equals(why)) return said(on ? "이미 전체 화면이야." : "지금 전체 화면이 아니야.");
        if (on && why.startsWith(dev.jun.gyeot.core.VideoScreen.NO_VIDEO)) {
            // No video in front: the app in a small window (picture-in-picture), or the guidance's, brought back whole.
            BuddyVoice.Outcome whole = bringWhole(context, heard, overlay);
            if (whole != null) return whole;
        }
        store.phoneLog("  · 퍼레 · 영상 전체 화면 " + (on ? "켜기" : "끄기") + " 못 함 · " + why);
        int cut = why.indexOf(" · 보인 글자");
        return fail(cut > 0 ? why.substring(0, cut) : why, why.startsWith("접근성") ? "accessibility" : "");
    }
    /** Tests put their own here: the app a small window (picture-in-picture) shows now ("" none; null: the phone's). */
    static java.util.function.Supplier<String> pipApp;
    /**
     * An app brought back to the whole screen: the one in a small window (picture-in-picture: its launch brings its task back
     * whole), else, when the words named the navigation (내비 · 네비 · 길안내 · 지도) and one guides, that app. null: neither
     * (the caller says what it saw). Seen done when the window is gone or the app is in front. Off the main thread.
     */
    private static BuddyVoice.Outcome bringWhole(Context context, String heard, boolean overlay) {
        String pkg = pipApp != null ? pipApp.get() : null;
        if (pkg == null) { PhoneService.Pip pip = PhoneService.pip(); pkg = pip == null ? "" : pip.pkg(); }
        boolean small = !pkg.isEmpty();
        if (!small && dev.jun.gyeot.core.VideoScreen.meansNavigation(heard)) {
            dev.jun.gyeot.core.Driving.State state = dev.jun.gyeot.core.Driving.of(NoticeListener.navigation(), false);
            if (state.navigating()) pkg = state.navPkg();
        }
        if (pkg.isEmpty()) return null;
        Intent launch = context.getPackageManager().getLaunchIntentForPackage(pkg);
        AppStore store = ((GyeotApp) context.getApplicationContext()).store();
        String label = pkg;
        try { android.content.pm.PackageManager pm = context.getPackageManager(); label = String.valueOf(pm.getApplicationLabel(pm.getApplicationInfo(pkg, 0))); }
        catch (Exception unknown) { label = small ? "작은 창의 앱" : dev.jun.gyeot.core.Driving.label(pkg); }
        if (launch == null) return fail(label + " 앱을 앞으로 띄우지 못했어.", "");
        String route = DeviceActionRunner.start(context, launch.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_REORDER_TO_FRONT), overlay);
        if (!DeviceActionRunner.started(route)) return started(context, route, "", true);
        long until = android.os.SystemClock.uptimeMillis() + 2_500;
        boolean whole = false;
        while (android.os.SystemClock.uptimeMillis() < until) {
            boolean pipGone = !small || (pipApp != null ? pipApp.get().isEmpty() : PhoneService.pip() == null);
            if (pipGone && (pkg.equals(PhoneService.frontApp()) || pipApp != null)) { whole = true; break; }
            try { Thread.sleep(150); } catch (InterruptedException stopped) { Thread.currentThread().interrupt(); break; }
        }
        store.phoneLog("  · 퍼레 · 전체 화면 · " + label + (small ? " 작은 창" : " 길안내") + "을 앞으로 · " + (whole ? "됨" : "확인 못 함"));
        if (!whole) return fail(label + " 화면을 크게 띄웠는데 전체 화면이 됐는지 확인하지 못했어.", "");
        return said(label + " 전체 화면으로 띄웠어.");
    }
    /** How the navigation apps word the button that ends guidance, and the one that confirms it (its whole words: PressLabels.whole). */
    static final java.util.List<String> NAV_END = java.util.List.of("안내종료", "안내 종료", "길안내 종료", "경로 안내 종료", "경로안내 종료", "안내 끝내기", "종료"),
        NAV_END_YES = java.util.List.of("종료", "확인", "예", "네", "안내종료", "종료하기");
    /** Tests put their own here: ends the guidance of this app, true when it did (null: the phone's). */
    static java.util.function.Predicate<String> navigationEnder;
    /**
     * The road guidance that runs now, ended (준: "내비게이션 종료해 줘" had no tool at all; closing the app left the map guiding
     * from its notification). Which app guides is its ongoing navigation notice (NoticeListener, core/Driving). First the
     * notice's own action (안내 종료 · 종료), which needs no screen; else, with 폰 조작 connected, the app is brought forward and
     * its end button pressed (PhoneService.pressWhenShown, then the confirm), the words it saw kept in the phone log when it
     * could not. Done only when the navigation notice is gone; otherwise why not.
     */
    private static BuddyVoice.Outcome endNavigation(Context context, boolean overlay) {
        AppStore store = ((GyeotApp) context.getApplicationContext()).store();
        dev.jun.gyeot.core.Driving.State state = dev.jun.gyeot.core.Driving.of(NoticeListener.navigation(), false);
        if (!state.navigating()) return new BuddyVoice.Outcome(NoticeListener.connected() ? "지금은 길안내 중이 아니야." : "길안내 중인지 알 수 없어. 알림 접근을 켜 주면 내가 끌 수 있어.", false, null);
        String pkg = state.navPkg(), app = dev.jun.gyeot.core.Driving.label(pkg);
        if (navigationEnder != null) return navigationEnder.test(pkg) ? said(app + " 길안내 껐어.") : fail(app + " 길안내를 못 껐어.", "");
        String pressed = NoticeListener.pressAction(pkg, java.util.regex.Pattern.compile("안내\\s*종료|종료|끝내기|안내\\s*중지|\\b(?:exit|stop|end)\\b", java.util.regex.Pattern.CASE_INSENSITIVE));
        if (pressed != null && gone(pkg, 3_000)) { store.phoneLog("  · 퍼레 · " + app + " 길안내 끔 · 알림의 ‘" + pressed + "’"); return said(app + " 길안내 껐어."); }
        if (!PhoneService.connected()) return fail(app + " 길안내는 내가 못 꺼. 접근성에서 ‘" + dev.jun.gyeot.core.Brand.NAME + " 폰 조작’을 켜 주면 끌 수 있어.", "accessibility");
        Intent front = context.getPackageManager().getLaunchIntentForPackage(pkg);
        if (front != null) DeviceActionRunner.start(context, front.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_REORDER_TO_FRONT), overlay);
        String[] missed = {""};
        java.util.concurrent.CountDownLatch first = new java.util.concurrent.CountDownLatch(1);
        PhoneService.pressWhenShown(pkg, NAV_END.subList(0, NAV_END.size() - 1), 6_000, label -> first.countDown(), why -> { missed[0] = why; first.countDown(); });
        try { first.await(8, java.util.concurrent.TimeUnit.SECONDS); } catch (InterruptedException stopped) { Thread.currentThread().interrupt(); }
        if (missed[0].isEmpty() && !gone(pkg, 1_200)) {
            // The app asks once more ("안내를 종료할까요?"): its yes.
            java.util.concurrent.CountDownLatch second = new java.util.concurrent.CountDownLatch(1);
            // Only a button whose whole words are the answer: on the map "예상 도착", "○○네거리" and "경로 확인" begin with or hold one.
            PhoneService.pressWhenShown(pkg, NAV_END_YES, true, 3_000, label -> second.countDown(), why -> { missed[0] = why; second.countDown(); });
            try { second.await(5, java.util.concurrent.TimeUnit.SECONDS); } catch (InterruptedException stopped) { Thread.currentThread().interrupt(); }
        }
        if (gone(pkg, 4_000)) { store.phoneLog("  · 퍼레 · " + app + " 길안내 끔 · 화면의 버튼"); return said(app + " 길안내 껐어."); }
        store.phoneLog("  · 퍼레 · " + app + " 길안내를 못 끔 · " + (missed[0].isEmpty() ? "버튼을 눌렀지만 안내가 그대로예요" : missed[0]));
        return fail(app + " 길안내를 못 껐어. " + app + " 화면의 ‘안내종료’를 눌러 줘.", "");
    }
    /** Whether that app's navigation notice is gone within this long (the guidance ended). Off the main thread. */
    private static boolean gone(String pkg, long withinMs) {
        long until = android.os.SystemClock.uptimeMillis() + withinMs;
        while (true) {
            dev.jun.gyeot.core.Driving.State s = dev.jun.gyeot.core.Driving.of(NoticeListener.navigation(), false);
            if (!s.navigating() || !pkg.equals(s.navPkg())) return true;
            if (android.os.SystemClock.uptimeMillis() >= until) return false;
            try { Thread.sleep(150); } catch (InterruptedException stopped) { Thread.currentThread().interrupt(); return false; }
        }
    }
    /** The first of these some app here handles, started (or what kept it from opening); null when none is handled. */
    private static BuddyVoice.Outcome first(Context context, boolean overlay, Intent... tries) {
        android.content.pm.PackageManager pm = context.getPackageManager();
        for (Intent t : tries) {
            if (t == null) continue;
            task(t);
            if (t.resolveActivity(pm) == null) continue;
            return started(context, DeviceActionRunner.start(context, t, overlay), "", true);
        }
        return null;
    }
    /** The app with one of these names (as open_app finds it), started; null when none is here. */
    private static BuddyVoice.Outcome byName(Context context, boolean overlay, String... names) {
        for (String n : names) { LauncherActivityInfo info = findApp(context, n); if (info != null) return started(context, open(context, info, overlay), "", true); }
        return null;
    }
    /** The first of these packages that is here, by its launcher, started; null when none is. */
    private static BuddyVoice.Outcome byPackage(Context context, boolean overlay, String... packages) {
        android.content.pm.PackageManager pm = context.getPackageManager();
        for (String p : packages) { Intent launch = pm.getLaunchIntentForPackage(p); if (launch != null) return started(context, DeviceActionRunner.start(context, task(launch), overlay), "", true); }
        return null;
    }
    private static boolean contactsAllowed(Context context) { return context.checkSelfPermission(android.Manifest.permission.READ_CONTACTS) == android.content.pm.PackageManager.PERMISSION_GRANTED; }
    private static String person(String who) { return who == null ? "" : who.strip().replaceAll("(한테|에게|께|의)$", ""); }
    /** The clock app's timers (its alarms, where the timer is a tab away, when it shows no timers screen). */
    private static BuddyVoice.Outcome timers(Context context, boolean overlay) {
        BuddyVoice.Outcome o = first(context, overlay, new Intent(android.provider.AlarmClock.ACTION_SHOW_TIMERS), new Intent(android.provider.AlarmClock.ACTION_SHOW_ALARMS));
        return o != null ? o : fail("타이머를 보여 줄 시계 앱을 못 찾았어.", "store:시계");
    }
    /** The calendar app on a day (CalendarContract's time link: it reads nothing itself, so no permission). */
    private static BuddyVoice.Outcome calendarView(Context context, JSONObject act, boolean overlay) {
        java.time.ZoneId zone = java.time.ZoneId.systemDefault(); java.time.LocalDate today = java.time.LocalDate.now(zone);
        java.time.LocalDate day = BuddyTricks.day(act.optString("date"), today); if (day == null) day = today;
        android.net.Uri.Builder time = android.provider.CalendarContract.CONTENT_URI.buildUpon().appendPath("time");
        android.content.ContentUris.appendId(time, day.atTime(9, 0).atZone(zone).toInstant().toEpochMilli());
        BuddyVoice.Outcome o = first(context, overlay, new Intent(Intent.ACTION_VIEW).setData(time.build()), Intent.makeMainSelectorActivity(Intent.ACTION_MAIN, Intent.CATEGORY_APP_CALENDAR));
        if (o == null) o = byName(context, overlay, "캘린더", "Calendar");
        if (o == null) return fail("일정을 보여 줄 캘린더 앱을 못 찾았어.", "store:캘린더");
        return o.say().isEmpty() && !day.equals(today) ? new BuddyVoice.Outcome(BuddyTricks.dateWords(day, today) + " 일정 열었어!", o.leaves(), null) : o;
    }
    /** Notes apps that take a new note as shared text, the phone's own first. */
    private static final String[] NOTES = {"com.samsung.android.app.notes", "com.google.android.keep", "com.microsoft.office.onenote", "com.socialnmobile.dictapp.notepad.color.note", "com.evernote", "notion.id"};
    /** A new note in a notes app (shared text: the user keeps it there), or the notes app itself when there is nothing to write. */
    private static BuddyVoice.Outcome memo(Context context, JSONObject act, boolean overlay) {
        String text = act.optString("text").strip(), title = act.optString("title").strip(), app = act.optString("app").strip();
        String named = app.isEmpty() ? null : packageFor(context, app);
        if (!app.isEmpty() && named == null) return fail("'" + app + "' 앱이 이 휴대폰에 없어.", "store:" + app);
        String[] apps = named != null ? new String[]{named} : NOTES;
        if (text.isEmpty()) {
            BuddyVoice.Outcome o = byPackage(context, overlay, apps);
            if (o == null && named == null) o = byName(context, overlay, "메모", "노트", "Keep");
            return o != null ? o : fail("메모 앱을 못 찾았어.", "store:메모");
        }
        for (String pkg : apps) {
            Intent send = new Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT, text).setPackage(pkg);
            if (!title.isEmpty()) send.putExtra(Intent.EXTRA_SUBJECT, title).putExtra(Intent.EXTRA_TITLE, title);
            BuddyVoice.Outcome o = first(context, overlay, send);
            if (o != null) { if (o.say().isEmpty()) verify(context, pkg, "memo", null); return o; }
        }
        return named != null ? fail("그 앱에는 메모를 넣을 수가 없어.", "")
            : fail("메모 앱을 못 찾아서 못 적었어. 나한테 ‘기억해 줘’라고 하면 내가 대신 기억해 둘게.", "store:메모");
    }
    /** The voice recorder: the phone's own recorder app, else any app that records a sound. */
    private static BuddyVoice.Outcome recorder(Context context, boolean overlay) {
        BuddyVoice.Outcome o = byPackage(context, overlay, "com.sec.android.app.voicenote", "com.google.android.apps.recorder");
        if (o == null) o = byName(context, overlay, "음성 녹음", "녹음", "Recorder");
        if (o == null) o = first(context, overlay, new Intent(android.provider.MediaStore.Audio.Media.RECORD_SOUND_ACTION));
        return o != null ? o : fail("녹음 앱을 못 찾았어.", "store:음성 녹음");
    }
    /** An app's info screen in Settings (its notifications, permissions, storage): the user changes them there. */
    private static BuddyVoice.Outcome appSettings(Context context, JSONObject act, boolean overlay) {
        String app = act.optString("app").strip();
        if (app.isEmpty()) return fail("어느 앱 설정인지 알려 줘.", "");
        String pkg = packageFor(context, app);
        if (pkg == null) return fail("'" + app + "' 앱은 이 휴대폰에서 못 찾았어.", "store:" + app);
        BuddyVoice.Outcome o = first(context, overlay, new Intent(android.provider.Settings.ACTION_APPLICATION_DETAILS_SETTINGS, android.net.Uri.parse("package:" + pkg)));
        return o != null ? o : fail("앱 정보 화면을 못 열었어.", "");
    }
    /** The downloaded files (the system's downloads list, else the files app). */
    private static BuddyVoice.Outcome downloads(Context context, boolean overlay) {
        BuddyVoice.Outcome o = first(context, overlay, new Intent(android.app.DownloadManager.ACTION_VIEW_DOWNLOADS), Intent.makeMainSelectorActivity(Intent.ACTION_MAIN, Intent.CATEGORY_APP_FILES));
        if (o == null) o = byName(context, overlay, "내 파일", "Files", "파일");
        return o != null ? o : fail("받은 파일을 보여 줄 파일 앱을 못 찾았어.", "store:파일 관리자");
    }
    /** The phone's gallery (the app that says it is one, else one by its name). */
    private static BuddyVoice.Outcome gallery(Context context, boolean overlay) {
        BuddyVoice.Outcome o = first(context, overlay, Intent.makeMainSelectorActivity(Intent.ACTION_MAIN, Intent.CATEGORY_APP_GALLERY));
        if (o == null) o = byName(context, overlay, "갤러리", "Google 포토", "포토", "Photos", "Gallery");
        return o != null ? o : fail("사진을 보여 줄 갤러리 앱을 못 찾았어.", "store:갤러리");
    }
    /** The card of someone in the user's contacts (with the contacts permission), or null. Off the main thread. */
    static android.net.Uri contactOf(Context context, String who) {
        if (who == null || who.isBlank() || !contactsAllowed(context)) return null;
        android.net.Uri uri = android.net.Uri.withAppendedPath(android.provider.ContactsContract.Contacts.CONTENT_FILTER_URI, android.net.Uri.encode(person(who)));
        try (android.database.Cursor c = context.getContentResolver().query(uri, new String[]{android.provider.ContactsContract.Contacts._ID, android.provider.ContactsContract.Contacts.LOOKUP_KEY}, null, null, null)) {
            if (c != null && c.moveToFirst()) return android.provider.ContactsContract.Contacts.getLookupUri(c.getLong(0), c.getString(1));
        } catch (RuntimeException unreadable) { /* none */ }
        return null;
    }
    /** The contacts app, on the person said when they are in it. */
    private static BuddyVoice.Outcome contacts(Context context, JSONObject act, boolean overlay) {
        String who = act.optString("who").strip();
        android.net.Uri card = contactOf(context, who);
        if (card != null) { BuddyVoice.Outcome o = first(context, overlay, new Intent(Intent.ACTION_VIEW, card)); if (o != null) return o; }
        BuddyVoice.Outcome o = first(context, overlay, Intent.makeMainSelectorActivity(Intent.ACTION_MAIN, Intent.CATEGORY_APP_CONTACTS), new Intent(Intent.ACTION_VIEW, android.provider.ContactsContract.Contacts.CONTENT_URI));
        if (o == null) o = byName(context, overlay, "연락처", "Contacts");
        if (o == null) return fail("연락처 앱을 못 찾았어.", "");
        if (who.isEmpty() || !o.say().isEmpty()) return o;
        boolean allowed = contactsAllowed(context);
        note("‘" + who + "’ 연락처를 못 찾아서 연락처 앱만 열었어요", allowed ? "" : "contacts");
        return new BuddyVoice.Outcome("‘" + who + "’ 연락처를 못 찾아서 연락처 앱만 열었어." + (allowed ? "" : " 연락처를 허용해 주면 바로 찾아 줄게."), o.leaves(), null);
    }
    /** A sum worked out and said (BuddyTricks.calc); with none, or one it cannot read, the calculator app. */
    private static BuddyVoice.Outcome calculator(Context context, JSONObject act, boolean overlay) {
        String expr = act.optString("expression").strip();
        if (!expr.isEmpty()) {
            try { Double v = BuddyTricks.calc(expr); if (v != null) return said(BuddyTricks.calcSay(v, java.util.concurrent.ThreadLocalRandom.current())); }
            catch (ArithmeticException byZero) { return said("0으로는 나눌 수가 없어!"); }
        }
        BuddyVoice.Outcome o = first(context, overlay, Intent.makeMainSelectorActivity(Intent.ACTION_MAIN, Intent.CATEGORY_APP_CALCULATOR));
        if (o == null) o = byName(context, overlay, "계산기", "Calculator");
        if (o == null) return fail(expr.isEmpty() ? "계산기 앱을 못 찾았어." : "그 식은 내가 못 풀었고 계산기 앱도 못 찾았어. 숫자랑 더하기·곱하기로 다시 말해 줘!", "store:계산기");
        return expr.isEmpty() || !o.say().isEmpty() ? o : new BuddyVoice.Outcome("그 식은 내가 못 풀어서 계산기를 열었어!", o.leaves(), null);
    }
    /** Someone's mail address in the user's contacts (with the contacts permission), or null. Off the main thread. */
    static String emailOf(Context context, String who) {
        if (who == null || who.isBlank() || !contactsAllowed(context)) return null;
        android.net.Uri uri = android.net.Uri.withAppendedPath(android.provider.ContactsContract.CommonDataKinds.Email.CONTENT_FILTER_URI, android.net.Uri.encode(person(who)));
        try (android.database.Cursor c = context.getContentResolver().query(uri, new String[]{android.provider.ContactsContract.CommonDataKinds.Email.ADDRESS}, null, null, null)) {
            if (c != null && c.moveToFirst()) return c.getString(0);
        } catch (RuntimeException unreadable) { /* none */ }
        return null;
    }
    /** A new mail written in the mail app (the user presses send): to, subject, words. */
    private static BuddyVoice.Outcome email(Context context, JSONObject act, boolean overlay) {
        String who = act.optString("who").strip(), to = act.optString("to").strip(), subject = act.optString("subject").strip(), text = act.optString("text").strip();
        if (!to.matches("[^@\\s]+@[^@\\s]+\\.[^@\\s]+")) to = "";
        if (to.isEmpty() && !who.isEmpty()) { String found = emailOf(context, who); if (found != null) to = found; }
        Intent mail = task(new Intent(Intent.ACTION_SENDTO, android.net.Uri.parse("mailto:")));
        if (!to.isEmpty()) mail.putExtra(Intent.EXTRA_EMAIL, new String[]{to});
        if (!subject.isEmpty()) mail.putExtra(Intent.EXTRA_SUBJECT, subject);
        if (!text.isEmpty()) mail.putExtra(Intent.EXTRA_TEXT, text);
        if (mail.resolveActivity(context.getPackageManager()) == null) return fail("메일 앱을 못 찾았어.", "store:Gmail");
        boolean unknown = to.isEmpty() && !who.isEmpty();
        if (unknown) note("‘" + who + "’ 메일 주소를 몰라서 받는 사람은 비워 뒀어요", contactsAllowed(context) ? "" : "contacts");
        BuddyVoice.Outcome o = started(context, DeviceActionRunner.start(context, mail, overlay), "", true);
        if (!o.say().isEmpty()) return o;
        return new BuddyVoice.Outcome(unknown ? "‘" + who + "’ 메일 주소를 몰라서 받는 사람은 비워 뒀어. 골라 줘!" : "메일 써 놨어, 보내기만 눌러 줘!", o.leaves(), null);
    }
    private static final String[] TRANSLATORS = {"com.naver.labs.translator", "com.google.android.apps.translate"};
    /**
     * Words translated in a translator: Papago's or Google Translate's own text action (it shows the translation over the
     * screen), else the text shared to it, else Google Translate on the web (first, when a language other than the usual
     * Korean↔English is asked: the apps pick theirs themselves).
     */
    private static BuddyVoice.Outcome translate(Context context, JSONObject act, boolean overlay) {
        String text = act.optString("text").strip();
        if (text.isEmpty()) return fail("번역할 말을 같이 알려 줘.", "");
        if (text.length() > 1000) text = text.substring(0, 1000);
        String to = BuddyTricks.language(act.optString("to"), text);
        boolean usual = to.equals(text.codePoints().anyMatch(c -> c >= 0xAC00 && c <= 0xD7A3) ? "en" : "ko");
        Intent web = new Intent(Intent.ACTION_VIEW, android.net.Uri.parse("https://translate.google.com/?sl=auto&tl=" + android.net.Uri.encode(to) + "&text=" + android.net.Uri.encode(text) + "&op=translate"));
        java.util.List<Intent> tries = new java.util.ArrayList<>();
        if (!usual) tries.add(web);
        for (String pkg : TRANSLATORS) tries.add(new Intent(Intent.ACTION_PROCESS_TEXT).setType("text/plain").putExtra(Intent.EXTRA_PROCESS_TEXT, text).putExtra(Intent.EXTRA_PROCESS_TEXT_READONLY, true).setPackage(pkg));
        for (String pkg : TRANSLATORS) tries.add(new Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT, text).setPackage(pkg));
        if (usual) tries.add(web);
        BuddyVoice.Outcome o = first(context, overlay, tries.toArray(new Intent[0]));
        return o != null ? o : fail("번역할 앱도 브라우저도 못 찾았어.", "store:파파고");
    }

    // ── 퍼레's own, with no app ──
    /** 퍼레's stopwatch (no clock app has an official one): started, read, stopped; kept across restarts. */
    private static BuddyVoice.Outcome stopwatch(Context context, JSONObject act) {
        android.content.SharedPreferences p = context.getSharedPreferences("buddyTalk", Context.MODE_PRIVATE);
        long since = p.getLong("stopwatch", 0), now = System.currentTimeMillis();
        boolean running = since > 0 && since <= now;
        String none = "지금 재고 있는 건 없어. 시작하자고 하면 바로 잴게!";
        switch (act.optString("command", "start").strip().toLowerCase(Locale.ROOT)) {
            case "check", "lap", "read", "status" -> { return said(running ? "지금 " + BuddyTricks.elapsed(now - since) + "째야!" : none); }
            case "stop", "end", "reset" -> {
                if (!running) return said(none);
                p.edit().remove("stopwatch").apply();
                return said("멈췄어, " + BuddyTricks.elapsed(now - since) + "!");
            }
            default -> {
                p.edit().putLong("stopwatch", now).apply();
                return said(running ? "아까 건 " + dev.jun.gyeot.core.Brand.josa(BuddyTricks.elapsed(now - since), "이었어", "였어") + ". 처음부터 다시 잴게!" : "");
            }
        }
    }
    /** One of the choices, at random. */
    private static BuddyVoice.Outcome pick(JSONObject act) {
        java.util.List<String> options = BuddyTricks.options(act.opt("options"));
        if (options.isEmpty()) return said("뭐 중에서 고를지 알려 줘!");
        if (options.size() == 1) return said("‘" + options.get(0) + "’ 하나뿐이네, 그걸로 가자!");
        java.util.Random r = java.util.concurrent.ThreadLocalRandom.current();
        return said(BuddyTricks.pickSay(options.get(r.nextInt(options.size())), r));
    }
    /** The time in a city (BuddyTricks: its time zone, the gap from here). */
    private static BuddyVoice.Outcome worldTime(JSONObject act) {
        String place = act.optString("place").strip();
        String[] z = BuddyTricks.place(place, act.optString("zone"));
        if (z == null) return fail("‘" + place + "’" + dev.jun.gyeot.core.Brand.josa(place, "이", "가").substring(place.length()) + " 어딘지 몰라서 시각을 못 셌어. 도시 이름으로 말해 줘!", "");
        return said(BuddyTricks.worldTime(z[1], java.time.ZoneId.of(z[0]), java.time.ZonedDateTime.now()));
    }
    /** Days to a day or since it, or the day so many days on (BuddyTricks). */
    private static BuddyVoice.Outcome countDays(JSONObject act) {
        java.time.LocalDate today = java.time.LocalDate.now();
        String date = act.optString("date").strip(), label = act.optString("label").strip();
        java.time.LocalDate day = BuddyTricks.day(date, today);
        if (day == null) return fail("날짜를 못 알아들었어. 12월 25일처럼 말해 줘!", "");
        if (act.has("add_days")) return said(BuddyTricks.addDays(day, act.optLong("add_days"), today));
        // A day by its name (크리스마스) is its own label.
        if (label.isEmpty() && !date.matches(".*\\d.*") && !date.matches("(?i)오늘|내일|모레|글피|어제|그제|그저께|today|tomorrow|yesterday")) label = date;
        return said(BuddyTricks.countDays(day, label, today));
    }
    /**
     * What the user asks to be remembered ("기억해 둬"), as a memory of theirs that matters most (weight 3), private when they say
     * so or it is; never a password or account number. "나 고양이 키워" is kept as "사용자는 고양이 키워"; one it knew already is told
     * once more (seen), and one it says the opposite of is set right (BuddyMind.negates). A subject let go before is learned
     * again from then on.
     */
    private static final java.util.regex.Pattern SECRET_VALUE = java.util.regex.Pattern.compile("비밀 ?번호|비번|패스워드|password|계좌|카드 ?번호|주민 ?(등록)? ?번호|인증 ?번호|otp|pin ?번호|보안 ?코드|cvc", java.util.regex.Pattern.CASE_INSENSITIVE);
    private static final java.util.regex.Pattern ME = java.util.regex.Pattern.compile("^(?:나는|난|나|저는|전|저|내가|제가)\\s+");
    /** The words to keep, as the user's memory: "사용자는 …" ("나 고양이 키워" → "사용자는 고양이 키워"); ones with their own subject ("차는 …") as asked. */
    static String rememberText(String fact) {
        String f = fact == null ? "" : fact.strip().replaceAll("\\s+", " ").replaceAll("[\"“”]", "");
        if (f.isEmpty() || f.startsWith("사용자")) return f;
        java.util.regex.Matcher me = ME.matcher(f);
        if (me.find()) { String rest = f.substring(me.end()).strip(); return rest.isEmpty() ? "" : (me.group().startsWith("내가") || me.group().startsWith("제가") ? "사용자가 " : "사용자는 ") + rest; }
        // Its own subject first ("차는 지하 2층에", "열쇠는 서랍에"): what they asked to be kept, as asked.
        if (f.split(" ", 2)[0].matches(".+(은|는)")) return "사용자가 기억해 달랬어: " + f;
        return "사용자는 " + f;
    }
    private static BuddyVoice.Outcome remember(Context context, JSONObject act) {
        String fact = act.optString("fact").strip();
        if (fact.isEmpty()) return fail("뭘 기억할지 알려 줘.", "");
        if (SECRET_VALUE.matcher(fact).find()) return said("비밀번호나 계좌 같은 번호는 내 기억에 안 적어 둬.");
        String text = rememberText(fact);
        if (text.length() > 90) text = text.substring(0, 90);
        boolean secret = act.optBoolean("private", act.optBoolean("secret")) || dev.jun.gyeot.core.BuddyMind.secret(text);
        BuddyTalk.unforgot(context, text);
        java.util.List<dev.jun.gyeot.core.BuddyMemory.Entry> all = BuddyTalk.memories(context);
        for (dev.jun.gyeot.core.BuddyMemory.Entry e : all) if (dev.jun.gyeot.core.BuddyMind.similarity(e.text(), text) >= 0.6 && !dev.jun.gyeot.core.BuddyMind.negates(e.text(), text)) {
            BuddyTalk.confirm(context, e.at());
            return said("그건 벌써 기억하고 있어!");
        }
        for (dev.jun.gyeot.core.BuddyMemory.Entry e : all) if (!e.secret() || BuddyTalk.unlocked()) if (java.util.Set.of("fact", "like", "plan", "profile").contains(e.kind()) && dev.jun.gyeot.core.BuddyMind.negates(e.text(), text)) {
            BuddyTalk.replace(context, e.at(), text, secret || e.secret(), 3);
            return said("");
        }
        // Kept as its kind (기억 2.0): a plan with its time, a liking, or a fact.
        BuddyTalk.rememberStrong(context, dev.jun.gyeot.core.BuddyRecall.sort(text), text, secret, 3);
        return said("");
    }
    /** What the last "잊어 줘" let go, kept two minutes for "되돌려 줘" (in memory only, never on disk). */
    private static volatile java.util.List<dev.jun.gyeot.core.BuddyMemory.Entry> letGo = java.util.List.of();
    private static volatile long letGoAt;
    static final long UNDO_MS = 2 * 60_000L;
    /**
     * The memories a "잊어 줘" or "그건 틀렸어 지워" names, deleted (at most five; more, or all of them, in 퍼레의 기억 behind the
     * fingerprint), with the night's notes on the same thing (BuddyMind.toForget), and what went said back; the subject is not
     * learned again by itself for ninety days. A private one waits for the fingerprint. "되돌려 줘" (undo) within two minutes
     * brings them back.
     */
    private static BuddyVoice.Outcome forget(Context context, JSONObject act) {
        if (act.optBoolean("undo")) return unforget(context);
        String what = act.optString("what").strip();
        if (what.isEmpty()) return fail("뭘 잊을지 알려 줘.", "");
        if (what.replaceAll("\\s+", "").matches("(내)?(기억|것|거)?(을|를)?(다|전부|모두|싹|싹다|모든것|모든기억|전부다)(기억)?"))
            return fail("기억을 한꺼번에 지우는 건 ‘퍼레의 기억’에서 직접 해 줘. 지문으로 열 수 있어.", "memory");
        java.util.List<dev.jun.gyeot.core.BuddyMemory.Entry> gone = dev.jun.gyeot.core.BuddyMind.toForget(BuddyTalk.memories(context), what);
        if (gone.isEmpty()) return said("‘" + what + "’ 기억은 원래 없었어.");
        if (gone.size() > 5) return fail("‘" + what + "’ 기억이 " + gone.size() + "개나 돼서 그대로 뒀어. ‘퍼레의 기억’에서 골라 지워 줘.", "memory");
        for (dev.jun.gyeot.core.BuddyMemory.Entry e : gone) if (e.secret() && !BuddyTalk.unlocked()) return fail("지문을 확인해야 지울 수 있어.", "memory");
        BuddyTalk.forget(context, gone);
        BuddyTalk.forgot(context, dev.jun.gyeot.core.BuddyMind.forgetting(what, gone));
        letGo = java.util.List.copyOf(gone); letGoAt = System.currentTimeMillis();
        String first = dev.jun.gyeot.core.BuddyMind.toldBack(gone.get(0).text());
        return said(gone.size() == 1 ? "‘" + first + "’ 잊었어." : "‘" + first + "’ 하고 " + (gone.size() - 1) + "개 더 잊었어.");
    }
    /** What the last "잊어 줘" let go, back (within two minutes), its subjects learned again. */
    private static BuddyVoice.Outcome unforget(Context context) {
        java.util.List<dev.jun.gyeot.core.BuddyMemory.Entry> back = letGo;
        if (back.isEmpty() || System.currentTimeMillis() - letGoAt > UNDO_MS) return said("방금 잊은 게 없어서 되돌릴 게 없어.");
        letGo = java.util.List.of();
        BuddyTalk.restore(context, back);
        for (dev.jun.gyeot.core.BuddyMemory.Entry e : back) BuddyTalk.unforgot(context, e.text());
        return said("다시 기억했어!");
    }
    /** A quiet while (0–12 hours, one when not said; 0 talks again): the home screen's 퍼레 starts no talk, and answers when called. */
    private static BuddyVoice.Outcome quiet(Context context, JSONObject act) {
        double hours = act.has("hours") ? act.optDouble("hours", 1) : act.has("minutes") ? act.optDouble("minutes", 60) / 60 : 1;
        if (Double.isNaN(hours) || Double.isInfinite(hours)) hours = 1;
        hours = Math.max(0, Math.min(12, hours));
        if (hours <= 0) { BuddyTalk.hush(context, 0); return said(""); }
        long ms = Math.round(hours * 3_600_000);
        BuddyTalk.hush(context, ms);
        return said(BuddyTricks.clock(java.time.ZonedDateTime.now().plusSeconds(ms / 1000)) + "까지는 먼저 말 안 걸게. 부르면 바로 대답할게!");
    }
    /**
     * 유튜브·음악 앱에서 찾아 틀기 (준: "유튜브 열고 최신곡 틀게!"라고만 하고 안 틀었다): the app 준 said (none: a song in YouTube
     * Music, a video in YouTube; 준: "기본적으로 노래는 유튜브뮤직에서 틀고 / 앞에 유튜브라고 붙이면 유튜브에서 노래틀기"), and what
     * was asked really started, the voice assistant's way (MediaPlay): on YouTube the first real video its own search finds
     * (its results page only showed the list before), in a music app its play-from-search, then checked by the player's own
     * session. One that did not play is kept in 퍼레가 못 한 일 with why, and the phone log says each step.
     */
    /** An app's package name (com.google.android.apps.youtube.music), as PlayRequest gives a player. */
    private static final java.util.regex.Pattern PACKAGE = java.util.regex.Pattern.compile("[a-zA-Z][a-zA-Z0-9_]*(?:\\.[a-zA-Z0-9_]+)+");
    /** The phone's media sessions as NowPlaying reads them (none without 알림 접근), no queue: which music app plays or waits. */
    private static java.util.List<dev.jun.gyeot.core.NowPlaying.Snapshot> sessions(Context context) {
        try {
            java.util.List<android.media.session.MediaController> all = MediaNow.controllers(context);
            if (all == null) return java.util.List.of();
            java.util.List<dev.jun.gyeot.core.NowPlaying.Snapshot> out = new java.util.ArrayList<>();
            for (android.media.session.MediaController c : all) out.add(MediaNow.snapshot(context, c, false));
            return out;
        } catch (RuntimeException unread) { return java.util.List.of(); }
    }
    private static BuddyVoice.Outcome play(Context context, JSONObject act, boolean overlay) {
        // A correction a model kept in the query ("아니, 한노로 사랑하게 될 거야" was searched as it was): the ask after it.
        String q = dev.jun.gyeot.core.PlayRequest.tidy(act.optString("query")), named = appKey(act.optString("app")), raw = act.optString("app").strip();
        android.content.pm.PackageManager pm = context.getPackageManager();
        // The players by the words for them (NowPlaying.PLAYERS, the voice assistant's too), or by the package PlayRequest gives.
        String model = PACKAGE.matcher(raw).matches() ? raw : dev.jun.gyeot.core.NowPlaying.player(named);
        // The player is the one 준 said: one in the words heard wins ("유튜브 뮤직으로 한로로 입춘 틀어 줘" while the model left app
        // out, or wrote another), and the model's own "유튜브" for words that do not say it is no player named (PlayRequest.named:
        // "한로로 입춘 틀어줄래?" played in the YouTube app because the model filled app in).
        String pkg = dev.jun.gyeot.core.PlayRequest.named(model, HEARD.get());
        boolean unnamed = raw.isEmpty() || pkg.isEmpty() && !model.isEmpty();
        // None named at all: a music app in front now plays it (Melon just opened), else the music app that plays or was paused
        // on a song (YT Music behind Naver Maps); a video asked for is YouTube's (MediaPlay: PlayRequest.app).
        if (pkg.isEmpty() && unnamed && !dev.jun.gyeot.core.PlayRequest.video(q)) pkg = dev.jun.gyeot.core.NowPlaying.playerFor("", PhoneService.frontApp(), sessions(context));
        if (pkg.isEmpty() && !unnamed && !named.isEmpty()) { LauncherActivityInfo info = findApp(context, act.optString("app")); if (info != null) pkg = info.getComponentName().getPackageName(); }
        // Still none: MediaPlay takes the default (PlayRequest.app: a song in YouTube Music, a video in YouTube, then what is here).
        if (q.isEmpty()) {
            if (pkg.isEmpty()) pkg = dev.jun.gyeot.core.PlayRequest.app("", "", "", p -> pm.getLaunchIntentForPackage(p) != null);
            Intent launch = pkg.isEmpty() ? null : pm.getLaunchIntentForPackage(pkg);
            if (launch == null) return fail("그 앱이 이 휴대폰에 없어.", "store:" + act.optString("app"));
            return started(context, DeviceActionRunner.start(context, launch.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK), overlay), "", true);
        }
        // A locked screen or a start Android lets no app make now: said at once, as before the play went to MediaPlay's thread.
        String way = DeviceActionRunner.route(context, overlay);
        if (!DeviceActionRunner.started(way)) return started(context, way, "", true);
        String heard = HEARD.get(), player = pkg;
        Late late = LATE.get();
        MediaPlay.run(context, new dev.jun.gyeot.core.PlayRequest(pkg, q), overlay, "퍼레 · ", result -> {
            // It did not open after all (the screen locked meanwhile): 퍼레 says so while it listens, the tap opens the way through.
            if (!result.optBoolean("started", true) && late != null) late.notShown(result.optString("app", player), android.provider.Settings.canDrawOverlays(context) ? "" : "overlay");
            if (result.optBoolean("playing") || result.optBoolean("ok") && !result.optBoolean("checked", true)) return;
            BuddyMisses.add(context, heard, "play " + q + " · " + (player.isEmpty() ? result.optString("app") : player), result.optString("say", "찾아 틀라고 했는데 음악이 안 나와요"),
                result.optBoolean("checked", true) ? "" : "notices", BuddyMisses.NOT_PLAYING);
        });
        return new BuddyVoice.Outcome("", true, null);
    }
    /**
     * 들퍼레 하이파이 (HiFiRunner over YouTube Music's session): done and checked before 퍼레 speaks (a few seconds at most), its
     * own sentence said; what it could not do is said with the tap that fixes it (알림 접근, the Play Store).
     */
    private static BuddyVoice.Outcome hifi(Context context, JSONObject act, boolean overlay) {
        JSONObject r = HiFiRunner.call(context, act, overlay);
        if (r.optBoolean("ok")) return new BuddyVoice.Outcome(r.optString("did"), false, null);
        String fix = r.optString("fix");
        return fail(r.optString("why", "유튜브 뮤직을 조작하지 못했어요"), "store".equals(fix) ? "store:YouTube Music" : fix);
    }
    /** How long a player is given to start playing what it was asked to find (MediaPlay waits this long for its session). */
    static final long PLAYING_MS = 6000;
    /** The media volume: up or down a few steps, a level (0–100), muted or back (the phone shows its volume bar). */
    private static BuddyVoice.Outcome volume(Context context, JSONObject act) {
        android.media.AudioManager audio = context.getSystemService(android.media.AudioManager.class);
        if (audio == null) return fail("소리를 못 바꿨어.", "");
        int stream = android.media.AudioManager.STREAM_MUSIC, flags = android.media.AudioManager.FLAG_SHOW_UI, max = audio.getStreamMaxVolume(stream);
        String direction = act.optString("direction").strip().toLowerCase(Locale.ROOT);
        if (act.has("level")) {
            int level = Math.max(0, Math.min(100, act.optInt("level")));
            audio.setStreamVolume(stream, Math.round(max * level / 100f), flags);
            return new BuddyVoice.Outcome("소리 " + level + "으로 맞췄어!", false, null);
        }
        switch (direction) {
            case "mute" -> { audio.adjustStreamVolume(stream, android.media.AudioManager.ADJUST_MUTE, flags); return new BuddyVoice.Outcome("소리 껐어.", false, null); }
            case "unmute" -> { audio.adjustStreamVolume(stream, android.media.AudioManager.ADJUST_UNMUTE, flags); return new BuddyVoice.Outcome("소리 다시 켰어!", false, null); }
            default -> {
                boolean up = !"down".equals(direction); int steps = Math.max(1, Math.min(max, act.optInt("steps", 2)));
                for (int i = 0; i < steps; i++) audio.adjustStreamVolume(stream, up ? android.media.AudioManager.ADJUST_RAISE : android.media.AudioManager.ADJUST_LOWER, i == steps - 1 ? flags : 0);
                return new BuddyVoice.Outcome(up ? "소리 키웠어!" : "소리 줄였어.", false, null);
            }
        }
    }
    /** The screen's brightness: up or down a fifth, or a level (0–100); auto brightness off. Needs 시스템 설정 변경 (as rotation). */
    private static BuddyVoice.Outcome brightness(Context context, JSONObject act, boolean overlay) {
        if (!android.provider.Settings.System.canWrite(context)) {
            Intent allow = new Intent(android.provider.Settings.ACTION_MANAGE_WRITE_SETTINGS, android.net.Uri.parse("package:" + context.getPackageName())).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
            try { DeviceActionRunner.start(context, allow, overlay); } catch (RuntimeException ignored) { /* Said below. */ }
            return fail("밝기를 바꾸려면 '시스템 설정 변경'을 허용해 줘. 허용 화면을 열었어.", "writeSettings");
        }
        android.content.ContentResolver settings = context.getContentResolver();
        try {
            int now = android.provider.Settings.System.getInt(settings, android.provider.Settings.System.SCREEN_BRIGHTNESS, 128);
            String direction = act.optString("direction").strip().toLowerCase(Locale.ROOT);
            int to = act.has("level") ? Math.round(255 * Math.max(0, Math.min(100, act.optInt("level"))) / 100f) : "down".equals(direction) ? now - 51 : now + 51;
            to = Math.max(5, Math.min(255, to));
            android.provider.Settings.System.putInt(settings, android.provider.Settings.System.SCREEN_BRIGHTNESS_MODE, android.provider.Settings.System.SCREEN_BRIGHTNESS_MODE_MANUAL);
            android.provider.Settings.System.putInt(settings, android.provider.Settings.System.SCREEN_BRIGHTNESS, to);
            return new BuddyVoice.Outcome(act.has("level") ? "밝기 " + Math.max(0, Math.min(100, act.optInt("level"))) + "으로 맞췄어!" : to > now ? "화면 밝게 했어!" : "화면 어둡게 했어.", false, null);
        } catch (RuntimeException refused) { return fail("밝기를 못 바꿨어.", ""); }
    }
    /** After a start: nothing to add when it opened, the way to open it when Android only let a notification through. */
    /** started, saying what was opened (said: "" for nothing) when it opened. */
    private static BuddyVoice.Outcome saying(Context context, String route, String said) {
        return DeviceActionRunner.started(route) ? new BuddyVoice.Outcome(said, true, null) : started(context, route, said, true);
    }
    private static BuddyVoice.Outcome started(Context context, String route, String opened, boolean leaves) {
        if (DeviceActionRunner.started(route)) return new BuddyVoice.Outcome("", leaves, null);
        return "locked".equals(route) ? fail("화면이 잠겨 있어서 못 열었어. 잠금을 풀고 다시 말해 줘.", "") : fail("지금은 바로 열 수가 없어. 다른 앱 위에 표시 권한을 켜 주면 바로 열 수 있어.", "overlay");
    }
    /** The app's own launcher intent, started the way Android allows now; a work-profile app through LauncherApps. */
    private static String open(Context context, LauncherActivityInfo info, boolean overlay) {
        if (!android.os.Process.myUserHandle().equals(info.getUser())) {
            try { context.getSystemService(LauncherApps.class).startMainActivity(info.getComponentName(), info.getUser(), null, null); return "app"; }
            catch (RuntimeException refused) { return "notification"; }
        }
        Intent main = new Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER).setComponent(info.getComponentName())
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_RESET_TASK_IF_NEEDED);
        return DeviceActionRunner.start(context, main, overlay);
    }

    /** Names people say for apps whose label is in another script or a nickname. */
    private static final Map<String, String> APP_ALIASES = Map.ofEntries(Map.entry("유튜브", "youtube"), Map.entry("크롬", "chrome"), Map.entry("인스타", "instagram"),
        Map.entry("인스타그램", "instagram"), Map.entry("유튜브뮤직", "youtubemusic"), Map.entry("유튜브음악", "youtubemusic"), Map.entry("와이티뮤직", "ytmusic"), Map.entry("넷플릭스", "netflix"), Map.entry("디스코드", "discord"), Map.entry("카톡", "카카오톡"), Map.entry("지메일", "gmail"),
        Map.entry("구글지도", "지도"), Map.entry("구글맵", "지도"), Map.entry("트위터", "x"), Map.entry("페이스북", "facebook"), Map.entry("스포티파이", "spotify"),
        Map.entry("테슬라", "tesla"), Map.entry("바이낸스", "binance"), Map.entry("챗지피티", "chatgpt"), Map.entry("클로드", "claude"), Map.entry("클로드듀엣", "claudeduet"), Map.entry("듀엣", "duet"), Map.entry("제미나이", "gemini"),
        Map.entry("트레이딩뷰", "tradingview"), Map.entry("트뷰", "tradingview"));
    /** The launchable app a spoken name means, among every profile's apps. */
    static LauncherActivityInfo findApp(Context context, String spoken) {
        LauncherApps launcher = context.getSystemService(LauncherApps.class); if (launcher == null) return null;
        Map<String, String[]> apps = new HashMap<>(); Map<String, LauncherActivityInfo> infos = new HashMap<>();
        try {
            for (UserHandle u : launcher.getProfiles()) for (LauncherActivityInfo info : launcher.getActivityList(null, u)) {
                String id = info.getComponentName().flattenToShortString() + "#" + u.hashCode();
                apps.put(id, new String[]{label(info), info.getApplicationInfo().packageName}); infos.put(id, info);
            }
        } catch (RuntimeException unreadable) { return null; }
        String id = bestApp(apps, spoken);
        return id == null ? null : infos.get(sameLabel(apps, id, spoken));
    }
    /**
     * Of apps shown by one name, the one the words said mean by its package (Claude Duet were it shown as Claude too: its
     * package has the word 듀엣 is); with no word to tell them, the one whose package ends in the name (com.anthropic.claude).
     */
    static String sameLabel(Map<String, String[]> apps, String id, String spoken) {
        String label = apps.get(id)[0];
        java.util.List<String> same = new java.util.ArrayList<>();
        for (Map.Entry<String, String[]> e : apps.entrySet()) if (label.equals(e.getValue()[0])) same.add(e.getKey());
        if (same.size() < 2) return id;
        java.util.List<String> named = new java.util.ArrayList<>(), main = new java.util.ArrayList<>();
        for (String s : same) {
            String pkg = apps.get(s)[1] == null ? "" : apps.get(s)[1].toLowerCase(Locale.ROOT);
            if (dev.jun.gyeot.core.AppNames.namedBy(spoken, label + " " + pkg.replaceAll("[._]", " "), APP_ALIASES)) named.add(s);
            if (pkg.endsWith("." + appKey(label))) main.add(s);
        }
        if (named.size() == 1) return named.get(0);
        if (main.size() == 1 && (named.isEmpty() || named.contains(main.get(0)))) return main.get(0);
        return id;
    }
    /**
     * The installed app whose label is exactly the spoken name (or that name's known alias), else null: 기기 안 (core/LocalAnswers)
     * opens or closes an app with no model only then; a name that is only like a label goes to the brain as before. Off the main thread.
     */
    static LauncherActivityInfo exactApp(Context context, String spoken) {
        LauncherActivityInfo info = findApp(context, spoken);
        if (info == null) return null;
        String want = appKey(spoken).replaceAll("앱$|어플$", ""), label = appKey(label(info)), alias = APP_ALIASES.getOrDefault(want, "");
        // Or the label word for word in Hangul ("클로드 듀엣" is Claude Duet: AppNames.sameName).
        return !want.isEmpty() && (label.equals(want) || !alias.isEmpty() && label.equals(alias)
            || dev.jun.gyeot.core.AppNames.sameName(spoken, label(info), APP_ALIASES)) ? info : null;
    }
    /** Of apps (id → {label, package}), the one a spoken name means: the same label, else one starting with it, else one containing it; shorter first. */
    static String bestApp(Map<String, String[]> apps, String spoken) {
        String id = exactOrPart(apps, spoken);
        // The very name first; then a label in Latin letters the words name word by word ("클로드 듀엣", "Claude 듀엣" → Claude
        // Duet), before a label that only holds a word said (Claude, in "Claude 듀엣", scored as part of it).
        if (id != null && sameKey(apps.get(id)[0], spoken)) return id;
        java.util.List<String> labels = new java.util.ArrayList<>(); for (String[] v : apps.values()) labels.add(v[0]);
        String named = dev.jun.gyeot.core.AppNames.byWords(spoken, labels, APP_ALIASES, false);
        if (named != null) for (Map.Entry<String, String[]> e : apps.entrySet()) if (named.equals(e.getValue()[0])) return e.getKey();
        if (id != null) return id;
        // Two apps shown by one name (Claude Duet were it shown as Claude): their packages' words tell them apart.
        Map<String, Integer> shown = new HashMap<>(); for (String[] v : apps.values()) shown.merge(v[0], 1, Integer::sum);
        Map<String, String> byPackage = new HashMap<>();
        for (Map.Entry<String, String[]> e : apps.entrySet()) {
            String pkg = e.getValue()[1] == null ? "" : e.getValue()[1].toLowerCase(Locale.ROOT);
            if (shown.getOrDefault(e.getValue()[0], 0) > 1 && !pkg.isEmpty()) byPackage.put(e.getValue()[0] + " " + pkg.replaceAll("[._]", " "), e.getKey());
        }
        String twin = byPackage.isEmpty() ? null : dev.jun.gyeot.core.AppNames.byWords(spoken, byPackage.keySet(), APP_ALIASES, false);
        if (twin != null) return byPackage.get(twin);
        // No label is or holds the name: the one that sounds like it ("룰리앱", as a recognizer wrote 루리웹; core/AppNames).
        String near = dev.jun.gyeot.core.AppNames.closest(spoken, labels);
        if (near != null) for (Map.Entry<String, String[]> e : apps.entrySet()) if (near.equals(e.getValue()[0])) return e.getKey();
        return null;
    }
    /**
     * The one installed app a spoken name means with no model asked (음성조작 모드's "<앱> 열어 줘 · 들어가 줘 · 켜 줘 · 실행해 줘":
     * a model thought 15 s over it): its label as shown, or null when none or more than one fits (core/AppNames.one; exactOnly
     * while a song plays). Off the main thread.
     */
    static String oneApp(Context context, String spoken, boolean exactOnly) {
        // This app's own screen by a name only it goes by ("AI 브라우저", "들퍼레 브라우저"): open_app takes it there (ownScreen).
        String own = dev.jun.gyeot.core.AppNavigation.ownScreenNamed(spoken);
        if (!own.isEmpty() && dev.jun.gyeot.core.AppNavigation.ownFirst(spoken)) return spoken.strip();
        java.util.List<String> labels = labels(context);
        String app = labels.isEmpty() ? null : dev.jun.gyeot.core.AppNames.one(spoken, labels, APP_ALIASES, exactOnly || !own.isEmpty());
        // No installed app, but this app's own screen by its whole name ("마이튜브 켜 줘", "브라우저 열어 줘"): there.
        if (app == null && !own.isEmpty()) return spoken.strip();
        // "크롬 브라우저 열어줄래?" (2026-12-08 18:39: no app by that whole name, so 디시전 and a model took 13.8 s): the name
        // without its kind word ("브라우저", "앱", "어플") is the app's.
        if (app == null && !labels.isEmpty()) {
            String bare = spoken == null ? "" : spoken.strip().replaceFirst("\\s*(?:웹\\s*)?(?:브라우저|앱|어플|어플리케이션|애플리케이션)$", "").strip();
            if (!bare.isEmpty() && bare.length() < spoken.strip().length() && dev.jun.gyeot.core.AppNavigation.ownScreenNamed(bare).isEmpty())
                app = dev.jun.gyeot.core.AppNames.one(bare, labels, APP_ALIASES, exactOnly);
            // Called an app ("베사르 민족 앱" for 배달의민족): the one app it sounds like, a little looser.
            if (app == null && !exactOnly && spoken.strip().matches(".*(?:앱|어플)$") && !bare.isEmpty()) app = dev.jun.gyeot.core.AppNames.heardApp(bare, labels);
        }
        return app;
    }
    /**
     * The installed app whose label is the spoken name or its known alias (트레이딩뷰 → TradingView), as shown; null otherwise,
     * never a guess by sound nor this app's own screens: 음성조작's order on a named app's screen (VoiceWords.appsNamed). Off the main thread.
     */
    static String installedApp(Context context, String spoken) {
        java.util.List<String> labels = labels(context);
        return labels.isEmpty() ? null : dev.jun.gyeot.core.AppNames.one(spoken, labels, APP_ALIASES, true);
    }
    /** An app's name as the launcher shows it (tests give their own: Robolectric's LauncherActivityInfo shows the package). */
    static java.util.function.Function<LauncherActivityInfo, String> labels = info -> String.valueOf(info.getLabel());
    static String label(LauncherActivityInfo info) { return labels.apply(info); }
    /** Tests put their own installed labels here (null: the launcher's). */
    static java.util.function.Supplier<java.util.List<String>> installed;
    /** Every launchable app's label (reading them the first time takes a second or two: 음성조작 모드 reads them as it starts). */
    static java.util.List<String> labels(Context context) {
        if (installed != null) return installed.get();
        java.util.List<String> out = new java.util.ArrayList<>();
        LauncherApps launcher = context.getSystemService(LauncherApps.class); if (launcher == null) return out;
        try { for (UserHandle u : launcher.getProfiles()) for (LauncherActivityInfo info : launcher.getActivityList(null, u)) out.add(label(info)); }
        catch (RuntimeException unreadable) { /* none */ }
        return out;
    }
    private static String exactOrPart(Map<String, String[]> apps, String spoken) {
        String want = appKey(spoken).replaceAll("앱$|어플$", "");
        if (want.isEmpty()) return null;
        String alias = APP_ALIASES.getOrDefault(want, "");
        String best = null; int bestScore = 0;
        for (Map.Entry<String, String[]> e : apps.entrySet()) {
            String label = appKey(e.getValue()[0]), pkg = e.getValue()[1] == null ? "" : e.getValue()[1].toLowerCase(Locale.ROOT);
            int score = label.equals(want) || !alias.isEmpty() && label.equals(alias) ? 100 : label.startsWith(want) ? 80 : label.contains(want) ? 60
                : !alias.isEmpty() && (label.contains(alias) || pkg.contains(alias)) ? 55 : want.length() >= 3 && want.contains(label) && label.length() >= 2 ? 40 : 0;
            if (score == 0) continue;
            score = score * 100 - Math.min(99, label.length());
            if (score > bestScore) { bestScore = score; best = e.getKey(); }
        }
        return best;
    }
    /** Whether a label is the spoken name itself (or its alias), 앱·어플 left off. */
    private static boolean sameKey(String label, String spoken) {
        String want = appKey(spoken).replaceAll("앱$|어플$", ""), l = appKey(label), alias = APP_ALIASES.getOrDefault(want, "");
        return !want.isEmpty() && (l.equals(want) || !alias.isEmpty() && l.equals(alias));
    }
    private static String appKey(String s) { return s == null ? "" : s.toLowerCase(Locale.ROOT).replaceAll("[\\s\\p{Punct}·]", ""); }
}
