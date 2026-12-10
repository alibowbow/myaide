package dev.jun.gyeot;

import android.Manifest;
import android.app.Activity;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.view.View;
import android.widget.LinearLayout;
import android.widget.TextView;
import dev.jun.gyeot.core.VoiceControl;
import dev.jun.gyeot.core.DecisionModels;
import dev.jun.gyeot.core.DecisionRegistry;
import dev.jun.gyeot.core.OpenRouterCatalog;
import dev.jun.gyeot.core.OpenRouterKey;
import dev.jun.gyeot.core.WorkBook;

/**
 * 설정 → 음성조작 모드 (준: "음성조작 모드 모델 설정 가능하게 해줘"): what the mode is, on and off, its model as every chat shows
 * it (ModelLine, opening the one ModelPopover on ScopedModels.voiceControl: the same choice a spoken "Opus5.5 high로 바꿔줘"
 * changes), and its speech-to-text as one compact choice row (Gemini Transcribe Live 1, Groq Whisper, the phone's own);
 * then 내 목소리만 듣기 (OwnerVoiceUi).
 */
final class VoiceControlUi {
    private final Activity activity;
    private final Ui ui;
    private final AppStore store;
    private final Runnable redraw;
    private TextView line;

    VoiceControlUi(Activity activity, Ui ui, AppStore store, Runnable redraw) { this.activity = activity; this.ui = ui; this.store = store; this.redraw = redraw; }

    /** The settings row's state: its model and its speech-to-text, "AI 고르기" with none. */
    static String summary(AppStore store) {
        String stt = VoiceControl.sttShort(store.settings.getString(VoiceControlService.STT, VoiceControl.STT_GEMINI));
        try {
            DecisionModels.Judge judge = VoiceControlService.judgeNow(store);
            if (judge != null) return VoiceControlService.judgeName(store, judge) + " · 받아쓰기 " + stt;
            ScopedModels s = ScopedModels.voiceControl(store); String[] ai = VoiceControlService.ai(store, s);
            return (ai[0].isEmpty() ? "AI 고르기" : new TeamRoster(store, s).label(ai[0], ai[1])) + " · 받아쓰기 " + stt;
        } catch (Exception unavailable) { return "받아쓰기 " + stt; }
    }

    LinearLayout page() {
        LinearLayout page = ui.column();
        // Its header first: this is a part of 음성 대화 · 조작 now, under the talk's own sections.
        page.addView(ui.sectionHeader("음성조작 모드"));
        TextView about = ui.text("말로 폰을 조작만 해요. 오른쪽 가장자리 버튼을 화면 쪽으로 당기면 켜지고, 다시 당기면 꺼져요. 답은 소리 없이 버튼 옆 말풍선 한 줄로 하고, 길안내 음성·노래·라디오·옆 사람 말은 AI가 걸러요.", 13, 400, Ui.MUTED);
        about.setPadding(ui.dp(16), 0, ui.dp(16), ui.dp(4)); page.addView(about);
        LinearLayout mode = ui.group();
        boolean on = store.voiceControlActive;
        ui.addRow(mode, ui.listRow(R.drawable.ic_mic, Ui.ORANGE, on ? "켜져 있어요" : "꺼져 있어요", on ? "말풍선으로 답해요 · ‘그만’이면 꺼져요" : "가장자리 버튼을 당기면 켜져요",
            ui.chip(on ? "끄기" : "켜기", () -> {
                if (store.voiceControlActive) VoiceControlService.stop(activity, "음성조작을 껐어요", "설정에서 끔");
                else activity.startActivity(new Intent(activity, QuickVoiceActivity.class).putExtra(QuickVoiceActivity.MODE, QuickVoiceActivity.CONTROL));
                activity.getWindow().getDecorView().postDelayed(redraw, 600);
            }), null), true);
        if (activity.checkSelfPermission(Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED)
            ui.addRow(mode, ui.listRow(R.drawable.ic_mic, Ui.RED, "마이크 허용하기", "음성조작 모드가 들으려면 필요해요", ui.chevron(),
                () -> activity.requestPermissions(new String[]{Manifest.permission.RECORD_AUDIO}, 41)), true);
        page.addView(mode);

        page.addView(ui.sectionHeader("모델·받아쓰기·목소리"));
        LinearLayout models = ui.group();
        line = ModelLine.make(activity, ui, v -> chooseModel());
        ModelLine.show(line, parts(), "음성조작 모드");
        ui.addRow(models, ui.listRow(R.drawable.ic_sparkle, Ui.INDIGO, "할 일 고르는 AI", "말로도 바꿔요", line, null), true);
        // 받아쓰기: Gemini Transcribe Live 1, the rest its backups (준: "기본을 제미나이로 하고 나머지는 백업요원으로 하자"); 준 puts
        // one backup first. Each as it is said but Whisper (Groq has no streaming; 준: "저기 선택메뉴들 모두 라이브로 바꿔줘").
        String first = store.settings.getString(VoiceControlService.STT_FIRST, "");
        java.util.List<String> backs = VoiceControl.backups(first);
        String[] labels = new String[VoiceControl.BACKUPS.size()];
        for (int i = 0; i < labels.length; i++) {
            String id = VoiceControl.BACKUPS.get(i);
            labels[i] = VoiceControl.sttLabel(id) + " · " + VoiceControl.sttWay(id) + switch (id) {
                case VoiceControl.STT_WHISPER -> " · 무료"; case VoiceControl.STT_SCRIBE -> " · 내 키"; case VoiceControl.STT_GPT -> " · OpenAI API 키"; default -> "";
            };
        }
        // The one that hears: Gemini (its key's page when there is none: a backup hears till then).
        boolean gemini = store.secrets.hasWorkKey();
        ui.addRow(models, ui.listRow(R.drawable.ic_mic, Ui.TEAL, "받아쓰기", gemini ? dev.jun.gyeot.core.GeminiProtocol.transcribeLabel() + " · 실시간"
                : "Gemini 키가 없어 백업이 들어요", ui.chevron(),
            () -> activity.startActivity(new Intent(activity, MainActivity.class).putExtra(MainActivity.SETTINGS_PAGE, "key"))), true);
        ui.addRow(models, ui.choiceRow("받아쓰기 백업", "받아쓰기 백업", "기본은 " + dev.jun.gyeot.core.GeminiProtocol.transcribeLabel() + " · 안 되면 "
                + VoiceControl.backupLine(backs) + " 순서로 대신 들어요", labels,
            Math.max(0, VoiceControl.BACKUPS.indexOf(backs.get(0))), index -> {
                String id = VoiceControl.BACKUPS.get(index);
                store.settings.edit().putString(VoiceControlService.STT_FIRST, id).apply();
                // Scribe or GPT first with no key yet: its key sheet at once (it is passed over until a key is in).
                if (VoiceControl.STT_SCRIBE.equals(id) && !store.elevenlabs.connected()) ElevenLabsUi.keySheet(activity, ui, store);
                if (VoiceControl.STT_GPT.equals(id) && !OpenAiVoices.usable(store)) OpenAiApiUi.keySheet(activity, ui, store);
                redraw.run();
            }), true);
        // The first backup's key once 준 put it first (설정 → AI 연결 → ElevenLabs / OpenAI API hold them too; never asked for by default).
        if (!first.isEmpty() && VoiceControl.STT_SCRIBE.equals(backs.get(0)))
            ui.addRow(models, ui.listRow(R.drawable.ic_key, Ui.INDIGO, store.elevenlabs.connected() ? "ElevenLabs 키" : "ElevenLabs 키 넣기",
                store.elevenlabs.connected() ? store.elevenlabs.state() : "Scribe 백업에 필요해요", ui.chevron(),
                () -> ElevenLabsUi.keySheet(activity, ui, store)), true);
        if (!first.isEmpty() && VoiceControl.STT_GPT.equals(backs.get(0)))
            ui.addRow(models, ui.listRow(R.drawable.ic_key, Ui.INDIGO, OpenAiVoices.usable(store) ? "OpenAI API 키" : "OpenAI API 키 넣기",
                OpenAiVoices.usable(store) ? "앞 화면 앱·차트 봉·자주 가는 곳을 힌트로" : "GPT 백업에 필요해요", ui.chevron(),
                () -> OpenAiApiUi.keySheet(activity, ui, store)), true);
        // 소리로 하는 말의 목소리: 정해진 되묻는 말은 저장한 Sulafat 녹음(AskClips; 준: "디시전 되묻는 프리셋 음성은 Sulafat …"), 나머지는
        // Gemini 4 Live가 그 말만 해요(VoiceControlVoice; 준: "꼭 음성으로 말해야되는 경우엔 gemini4 live로", "음성 합성기는 별로라").
        boolean sulafat = AskClips.on(store);
        AskClips.look(activity);
        ui.addRow(models, ui.choiceRow("말하는 목소리", "말하는 목소리", askVoiceAbout(), new String[]{"Gemini · Sulafat", "휴대폰 음성"},
            sulafat ? 0 : 1, index -> {
                store.settings.edit().putString(AskClips.CHOICE, index == 0 ? AskClips.SULAFAT : AskClips.PHONE).apply();
                if (index == 0) AskClips.prepare(activity, store);
            }), true);
        page.addView(models);
        page.addView(ui.footer("“음성대화 모드로 바꿔 줘”는 음성 비서로, 음성 비서에서 “음성조작 모드로 바꿔”는 다시 이 모드로 와요. 바꾼 받아쓰기 백업은 다음에 켤 때부터 써요."));

        // 내 목소리만 듣기 (core/OwnerVoice): only the owner's voice is a command; the model is downloaded once when it is turned on.
        page.addView(ui.sectionHeader("내 목소리만 듣기"));
        LinearLayout owner = ui.group();
        new OwnerVoiceUi(activity, ui, store, redraw).addTo(owner);
        // 내 목소리면 바로 걸고 보내기 (core/OwnerReach; 준: "전화걸기도 가능하게 해줘", "전화걸기 카톡보내기 기능").
        if (OwnerVoiceModel.level(store) != dev.jun.gyeot.core.OwnerVoice.Level.OFF) {
            boolean direct = store.settings.getBoolean(VoiceControlService.OWNER_REACH, true);
            ui.addRow(owner, ui.choiceRow("내 목소리일 때 전화·카톡", "내 목소리일 때 전화·카톡", "“엄마한테 전화해 줘”, “엄마한테 카톡으로 곧 도착 보내 줘”",
                new String[]{"바로 걸고 보내기", "‘응’ 듣고 하기"}, direct ? 0 : 1, index -> {
                    store.settings.edit().putBoolean(VoiceControlService.OWNER_REACH, index == 0).apply();
                    redraw.run();
                }), true);
            // A name is found as a number only with 연락처 (off after a reinstall: 2026-12-05 "엄마한테 전화해 줘" opened the dialer empty).
            if (activity.checkSelfPermission(android.Manifest.permission.READ_CONTACTS) != android.content.pm.PackageManager.PERMISSION_GRANTED)
                ui.addRow(owner, twoLines(ui.listRow(R.drawable.ic_person, Ui.RED, "연락처 허용", "꺼져 있으면 “엄마”의 번호를 못 찾아 전화 앱만 열어요", ui.chevron(), () -> {
                    try { activity.startActivity(TriggerActivity.allow(activity, "contacts")); } catch (RuntimeException none) { store.error("연락처 허용 창을 열지 못했어요"); }
                })), true);
            // The call button is pressed by 폰 조작 (no 전화 권한: core/DialCall); while it is off, only the number is put in.
            if (direct && !PhoneService.connected())
                ui.addRow(owner, ui.listRow(R.drawable.ic_phone, Ui.RED, "폰 조작 켜기", "꺼져 있으면 번호만 눌러 놓고 통화는 직접 눌러요", ui.chevron(), () -> {
                    Intent open = BuddyMisses.fixIntent(activity, "accessibility");
                    if (open != null) try { activity.startActivity(open); } catch (RuntimeException none) { store.error("접근성 설정을 열지 못했어요"); }
                }), true);
        }
        page.addView(owner);
        page.addView(ui.footer(OwnerVoiceUi.note()));
        return page;
    }

    /** What the question's voice does now: how many presets are saved, or why it is the phone's voice. */
    /** A row whose second line says why it is there: whole on a phone (it ended in … at 411dp), on two lines if it must. */
    private static LinearLayout twoLines(LinearLayout row) {
        android.widget.TextView sub = ((Ui.ListRow) row).parts.subtitle(); if (sub != null) { sub.setSingleLine(false); sub.setMaxLines(2); }
        return row;
    }
    private String askVoiceAbout() {
        String live = store.secrets.hasKey() ? "되묻는 말·브리핑·못 한 까닭을 " + VoiceControlVoice.NAME + "가 그 말만 소리로 해요"
            : "Gemini 음성 키가 있으면 " + VoiceControlVoice.NAME + "가 말해요 · 지금은 휴대폰 음성";
        if (!store.secrets.hasWorkKey()) return live;
        int[] n = AskClips.count();
        return live + " · 정해진 되묻는 말은 " + dev.jun.gyeot.core.AskVoice.VOICE + " 녹음을 저장해 바로 틀어요" + (n[0] < 0 ? "" : " (" + n[1] + "개 중 " + n[0] + "개)");
    }
    private ScopedModels models() { return ScopedModels.voiceControl(store); }
    /** {name, thinking level} for the line: the judge, else the AI; "AI 고르기" when none is chosen or connected. */
    private String[] parts() {
        try {
            DecisionModels.Judge judge = VoiceControlService.judgeNow(store);
            if (judge != null) return new String[]{VoiceControlService.judgeName(store, judge), ""};
            ScopedModels s = models(); String[] ai = VoiceControlService.ai(store, s); String engine = ai[0];
            if (engine.isEmpty()) return new String[]{"AI 고르기", ""};
            String id = ai[1]; TeamRoster roster = new TeamRoster(store, s);
            dev.jun.gyeot.core.Reasoning.Profile profile = roster.profile(engine, id); String effort = s.effort(engine, id);
            return new String[]{roster.label(engine, id), profile.efforts.isEmpty() ? "" : MyTubeChat.effortWord(engine, effort.isEmpty() ? profile.defaultEffort : effort)};
        } catch (Exception unavailable) { return new String[]{"AI 고르기", ""}; }
    }
    private void render() { if (line != null) ModelLine.show(line, parts(), "음성조작 모드"); }
    /** The one model menu (ModelPopover) on this mode's choice; with no AI chosen, the full list. */
    private void chooseModel() {
        ScopedModels selection; try { selection = models(); } catch (Exception e) { store.error(e.getMessage()); return; }
        popover(activity, ui, store, selection, this::allModels, this::render).show(line);
    }
    /**
     * The mode's model menu (설정, and the mode's own model button or "모델 변경 메뉴 띄워줘": VoiceControlModelActivity): the
     * judge first, its own page (준: "음성조작은 디시전을 메인으로 하고 디시전은 다른 모델이랑 같이 두지마"): Gemini 디시전, GPT
     * 디시전, Liquid 디시전 (core/DecisionModels; a judge whose key is missing says so and opens where the key goes) and 디시전
     * 쓰지 않기; under them one row, the AI (확신 없을 때, or 판단하는 AI with no judge), whose page is the one ModelPopover every
     * chat has on ScopedModels.voiceControl with 자동 (the free order, NVIDIA first) above its models. A choice is used from the
     * next utterance and the bubble says so.
     */
    static ModelPopover popover(Activity activity, Ui ui, AppStore store, ScopedModels selection, Runnable more, Runnable changed) {
        TeamRoster roster = new TeamRoster(store, selection);
        Runnable told = () -> { if (changed != null) changed.run(); if (store.voiceControlActive) try { activity.startService(new Intent(activity, VoiceControlService.class).setAction(VoiceControlService.MODEL)); } catch (RuntimeException notRunning) {} };
        // A model or another AI picked on the AI's page is the AI from then on (자동 off); the judge stays.
        Runnable picked = () -> { VoiceControlService.aiAuto(store, false); told.run(); };
        boolean auto = VoiceControlService.aiAuto(store);
        // 자동's AI shown on its page: its models, none checked (자동 is).
        String[] now = VoiceControlService.ai(store, selection);
        if (auto && !now[0].isEmpty() && !now[0].equals(selection.engine())) try { selection.chooseEngine(now[0]); } catch (Exception unreadable) { /* its own page */ }
        ModelPopover menu = new ModelPopover(activity, ui, store, selection, new ModelPopover.Catalog() {
            @Override public org.json.JSONArray models(String e) {
                // The judges are on the first page, never among an AI's models.
                org.json.JSONArray list = roster.catalog(e), out = new org.json.JSONArray();
                for (int i = 0; i < list.length(); i++) { org.json.JSONObject m = list.optJSONObject(i); if (m == null || !DecisionModels.judge(m.optString("id"))) out.put(list.opt(i)); }
                return out;
            }
            @Override public String label(String e, String m) { return roster.label(e, m); }
            @Override public dev.jun.gyeot.core.Reasoning.Profile profile(String e, String m) { return new TeamRoster(store).profile(e, m); }
            @Override public String effortLabel(String e, String effort) { return MyTubeChat.effortWord(e, effort); }
            @Override public String effortHint(String effort, String fallback) { return MainActivity.effortHint(effort, fallback); }
            @Override public String team() { return ""; }
        }, e -> {
            try { selection.chooseEngine(e); } catch (Exception failed) { store.error(failed.getMessage()); return; }
            if (!store.ready(e)) android.widget.Toast.makeText(activity, WorkBook.author(e) + "를 설정에서 먼저 연결해 주세요.", android.widget.Toast.LENGTH_LONG).show();
            picked.run();
        }, more, null, picked);
        if (auto) menu.unmarked();
        return menu.front(front(activity, store, now, auto, told));
    }
    /** The first page: the judges and 디시전 쓰지 않기, then the AI's row; 자동 for the AI's page. */
    private static ModelPopover.Front front(Activity activity, AppStore store, String[] ai, boolean auto, Runnable told) {
        String chosen = VoiceControlService.judgeChosen(store), inEffect = VoiceControlService.judging(store);
        java.util.List<ModelPopover.Pick> picks = new java.util.ArrayList<>();
        for (DecisionModels.Judge j : DecisionModels.ALL) {
            boolean ok = VoiceControlService.judgeUsable(store, j), on = j.key().equals(inEffect);
            if (DecisionModels.OPENROUTER.equals(j.engine())) { picks.add(openRouter(activity, store, j, on, told)); continue; }
            // OpenRouter 디시전 says the model it uses (its mode picks it: 설정 → 디시전).
            String note = ok ? (DecisionModels.OPENROUTER.equals(j.engine()) ? store.openrouterModels.pickName() : "") : DecisionModels.OPENROUTER.equals(j.engine()) && store.openrouter.connected() ? "모델 없음" : "키 필요";
            picks.add(new ModelPopover.Pick(j.name(), note, on, () -> {
                if (!VoiceControlService.judgeUsable(store, j)) { store.error(j.need()); openKey(activity, store, j); return; }
                if (j.key().equals(VoiceControlService.judging(store))) return;
                VoiceControlService.judge(store, j.key()); told.run();
            }));
        }
        boolean none = DecisionModels.NONE.equals(inEffect);
        picks.add(new ModelPopover.Pick("디시전 쓰지 않기", "AI가 판단", none, () -> {
            if (DecisionModels.NONE.equals(VoiceControlService.judging(store))) return;
            VoiceControlService.judge(store, DecisionModels.NONE); told.run();
        }));
        String name = ai[0].isEmpty() ? "없음" : new TeamRoster(store).label(ai[0], ai[1]);
        String value = auto ? (ai[0].isEmpty() ? "자동 · 무료 AI 없음" : "자동 · " + name) : name;
        // A judge chosen whose key is gone says so here: the AI judges until it is back.
        String title = none ? "판단하는 AI" : "확신 없을 때 AI";
        String head = !chosen.equals(inEffect) && DecisionModels.byKey(chosen) != null ? "디시전 · " + DecisionModels.byKey(chosen).name() + " 키 없음" : "디시전";
        ModelPopover.Pick autoPick = new ModelPopover.Pick("자동", ai[0].isEmpty() ? "무료 AI 없음" : "무료 AI 먼저 · " + WorkBook.author(ai[0]), auto, () -> {
            if (VoiceControlService.aiAuto(store)) return;
            VoiceControlService.aiAuto(store, true); told.run();
        });
        return new ModelPopover.Front(head, picks, title, value, autoPick);
    }
    /**
     * OpenRouter's decision models one by one (준: "음성조작에 open라우터 모델이 선택이 안돼", "기존에 우리가 쓰는 지피티 제미나이
     * 리퀴드는 그걸 쓰고 나머지는 오픈라우터꺼 쓰기"): a row (›) whose side card has 앱이 고름 (the mode's pick) and every model
     * OpenRouter 디시전 can use (never Gemini's, GPT's or Liquid's own), the best known first, each with its price; choosing one
     * pins it and makes OpenRouter 디시전 the judge. No key: the key sheet. No list yet: it is fetched and the card says so.
     */
    private static ModelPopover.Pick openRouter(Activity activity, AppStore store, DecisionModels.Judge j, boolean on, Runnable told) {
        OpenRouterModels models = store.openrouterModels;
        if (!store.openrouter.connected()) return new ModelPopover.Pick("OpenRouter", "키 필요", false, () -> openKey(activity, store, j), java.util.List.of());
        // A key OpenRouter refused ("User not found.": deleted or pasted wrong): the row says so and opens the key sheet.
        if (store.openrouter.rejected()) return new ModelPopover.Pick("OpenRouter", OpenRouterKey.MANAGEMENT.equals(store.openrouter.rejectedWhy()) ? "관리용 키 · 일반 키 넣기" : "키 거절됨 · 다시 넣기", false, () -> OpenRouterUi.keySheet(activity, new Ui(activity), store), java.util.List.of());
        java.util.List<OpenRouterCatalog.Model> list = models.choices();
        java.util.List<ModelPopover.Pick> side = new java.util.ArrayList<>();
        if (list.isEmpty()) {
            if (!models.syncing()) models.sync("음성조작 메뉴");
            side.add(new ModelPopover.Pick("목록을 받는 중이에요", "잠시 뒤 다시 열어 주세요", false, () -> {}));
            return new ModelPopover.Pick("OpenRouter", "목록 받는 중", false, null, side);
        }
        boolean pinned = DecisionRegistry.PINNED.equals(models.mode());
        String mode = pinned ? DecisionRegistry.AUTO : models.mode();
        DecisionRegistry.Pick auto = models.pickFor(mode);
        side.add(new ModelPopover.Pick("앱이 고름 · " + DecisionRegistry.label(mode), auto.none() ? "없음" : auto.model() == null ? auto.id() : OpenRouterCatalog.shortName(auto.model()),
            on && !pinned, () -> { models.choose(mode, null); VoiceControlService.judge(store, DecisionModels.OPENROUTER); told.run(); }));
        for (OpenRouterCatalog.Model m : list) {
            String detail = DecisionRegistry.shortPrice(m) + (m.takes("image") ? " · 그림" : "");
            side.add(new ModelPopover.Pick(OpenRouterCatalog.shortName(m), detail, on && pinned && m.id().equals(models.pinned()), () -> {
                models.choose(DecisionRegistry.PINNED, m.id()); VoiceControlService.judge(store, DecisionModels.OPENROUTER); told.run();
            }));
        }
        String now = models.pickName();
        return new ModelPopover.Pick("OpenRouter", on ? (now.isEmpty() ? "사용 중" : "사용 중 · " + now) : list.size() + "개", false, null, side);
    }
    /** Whether a judge can be used now: its AI's key is saved. */
    static boolean usable(AppStore store, DecisionModels.Judge judge) { return VoiceControlService.judgeUsable(store, judge); }
    /** Where a judge's key goes: Gemini's key page, or the OpenAI API key sheet. */
    private static void openKey(Activity activity, AppStore store, DecisionModels.Judge judge) {
        try {
            if (WorkBook.OPENAI.equals(judge.engine())) OpenAiApiUi.keySheet(activity, new Ui(activity), store);
            else if (DecisionModels.LIQUID.equals(judge.engine())) LiquidUi.keySheet(activity, new Ui(activity), store);
            // OpenRouter 디시전: the key sheet, or (key there, no model yet) the 디시전 page where its model and list are.
            else if (DecisionModels.OPENROUTER.equals(judge.engine())) {
                if (!store.openrouter.connected()) OpenRouterUi.keySheet(activity, new Ui(activity), store);
                else activity.startActivity(new Intent(activity, MainActivity.class).putExtra(MainActivity.SETTINGS_PAGE, DecisionCenterUi.PAGE));
            }
            else activity.startActivity(new Intent(activity, MainActivity.class).putExtra(MainActivity.SETTINGS_PAGE, "key"));
        } catch (RuntimeException ignored) { /* the line said what it needs */ }
    }
    private void allModels() {
        FileExplorerModelUi.show(activity, store, this::models, "음성조작 모드", "음성조작에 적용", () -> !activity.isDestroyed(), dialog -> dialog.show(), this::render);
    }
    TextView modelLine() { return line; }
}
