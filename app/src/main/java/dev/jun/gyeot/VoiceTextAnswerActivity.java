package dev.jun.gyeot;

import android.app.Activity;
import android.app.Dialog;
import android.content.Context;
import android.content.Intent;
import android.graphics.Color;
import android.graphics.drawable.ColorDrawable;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.text.TextUtils;
import android.view.Gravity;
import android.view.View;
import android.view.WindowManager;
import android.webkit.WebResourceRequest;
import android.webkit.WebResourceResponse;
import android.webkit.WebSettings;
import android.webkit.WebView;
import android.webkit.WebViewClient;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import dev.jun.gyeot.core.VoiceTextAnswer;
import java.io.ByteArrayInputStream;
import java.util.ArrayList;
import java.util.concurrent.CancellationException;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.atomic.AtomicReference;

/** 음성조작과 마이크를 공유하는 무음 질의응답 창. 모델의 원문 HTML이나 스크립트는 실행하지 않는다. */
public final class VoiceTextAnswerActivity extends Activity {
    private static final String SESSION = "voiceTextSession";
    private final Handler main = new Handler(Looper.getMainLooper());
    private final ExecutorService worker = Executors.newSingleThreadExecutor(r -> {
        Thread t = new Thread(r, "voice-text-answer"); t.setDaemon(true); return t;
    });
    private final ArrayList<Dialog> dialogs = new ArrayList<>();
    private AppStore store;
    private VoiceControlService service;
    private Ui ui;
    private TextView modelLine, status, question, cancelButton, fallback;
    private ScrollView fallbackScroll;
    private WebView web;
    private volatile boolean closed;
    private boolean resumed;
    private volatile AtomicReference<Runnable> pending;
    private String previousQuestion = "", previousAnswer = "", previousModel = "";
    private FileAiOperationsUi.Connection previousConnection;

    static Intent intent(Context context, long session) {
        return new Intent(context, VoiceTextAnswerActivity.class).putExtra(SESSION, session)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_EXCLUDE_FROM_RECENTS);
    }

    @Override protected void onCreate(Bundle state) {
        super.onCreate(state);
        getWindow().setBackgroundDrawable(new ColorDrawable(Color.TRANSPARENT));
        getWindow().addFlags(WindowManager.LayoutParams.FLAG_SECURE);
        store = ((GyeotApp) getApplication()).store();
        service = VoiceControlService.current();
        if (service == null || !service.attachTextPanel(this, getIntent().getLongExtra(SESSION, -1))) {
            closed = true; finish(); return;
        }
        ui = new Ui(this);
        build();
        refreshModel();
    }

    private void build() {
        FrameLayout root = new FrameLayout(this);
        root.setBackgroundColor(0x55000000);
        LinearLayout card = ui.column();
        card.setBackground(ui.shape(Ui.CARD, 22));
        card.setClipToOutline(true);
        card.setElevation(ui.dp(16));
        card.setPadding(ui.dp(15), ui.dp(10), ui.dp(15), ui.dp(10));
        FrameLayout.LayoutParams bounds = new FrameLayout.LayoutParams(-1, -1, Gravity.CENTER);
        root.addView(card, bounds);
        root.addOnLayoutChangeListener((v,l,t,r,b,ol,ot,or,ob) -> {
            int w = r - l, h = b - t;
            if (w <= 0 || h <= 0) return;
            int width = Math.min(ui.dp(760), Math.max(1, w - ui.dp(24)));
            int height = Math.min(ui.dp(920), Math.max(1, Math.min(h - ui.dp(32), Math.round(h * .84f))));
            if (bounds.width != width || bounds.height != height) {
                bounds.width = width; bounds.height = height; card.setLayoutParams(bounds);
            }
        });
        LinearLayout header = ui.row(); header.setGravity(Gravity.CENTER_VERTICAL);
        TextView title = ui.text("텍스트 답변", 19, 700, Ui.TEXT);
        header.addView(title, new LinearLayout.LayoutParams(0, -2, 1));
        header.addView(action("종료", Ui.MUTED, () -> leave(false)));
        card.addView(header, new LinearLayout.LayoutParams(-1, -2));
        modelLine = action("AI 모델 선택 ⌄", Ui.ACCENT, this::chooseModel);
        modelLine.setGravity(Gravity.CENTER_VERTICAL);
        modelLine.setSingleLine(true); modelLine.setEllipsize(TextUtils.TruncateAt.END);
        modelLine.setBackground(ui.shape(Ui.FILL, 12));
        card.addView(modelLine, new LinearLayout.LayoutParams(-1, ui.dp(44)));
        status = ui.text("듣고 있어요 · 소리 없이 화면으로만 답해요", 13, 500, Ui.MUTED);
        status.setPadding(ui.dp(4), ui.dp(9), ui.dp(4), ui.dp(7));
        status.setMaxLines(2); status.setAccessibilityLiveRegion(View.ACCESSIBILITY_LIVE_REGION_POLITE);
        card.addView(status);
        question = ui.text("", 15, 600, Ui.TEXT);
        question.setPadding(ui.dp(4), ui.dp(4), ui.dp(4), ui.dp(10));
        question.setMaxLines(3); question.setEllipsize(TextUtils.TruncateAt.END);
        question.setVisibility(View.GONE); card.addView(question);
        FrameLayout body = new FrameLayout(this);
        card.addView(body, new LinearLayout.LayoutParams(-1, 0, 1));
        fallbackScroll = new ScrollView(this); fallbackScroll.setFillViewport(true);
        fallback = ui.text("궁금한 내용을 말해 주세요.\n\n비교는 표로, 설명은 제목과 핵심 내용으로 정리해 드려요.\n\n이 모드에서는 휴대폰을 조작하지 않아요.", 16, 450, Ui.TEXT);
        fallback.setTextIsSelectable(true); fallback.setLineSpacing(ui.dp(5), 1f);
        fallback.setPadding(ui.dp(6), ui.dp(14), ui.dp(6), ui.dp(16));
        fallbackScroll.addView(fallback); body.addView(fallbackScroll);
        try {
            web = new WebView(this);
            web.setBackgroundColor(Color.TRANSPARENT);
            WebSettings settings = web.getSettings();
            settings.setJavaScriptEnabled(false); settings.setDomStorageEnabled(false);
            settings.setAllowFileAccess(false); settings.setAllowContentAccess(false);
            settings.setBlockNetworkLoads(true); settings.setLoadsImagesAutomatically(false);
            settings.setCacheMode(WebSettings.LOAD_NO_CACHE);
            settings.setMixedContentMode(WebSettings.MIXED_CONTENT_NEVER_ALLOW);
            settings.setSupportMultipleWindows(false);
            web.setWebViewClient(new WebViewClient() {
                @Override public boolean shouldOverrideUrlLoading(WebView view, WebResourceRequest request) { return true; }
                @Override public boolean shouldOverrideUrlLoading(WebView view, String url) { return true; }
                @Override public WebResourceResponse shouldInterceptRequest(WebView view, WebResourceRequest request) {
                    return new WebResourceResponse("text/plain", "UTF-8", new ByteArrayInputStream(new byte[0]));
                }
            });
            web.setVisibility(View.GONE); body.addView(web);
        } catch (RuntimeException unavailable) { web = null; }
        LinearLayout foot = ui.row(); foot.setGravity(Gravity.CENTER_VERTICAL);
        foot.addView(action("음성조작으로", Ui.ACCENT, () -> leave(true)), new LinearLayout.LayoutParams(0, ui.dp(48), 1));
        cancelButton = action("답변 중지", Ui.MUTED, this::cancelAnswer);
        cancelButton.setVisibility(View.GONE); foot.addView(cancelButton);
        card.addView(foot, new LinearLayout.LayoutParams(-1, -2));
        setContentView(root);
    }

    private TextView action(String label, int color, Runnable run) {
        TextView button = ui.text(label, 14, 650, color);
        button.setGravity(Gravity.CENTER); button.setMinHeight(ui.dp(44));
        button.setPadding(ui.dp(12), 0, ui.dp(12), 0);
        button.setOnClickListener(v -> run.run()); return button;
    }
    private boolean valid() { return !closed && !isFinishing() && !isDestroyed(); }
    private ScopedModels selection() { return ScopedModels.voiceText(store); }
    private void refreshModel() {
        try {
            ScopedModels s = selection(); String e = s.engine(), m = s.model(e);
            if (e == null || e.isBlank() || m == null || m.isBlank() || !store.ready(e)) throw new IllegalStateException();
            modelLine.setText(new TeamRoster(store, s).label(e, m) + "  ⌄");
            modelLine.setContentDescription("텍스트 답변 모델 선택 · " + modelLine.getText());
        } catch (RuntimeException unavailable) {
            modelLine.setText("답변할 AI 모델 선택  ⌄");
            status.setText("먼저 연결된 AI 모델을 선택해 주세요.");
        }
    }
    void chooseModel() {
        if (!valid() || !resumed || dialogs.stream().anyMatch(Dialog::isShowing)) return;
        try {
            FileExplorerModelUi.show(this, store, this::selection, "텍스트 답변", "답변 모델로 사용", this::valid,
                dialog -> { if (valid()) { dialogs.removeIf(d -> !d.isShowing()); dialogs.add(dialog); dialog.show(); } },
                () -> { cancelAnswer(); clearHistory(); refreshModel(); status.setText("모델을 바꿨어요 · 다음 질문부터 적용해요"); });
        } catch (RuntimeException unavailable) { status.setText("모델 목록을 열지 못했어요. AI 연결을 확인해 주세요."); }
    }
    private void clearHistory() {
        previousQuestion = previousAnswer = previousModel = ""; previousConnection = null;
    }

    /** 서비스가 화자·잡음 검사를 통과한 확정 발화만 메인 스레드로 넘긴다. */
    void ask(String words) {
        if (!valid() || !resumed || !hasWindowFocus() || words == null || words.isBlank()) return;
        if (pending != null) { status.setText("답변을 작성 중이에요 · 멈추려면 ‘답변 중지’라고 말해 주세요"); return; }
        final String engine, model, effort;
        final FileAiOperationsUi.Connection connection;
        try {
            ScopedModels s = selection(); engine = s.engine(); model = s.model(engine);
            if (model == null || model.isBlank() || dev.jun.gyeot.core.ModelIds.voiceOnly(model)
                    || dev.jun.gyeot.core.DecisionModels.judge(model)) throw new IllegalStateException();
            effort = new TeamRoster(store).profile(engine, model).normalize(s.effort(engine, model));
            connection = FileAiOperationsUi.Connection.capture(store, engine);
        } catch (Exception unavailable) {
            status.setText("연결된 텍스트 모델을 선택해 주세요. 질문은 전송하지 않았어요."); chooseModel(); return;
        }
        if (previousConnection == null || !engine.equals(previousConnection.engine)
                || !connection.identity.equals(previousConnection.identity) || !model.equals(previousModel)) clearHistory();
        String input = VoiceTextAnswer.input(words, previousQuestion, previousAnswer);
        question.setText("나 · " + words); question.setVisibility(View.VISIBLE);
        status.setText("답변을 작성하고 있어요…");
        cancelButton.setVisibility(View.VISIBLE);
        showPlain("질문을 받았어요. 잠시만 기다려 주세요.");
        AtomicReference<Runnable> ticket = new AtomicReference<>(); pending = ticket;
        boolean dark = Color.luminance(Ui.CARD) < .45f;
        worker.execute(() -> {
            Runnable guard = () -> { if (closed || pending != ticket || Thread.currentThread().isInterrupted()) throw new CancellationException(); };
            try {
                guard.run();
                String answer = FileAiOperationsUi.complete(store, connection, model, effort,
                    VoiceTextAnswer.INSTRUCTIONS, input, guard, ticket);
                guard.run(); connection.check(store);
                if (answer == null || answer.isBlank()) throw new IllegalStateException();
                String page = VoiceTextAnswer.html(answer, dark);
                main.post(() -> {
                    if (!valid() || pending != ticket) return;
                    pending = null; cancelButton.setVisibility(View.GONE);
                    previousQuestion = words; previousAnswer = answer; previousConnection = connection; previousModel = model;
                    status.setText("답변 완료 · 이어서 질문해 주세요");
                    if (web != null) try {
                        web.loadDataWithBaseURL(null, page, "text/html", "UTF-8", null);
                        web.scrollTo(0, 0); web.setVisibility(View.VISIBLE); fallbackScroll.setVisibility(View.GONE); return;
                    } catch (RuntimeException unavailable) { /* 일반 글로 표시 */ }
                    showPlain(answer);
                });
            } catch (Exception failed) {
                main.post(() -> {
                    if (!valid() || pending != ticket) return;
                    pending = null; cancelButton.setVisibility(View.GONE);
                    status.setText("답변을 받지 못했어요");
                    showPlain("선택한 모델의 연결과 사용 가능 여부를 확인해 주세요. 다른 모델로 자동 전송하지 않았어요.");
                });
            }
        });
    }
    private void showPlain(String value) {
        if (web != null) web.setVisibility(View.GONE);
        fallback.setText(value); fallbackScroll.setVisibility(View.VISIBLE); fallbackScroll.scrollTo(0, 0);
    }
    void cancelAnswer() {
        AtomicReference<Runnable> ticket = pending; pending = null;
        if (ticket == null) return;
        Runnable stop = ticket.getAndSet(null);
        if (stop != null) new Thread(() -> { try { stop.run(); } catch (RuntimeException ignored) {} }, "voice-text-cancel").start();
        if (!closed && status != null) {
            cancelButton.setVisibility(View.GONE); status.setText("답변을 멈췄어요 · 다시 질문해 주세요"); showPlain("답변 중지");
        }
    }
    private void leave(boolean resumeControl) {
        if (closed) return;
        closed = true; cancelAnswer(); clearHistory();
        for (Dialog d : new ArrayList<>(dialogs)) if (d.isShowing()) d.dismiss();
        dialogs.clear();
        if (service != null) service.leaveTextPanel(this, resumeControl);
        finish();
    }
    /** 서비스 종료 시 서비스에 종료 요청을 다시 보내지 않는다. */
    void closePanel() { service = null; leave(false); }
    @Override protected void onResume() { super.onResume(); resumed = true; }
    @Override protected void onPause() { resumed = false; super.onPause(); }
    @Override protected void onStop() { if (!closed && !isChangingConfigurations()) leave(false); super.onStop(); }
    @Override protected void onDestroy() {
        if (!closed) leave(false);
        worker.shutdownNow(); main.removeCallbacksAndMessages(null);
        if (web != null) {
            if (web.getParent() instanceof android.view.ViewGroup parent) parent.removeView(web);
            web.stopLoading(); web.destroy(); web = null;
        }
        super.onDestroy();
    }
}
