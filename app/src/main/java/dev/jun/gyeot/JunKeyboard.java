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

    @Override public void onStartInputView(EditorInfo info, boolean restarting) {
        super.onStartInputView(info, restarting);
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
        if (KeyboardSettings.tracing()) KeyboardSettings.TRACE.add(System.currentTimeMillis(), secret ? "── 비밀번호 칸 · 기록 안 함" : "── 새 입력창 · " + app + " · " + sheet);
        refresh();
    }

    @Override public void onUpdateSelection(int oldStart, int oldEnd, int newStart, int newEnd, int candStart, int candEnd) {
        super.onUpdateSelection(oldStart, oldEnd, newStart, newEnd, candStart, candEnd);
        try { selectionMoved(newStart, newEnd, candStart, candEnd); } catch (RuntimeException e) { KeyboardView.survived(this, "커서", e); }
    }

    private void selectionMoved(int newStart, int newEnd, int candStart, int candEnd) {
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
        finishComposing();
        if (!secret && typedKeys >= 10) log("키 " + typedKeys + " · 지움 " + deletes + " (" + Math.round(100.0 * deletes / typedKeys) + "%) · 조합 끊김 " + breaks);
        typedKeys = deletes = breaks = 0;
        if (view != null) view.saveHabit();
        super.onFinishInputView(finishing);
    }

    @Override public void onFinishInput() { hangul.reset(); super.onFinishInput(); }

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
            case KeyLayout.SPACE -> { finishComposing(); commit(ic, " "); }
            case KeyLayout.ENTER -> { finishComposing(); enter(ic); }
            default -> {
                if (ic == null) return;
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
