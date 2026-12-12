package dev.jun.gyeot;

import android.app.Dialog;
import android.content.Context;
import android.content.res.ColorStateList;
import android.graphics.Color;
import android.graphics.drawable.ColorDrawable;
import android.graphics.drawable.GradientDrawable;
import android.text.Editable;
import android.text.InputType;
import android.text.TextWatcher;
import android.view.Gravity;
import android.view.KeyEvent;
import android.view.Window;
import android.view.WindowManager;
import android.view.inputmethod.EditorInfo;
import android.view.inputmethod.InputMethodManager;
import android.widget.EditText;
import android.widget.ImageButton;
import android.widget.LinearLayout;
import dev.jun.gyeot.core.PhoneAgent;

/** The keyboard belongs to this small overlay. Dismiss it before a command reads the app underneath. */
final class VoiceCommandDialog extends Dialog {
    private final EditText input;
    private final ImageButton send;
    private String command;

    VoiceCommandDialog(Context host, int windowType) {
        super(host, android.R.style.Theme_Material_Dialog_NoActionBar);
        Window window = getWindow();
        window.setType(windowType);
        window.setBackgroundDrawable(new ColorDrawable(Color.TRANSPARENT));
        window.clearFlags(WindowManager.LayoutParams.FLAG_DIM_BEHIND | WindowManager.LayoutParams.FLAG_ALT_FOCUSABLE_IM);
        window.addFlags(WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL | WindowManager.LayoutParams.FLAG_WATCH_OUTSIDE_TOUCH);
        window.setGravity(Gravity.BOTTOM | Gravity.CENTER_HORIZONTAL);
        window.setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE | WindowManager.LayoutParams.SOFT_INPUT_STATE_ALWAYS_VISIBLE);
        setCanceledOnTouchOutside(true);
        setTitle("글로 조작");

        LinearLayout row = new LinearLayout(getContext());
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setPadding(dp(6), dp(4), dp(6), dp(4));
        GradientDrawable panel = new GradientDrawable();
        panel.setColor(VoiceControlBubble.PANEL);
        panel.setCornerRadius(dp(20));
        row.setBackground(panel);

        ImageButton close = button(R.drawable.ic_close, "닫기");
        close.setOnClickListener(v -> cancel());
        row.addView(close, dp(44), dp(48));
        input = new EditText(getContext());
        input.setHint("조작할 명령 입력");
        input.setTextSize(16);
        input.setTextColor(VoiceControlBubble.TEXT);
        input.setHintTextColor(VoiceControlBubble.QUIET);
        input.setPadding(dp(4), dp(8), dp(4), dp(8));
        input.setBackgroundColor(Color.TRANSPARENT);
        input.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_MULTI_LINE);
        input.setMinLines(1);
        input.setMaxLines(5);
        input.setHorizontallyScrolling(false);
        input.setVerticalScrollBarEnabled(true);
        input.setImeOptions(EditorInfo.IME_ACTION_NONE | EditorInfo.IME_FLAG_NO_EXTRACT_UI | EditorInfo.IME_FLAG_NO_FULLSCREEN);
        input.setOnKeyListener((v, key, event) -> {
            if (key != KeyEvent.KEYCODE_ENTER || !event.isCtrlPressed()) return false;
            if (event.getAction() == KeyEvent.ACTION_DOWN && event.getRepeatCount() == 0) submit();
            return true;
        });
        row.addView(input, new LinearLayout.LayoutParams(0, -2, 1));
        send = button(R.drawable.ic_send, "명령 실행");
        send.setImageTintList(ColorStateList.valueOf(VoiceControlBubble.HEARING));
        send.setOnClickListener(v -> submit());
        row.addView(send, dp(48), dp(48));
        input.addTextChangedListener(new TextWatcher() {
            @Override public void beforeTextChanged(CharSequence s, int start, int count, int after) {}
            @Override public void onTextChanged(CharSequence s, int start, int before, int count) {
                updateSend(s);
            }
            @Override public void afterTextChanged(Editable s) {}
        });
        updateSend("");
        setContentView(row);
    }

    private int dp(int value) { return Math.round(value * getContext().getResources().getDisplayMetrics().density); }

    private ImageButton button(int icon, String label) {
        ImageButton button = new ImageButton(getContext());
        android.util.TypedValue ripple = new android.util.TypedValue();
        if (getContext().getTheme().resolveAttribute(android.R.attr.selectableItemBackgroundBorderless, ripple, true))
            button.setBackgroundResource(ripple.resourceId);
        button.setImageResource(icon);
        button.setImageTintList(ColorStateList.valueOf(VoiceControlBubble.QUIET));
        button.setContentDescription(label);
        return button;
    }

    void fit() {
        int width = getContext().getSystemService(WindowManager.class).getCurrentWindowMetrics().getBounds().width();
        getWindow().setLayout(Math.min(dp(440), Math.max(1, width - dp(20))), WindowManager.LayoutParams.WRAP_CONTENT);
    }

    @Override protected void onStart() {
        super.onStart();
        fit();
        input.requestFocus();
        input.post(() -> {
            if (isShowing() && input.hasFocus())
                getContext().getSystemService(InputMethodManager.class).showSoftInput(input, InputMethodManager.SHOW_IMPLICIT);
        });
    }

    private void updateSend(CharSequence text) {
        boolean enabled = !text.toString().isBlank();
        send.setEnabled(enabled);
        send.setAlpha(enabled ? 1f : .45f);
    }

    private void submit() {
        if (command != null || !isShowing()) return;
        String text = input.getText().toString().strip();
        if (text.isEmpty()) return;
        if (text.length() > PhoneAgent.MAX_REQUEST) {
            input.setError("명령은 한 번에 " + java.text.NumberFormat.getIntegerInstance(java.util.Locale.KOREA).format(PhoneAgent.MAX_REQUEST) + "자까지 실행할 수 있어요");
            return;
        }
        command = text;
        getContext().getSystemService(InputMethodManager.class).hideSoftInputFromWindow(input.getWindowToken(), 0);
        dismiss();
    }

    String command() { return command; }
}
