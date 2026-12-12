package dev.jun.gyeot;

import android.app.Activity;
import android.content.Intent;
import android.net.Uri;
import android.widget.LinearLayout;
import android.widget.TextView;
import dev.jun.gyeot.core.LiquidDecisions;

/**
 * 설정 → AI 연결 → Liquid AI (준: "Liquid ai의 디시전 모델 d1.3-ultra를 추가해줘 / 설정에서 Api도 추가할 수 있게 해줘"): the key
 * Liquid 디시전 goes with, as the other keys' pages go (ElevenLabs', OpenAI API's): its state, 키 넣기 or 키 바꾸기 · 연결 해제, what
 * this key does (음성조작's 디시전, 폰 조작 디시전: rows that open them), and what it costs. The key sheet opens from those choices
 * too when the key is missing (keySheet).
 */
final class LiquidUi {
    private final Activity activity; private final Ui ui; private final AppStore store; private final Runnable redraw;
    LiquidUi(Activity activity, Ui ui, AppStore store, Runnable redraw) { this.activity = activity; this.ui = ui; this.store = store; this.redraw = redraw; }

    LinearLayout page() {
        LinearLayout page = ui.column();
        LiquidAccount l = store.liquid;
        boolean on = l.connected();
        page.addView(ui.statusCard(R.drawable.ic_key, Ui.TEAL, on ? "연결됨" : "연결 안 됨",
            on ? LiquidDecisions.MODEL + " · " + LiquidDecisions.masked(l.key()) : "Liquid 디시전(d1.3-ultra)으로 폰 조작·음성조작의 할 일을 골라요", null));
        if (!l.notice.isBlank()) { TextView notice = ui.label(l.notice, 13, Ui.TEXT); notice.setPadding(ui.dp(16), ui.dp(10), ui.dp(16), 0); page.addView(notice); }
        page.addView(ui.sectionHeader("API 키"));
        if (!on) {
            page.addView(ui.button("API 키 넣기", true, () -> keySheet(activity, ui, store)));
            TextView get = ui.quietRow("키가 없나요? Liquid에서 만들어요 ›", () -> open(activity, LiquidDecisions.KEYS));
            get.setPadding(ui.dp(16), ui.dp(4), ui.dp(16), 0); page.addView(get);
        } else {
            LinearLayout key = ui.group();
            ui.addRow(key, ui.listRow(0, 0, "키 바꾸기", "확인되면 새 키로 바꿔요", ui.chevron(), () -> keySheet(activity, ui, store)), false);
            page.addView(key);
        }
        page.addView(ui.sectionHeader("이 키로 하는 것"));
        LinearLayout uses = ui.group();
        ui.addRow(uses, ui.listRow(R.drawable.ic_mic, Ui.INDIGO, "음성조작 모드에서 고르기", "모델 메뉴 → 디시전 → Liquid 디시전", ui.chevron(),
            () -> activity.startActivity(new Intent(activity, MainActivity.class).putExtra(MainActivity.SETTINGS_PAGE, "control"))), false);
        ui.addRow(uses, ui.listRow(R.drawable.ic_phone, Ui.TEAL, "폰 조작 디시전에서 고르기", "음성 대화 · 조작 → 폰 조작 디시전", ui.chevron(),
            () -> activity.startActivity(new Intent(activity, MainActivity.class).putExtra(MainActivity.SETTINGS_PAGE, "voice"))), true);
        page.addView(uses);
        if (on) {
            LinearLayout off = ui.group();
            ui.addRow(off, ui.dangerRow("연결 해제", "이 기기의 Liquid 키를 지워요", () -> Ui.dialog(activity).setTitle("이 기기의 Liquid 키를 지울까요?")
                .setMessage("Liquid 디시전을 고른 곳은 다음 판단부터 Gemini 디시전(키가 있으면)이나 무료 AI가 판단해요.").setNegativeButton("취소", null)
                .setPositiveButton("지우기", (d, w) -> { l.remove(); redraw.run(); }).show()), false);
            LinearLayout.LayoutParams apart = new LinearLayout.LayoutParams(-1, -2); apart.topMargin = ui.dp(12); page.addView(off, apart);
        }
        page.addView(ui.footer("d1.3-ultra는 글을 쓰지 않고 정해 둔 선택지 중 하나를 확률과 함께 골라요. 요금은 입력 100만 토큰에 $0.042이고 답에는 요금이 없어요. 앱은 이 키의 요금을 세지 않아요: Liquid 콘솔에서 봐요."));
        page.addView(ui.footer("키는 이 기기에만 암호화해 두고 api.liquid.ai에만 보내요. 고른 곳에서만 쓰고 저절로 고르지 않아요."));
        return page;
    }

    /** The key's sheet: pasted, checked with Liquid (its model list, no charge), then kept (LiquidAccount.save). */
    static void keySheet(Activity activity, Ui ui, AppStore store) {
        LiquidAccount l = store.liquid;
        Ui.Sheet sheet = ui.secretSheet(l.connected() ? "Liquid API 키 바꾸기" : "Liquid API 키", "Liquid 디시전(d1.3-ultra)에 써요 · Liquid 콘솔 → API Keys에서 만들어요",
            "Liquid API 키 (liquid_…)", 200, "저장", (s, field) -> {
                if (l.busy) return;
                l.save(field.getText().toString()); s.dismiss();
            });
        sheet.body.addView(ui.actions(ui.chip("Liquid에서 키 만들기", () -> open(activity, LiquidDecisions.KEYS))));
        sheet.show();
    }
    private static void open(Activity activity, String url) {
        try { activity.startActivity(new Intent(Intent.ACTION_VIEW, Uri.parse(url))); } catch (Exception none) { /* no browser */ }
    }
}
