package dev.jun.gyeot;

import android.app.Activity;
import android.content.Intent;
import android.net.Uri;
import android.widget.LinearLayout;
import android.widget.TextView;
import dev.jun.gyeot.core.OpenRouterKey;

/**
 * 설정 → AI 연결 → OpenRouter (준: "설정에 오픈라우터 api키 입력할 수 있게 추가해줘"): the key, as the other keys' pages go
 * (Liquid's, ElevenLabs'): its state, 키 넣기 or 키 바꾸기, what OpenRouter says of it (the dollars used, the key's cap and what is
 * left, the free models' requests today: a row that reads it again), where to see the account's credits, and 연결 해제. The key is
 * kept for now: no chat window's model line offers OpenRouter's models yet, and the page says so.
 */
final class OpenRouterUi {
    private final Activity activity; private final Ui ui; private final AppStore store; private final Runnable redraw;
    OpenRouterUi(Activity activity, Ui ui, AppStore store, Runnable redraw) { this.activity = activity; this.ui = ui; this.store = store; this.redraw = redraw; }

    LinearLayout page() {
        LinearLayout page = ui.column();
        OpenRouterAccount o = store.openrouter;
        boolean on = o.connected();
        OpenRouterKey.Info info = o.info;
        String label = info == null || info.label().isBlank() || info.label().startsWith("sk-or-") ? "" : " · " + info.label();
        page.addView(ui.statusCard(R.drawable.ic_key, Ui.INDIGO, on ? "연결됨" : "연결 안 됨",
            on ? OpenRouterKey.masked(o.key()) + label : "키 하나로 여러 회사의 모델을 쓰는 OpenRouter의 API 키를 넣어 둬요", null));
        if (!o.notice.isBlank()) { TextView notice = ui.label(o.notice, 13, Ui.TEXT); notice.setPadding(ui.dp(16), ui.dp(10), ui.dp(16), 0); page.addView(notice); }
        page.addView(ui.sectionHeader("API 키"));
        if (!on) {
            page.addView(ui.button("API 키 넣기", true, () -> keySheet(activity, ui, store)));
            TextView get = ui.quietRow("키가 없나요? OpenRouter에서 만들어요 ›", () -> open(activity, OpenRouterKey.KEYS));
            get.setPadding(ui.dp(16), ui.dp(4), ui.dp(16), 0); page.addView(get);
        } else {
            LinearLayout key = ui.group();
            ui.addRow(key, ui.listRow(0, 0, "키 바꾸기", "확인되면 새 키로 바꿔요", ui.chevron(), () -> keySheet(activity, ui, store)), false);
            page.addView(key);
            page.addView(ui.sectionHeader("이 키"));
            LinearLayout spent = ui.group();
            // A short title and its note under it (the cap, the free models' reset); the row reads the key again (the refresh mark).
            String money = OpenRouterKey.spendTitle(info), free = OpenRouterKey.freeTitle(info);
            String said = o.reading ? "읽는 중…" : !o.why.isBlank() ? o.why : money.isEmpty() ? "눌러서 읽어요" : OpenRouterKey.spendNote(info);
            android.widget.ImageView again = new android.widget.ImageView(activity); again.setImageResource(R.drawable.ic_refresh);
            again.setImageTintList(android.content.res.ColorStateList.valueOf(Ui.MUTED)); again.setAlpha(0.7f); again.setImportantForAccessibility(android.view.View.IMPORTANT_FOR_ACCESSIBILITY_NO);
            again.setLayoutParams(new LinearLayout.LayoutParams(ui.dp(20), ui.dp(20)));
            LinearLayout spend = ui.listRow(R.drawable.ic_history, Ui.INDIGO, money.isEmpty() ? "쓴 금액 · 한도" : money, said, again, () -> { o.refresh(true); redraw.run(); });
            spend.setContentDescription((money.isEmpty() ? "쓴 금액 · 한도" : money) + ", " + said + ", 다시 읽기");
            ui.addRow(spent, spend, !free.isEmpty());
            if (!free.isEmpty()) ui.addRow(spent, ui.listRow(R.drawable.ic_bolt, Ui.ORANGE, free, OpenRouterKey.freeNote(info), null, null), false);
            page.addView(spent);
            TextView credits = ui.quietRow("OpenRouter에서 크레딧·사용 기록 보기 ›", () -> open(activity, OpenRouterKey.CREDITS));
            credits.setPadding(ui.dp(16), ui.dp(6), ui.dp(16), 0); page.addView(credits);
            LinearLayout off = ui.group();
            ui.addRow(off, ui.dangerRow("연결 해제", "이 기기의 OpenRouter 키를 지워요", () -> Ui.dialog(activity).setTitle("이 기기의 OpenRouter 키를 지울까요?")
                .setMessage("OpenRouter에 있는 키 자체는 그대로예요. 다시 쓰려면 키를 다시 넣어요.").setNegativeButton("취소", null)
                .setPositiveButton("지우기", (d, w) -> { o.remove(); redraw.run(); }).show()), false);
            LinearLayout.LayoutParams apart = new LinearLayout.LayoutParams(-1, -2); apart.topMargin = ui.dp(12); page.addView(off, apart);
        }
        page.addView(ui.footer("지금은 키를 저장하고 이 키의 쓴 금액·한도를 보여 줘요. 대화창의 모델 줄에서 OpenRouter 모델을 고르는 건 아직 연결하지 않았어요."));
        page.addView(ui.footer("키는 이 기기에만 암호화해 두고 openrouter.ai에만 보내요. 앱이 저절로 쓰지 않아요. 크레딧 잔액과 결제는 OpenRouter에서 봐요."));
        return page;
    }

    /** The key's sheet: pasted, checked with OpenRouter (the current key's answer, no charge), then kept (OpenRouterAccount.save). */
    static void keySheet(Activity activity, Ui ui, AppStore store) {
        OpenRouterAccount o = store.openrouter;
        Ui.Sheet sheet = ui.secretSheet(o.connected() ? "OpenRouter API 키 바꾸기" : "OpenRouter API 키", "OpenRouter → Settings → Keys에서 만들어요",
            "OpenRouter API 키 (sk-or-…)", 300, "저장", (s, field) -> {
                if (o.busy) return;
                o.save(field.getText().toString()); s.dismiss();
            });
        sheet.body.addView(ui.actions(ui.chip("OpenRouter에서 키 만들기", () -> open(activity, OpenRouterKey.KEYS))));
        sheet.show();
    }
    private static void open(Activity activity, String url) {
        try { activity.startActivity(new Intent(Intent.ACTION_VIEW, Uri.parse(url))); } catch (Exception none) { /* no browser */ }
    }
}
