package dev.jun.gyeot;

import android.content.ClipData;
import android.content.ClipDescription;
import android.content.ClipboardManager;
import android.content.Intent;
import android.os.Build;
import android.inputmethodservice.InputMethodService;
import android.text.InputType;
import android.view.KeyEvent;
import android.view.View;
import android.view.inputmethod.EditorInfo;
import android.view.inputmethod.InputConnection;
import android.view.inputmethod.InputMethodManager;

import dev.jun.gyeot.core.ClipHistory;
import dev.jun.gyeot.core.Hangul;
import dev.jun.gyeot.core.ImeCursor;
import dev.jun.gyeot.core.KeyLayout;
import dev.jun.gyeot.core.TextFix;

/**
 * 들퍼레 자판(입력기). 한글은 두벌식 조합(core/Hangul)으로 조합 중 글자를 밑줄로 보여 주고, 키 고르기는 KeyboardView가 한다.
 * 펼친 폴드처럼 넓은 화면은 자음 왼쪽·모음 오른쪽으로 나눠 양손 엄지로 친다(설정: 설정 → 휴대폰 → 들퍼레 자판).
 * R·Ui·MainActivity를 쓰지 않는다(설정 화면은 클래스 이름으로 연다): 자판만 따로 시험해 볼 수 있게.
 */
public final class JunKeyboard extends InputMethodService implements KeyboardView.Keys {
    private final Hangul hangul = new Hangul();
    /** 자판이 보낸 커서 자리: 늦게 온 커서 알림이 조합을 끊지 않게. */
    private final ImeCursor cursor = new ImeCursor();
    private KeyboardView view;
    private KeyLayout.Sheet sheet = KeyLayout.Sheet.HANGUL, letters = KeyLayout.Sheet.HANGUL;
    private boolean shiftLocked, multiLine;
    private long lastShift;
    private int enterAction = EditorInfo.IME_ACTION_NONE;
    /** 재귀개선용 숫자 기록(쓴 글은 남기지 않는다): 이 입력창에서 누른 키, 지운 수, 조합이 끊긴 수. 비밀번호 칸은 세지 않는다. */
    private int typedKeys, deletes, breaks;
    private boolean secret;
    /** 입력창이 마지막으로 알려 준 고른 자리(모르면 -1). */
    private int selStart = -1, selEnd = -1;
    private String app = "";

    /** 복사한 글(글만). 설정의 '클립보드 남기는 시간'만큼 백업에 안 들어가는 폴더의 파일에도(저장 안 함이면 메모리에만). */
    static final ClipHistory CLIPS = new ClipHistory();
    /** 클립 파일 읽고 쓰기는 이 한 줄에서만(메인 스레드 밖). */
    private static final java.util.concurrent.ExecutorService CLIP_DISK = java.util.concurrent.Executors.newSingleThreadExecutor(r -> { Thread t = new Thread(r, "keyboard-clips"); t.setDaemon(true); return t; });
    private static volatile boolean clipsLoaded;
    private final android.os.Handler main = new android.os.Handler(android.os.Looper.getMainLooper());
    private final Runnable saveClips = this::saveClips;
    static java.io.File clipFile(android.content.Context c) { return new java.io.File(c.getNoBackupFilesDir(), "keyboard-clips.txt"); }
    private ClipboardManager clipboard;
    private final ClipboardManager.OnPrimaryClipChangedListener copied = () -> { try { takeClip(); } catch (RuntimeException e) { KeyboardView.survived(this, "클립보드", e); } };

    @Override public void onCreate() {
        super.onCreate();
        clipboard = getSystemService(ClipboardManager.class);
        if (clipboard != null) clipboard.addPrimaryClipChangedListener(copied);
        loadClips();
    }

    @Override public void onDestroy() {
        cancelPendingFix();
        if (clipboard != null) clipboard.removePrimaryClipChangedListener(copied);
        main.removeCallbacks(saveClips); if (clipsLoaded) saveClips();
        super.onDestroy();
    }

    /** 지금 클립보드의 글을 기록에 더한다(안드로이드 13의 민감한 클립은 빼고). */
    private void takeClip() {
        try {
            clipWhy = null;
            if (clipboard == null) { clipWhy = "이 폰은 클립보드를 주지 않아요"; return; }
            if (!clipboard.hasPrimaryClip()) return;
            ClipData clip = clipboard.getPrimaryClip();
            if (clip == null || clip.getItemCount() == 0) return;
            ClipDescription about = clip.getDescription();
            boolean sensitive = about != null && about.getExtras() != null && about.getExtras().getBoolean(
                Build.VERSION.SDK_INT >= 33 ? ClipDescription.EXTRA_IS_SENSITIVE : "android.content.extra.IS_SENSITIVE");
            // 글만 읽는다: coerceToText는 사진·파일(URI)이면 그 내용을 이 자리(메인 스레드)에서 통째로 열어 읽어서, 폰 어디서든
            // 사진을 복사하면 자판 프로세스가 멈췄다(폰 조작·가장자리 막대가 같은 프로세스라 함께 끊김: 준, 2026-12-11 "앱이 불안정해졌어").
            ClipData.Item item = clip.getItemAt(0);
            CharSequence text = item.getText();
            if (text == null && item.getHtmlText() != null) text = android.text.Html.fromHtml(item.getHtmlText(), android.text.Html.FROM_HTML_MODE_COMPACT).toString();
            if (CLIPS.add(text == null ? null : text.toString(), sensitive)) { clipsMoved(); if (view != null && !reading) view.clipsChanged(); }
        } catch (RuntimeException notAllowed) {
            // 앞에 있지 않을 때 읽기가 막힌 폰: 까닭은 판에 보이고 폰 기록에 한 번(글은 남기지 않음).
            clipWhy = "폰이 자판의 클립보드 읽기를 막았어요";
            if (!clipBlockedLogged) { clipBlockedLogged = true; log("클립보드 읽기 막힘 · " + notAllowed.getClass().getSimpleName()); }
        }
    }
    private String clipWhy;
    private boolean clipBlockedLogged;

    @Override public String clipWhy() { return clipWhy; }

    @Override public void pasteSystem() {
        cancelPendingFix();
        InputConnection ic = getCurrentInputConnection();
        if (ic == null) return;
        finishComposing();
        cursor.forget();
        ic.performContextMenuAction(android.R.id.paste);
    }

    /** 판이 읽는 목록: 판을 다시 그리라고 알리지 않는다(알림이 다시 이것을 불러 끝없이 돌았다: 준, 2026-12-11 "클립보드 버튼 누를때마다 다운"). */
    @Override public java.util.List<String> clips() { reading = true; try { takeClip(); } finally { reading = false; } return CLIPS.all(); }
    private boolean reading;

    @Override public void paste(String text) {
        cancelPendingFix();
        InputConnection ic = getCurrentInputConnection();
        if (ic == null || text == null) return;
        finishComposing();
        commit(ic, text);
    }

    @Override public void forgetClip(String text) { if (text == null) CLIPS.clear(); else CLIPS.remove(text); clipsMoved(); }
    @Override public boolean clipPinned(String text) { return CLIPS.pinned(text); }
    @Override public void pinClip(String text, boolean on) { if (CLIPS.pin(text, on)) clipsMoved(); }

    /**
     * 남긴 글을 파일에서 한 번 읽는다(메인 스레드 밖, 프로세스마다 한 번): 앱이 닫히거나 업데이트돼도 클립이 남게(준: "기존 삼성키보드에서
     * 쓰던걸 가져와" → "그러면 자체적으로 구현해"). 다 읽은 뒤 지금 클립보드의 글을 더한다.
     */
    private void loadClips() {
        CLIPS.keepMs = KeyboardSettings.clipKeep(this);
        if (clipsLoaded) { takeClip(); return; }
        android.content.Context app = getApplicationContext();
        CLIP_DISK.execute(() -> {
            try {
                java.io.File file = clipFile(app);
                if (CLIPS.keepMs > 0 && file.isFile() && file.length() < 4_000_000)
                    CLIPS.load(new String(java.nio.file.Files.readAllBytes(file.toPath()), java.nio.charset.StandardCharsets.UTF_8), System.currentTimeMillis());
                else if (CLIPS.keepMs <= 0) file.delete();
            } catch (java.io.IOException | RuntimeException unreadable) { /* 처음부터 */ }
            clipsLoaded = true;
            main.post(() -> { try { takeClip(); if (view != null) view.clipsChanged(); } catch (RuntimeException e) { KeyboardView.survived(this, "클립보드", e); } });
        });
    }
    /** 클립이 바뀜: 1초 뒤 한 번 파일에(여러 번 바뀌어도 한 번). */
    private void clipsMoved() { main.removeCallbacks(saveClips); main.postDelayed(saveClips, 1000); }
    private void saveClips() {
        if (!clipsLoaded) { clipsMoved(); return; }
        long keep = CLIPS.keepMs;
        String text = keep > 0 ? CLIPS.save() : null;
        android.content.Context app = getApplicationContext();
        CLIP_DISK.execute(() -> {
            java.io.File file = clipFile(app);
            try {
                if (text == null) { file.delete(); return; }
                java.io.File tmp = new java.io.File(file.getPath() + ".tmp");
                java.nio.file.Files.write(tmp.toPath(), text.getBytes(java.nio.charset.StandardCharsets.UTF_8));
                if (!tmp.renameTo(file)) { file.delete(); tmp.renameTo(file); }
            } catch (java.io.IOException | RuntimeException failed) { /* 다음 저장에 */ }
        });
    }

    @Override public View onCreateInputView() {
        view = new KeyboardView(this, this);
        refresh();
        return view;
    }

    @Override public void onStartInput(EditorInfo info, boolean restarting) {
        // 같은 앱에서 다른 입력칸으로 바뀌거나 입력 연결이 다시 만들어져도 옛 교정은 적용하지 않는다.
        cancelPendingFix();
        if (!restarting) undoFrom = null;
        super.onStartInput(info, restarting);
    }

    @Override public void onStartInputView(EditorInfo info, boolean restarting) {
        super.onStartInputView(info, restarting);
        cancelPendingFix();
        CLIPS.keepMs = KeyboardSettings.clipKeep(this);
        hangul.reset();
        typedKeys = deletes = breaks = 0;
        app = info.packageName == null ? "" : info.packageName;
        cursor.start(info.initialSelStart, info.initialSelEnd);
        selStart = Math.min(info.initialSelStart, info.initialSelEnd); selEnd = Math.max(info.initialSelStart, info.initialSelEnd);
        shiftLocked = false;
        int cls = info.inputType & InputType.TYPE_MASK_CLASS, variation = info.inputType & InputType.TYPE_MASK_VARIATION;
        multiLine = (info.inputType & InputType.TYPE_TEXT_FLAG_MULTI_LINE) != 0;
        enterAction = (info.imeOptions & EditorInfo.IME_FLAG_NO_ENTER_ACTION) != 0 ? EditorInfo.IME_ACTION_NONE : info.imeOptions & EditorInfo.IME_MASK_ACTION;
        boolean latin = cls == InputType.TYPE_CLASS_TEXT && (variation == InputType.TYPE_TEXT_VARIATION_PASSWORD || variation == InputType.TYPE_TEXT_VARIATION_VISIBLE_PASSWORD
                || variation == InputType.TYPE_TEXT_VARIATION_WEB_PASSWORD || variation == InputType.TYPE_TEXT_VARIATION_EMAIL_ADDRESS
                || variation == InputType.TYPE_TEXT_VARIATION_WEB_EMAIL_ADDRESS || variation == InputType.TYPE_TEXT_VARIATION_URI);
        secret = (cls == InputType.TYPE_CLASS_TEXT && (variation == InputType.TYPE_TEXT_VARIATION_PASSWORD || variation == InputType.TYPE_TEXT_VARIATION_VISIBLE_PASSWORD
                || variation == InputType.TYPE_TEXT_VARIATION_WEB_PASSWORD)) || (cls == InputType.TYPE_CLASS_NUMBER && (info.inputType & InputType.TYPE_NUMBER_VARIATION_PASSWORD) != 0);
        if (cls == InputType.TYPE_CLASS_NUMBER || cls == InputType.TYPE_CLASS_PHONE || cls == InputType.TYPE_CLASS_DATETIME) sheet = KeyLayout.Sheet.SYMBOLS;
        else if (latin) { letters = KeyLayout.Sheet.ENGLISH; sheet = letters; }
        else sheet = letters == KeyLayout.Sheet.ENGLISH || letters == KeyLayout.Sheet.ENGLISH_SHIFT ? KeyLayout.Sheet.ENGLISH : KeyLayout.Sheet.HANGUL;
        if (sheet != KeyLayout.Sheet.SYMBOLS) letters = sheet;
        if (view != null) { view.reloadSettings(); view.closePanel(); }
        if (!restarting) { fixCancel(); undoFrom = null; }
        if (KeyboardSettings.tracing()) KeyboardSettings.TRACE.add(System.currentTimeMillis(), secret ? "── 비밀번호 칸 · 기록 안 함" : "── 새 입력창 · " + app + " · " + sheet);
        refresh();
    }

    @Override public void onUpdateSelection(int oldStart, int oldEnd, int newStart, int newEnd, int candStart, int candEnd) {
        super.onUpdateSelection(oldStart, oldEnd, newStart, newEnd, candStart, candEnd);
        try { selectionMoved(newStart, newEnd, candStart, candEnd); } catch (RuntimeException e) { KeyboardView.survived(this, "커서", e); }
    }

    private void selectionMoved(int newStart, int newEnd, int candStart, int candEnd) {
        if (newStart < 0 || newEnd < 0) return;
        // 교정 답을 기다리는 동안 커서를 옮겼다면 옛 글로 돌아가지 않는다.
        // 조합만 끝나고 선택 위치가 같은 알림은 교정을 취소하지 않는다.
        if (pendingFix != null && (newStart != pendingFix.anchor || newEnd != pendingFix.focus))
            cancelPendingFix();
        selStart = Math.min(newStart, newEnd); selEnd = Math.max(newStart, newEnd);
        // 손가락으로 커서를 옮기면 조합을 끝낸다. 자판이 보낸 자리의 늦은 알림은 아니다(한국어 → 한ㄱㅜㄱ어가 되던 것).
        if (cursor.moved(hangul.isComposing(), newStart, newEnd, candStart, candEnd)) {
            breaks++;
            if (traceable() && KeyboardSettings.tracing()) KeyboardSettings.TRACE.add(System.currentTimeMillis(), "✂ 조합이 끊김 · 커서 " + newStart + " · 조합 자리 " + candStart + "~" + candEnd);
            if (breaks <= 3 && !secret) log("조합이 끊김 · 커서 " + newStart + (newEnd != newStart ? "~" + newEnd : "") + " · 조합 자리 " + candStart + "~" + candEnd);
            hangul.reset();
            InputConnection ic = getCurrentInputConnection();
            if (ic != null) ic.finishComposingText();
        }
    }

    @Override public void onFinishInputView(boolean finishing) {
        cancelPendingFix();
        finishComposing();
        if (!secret && typedKeys >= 10) log("키 " + typedKeys + " · 지움 " + deletes + " (" + Math.round(100.0 * deletes / typedKeys) + "%) · 조합 끊김 " + breaks);
        typedKeys = deletes = breaks = 0;
        if (view != null) view.saveHabit();
        super.onFinishInputView(finishing);
    }

    @Override public void onFinishInput() {
        cancelPendingFix();
        undoFrom = null;
        hangul.reset();
        cursor.forget();
        selStart = selEnd = -1;
        super.onFinishInput();
    }

    // ── 키 ──────────────────────────────────────────────────────────────

    @Override public Hangul.Expect expects() {
        return hangul.isComposing() && hangulSheet() ? hangul.expects() : Hangul.Expect.EITHER;
    }

    private boolean hangulSheet() { return sheet == KeyLayout.Sheet.HANGUL || sheet == KeyLayout.Sheet.HANGUL_SHIFT; }

    @Override public void key(KeyLayout.Key key) {
        InputConnection ic = getCurrentInputConnection();
        switch (key.code) {
            case KeyLayout.SHIFT -> shift();
            case KeyLayout.LANG -> {
                finishComposing();
                boolean korean = letters == KeyLayout.Sheet.HANGUL || letters == KeyLayout.Sheet.HANGUL_SHIFT;
                letters = korean ? KeyLayout.Sheet.ENGLISH : KeyLayout.Sheet.HANGUL;
                sheet = letters; shiftLocked = false;
            }
            case KeyLayout.SYM -> { finishComposing(); sheet = KeyLayout.Sheet.SYMBOLS; }
            case KeyLayout.BACK -> sheet = letters == KeyLayout.Sheet.ENGLISH_SHIFT ? KeyLayout.Sheet.ENGLISH : letters == KeyLayout.Sheet.HANGUL_SHIFT ? KeyLayout.Sheet.HANGUL : letters;
            case KeyLayout.PAGE -> sheet = sheet == KeyLayout.Sheet.SYMBOLS ? KeyLayout.Sheet.SYMBOLS_2 : KeyLayout.Sheet.SYMBOLS;
            case KeyLayout.SPACE -> { cancelPendingFix(); finishComposing(); commit(ic, " "); }
            case KeyLayout.ENTER -> { cancelPendingFix(); finishComposing(); enter(ic); }
            default -> {
                if (ic == null) return;
                cancelPendingFix();
                typedKeys++;
                if (Hangul.isJamo(key.code.charAt(0))) {
                    boolean was = hangul.isComposing();
                    hangul.type(key.code.charAt(0));
                    String done = hangul.takeCommitted(), now = hangul.composing();
                    cursor.typed(was, done, now);
                    ic.beginBatchEdit();
                    if (!done.isEmpty()) ic.commitText(done, 1);
                    ic.setComposingText(now, 1);
                    ic.endBatchEdit();
                    if (traceable() && KeyboardSettings.tracing()) KeyboardSettings.TRACE.add(System.currentTimeMillis(), dev.jun.gyeot.core.KeyTrace.output(done, now));
                } else { finishComposing(); commit(ic, key.code); }
                unshift();
            }
        }
        refresh();
    }

    @Override public boolean traceable() { return !secret; }

    @Override public void delete() {
        cancelPendingFix();
        InputConnection ic = getCurrentInputConnection();
        if (ic == null) return;
        deletes++;
        if (traceable() && KeyboardSettings.tracing()) KeyboardSettings.TRACE.add(System.currentTimeMillis(), "⌫ 지우기" + (hangul.isComposing() ? " (조합 '" + hangul.composing() + "'에서)" : ""));
        if (hangul.backspace()) {
            String text = hangul.composing();
            cursor.composingNow(text);
            if (text.isEmpty()) { ic.commitText("", 1); cursor.finished(); } else ic.setComposingText(text, 1);
        } else {
            // 고른 글이 있는지는 onUpdateSelection이 알려 준 자리로 본다: ic.getSelectedText는 입력창 앱에 묻고 답을 기다려(최대 몇 초)
            // 폰 조작(접근성)과 같이 쓰는 메인 스레드를 길게 누를 때마다 막았다. 지우기 키는 고른 글도 지운다.
            if (selEnd > selStart && selStart >= 0) { cursor.forget(); ic.commitText("", 1); }
            else { cursor.deletedOne(); sendDownUpKeyEvents(KeyEvent.KEYCODE_DEL); }
        }
    }

    /** 폰 기록에 한 줄: 숫자와 앱 이름만(쓴 글은 없음). 설정 → 폰 조작의 최근 기록에서 본다. */
    private void log(String line) {
        try { ((GyeotApp) getApplicationContext()).store().phoneLog("들퍼레 자판 · " + line + (app.isEmpty() ? "" : " · " + app)); }
        catch (RuntimeException noStore) { /* tests */ }
    }

    // ── AI 문장 교정(✦) ─────────────────────────────────────────────
    /** 고칠 글과 그 자리(입력창 전체 글에서), 고친 글. 다른 입력창으로 가거나 다시 누르면 앞의 것은 버린다. */
    // 교정 요청마다 취소 통로를 따로 둔다. 옛 요청이 뒤늦게 취소 함수를 등록해도 새 요청과 섞이지 않는다.
    private static final class PendingFix {
        final int anchor, focus;
        final java.util.concurrent.atomic.AtomicReference<Runnable> cancel = new java.util.concurrent.atomic.AtomicReference<>();
        PendingFix(int anchor, int focus) { this.anchor = anchor; this.focus = focus; }
    }
    private PendingFix pendingFix;

    /** 교정 버튼을 눌렀을 때와 결과를 적용할 때만 읽는다. 평소 키 입력에서는 입력창에 동기 조회하지 않는다. */
    private record FixField(String text, int offset, int anchor, int focus) {}
    private static FixField readFixField(InputConnection ic) {
        android.view.inputmethod.ExtractedText et = null;
        try { et = ic.getExtractedText(new android.view.inputmethod.ExtractedTextRequest(), 0); }
        catch (RuntimeException ignored) { }
        try {
            CharSequence raw;
            int offset, a, b;
            if (et != null && et.text != null) {
                raw = et.text; offset = et.startOffset; a = et.selectionStart; b = et.selectionEnd;
            } else {
                // 선택한 글까지 포함하는 한 번의 일관된 조회. 위치가 불명확하면 추측해서 바꾸지 않는다.
                android.view.inputmethod.SurroundingText around = ic.getSurroundingText(TextFix.MOST + 1, TextFix.MOST + 1, 0);
                if (around == null) return null;
                raw = around.getText(); offset = around.getOffset();
                a = around.getSelectionStart(); b = around.getSelectionEnd();
            }
            if (raw == null || offset < 0 || a < 0 || b < 0 || a > raw.length() || b > raw.length()
                    || offset > Integer.MAX_VALUE - raw.length()) return null;
            return new FixField(raw.toString(), offset, offset + a, offset + b);
        } catch (RuntimeException unreadable) { return null; }
    }

    @Override public boolean aiChat() { return TextFix.aiApp(app); }
    @Override public String fixKind() { return KeyboardSettings.fixKind(this); }
    @Override public int fixLevel() { return KeyboardSettings.fixLevel(this); }

    @Override public void fixStart(String kind, int level) {
        if (view == null) return;
        KeyboardSettings.setFix(this, kind, level);
        fixCancel(); undoFrom = null;
        if (secret) { view.fixShow(KeyboardView.FIX_ERROR, "비밀번호 칸은 읽지 않아요", null); return; }
        InputConnection ic = getCurrentInputConnection();
        if (ic == null) { view.fixShow(KeyboardView.FIX_ERROR, "입력창을 찾지 못했어요", null); return; }
        finishComposing();
        FixField original = readFixField(ic);
        if (original == null) { view.fixShow(KeyboardView.FIX_ERROR, "입력 위치를 확인하지 못해 교정하지 않았어요", null); return; }
        boolean selected = original.anchor() != original.focus();
        int start = selected ? Math.min(original.anchor(), original.focus()) : original.offset();
        int end = selected ? Math.max(original.anchor(), original.focus()) : original.offset() + original.text().length();
        if (end - start > TextFix.MOST) { view.fixShow(KeyboardView.FIX_ERROR, TextFix.MOST + "자까지 고쳐요 · 부분을 골라 주세요", null); return; }
        String text = original.text().substring(start - original.offset(), end - original.offset());
        if (text.isBlank()) { view.fixShow(KeyboardView.FIX_ERROR, "고칠 글이 없어요", null); return; }
        AppStore store;
        try { store = ((GyeotApp) getApplicationContext()).store(); } catch (RuntimeException e) { view.fixShow(KeyboardView.FIX_ERROR, "AI 연결을 읽지 못했어요", null); return; }
        if (KeyboardFix.modelName(store) == null) { view.fixShow(KeyboardView.FIX_ERROR, "설정 → 들퍼레 자판에서 교정 AI를 골라 주세요", null); return; }
        view.fixShow(KeyboardView.FIX_BUSY, null, null);
        PendingFix ticket = new PendingFix(original.anchor(), original.focus());
        pendingFix = ticket;
        KeyboardFix.ask(store, text, kind, level, ticket.cancel,
            fixed -> {
                if (pendingFix != ticket) return;
                pendingFix = null;
                if (view == null) return;
                if (secret || getCurrentInputConnection() != ic) { view.fixShow(0, null, null); return; }
                if (!TextFix.changed(text, fixed)) { view.fixShow(KeyboardView.FIX_SAME, null, null); return; }
                String why = replace(start, end, text, fixed, original);
                if (why != null) { view.fixShow(KeyboardView.FIX_ERROR, why, null); return; }
                undoFrom = fixed; undoTo = text; undoStart = start; undoEnd = start + fixed.length();
                view.fixShow(KeyboardView.FIX_DONE, null, null);
            },
            why -> {
                if (pendingFix != ticket) return;
                pendingFix = null;
                if (view != null) view.fixShow(KeyboardView.FIX_ERROR, why, null);
            });
    }

    /** 입력창의 [start, end)가 아직 was이면 to로 바꾼다. 못 하면 까닭. */
    private String replace(int start, int end, String was, String to, FixField expected) {
        InputConnection ic = getCurrentInputConnection();
        if (ic == null || secret) return "입력창이 바뀌었어요";
        FixField live = readFixField(ic);
        if (live == null || ic != getCurrentInputConnection()) return "현재 입력 위치를 확인하지 못해 바꾸지 않았어요";
        // 기존 앞부분이 그대로더라도 뒤에 글을 더 썼거나 커서만 움직였다면 자동 교정을 적용하지 않는다.
        if (expected != null && !expected.equals(live)) return "그사이 글이나 커서가 바뀌어 고치지 않았어요";
        int a = start - live.offset(), b = end - live.offset();
        if (a < 0 || b < a || b > live.text().length() || !live.text().substring(a, b).equals(was))
            return "그사이 글이 바뀌어 고치지 않았어요";
        finishComposing();
        cursor.forget();
        boolean began = false;
        try {
            began = ic.beginBatchEdit();
            if (!ic.setSelection(start, end)) return "교정할 위치를 선택하지 못해 바꾸지 않았어요";
            if (!ic.commitText(to, 1)) return "입력창이 교정 결과를 받지 않았어요";
        } catch (RuntimeException unavailable) { return "입력창 연결이 끊겨 교정 결과를 확인하지 못했어요"; }
        finally { if (began) try { ic.endBatchEdit(); } catch (RuntimeException ignored) { } }
        return null;
    }

    private String undoFrom, undoTo; private int undoStart = -1, undoEnd = -1;
    @Override public void fixUndo() {
        if (view == null) return;
        if (undoFrom == null) { view.fixShow(0, null, null); return; }
        String why = replace(undoStart, undoEnd, undoFrom, undoTo, null);
        undoFrom = null;
        view.fixShow(why == null ? 0 : KeyboardView.FIX_ERROR, why, null);
    }


    private void cancelPendingFix() { if (pendingFix != null) fixCancel(); }
    @Override public void fixCancel() {
        PendingFix previous = pendingFix;
        pendingFix = null; // 네트워크 취소가 늦어도 이전 결과는 먼저 무효화한다.
        if (view != null) view.fixShow(0, null, null);
        if (previous != null) {
            Runnable stop = previous.cancel.getAndSet(null);
            if (stop != null) try { stop.run(); } catch (RuntimeException ignored) { }
        }
    }

    private void commit(InputConnection ic, String text) { if (ic != null) { cursor.committed(text); ic.commitText(text, 1); } }

    private void finishComposing() {
        if (!hangul.isComposing()) return;
        hangul.finish();
        hangul.takeCommitted();
        cursor.finished();
        InputConnection ic = getCurrentInputConnection();
        if (ic != null) ic.finishComposingText();
    }

    private void enter(InputConnection ic) {
        if (ic == null) return;
        cursor.forget();
        if (enterAction != EditorInfo.IME_ACTION_NONE && enterAction != EditorInfo.IME_ACTION_UNSPECIFIED && !multiLine) ic.performEditorAction(enterAction);
        else sendDownUpKeyEvents(KeyEvent.KEYCODE_ENTER);
    }

    /** 한 번 누르면 다음 글자 하나, 빨리 두 번 누르면 계속(⇪). */
    private void shift() {
        long now = System.currentTimeMillis();
        boolean upper = sheet == KeyLayout.Sheet.HANGUL_SHIFT || sheet == KeyLayout.Sheet.ENGLISH_SHIFT;
        if (upper && !shiftLocked && now - lastShift < 350) shiftLocked = true;
        else if (upper) { shiftLocked = false; sheet = sheet == KeyLayout.Sheet.HANGUL_SHIFT ? KeyLayout.Sheet.HANGUL : KeyLayout.Sheet.ENGLISH; }
        else if (sheet == KeyLayout.Sheet.HANGUL) sheet = KeyLayout.Sheet.HANGUL_SHIFT;
        else if (sheet == KeyLayout.Sheet.ENGLISH) sheet = KeyLayout.Sheet.ENGLISH_SHIFT;
        lastShift = now;
        if (sheet != KeyLayout.Sheet.SYMBOLS && sheet != KeyLayout.Sheet.SYMBOLS_2) letters = sheet;
    }

    private void unshift() {
        if (shiftLocked) return;
        if (sheet == KeyLayout.Sheet.HANGUL_SHIFT) sheet = KeyLayout.Sheet.HANGUL;
        else if (sheet == KeyLayout.Sheet.ENGLISH_SHIFT) sheet = KeyLayout.Sheet.ENGLISH;
        else return;
        letters = sheet;
    }

    private void refresh() {
        if (view == null) return;
        String enter = switch (multiLine ? EditorInfo.IME_ACTION_NONE : enterAction) {
            case EditorInfo.IME_ACTION_SEARCH -> "검색";
            case EditorInfo.IME_ACTION_SEND -> "보내기";
            case EditorInfo.IME_ACTION_GO -> "이동";
            case EditorInfo.IME_ACTION_NEXT -> "다음";
            case EditorInfo.IME_ACTION_DONE -> "완료";
            default -> "⏎";
        };
        String back = letters == KeyLayout.Sheet.ENGLISH || letters == KeyLayout.Sheet.ENGLISH_SHIFT ? "abc" : "가";
        String space = hangulSheet() ? "한국어" : sheet == KeyLayout.Sheet.ENGLISH || sheet == KeyLayout.Sheet.ENGLISH_SHIFT ? "English" : "";
        view.show(sheet, shiftLocked, enter, back, space);
    }

    // ── 위 줄 ───────────────────────────────────────────────────────────

    @Override public void toolbar(String action) {
        switch (action) {
            case "mode" -> {
                KeyboardSettings.setMode(this, (KeyboardSettings.modeIndex(this) + 1) % KeyboardSettings.MODE_IDS.length);
                view.reloadSettings();
            }
            case "settings" -> {
                finishComposing();
                // MainActivity.SETTINGS_PAGE("gyeot.settings_page")로 설정의 들퍼레 자판 쪽을 연다.
                Intent open = new Intent().setClassName(this, "dev.jun.gyeot.MainActivity")
                        .putExtra("gyeot.settings_page", KeyboardSettings.PAGE).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TOP);
                try { startActivity(open); } catch (RuntimeException ignored) { }
                requestHideSelf(0);
            }
            case "hide" -> { finishComposing(); requestHideSelf(0); }
            default -> { }
        }
    }

    @Override public void pickKeyboard() {
        InputMethodManager imm = getSystemService(InputMethodManager.class);
        if (imm != null) imm.showInputMethodPicker();
    }
}
