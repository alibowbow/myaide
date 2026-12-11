package dev.jun.gyeot;

import android.app.Activity;
import android.content.Intent;
import android.net.Uri;
import android.view.Gravity;
import android.widget.LinearLayout;
import android.widget.TextView;
import dev.jun.gyeot.core.DecisionChoice;
import dev.jun.gyeot.core.DecisionModels;
import dev.jun.gyeot.core.DecisionPhone;
import dev.jun.gyeot.core.DecisionRegistry;
import dev.jun.gyeot.core.DecisionStats;
import dev.jun.gyeot.core.OpenRouterCatalog;
import java.time.Instant;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

/**
 * 설정 → 음성 대화 · 조작 → 디시전 (준, 2026-12-08: Decision Intelligence Layer의 "Decision Control Center", "모델 선택권을
 * 제한하지 않는다", "외부 벤치마크와 자체 벤치마크를 명확히 구분"): every decision model the app reaches in one compact page.
 * 쓰는 곳 — 음성조작's judge and 폰 조작 디시전, chosen right there; OpenRouter 디시전 — how its model is picked (DecisionRegistry
 * modes) and the model it is on now; 모델 — one row a model (DecisionRegistry.rows: the direct judges with their OpenRouter twin,
 * then OpenRouter's decision models), filtered by a switcher at the header's end, each saying only what is known: the paths, the
 * price OpenRouter lists, OpenRouter's published decision index said as outside, this phone's own counts and 디시전 테스트; a
 * row opens a small menu (use it here or there, pin it, test it, see it on OpenRouter); 최근 판단 — the last calls; 이 폰 결과 —
 * each judge and model's own counts and the cost said, by where it was used. Nothing is shown that the app did not read or
 * count. Drawn again when the log or the list changes (MainActivity.refreshDecisions).
 */
final class DecisionCenterUi {
    static final String PAGE = "decisions";
    private static final String[] FILTERS = {"전체", "그림", "무료", "신규"};
    /** The filter chosen in this process (the page is drawn again often). */
    private static int filter;
    private static int shownModels = 40;
    private static int rankTask;
    private static final String[] TASKS={"voice_intent","phone_ui_action","browser_action","financial_classification","security_classification","news_classification","information_extraction","task_verification","reasoning_effort"};
    private static final String[] TASK_NAMES={"음성 명령","폰유즈","브라우저유즈","금융 판단","보안 판단","뉴스 분류","정보 추출","검증","작업창·팀 생각 깊이"};

    private final Activity activity; private final Ui ui; private final AppStore store; private final Runnable redraw;
    DecisionCenterUi(Activity activity, Ui ui, AppStore store, Runnable redraw) { this.activity = activity; this.ui = ui; this.store = store; this.redraw = redraw; }

    LinearLayout page() {
        LinearLayout page = ui.column();
        OpenRouterModels models = store.openrouterModels;
        List<DecisionStats.Call> calls = store.decisionLog.calls();
        List<DecisionStats.Stat> stats = DecisionStats.stats(calls, 0);

        // ── 쓰는 곳 ──
        page.addView(ui.sectionHeader("쓰는 곳"));
        LinearLayout where = ui.group();
        DecisionModels.Judge judge = VoiceControlService.judgeNow(store);
        String judgeLine = judge == null ? "디시전 쓰지 않기 · AI가 판단" : judge.name() + (DecisionModels.OPENROUTER.equals(judge.engine()) ? " · " + models.pickName() : "");
        LinearLayout control = twoLines(ui.listRow(R.drawable.ic_mic, Ui.INDIGO, "음성조작", judgeLine, ui.chevron(), null));
        control.setOnClickListener(v -> controlMenu(control)); Ui.pressable(control, true);
        ui.addRow(where, control, true);
        DecisionChoice.Resolved phone = Decisions.resolveQuiet(store);
        String phoneLine = DecisionChoice.shown(Decisions.chosen(store), phone) + (phone.openrouter() ? " · " + models.pickName() : "") + (phone.why().isEmpty() ? "" : " · " + phone.why());
        LinearLayout phoneRow = twoLines(ui.listRow(R.drawable.ic_phone, Ui.TEAL, "폰 조작 · 퍼레 반응", phoneLine, ui.chevron(), null));
        phoneRow.setOnClickListener(v -> phoneMenu(phoneRow)); Ui.pressable(phoneRow, true);
        ui.addRow(where, phoneRow, true);
        // The AI browser's steps (준, 2026-12-10: the switch was only in the browser's own model sheet, off, and nothing said so):
        // on, the task router picks routine clicks and scrolls before the browser's AI; what it picks now, and why, is the line.
        DecisionIntelligence.Standing web = store.intelligence.standing("browser_action");
        String webLine = store.browserDecisions() ? "작업별 자동 · " + store.intelligence.standingLine(web) : "꺼짐 · 브라우저 AI가 모든 단계를 판단";
        LinearLayout browserRow = twoLines(ui.listRow(R.drawable.ic_globe, Ui.BLUE, "브라우저 디시전", webLine, ui.chevron(), null));
        browserRow.setOnClickListener(v -> browserMenu(browserRow, web)); Ui.pressable(browserRow, true);
        ui.addRow(where, browserRow, false);
        page.addView(where);

        // ── OpenRouter 디시전 ──
        page.addView(ui.sectionHeader("OpenRouter 디시전"));
        LinearLayout or = ui.group();
        if (!store.openrouter.connected()) {
            ui.addRow(or, twoLines(ui.listRow(R.drawable.ic_key, Ui.INDIGO, "OpenRouter 키 넣기", "키 하나로 OpenRouter의 모든 디시전 모델 · 목록은 저절로 새로 받아요", ui.chevron(),
                () -> OpenRouterUi.keySheet(activity, ui, store))), false);
        } else {
            String[] modes = DecisionRegistry.MODES;
            DecisionRegistry.Pick pick = models.pick();
            // The row says what OpenRouter 디시전 uses now and why (the mode's name in the title); a tap opens the modes at it.
            String now = pick.none() ? pick.why() : models.pickName() + " · " + pick.why();
            LinearLayout modeRow = ui.listRow(0, 0, "고르는 방식 · " + DecisionRegistry.label(models.mode()), now, ui.chevron(), null);
            twoLines(modeRow);
            modeRow.setOnClickListener(v -> {
                Ui.Menu card = ui.menu("OpenRouter 디시전 모델 고르는 방식", now);
                for (String m : modes) card.choice(DecisionRegistry.label(m) + hint(m), m.equals(models.mode()), () -> {
                    // 직접 고름 with nothing pinned yet keeps the model in use now (then any model's row pins another).
                    String pin = DecisionRegistry.PINNED.equals(m) && models.pinned().isEmpty() && !pick.none() ? pick.id() : null;
                    models.choose(m, pin); redraw.run();
                });
                card.show(modeRow);
            });
            Ui.pressable(modeRow, true);
            ui.addRow(or, modeRow, true);
        }
        page.addView(or);
        LinearLayout routing=ui.group();
        ui.addRow(routing,ui.switchRow("검증 완료 모델만","해당 작업의 자체 평가를 통과한 후보가 없으면 기존 AI로 넘겨요",
            models.verifiedOnly(),on->{models.verifiedOnly(on);redraw.run();}),true);
        ui.addRow(routing,ui.switchRow("무료 전용","모든 디시전 실행·평가에 적용",store.intelligence.freeOnly(),on->{
            if(!on && DecisionRegistry.FREE_ONLY.equals(models.mode()))models.choose(DecisionRegistry.AUTO,null);
            store.settings.edit().putBoolean(DecisionIntelligence.FREE,on).apply();redraw.run();
        }),true);
        ui.addRow(routing,ui.switchRow("평가 전 자동 배정","꺼두면 이 폰 평가를 통과했거나 외부 결과로 하한 60%가 넘는 OpenRouter 모델만",
            store.settings.getBoolean("decisionAllowUntested",false),on->{store.settings.edit().putBoolean("decisionAllowUntested",on).apply();redraw.run();}),true);
        ui.addRow(routing,ui.switchRow("자동 유료 호출","작업 하나에 $"+money(store.intelligence.taskCap())+"까지 · 비용 한도에서 바꿔요",
            store.settings.getBoolean(DecisionIntelligence.PAID,false),on->{store.settings.edit().putBoolean(DecisionIntelligence.PAID,on).apply();redraw.run();}),true);
        ui.addRow(routing,ui.listRow(0,0,"비용 한도","작업 · 일 · 월 · 자동 평가 (USD)",ui.chevron(),this::budgetDialog),true);
        var ranked=store.intelligence.preview(TASKS[rankTask]);
        java.util.LinkedHashSet<String> best=new java.util.LinkedHashSet<>();
        for(var r:ranked) if(best.size()<3)best.add(store.intelligence.name(r));
        DecisionIntelligence.Standing chosen=store.intelligence.standing(TASKS[rankTask]);
        // What is used now (and the next two), then the reason of the first: its expected success and what it rests on; and when a
        // paid model is better on the evidence, that it is, and that only paid calls being off keep it out.
        String rankLine=best.isEmpty()?"현재 조건을 충족하는 모델 없음":String.join(" › ",best)+" · "+ranked.get(0).reason()
            +(chosen.best()==null?"":" · 근거로는 "+store.intelligence.name(chosen.best())+"("+chosen.best().reason().replaceAll(" · 작업별 측정 대기$","")+") · 유료라서 안 씀");
        var rank=twoLines(ui.listRow(0,0,"작업별 순위 · "+TASK_NAMES[rankTask],rankLine,ui.chevron(),null));
        // Every task's first choice at once (준: "음성 명령 최적 모델 · 폰유즈 · 브라우저유즈 · 금융 · 보안 · 정보 분류 · 검증"): worked out
        // when the menu opens, not on every redraw; picking one shows its whole order in the row.
        rank.setOnClickListener(v->{Ui.Menu menu=ui.menu("작업별 최적 모델","지금 쓰는 모델 · 근거로 더 나은 유료 모델"); for(int i=0;i<TASKS.length;i++){int j=i;var top=store.intelligence.standing(TASKS[i]);
            menu.choice(TASK_NAMES[i]+" · "+(top.now()==null?"후보 없음":store.intelligence.name(top.now()))+(top.best()==null?"":" (근거 1순위 "+store.intelligence.name(top.best())+" · 유료)"),i==rankTask,()->{rankTask=j;redraw.run();});}menu.show(rank);});
        ui.addRow(routing,rank,true);
        ui.addRow(routing,twoLines(ui.listRow(0,0,"평가 대기 "+store.intelligence.pending()+"개",stagesLine(store.intelligence.stages()),null,models::evaluateNow)),false);
        page.addView(routing);

        // ── 모델 ──
        List<DecisionRegistry.Row> rows = DecisionRegistry.rows(models.kept.models());
        List<DecisionRegistry.Row> shown = new ArrayList<>();
        long now = System.currentTimeMillis();
        for (DecisionRegistry.Row r : rows) if (passes(r, filter, now)) shown.add(r);
        LinearLayout head = ui.row(); head.setGravity(Gravity.CENTER_VERTICAL);
        TextView title = ui.sectionHeader("모델 " + shown.size() + "개");
        head.addView(title, new LinearLayout.LayoutParams(0, -2, 1));
        LinearLayout pickFilter = ui.switcher(FILTERS, filter, i -> { filter = i; shownModels = 40; redraw.run(); });
        LinearLayout.LayoutParams fp = new LinearLayout.LayoutParams(-2, -2); fp.topMargin = ui.dp(16); fp.rightMargin = ui.dp(4);
        head.addView(pickFilter, fp);
        page.addView(head);
        LinearLayout list = ui.group();
        int n = 0;
        for (DecisionRegistry.Row r : shown) {
            if (n >= shownModels) break;
            LinearLayout row = twoLines(ui.listRow(0, 0, rowTitle(r), rowLine(r, stats, models.bench), ui.chevron(), null));
            row.setOnClickListener(v -> modelMenu(r, row)); Ui.pressable(row, true);
            ui.addRow(list, row, ++n < Math.min(shown.size(), shownModels));
        }
        if (shown.size() > shownModels) {
            int more = shown.size() - shownModels;
            ui.addRow(list, ui.listRow(0, 0, "모델 " + more + "개 더 보기", null, ui.chevron(), () -> { shownModels += 40; redraw.run(); }), false);
        }
        if (shown.isEmpty()) ui.addRow(list, ui.listRow(0, 0, filter == 0 ? "모델이 없어요" : "이 보기에 맞는 모델이 없어요",
            store.openrouter.connected() ? "OpenRouter 목록을 새로 받으면 나와요" : "OpenRouter 키를 넣으면 OpenRouter의 디시전 모델이 나와요", null, null), false);
        page.addView(list);
        page.addView(ui.footer("기대·하한은 그 작업에서 아는 것을 모두 합친 성공률이에요. 외부 결과는 이 폰의 시험 몇 번으로 셉니다: AIMultiple 브라우저 50작업(실제 웹 작업 성공률)은 브라우저에 25번, AIMultiple 분류는 10번, OpenRouter가 알리는 Artificial Analysis 지수는 3번(디시전 지수는 확신까지 매긴 점수라 정답률로 되돌려서). 이 폰의 시험·실사용 결과가 그보다 많아지면 그쪽이 정해요. 이 폰에서 아직 시험하지 않은 OpenRouter 모델은 하한이 60% 넘을 때만 쓰고, 보안 판단은 늘 이 폰 시험을 통과해야 해요. 유료 모델은 '자동 유료 호출'을 켰을 때만. 웹 단계 평가 40개는 Mind2Web(OSU NLP Group, CC BY 4.0)의 학습용 단계예요."));

        // ── 최근 판단 ──
        page.addView(ui.sectionHeader("최근 판단"));
        LinearLayout recent = ui.group();
        var details=store.intelligence.recent();
        for(int i=details.size()-1;i>=Math.max(0,details.size()-4);i--){
            var t=details.get(i);
            String titleLine=t.optString("taskType")+" · "+t.optString("selectedModel");
            String sub=t.optString("provider")+" · "+t.optString("reason")+" · "+t.optString("verificationResult","미확인")+" · "+t.optLong("latency")+"ms";
            var row=twoLines(ui.listRow(0,0,titleLine,sub,ui.chevron(),null));
            int[] real=store.intelligence.realRecord(t.optString("canonical"));
            row.setOnClickListener(v->Ui.dialog(activity).setTitle(titleLine).setMessage(sub+"\n실제 모델 "+t.optString("actualServedModel","—")+
                "\n후보 "+t.optJSONArray("alternatives")+"\n판단 "+t.optString("selectedAction","—")+" · 실행 "+t.optString("actionExecutionResult","미확인")+
                (t.has("policy")?"\n다음 행동 "+policyName(t.optString("policy"))+" · "+t.optString("policyWhy")+(t.has("calibrated")?" · 보정 확신 "+Math.round(t.optDouble("calibrated")*100)+"%":""):"")+
                (t.has("taskGoalAchieved")?"\n작업 결과 "+(t.optBoolean("taskGoalAchieved")?"달성":"미달성"):"")+
                "\n이 모델 실사용 "+(real[1]==0?"기록 없음":real[0]+"/"+real[1]+" 맞음")+(real[3]==0?"":" · 작업 성공 "+real[2]+"/"+real[3])+
                "\n비용 "+(t.has("cost")?OpenRouterCatalog.dollars(t.optDouble("cost",0)):"미확인")).setNeutralButton("잘못된 판단으로 표시",(dialog,button) ->
                    store.intelligence.recordOutcome(t.optString("decisionId"),dev.jun.gyeot.core.Jsons.obj("userCorrection",true)))
                .setPositiveButton("닫기",null).show());
            ui.addRow(recent,row,true);
        }
        List<DecisionStats.Call> last = new ArrayList<>();
        for (int i = calls.size() - 1; i >= 0 && last.size() < 8; i--) last.add(calls.get(i));
        if (last.isEmpty()) ui.addRow(recent, ui.listRow(0, 0, store.decisionLog.loaded() ? "아직 없어요" : "읽는 중…", "음성조작·폰 조작에서 디시전이 판단하면 여기 남아요", null, null), false);
        for (int i = 0; i < last.size(); i++) ui.addRow(recent, twoLines(ui.listRow(0, 0, callTitle(last.get(i)), callLine(last.get(i)), null, null)), i < last.size() - 1);
        page.addView(recent);

        // ── 이 폰 결과 ──
        page.addView(ui.sectionHeader("이 폰 결과 · 30일"));
        LinearLayout mine = ui.group();
        List<DecisionStats.Stat> month = DecisionStats.stats(calls, now - 30L * 86_400_000L);
        if (month.isEmpty()) ui.addRow(mine, ui.listRow(0, 0, "아직 쓴 적 없어요", "실제로 쓴 판단만 세요 · 지어낸 숫자는 없어요", null, null), false);
        for (int i = 0; i < month.size(); i++) {
            DecisionStats.Stat s = month.get(i);
            ui.addRow(mine, twoLines(ui.listRow(0, 0, judgeName(s.judge(), s.model()), DecisionStats.line(s) + (s.lastError().isEmpty() ? "" : " · 마지막 오류: " + clip(s.lastError(), 60)), null, null)), i < month.size() - 1);
        }
        page.addView(mine);
        Map<String, Double> cost = DecisionStats.costByWhere(calls, now - 30L * 86_400_000L);
        if (!cost.isEmpty()) {
            List<String> parts = new ArrayList<>();
            for (Map.Entry<String, Double> e : cost.entrySet()) parts.add(e.getKey() + " " + OpenRouterCatalog.dollars(e.getValue()));
            page.addView(ui.footer("모델이 알려 준 비용 · " + String.join(" · ", parts) + " (OpenRouter만 알려 줘요: Gemini·OpenAI·Liquid는 각 콘솔에서)"));
        }

        // ── 목록 ──
        page.addView(ui.sectionHeader("OpenRouter 목록"));
        LinearLayout sync = ui.group();
        ui.addRow(sync, twoLines(ui.listRow(R.drawable.ic_refresh, Ui.INDIGO, "모델 목록", syncLine(models), null, store.openrouter.connected() ? () -> { models.sync("직접"); redraw.run(); } : null)), false);
        page.addView(sync);
        TextView more = ui.quietRow("자동 업데이트 · 바뀐 기록 · 전체 모델 › OpenRouter 페이지", () -> openPage("openrouter"));
        more.setPadding(ui.dp(16), ui.dp(6), ui.dp(16), 0); page.addView(more);
        return page;
    }

    // ── rows ──
    private static boolean passes(DecisionRegistry.Row r, int filter, long now) {
        OpenRouterCatalog.Model m = r.openrouter();
        return switch (filter) {
            case 1 -> r.image();
            case 2 -> r.free();
            case 3 -> m != null && OpenRouterCatalog.fresh(m, 0, now) && m.firstSeen() > 0;
            default -> true;
        };
    }
    private String rowTitle(DecisionRegistry.Row r) {
        OpenRouterCatalog.Model m = r.openrouter();
        String mark = m != null && m.gone() ? " · 제공 종료" : m != null && m.alias() ? " · 별칭" : "";
        return r.name() + mark;
    }
    private String rowLine(DecisionRegistry.Row r, List<DecisionStats.Stat> stats, Map<String, DecisionRegistry.Bench> bench) {
        List<String> parts = new ArrayList<>();
        OpenRouterCatalog.Model m = r.openrouter();
        if (!r.direct().isEmpty()) {
            boolean usable = directUsable(r.direct());
            parts.add((DecisionChoice.GEMINI.equals(r.direct()) ? "Gemini 키" : DecisionChoice.GPT.equals(r.direct()) ? "OpenAI API 키" : "Liquid 키") + (usable ? "" : "(없음)") + " · 직접 연결");
        } else parts.add(maker(r.maker()) + " · OpenRouter");
        if (m != null) {
            if(!r.direct().isEmpty())parts.add("OpenRouter도 연결 가능");
            parts.add(OpenRouterCatalog.price(m));
            if (!Double.isNaN(m.decisionIndex())) parts.add("외부 지수 " + trim(m.decisionIndex()));
            if (!m.takes("image")) parts.add("글만");
            if (m.alias() && !m.aliasOf().isEmpty()) parts.add("→ " + m.aliasOf());
        }
        String key = !r.direct().isEmpty() ? r.direct() : DecisionRegistry.OPENROUTER;
        String model = !r.direct().isEmpty() ? directModel(r.direct()) : r.key();
        String own = DecisionStats.line(DecisionStats.of(stats, key, model));
        if (!own.isEmpty()) parts.add("이 폰 " + own);
        DecisionRegistry.Bench b = bench.get(model);
        if (b != null && b.total() > 0) parts.add("테스트 " + b.right() + "/" + b.total() + (b.verified() ? " 검증" : ""));
        if (store.openrouterModels.benching.equals(model)) parts.add("테스트 중…");
        return String.join(" · ", parts);
    }
    private static String maker(String maker) { return maker.isEmpty() ? "" : Character.toUpperCase(maker.charAt(0)) + maker.substring(1); }
    private boolean directUsable(String judge) {
        return switch (judge) {
            case DecisionChoice.GEMINI -> Decisions.geminiKey(store);
            case DecisionChoice.GPT -> GptDecisions.usable(store);
            case DecisionChoice.LIQUID -> store.liquid.connected();
            default -> false;
        };
    }
    private static String directModel(String judge) {
        return switch (judge) {
            case DecisionChoice.GPT -> dev.jun.gyeot.core.OpenAiDecisions.MODEL;
            case DecisionChoice.LIQUID -> dev.jun.gyeot.core.LiquidDecisions.MODEL;
            default -> DecisionPhone.MODEL;
        };
    }
    /** 대기 3 · 기능 확인 1 · 기초 2 · 작업별 1 · 평가 끝 2 · 검증 4 · 후보 2 (only the stages with something in them). */
    static String stagesLine(Map<String,Integer> stages) {
        Map<String,String> names=Map.of("queued","대기","capability","기능 확인","basic","기초","specialist","작업별","evaluated","평가 끝","verified","검증","candidate","후보");
        List<String> parts=new ArrayList<>();
        for(var e:stages.entrySet()) if(e.getValue()>0) parts.add(names.getOrDefault(e.getKey(),e.getKey())+" "+e.getValue());
        return parts.isEmpty()?"아직 평가할 모델이 없어요":String.join(" · ",parts);
    }
    static String policyName(String policy) {
        return switch(policy){
            case "execute" -> "실행";
            case "reobserve" -> "화면 다시 보기";
            case "other_model" -> "다른 모델";
            case "ask_user" -> "사용자 확인";
            case "llm" -> "기존 AI로";
            default -> policy;
        };
    }

    private String judgeName(String judge, String model) {
        if (DecisionRegistry.OPENROUTER.equals(judge)) {
            OpenRouterCatalog.Model m = store.openrouterModels.kept.byId(model);
            return "OpenRouter · " + (m == null ? model : OpenRouterCatalog.shortName(m));
        }
        return DecisionChoice.label(judge);
    }
    private static final DateTimeFormatter TODAY = DateTimeFormatter.ofPattern("HH:mm:ss"), EARLIER = DateTimeFormatter.ofPattern("M/d HH:mm");
    private String callTitle(DecisionStats.Call c) {
        java.time.ZonedDateTime at = Instant.ofEpochMilli(c.at()).atZone(ZoneId.systemDefault());
        boolean today = at.toLocalDate().equals(java.time.LocalDate.now(ZoneId.systemDefault()));
        return (today ? TODAY : EARLIER).format(at) + " · " + c.where() + " · " + judgeName(c.judge(), c.model());
    }
    private static String callLine(DecisionStats.Call c) {
        List<String> parts = new ArrayList<>();
        parts.add(c.ok() ? "답 " + DecisionStats.seconds(c.ms()) : "실패 " + DecisionStats.seconds(c.ms()));
        if (c.ok() && !Double.isNaN(c.confidence())) parts.add("확신 " + Math.round(c.confidence() * 100) + "%");
        if (c.picture()) parts.add("화면 그림");
        if (!c.served().isEmpty() && !c.served().equals(c.model())) parts.add(c.served());
        if (!Double.isNaN(c.cost())) parts.add(OpenRouterCatalog.dollars(c.cost()));
        if (!c.ok() && !c.error().isEmpty()) parts.add(clip(c.error(), 80));
        return String.join(" · ", parts);
    }
    private static String clip(String s, int most) { return s.length() > most ? s.substring(0, most) + "…" : s; }
    private static String trim(double v) { return v == Math.rint(v) ? String.valueOf((long) v) : String.valueOf(Math.round(v * 10) / 10.0); }
    static String syncLine(OpenRouterModels models) {
        OpenRouterCatalog.Kept k = models.kept;
        if (models.syncing()) return "받는 중…";
        if (k.syncedAt() <= 0) return k.error().isEmpty() ? (models.loaded ? "아직 받지 않았어요 · 눌러서 받기" : "읽는 중…") : "받지 못했어요 · " + clip(k.error(), 80);
        long free = 0; for (OpenRouterCatalog.Model m : k.models()) if (!m.gone() && m.free()) free++;
        String when = DateTimeFormatter.ofPattern("M/d HH:mm").format(Instant.ofEpochMilli(k.syncedAt()).atZone(ZoneId.systemDefault()));
        String line = k.models().size() + "개 · 디시전 " + k.decisions().size() + " · 무료 " + free + " · " + when + " 받음";
        // A good sync clears the error, so any error came after the list (both can land in the same ms on a fast phone).
        if (!k.error().isEmpty()) line += " · 다음 받기 실패(지난 목록 그대로): " + clip(k.error(), 60);
        return line;
    }

    // ── menus ──
    /** A row whose line may take two lines (model names, prices and why stay whole at 360dp). */
    static LinearLayout twoLines(LinearLayout row) {
        if (row instanceof Ui.ListRow r && r.parts.subtitle() != null) { r.parts.subtitle().setSingleLine(false); r.parts.subtitle().setMaxLines(2); }
        return row;
    }
    /** A mode's few words for its one-line menu row (DecisionRegistry.about is the long one). */
    private static String hint(String mode) {
        return switch (DecisionRegistry.mode(mode)) {
            case DecisionRegistry.FREE_FIRST -> " · 무료 먼저"; case DecisionRegistry.FREE_ONLY -> " · 없으면 안 씀"; case DecisionRegistry.BEST -> " · 테스트·외부 지수";
            case DecisionRegistry.FAST -> " · 이 폰에서 잰 시간"; case DecisionRegistry.PINNED -> " · 앱이 안 바꿈"; default -> " · 비슷하면 싼 것";
        };
    }
    private void budgetDialog() {
        String[] keys={DecisionIntelligence.TASK, DecisionIntelligence.DAY, DecisionIntelligence.MONTH, DecisionIntelligence.EVAL};
        String[] names={"작업","하루","한 달","평가 하루"};
        var box=ui.column(); var fields=new android.widget.EditText[keys.length];
        for(int i=0;i<keys.length;i++){
            var field=new android.widget.EditText(activity);fields[i]=field;
            field.setSingleLine();field.setInputType(android.text.InputType.TYPE_CLASS_NUMBER | android.text.InputType.TYPE_NUMBER_FLAG_DECIMAL);
            field.setHint(names[i]+" USD");field.setText(store.settings.getString(keys[i],""));box.addView(field);
        }
        Ui.dialog(activity).setTitle("비용 한도 (USD)").setMessage("작업·평가 예산을 비워 두면 자동 유료 호출은 0회입니다. 일·월 한도의 빈칸은 별도 제한 없음입니다.")
            .setView(box).setNegativeButton("취소",null).setPositiveButton("저장",(d,w)->{
                var edit=store.settings.edit();
                try { for(int i=0;i<keys.length;i++){
                    String value=fields[i].getText().toString().strip();
                    if(value.isEmpty())edit.remove(keys[i]); else {
                        double n=Double.parseDouble(value); if(!Double.isFinite(n)||n<0)throw new NumberFormatException();edit.putString(keys[i],value);
                    }
                } } catch(NumberFormatException invalid){store.error("0 이상의 금액을 입력해 주세요.");return;}
                edit.apply();redraw.run();
            }).show();
    }
    private void controlMenu(LinearLayout anchor) {
        Ui.Menu card = ui.menu("음성조작 디시전", "확신 없는 말은 음성조작의 AI가 판단해요");
        String inEffect = VoiceControlService.judging(store);
        for (DecisionModels.Judge j : DecisionModels.ALL) {
            boolean ok = VoiceControlService.judgeUsable(store, j);
            String note = DecisionModels.OPENROUTER.equals(j.engine()) && ok ? " · " + store.openrouterModels.pickName() : ok ? "" : " · " + (DecisionModels.OPENROUTER.equals(j.engine()) && store.openrouter.connected() ? "모델 없음" : "키 필요");
            card.choice(j.name() + note, j.key().equals(inEffect), () -> {
                if (!VoiceControlService.judgeUsable(store, j)) { store.error(j.need()); keyFor(j.key()); return; }
                VoiceControlService.judge(store, j.key()); redraw.run();
            });
        }
        card.choice("디시전 쓰지 않기 · AI가 판단", DecisionModels.NONE.equals(inEffect), () -> { VoiceControlService.judge(store, DecisionModels.NONE); redraw.run(); });
        card.show(anchor);
    }
    /** Dollars with no trailing zeros: 0.02 → "0.02", 0.005 → "0.005", 1 → "1". */
    static String money(double usd) {
        return java.math.BigDecimal.valueOf(usd).setScale(4, java.math.RoundingMode.HALF_UP).stripTrailingZeros().toPlainString();
    }

    /** The AI browser's decision steps: on or off, and the paid route's switch when the evidence's best is a paid model. */
    private void browserMenu(android.view.View anchor, DecisionIntelligence.Standing web) {
        Ui.Menu card = ui.menu("브라우저 디시전", "켜면 클릭·스크롤 같은 단계를 디시전 모델이 먼저 판단해요 · 브라우저 AI가 계획하고 확인해요");
        card.choice("켜기 · 작업별 자동", store.browserDecisions(), () -> { store.settings.edit().putBoolean("browserDecisions", true).apply(); redraw.run(); });
        card.choice("끄기 · 브라우저 AI만", !store.browserDecisions(), () -> { store.settings.edit().putBoolean("browserDecisions", false).apply(); redraw.run(); });
        if (web.best() != null && !store.settings.getBoolean(DecisionIntelligence.PAID, false))
            card.choice("자동 유료 호출 켜기 · " + store.intelligence.name(web.best()) + " · 작업당 $" + money(store.intelligence.taskCap()) + "까지", false,
                () -> { store.settings.edit().putBoolean(DecisionIntelligence.PAID, true).apply(); redraw.run(); });
        card.show(anchor);
    }

    private void phoneMenu(LinearLayout anchor) {
        Ui.Menu card = ui.menu("폰 조작 디시전", "음성 대화·퍼레·음성조작의 폰 작업, 매크로 고치기, 퍼레 반응이 같이 써요");
        String chosen = Decisions.chosen(store);
        for (String id : DecisionChoice.IDS) card.choice(DecisionChoice.label(id) + " · " + DecisionChoice.about(id), id.equals(chosen), () -> {
            Decisions.choose(store, id);
            if (DecisionChoice.GPT.equals(id) && !GptDecisions.usable(store)) keyFor(id);
            if (DecisionChoice.LIQUID.equals(id) && !store.liquid.connected()) keyFor(id);
            if (DecisionChoice.OPENROUTER.equals(id) && !store.openrouter.connected()) keyFor(id);
            redraw.run();
        });
        card.show(anchor);
    }
    private void keyFor(String judge) {
        switch (judge) {
            case DecisionChoice.GPT -> OpenAiApiUi.keySheet(activity, ui, store);
            case DecisionChoice.LIQUID -> LiquidUi.keySheet(activity, ui, store);
            case DecisionChoice.OPENROUTER -> { if (!store.openrouter.connected()) OpenRouterUi.keySheet(activity, ui, store); }
            default -> openPage("key");
        }
    }
    /** A model's menu: use it for 음성조작 or 폰 조작, pin it as OpenRouter 디시전's model, test it, see it on OpenRouter. */
    private void modelMenu(DecisionRegistry.Row r, LinearLayout anchor) {
        OpenRouterCatalog.Model m = r.openrouter();
        String about = m == null ? (DecisionChoice.GEMINI.equals(r.direct()) ? "Gemini API 키로 바로" : DecisionChoice.GPT.equals(r.direct()) ? "OpenAI API 키로 바로" : "Liquid API 키로 바로")
            : clip(m.description().isEmpty() ? m.id() : m.description(), 200);
        Ui.Menu card = ui.menu(r.name(), about);
        OpenRouterModels models = store.openrouterModels;
        if (!r.direct().isEmpty()) {
            String judge = r.direct();
            card.item("음성조작 디시전으로", () -> {
                DecisionModels.Judge j = DecisionModels.byKey(judge);
                if (j == null || !VoiceControlService.judgeUsable(store, j)) { if (j != null) store.error(j.need()); keyFor(judge); return; }
                VoiceControlService.judge(store, judge); redraw.run();
            });
            card.item("폰 조작 디시전으로", () -> { Decisions.choose(store, judge); if (!directUsable(judge)) keyFor(judge); redraw.run(); });
        }
        if (m != null && !m.gone()) {
            boolean pinnedHere = DecisionRegistry.PINNED.equals(models.mode()) && m.id().equals(models.pinned());
            card.choice("OpenRouter 디시전으로 고정", pinnedHere, () -> {
                if (!store.openrouter.connected()) { OpenRouterUi.keySheet(activity, ui, store); return; }
                models.choose(DecisionRegistry.PINNED, m.id()); redraw.run();
            });
            if (r.direct().isEmpty()) {
                card.item("음성조작에 OpenRouter 디시전", () -> {
                    if (!store.openrouter.connected()) { OpenRouterUi.keySheet(activity, ui, store); return; }
                    models.choose(DecisionRegistry.PINNED, m.id()); VoiceControlService.judge(store, DecisionModels.OPENROUTER); redraw.run();
                });
            }
        }
        // 디시전 테스트: the ten screens on this phone, with 준's key (a paid model is charged on it: said with its price).
        String model = !r.direct().isEmpty() ? directModel(r.direct()) : r.key();
        DecisionPhone.Client client = testClient(r);
        if (client != null && models.benching.isEmpty()) {
            String price = m == null || !r.direct().isEmpty() ? "" : " · " + OpenRouterCatalog.price(m);
            card.item("테스트 · 화면 10개" + price, () -> { models.bench(r.direct().isEmpty() ? DecisionRegistry.OPENROUTER : r.direct(), model, client, () -> activity.runOnUiThread(redraw)); redraw.run(); });
        }
        if (m != null) card.item("OpenRouter에서 보기", () -> open("https://openrouter.ai/" + m.id()));
        card.show(anchor);
    }
    /** The client a test asks: the direct judge on its key, or the OpenRouter model on 준's OpenRouter key; null when there is no key. */
    private DecisionPhone.Client testClient(DecisionRegistry.Row r) {
        String provider=r.direct().isEmpty()?DecisionRegistry.OPENROUTER:r.direct();
        String model=r.direct().isEmpty()?r.key():directModel(provider);
        return store.intelligence.testClient(provider,model);
    }
    private void openPage(String page) {
        try { activity.startActivity(new Intent(activity, MainActivity.class).putExtra(MainActivity.SETTINGS_PAGE, page).addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP | Intent.FLAG_ACTIVITY_REORDER_TO_FRONT)); }
        catch (RuntimeException ignored) {}
    }
    private void open(String url) { try { activity.startActivity(new Intent(Intent.ACTION_VIEW, Uri.parse(url))); } catch (Exception none) { /* no browser */ } }
}
