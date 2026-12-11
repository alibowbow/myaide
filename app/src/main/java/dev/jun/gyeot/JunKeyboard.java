package dev.jun.gyeot;

import android.content.Intent;
import android.inputmethodservice.InputMethodService;
import android.text.InputType;
import android.view.KeyEvent;
import android.view.View;
import android.view.inputmethod.EditorInfo;
import android.view.inputmethod.InputConnection;
import android.view.inputmethod.InputMethodManager;

import dev.jun.gyeot.core.Hangul;
import dev.jun.gyeot.core.KeyLayout;

/**
 * 들퍼레 자판(입력기). 한글은 두벌식 조합(core/Hangul)으로 조합 중 글자를 밑줄로 보여 주고, 키 고르기는 KeyboardView가 한다.
 * 펼친 폴드처럼 넓은 화면은 자음 왼쪽·모음 오른쪽으로 나눠 양손 엄지로 친다(설정: 설정 → 휴대폰 → 들퍼레 자판).
 * R·Ui·MainActivity를 쓰지 않는다(설정 화면은 클래스 이름으로 연다): 자판만 따로 시험해 볼 수 있게.
 */
public final class JunKeyboard extends InputMethodService implements KeyboardView.Keys {
    private final Hangul hangul = new Hangul();
    private KeyboardView view;
    private KeyLayout.Sheet sheet = KeyLayout.Sheet.HANGUL, letters = KeyLayout.Sheet.HANGUL;
    private boolean shiftLocked, multiLine;
    private long lastShift;
    private int enterAction = EditorInfo.IME_ACTION_NONE;

    @Override public View onCreateInputView() {
        view = new KeyboardView(this, this);
        refresh();
        return view;
    }

    @Override public void onStartInputView(EditorInfo info, boolean restarting) {
        super.onStartInputView(info, restarting);
        hangul.reset();
        shiftLocked = false;
        int cls = info.inputType & InputType.TYPE_MASK_CLASS, variation = info.inputType & InputType.TYPE_MASK_VARIATION;
        multiLine = (info.inputType & InputType.TYPE_TEXT_FLAG_MULTI_LINE) != 0;
        enterAction = (info.imeOptions & EditorInfo.IME_FLAG_NO_ENTER_ACTION) != 0 ? EditorInfo.IME_ACTION_NONE : info.imeOptions & EditorInfo.IME_MASK_ACTION;
        boolean latin = cls == InputType.TYPE_CLASS_TEXT && (variation == InputType.TYPE_TEXT_VARIATION_PASSWORD || variation == InputType.TYPE_TEXT_VARIATION_VISIBLE_PASSWORD
                || variation == InputType.TYPE_TEXT_VARIATION_WEB_PASSWORD || variation == InputType.TYPE_TEXT_VARIATION_EMAIL_ADDRESS
                || variation == InputType.TYPE_TEXT_VARIATION_WEB_EMAIL_ADDRESS || variation == InputType.TYPE_TEXT_VARIATION_URI);
        if (cls == InputType.TYPE_CLASS_NUMBER || cls == InputType.TYPE_CLASS_PHONE || cls == InputType.TYPE_CLASS_DATETIME) sheet = KeyLayout.Sheet.SYMBOLS;
        else if (latin) { letters = KeyLayout.Sheet.ENGLISH; sheet = letters; }
        else sheet = letters == KeyLayout.Sheet.ENGLISH || letters == KeyLayout.Sheet.ENGLISH_SHIFT ? KeyLayout.Sheet.ENGLISH : KeyLayout.Sheet.HANGUL;
        if (sheet != KeyLayout.Sheet.SYMBOLS) letters = sheet;
        if (view != null) view.reloadSettings();
        refresh();
    }

    @Override public void onUpdateSelection(int oldStart, int oldEnd, int newStart, int newEnd, int candStart, int candEnd) {
        super.onUpdateSelection(oldStart, oldEnd, newStart, newEnd, candStart, candEnd);
        // 손가락으로 커서를 옮기면 조합을 끝낸다(조합 중 글자 자리에서 벗어났을 때).
        if (hangul.isComposing() && (candStart < 0 || newStart != candEnd || newEnd != candEnd)) {
            hangul.reset();
            InputConnection ic = getCurrentInputConnection();
            if (ic != null) ic.finishComposingText();
        }
    }

    @Override public void onFinishInputView(boolean finishing) {
        finishComposing();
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
                if (Hangul.isJamo(key.code.charAt(0))) {
                    hangul.type(key.code.charAt(0));
                    String done = hangul.takeCommitted();
                    if (!done.isEmpty()) ic.commitText(done, 1);
                    ic.setComposingText(hangul.composing(), 1);
                } else { finishComposing(); commit(ic, key.code); }
                unshift();
            }
        }
        refresh();
    }

    @Override public void delete() {
        InputConnection ic = getCurrentInputConnection();
        if (ic == null) return;
        if (hangul.backspace()) {
            String text = hangul.composing();
            if (text.isEmpty()) ic.commitText("", 1); else ic.setComposingText(text, 1);
        } else {
            CharSequence selected = ic.getSelectedText(0);
            if (selected != null && selected.length() > 0) ic.commitText("", 1);
            else sendDownUpKeyEvents(KeyEvent.KEYCODE_DEL);
        }
    }

    private void commit(InputConnection ic, String text) { if (ic != null) ic.commitText(text, 1); }

    private void finishComposing() {
        if (!hangul.isComposing()) return;
        hangul.finish();
        hangul.takeCommitted();
        InputConnection ic = getCurrentInputConnection();
        if (ic != null) ic.finishComposingText();
    }

    private void enter(InputConnection ic) {
        if (ic == null) return;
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
