package dev.jun.gyeot;

import android.app.KeyguardManager;
import android.os.Handler;
import android.os.Looper;
import dev.jun.gyeot.core.AutomationGate;
import dev.jun.gyeot.core.BuddyJobs;
import dev.jun.gyeot.core.DecisionPhone;
import dev.jun.gyeot.core.KakaoDeskCore;
import dev.jun.gyeot.core.MacroPlay;
import dev.jun.gyeot.core.Macros;
import dev.jun.gyeot.core.PhoneGate;
import dev.jun.gyeot.core.PhoneAgent;
import dev.jun.gyeot.core.PhonePlans;
import dev.jun.gyeot.core.PhoneTools;
import dev.jun.gyeot.core.MainRequest;
import java.util.List;
import java.util.Set;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicReference;
import java.util.function.Consumer;
import org.json.JSONObject;
import static dev.jun.gyeot.core.Jsons.obj;

/** Current, user-started Kakao tasks share the phone executor with macro playback. */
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

    record Lease(PhoneGate.Task task, boolean armedHere) {}

    private static Lease begin(PhoneService service, AppStore store) {
        requireKakao(service);
        return beginBound(store);
    }
    static Lease beginBound(AppStore store) {
        if (!store.phoneControl()) throw new IllegalStateException("설정에서 폰 조작 허용을 먼저 켜 주세요.");
        if (running || MacroRecorder.recording() || BuddyJobs.running().stream().anyMatch(j -> BuddyJobs.PHONE.equals(j.kind)))
            throw new IllegalStateException("다른 폰 작업이나 녹화가 끝난 뒤 실행해 주세요.");
        boolean armedHere = !PhoneService.gate.armed();
        if (armedHere) PhoneService.arm();
        Lease lease = new Lease(PhoneService.gate.task(), armedHere);
        running = true;
        return lease;
    }

    static void end(Lease lease) {
        running = false;
        if (lease.armedHere()) try {
            PhoneService.gate.check(lease.task().ticket);
            PhoneService.stop();
        } catch (IllegalStateException stopped) { /* Do not stop a newer session. */ }
    }

    enum Brain {
        MODEL("AI 모델"), GPT("GPT 디시전"), GEMINI("Gemini 디시전");
        final String label;
        Brain(String label) { this.label=label; }
    }
    private static final Set<String> CHAT_MOVES=Set.of("tap","long_press","set_text","send","press_enter",
        "scroll_up","scroll_down","back","wait");
    static void requireChatMove(String name, JSONObject args) {
        if ("phone_screen".equals(name)) return;
        if (!"phone_action".equals(name) || !CHAT_MOVES.contains(args.optString("action")))
            throw new IllegalStateException("카톡 화면 안에서 실행할 수 있는 동작을 골라 주세요.");
    }
    static void requireChatResult(JSONObject observation) {
        if (observation == null) return;
        if ((observation.has("app") || observation.has("snapshot_id")) && !KakaoDeskCore.PKG.equals(observation.optString("app")))
            throw new IllegalStateException("카톡을 벗어나 작업을 멈췄어요.");
        if (observation.has("screen_after")) requireChatResult(observation.optJSONObject("screen_after"));
    }
    static String typing(String goal,String explicit) {
        if (!explicit.isBlank()) return explicit;
        var quote=java.util.regex.Pattern.compile("[“‘\"']([^“”‘’\"']+)[”’\"']").matcher(goal);
        if (!quote.find()) return "";
        String text=quote.group(1);
        return quote.find() ? "" : text;
    }
    static Brain brain(AppStore store) {
        try { return Brain.valueOf(store.settings.getString("kakaoDeskBrain","MODEL")); }
        catch (IllegalArgumentException changed) { return Brain.MODEL; }
    }
    interface GoalDone { void accept(boolean ok,String outcome,boolean possibleSend,String typed); }
    static void goal(PhoneService service, AppStore store, Brain brain, boolean handoff, KakaoModels.Route route, String goal,
                     String message, KakaoChatScreen.Page origin, java.util.function.BooleanSupplier active, AtomicReference<Runnable> abort,
                     java.util.function.IntConsumer progress, Runnable transferred, GoalDone done) {
        Lease lease;
        try { lease=begin(service,store); }
        catch (RuntimeException refused) { done.accept(false,refused.getMessage(),false,""); return; }
        Runnable guard=() -> {
            lease.task().check();
            if (!active.getAsBoolean() || !store.phoneControl() || !store.screenView() || SecurityWatch.paused(service))
                throw new IllegalStateException("톡 폰유즈를 중지했어요.");
            requireKakao(service);
        };
        new Thread(() -> {
            boolean success=false; String outcome;
            var actions=new java.util.concurrent.atomic.AtomicInteger();
            var possibleSend=new java.util.concurrent.atomic.AtomicBoolean();
            var prepared=new AtomicReference<>("");
            try (var watch=PhoneService.gate.watch(lease.task().ticket,() -> {
                    Runnable cancel=abort.getAndSet(null); if (cancel!=null) cancel.run();
                }); var model=controller(store,brain,handoff,route,goal,message,guard,abort,()->MAIN.post(transferred))) {
                if (origin!=null && !KakaoDeskPhoto.sameContent(origin,KakaoChatScreen.page(service)))
                    throw new IllegalStateException("답장을 준비한 대화가 바뀌었어요. 다시 읽어 주세요.");
                String instruction=goal+(message.isBlank()?"":"\n입력할 정확한 문구: "+message);
                PhoneAgent.Tools tools=(name,args) -> {
                    Runnable dispatchGuard=origin==null?guard:()-> {
                        guard.run();
                        var current=KakaoChatScreen.layout(service);
                        if (!origin.sameRoom(current)) throw new IllegalStateException("답장을 준비한 채팅방이 바뀌었어요.");
                    };
                    var future=new CompletableFuture<JSONObject>();
                    String act="phone_action".equals(name)?args.optString("action"):"";
                    if (Set.of("send","press_enter","tap").contains(act)) possibleSend.set(true);
                    PhoneService.run(name,args,lease.task().ticket,dispatchGuard,goal,false,future::complete);
                    var result=PhoneTools.awaitResult(name,args,future,guard);
                    if (act.equals("set_text") && result.optBoolean("ok")) prepared.set(args.optString("text"));
                    if ("phone_action".equals(name) && result.optBoolean("ok")) {
                        int step=actions.incrementAndGet(); MAIN.post(() -> progress.accept(step));
                    }
                    return result;
                };
                outcome=runChat(instruction,typing(goal,message),model,tools,guard);
                success=actions.get()>0 && !dev.jun.gyeot.core.KakaoLook.replyPrompt(outcome) && !PhoneTools.claimsNoSuccess(outcome) && !outcome.startsWith(DecisionPhone.HANDED_BACK);
                if (outcome.startsWith(DecisionPhone.HANDED_BACK)) outcome="디시전이 다음 동작을 정하지 못했어요. 현재 화면을 확인해 주세요.";
            } catch (Exception failed) { outcome=failed.getMessage()==null?"톡 작업을 마치지 못했어요.":failed.getMessage(); }
            String result=outcome; boolean ok=success;
            MAIN.post(() -> { end(lease); done.accept(ok,result,possibleSend.get(),prepared.get()); });
        },"kakao-phone-task").start();
    }
    /** Why "카톡 연속 조작" ended unfinished, in this app's fixed words for the use log (never the AI's text or the screen). */
    static String why(boolean ok, String outcome) {
        if (ok || outcome == null) return "";
        if (outcome.contains("중지")) return "중지";
        if (outcome.startsWith("디시전이 다음 동작을")) return "디시전 멈춤";
        if (outcome.contains("전송 결과를 확인할 수 없어요")) return "전송 확인 못 함";
        if (outcome.contains("실행 결과를 확인할 수 없어요")) return "결과 확인 못 함";
        if (outcome.contains("API 키")) return "키 없음";
        if (outcome.contains("앞에 있을 때")) return "카톡이 앞에 없음";
        if (dev.jun.gyeot.core.PhoneTools.claimsNoSuccess(outcome)) return "AI가 못 했다고 답함";
        return "기타";
    }
    static String runChat(String instruction,String literal,PhoneAgent.Model model,PhoneAgent.Tools tools,Runnable guard) throws Exception {
        // A populated draft or the original bubble can match a completion report while the promised send has yet to happen.
        String command=instruction.split("\\n입력할 정확한 문구:",2)[0];
        boolean verifySend=!literal.isBlank() && (AutomationGate.phoneMessageRequested(command)
            || dev.jun.gyeot.core.KakaoLook.task(command,"")==dev.jun.gyeot.core.KakaoLook.Task.REPLY);
        var last=new AtomicReference<JSONObject>();
        boolean[] dispatched={false},typed={false};
        int[] beforeSend={0};
        PhoneAgent.Tools kakao=(name,args)-> {
            guard.run(); requireChatMove(name,args);
            String act="phone_action".equals(name)?args.optString("action"):"";
            boolean submit=verifySend && (act.equals("send") || act.equals("press_enter") || (act.equals("tap") && sendControl(last.get(),args)));
            if (submit) {
                if (dispatched[0]) throw new IllegalStateException("이미 전송을 눌렀어요. 대화에서 결과를 확인해 주세요.");
                if (!typed[0]) throw new IllegalStateException("작성한 답장과 입력한 문구가 일치하지 않아요.");
                beforeSend[0]=bubbleCount(last.get(),literal);
                // A transport timeout after the tap is ambiguous. Never dispatch it twice.
                dispatched[0]=true;
            }
            JSONObject result=tools.run(name,args);
            guard.run(); requireChatResult(result);
            if (verifySend && act.equals("set_text")) typed[0]=result.optBoolean("ok") && literal.equals(args.optString("text"));
            if (name.equals("phone_screen")) last.set(result);
            else if (result.has("screen_after")) last.set(result.optJSONObject("screen_after"));
            return result;
        };
        return new PhoneAgent().run(instruction,model,PhoneAgent.observingTools(kakao,guard),guard,true,(task,answer,screen,moves)-> {
            if (PhoneTools.claimsNoSuccess(answer) || answer.startsWith(DecisionPhone.HANDED_BACK)) return;
            if (moves==0 || screen==null || !screen.optBoolean("ok"))
                throw new PhoneAgent.CompletionPending("카톡 화면에서 실행 결과를 확인할 수 없어요.");
            if (verifySend && (!dispatched[0] || bubbleCount(screen,literal)<=beforeSend[0]))
                throw new PhoneAgent.CompletionPending("요청한 문구의 전송 결과를 확인할 수 없어요. 이미 누른 전송은 반복하지 마세요.");
            AutomationGate.phoneCompletion(task,answer,screen,moves);
        });
    }
    private static boolean sendControl(JSONObject screen,JSONObject args) {
        var elements=screen==null?null:screen.optJSONArray("elements");
        for (int i=0;elements!=null && i<elements.length();i++) {
            var e=elements.optJSONObject(i);
            if (e!=null && e.optString("id").equals(args.optString("element")) &&
                (isSendLabel(e.optString("text")) || isSendLabel(e.optString("desc")))) return true;
        }
        return false;
    }
    private static boolean isSendLabel(String s) { return s.strip().matches("(?i)(?:메시지\\s*)?(?:전송|보내기)(?:\\s*버튼)?|send(?: message)?"); }
    private static int bubbleCount(JSONObject screen,String literal) {
        if (screen==null) return 0;
        int count=0;
        var elements=screen.optJSONArray("elements"); String needle=literal.replaceAll("\\s+"," ").strip();
        for (int i=0;elements!=null && i<elements.length();i++) {
            var e=elements.optJSONObject(i);
            if (e==null || e.optString("flags").contains("edit") || e.optString("role").equals("input")) continue;
            for (String key:List.of("text","desc")) if (e.optString(key).replaceAll("\\s+"," ").strip().equals(needle)) { count++; break; }
        }
        return count;
    }
    private static PhoneAgent.Model controller(AppStore store, Brain brain, boolean handoff, KakaoModels.Route route,
            String goal,String text,Runnable guard,AtomicReference<Runnable> cancel,Runnable transferred) throws Exception {
        PhoneAgent.Model model=planner(route.model(),request->KakaoModels.send(store,route,request,guard,cancel));
        if (brain==Brain.MODEL) return model;
        var choice = new dev.jun.gyeot.core.DecisionChoice.Resolved(brain==Brain.GPT ? "gpt" : "gemini","");
        DecisionPhone.Client provider=Decisions.client(store,choice,UsageLedger.BUDDY,cancel);
        return decision(provider,goal,typing(goal,text),handoff?model:null,guard,transferred);
    }
    static PhoneAgent.Model decision(DecisionPhone.Client provider,String goal,String text,PhoneAgent.Model next,Runnable guard,Runnable transferred) {
        var decision=new DecisionPhone.Model(new DecisionPhone.Client() {
          public void outcome(String id,JSONObject receipt){provider.outcome(id,receipt);}
          public JSONObject decide(JSONObject body) throws Exception {
            var criteria=body.getJSONObject("questions").getJSONObject("next").getJSONObject("criteria");
            for (String outside:List.of("home","recents","notifications")) criteria.remove(outside);
            try { return provider.decide(body); }
            catch (Exception unavailable) {
                guard.run();
                if (next==null || unavailable instanceof InterruptedException) throw unavailable;
                // The provider failed before dispatching a move. Continue at the same observation.
                return obj("answers",obj("next",obj("choice","stuck","confidence",0)));
            }
        } },goal,text,ignored->{});
        return next==null?decision:new DecisionPhone.Takeover(decision,()-> { transferred.run(); return next; },null,guard);
    }
    @FunctionalInterface interface PlannerRequest { String send(MainRequest request) throws Exception; }
    static PhoneAgent.Model planner(String model,PlannerRequest transport) {
        return input -> {
            var plan=PhonePlans.request(model,"",input,"",null);
            String instructions=plan.optString("instructions")+"\nStay in KakaoTalk. Only phone_screen, phone_action and finish. " +
                "Use the specified room or current room, check the recipient and the original message before a reply or reaction. " +
                "A reply uses the target bubble's long-press reply menu. Only send or react when the user asked for it. " +
                "Stop if the recipient or target is ambiguous. Verify the result from the subsequent screen; do not repeat sends.";
            var request=MainRequest.of(instructions,plan.getJSONArray("input").toString());
            String answer=transport.send(request);
            if (answer!=null) answer=answer.strip().replaceFirst("(?is)^```(?:json)?\\s*\\n(.*)\\n```$","$1");
            try { return PhonePlans.reply(answer,null); }
            catch (IllegalStateException invalid) { throw new IllegalStateException("선택한 모델이 실행할 수 있는 폰 동작을 반환하지 않았어요.",invalid); }
        };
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
