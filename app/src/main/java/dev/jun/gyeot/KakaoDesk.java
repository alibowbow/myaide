package dev.jun.gyeot;

import android.app.KeyguardManager;
import android.app.Notification;
import android.content.ClipData;
import android.content.ClipboardManager;
import android.content.Context;
import android.graphics.Bitmap;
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
import android.widget.EditText;
import android.view.inputmethod.InputMethodManager;
import dev.jun.gyeot.core.Macros;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;
import dev.jun.gyeot.core.KakaoDeskCore;
import dev.jun.gyeot.core.KakaoChatPreview;
import dev.jun.gyeot.KakaoDeskLog.Action;
import dev.jun.gyeot.KakaoDeskLog.State;
import dev.jun.gyeot.core.KakaoChatPreview.Message;
import java.io.ByteArrayOutputStream;
import java.time.ZoneId;
import java.util.concurrent.atomic.AtomicReference;
import java.util.function.BooleanSupplier;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;

/** An opt-in, non-modal side panel for KakaoTalk. Reads selected visible chat text only on demand; no recording or background collection. */
final class KakaoDesk {
    static final String KEY = "kakaoDeskOn";
    private static final String HANDLE_Y = "kakaoDeskHandleYdp";
    private volatile int previewLease;
    private final KakaoDeskLog log;
    private AtomicReference<Runnable> photoRequest;
    private Action pendingAction;
    private long pendingStart;
    private void invalidatePreview() {
        previewLease++;
        if (pendingAction != null) finishStep(State.CANCEL, -1, -1);
        if (photoRequest != null) {
            Runnable abort = photoRequest.getAndSet(null);
            if (abort != null) abort.run();
            photoRequest = null;
        }
    }
    private void startStep(Action action) {
        invalidatePreview();
        pendingAction = action; pendingStart = log.start(action);
    }
    private void finishStep(State state, int count, int photos) {
        if (pendingAction != null) log.record(pendingAction, state, count, photos, pendingStart);
        pendingAction = null;
    }
    private final PhoneService service;
    private final AppStore store;
    private final WindowManager wm;
    private final Ui ui;
    private final Handler main = new Handler(Looper.getMainLooper());
    private final Runnable recheck = this::refresh;
    private View handle, panel;
    private LinearLayout content, footer;
    private ScrollView scroll;
    private android.widget.ListView resultList;
    private boolean closed, editing;
    // Only the search controls survive a trip to Kakao's calendar, tied to the original room.
    private String calendarQuery = "", calendarPeriod = "";
    private record CalendarRoom(int window, String title) {
        boolean matches(KakaoChatScreen.Page page) { return page != null && window == page.window() && !title.isBlank() && title.equals(page.room()); }
    }
    private CalendarRoom calendarRoom;
    private void rememberPeriod(String query,String period) {
        var page = store.screenView() ? KakaoChatScreen.layout(service) : null;
        calendarRoom = page == null ? null : new CalendarRoom(page.window(),page.room());
        calendarQuery=query; calendarPeriod=period;
    }
    private record Choice(String title, List<KakaoDeskCore.Line> lines, String key, long posted, boolean reply) {
        boolean live() { return !key.isEmpty(); }
    }

    KakaoDesk(PhoneService service, AppStore store) {
        this.service = service; this.store = store; log = new KakaoDeskLog(service);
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
            android.view.accessibility.AccessibilityWindowInfo topApp = null;
            for (var w : service.getWindows()) {
                if (w.getType() == android.view.accessibility.AccessibilityWindowInfo.TYPE_APPLICATION && topApp == null) topApp = w;
                if (!w.isFocused() || w.getType() != android.view.accessibility.AccessibilityWindowInfo.TYPE_APPLICATION) continue;
                var root = w.getRoot();
                if (root != null) return KakaoDeskCore.PKG.contentEquals(root.getPackageName() == null ? "" : root.getPackageName());
            }
            if (topApp != null) {
                var root = topApp.getRoot();
                return root != null && KakaoDeskCore.PKG.equals(String.valueOf(root.getPackageName()));
            }
        } catch (RuntimeException unavailable) { /* Fall back to the active window. */ }
        return KakaoDeskCore.PKG.equals(PhoneService.frontApp());
    }

    void later() { if (!closed && !main.hasCallbacks(recheck)) main.postDelayed(recheck, 100); }
    void screenOff() { calendarRoom = null; calendarQuery = ""; calendarPeriod = ""; main.removeCallbacks(recheck); hide(); }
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
    private void hide() { editing = false; invalidatePreview(); remove(panel); remove(handle); panel = null; handle = null; content = null; footer = null; scroll = null; resultList = null; }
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
        scroll = new ScrollView(service); scroll.setFillViewport(false);
        content = ui.column(); scroll.addView(content);
        box.addView(scroll, new LinearLayout.LayoutParams(-1, 0, 1));
        footer = ui.column(); box.addView(footer);
        int[] screen = PhoneService.screenSize();
        int width = Math.min(ui.dp(328), Math.max(ui.dp(220), screen[0] - ui.dp(38)));
        int height = Math.min(ui.dp(400), Math.max(ui.dp(220), screen[1] / 2));
        panel = box;
        WindowManager.LayoutParams layout = params(width, Math.min(height, ui.dp(224)), true);
        layout.y = ui.dp(panelBottom(224));
        try { wm.addView(box, layout); log.add(Action.DESK, State.OPEN); drawMenu(); }
        catch (RuntimeException refused) { collapse(); }
    }

    private void keyboard(boolean on) {
        if (editing == on || panel == null || !(panel.getLayoutParams() instanceof WindowManager.LayoutParams p)) return;
        editing = on;
        if (on) p.flags &= ~WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE;
        else {
            var ime = service.getSystemService(InputMethodManager.class);
            if (ime != null) ime.hideSoftInputFromWindow(panel.getWindowToken(), 0);
            p.flags |= WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE;
        }
        p.softInputMode = WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE;
        try { wm.updateViewLayout(panel, p); } catch (RuntimeException gone) { /* panel closed */ }
    }
    private void clearContent() {
        keyboard(false);        content.removeAllViews(); footer.removeAllViews(); scroll.scrollTo(0, 0);
    }

    private int panelBottom(int height) {
        int available = service.getResources().getConfiguration().screenHeightDp;
        return Math.max(8, Math.min(handleY(), available - height - 12));
    }
    private void panelSize(boolean compact) {
        if (panel == null || !(panel.getLayoutParams() instanceof WindowManager.LayoutParams p)) return;
        int available = service.getResources().getConfiguration().screenHeightDp;
        int height = compact ? 224 : Math.max(224, Math.min(410, available / 2));
        if (p.height == ui.dp(height)) return;
        p.height = ui.dp(height); p.y = ui.dp(panelBottom(height));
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
        invalidatePreview();
        panelSize(true); clearContent();
        LinearLayout top = ui.row(), next = ui.row();
        menuTile(top, R.drawable.ic_sparkle, "대화 분석", this::previewChat);
        menuTile(top, R.drawable.ic_browser, "링크 열기", this::showLinks);
        menuTile(top, R.drawable.ic_phone, "폰유즈", this::phoneTools);
        menuTile(next, R.drawable.ic_play, "매크로", this::macros);
        menuTile(next, R.drawable.ic_chat, "최근 카톡 알림", this::drawList);
        menuTile(next, R.drawable.ic_history, "사용 기록", this::showLog);
        content.addView(top); content.addView(next);
        action("본문 검색", this::searchForm);
    }
    private void showLog() {
        if (content == null || !canShow()) { hide(); return; }
        panelSize(false); clearContent(); action("← 작업대", this::drawMenu);
        boolean enabled = log.enabled();
        action(enabled ? "사용 기록 켜짐 · 끄기" : "사용 기록 꺼짐 · 켜기", () -> { log.enabled(!enabled); showLog(); });
        info("최근 " + KakaoDeskLog.LIMIT + "건 · 버튼, 결과, 소요 시간만 이 기기에 보관해요.");
        if (enabled) action("방금 동작에 문제 표시", () -> { log.add(Action.MARK, State.FLAG); showLog(); });
        String lines = log.lines();
        if (lines.isBlank()) { info("아직 기록이 없어요."); return; }
        String[] rows = lines.split("\n");
        for (int i = rows.length - 1; i >= 0; i--) ui.add(content, ui.label(rows[i], 12, Ui.TEXT), 4);
        LinearLayout row = ui.row();
        row.addView(ui.chip("기록 복사", () -> {
            ClipboardManager clipboard = service.getSystemService(ClipboardManager.class);
            if (clipboard != null) { clipboard.setPrimaryClip(ClipData.newPlainText("톡 사용 기록", log.export())); toast("시간순으로 기록을 복사했어요."); }
        }), new LinearLayout.LayoutParams(0, -2, 1));
        row.addView(ui.chip("기록 지우기", () -> {
            clearContent(); info("이 기기의 톡 사용 기록을 모두 지울까요?");
            action("취소", this::showLog); action("모두 지우기", () -> { log.clear(); showLog(); });
        }), new LinearLayout.LayoutParams(0, -2, 1));
        footer.addView(row);
    }
    private void showLinks() {
        if (content == null || !canShow()) { hide(); return; }
        panelSize(false); clearContent(); action("← 작업대", this::drawMenu);
        if (!store.screenView()) {
            log.add(Action.LINKS, State.DISABLED); info("메시지의 링크를 읽으려면 들퍼레 설정에서 ‘화면 보기’를 켜 주세요."); return;
        }
        long started = log.start(Action.LINKS);
        var scan = new KakaoChatScreen.Scan();
        var snapshot = KakaoLinkScreen.read(service, scan);
        List<String> urls = snapshot.urls();
        if (urls.isEmpty() && snapshot.cards().isEmpty()) urls = KakaoBrowserHandoff.addresses(service);
        int count = urls.size() + snapshot.cards().size();
        log.record(Action.LINKS, count == 0 ? State.EMPTY : State.DONE, count, -1, started);
        if (count == 0) {
            log.screen(scan); info("화면에서 읽을 수 있는 주소가 없어요. 카톡에서 말풍선이나 카드의 링크를 복사해 붙여넣을 수 있어요.");
            if (KakaoBrowserHandoff.isBrowser(service)) action("카톡 메뉴로 외부 브라우저 열기", () -> {
                long began = log.start(Action.BROWSER); hide();
                KakaoBrowserHandoff.open(service, status -> {
                    log.record(Action.BROWSER, status.contains("요청했어요") ? State.REQUEST : State.FAILED, -1, -1, began);
                    toast(status); later();
                });
            });
        }
        linkRows(urls);
        cardRows(snapshot.cards(), snapshot.page());
        action("복사한 글에서 링크 찾기", () -> pasteLinks(""));
    }
    private void cardRows(List<KakaoLinkScreen.Card> cards, KakaoChatScreen.Page origin) {
        for (var card : cards) {
            info(card.title() + " · " + card.host());
            action("원본 카드 열기", () -> chooseCard(card, origin, false));
            action("실제 주소 가져오기", () -> chooseCard(card, origin, true));
        }
    }
    private void chooseCard(KakaoLinkScreen.Card card, KakaoChatScreen.Page origin, boolean copy) {
        if (!canShow() || !store.screenView()) { hide(); return; }
        if (!store.phoneControl()) {
            toast("카드 조작은 폰 조작을 켜 주세요. 카톡에서 직접 복사한 링크도 붙여넣을 수 있어요.");
            return;
        }
        startStep(copy ? Action.CARD_COPY : Action.CARD_OPEN);
        int lease=previewLease;
        BooleanSupplier active=() -> lease==previewLease && content!=null && canShow() && store.screenView() && store.phoneControl();
        var snapshot=KakaoLinkScreen.read(service,null);
        Runnable run=() -> {
            if (!active.getAsBoolean()) return;
            var current=KakaoLinkScreen.match(card,KakaoLinkScreen.read(service,null).cards());
            if (current==null) {
                finishStep(State.MOVED,0,-1); toast("원본 카드를 다시 확인할 수 없어요. 카드를 화면에 보이게 한 뒤 다시 선택해 주세요."); return;
            }
            if (copy) {
                KakaoCardActions.copy(service,current,active,() -> keyboard(true),url -> {
                    if (!active.getAsBoolean()) return;
                    finishStep(url.isEmpty()?State.EMPTY:State.DONE,url.isEmpty()?0:1,-1);
                    if (url.isEmpty()) { pasteLinks(card.host()); return; }
                    clearContent(); action("← 링크 목록",this::showLinks); linkRows(List.of(url));
                });
            } else {
                boolean opened=KakaoCardActions.perform(current.click(),android.view.accessibility.AccessibilityNodeInfo.ACTION_CLICK);
                finishStep(opened?State.REQUEST:State.FAILED,opened?1:0,-1);
                if (opened) { collapse(); return; }
                toast("카톡이 이 카드의 열기 동작을 제공하지 않아요. 원본 카드를 직접 눌러 주세요.");
            }
        };
        if (KakaoLinkScreen.match(card,snapshot.cards())==null && origin!=null && origin.sameRoom(snapshot.page())
                && snapshot.page().position(card.message().row())) main.postDelayed(run,360);
        else run.run();
    }
    private void pasteLinks(String host) {
        if (!canShow() || !store.screenView()) { hide(); return; }
        invalidatePreview(); clearContent(); action("← 링크 목록",this::showLinks);
        info(host.isEmpty() ? "카톡에서 복사한 주소나 말풍선을 붙여넣으세요." :
            "카톡 카드의 메뉴에서 링크를 복사한 뒤 아래에 붙여넣으세요. " + host + "의 원본 주소를 확인해요.");
        keyboard(true);
        EditText field=ui.input("주소 또는 메시지 붙여넣기",2,16000); ui.add(content,field,5);
        action("링크 찾기",() -> {
            if (!canShow() || !store.screenView()) { hide(); return; }
            List<String> urls=KakaoDeskLinks.links(field.getText());
            if (!host.isEmpty()) {
                String url=KakaoCardActions.destination(field.getText(),host);
                urls=url.isEmpty()?List.of():List.of(url);
            }
            if (urls.isEmpty()) { toast("원본 주소를 찾지 못했어요."); return; }
            clearContent(); action("← 링크 목록",this::showLinks); linkRows(urls);
        });

    }
    private void linkRows(List<String> urls) {
        for (String url : urls) {
            TextView address = ui.label(url, 14, Ui.TEXT);
            address.setMaxLines(3); address.setEllipsize(android.text.TextUtils.TruncateAt.END); ui.add(content, address, 3);
            LinearLayout row = ui.row();
            row.addView(ui.chip("주소 복사", () -> {
                if (canShow() && store.screenView()) copyChat("카톡 링크", url, Action.COPY_LINK, 1);
            }), new LinearLayout.LayoutParams(0, -2, 1));
            row.addView(ui.chip("Chrome", () -> openLink(url, true)), new LinearLayout.LayoutParams(0, -2, 1));
            row.addView(ui.chip("연결 앱", () -> openLink(url, false)), new LinearLayout.LayoutParams(0, -2, 1));
            ui.add(content, row, 10);
        }
    }
    private void openLink(String url, boolean chrome) {
        if (!canShow() || !store.screenView()) { hide(); return; }
        Action target = chrome ? Action.CHROME : Action.APP;
        long began = log.start(target);
        try { service.startActivity(KakaoDeskLinks.intent(url, chrome)); log.record(target, State.REQUEST, -1, -1, began); hide(); later(); }
        catch (android.content.ActivityNotFoundException missing) {
            log.record(target, State.MISSING, -1, -1, began);
            toast(chrome ? "Chrome을 사용할 수 없어요." : "이 링크를 열도록 연결된 앱이 없어요. Chrome으로 열 수 있어요.");
        } catch (RuntimeException refused) { log.record(target, State.FAILED, -1, -1, began); toast("링크를 열지 못했어요."); }
    }

    private boolean copyChat(String label, String value, Action action, int count) {
        var clipboard = service.getSystemService(ClipboardManager.class);
        if (clipboard == null) { log.add(action, State.FAILED); toast("클립보드를 사용할 수 없어요."); return false; }
        ClipData clip = ClipData.newPlainText(label, value);
        var extras = new android.os.PersistableBundle(); extras.putBoolean(android.content.ClipDescription.EXTRA_IS_SENSITIVE, true);
        clip.getDescription().setExtras(extras);
        try { clipboard.setPrimaryClip(clip); }
        catch (RuntimeException refused) { log.add(action, State.FAILED); toast("클립보드에 복사하지 못했어요."); return false; }
        log.record(action, State.DONE, count, -1, -1); toast(label + " 복사했어요."); return true;
    }
    private void previewChat() { recent(Action.HISTORY); }
    private void recent(Action task) {
        if (content == null || !canShow()) { hide(); return; }
        panelSize(false); clearContent(); action("← 작업대", this::drawMenu);
        startStep(task);
        if (!store.screenView()) { finishStep(State.DISABLED, 0, 0); info("들퍼레 설정에서 ‘화면 보기’를 켜면 열린 방의 메시지를 읽을 수 있어요."); return; }
        int lease = previewLease;
        info("현재 채팅방에서 최근 메시지 20개를 가져오고 있어요…");
        BooleanSupplier active = () -> lease == previewLease && content != null && store.screenView() && canShow();
        var scan = new KakaoChatScreen.Scan();
        var byMessage = new java.util.HashMap<Message,List<KakaoLinkScreen.Card>>();
        KakaoChatScreen.recent(() -> {
            if (task != Action.RECENT_LINKS) return KakaoChatScreen.page(service,scan);
            var snapshot=KakaoLinkScreen.read(service,scan);
            byMessage.putAll(snapshot.cards().stream().collect(java.util.stream.Collectors.groupingBy(KakaoLinkScreen.Card::message)));
            return snapshot.page();
        }, active, result -> {
            if (!active.getAsBoolean()) return;
            int size = result.entries().size();
            if (result.state() != State.DONE) log.screen(scan);
            finishStep(result.state(), size, (int) result.entries().stream().filter(Message::photo).count());
            if (size == 0) {
                if (task==Action.RECENT_LINKS && result.state()==State.NO_ROOM) { showLinks(); return; }
                clearContent(); action("← 작업대", this::drawMenu); info(result.source()); return;
            }
            if (task == Action.HISTORY) { select(result); return; }
            clearContent(); action("← 매크로", this::macros);
            info(result.source() + " " + size + "개");
            if (task == Action.COPY_TEXT) {
                var words = result.entries().stream().filter(m -> !m.photo()).map(Message::text).toList();
                if (words.isEmpty()) { info("복사할 문장이 없어요."); log.add(task, State.EMPTY); }
                else if (copyChat("최근 대화 문장", String.join("\n", words), task, words.size())) { info("문장 " + words.size() + "개를 시간순으로 복사했어요."); }
            } else if (task == Action.RECENT_LINKS) {
                var urls = result.entries().stream().flatMap(m -> m.links().stream()).distinct().toList();
                var cards=result.entries().stream().distinct().flatMap(m -> byMessage.getOrDefault(m,List.of()).stream()).toList();
                int count=urls.size()+cards.size();
                if (count==0) info("가져온 메시지에 읽을 수 있는 링크가 없어요.");
                log.record(Action.LINKS,count==0?State.EMPTY:State.DONE,count,-1,-1);
                linkRows(urls); cardRows(cards,result.origin()); action("복사한 글에서 링크 찾기", () -> pasteLinks(""));
            } else {
                var photos = result.entries().stream().filter(Message::photo).toList();
                if (photos.isEmpty()) { info("가져온 메시지에 읽을 수 있는 사진이 없어요."); log.add(task, State.EMPTY); }
                else select(new KakaoChatScreen.Result(photos, "최근 사진", result.origin(), result.state()));
            }
        });
    }
    private void select(KakaoChatScreen.Result result) {
        boolean[] selected = new boolean[result.entries().size()];
        java.util.Arrays.fill(selected, true);
        showSelection(result, selected);
    }
    private void showSelection(KakaoChatScreen.Result result, boolean[] selected) {
        if (content == null || !canShow()) { hide(); return; }
        invalidatePreview(); panelSize(false); clearContent(); action("← 작업대", this::drawMenu);
        info(result.source() + " " + selected.length + "개");
        List<CheckBox> checks = new ArrayList<>();
        TextView send = ui.chip("선택한 문장 분석", () -> {
            List<String> chosen = checks.stream().filter(CheckBox::isChecked).map(v -> v.getText().toString()).toList();
            if (!chosen.isEmpty()) analyze(chosen);
        });
        Runnable count = () -> {
            long n = checks.stream().filter(CheckBox::isChecked).count();
            send.setEnabled(n > 0); send.setText("문장 " + n + "개를 Groq로 보내 분석");
        };
        int photoNumber = 0;
        for (int i = 0; i < selected.length; i++) {
            final int index = i;
            Message message = result.entries().get(i);
            if (message.photo()) {
                String title = "사진 " + (++photoNumber);
                action(title + " · 이미지 분석", () -> previewPhoto(result, message, title, selected));
            } else {
                CheckBox v = new CheckBox(service); v.setText(message.text()); v.setTextColor(Ui.TEXT); v.setChecked(selected[i]);
                v.setOnCheckedChangeListener((button, checked) -> { selected[index] = checked; count.run(); });
                checks.add(v); ui.add(content, v, 3);
            }
        }
        if (!checks.isEmpty()) { ui.add(footer, send, 0); count.run(); }
    }
    private void previewPhoto(KakaoChatScreen.Result result, Message message, String title, boolean[] selected) {
        startStep(Action.PHOTO);
        int lease = previewLease;
        clearContent(); Runnable back = () -> showSelection(result, selected);
        action("← 최근 메시지", back); info(title + " 미리보기를 준비하고 있어요…");
        BooleanSupplier active = () -> lease == previewLease && canShow() && store.screenView();
        KakaoDeskPhoto.preview(service, result.origin(), message, active, (bitmap, detail, state) -> {
            if (!active.getAsBoolean()) return;
            finishStep(state, bitmap == null ? 0 : 1, -1);
            clearContent(); action("← 최근 메시지", back);
            if (bitmap == null) { info(detail); return; }
            ImageView preview = new ImageView(service); preview.setImageBitmap(bitmap); preview.setAdjustViewBounds(true);
            preview.setMaxHeight(ui.dp(180)); preview.setContentDescription(title + " 미리보기");
            ui.add(content, preview, 6); info("화면에 보인 사진 영역만 전송해요.");
            ui.add(footer, ui.chip("이 사진을 Gemini로 보내 분석", () -> analyzePhoto(bitmap, back)), 0);
        });
    }
    private void analyzePhoto(Bitmap bitmap, Runnable back) {
        if (!canShow() || !store.screenView() || SecurityWatch.paused(service)) { hide(); return; }
        startStep(Action.VISION); int lease = previewLease;
        AtomicReference<Runnable> cancel = new AtomicReference<>(); photoRequest = cancel;
        clearContent(); action("← 최근 메시지", back); info("사진을 분석하고 있어요…");
        Runnable guard = () -> {
            if (lease != previewLease || !store.screenView() || SecurityWatch.paused(service)) throw new IllegalStateException();
        };
        new Thread(() -> {
            String answer; State state;
            try {
                guard.run(); String key = store.secrets.workKey();
                if (key == null || key.isBlank()) { state = State.NO_KEY; answer = "설정에서 Gemini API 키를 연결해 주세요."; }
                else {
                    ByteArrayOutputStream bytes = new ByteArrayOutputStream();
                    if (!bitmap.compress(Bitmap.CompressFormat.JPEG, 85, bytes)) throw new java.io.IOException();
                    answer = GeminiAudioClient.describeChatPhoto(key, bytes.toByteArray(), guard, cancel);
                    state = answer == null || answer.isBlank() ? State.NO_ANSWER : State.DONE;
                }
            } catch (Exception unavailable) { state = State.NETWORK; answer = "사진 분석 요청을 마치지 못했어요. Gemini 연결과 사용량을 확인해 주세요."; }
            analysisResult(lease, answer, state, 1, back, "← 최근 메시지");
        }, "kakao-photo-analysis").start();
    }
    private void analyze(List<String> chosen) {
        if (content == null || !canShow()) { hide(); return; }
        startStep(Action.TEXT); int lease = previewLease;
        clearContent(); action("← 작업대", this::drawMenu); info("결론·일정·답할 일을 정리하고 있어요…");
        new Thread(() -> {
            String answer; State state;
            try {
                if (!store.groq.connected()) { state = State.NO_KEY; answer = "설정에서 Groq API 키를 연결해 주세요."; }
                else {
                    answer = Chores.run(store, KakaoChatPreview.ANALYZE, String.join("\n", chosen), true, false);
                    state = answer == null || answer.isBlank() ? State.NO_ANSWER : State.DONE;
                }
            } catch (Exception unavailable) { state = State.NETWORK; answer = "분석을 마치지 못했어요. Groq 연결이나 사용량을 확인해 주세요."; }
            analysisResult(lease, answer, state, chosen.size(), this::drawMenu, "← 작업대");
        }, "kakao-analysis").start();
    }
    private void analysisResult(int lease, String answer, State state, int count, Runnable back, String label) {
        main.post(() -> {
            if (lease != previewLease || content == null || !canShow()) return;
            finishStep(state, count, -1); photoRequest = null;
            clearContent(); action(label, back);
            ui.add(content, ui.label(answer == null || answer.isBlank() ? "분석 응답이 없어요." : answer, 14, Ui.TEXT), 6);
        });
    }

    private void phoneTools() {
        if (content == null || !canShow()) { hide(); return; }
        panelSize(false); clearContent(); action("← 작업대", this::drawMenu);
        log.add(Action.PHONE, State.OPEN);
        info("카톡 화면 안에서만 실행 · AI 없이 바로 조작");
        action("위로 스크롤", () -> phone("up", Action.UP));
        action("아래로 스크롤", () -> phone("down", Action.DOWN));
        action("카톡에서 뒤로", () -> { collapse(); phone("back", Action.BACK); });
    }
    private void phone(String direction, Action action) {
        long start = log.start(action);
        KakaoDeskTools.phone(service, store, direction, line -> toolResult(action, start, line));
    }
    private void toolResult(Action action, long start, String line) {
        State state = State.FAILED;
        if (line != null) {
            if (line.equals("동작을 실행했어요.") || (action == Action.MACRO && line.endsWith("’ 실행을 마쳤어요."))) state = State.DONE;
            else if (line.contains("폰 조작 허용")) state = State.PHONE_OFF;
            else if (line.contains("다른 폰 작업")) state = State.BUSY;
            else if (line.contains("앞에 있을 때")) state = State.MOVED;
        }
        log.record(action, state, -1, -1, start); toast(line == null ? "실행 결과를 확인하지 못했어요." : line);
    }
    private void macros() {
        if (content == null || !canShow()) { hide(); return; }
        panelSize(false); clearContent(); action("← 작업대", this::drawMenu);
        invalidatePreview();
        action("최근 대화 문장 복사", () -> recent(Action.COPY_TEXT));
        action("최근 링크 모아 열기", () -> recent(Action.RECENT_LINKS));
        action("최근 사진 골라 분석", () -> recent(Action.RECENT_PHOTOS));
        action("내 매크로 만들기", this::createMacro);
        var list = KakaoDeskTools.macros(service);
        log.record(Action.MACROS, State.OPEN, 3 + list.size(), -1, -1);
        if (!list.isEmpty()) info("저장한 매크로");
        for (var m : list) action(KakaoDeskCore.clean(m.name(), 54), () -> confirmMacro(m));
    }
    private void searchForm() {
        if (!canShow()) { hide(); return; }
        invalidatePreview(); panelSize(false); clearContent(); action("← 작업대", this::drawMenu); keyboard(true);
        EditText term = ui.input("대화에서 찾을 단어", 1, 200); term.setSingleLine(true); ui.add(content, term, 5);
        EditText range = ui.input("기간 · 2024 / 2024-05 / 2024-05-18", 1, 10); range.setSingleLine(true); ui.add(content, range, 4);
        if (store.screenView() && calendarRoom != null && calendarRoom.matches(KakaoChatScreen.layout(service))) {
            term.setText(calendarQuery); range.setText(calendarPeriod);
        } else { calendarRoom = null; calendarQuery = ""; calendarPeriod = ""; }
        LinearLayout years=ui.row(); int year=java.time.LocalDate.now().getYear();
        years.addView(ui.chip("올해", () -> range.setText(String.valueOf(year))), new LinearLayout.LayoutParams(0,-2,1));
        years.addView(ui.chip("지난해", () -> range.setText(String.valueOf(year-1))), new LinearLayout.LayoutParams(0,-2,1));
        years.addView(ui.chip("전체", () -> range.setText("")), new LinearLayout.LayoutParams(0,-2,1));
        ui.add(content,years,4);
        Runnable go = () -> submitSearch(term, range, false);
        term.setImeOptions(android.view.inputmethod.EditorInfo.IME_ACTION_SEARCH);
        term.setOnEditorActionListener((v, id, event) -> {
            if (id != android.view.inputmethod.EditorInfo.IME_ACTION_SEARCH) return false;
            go.run(); return true;
        });
        action("기간 검색 · 날짜만 입력하면 이동", go);
        action("카톡 달력으로 날짜 이동", () -> {
            rememberPeriod(term.getText().toString().strip(),range.getText().toString().strip());
            if (!store.phoneControl() || !store.screenView()) {
                toast("카톡 돋보기 → 달력에서 연도·월·날짜를 고르세요."); return;
            }
            collapse(); long start=log.start(Action.CALENDAR);
            KakaoCalendar.open(service, () -> canShow() && store.phoneControl() && store.screenView(), ok -> {
                log.record(Action.CALENDAR, ok ? State.REQUEST : State.FAILED, -1,-1,start);
                toast(ok ? "달력 위의 연도·월을 눌러 이동할 수 있어요." : "카톡 돋보기 → 달력에서 날짜를 골라 주세요.");
            });
        });
        action("현재 위치부터 입력한 기간 찾기", () -> submitSearch(term, range, true));
        action("내보낸 대화 TXT에서 찾기", () -> {
            String query = term.getText().toString().strip();
            try {
                service.startActivity(new android.content.Intent(service, KakaoTextFileActivity.class)
                    .addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK).putExtra("query", query).putExtra("period", range.getText().toString().strip())); hide();
            } catch (RuntimeException refused) { toast("텍스트 파일 검색을 열지 못했어요."); }
        });
        info("긴 대화를 카톡에서 텍스트로 내보냈다면 파일 전체를 한 번에 검색할 수 있어요.");
    }
    private void submitSearch(EditText term, EditText range, boolean fromHere) {
        var query = term.getText().toString().strip();
        KakaoPeriod period;
        try { period = KakaoPeriod.parse(range.getText().toString()); }
        catch (IllegalArgumentException invalid) { range.setError(invalid.getMessage()); return; }
        if (query.isEmpty() && period == null) { term.setError("검색어나 이동할 기간을 입력해 주세요."); return; }
        if (period == null && fromHere) { range.setError("찾을 연도·월·날짜를 입력해 주세요."); return; }
        rememberPeriod(query, range.getText().toString().strip());
        if (period == null) { startSearch(query); return; }
        clearContent(); startStep(Action.DATE_SEARCH); int lease = previewLease;
        if (!store.screenView()) { finishStep(State.DISABLED,0,-1); action("← 검색",this::searchForm); info("열린 방을 검색하려면 화면 보기를 켜 주세요."); return; }
        action("← 검색",this::searchForm);
        var status=ui.label(period.label()+" 위치를 찾고 있어요…",13,Ui.MUTED); ui.add(content,status,5);
        boolean[] stopped = {false}; ui.add(footer,ui.chip("중지",() -> stopped[0]=true),0);
        BooleanSupplier active = () -> previewLease==lease && content!=null && canShow() && store.screenView();
        var room = KakaoChatScreen.layout(service);
        main.postDelayed(() -> {
            if (!active.getAsBoolean()) return;
            if (room != null && !room.room().isBlank() && !room.sameRoom(KakaoChatScreen.layout(service))) {
                finishStep(State.MOVED,0,-1); searchForm(); toast("채팅방이 바뀌었어요."); return;
            }
            var runner = new KakaoDateSearch(() -> KakaoChatScreen.layout(service), () -> KakaoChatScreen.page(service), active, () -> stopped[0], period, query,
                new KakaoDateSearch.Listener() {
                    public void progress(int read, int matches) { status.setText(period.label()+" · 메시지 "+read+"개 확인 · 일치 "+matches+"곳"); }
                    public void done(KakaoChatScreen.Result result, List<KakaoTextSearch.Hit> matches) {
                        finishStep(result.state(),matches.size(),-1);
                        if (query.isEmpty()) {
                            if (result.state() == State.JUMPED) { collapse(); toast(result.source()); }
                            else { clearContent(); action("← 기간 선택", KakaoDesk.this::searchForm); info(result.source()); }
                        } else searchResults(query,result,matches,0);
                    }
                });
            runner.start(fromHere);
        },240);
    }
    private void startSearch(String query) {
        clearContent(); startStep(Action.SEARCH); int lease = previewLease;
        if (!store.screenView()) { finishStep(State.DISABLED, 0, -1); action("← 본문 검색", this::searchForm); info("열린 방을 검색하려면 화면 보기를 켜 주세요."); return; }
        action("← 본문 검색", this::searchForm);
        var status = ui.label("최신 메시지를 찾고 있어요…", 13, Ui.MUTED); ui.add(content, status, 4);
        LinearLayout rows = ui.column(); content.addView(rows);
        boolean[] stopped = {false};
        var stop = ui.chip("중지하고 찾은 결과 보기", () -> stopped[0] = true); ui.add(footer, stop, 0);
        var origin = KakaoChatScreen.page(service);
        int[] shown = {0};
        KakaoChatScreen.Search[] session = new KakaoChatScreen.Search[1];
        var search = new KakaoChatScreen.Search(query, () -> stopped[0], read -> {
            var hits = session[0].matches;
            status.setText("메시지 " + read + "개 확인 · 일치 " + hits.size() + "곳");
            while (shown[0] < Math.min(25, hits.size())) {
                var hit = hits.get(shown[0]++);
                ui.add(rows, ui.label(hit.excerpt(), 14, Ui.TEXT), 6);
            }
        });
        session[0] = search;
        BooleanSupplier active = () -> previewLease == lease && content != null && store.screenView() && canShow();
        // Let the keyboard and accessibility overlay release focus before reading the chat window.
        main.postDelayed(() -> {
            if (!active.getAsBoolean()) return;
            var current = KakaoChatScreen.page(service);
            if (origin != null && !origin.room().isEmpty() && !origin.sameRoom(current)) {
                finishStep(State.MOVED, 0, -1); searchForm(); toast("채팅방이 바뀌었어요. 다시 검색해 주세요."); return;
            }
            var scan = new KakaoChatScreen.Scan();
            KakaoChatScreen.search(() -> KakaoChatScreen.page(service, scan), active, search, result -> {
                if (!active.getAsBoolean()) return;
                if (result.state() != State.DONE) log.screen(scan);
                boolean valid = result.origin() != null;
                List<KakaoTextSearch.Hit> hits = valid ? search.matches : List.of();
                finishStep(result.state(), hits.size(), -1);
                searchResults(query, result, hits, 0);
            });
        }, 240);
    }
    private void searchResults(String query, KakaoChatScreen.Result result, List<KakaoTextSearch.Hit> hits, int offset) {
        clearContent();
        if (hits.isEmpty()) { action("← 새 검색", this::searchForm); info(result.source() + " · 일치 0곳"); return; }
        LinearLayout box = (LinearLayout) panel; scroll.setVisibility(View.GONE);
        var list = new android.widget.ListView(service); resultList = list; list.setFastScrollEnabled(true);
        box.addView(list, box.indexOfChild(footer), new LinearLayout.LayoutParams(-1, 0, 1));
        list.setAdapter(new android.widget.BaseAdapter() {
            public int getCount() { return hits.size(); }
            public KakaoTextSearch.Hit getItem(int i) { return hits.get(i); }
            public long getItemId(int i) { return i; }
            public View getView(int i, View reusable, android.view.ViewGroup parent) {
                TextView row = reusable instanceof TextView t ? t : ui.label("", 14, Ui.TEXT);
                int p = ui.dp(6); row.setPadding(p,p,p,p); row.setText((hits.size()-i) + ". " + getItem(i).excerpt()); return row;
            }
        });
        list.setSelection(offset);
        list.setOnItemClickListener((parent, v, i, id) -> {
            var hit = hits.get(i);
            clearContent(); action("← 검색 결과", () -> searchResults(query, result, hits, i));
            var body = ui.label("", 15, Ui.TEXT); body.setText(hit.highlighted()); body.setTextIsSelectable(true); ui.add(content, body, 6);
            if (hit.message().row() >= 0 && result.origin() != null) action("채팅방에서 이 위치 보기", () -> {
                var page = KakaoChatScreen.page(service);
                if (!result.origin().sameRoom(page) || !page.position(hit.message().row())) { toast("이 화면에서는 메시지 위치로 이동할 수 없어요."); return; }
                int lease = previewLease;
                main.postDelayed(() -> {
                    if (lease != previewLease || !canShow()) return;
                    var moved = KakaoChatScreen.page(service);
                    if (result.origin().sameRoom(moved) && moved.messages().contains(hit.message())) collapse();
                    else toast("카톡에서 해당 메시지의 위치를 확인하지 못했어요.");
                }, 450);
            });
            action("선택한 표현을 Chrome에서 검색", () -> {
                int a = body.getSelectionStart(), b = body.getSelectionEnd();
                String words = a >= 0 && b >= 0 && a != b ? body.getText().subSequence(Math.min(a,b), Math.max(a,b)).toString() : query;
                String url = android.net.Uri.parse("https://www.google.com/search").buildUpon().appendQueryParameter("q", words).build().toString();
                log.add(Action.WEB, State.START); openLink(url, true);
            });
        });
        ui.add(footer, ui.label(result.source() + " · 일치 " + hits.size() + "곳", 12, Ui.MUTED), 2);
        var nav = ui.row();
        nav.addView(ui.chip("새 검색", this::searchForm), new LinearLayout.LayoutParams(0,-2,1));
        nav.addView(ui.chip("가장 최근", () -> list.setSelection(0)), new LinearLayout.LayoutParams(0,-2,1));
        nav.addView(ui.chip("가장 오래된", () -> list.setSelection(hits.size()-1)), new LinearLayout.LayoutParams(0,-2,1));
        footer.addView(nav);
    }
    private void createMacro() {
        if (!canShow()) { hide(); return; }
        clearContent(); action("← 매크로", this::macros); keyboard(true);
        EditText name = ui.input("매크로 이름", 1, Macros.NAME); name.setSingleLine(true); ui.add(content, name, 4);
        List<Macros.Step> steps = new ArrayList<>(); LinearLayout sequence = ui.column();
        TextView save = ui.chip("저장", () -> {
            try {
                KakaoDeskTools.save(service, name.getText().toString(), steps);
                log.record(Action.MACRO_SAVE, State.DONE, steps.size(), -1, -1); macros(); toast("매크로를 저장했어요.");
            } catch (IllegalArgumentException invalid) { log.add(Action.MACRO_SAVE, State.FAILED); toast(invalid.getMessage()); }
        });
        Runnable draw = () -> {
            sequence.removeAllViews(); save.setEnabled(!steps.isEmpty());
            for (int i = 0; i < steps.size(); i++) {
                TextView line = ui.label((i + 1) + ". " + Macros.what(steps.get(i)), 14, Ui.TEXT);
                ui.add(sequence, line, 3);
            }
        };
        for (var pair : List.of(List.of("채팅", "검색", "친구"), List.of("위로", "아래로", "뒤로"))) {
            LinearLayout row = ui.row();
            for (String label : pair) row.addView(ui.chip(label, () -> {
                if (steps.size() == 24) { toast("최대 24단계까지 저장할 수 있어요."); return; }
                steps.add(KakaoDeskTools.step(label)); draw.run();
            }), new LinearLayout.LayoutParams(0, -2, 1));
            ui.add(content, row, 3);
        }
        ui.add(content, sequence, 3);
        LinearLayout row = ui.row();
        row.addView(ui.chip("마지막 단계 취소", () -> { if (!steps.isEmpty()) steps.remove(steps.size() - 1); draw.run(); }), new LinearLayout.LayoutParams(0, -2, 1));
        row.addView(save, new LinearLayout.LayoutParams(0, -2, 1)); footer.addView(row); draw.run();
    }
    private void confirmMacro(dev.jun.gyeot.core.Macros.Macro macro) {
        if (content == null || !canShow()) { hide(); return; }
        clearContent(); action("← 취소", this::macros);
        ui.add(content, ui.label("지금 카톡 화면에서 ‘" + KakaoDeskCore.clean(macro.name(), 70) + "’ 매크로를 실행할까요?", 14, Ui.TEXT), 8);
        for (var step : KakaoDeskTools.controls(macro)) info(Macros.what(step));
        action("카톡에서 실행", () -> {
            if (!canShow()) { hide(); return; }
            long began = log.start(Action.MACRO); hide(); KakaoDeskTools.runMacro(service, store, macro.id(), i -> log.record(Action.STEP, State.START, i, -1, -1), line -> toolResult(Action.MACRO, began, line));
        });
    }

    private void drawList() {
        if (content == null || !canShow()) { hide(); return; }
        panelSize(false); clearContent(); action("← 작업대", this::drawMenu);
        info("알림에 보인 대화만 · 폰 안에서 정리");
        if (!NoticeListener.on(service) || !NoticeListener.allowed(service)) {
            log.add(Action.NOTICES, State.OFF);
            info("알림 비서와 알림 접근을 켜면 여기에 표시돼요.");
            action("알림 비서 설정", () -> {
                service.startActivity(new android.content.Intent(service, NoticeActivity.class).addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK));
                hide();
            });
            return;
        }
        List<Choice> live = NoticeListener.kakaoShowing(service).stream().map(KakaoDesk::choice).filter(c -> c != null).toList();
        var archive = KakaoDeskCore.archive(NoticeListener.list(service), System.currentTimeMillis());
        log.record(Action.NOTICES, live.isEmpty() && archive.isEmpty() ? State.EMPTY : State.OPEN, live.size() + archive.size(), -1, -1);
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
        clearContent();
        log.record(Action.ROOM, State.OPEN, c.lines().size(), -1, -1);
        action("← 방 목록", this::drawList);
        ui.add(content, ui.text(c.title(), 16, 680, Ui.TEXT), 4);
        info(c.live() ? "이 알림에 담긴 메시지 " + c.lines().size() + "개" : "알림 제목 기준 · 같은 이름의 방은 구분하지 못해요");
        for (String line : KakaoDeskCore.highlights(c.lines())) ui.add(content, ui.label(line, 14, Ui.TEXT), 5);
        action("답장 초안", () -> drawDraft(c));
        if (c.live()) {
            action("이 알림으로 AI 분석", () -> select(new KakaoChatScreen.Result(
                KakaoChatPreview.safeLines(c.lines().stream().sorted(Comparator.comparingLong(KakaoDeskCore.Line::at)).map(KakaoDeskCore.Line::text).toList()).stream().map(text -> new Message(-1, text)).toList(), "카톡 알림 한 건에서 찾은 문장")));
            action("카톡에서 이 방 열기", () -> openRoom(c));
        }
    }

    private void openRoom(Choice c) {
        if (!canShow()) { hide(); return; }
        StatusBarNotification live = original(service, c);
        android.app.PendingIntent open = live == null ? null : live.getNotification().contentIntent;
        if (open == null || !KakaoDeskCore.PKG.equals(open.getCreatorPackage())) { log.add(Action.OPEN_ROOM, State.MOVED); toast("알림이 사라졌어요. 카톡에서 방을 선택해 주세요."); return; }
        try { open.send(); log.add(Action.OPEN_ROOM, State.REQUEST); collapse(); }
        catch (android.app.PendingIntent.CanceledException | RuntimeException gone) { log.add(Action.OPEN_ROOM, State.FAILED); toast("채팅방을 열 수 없어요."); }
    }

    private void drawDraft(Choice c) {
        if (content == null || !canShow()) { hide(); return; }
        clearContent();
        action("← 요약", () -> drawRoom(c));
        ui.add(content, ui.text(c.title(), 16, 680, Ui.TEXT), 5);
        log.add(Action.DRAFT, State.OPEN);
        String draft = KakaoDeskCore.draft(c.lines());
        ui.add(content, ui.label(draft, 15, Ui.TEXT), 8);
        action("초안 복사", () -> {
            ClipboardManager clipboard = service.getSystemService(ClipboardManager.class);
            if (clipboard != null) { clipboard.setPrimaryClip(ClipData.newPlainText("카톡 답장 초안", draft)); log.add(Action.COPY_DRAFT, State.DONE); toast("초안을 복사했어요."); }
        });
        if (c.reply()) action("이 문구로 답장 준비", () -> confirm(c, draft));
        else info("복사한 뒤 카톡에 붙여넣어 편집할 수 있어요.");
    }

    private void confirm(Choice c, String draft) {
        if (content == null || !canShow()) { hide(); return; }
        clearContent();
        action("← 취소", () -> drawDraft(c));
        info("보낼 방: " + c.title());
        ui.add(content, ui.label(draft, 15, Ui.TEXT), 8);
        boolean[] used = {false};
        action("이 방에 보내기", () -> {
            if (used[0]) return;
            if (!canShow() || content == null) { hide(); return; }
            used[0] = true;
            // Remove the send control before dispatch so repeated taps cannot send twice.
            clearContent();
            Notification.Action reply = currentReply(service, c);
            if (reply == null) { log.add(Action.REPLY, State.MOVED); info("알림이 바뀌었거나 사라졌어요. 카톡에서 직접 답장해 주세요."); action("방 목록", this::drawList); return; }
            try { NoticeReply.send(service, reply, draft); log.add(Action.REPLY, State.SENT); info("카톡에 답장을 요청했어요. 전송 여부는 채팅방에서 확인해 주세요."); }
            catch (android.app.PendingIntent.CanceledException | RuntimeException gone) { log.add(Action.REPLY, State.FAILED); info("답장 요청을 보내지 못했어요. 카톡에서 직접 답장해 주세요."); }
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
