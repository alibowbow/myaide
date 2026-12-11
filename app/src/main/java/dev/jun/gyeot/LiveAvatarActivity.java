package dev.jun.gyeot;

import android.Manifest;
import android.app.Activity;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;
import android.speech.tts.TextToSpeech;
import android.speech.tts.UtteranceProgressListener;
import android.text.format.DateFormat;
import android.view.Gravity;
import android.view.View;
import android.view.WindowInsets;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;

import dev.jun.gyeot.core.LiveAvatarPlan;
import dev.jun.gyeot.core.LiveMotion;
import dev.jun.gyeot.core.VoiceControl;

import java.io.File;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Random;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/**
 * 아바타 만들기 (준: "live 2d캐릭터를 생성하는 아바타 만들기 기능을 구축해줘", "2d라이브 에이전트 아바타를 만드는거라고 보면돼"):
 * the stage (the avatar in use: it breathes, blinks, looks about, is touched as 퍼레 is, talks with its mouth moving to the
 * words, makes faces and gestures, and follows 음성조작 while it runs), its settings (the main chat's face, answers said aloud),
 * the avatars made, and making a new one: GPT image draws the character (as many candidates as 준 wants), 준 picks one, Nano
 * Banana (Antigravity) separates its parts (each tried again until it comes out well), and the rig is built (LiveAvatarMaker).
 * No camera and no microphone moves it (준: "나를 흉내내는 캐릭터를 만드는개 아니라서").
 */
public final class LiveAvatarActivity extends Activity {
    private static final int PICK = 41, MIC = 42;
    private Ui ui;
    private AppStore store;
    private final Handler main = new Handler(Looper.getMainLooper());
    private final ExecutorService io = Executors.newSingleThreadExecutor(r -> { Thread t = new Thread(r, "gyeot-live-avatar-ui"); t.setDaemon(true); return t; });
    private final Random random = new Random();
    private boolean destroyed, resumed;
    private LinearLayout body, jobBox, listBox;
    private LiveAvatarView stage;
    private TextView bubble, empty;
    private EditText nameIn, descIn;
    private String style = LiveAvatarPlan.STYLES[0][0];
    private int count = 4, tries = 2;
    private byte[] reference;
    private TextView referenceNote;
    private final Map<String, Bitmap> thumbs = new HashMap<>();
    private Voice voice;
    private LiveAvatarTalk talker;
    private boolean talking;
    private EditText chatIn;
    private TextView modelLine, talkButton;
    private String lastPhase = "";
    private int stageTicket;

    @Override public void onCreate(Bundle state) {
        super.onCreate(state);
        ui = new Ui(this);
        store = ((GyeotApp) getApplication()).store();
        int wide = getResources().getConfiguration().screenWidthDp, side = wide > 640 ? (wide - 600) / 2 : 16;
        ScrollView scroll = new ScrollView(this); body = ui.column(); body.setPadding(ui.dp(side), ui.dp(4), ui.dp(side), ui.dp(32)); scroll.addView(body);
        scroll.setBackgroundColor(Ui.BG);
        scroll.setOnApplyWindowInsetsListener((v, insets) -> {
            var bars = insets.getInsets(WindowInsets.Type.systemBars() | WindowInsets.Type.displayCutout());
            v.setPadding(bars.left, bars.top, bars.right, Math.max(bars.bottom, insets.getInsets(WindowInsets.Type.ime()).bottom)); return insets;
        });
        setContentView(scroll); scroll.requestApplyInsets();
        draw();
        LiveAvatarMaker.Job unfinished = LiveAvatarMaker.job;
        if (unfinished == null) io.execute(this::reopenUnfinished);
    }

    // ── the page ─────────────────────────────────────────────────────────────────────
    private void draw() {
        LinearLayout top = ui.row();
        top.addView(ui.backButton("뒤로", this::finish), new LinearLayout.LayoutParams(0, -2, 1));
        ImageView[] more = {null};
        more[0] = ui.iconButton(R.drawable.ic_more, Ui.BG, Ui.MUTED, "아바타 메뉴", () -> menu(more[0]));
        top.addView(more[0], new LinearLayout.LayoutParams(ui.dp(44), ui.dp(44)));
        body.addView(top);
        TextView title = ui.title("아바타 만들기", 26); title.setAccessibilityHeading(true); ui.add(body, title, 4);
        ui.add(body, ui.label("GPT 이미지로 캐릭터를 그리고, 나노바나나가 부위를 나눠 말하고 표정 짓는 2D 라이브 아바타를 만들어요.", 13, Ui.MUTED), 12);

        // the stage
        FrameLayout frame = new FrameLayout(this); frame.setBackground(ui.glass(24, false)); frame.setClipToOutline(true);
        stage = new LiveAvatarView(this); stage.setPadding(ui.dp(8), ui.dp(28), ui.dp(8), 0);
        frame.addView(stage, new FrameLayout.LayoutParams(-1, -1));
        empty = ui.label("아직 아바타가 없어요.\n아래에서 새로 만들어 보세요.", 15, Ui.MUTED); empty.setGravity(Gravity.CENTER);
        frame.addView(empty, new FrameLayout.LayoutParams(-1, -1));
        bubble = ui.text("", 15, 560, Ui.TEXT); bubble.setBackground(ui.shape(Ui.CARD, 18)); bubble.setPadding(ui.dp(14), ui.dp(9), ui.dp(14), ui.dp(9));
        bubble.setMaxLines(4); bubble.setElevation(ui.dp(2)); bubble.setAlpha(0); bubble.setAccessibilityLiveRegion(View.ACCESSIBILITY_LIVE_REGION_POLITE);
        FrameLayout.LayoutParams bp = new FrameLayout.LayoutParams(-2, -2, Gravity.TOP | Gravity.CENTER_HORIZONTAL); bp.topMargin = ui.dp(12); bp.leftMargin = bp.rightMargin = ui.dp(16);
        frame.addView(bubble, bp);
        int tall = Math.min(ui.dp(460), Math.round(getResources().getDisplayMetrics().heightPixels * 0.52f));
        LinearLayout.LayoutParams fp = new LinearLayout.LayoutParams(-1, tall); fp.bottomMargin = ui.dp(10); body.addView(frame, fp);
        stage.onTouched(new LiveAvatarView.Touched() {
            @Override public void tapped(boolean head) { tap(head); }
            @Override public void held() { if (!talking) toggleTalk(); }
            @Override public void petted() { say(pick("헤헤, 좋아.", "쓰담쓰담 최고야!", "기분 좋아져."), false); }
            @Override public void dizzy() { say(pick("어질어질…", "그만 그만, 눈이 돌아가!", "우왓, 빙글빙글해."), false); }
        });

        // talking with it: by voice (말로 대화하기: it listens again after each answer) or typed, answered by 음성조작's AI
        LinearLayout actions = ui.row();
        LinearLayout.LayoutParams half = new LinearLayout.LayoutParams(0, -2, 1); half.rightMargin = ui.dp(8);
        talkButton = ui.button("말로 대화하기", true, this::toggleTalk);
        actions.addView(talkButton, half);
        actions.addView(ui.button("말 시켜 보기", false, this::lines), new LinearLayout.LayoutParams(0, -2, 1));
        ui.add(body, actions, 8);
        LinearLayout composer = ui.row(); composer.setGravity(Gravity.CENTER_VERTICAL);
        chatIn = ui.input("아바타에게 글로 말 걸기", 1, 400); chatIn.setContentDescription("아바타에게 할 말");
        chatIn.setImeOptions(android.view.inputmethod.EditorInfo.IME_ACTION_SEND); chatIn.setSingleLine(true);
        chatIn.setOnEditorActionListener((v, action, event) -> { if (action == android.view.inputmethod.EditorInfo.IME_ACTION_SEND) { sendTyped(); return true; } return false; });
        composer.addView(chatIn, new LinearLayout.LayoutParams(0, -2, 1));
        ImageView send = ui.sendButton("보내기", this::sendTyped);
        LinearLayout.LayoutParams sp0 = new LinearLayout.LayoutParams(ui.dp(44), ui.dp(44)); sp0.leftMargin = ui.dp(8);
        composer.addView(send, sp0);
        body.addView(composer);
        modelLine = ModelLine.make(this, ui, v -> chooseModel());
        body.addView(ModelLine.row(ui, modelLine));
        modelLabel();
        FrontAgent.put(this, "아바타와 대화", chatIn, this::sendTyped, () -> talker != null && talking, this::stopTalk);
        ui.add(body, ui.footer("음성조작과 같은 AI가 아바타가 되어 답하고, 음성조작 목소리로 입을 움직여 말해요. 톡 치기·여러 번 치기·머리 쓰다듬기에도 반응해요."), 6);

        body.addView(ui.sectionHeader("표정"));
        body.addView(chips(LiveMotion.EXPRESSIONS, key -> { LiveAvatarDrawable d = stage.avatar(); if (d != null) d.motion().expression(key, SystemClock.uptimeMillis(), 4000); }));
        body.addView(ui.sectionHeader("동작"));
        body.addView(chips(LiveMotion.GESTURES, key -> { LiveAvatarDrawable d = stage.avatar(); if (d != null) d.motion().play(key, SystemClock.uptimeMillis()); }));
        body.addView(ui.sectionHeader("상태"));
        Map<String, String> states = new java.util.LinkedHashMap<>();
        String[] names = {"대기", "듣는 중", "들리는 중", "생각 중", "일하는 중", "말하는 중", "기쁨", "슬픔", "오류"};
        for (int i = 0; i < LiveMotion.STATES.size(); i++) states.put(LiveMotion.STATES.get(i), names[i]);
        body.addView(chips(states, key -> {
            LiveAvatarDrawable d = stage.avatar(); if (d == null) return;
            long now = SystemClock.uptimeMillis(); d.motion().state(key, now);
            if ("speaking".equals(key)) d.motion().say("안녕하세요 반가워요 오늘도 같이 해 봐요", now, 0);
            else d.motion().quiet(now);
        }));

        body.addView(ui.sectionHeader("설정"));
        LinearLayout settings = ui.group();
        ui.addRow(settings, ui.switchRow("메인 대화 얼굴로 쓰기", "메인 대화 위의 프로필 자리에 이 아바타가 나와 생각·기쁨·졸림을 표정으로 보여요", LiveAvatarStore.face(this), on -> LiveAvatarStore.face(this, on)), false);
        ui.addRow(settings, ui.switchRow("음성조작 답을 아바타가 말하기", "이 화면이 열려 있을 때 음성조작의 답을 음성조작 목소리로 소리 내 말해요", LiveAvatarStore.aloud(this), on -> { LiveAvatarStore.aloud(this, on); LiveAvatarBus.answersAloud = on && resumed; }), false);
        body.addView(settings);

        body.addView(ui.sectionHeader("만들고 있는 아바타"));
        jobBox = ui.column(); body.addView(jobBox);
        body.addView(ui.sectionHeader("내 아바타"));
        listBox = ui.column(); body.addView(listBox);

        body.addView(ui.sectionHeader("새 아바타 만들기"));
        LinearLayout form = ui.card(); form.setPadding(ui.dp(16), ui.dp(14), ui.dp(16), ui.dp(16));
        nameIn = ui.input("이름 (예: 루미)", 1, 40); nameIn.setContentDescription("아바타 이름"); ui.add(form, nameIn, 8);
        descIn = ui.input("어떤 캐릭터인지 적어 주세요 (예: 은발 단발, 큰 보라색 눈, 후드티를 입은 밝은 여자아이)", 3, 600); descIn.setContentDescription("캐릭터 설명"); ui.add(form, descIn, 12);
        form.addView(ui.label("그림체", 13, Ui.MUTED));
        String[] styleNames = new String[LiveAvatarPlan.STYLES.length];
        for (int i = 0; i < styleNames.length; i++) styleNames[i] = LiveAvatarPlan.STYLES[i][1];
        ui.add(form, ui.pills(styleNames, 0, i -> style = LiveAvatarPlan.STYLES[i][0]), 12);
        form.addView(ui.label("한 번에 그릴 후보 수 (모자라면 계속 더 그릴 수 있어요)", 13, Ui.MUTED));
        String[] counts = {"2장", "4장", "6장", "8장"}; int[] countValues = {2, 4, 6, 8};
        ui.add(form, ui.pills(counts, 1, i -> count = countValues[i]), 12);
        referenceNote = ui.label("참고 사진 없음", 13, Ui.MUTED); form.addView(referenceNote);
        ui.add(form, ui.button("참고 사진 고르기 (선택)", false, this::pickReference), 12);
        form.addView(ui.button("캐릭터 그리기", true, this::create));
        body.addView(form);
        ui.add(body, ui.footer("캐릭터는 GPT 이미지(ChatGPT 연결)로, 부위 나누기는 안티그래비티 구독의 나노바나나로 그려요. 사진과 그림은 이 휴대폰에만 저장해요."), 0);

        refreshJob(); refreshList(); loadStage();
    }
    private interface Pick { void pick(String key); }
    private View chips(Map<String, String> items, Pick pick) {
        View[] views = new View[items.size()]; int i = 0;
        for (Map.Entry<String, String> e : items.entrySet()) { String key = e.getKey(); views[i++] = ui.chip(e.getValue(), () -> pick.pick(key)); }
        View strip = ui.strip(8, views); strip.setPadding(ui.dp(4), 0, ui.dp(4), 0); return strip;
    }
    private void menu(View at) {
        String id = LiveAvatarStore.current(this);
        Ui.Menu m = ui.menu("아바타");
        m.item("내 아바타 목록 새로 보기", () -> { refreshList(); loadStage(); });
        if (!id.isEmpty()) {
            m.item("지금 아바타 이름 바꾸기", () -> rename(id));
            m.danger("지금 아바타 지우기", () -> delete(id));
        }
        m.show(at);
    }

    // ── the stage ────────────────────────────────────────────────────────────────────
    private void loadStage() {
        int ticket = ++stageTicket;
        io.execute(() -> {
            LiveAvatarDrawable d = LiveAvatarDrawable.current(this, false, true);
            String cur = LiveAvatarStore.current(this);
            String oldId = d == null && !cur.isEmpty() && LiveAvatarDrawable.old(this, cur) ? cur : "";
            main.post(() -> {
                if (destroyed || ticket != stageTicket) { if (d != null) d.recycle(); return; }
                stage.avatar(d);
                if (talker != null) { talker.close(); talker = null; talking = false; talkLabel(); }
                empty.setVisibility(d == null ? View.VISIBLE : View.GONE);
                empty.setOnClickListener(null);
                if (d == null && !oldId.isEmpty()) {
                    empty.setText("이 아바타는 예전 방식으로 나눠서 움직이지 않아요.\n여기를 누르면 고른 그림으로 부위를 새로 나눠요.");
                    empty.setOnClickListener(v -> again(oldId));
                } else if (d == null) empty.setText("아직 아바타가 없어요.\n아래에서 새로 만들어 보세요.");
                if (d != null) { long now = SystemClock.uptimeMillis(); d.motion().expression("smile", now, 2500); d.motion().play("bow", now); }
            });
        });
    }
    private void tap(boolean head) {
        LiveAvatarDrawable d = stage.avatar(); if (d == null) return;
        long now = SystemClock.uptimeMillis();
        if (head) { d.motion().play("tilt", now); d.motion().expression("surprised", now, 1200); bubble(pick("응? 불렀어?", "머리 쓰다듬어 줄 거야?", "왜애?")); }
        else { d.motion().play("hop", now); d.motion().expression(pick("smile", "joy", "wink"), now, 2200); bubble(pick("히히, 간지러워!", "뭐 도와줄까?", "오늘도 같이 힘내자!", "여기 있어!")); }
    }
    private String pick(String... lines) { return lines[random.nextInt(lines.length)]; }
    /** The avatar says a line: shown in its bubble, its face picked (the words, then the decision model), said aloud when asked. */
    private void say(String line, boolean aloud) {
        LiveAvatarDrawable d = stage.avatar(); if (d == null) return;
        bubble(line);
        d.react(line, false);
        if (aloud) { if (voice == null) voice = new Voice(); voice.say(line); }
    }
    private final Runnable hideBubble = () -> bubble.animate().alpha(0).setDuration(260).start();
    private void bubble(String line) {
        main.removeCallbacks(hideBubble);
        bubble.setText(line); bubble.animate().cancel(); bubble.animate().alpha(1).setDuration(160).start();
        main.postDelayed(hideBubble, Math.max(2600, Math.min(9000, 1200 + line.length() * 120L)));
    }
    private void lines() {
        if (stage.avatar() == null) { Toast.makeText(this, "먼저 아바타를 만들어 주세요", Toast.LENGTH_SHORT).show(); return; }
        String name = stage.avatar().name;
        String[] lines = {"안녕! 나는 " + name + "이야. 반가워!", "오늘 할 일 정리 다 끝냈어. 잘했지?", "음… 그건 잘 모르겠어. 조금 더 알아볼게.",
            "미안해, 그건 지금 할 수 없었어.", "와, 정말? 대박이다!", "고마워! 너무 좋아.", "졸려… 오늘은 이만 쉴까?", "뭐 도와줄까? 편하게 말해 줘."};
        Ui.Menu m = ui.menu("말 시켜 보기", "음성조작 목소리로 말해요");
        for (String l : lines) m.item(l, () -> say(l, true));
        m.item("직접 적어서 말 시키기", this::typeLine);
        m.show(null);
    }
    private void typeLine() {
        Ui.Sheet sheet = ui.selectionSheet("말 시키기", "적은 말을 아바타가 소리 내 말해요");
        EditText in = ui.input("아바타가 할 말", 2, 300); sheet.body.addView(in);
        sheet.primary.setText("말하기");
        sheet.primary.setOnClickListener(v -> { String t = in.getText().toString().strip(); if (t.isEmpty()) return; sheet.dismiss(); say(t, true); });
        sheet.show();
    }
    // ── talking with it (LiveAvatarTalk: 음성조작's AI as the avatar, 음성조작's voice) ─────────
    private LiveAvatarTalk talker() {
        if (talker != null) return talker;
        LiveAvatarDrawable d0 = stage.avatar();
        talker = new LiveAvatarTalk(this, store, d0 == null ? "아바타" : d0.name, new LiveAvatarTalk.Listener() {
            @Override public void stage(String s) {
                LiveAvatarDrawable d = stage.avatar(); if (d == null) return;
                long now = SystemClock.uptimeMillis();
                d.motion().state(s, now);
                if ("listening".equals(s)) bubble("듣고 있어. 말해 줘!");
            }
            @Override public void heard(String words) { bubble("“" + words + "”"); }
            @Override public void answer(dev.jun.gyeot.core.LiveAvatarChat.Answer a) {
                LiveAvatarDrawable d = stage.avatar();
                bubble(a.say());
                if (d != null) {
                    long now = SystemClock.uptimeMillis();
                    if (!a.face().isEmpty()) d.motion().expression(a.face(), now, 4000); else d.react(a.say(), false);
                    if (!a.move().isEmpty()) d.motion().play(a.move(), now);
                }
                if (voice == null) voice = new Voice();
                voice.say(a.say(), () -> { if (talking && !destroyed && resumed) talker().listen(); });
            }
            @Override public void failed(String why) {
                bubble(why);
                LiveAvatarDrawable d = stage.avatar(); if (d != null) { long now = SystemClock.uptimeMillis(); d.motion().expression("sad", now, 1800); }
                if (talking) { talking = false; talkLabel(); }
            }
        });
        return talker;
    }
    private void talkLabel() { if (talkButton != null) talkButton.setText(talking ? "대화 멈추기" : "말로 대화하기"); }
    /** 말로 대화하기: it listens, answers aloud, and listens again until stopped. */
    private void toggleTalk() {
        if (talking) { stopTalk(); return; }
        if (stage.avatar() == null) { Toast.makeText(this, "먼저 아바타를 만들어 주세요", Toast.LENGTH_SHORT).show(); return; }
        if (store.voiceControlActive) { bubble("음성조작이 켜져 있으면 마이크를 음성조작이 써. 음성조작을 끄고 다시 눌러 줘. 글로는 지금도 말할 수 있어."); return; }
        if (checkSelfPermission(Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED) { requestPermissions(new String[]{Manifest.permission.RECORD_AUDIO}, MIC); return; }
        talking = true; talkLabel();
        if (voice != null) voice.stop();
        talker().listen();
    }
    private void stopTalk() {
        talking = false; talkLabel();
        if (talker != null) talker.stop();
        if (voice != null) voice.stop();
    }
    private void sendTyped() {
        if (chatIn == null) return;
        String t = chatIn.getText().toString().strip(); if (t.isEmpty()) return;
        if (stage.avatar() == null) { Toast.makeText(this, "먼저 아바타를 만들어 주세요", Toast.LENGTH_SHORT).show(); return; }
        chatIn.setText("");
        if (voice != null) voice.stop();
        talker().say(t);
    }
    private void modelLabel() { if (modelLine != null) ModelLine.show(modelLine, ProjectActivity.modelParts(store, () -> ScopedModels.voiceControl(store)), "음성조작과 같은 AI"); }
    /** The same model menu as every chat input, for 음성조작's AI (the avatar answers with it, so 음성조작 does too). */
    private void chooseModel() {
        ScopedModels selection; try { selection = ScopedModels.voiceControl(store); } catch (Exception e) { Toast.makeText(this, e.getMessage(), Toast.LENGTH_LONG).show(); return; }
        Runnable changed = this::modelLabel;
        Runnable all = () -> FileExplorerModelUi.show(this, store, () -> ScopedModels.voiceControl(store), "음성조작 AI", "음성조작에 적용", () -> !isDestroyed(), dialog -> dialog.show(), changed);
        String engine = selection.engine();
        if (engine == null || engine.isBlank() || !store.ready(engine)) { all.run(); return; }
        TeamRoster roster = new TeamRoster(store, selection);
        new ModelPopover(this, ui, store, selection, new ModelPopover.Catalog() {
            @Override public org.json.JSONArray models(String e) { return roster.catalog(e); }
            @Override public String label(String e, String m) { return roster.label(e, m); }
            @Override public dev.jun.gyeot.core.Reasoning.Profile profile(String e, String m) { return new TeamRoster(store).profile(e, m); }
            @Override public String effortLabel(String e, String effort) { return MyTubeChat.effortWord(e, effort); }
            @Override public String effortHint(String effort, String fallback) { return MainActivity.effortHint(effort, fallback); }
            @Override public String team() { return ""; }
        }, e -> {
            try { selection.chooseEngine(e); } catch (Exception failed) { Toast.makeText(this, failed.getMessage(), Toast.LENGTH_LONG).show(); return; }
            if (!store.ready(e)) Toast.makeText(this, dev.jun.gyeot.core.WorkBook.author(e) + "를 설정에서 먼저 연결해 주세요.", Toast.LENGTH_LONG).show();
            changed.run();
        }, all, null, changed).without(dev.jun.gyeot.core.WorkBook.ANTIGRAVITY).show(modelLine);
    }
    @Override public void onRequestPermissionsResult(int request, String[] permissions, int[] results) {
        super.onRequestPermissionsResult(request, permissions, results);
        if (request == MIC && results.length > 0 && results[0] == PackageManager.PERMISSION_GRANTED) toggleTalk();
        else if (request == MIC) Toast.makeText(this, "말을 걸려면 마이크 권한이 필요해요", Toast.LENGTH_SHORT).show();
    }

    /** 음성조작's lines in the bubble while the stage is open (the stage's own drawable follows its stages and voice). */
    private final LiveAvatarBus.Listener bus = new LiveAvatarBus.Listener() {
        @Override public void line(String line, boolean blocked) { if (!destroyed) bubble(line); }
    };
    private final Runnable refresh = () -> {
        if (destroyed) return;
        LiveAvatarMaker.Job j = LiveAvatarMaker.job;
        String phase = j == null ? "" : j.id + j.phase;
        if (j != null && "done".equals(j.phase) && !phase.equals(lastPhase)) { refreshList(); loadStage(); }
        lastPhase = phase;
        refreshJob();
    };
    private final LiveAvatarMaker.Watcher watcher = j -> { if (!destroyed) { main.removeCallbacks(refresh); main.postDelayed(refresh, 200); } };

    @Override protected void onResume() {
        super.onResume(); resumed = true;
        LiveAvatarBus.answersAloud = LiveAvatarStore.aloud(this);
        LiveAvatarBus.listen(bus); LiveAvatarMaker.watch(watcher);
        refresh.run();
    }
    @Override protected void onPause() {
        resumed = false; LiveAvatarBus.answersAloud = false;
        LiveAvatarBus.unlisten(bus); LiveAvatarMaker.unwatch(watcher);
        if (talking || talker != null) stopTalk();
        if (voice != null) voice.stop();
        super.onPause();
    }
    @Override protected void onDestroy() {
        destroyed = true; main.removeCallbacksAndMessages(null);
        if (voice != null) voice.close();
        if (talker != null) talker.close();
        if (stage != null) stage.release();
        io.shutdownNow();
        for (Bitmap b : thumbs.values()) b.recycle();
        thumbs.clear();
        super.onDestroy();
    }

    // ── my avatars ───────────────────────────────────────────────────────────────────
    private void refreshList() {
        io.execute(() -> {
            List<LiveAvatarStore.Entry> all = LiveAvatarStore.list(this);
            String current = LiveAvatarStore.current(this);
            main.post(() -> {
                if (destroyed) return;
                listBox.removeAllViews();
                LinearLayout group = ui.group(); boolean any = false;
                for (LiveAvatarStore.Entry e : all) {
                    if (!e.done()) continue;
                    any = true;
                    boolean on = e.id().equals(current);
                    String when = DateFormat.format("M월 d일 HH:mm", e.made()).toString();
                    ui.addRow(group, ui.listRow(R.drawable.ic_person, Ui.PURPLE, e.name(), on ? "사용 중 · " + when : when,
                        on ? null : ui.smallChip("쓰기", () -> { LiveAvatarStore.current(this, e.id()); refreshList(); loadStage(); }),
                        () -> entryMenu(e, on)), true);
                }
                if (any) listBox.addView(group);
                else listBox.addView(ui.footer("다 만든 아바타가 여기에 모여요."));
            });
        });
    }
    private void entryMenu(LiveAvatarStore.Entry e, boolean on) {
        Ui.Menu m = ui.menu(e.name());
        if (!on) m.item("이 아바타 쓰기", () -> { LiveAvatarStore.current(this, e.id()); refreshList(); loadStage(); });
        m.item("이름 바꾸기", () -> rename(e.id()));
        m.item("부위 다시 맞추기 (처음 고른 그림으로)", () -> again(e.id()));
        m.danger("지우기", () -> delete(e.id()));
        m.show(null);
    }
    private void rename(String id) {
        Ui.Sheet sheet = ui.selectionSheet("이름 바꾸기", null);
        EditText in = ui.input("새 이름", 1, 40); sheet.body.addView(in);
        sheet.primary.setText("바꾸기");
        sheet.primary.setOnClickListener(v -> {
            String t = in.getText().toString().strip(); if (t.isEmpty()) return; sheet.dismiss();
            io.execute(() -> { try { LiveAvatarStore.rename(this, id, t); } catch (Exception unsaved) { main.post(() -> Toast.makeText(this, "이름을 바꾸지 못했어요", Toast.LENGTH_SHORT).show()); return; } main.post(() -> { if (!destroyed) { refreshList(); loadStage(); } }); });
        });
        sheet.show();
    }
    private void delete(String id) {
        ui.confirm("이 아바타와 만들 때 그린 그림을 모두 지울까요?", "지우기", () -> io.execute(() -> {
            LiveAvatarMaker.Job j = LiveAvatarMaker.job;
            if (j != null && j.id.equals(id)) { LiveAvatarMaker.stop(j); LiveAvatarMaker.job = null; }
            LiveAvatarStore.delete(this, id);
            main.post(() -> { if (!destroyed) { refreshList(); refreshJob(); loadStage(); } });
        })).show();
    }
    /** Runs the separation again for a finished avatar (its saved tries kept; the steps redone from its picked picture). */
    private void again(String id) {
        LiveAvatarMaker.Job running = LiveAvatarMaker.job;
        if (running != null && running.busy()) { Toast.makeText(this, "만드는 중인 아바타가 끝난 뒤에 할 수 있어요", Toast.LENGTH_SHORT).show(); return; }
        io.execute(() -> {
            LiveAvatarMaker.Job j = LiveAvatarMaker.open(this, store, id);
            if (j == null) { main.post(() -> Toast.makeText(this, "이 아바타는 만들 때 기록이 없어요", Toast.LENGTH_SHORT).show()); return; }
            File base = new File(j.work, "base.png");
            try { LiveAvatarMaker.choose(j, base.isFile() ? copyOf(base, j.work) : null, j.tries()); }
            catch (Exception e) { main.post(() -> Toast.makeText(this, LiveAvatarMaker.message(e), Toast.LENGTH_LONG).show()); }
        });
    }
    private static File copyOf(File base, File dir) throws Exception {
        File c = new File(dir, "cand-again-" + System.currentTimeMillis() + ".png");
        java.nio.file.Files.copy(base.toPath(), c.toPath(), java.nio.file.StandardCopyOption.REPLACE_EXISTING);
        return c;
    }
    private void reopenUnfinished() {
        for (LiveAvatarStore.Entry e : LiveAvatarStore.list(this)) {
            if (e.done()) continue;
            if (LiveAvatarMaker.job != null) break;
            LiveAvatarMaker.open(this, store, e.id());
            break;
        }
        main.post(() -> { if (!destroyed) refreshJob(); });
    }

    // ── making one ───────────────────────────────────────────────────────────────────
    private void create() {
        String description = descIn.getText().toString().strip();
        if (description.isEmpty() && reference == null) { Toast.makeText(this, "어떤 캐릭터인지 적어 주세요", Toast.LENGTH_SHORT).show(); descIn.requestFocus(); return; }
        String name = nameIn.getText().toString().strip();
        byte[] ref = reference; String st = style; int n = count;
        io.execute(() -> {
            try { LiveAvatarMaker.start(this, store, name, description, st, ref, n); main.post(() -> { if (!destroyed) { nameIn.setText(""); descIn.setText(""); reference = null; referenceNote.setText("참고 사진 없음"); refreshJob(); Toast.makeText(this, "후보를 그리기 시작했어요", Toast.LENGTH_SHORT).show(); } }); }
            catch (Exception e) { main.post(() -> Toast.makeText(this, LiveAvatarMaker.message(e), Toast.LENGTH_LONG).show()); }
        });
    }
    private void pickReference() {
        if (reference != null) { reference = null; referenceNote.setText("참고 사진 없음"); return; }
        try { startActivityForResult(new Intent(android.provider.MediaStore.ACTION_PICK_IMAGES).setType("image/*"), PICK); }
        catch (RuntimeException none) {
            try { startActivityForResult(new Intent(Intent.ACTION_GET_CONTENT).setType("image/*").addCategory(Intent.CATEGORY_OPENABLE), PICK); }
            catch (RuntimeException neither) { Toast.makeText(this, "사진을 고를 앱이 없어요", Toast.LENGTH_SHORT).show(); }
        }
    }
    @Override protected void onActivityResult(int request, int result, Intent data) {
        super.onActivityResult(request, result, data);
        if (request != PICK || result != RESULT_OK || data == null || data.getData() == null) return;
        android.net.Uri uri = data.getData();
        io.execute(() -> {
            try {
                Bitmap b = android.graphics.ImageDecoder.decodeBitmap(android.graphics.ImageDecoder.createSource(getContentResolver(), uri), (decoder, info, source) -> {
                    int w = info.getSize().getWidth(), h = info.getSize().getHeight(); float k = Math.min(1f, 1024f / Math.max(w, h));
                    decoder.setTargetSize(Math.max(1, Math.round(w * k)), Math.max(1, Math.round(h * k))); decoder.setAllocator(android.graphics.ImageDecoder.ALLOCATOR_SOFTWARE);
                });
                byte[] png = LiveAvatarMaker.png(b); b.recycle();
                main.post(() -> { if (destroyed) return; reference = png; referenceNote.setText("참고 사진을 넣었어요 · 다시 누르면 빼요"); });
            } catch (Exception e) { main.post(() -> Toast.makeText(this, "사진을 읽지 못했어요", Toast.LENGTH_SHORT).show()); }
        });
    }

    private void refreshJob() {
        if (jobBox == null) return;
        jobBox.removeAllViews();
        LiveAvatarMaker.Job j = LiveAvatarMaker.job;
        if (j == null || "done".equals(j.phase) && !j.busy()) {
            jobBox.addView(ui.footer(j != null ? "‘" + j.name() + "’을 다 만들었어요. 위 무대에서 움직여 보세요." : "지금 만들고 있는 아바타가 없어요."));
            return;
        }
        LinearLayout card = ui.card(); card.setPadding(ui.dp(16), ui.dp(14), ui.dp(16), ui.dp(16));
        boolean based = new File(j.work, "base.png").isFile();
        boolean layering = "layering".equals(j.phase);
        String headline = layering ? "부위를 나누는 중 · " + j.done() + "/" + j.steps.size()
            : "failed".equals(j.phase) ? "멈췄어요" : "paused".equals(j.phase) ? "잠시 멈춤 · " + j.done() + "/" + j.steps.size()
            : j.drawing.get() > 0 ? "캐릭터 후보 " + j.drawing.get() + "장 그리는 중" : "마음에 드는 캐릭터를 골라 주세요";
        card.addView(ui.title(j.name() + " · " + headline, 17));
        if (!j.error.isEmpty()) { TextView err = ui.label(j.error, 13, Ui.ERROR); err.setPadding(0, ui.dp(6), 0, 0); card.addView(err); }
        if (!j.note.isEmpty()) { TextView note = ui.label(j.note, 13, Ui.MUTED); note.setPadding(0, ui.dp(4), 0, 0); card.addView(note); }

        if (!layering) {
            // the candidates: tap one to separate it
            if (!j.candidates.isEmpty()) {
                TextView hint = ui.label("후보 " + j.candidates.size() + "장 · 누르면 그 그림으로 부위를 나눠요", 13, Ui.MUTED); hint.setPadding(0, ui.dp(10), 0, ui.dp(6)); card.addView(hint);
                LinearLayout row = null; int perRow = 3, i = 0;
                for (File f : j.candidates) {
                    if (i % perRow == 0) { row = ui.row(); LinearLayout.LayoutParams rp = new LinearLayout.LayoutParams(-1, -2); rp.bottomMargin = ui.dp(8); card.addView(row, rp); }
                    ImageView v = new ImageView(this); v.setScaleType(ImageView.ScaleType.CENTER_CROP); v.setBackground(ui.shape(Ui.FILL, 12)); v.setClipToOutline(true);
                    v.setContentDescription("후보 " + (i + 1) + " 고르기"); v.setOnClickListener(x -> chooseCandidate(j, f));
                    LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0, ui.dp(150), 1); if (i % perRow != perRow - 1) lp.rightMargin = ui.dp(8);
                    row.addView(v, lp); thumb(f, v); i++;
                }
                while (i % perRow != 0) { row.addView(new View(this), new LinearLayout.LayoutParams(0, ui.dp(150), 1)); i++; }
            }
            card.addView(ui.label("부위마다 잘 나올 때까지 최대 몇 번 그릴까요", 13, Ui.MUTED));
            String[] t = {"1번", "2번", "3번", "4번", "6번", "8번"}; int[] tv = {1, 2, 3, 4, 6, 8};
            int at = 1; for (int k = 0; k < tv.length; k++) if (tv[k] == tries) at = k;
            ui.add(card, ui.pills(t, at, k -> tries = tv[k]), 10);
            LinearLayout buttons = ui.row();
            LinearLayout.LayoutParams h = new LinearLayout.LayoutParams(0, -2, 1); h.rightMargin = ui.dp(8);
            buttons.addView(ui.button("후보 2장 더 그리기", false, () -> { LiveAvatarMaker.more(j, 2); refreshJob(); }), h);
            if (j.drawing.get() > 0) buttons.addView(ui.button("그리기 멈추기", false, () -> LiveAvatarMaker.stop(j)), new LinearLayout.LayoutParams(0, -2, 1));
            else if (based && !"done".equals(j.phase)) buttons.addView(ui.button("이어서 나누기", true, () -> resume(j)), new LinearLayout.LayoutParams(0, -2, 1));
            card.addView(buttons);
        }
        if (based && (layering || "paused".equals(j.phase) || "failed".equals(j.phase))) {
            LinearLayout steps = ui.group(); LinearLayout.LayoutParams sp = new LinearLayout.LayoutParams(-1, -2); sp.topMargin = ui.dp(12);
            for (LiveAvatarMaker.StepState s : j.steps.values()) {
                String word = switch (s.state) {
                    case "run" -> s.tries > 1 ? s.tries + "번째 그리는 중" : "그리는 중";
                    case "ok" -> "잘 나왔어요";
                    case "weak" -> "쓸 만해요";
                    case "none" -> s.step.optional() ? "없이 만들어요" : "잘 나뉘지 않았어요";
                    default -> "기다리는 중";
                };
                if (!s.note.isEmpty() && !"none".equals(s.state)) word += " · " + s.note;
                ui.addRow(steps, ui.listRow(0, Ui.ACCENT, s.step.label(), word, null, null), false);
            }
            card.addView(steps, sp);
            if (layering) { LinearLayout.LayoutParams bp = new LinearLayout.LayoutParams(-1, -2); bp.topMargin = ui.dp(10); card.addView(ui.button("멈추기", false, () -> LiveAvatarMaker.stop(j)), bp); }
        }
        jobBox.addView(card);
    }
    private void chooseCandidate(LiveAvatarMaker.Job j, File f) {
        if (j.busy() && j.drawing.get() == 0) return;
        ui.confirm("이 그림으로 부위를 나눌까요? 나노바나나가 부위마다 최대 " + tries + "번씩 그려서 제일 잘 나온 걸 써요. 몇 분 걸릴 수 있어요.", "부위 나누기", () -> io.execute(() -> {
            try { LiveAvatarMaker.choose(j, f, tries); }
            catch (Exception e) { main.post(() -> Toast.makeText(this, LiveAvatarMaker.message(e), Toast.LENGTH_LONG).show()); }
        })).show();
    }
    private void resume(LiveAvatarMaker.Job j) {
        io.execute(() -> {
            try { LiveAvatarMaker.choose(j, null, tries); }
            catch (Exception e) { main.post(() -> Toast.makeText(this, LiveAvatarMaker.message(e), Toast.LENGTH_LONG).show()); }
        });
    }
    private void thumb(File f, ImageView into) {
        Bitmap have = thumbs.get(f.getPath());
        if (have != null) { into.setImageBitmap(have); return; }
        io.execute(() -> {
            BitmapFactory.Options o = new BitmapFactory.Options(); o.inSampleSize = 4;
            Bitmap b = BitmapFactory.decodeFile(f.getPath(), o);
            main.post(() -> { if (destroyed || b == null) return; thumbs.put(f.getPath(), b); into.setImageBitmap(b); });
        });
    }

    // ── the stage's own voice (음성조작's, when the mode is off) ───────────────────────
    /**
     * Says a line in 음성조작's voice: through the mode when it runs (its own hooks move the mouth), else 음성조작's Gemini Live
     * reader (VoiceControlVoice) here, and the phone's voice when Live cannot.
     */
    private final class Voice {
        private VoiceControlVoice live;
        private TextToSpeech phone; private boolean phoneReady; private String pending;
        private int ids;
        private Runnable done;
        void say(String line) { say(line, null); }
        /** after: once the line has been said (or could not be). */
        void say(String line, Runnable after) {
            done = after;
            if (VoiceControlService.avatarLine(line)) { done = null; return; }
            if (live == null) live = new VoiceControlVoice(LiveAvatarActivity.this, store, new VoiceControlVoice.Listener() {
                @Override public void started(String words, boolean brief) { mouth(words, 0); }
                @Override public void ended(String words) { quiet(); }
                @Override public void fellBack(String words, boolean brief, boolean question, String why) { phone(words); }
            });
            live.stop();
            if (phone != null) phone.stop();
            if (live.say(line, false, false)) return;
            phone(line);
        }
        private void phone(String line) {
            if (phone != null && phoneReady) { speak(line); return; }
            pending = line;
            if (phone != null) return;
            phone = new TextToSpeech(getApplicationContext(), status -> main.post(() -> {
                phoneReady = status == TextToSpeech.SUCCESS && phone != null;
                if (!phoneReady) { Toast.makeText(LiveAvatarActivity.this, "목소리를 낼 수 없어요", Toast.LENGTH_SHORT).show(); quiet(); return; }
                phone.setLanguage(java.util.Locale.KOREAN);
                phone.setOnUtteranceProgressListener(new UtteranceProgressListener() {
                    @Override public void onStart(String id) { String w = said.get(id); main.post(() -> { if (w != null) mouth(w, VoiceControl.speakingMs(w)); }); }
                    @Override public void onDone(String id) { said.remove(id); main.post(Voice.this::quiet); }
                    @Override public void onError(String id) { said.remove(id); main.post(Voice.this::quiet); }
                });
                String next = pending; pending = null;
                if (next != null && !destroyed) speak(next);
            }));
        }
        private final Map<String, String> said = new java.util.concurrent.ConcurrentHashMap<>();
        private void speak(String line) {
            String id = "live-avatar-" + (++ids); said.put(id, line);
            phone.speak(line, TextToSpeech.QUEUE_FLUSH, null, id);
        }
        private void mouth(String words, long ms) { LiveAvatarDrawable d = stage.avatar(); if (d != null) d.motion().say(words, SystemClock.uptimeMillis(), ms); }
        private void quiet() {
            LiveAvatarDrawable d = stage.avatar(); if (d != null) d.motion().quiet(SystemClock.uptimeMillis());
            Runnable after = done; done = null; if (after != null) main.postDelayed(after, 350);
        }
        void stop() { done = null; if (live != null) live.stop(); if (phone != null) phone.stop(); quiet(); }
        void close() { if (live != null) live.close(); if (phone != null) phone.shutdown(); phone = null; live = null; }
    }
}
