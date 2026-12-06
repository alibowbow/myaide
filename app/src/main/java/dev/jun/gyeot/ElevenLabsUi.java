package dev.jun.gyeot;

import android.app.Activity;
import android.content.Intent;
import android.net.Uri;
import android.widget.LinearLayout;
import android.widget.TextView;
import dev.jun.gyeot.core.Scribe;

/**
 * 설정 → AI 연결 → ElevenLabs (준: "일레븐랩스 스크라이브를 추가하자"): the key that lets 음성조작 모드 hear by Scribe, as the other
 * keys' pages go (Groq's, Typecast's): its state, 키 넣기 or 연결 확인 · 키 바꾸기 · 연결 해제, and how the key should be made
 * (Speech to Text only). The key sheet opens from 음성조작 모드's 받아쓰기 too (keySheet).
 */
final class ElevenLabsUi {
    private final Activity activity; private final Ui ui; private final AppStore store; private final Runnable redraw;
    ElevenLabsUi(Activity activity, Ui ui, AppStore store, Runnable redraw) { this.activity = activity; this.ui = ui; this.store = store; this.redraw = redraw; }

    LinearLayout page() {
        LinearLayout page = ui.column();
        ElevenLabsAccount e = store.elevenlabs;
        boolean on = e.connected();
        page.addView(ui.statusCard(R.drawable.ic_mic, Ui.INDIGO, on ? "연결됨" : "연결 안 됨",
            on ? (e.credits().isEmpty() ? "음성조작 받아쓰기를 Scribe로 할 수 있어요" : e.credits()) : "음성조작 모드의 받아쓰기를 ElevenLabs Scribe로 해요", null));
        if (!e.notice.isBlank()) { TextView notice = ui.label(e.notice, 13, Ui.TEXT); notice.setPadding(ui.dp(16), ui.dp(10), ui.dp(16), 0); page.addView(notice); }
        page.addView(ui.sectionHeader("API 키"));
        if (!on) {
            page.addView(ui.button("API 키 넣기", true, () -> keySheet(activity, ui, store)));
            TextView get = ui.quietRow("키가 없나요? ElevenLabs에서 만들어요 ›", () -> open(activity, Scribe.KEYS));
            get.setPadding(ui.dp(16), ui.dp(4), ui.dp(16), 0); page.addView(get);
        } else {
            LinearLayout key = ui.group();
            ui.addRow(key, ui.listRow(0, 0, "연결 확인", "키로 이번 달 크레딧을 다시 읽어요", ui.chevron(), () -> { if (!e.busy) e.check(); }), false);
            ui.addRow(key, ui.listRow(0, 0, "키 바꾸기", "확인되면 새 키로 바꿔요", ui.chevron(), () -> keySheet(activity, ui, store)), false);
            page.addView(key);
            LinearLayout off = ui.group();
            ui.addRow(off, ui.dangerRow("연결 해제", "이 기기의 ElevenLabs 키를 지워요", () -> Ui.dialog(activity).setTitle("이 기기의 ElevenLabs 키를 지울까요?")
                .setMessage("음성조작 받아쓰기가 Scribe면 다음에 켤 때부터 다른 받아쓰기로 들어요.").setNegativeButton("취소", null)
                .setPositiveButton("지우기", (d, w) -> { e.remove(); redraw.run(); }).show()), false);
            LinearLayout.LayoutParams apart = new LinearLayout.LayoutParams(-1, -2); apart.topMargin = ui.dp(12); page.addView(off, apart);
        }
        page.addView(ui.footer("키는 ElevenLabs → Developers → API Keys에서 만들어요. ‘Restrict Key’를 켜고 Speech to Text만 Access로, 남은 크레딧을 보려면 User도 Access로, 나머지는 No Access로 두면 돼요. IP 허용 목록은 비워 두세요(폰은 IP가 바뀌어요)."));
        page.addView(ui.footer("키는 이 기기에만 암호화해 두고 api.elevenlabs.io에만 보내요. 음성조작이 목소리를 들은 말 한 마디씩만 보내요(조용할 때는 보내지 않아요)."));
        return page;
    }

    /** The key's sheet: pasted, checked with ElevenLabs, then kept (ElevenLabsAccount.save). */
    static void keySheet(Activity activity, Ui ui, AppStore store) {
        ElevenLabsAccount e = store.elevenlabs;
        Ui.Sheet sheet = ui.secretSheet(e.connected() ? "ElevenLabs API 키 바꾸기" : "ElevenLabs API 키", "음성조작 받아쓰기(Scribe)에 써요 · Speech to Text 권한만 있으면 돼요",
            "ElevenLabs API 키 (sk_…)", 200, "저장", (s, field) -> {
                if (e.busy) return;
                e.save(field.getText().toString()); s.dismiss();
            });
        sheet.body.addView(ui.actions(ui.chip("ElevenLabs에서 키 만들기", () -> open(activity, Scribe.KEYS))));
        sheet.show();
    }
    private static void open(Activity activity, String url) {
        try { activity.startActivity(new Intent(Intent.ACTION_VIEW, Uri.parse(url))); } catch (Exception none) { /* no browser */ }
    }
}
