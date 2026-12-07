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
import android.view.View;
import android.view.WindowManager;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;
import dev.jun.gyeot.core.KakaoDeskCore;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;

/** An opt-in, non-modal side panel for KakaoTalk. No screen scraping, background collection, or model requests. */
final class KakaoDesk {
    static final String KEY = "kakaoDeskOn";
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
            p.y = ui.dp(76); handle = chip; wm.addView(chip, p);
        } catch (RuntimeException unavailable) { hide(); }
    }

    private WindowManager.LayoutParams params(int width, int height, boolean secure) {
        int flags = WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE | WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL;
        if (secure) flags |= WindowManager.LayoutParams.FLAG_SECURE;
        WindowManager.LayoutParams p = new WindowManager.LayoutParams(width, height, WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY,
            flags, PixelFormat.TRANSLUCENT);
        p.gravity = Gravity.END | Gravity.CENTER_VERTICAL; p.x = ui.dp(8); return p;
    }
    private void remove(View v) { if (v != null && wm != null) try { wm.removeViewImmediate(v); } catch (RuntimeException gone) { /* detached */ } }
    private void hide() { remove(panel); remove(handle); panel = null; handle = null; content = null; }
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
        try { wm.addView(box, params(width, height, true)); drawList(); }
        catch (RuntimeException refused) { collapse(); }
    }

    private void drawList() {
        if (content == null || !canShow()) { hide(); return; }
        content.removeAllViews();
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
        if (c.live()) action("카톡에서 이 방 열기", () -> openRoom(c));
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
