package dev.jun.gyeot;

import android.app.KeyguardManager;
import android.app.Notification;
import android.content.ClipData;
import android.content.ClipboardManager;
import android.content.Context;
import android.graphics.Color;
import android.graphics.PixelFormat;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.os.PowerManager;
import android.service.notification.StatusBarNotification;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.View;
import android.view.WindowManager;
import android.widget.LinearLayout;
import android.widget.ImageView;
import android.widget.CheckBox;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;
import dev.jun.gyeot.core.KakaoDeskCore;
import dev.jun.gyeot.core.KakaoChatPreview;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;

/** An opt-in, non-modal side panel for KakaoTalk. Reads selected visible chat text only on demand; no recording or background collection. */
final class KakaoDesk {
    static final String KEY = "kakaoDeskOn";
    private static final String HANDLE_Y = "kakaoDeskHandleYdp";
    private int previewLease;
    private final PhoneService service;
    private final AppStore store;
    private final WindowManager wm;
    private final Ui ui;
    private final Handler main = new Handler(Looper.getMainLooper());
    private final Runnable recheck = this::refresh;
    private View handle, panel;
    private LinearLayout content;
    private boolean closed;
    private record Choice(String title, List<KakaoDeskCore.Line> lines, String key, long posted, boolean reply) {
        boolean live() { return !key.isEmpty(); }
    }

    KakaoDesk(PhoneService service, AppStore store) {
        this.service = service; this.store = store;
        wm = service.getSystemService(WindowManager.class); ui = new Ui(service);
    }

    boolean canShow() {
        if (closed || !store.settings.getBoolean(KEY, false) || !kakaoFocused()) return false;
        KeyguardManager keyguard = service.getSystemService(KeyguardManager.class);
        PowerManager power = service.getSystemService(PowerManager.class);
        return (keyguard == null || !keyguard.isKeyguardLocked()) && (power == null || power.isInteractive());
    }

    private boolean kakaoFocused() {
        // While the user presses an overlay Android may name that overlay as active. The
        // focused application window is still the app behind it. Read package names only.
        try {
            for (var w : service.getWindows()) {
                if (!w.isFocused() || w.getType() != android.view.accessibility.AccessibilityWindowInfo.TYPE_APPLICATION) continue;
                var root = w.getRoot();
                if (root != null) return KakaoDeskCore.PKG.contentEquals(root.getPackageName() == null ? "" : root.getPackageName());
            }
        } catch (RuntimeException unavailable) { /* Fall back to the active window. */ }
        return KakaoDeskCore.PKG.equals(PhoneService.frontApp());
    }

    void later() { if (!closed && !main.hasCallbacks(recheck)) main.postDelayed(recheck, 100); }
    void screenOff() { main.removeCallbacks(recheck); hide(); }
    void configurationChanged() { hide(); later(); }
    void close() { closed = true; screenOff(); }
    void refresh() {
        try {
            if (!canShow()) { hide(); return; }
            if (handle != null || panel != null) return;
            TextView chip = ui.text("톡", 14, 720, Color.WHITE);
            chip.setGravity(Gravity.CENTER); chip.setContentDescription("카톡 작업대 열기");
            chip.setBackground(ui.shape(Ui.INDIGO, 18)); chip.setElevation(ui.dp(5));
            chip.setOnClickListener(v -> showPanel());
            WindowManager.LayoutParams p = params(ui.dp(44), ui.dp(44), false);
            p.y = ui.dp(handleY()); handle = chip; wm.addView(chip, p);
            makeDraggable(chip, p);
        } catch (RuntimeException unavailable) { hide(); }
    }

    private WindowManager.LayoutParams params(int width, int height, boolean secure) {
        int flags = WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE | WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL;
        if (secure) flags |= WindowManager.LayoutParams.FLAG_SECURE;
        WindowManager.LayoutParams p = new WindowManager.LayoutParams(width, height, WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY,
            flags, PixelFormat.TRANSLUCENT);
        p.gravity = Gravity.START | Gravity.BOTTOM; p.x = ui.dp(8); return p;
    }
    private int handleY() {
        return Math.max(76, Math.min(maxHandleY(), store.settings.getInt(HANDLE_Y, 108)));
    }
    private int maxHandleY() {
        return Math.max(76, service.getResources().getConfiguration().screenHeightDp - 86);
    }
    private void makeDraggable(TextView chip, WindowManager.LayoutParams p) {
        float[] down = {0}; int[] start = {0}; boolean[] drag = {false};
        chip.setOnLongClickListener(v -> { drag[0] = true; return true; });
        chip.setOnTouchListener((v, e) -> {
            switch (e.getActionMasked()) {
                case MotionEvent.ACTION_DOWN -> { down[0] = e.getRawY(); start[0] = p.y; drag[0] = false; }
                case MotionEvent.ACTION_MOVE -> {
                    if (drag[0]) {
                        p.y = Math.max(ui.dp(76), Math.min(ui.dp(maxHandleY()), start[0] + Math.round(down[0] - e.getRawY())));
                        try { wm.updateViewLayout(chip, p); } catch (RuntimeException detached) { return true; }
                        return true;
                    }
                }
                case MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                    if (drag[0]) {
                        drag[0] = false; chip.setPressed(false);
                        store.settings.edit().putInt(HANDLE_Y, Math.round(p.y / service.getResources().getDisplayMetrics().density)).apply();
                        return true;
                    }
                }
            }
            return false;
        });
    }
    private void remove(View v) { if (v != null && wm != null) try { wm.removeViewImmediate(v); } catch (RuntimeException gone) { /* detached */ } }
    private void hide() { previewLease++; remove(panel); remove(handle); panel = null; handle = null; content = null; }
    private void collapse() { hide(); refresh(); }

    private void showPanel() {
        if (!canShow()) { hide(); return; }
        hide();
        LinearLayout box = ui.column();
        box.setPadding(ui.dp(12), ui.dp(10), ui.dp(12), ui.dp(12));
        box.setBackground(ui.shape(Ui.BG, 20)); box.setElevation(ui.dp(8));
        LinearLayout header = ui.row(); header.setGravity(Gravity.CENTER_VERTICAL);
        TextView title = ui.text("카톡 작업대", 18, 720, Ui.TEXT);
        title.setAccessibilityHeading(true); header.addView(title, new LinearLayout.LayoutParams(0, -2, 1));
        header.addView(ui.chip("닫기", this::collapse)); box.addView(header);
        ScrollView scroll = new ScrollView(service); scroll.setFillViewport(false);
        content = ui.column(); scroll.addView(content);
        box.addView(scroll, new LinearLayout.LayoutParams(-1, 0, 1));
        int[] screen = PhoneService.screenSize();
        int width = Math.min(ui.dp(328), Math.max(ui.dp(220), screen[0] - ui.dp(38)));
        int height = Math.min(ui.dp(400), Math.max(ui.dp(220), screen[1] / 2));
        panel = box;
        WindowManager.LayoutParams layout = params(width, Math.min(height, ui.dp(224)), true);
        layout.y = ui.dp(Math.min(82, handleY()));
        try { wm.addView(box, layout); drawMenu(); }
        catch (RuntimeException refused) { collapse(); }
    }

    private void panelSize(boolean compact) {
        if (panel == null || !(panel.getLayoutParams() instanceof WindowManager.LayoutParams p)) return;
        int available = service.getResources().getConfiguration().screenHeightDp;
        int height = compact ? 224 : Math.max(224, Math.min(410, available / 2));
        if (p.height == ui.dp(height)) return;
        p.height = ui.dp(height);
        try { wm.updateViewLayout(panel, p); } catch (RuntimeException gone) { /* detached */ }
    }
    private void menuTile(LinearLayout row, int icon, String label, Runnable what) {
        LinearLayout cell = ui.column(); cell.setGravity(Gravity.CENTER);
        cell.setPadding(ui.dp(4), ui.dp(5), ui.dp(4), ui.dp(5)); cell.setBackground(ui.shape(Ui.CARD, 12));
        ImageView mark = new ImageView(service); mark.setImageResource(icon); mark.setColorFilter(Ui.INDIGO);
        cell.addView(mark, new LinearLayout.LayoutParams(ui.dp(20), ui.dp(20)));
        TextView caption = ui.text(label, 11, 650, Ui.TEXT); caption.setGravity(Gravity.CENTER); cell.addView(caption);
        cell.setContentDescription(label); cell.setOnClickListener(v -> { if (canShow()) what.run(); else hide(); });
        LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(0, ui.dp(49), 1); p.setMargins(ui.dp(2), ui.dp(2), ui.dp(2), ui.dp(2)); row.addView(cell, p);
    }
    private void drawMenu() {
        if (content == null || !canShow()) { hide(); return; }
        previewLease++;
        panelSize(true); content.removeAllViews();
        LinearLayout top = ui.row(), next = ui.row();
        menuTile(top, R.drawable.ic_sparkle, "대화 분석", this::previewChat);
        menuTile(top, R.drawable.ic_browser, "외부로 열기", () -> {
            hide();
            KakaoBrowserHandoff.open(service, status -> { toast(status); later(); });
        });
        menuTile(next, R.drawable.ic_chat, "폰유즈", this::phoneTools);
        menuTile(next, R.drawable.ic_record, "매크로", this::macros);
        content.addView(top); content.addView(next);
        action("최근 카톡 알림", this::drawList);
    }
    private void previewChat() {
        if (content == null || !canShow()) { hide(); return; }
        panelSize(false); content.removeAllViews();
        action("← 작업대", this::drawMenu);
        if (!store.screenView()) { info("들퍼레 설정에서 ‘화면 보기’를 켜면 지금 보이는 대화만 읽을 수 있어요."); return; }
        List<String> lines = KakaoChatScreen.preview(service);
        if (lines.isEmpty()) { info("현재 화면에서 읽을 수 있는 대화 문장을 찾지 못했어요. 카톡 채팅방을 열고 다시 눌러 주세요."); return; }
        showSelection(lines, "지금 화면에서 찾은 문장");
    }
    private void showSelection(List<String> lines, String source) {
        if (content == null || !canShow()) { hide(); return; }
        panelSize(false); content.removeAllViews(); action("← 작업대", this::drawMenu);
        info(source + " · 분석할 것만 골라 주세요.");
        List<CheckBox> selection = new ArrayList<>();
        for (String line : lines) {
            CheckBox v = new CheckBox(service); v.setText(line); v.setTextColor(Ui.TEXT); v.setChecked(true);
            selection.add(v); ui.add(content, v, 3);
        }
        action("선택 문장으로 AI 분석", () -> {
            List<String> chosen = selection.stream().filter(CheckBox::isChecked).map(v -> v.getText().toString()).toList();
            if (chosen.isEmpty()) { toast("분석할 문장을 선택해 주세요."); return; }
            approveAnalysis(chosen);
        });
    }
    private void approveAnalysis(List<String> chosen) {
        if (content == null || !canShow()) { hide(); return; }
        content.removeAllViews();
        action("← 취소", this::drawMenu);
        info("아래 " + chosen.size() + "개 문장만 외부 Groq 모델에 보냅니다. 동의하지 않으면 보내지 않아요.");
        for (String line : chosen) ui.add(content, ui.label(line, 13, Ui.TEXT), 4);
        action("Groq로 보내 분석", () -> analyze(chosen));
    }
    private void analyze(List<String> chosen) {
        if (content == null || !canShow()) { hide(); return; }
        int lease = ++previewLease;
        content.removeAllViews(); action("← 작업대", this::drawMenu);
        info("결론·일정·답할 일을 정리하고 있어요…");
        String input = String.join("\n", chosen);
        new Thread(() -> {
            String result;
            try { result = Chores.run(store, KakaoChatPreview.ANALYZE, input, true, false); }
            catch (Exception unavailable) { result = "분석을 마치지 못했어요. Groq 연결이나 사용량을 확인해 주세요."; }
            final String answer = result;
            main.post(() -> {
                if (lease != previewLease || content == null || !canShow()) return;
                content.removeAllViews(); action("← 작업대", this::drawMenu);
                ui.add(content, ui.label(answer == null || answer.isBlank() ? "분석 응답이 없어요." : answer, 14, Ui.TEXT), 6);
            });
        }, "kakao-analysis").start();
    }

    private void phoneTools() {
        if (content == null || !canShow()) { hide(); return; }
        panelSize(false); content.removeAllViews(); action("← 작업대", this::drawMenu);
        info("카톡 화면 안에서만 실행 · AI 없이 바로 조작");
        action("위로 스크롤", () -> KakaoDeskTools.phone(service, store, "up", this::toast));
        action("아래로 스크롤", () -> KakaoDeskTools.phone(service, store, "down", this::toast));
        action("카톡에서 뒤로", () -> { collapse(); KakaoDeskTools.phone(service, store, "back", this::toast); });
    }
    private void macros() {
        if (content == null || !canShow()) { hide(); return; }
        panelSize(false); content.removeAllViews(); action("← 작업대", this::drawMenu);
        info("저장된 카톡 매크로만 표시 · 링크 열기에는 녹화가 필요 없어요.");
        var list = KakaoDeskTools.macros(service);
        if (list.isEmpty()) info("실행할 카톡 전용 매크로가 없어요.");
        for (var m : list) action(KakaoDeskCore.clean(m.name(), 54), () -> confirmMacro(m));
    }
    private void confirmMacro(dev.jun.gyeot.core.Macros.Macro macro) {
        if (content == null || !canShow()) { hide(); return; }
        content.removeAllViews(); action("← 취소", this::macros);
        ui.add(content, ui.label("지금 카톡 화면에서 ‘" + KakaoDeskCore.clean(macro.name(), 70) + "’ 매크로를 실행할까요?", 14, Ui.TEXT), 8);
        info("저장된 단계 " + macro.steps().size() + "개");
        action("카톡에서 실행", () -> {
            if (!canShow()) { hide(); return; }
            hide(); KakaoDeskTools.runMacro(service, store, macro.id(), this::toast);
        });
    }

    private void drawList() {
        if (content == null || !canShow()) { hide(); return; }
        panelSize(false); content.removeAllViews(); action("← 작업대", this::drawMenu);
        info("알림에 보인 대화만 · 폰 안에서 정리");
        if (!NoticeListener.on(service) || !NoticeListener.allowed(service)) {
            info("알림 비서와 알림 접근을 켜면 여기에 표시돼요.");
            action("알림 비서 설정", () -> {
                service.startActivity(new android.content.Intent(service, NoticeActivity.class).addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK));
                hide();
            });
            return;
        }
        List<Choice> live = NoticeListener.kakaoShowing(service).stream().map(KakaoDesk::choice).filter(c -> c != null).toList();
        var archive = KakaoDeskCore.archive(NoticeListener.list(service), System.currentTimeMillis());
        if (live.isEmpty() && archive.isEmpty()) info("표시할 카톡 알림이 없어요. 알림이 꺼진 방과 카톡의 이전 대화는 여기서 볼 수 없어요.");
        if (!live.isEmpty()) {
            info("지금 온 알림 · 방 선택");
            for (Choice c : live) roomButton(c);
        }
        if (!archive.isEmpty()) {
            info("지난 24시간 · 알림 제목으로 묶음");
            for (var r : archive) roomButton(new Choice(r.name(), r.lines(), "", 0, false));
        }
        action("새로고침", this::drawList);
    }

    private void roomButton(Choice c) {
        var last = c.lines().get(0);
        LinearLayout row = ui.group();
        String sub = KakaoDeskCore.time(last.at(), ZoneId.systemDefault()) + " · " + KakaoDeskCore.clean(last.text(), 55);
        ui.addRow(row, ui.listRow(R.drawable.ic_chat, Ui.INDIGO, c.title(), sub, ui.chevron(), () -> drawRoom(c)), true);
        ui.add(content, row, 5);
    }

    private void drawRoom(Choice c) {
        if (content == null || !canShow()) { hide(); return; }
        content.removeAllViews();
        action("← 방 목록", this::drawList);
        ui.add(content, ui.text(c.title(), 16, 680, Ui.TEXT), 4);
        info(c.live() ? "이 알림에 담긴 메시지 " + c.lines().size() + "개" : "알림 제목 기준 · 같은 이름의 방은 구분하지 못해요");
        for (String line : KakaoDeskCore.highlights(c.lines())) ui.add(content, ui.label(line, 14, Ui.TEXT), 5);
        action("답장 초안", () -> drawDraft(c));
        if (c.live()) {
            action("이 알림으로 AI 분석", () -> showSelection(
                KakaoChatPreview.safeLines(c.lines().stream().map(KakaoDeskCore.Line::text).toList()), "카톡 알림 한 건에서 찾은 문장"));
            action("카톡에서 이 방 열기", () -> openRoom(c));
        }
    }

    private void openRoom(Choice c) {
        if (!canShow()) { hide(); return; }
        StatusBarNotification live = original(service, c);
        android.app.PendingIntent open = live == null ? null : live.getNotification().contentIntent;
        if (open == null || !KakaoDeskCore.PKG.equals(open.getCreatorPackage())) { toast("알림이 사라졌어요. 카톡에서 방을 선택해 주세요."); return; }
        try { open.send(); collapse(); }
        catch (android.app.PendingIntent.CanceledException | RuntimeException gone) { toast("채팅방을 열 수 없어요."); }
    }

    private void drawDraft(Choice c) {
        if (content == null || !canShow()) { hide(); return; }
        content.removeAllViews();
        action("← 요약", () -> drawRoom(c));
        ui.add(content, ui.text(c.title(), 16, 680, Ui.TEXT), 5);
        String draft = KakaoDeskCore.draft(c.lines());
        ui.add(content, ui.label(draft, 15, Ui.TEXT), 8);
        action("초안 복사", () -> {
            ClipboardManager clipboard = service.getSystemService(ClipboardManager.class);
            if (clipboard != null) { clipboard.setPrimaryClip(ClipData.newPlainText("카톡 답장 초안", draft)); toast("초안을 복사했어요."); }
        });
        if (c.reply()) action("이 문구로 답장 준비", () -> confirm(c, draft));
        else info("복사한 뒤 카톡에 붙여넣어 편집할 수 있어요.");
    }

    private void confirm(Choice c, String draft) {
        if (content == null || !canShow()) { hide(); return; }
        content.removeAllViews();
        action("← 취소", () -> drawDraft(c));
        info("보낼 방: " + c.title());
        ui.add(content, ui.label(draft, 15, Ui.TEXT), 8);
        boolean[] used = {false};
        action("이 방에 보내기", () -> {
            if (used[0]) return;
            if (!canShow() || content == null) { hide(); return; }
            used[0] = true;
            // Remove the send control before dispatch so repeated taps cannot send twice.
            content.removeAllViews();
            Notification.Action reply = currentReply(service, c);
            if (reply == null) { info("알림이 바뀌었거나 사라졌어요. 카톡에서 직접 답장해 주세요."); action("방 목록", this::drawList); return; }
            try { NoticeReply.send(service, reply, draft); info("카톡에 답장을 요청했어요. 전송 여부는 채팅방에서 확인해 주세요."); }
            catch (android.app.PendingIntent.CanceledException | RuntimeException gone) { info("답장 요청을 보내지 못했어요. 카톡에서 직접 답장해 주세요."); }
            action("방 목록", this::drawList);
        });
    }

    private static Notification.Action currentReply(Context context, Choice chosen) {
        StatusBarNotification n = original(context, chosen);
        return n == null ? null : kakaoReply(n.getNotification());
    }

    private static StatusBarNotification original(Context context, Choice chosen) {
        if (!chosen.live()) return null;
        for (StatusBarNotification n : NoticeListener.kakaoShowing(context)) {
            if (!n.getKey().equals(chosen.key()) || n.getPostTime() != chosen.posted()) continue;
            Choice latest = choice(n);
            return latest != null && latest.title().equals(chosen.title()) && latest.lines().equals(chosen.lines()) ? n : null;
        }
        return null;
    }

    private static Notification.Action kakaoReply(Notification note) {
        Notification.Action found = NoticeReply.replyAction(note);
        return found != null && KakaoDeskCore.PKG.equals(found.actionIntent.getCreatorPackage()) ? found : null;
    }

    private static Choice choice(StatusBarNotification n) {
        Notification note = n.getNotification();
        Bundle extras = note.extras;
        if (extras == null) return null;
        String title = KakaoDeskCore.clean(extras.getCharSequence(Notification.EXTRA_CONVERSATION_TITLE), 64);
        if (title.isEmpty()) title = KakaoDeskCore.clean(extras.getCharSequence(Notification.EXTRA_TITLE), 64);
        if (title.isEmpty() || title.matches("(?i)카카오톡|kakaotalk")) return null;
        List<KakaoDeskCore.Line> lines = new ArrayList<>();
        try {
            android.os.Parcelable[] messages = extras.getParcelableArray(Notification.EXTRA_MESSAGES);
            if (messages != null) for (var m : Notification.MessagingStyle.Message.getMessagesFromBundleArray(messages)) {
                String body = m.getText() == null ? "" : m.getText().toString();
                if (KakaoDeskCore.worth(title, body)) lines.add(new KakaoDeskCore.Line(m.getTimestamp(), KakaoDeskCore.clean(body, 280)));
            }
        } catch (RuntimeException malformed) { /* Fall back to this notice's public text. */ }
        if (lines.isEmpty()) {
            CharSequence raw = extras.getCharSequence(Notification.EXTRA_TEXT);
            if (raw != null && KakaoDeskCore.worth(title, raw.toString())) lines.add(new KakaoDeskCore.Line(n.getPostTime(), KakaoDeskCore.clean(raw, 280)));
        }
        if (lines.isEmpty()) return null;
        lines.sort(Comparator.comparingLong(KakaoDeskCore.Line::at).reversed());
        var visible = List.copyOf(lines.subList(0, Math.min(16, lines.size())));
        return new Choice(title, visible, n.getKey(), n.getPostTime(), kakaoReply(note) != null);
    }

    private void info(String words) { ui.add(content, ui.label(words, 12, Ui.MUTED), 6); }
    private void action(String words, Runnable action) { ui.add(content, ui.chip(words, action), 5); }
    private void toast(String line) { Toast.makeText(service, line, Toast.LENGTH_SHORT).show(); }
}
