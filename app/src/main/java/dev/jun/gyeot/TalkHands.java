package dev.jun.gyeot;

import android.content.Context;
import dev.jun.gyeot.core.DecisionChoice;
import dev.jun.gyeot.core.DecisionPhone;
import dev.jun.gyeot.core.VoiceControl;
import dev.jun.gyeot.core.VoiceDecision;
import dev.jun.gyeot.core.VoiceWords;
import java.util.List;
import java.util.Set;
import java.util.concurrent.atomic.AtomicReference;
import org.json.JSONObject;

/**
 * 음성 대화's phone use the way 음성조작 does it (준, 2026-12-07: "지금 음성대화에선 폰유즈가 느리거든 그게 음성조작모드의 방법을
 * 제대로 활용을 안 한 것 같아"). Before, the talk model drove every phone step itself — phone_status, phone_screen, phone_action,
 * phone_screen again — one model turn each, so "카톡 열어 줘" took three or four turns before a word. Now the talk model hands the
 * user's words to phone_task once, and the phone decides as 음성조작 does: first on the phone with no AI (VoiceWords.local: open or
 * close an app by its name, home, back, recent apps, the volume, the brightness, the flashlight, the screen's direction, a quick
 * setting, the LP page, a website, the end of road guidance), then one pick of the 폰 조작 디시전 chosen for this voice
 * (Decisions: Gemini 디시전 or GPT 디시전, whichever company the voice is) among the same choices plus what the screen in front
 * shows, and BuddyActs does it — the runner 음성조작 and 퍼레 share, with its gates. A task of several steps, a send, a call, a
 * message, an alarm or anything the decision is not sure of is not done here: phone_task goes on as before (macros, then the
 * decision step by step), and the talk model asks before a send.
 */
final class TalkHands {
    private TalkHands() {}

    /** What is done here: quick and undone in a moment, nothing that sends, calls, pays or writes. */
    static final Set<String> TOOLS = Set.of("open_app", "close_app", "phone_key", "volume", "brightness", "torch", "rotation", "video_fullscreen",
        "media", "phone_setting", "home_page", "open_url", "youtube_channel", "navigate_end", "browser_tab", "self_open", "tap", "screen_width", "split_screen");

    /** What was done: act (with "tool"), the line BuddyActs said, ok when it did it, by "말에서 바로" or the decision's name. */
    record Done(JSONObject act, String line, boolean ok, String by) {
        JSONObject result() {
            return dev.jun.gyeot.core.Jsons.obj("ok", ok, "finished", ok, "outcome", ok ? "done_on_phone" : "not_done", "done", line, "by", by,
                "say", ok ? "The app already did it on the phone. Say it in a few words; do not call a phone tool for it again." : "It could not be done: say why in one sentence.");
        }
    }

    /** Seams: what runs an act and what reads the screen in front (tests put their own). */
    interface Runner { BuddyVoice.Outcome run(Context c, JSONObject act, String words, boolean overlay); }
    static volatile Runner runner = (c, act, words, overlay) -> BuddyActs.run(c, act, words, overlay, false, null, false);
    static final java.util.function.BiFunction<Context, String, JSONObject> DEFAULT_SCREENS = TalkHands::screen;
    static volatile java.util.function.BiFunction<Context, String, JSONObject> screens = DEFAULT_SCREENS;
    static volatile java.util.function.BiFunction<Context, JSONObject, JSONObject> taps = TalkHands::tap;
    static volatile java.util.function.Function<Context, List<VoiceDecision.App>> apps = VoiceControlService::launcherApps;

    /**
     * The words done at once, or null when they are not for here (phone_task then goes on as before). Not on the main thread.
     * playing: something plays (a bare 멈춰 is the music's then). navigating: road guidance runs. overlay: an activity may be started.
     */
    static Done quick(Context c, AppStore store, String words, DecisionChoice.Resolved decision, boolean playing, boolean navigating, boolean overlay,
                      AtomicReference<Runnable> cancel) {
        String said = words == null ? "" : words.strip();
        if (said.length() < 2) return null;
        // 1. On the phone, with no AI: 음성조작's own reading of the words.
        List<dev.jun.gyeot.core.SavedPlaces.Saved> places;
        try { places = store.savedPlaces(); } catch (RuntimeException unreadable) { places = List.of(); }
        VoiceWords.Local local = VoiceWords.local(said, false, playing, navigating, places, (name, exact) -> BuddyActs.oneApp(c, name, exact), List.of(), HomeActivity.lpInFront());
        // Words said in two sentences ("홈 화면을 안 갔잖아. 빨리 홈 화면을 먼저 가야지"): the last one, when it alone is the order.
        String last = lastSentence(said);
        if (!"do".equals(local.kind()) && !last.equals(said)) {
            VoiceWords.Local alone = VoiceWords.local(last, false, playing, navigating, places, (name, exact) -> BuddyActs.oneApp(c, name, exact), List.of(), HomeActivity.lpInFront());
            if ("do".equals(alone.kind()) && alone.act() != null) { local = alone; said = last; }
        }
        if ("do".equals(local.kind()) && local.act() != null) {
            Done d = act(c, store, local.act(), said, playing, overlay, "말에서 바로");
            if (d != null) return d;
        }
        // A place of this app's screen in front, named whole ("추천 보여줘" over 메타 레이더), as 음성조작 does.
        if (!playing) {
            String place = screenPlaces.apply(said);
            if (!place.isEmpty()) {
                store.phoneLog("  · 음성 대화 · 화면에서 바로 엶 · " + place);
                return new Done(dev.jun.gyeot.core.Jsons.obj("tool", "self_open", "screen", place), place + " 열었어요", true, "말에서 바로");
            }
        }
        // The words on a control of the screen in front ("아, 개념 글 들어가보자" over a site in Chrome, "길 찾기 눌러 줘"): pressed with
        // no AI when exactly one control says them (2026-12-08 19:11: a hidden AI 브라우저 task ran 15.7 s and the screen stayed).
        Done pressed = pressSaid(c, said, playing);
        if (pressed != null) return pressed;
        // 2. One pick of the 폰 조작 디시전 among what the phone offers (VoiceDecision), the screen in front included.
        DecisionPhone.Client client = Decisions.client(store, decision, UsageLedger.VOICE, cancel, "voice_intent");
        if (client == null) return null;
        // The screen in front as a picture too (core/DecisionPicture), taken while the screen is read.
        java.util.concurrent.CompletableFuture<String> shot = java.util.concurrent.CompletableFuture.supplyAsync(() -> dev.jun.gyeot.core.DecisionPicture.camera.get());
        JSONObject screen = PhoneService.connected() && PhoneService.gate.armed() ? screens.apply(c, said) : null;
        List<VoiceDecision.App> launcher;
        try { launcher = apps.apply(c); } catch (RuntimeException unreadable) { launcher = List.of(); }
        VoiceDecision.Options options = VoiceDecision.options(said, launcher, screen, new java.util.ArrayList<>(dev.jun.gyeot.core.QuickToggles.ids()), navigating, "", false);
        String input = "음성 대화 중에 주인이 폰에 시킨 말: “" + said + "”" + (playing ? "\n지금 음악이나 영상이 나오고 있어요." : "") + (navigating ? "\n지금 길안내 중이에요." : "");
        long started = System.nanoTime();
        JSONObject response;
        String picture; try { picture = shot.get(dev.jun.gyeot.core.DecisionPicture.WAIT_MS, java.util.concurrent.TimeUnit.MILLISECONDS); } catch (Exception none) { picture = null; }
        try { response = client.decide(VoiceDecision.request(input, options, picture)); }
        catch (Exception failed) {
            store.phoneLog("  · 음성 대화 · " + Decisions.name(decision) + "가 답하지 못함 · " + MyTubeActivity.friendly(failed, failed.getClass().getSimpleName()));
            return null;
        }
        VoiceDecision.Choice choice = VoiceDecision.choice(response, options);
        store.phoneLog("  · 음성 대화 · " + Decisions.name(decision) + " · " + VoiceDecision.log(choice) + " · " + (System.nanoTime() - started) / 1_000_000 + "ms"
            + (picture == null ? "" : response.has(dev.jun.gyeot.core.DecisionPicture.REFUSED_KEY) ? " · 그림은 거절돼 글만" : " · 화면 그림"));
        if (choice.unsure() || choice.act() == null) return null;
        JSONObject act = choice.act();
        if ("tap".equals(act.optString("act"))) {
            JSONObject tap = dev.jun.gyeot.core.Jsons.copy(act); dev.jun.gyeot.core.Jsons.put(tap, "tool", "tap"); dev.jun.gyeot.core.Jsons.put(tap, "request", said);
            if (VoiceControl.confirmFirst(tap, playing)) return null;
            JSONObject done = taps.apply(c, tap);
            client.outcome(response.optString("_decisionId"),done);
            boolean ok = done != null && done.optBoolean("ok");
            return new Done(tap, "‘" + tap.optString("label") + (ok ? "’ 눌렀어요" : "’ 못 눌렀어요"), ok, Decisions.name(decision));
        }
        if (!"do".equals(act.optString("act"))) return null;
        var result=act(c,store,act,said,playing,overlay,Decisions.name(decision));
        if(result!=null)client.outcome(response.optString("_decisionId"),dev.jun.gyeot.core.Jsons.obj("ok",result.ok()));
        return result;
    }

    /** A phone task on an app: its label and the request (the words, with a chart's symbol and candle beside them). */
    record AppTask(String app, String request) {
        JSONObject args() { return dev.jun.gyeot.core.Jsons.obj("request", request, "app", app); }
    }
    /** Seam: the app in front (its package), "" when unknown (tests put their own). */
    static volatile java.util.function.Supplier<String> front = () -> { String p = PhoneService.frontApp(); return p == null ? "" : p; };
    /** Seam: the installed app the words name by its label or alias, null when none (tests put their own). */
    static volatile java.util.function.BiFunction<Context, String, String> installed = BuddyActs::installedApp;
    /**
     * The words as a phone task on an app, as 음성조작 does it (VoiceControlService.onScreen): an order on a screen ("트레이딩뷰에서
     * 이더리움 차트 띄워줘", "이더리움 차트 켜줄래" over TradingView, "5080 컴퓨터 검색해 줘" over 쿠팡) on the installed app it names,
     * else on the app in front when that is a real app (not this one, the system UI or the home screen). Null otherwise, and
     * for words naming the AI 브라우저 (its own task). 2026-12-08 21:35–21:37: the talk's hands sent the first to search_web
     * ("야후 파이낸스에서 … 띄워뒀어") and the second to a hidden AI 브라우저 tab ("트레이딩뷰에서 ETH 차트로 전환해서 띄워놓고
     * 있어"), and TradingView on the phone never moved.
     */
    static AppTask appTask(Context c, String words) {
        if (words == null || words.isBlank() || dev.jun.gyeot.core.AppNavigation.namesOwnBrowser(words)) return null;
        if (!VoiceWords.screenOrder(words) && !VoiceWords.screenShow(words) && VoiceWords.searchSaid(words).isEmpty()) return null;
        java.util.List<String> named = new java.util.ArrayList<>(VoiceWords.appsNamed(words)); named.addAll(VoiceWords.appsLed(words));
        for (String name : named) {
            String app = installed.apply(c, name);
            if (app != null) return new AppTask(app, VoiceControlService.jobRequest(words));
        }
        String pkg = front.get();
        if (pkg == null || pkg.isEmpty() || pkg.equals(c.getPackageName()) || pkg.startsWith("com.android.systemui") || VoiceControlService.homes(c).contains(pkg)) return null;
        return new AppTask(MediaNow.label(c, pkg), VoiceControlService.jobRequest(words));
    }

    /** The last sentence of words said in more than one ("…갔잖아. 빨리 …가야지" → "빨리 …가야지"), else the words. */
    static String lastSentence(String words) {
        String[] parts = words.strip().replaceAll("[.!?。！？]+$", "").split("[.!?。！？]+\\s+");
        String last = parts[parts.length - 1].strip();
        return parts.length > 1 && last.length() >= 2 ? last : words.strip();
    }
    /** Seam: opens a place of this app's screen in front by its name (FrontAgent.openPlace), "" when none (tests put their own). */
    static volatile java.util.function.Function<String, String> screenPlaces = FrontAgent::openPlace;
    /**
     * "<글자> 눌러 줘" or "<글자> 들어가 줘 · 들어가보자 · 열어 줘" (no app of that name: the local reading came first): the one
     * clickable control on the screen in front that says those words, pressed through the gate as the decision's tap. Only with
     * 폰 조작 on; a control that sends, calls or pays is the talk's to ask about first (null).
     */
    private static Done pressSaid(Context c, String words, boolean playing) {
        String label = VoiceWords.pressSaid(words);
        if (label.isEmpty()) label = VoiceWords.opens(words).replaceAll("\\s*(?:바로\\s*가기)$", "").strip();
        if (label.length() < 2) return null;
        if (screens == DEFAULT_SCREENS && !(PhoneService.connected() && PhoneService.gate.armed())) return null;
        JSONObject screen = screens.apply(c, words);
        JSONObject tap = screen == null ? null : VoiceDecision.pressed(screen, label);
        if (tap == null) return null;
        dev.jun.gyeot.core.Jsons.put(tap, "request", words);
        if (VoiceControl.confirmFirst(tap, playing)) return null;
        JSONObject done = taps.apply(c, tap);
        boolean ok = done != null && done.optBoolean("ok");
        return new Done(tap, "‘" + tap.optString("label") + (ok ? "’ 눌렀어요" : "’ 못 눌렀어요"), ok, "말에서 바로");
    }
    /** One act through BuddyActs when it is one done here and needs no yes first; null otherwise. */
    private static Done act(Context c, AppStore store, JSONObject chosen, String words, boolean playing, boolean overlay, String by) {
        JSONObject meant = VoiceWords.meant(chosen, words);
        String tool = meant.optString("tool");
        if (!TOOLS.contains(tool)) return null;
        if (VoiceControl.confirmFirst(meant, playing, words, false)) return null;
        BuddyVoice.Outcome o;
        try { o = runner.run(c, meant, words, overlay); }
        catch (RuntimeException failed) { store.phoneLog("  · 음성 대화 · 바로 하기 실패 · " + tool + " · " + failed); return null; }
        if (o == null) return null;
        // A question back ("…맞출까?"): the talk asks it, not this.
        if (o.confirm() != null) return null;
        String line = o.say() == null ? "" : o.say().strip();
        store.phoneLog("  · 음성 대화 · " + by + " · " + tool + (o.missed() ? " 못 함" : " 함") + (line.isEmpty() ? "" : " · " + line));
        return new Done(meant, line, !o.missed(), by);
    }

    private static JSONObject screen(Context c, String words) { return phone("phone_screen", new JSONObject(), words, 1_500); }
    private static JSONObject tap(Context c, JSONObject tap) {
        return phone("phone_action", dev.jun.gyeot.core.Jsons.obj("action", "tap", "snapshot_id", tap.optString("snapshot_id"), "element", tap.optString("element")), tap.optString("request"), 4_000);
    }
    private static JSONObject phone(String tool, JSONObject args, String words, long waitMs) {
        try {
            long ticket = PhoneService.gate.ticket();
            java.util.concurrent.CompletableFuture<JSONObject> done = new java.util.concurrent.CompletableFuture<>();
            PhoneService.run(tool, args, ticket, () -> {}, words, false, done::complete);
            JSONObject got = done.get(waitMs, java.util.concurrent.TimeUnit.MILLISECONDS);
            return got != null && got.optBoolean("ok") ? got : null;
        } catch (Exception unread) { return null; }
    }
}
