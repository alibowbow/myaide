package dev.jun.gyeot;

import android.app.Activity;
import android.content.Context;
import android.content.Intent;
import android.widget.Button;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.TextView;
import android.widget.Toast;
import dev.jun.gyeot.core.Macros;
import java.util.List;
import static dev.jun.gyeot.Ui.*;

/**
 * 설정 → 한마디 루틴 → 매크로, compact: one group of rows (매크로 녹화, then each macro with its steps and a small 실행), and
 * a macro's sheet to rename it, see its steps, run it now or delete it. A recording's 끝 and a stopped run's notification
 * open this page with that macro's sheet (opening).
 */
final class MacrosUi {
    /** The macro whose sheet opens with the page (its id), from an intent. */
    static final String OPEN = "gyeot.macro";
    private final Activity activity; private final Ui ui; private final Runnable redraw;
    MacrosUi(Activity activity, Ui ui, Runnable redraw) { this.activity = activity; this.ui = ui; this.redraw = redraw; }

    /** The page that shows a macro's sheet (MainActivity's 설정 → 한마디 루틴). */
    static Intent opening(Context c, String id) {
        return new Intent(c, MainActivity.class).putExtra("tab", 2).putExtra(MainActivity.SETTINGS_PAGE, "routines").putExtra(OPEN, id == null ? "" : id)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_SINGLE_TOP | Intent.FLAG_ACTIVITY_REORDER_TO_FRONT);
    }
    /** Opens it from anywhere: from 폰 조작 (Android lets a bound accessibility service open screens from the background). */
    static void open(Context c, String id) {
        Intent go = opening(c, id);
        if (!PhoneService.launch(go)) try { c.startActivity(go); } catch (RuntimeException refused) { /* the notification still opens it */ }
    }

    /** The section: its header, rows and the line under them, added to the page. */
    void section(LinearLayout page) {
        page.addView(ui.sectionHeader("매크로"));
        LinearLayout group = ui.group();
        boolean recording = MacroRecorder.recording();
        ui.addRow(group, ui.listRow(R.drawable.ic_record, RED, recording ? "녹화 중 · " + MacroRecorder.count() + "단계" : "매크로 녹화",
            recording ? "다 하면 화면 위의 ‘끝’을 눌러 주세요" : "한 번 직접 하면 다음엔 그대로 해요", recording ? null : ui.chevron(), recording ? null : this::record), true);
        List<Macros.Macro> all = MacroBook.list(activity);
        // A route learned from a voice phone task shows 배움 in its line (and the sparkle); one with a blank (…) runs when the
        // words that fill it are said, so its row has no 실행 of its own.
        for (Macros.Macro m : all)
            ui.addRow(group, ui.listRow(m.learned() ? R.drawable.ic_sparkle : R.drawable.ic_play, MINT, m.name(), Macros.summary(m),
                m.slotted() ? ui.chevron() : ui.smallChip("실행", () -> run(m)), () -> sheet(m)), true);
        netRow(group);
        ui.add(page, group, 0);
        page.addView(ui.footer("퍼레에게 ‘출근 체크 해 줘’처럼 이름을 말하거나, 조건 알림(‘차 타면 출근 체크 매크로 실행해 줘’)·예약 작업에 걸어 두면 AI 없이 그대로 해요. "
            + "음성 비서로 잘 된 폰 작업은 ‘배움’으로 남아 같은 종류의 말을 다음엔 한 번에 해요(…은 그때 말한 것으로 채워요). "
            + "결제·송금·삭제 버튼 앞에서는 멈추고, 비밀번호·은행 앱은 녹화하지도 실행하지도 않아요."));
        String asked = activity.getIntent() == null ? null : activity.getIntent().getStringExtra(OPEN);
        if (asked != null && !asked.isEmpty()) {
            activity.getIntent().removeExtra(OPEN);
            Macros.Macro m = Macros.byId(all, asked);
            if (m != null) page.post(() -> { if (!activity.isFinishing()) sheet(m); });
        }
    }

    /**
     * 그물 (PhoneNets, core/PhoneNet): the screens and ways this phone's phone use has gone through, learned from every action
     * (퍼레·음성 비서·음성조작·매크로) and kept on the phone only. The row's line is read off the main thread; a tap opens a
     * small card per app (its ways), each to forget, and 모두 잊기.
     */
    private void netRow(LinearLayout group) {
        LinearLayout[] self = {null};
        self[0] = ui.listRow(R.drawable.ic_navigation, BLUE, "그물", "폰이 다녀 본 길 · 읽는 중…", ui.chevron(), () -> openNet(self[0]));
        ui.addRow(group, self[0], true);
        netLine(self[0]);
    }
    /** The row's line again, from the map read on another thread. */
    private void netLine(LinearLayout row) {
        new Thread(() -> {
            dev.jun.gyeot.core.PhoneNet net = PhoneNets.get(activity);
            String line = netSaid(net);
            activity.runOnUiThread(() -> {
                Ui.RowParts parts = row instanceof Ui.ListRow r ? r.parts : null;
                if (parts != null && parts.subtitle() != null) parts.subtitle().setText(line);
                row.setContentDescription("그물, " + line);
            });
        }, "gyeot-net-line").start();
    }
    static String netSaid(dev.jun.gyeot.core.PhoneNet net) {
        return net.appCount() == 0 ? "폰 작업을 하면 다닌 길을 배워요 · 폰 안에만"
            : "앱 " + net.appCount() + "개 · 화면 " + net.places() + "개 · 길 " + net.ways() + "개 · 폰 안에만";
    }
    private void openNet(LinearLayout row) {
        new Thread(() -> {
            dev.jun.gyeot.core.PhoneNet net = PhoneNets.get(activity);
            List<dev.jun.gyeot.core.PhoneNet.Summary> apps = net.summary();
            java.util.Map<String, List<String>> lines = new java.util.HashMap<>();
            for (dev.jun.gyeot.core.PhoneNet.Summary a : apps) lines.put(a.app(), net.lines(a.app()));
            String said = netSaid(net);
            activity.runOnUiThread(() -> {
                if (activity.isFinishing()) return;
                Ui.Menu menu = ui.menu("그물", said);
                if (apps.isEmpty()) menu.item("아직 배운 길이 없어요", () -> {});
                for (dev.jun.gyeot.core.PhoneNet.Summary a : apps)
                    menu.item((a.label().isBlank() ? a.app() : a.label()) + " · 화면 " + a.places() + " · 길 " + a.ways(), () -> netApp(row, a, lines.get(a.app())));
                if (!apps.isEmpty()) menu.danger("모두 잊기", () -> ui.confirm("폰이 배운 길을 모두 지울까요? 매크로는 그대로예요.", "지우기", () -> forget(row, null)).show());
                menu.show(row);
            });
        }, "gyeot-net-open").start();
    }
    /** One app's ways (screen → press → screen), and 이 앱 잊기. */
    private void netApp(LinearLayout row, dev.jun.gyeot.core.PhoneNet.Summary a, List<String> lines) {
        String name = a.label().isBlank() ? a.app() : a.label();
        Ui.Sheet sheet = ui.selectionSheet(name, "화면 " + a.places() + "개 · 길 " + a.ways() + "개");
        StringBuilder all = new StringBuilder();
        for (String l : lines == null ? List.<String>of() : lines) all.append(all.length() == 0 ? "" : "\n").append(l);
        TextView ways = ui.label(all.length() == 0 ? "아직 화면만 알아요" : all.toString(), 13, MUTED); ways.setLineSpacing(ui.dp(3), 1);
        LinearLayout.LayoutParams list = new LinearLayout.LayoutParams(-1, -2); list.leftMargin = list.rightMargin = ui.dp(20); list.bottomMargin = ui.dp(10);
        sheet.body.addView(ways, list);
        LinearLayout actions = ui.row();
        Button forget = ui.smallChip("이 앱 잊기", () -> { sheet.dismiss(); forget(row, a.app()); });
        forget.setTextColor(RED);
        actions.addView(forget);
        LinearLayout.LayoutParams at = new LinearLayout.LayoutParams(-1, -2); at.leftMargin = at.rightMargin = ui.dp(12); at.bottomMargin = ui.dp(8);
        sheet.body.addView(actions, at);
        sheet.primary.setVisibility(android.view.View.GONE);
        ui.popup(sheet, row);
    }
    private void forget(LinearLayout row, String app) {
        PhoneNets.forget(activity, app, () -> activity.runOnUiThread(() -> { if (!activity.isFinishing()) netLine(row); }));
    }

    private void record() {
        try { MacroRecorder.start(activity, "", true); Toast.makeText(activity, "녹화를 시작했어요. 할 일을 직접 한 뒤 화면 위의 ‘끝’을 눌러 주세요.", Toast.LENGTH_LONG).show(); }
        catch (RuntimeException refused) {
            Toast.makeText(activity, refused.getMessage(), Toast.LENGTH_LONG).show();
            if (!PhoneService.connected()) try { activity.startActivity(BuddyMisses.fixIntent(activity, "accessibility")); } catch (RuntimeException none) { /* said above */ }
        }
        redraw.run();
    }
    private void run(Macros.Macro m) {
        new Thread(() -> {
            BuddyHands.Started s = MacroRunner.start(activity, m, false, "", null);
            activity.runOnUiThread(() -> {
                if (s.ok()) return;
                Toast.makeText(activity, s.say(), Toast.LENGTH_LONG).show();
                android.content.Intent fix = BuddyMisses.fixIntent(activity, s.fix());
                if (fix != null && !"settings:routines".equals(s.fix())) try { activity.startActivity(fix); } catch (RuntimeException none) { /* said above */ }
            });
        }, "gyeot-macro-start").start();
    }

    /** A macro's sheet: its name (to rename), its steps, 지금 실행 and 지우기. */
    void sheet(Macros.Macro m) {
        Ui.Sheet sheet = ui.selectionSheet(m.name(), Macros.summary(m));
        EditText name = ui.input("매크로 이름 · 예: 출근 체크", 1, Macros.NAME);
        name.setText(m.name()); name.setContentDescription("매크로 이름");
        LinearLayout.LayoutParams first = new LinearLayout.LayoutParams(-1, -2); first.leftMargin = first.rightMargin = ui.dp(16); first.bottomMargin = ui.dp(10);
        sheet.body.addView(name, first);
        TextView steps = ui.label(Macros.steps(m), 13, MUTED); steps.setLineSpacing(ui.dp(3), 1);
        LinearLayout.LayoutParams list = new LinearLayout.LayoutParams(-1, -2); list.leftMargin = list.rightMargin = ui.dp(20); list.bottomMargin = ui.dp(10);
        sheet.body.addView(steps, list);
        if (!m.last().isEmpty() && !m.last().startsWith("✓")) {
            TextView last = ui.label("지난번: " + m.last(), 13, WARNING);
            sheet.body.addView(last, list);
        }
        LinearLayout actions = ui.row();
        Button now = ui.smallChip("지금 실행", () -> { sheet.dismiss(); run(m); });
        Button delete = ui.smallChip("지우기", () -> ui.confirm("‘" + m.name() + "’ " + (m.learned() ? "배운 경로" : "매크로") + "를 지울까요?", "지우기", () -> { MacroBook.change(activity, all -> Macros.remove(all, m.id())); sheet.dismiss(); redraw.run(); }).show());
        delete.setTextColor(RED);
        if (!m.slotted()) actions.addView(now);
        actions.addView(delete);
        LinearLayout.LayoutParams row = new LinearLayout.LayoutParams(-1, -2); row.leftMargin = row.rightMargin = ui.dp(12); row.bottomMargin = ui.dp(8);
        sheet.body.addView(actions, row);
        sheet.primary.setText("저장");
        sheet.primary.setOnClickListener(v -> {
            try { MacroBook.change(activity, all -> Macros.save(all, Macros.byId(all, m.id()) == null ? m : Macros.byId(all, m.id()).named(name.getText().toString()))); }
            catch (IllegalArgumentException refused) { Toast.makeText(activity, refused.getMessage(), Toast.LENGTH_LONG).show(); return; }
            sheet.dismiss(); redraw.run();
        });
        sheet.show();
    }
}
