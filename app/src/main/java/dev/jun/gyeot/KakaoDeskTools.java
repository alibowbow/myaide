package dev.jun.gyeot;

import android.app.KeyguardManager;
import android.os.Handler;
import android.os.Looper;
import dev.jun.gyeot.core.AutomationGate;
import dev.jun.gyeot.core.BuddyJobs;
import dev.jun.gyeot.core.KakaoDeskCore;
import dev.jun.gyeot.core.MacroPlay;
import dev.jun.gyeot.core.Macros;
import dev.jun.gyeot.core.PhoneGate;
import java.util.List;
import java.util.Set;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.TimeUnit;
import java.util.function.Consumer;
import org.json.JSONObject;
import static dev.jun.gyeot.core.Jsons.obj;

/** User-tapped controls within this desk. No free-form device agent, screenshots, or background replay. */
final class KakaoDeskTools {
    private static final Handler MAIN = new Handler(Looper.getMainLooper());
    private static final Set<String> ALLOWED_ACTIONS = Set.of("back", "scroll_down", "scroll_up", "tap");
    private static boolean running;
    private KakaoDeskTools() {}

    private static void requireKakao(PhoneService service) {
        if (PhoneService.overlayContext() != service || !KakaoDeskCore.PKG.equals(PhoneService.frontApp()))
            throw new IllegalStateException("카카오톡이 앞에 있을 때만 실행해요.");
    }

    static List<Macros.Macro> macros(PhoneService service) {
        return MacroBook.list(service).stream().filter(KakaoDeskTools::eligible).toList();
    }

    /** The recorder prepends an open-app marker even if recording starts inside KakaoTalk. Never replay that marker. */
    static List<Macros.Step> controls(Macros.Macro macro) {
        var steps = macro.steps();
        return !steps.isEmpty() && Macros.OPEN.equals(steps.get(0).kind()) && KakaoDeskCore.PKG.equals(steps.get(0).app())
            && !steps.get(0).secret() && !steps.get(0).stop() ? steps.subList(1, steps.size()) : steps;
    }

    static Macros.Step step(String label) {
        String app = KakaoDeskCore.PKG;
        return switch (label) {
            case "채팅", "검색", "친구" -> Macros.Step.of(Macros.TAP, app, new Macros.Target("", label, "", "", "", "", 0, null, null, false, null), 0);
            case "위로", "아래로" -> new Macros.Step(Macros.SCROLL, app, "", null, "", label.equals("위로") ? "up" : "down", 0, false, false);
            case "뒤로" -> Macros.Step.of(Macros.BACK, app, null, 0);
            default -> throw new IllegalArgumentException("지원하지 않는 동작이에요.");
        };
    }
    static void save(android.content.Context context, String name, List<Macros.Step> steps) {
        var macro = new Macros.Macro("", name.strip(), steps, System.currentTimeMillis(), 0, 0, "", Macros.EXPLICIT_STEPS, "", KakaoDeskCore.PKG);
        if (!eligible(macro)) throw new IllegalArgumentException("카톡에서 실행할 동작을 1~24개 골라 주세요.");
        MacroBook.change(context, all -> Macros.save(all, macro));
    }

    static boolean eligible(Macros.Macro macro) {
        if (macro == null || macro.learned() || macro.slotted()) return false;
        List<Macros.Step> steps = controls(macro);
        if (steps.isEmpty() || steps.size() > 24) return false;
        for (var step : steps) {
            if (!KakaoDeskCore.PKG.equals(step.app()) || step.secret() || step.stop()
                || !Set.of(Macros.TAP, Macros.SCROLL, Macros.BACK).contains(step.kind())) return false;
            if (Macros.TAP.equals(step.kind()) && (step.target() == null || step.target().label().isBlank()
                || AutomationGate.kind(step.target().label()) != AutomationGate.Kind.OTHER)) return false;
        }
        return true;
    }

    private record Lease(PhoneGate.Task task, boolean armedHere) {}

    private static Lease begin(PhoneService service, AppStore store) {
        requireKakao(service);
        if (!store.phoneControl()) throw new IllegalStateException("설정에서 폰 조작 허용을 먼저 켜 주세요.");
        if (running || MacroRecorder.recording() || BuddyJobs.running().stream().anyMatch(j -> BuddyJobs.PHONE.equals(j.kind)))
            throw new IllegalStateException("다른 폰 작업이나 녹화가 끝난 뒤 실행해 주세요.");
        boolean armedHere = !PhoneService.gate.armed();
        if (armedHere) PhoneService.arm();
        Lease lease = new Lease(PhoneService.gate.task(), armedHere);
        running = true;
        return lease;
    }

    private static void end(Lease lease) {
        running = false;
        if (lease.armedHere()) try {
            PhoneService.gate.check(lease.task().ticket);
            PhoneService.stop();
        } catch (IllegalStateException stopped) { /* Do not stop a newer session. */ }
    }

    static void phone(PhoneService service, AppStore store, String action, Consumer<String> feedback) {
        String command = switch (action == null ? "" : action) {
            case "back" -> "back"; case "down" -> "scroll_down"; case "up" -> "scroll_up"; default -> "";
        };
        if (command.isEmpty()) { feedback.accept("지원하지 않는 동작이에요."); return; }
        Lease lease;
        try { lease = begin(service, store); }
        catch (RuntimeException refused) { feedback.accept(refused.getMessage()); return; }
        Runnable guard = () -> { requireKakao(service); lease.task().check(); };
        try {
            PhoneService.run("phone_action", obj("action", command), lease.task().ticket, guard, "카카오톡 화면에서 " + action, false,
                result -> MAIN.post(() -> { end(lease); feedback.accept(result != null && result.optBoolean("ok") ? "동작을 실행했어요."
                    : result == null ? "동작을 확인하지 못했어요." : result.optString("error", "동작을 확인하지 못했어요.")); }));
        } catch (RuntimeException refused) { end(lease); feedback.accept(refused.getMessage()); }
    }

    /** Call after the user confirms this exact macro by name in the still-visible Kakao workspace. */
    static void runMacro(PhoneService service, AppStore store, String id, java.util.function.IntConsumer progress, Consumer<String> feedback) {
        Macros.Macro original = MacroBook.byId(service, id);
        if (!eligible(original)) { feedback.accept("카톡 안에서만 실행하는 매크로를 찾지 못했어요."); return; }
        Macros.Macro macro = original.withSteps(controls(original));
        Lease lease;
        try { lease = begin(service, store); }
        catch (RuntimeException refused) { feedback.accept(refused.getMessage()); return; }
        long expires = android.os.SystemClock.uptimeMillis() + 30_000;
        Runnable guard = () -> {
            requireKakao(service); lease.task().check();
            if (android.os.SystemClock.uptimeMillis() >= expires) throw new IllegalStateException("화면을 확인해 주세요. 매크로 실행 시간이 끝났어요.");
        };
        Thread thread = new Thread(() -> {
            String line;
            try {
                MacroPlay.Phone phone = new MacroPlay.Phone() {
                    public JSONObject read() throws Exception {
                        var result = new CompletableFuture<JSONObject>();
                        PhoneService.macroScreen(lease.task().ticket, guard, result::complete);
                        return result.get(12, TimeUnit.SECONDS);
                    }
                    public JSONObject act(JSONObject args, String goal) throws Exception {
                        if (!ALLOWED_ACTIONS.contains(args.optString("action"))) return obj("ok", false, "error", "카톡 작업대에서 허용하지 않는 동작이에요.");
                        var result = new CompletableFuture<JSONObject>();
                        PhoneService.run("phone_action", args, lease.task().ticket, guard, goal, false, result::complete);
                        return result.get(12, TimeUnit.SECONDS);
                    }
                    public boolean locked() {
                        var keyguard = service.getSystemService(KeyguardManager.class);
                        return keyguard != null && keyguard.isDeviceLocked();
                    }
                    public void check() { guard.run(); }
                    public void sleep(long ms) throws InterruptedException { Thread.sleep(ms); }
                    public long now() { return android.os.SystemClock.uptimeMillis(); }
                };
                MacroPlay.steps(macro, phone, new MacroPlay.Hooks() {
                    @Override public void step(int i, Macros.Step step) { progress.accept(i + 1); }
                }, true, "카톡 안에서 저장한 매크로를 실행", new int[]{0}, 0);
                // MacroPlay treats scrolling as a hint when looking for a following control. Replay a final explicit scroll.
                Macros.Step last = macro.steps().get(macro.steps().size() - 1);
                if (!Macros.EXPLICIT_STEPS.equals(macro.kind()) && Macros.SCROLL.equals(last.kind())) {
                    var result = phone.act(Macros.action(last), "카카오톡에서 저장한 스크롤을 실행");
                    if (!result.optBoolean("ok")) throw new IllegalStateException(result.optString("error", "스크롤되지 않았어요."));
                }
                line = "‘" + macro.name() + "’ 실행을 마쳤어요.";
            } catch (Exception stopped) { line = stopped.getMessage() == null ? "매크로가 중단됐어요." : stopped.getMessage(); }
            String result = line;
            MAIN.post(() -> { end(lease); feedback.accept(result); });
        }, "kakao-desk-macro");
        thread.setDaemon(true);
        thread.start();
    }
}
