package dev.jun.gyeot;

import android.app.Activity;
import android.app.Dialog;
import android.content.ClipData;
import android.content.ClipboardManager;
import android.content.Context;
import android.content.Intent;
import android.net.Uri;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.text.InputType;
import android.view.Gravity;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.TextView;
import android.widget.Toast;
import dev.jun.gyeot.core.AgentPresets;
import dev.jun.gyeot.core.MainSearch;
import java.util.List;
import java.util.function.Consumer;
import org.json.JSONArray;
import org.json.JSONObject;
import static dev.jun.gyeot.Ui.*;

/**
 * 에이전트 바로가기's screens. A preset's result, see-through over whatever shows (its notification, its line and passing word on
 * the home screen, the voice pill): the answer with its links, its sources as small rows that open the page, a note when a
 * search was left out, or what failed and when with its connection one tap away, and 다시 찾기. The list of presets and one
 * preset's form (이름, 할 일, AI, 최근 몇 시간) are shown in place on the home screen (presets, edit). Compact sheets (Ui.Sheet):
 * rows of 44dp, the AI a switcher at the end of its line. The result is read off the main thread.
 */
public final class AgentActivity extends Activity {
    static final String PRESET = "preset";
    private final Handler main = new Handler(Looper.getMainLooper());
    /** The sheet while it shows (tests). */
    Dialog sheet;

    /**
     * A preset's last result over whatever shows, always afresh: an older sheet left behind (a source opened, Home pressed)
     * is cleared, not brought back with its old result (it reads its preset once, in onCreate).
     */
    static Intent result(Context c, String preset) {
        return new Intent(c, AgentActivity.class).putExtra(PRESET, preset == null ? "" : preset)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TASK | Intent.FLAG_ACTIVITY_NO_ANIMATION);
    }

    @Override protected void onCreate(Bundle state) {
        super.onCreate(state);
        String id = getIntent() == null ? "" : getIntent().getStringExtra(PRESET);
        Context app = getApplicationContext();
        new Thread(() -> {
            AgentPresets.Preset p = AgentPresets.find(AgentRunner.presets(app), id);
            JSONObject run = AgentRunner.result(app, id);
            main.post(() -> {
                if (isFinishing() || isDestroyed()) return;
                Ui ui = new Ui(this);
                Ui.Sheet s = result(this, ui, p, run, () -> again(app, id));
                s.setOnDismissListener(d -> finish());
                sheet = s; s.show();
            });
        }, "gyeot-agent-result").start();
    }
    private static void again(Context app, String id) {
        new Thread(() -> {
            String say = AgentRunner.start(app, id);
            if (!say.isEmpty()) new Handler(Looper.getMainLooper()).post(() -> Toast.makeText(app, say, Toast.LENGTH_SHORT).show());
        }, "gyeot-agent-again").start();
    }
    @Override public void finish() { super.finish(); overridePendingTransition(0, 0); }
    @Override protected void onDestroy() {
        if (sheet != null) { sheet.setOnDismissListener(null); if (sheet.isShowing()) sheet.dismiss(); }
        super.onDestroy();
    }

    // ── the result ──────────────────────────────────────────────
    /** "11월 29일 15:04". */
    static String when(long ms) {
        if (ms <= 0) return "";
        java.time.ZonedDateTime t = java.time.Instant.ofEpochMilli(ms).atZone(AgentPresets.KST);
        return t.getMonthValue() + "월 " + t.getDayOfMonth() + "일 " + String.format(java.util.Locale.ROOT, "%02d:%02d", t.getHour(), t.getMinute());
    }
    /**
     * A preset's result: its answer and sources, or what failed and when; again runs it once more (다시 찾기). p may be gone (its
     * result shows under its kept name); run may be null (nothing found yet: 찾기).
     */
    static Ui.Sheet result(Activity a, Ui ui, AgentPresets.Preset p, JSONObject run, Runnable again) {
        String name = run != null ? run.optString("name", p == null ? "에이전트" : p.name()) : p == null ? "에이전트" : p.name();
        boolean ok = run != null && run.optBoolean("ok");
        int hours = run != null ? run.optInt("hours") : p == null ? 0 : p.hours();
        String window = hours > 0 ? " · 최근 " + hours + "시간" : "";
        String sub = run == null ? "아직 찾은 적이 없어요" : ok ? run.optString("by", "") + " · " + when(run.optLong("at")) + window
            : when(run.optLong("at")) + " · 찾지 못했어요";
        Ui.Sheet sheet = ui.selectionSheet(name, sub);
        if (run != null && ok) {
            TextView answer = RichAnswer.prose(ui, run.optString("text"), host(a));
            sheet.body.addView(answer, new LinearLayout.LayoutParams(-1, -2));
            JSONArray sources = run.optJSONArray("sources");
            if (sources != null && sources.length() > 0) {
                TextView head = ui.text("출처 " + sources.length(), FOOTNOTE, 650, MUTED); head.setPadding(ui.dp(4), ui.dp(16), 0, ui.dp(6)); head.setAccessibilityHeading(true);
                sheet.body.addView(head);
                LinearLayout group = ui.group();
                for (int i = 0; i < sources.length(); i++) {
                    JSONObject s = sources.optJSONObject(i); if (s == null) continue;
                    String url = s.optString("uri", s.optString("url")); if (!url.startsWith("https://") && !url.startsWith("http://")) continue;
                    String site = MainSearch.host(url), title = s.optString("title", url).strip();
                    LinearLayout row = ui.listRow(0, 0, title.isEmpty() || title.equals(url) ? site : title, site, null, () -> open(a, url));
                    row.setMinimumHeight(ui.dp(44)); row.setPadding(ui.dp(14), ui.dp(7), ui.dp(12), ui.dp(7));
                    TextView t = ((Ui.ListRow) row).parts.title(); t.setTextSize(SUBHEAD); t.setSingleLine(true); t.setEllipsize(android.text.TextUtils.TruncateAt.END);
                    row.setContentDescription(title + ", " + site + ", 열기");
                    ui.addRow(group, row, false);
                }
                sheet.body.addView(group, new LinearLayout.LayoutParams(-1, -2));
            }
            String note = run.optString("note");
            if (!note.isBlank()) { TextView n = ui.footer(note); n.setPadding(ui.dp(4), ui.dp(10), ui.dp(4), 0); sheet.body.addView(n); }
        } else if (run != null) {
            String fix = run.optString("fix");
            String at = AgentPresets.kst(run.optLong("at"));
            TextView why = ui.banner(at.substring(11, 19) + "에 막혔어요 · " + run.optString("error"), ERROR);
            why.setLineSpacing(ui.dp(2), 1);
            sheet.body.addView(why, new LinearLayout.LayoutParams(-1, -2));
            if (!fix.isEmpty()) {
                LinearLayout group = ui.group();
                String label = fix.equals("settings:grok") ? "Grok 연결 열기" : "AI 연결 열기";
                LinearLayout row = ui.listRow(R.drawable.ic_plug, ACCENT, label, "연결하고 다시 찾기를 누르면 돼요", ui.chevron(), () -> {
                    android.content.Intent go = BuddyMisses.fixIntent(a, fix);
                    if (go != null) try { a.startActivity(go.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)); } catch (RuntimeException none) { Toast.makeText(a, "설정을 열지 못했어요.", Toast.LENGTH_SHORT).show(); }
                });
                row.setMinimumHeight(ui.dp(48)); row.setPadding(ui.dp(14), ui.dp(7), ui.dp(12), ui.dp(7));
                ui.addRow(group, row, true);
                LinearLayout.LayoutParams gp = new LinearLayout.LayoutParams(-1, -2); gp.topMargin = ui.dp(10);
                sheet.body.addView(group, gp);
            }
        } else {
            TextView none = ui.text("아직 찾은 결과가 없어요. 찾기를 누르면 바로 시작해요.", SUBHEAD, 450, MUTED); none.setPadding(ui.dp(4), ui.dp(4), ui.dp(4), ui.dp(4));
            sheet.body.addView(none);
        }
        sheet.primary.setText(run == null ? "찾기" : "다시 찾기");
        sheet.primary.setOnClickListener(v -> { sheet.dismiss(); if (again != null) again.run(); });
        if (ok) {
            TextView copy = ui.ghost("복사", () -> copy(a, run.optString("text")));
            LinearLayout.LayoutParams cp = new LinearLayout.LayoutParams(-2, -2); cp.gravity = Gravity.CENTER_HORIZONTAL; cp.topMargin = ui.dp(2);
            sheet.footer.addView(copy, cp);
        }
        return sheet;
    }
    private static RichAnswer.Host host(Activity a) {
        return new RichAnswer.Host() {
            @Override public void copy(String text) { AgentActivity.copy(a, text); }
            @Override public void open(String url) { AgentActivity.open(a, url); }
            @Override public void expand(dev.jun.gyeot.core.RichBlocks.Block block) {}
            @Override public void menu() {}
        };
    }
    static void open(Context c, String url) {
        if (url == null || !(url.startsWith("https://") || url.startsWith("http://"))) return;
        try { c.startActivity(new Intent(Intent.ACTION_VIEW, Uri.parse(url)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)); }
        catch (RuntimeException none) { Toast.makeText(c, "링크를 열 수 있는 앱이 없어요.", Toast.LENGTH_SHORT).show(); }
    }
    private static void copy(Context c, String text) {
        ClipboardManager clipboard = c.getSystemService(ClipboardManager.class);
        if (clipboard == null) return;
        clipboard.setPrimaryClip(ClipData.newPlainText("에이전트", dev.jun.gyeot.core.Markdown.plain(text)));
        Toast.makeText(c, "복사했어요", Toast.LENGTH_SHORT).show();
    }

    // ── the presets (shown in place on the home screen) ──────────
    /** The presets as a short list, each a tap to change, and 새로 만들기; save keeps a changed list (off the main thread there). */
    static Ui.Sheet presets(Activity a, Ui ui, List<AgentPresets.Preset> list, Consumer<List<AgentPresets.Preset>> save) {
        Ui.Sheet sheet = ui.selectionSheet("에이전트 바로가기", "누르면 바로 실행돼요 · 홈의 에이전트 위성");
        LinearLayout group = ui.group();
        for (AgentPresets.Preset p : list) {
            LinearLayout row = ui.listRow(R.drawable.ic_sparkle, INDIGO, p.name(), p.engineLabel() + (p.hours() > 0 ? " · 최근 " + p.hours() + "시간" : ""), ui.chevron(),
                () -> { sheet.dismiss(); edit(a, ui, list, p, save).show(); });
            compact(ui, row);
            ui.addRow(group, row, true);
        }
        LinearLayout add = ui.listRow(R.drawable.ic_add, ACCENT, "새로 만들기", null, null, () -> { sheet.dismiss(); edit(a, ui, list, null, save).show(); });
        compact(ui, add);
        ui.addRow(group, add, true);
        sheet.body.addView(group, new LinearLayout.LayoutParams(-1, -2));
        return sheet;
    }
    /** A short row: 48dp at least, its title a size down, a little air above and below. */
    private static void compact(Ui ui, LinearLayout row) {
        row.setMinimumHeight(ui.dp(48)); row.setPadding(ui.dp(14), ui.dp(6), ui.dp(12), ui.dp(6));
        ((Ui.ListRow) row).parts.title().setTextSize(CALLOUT);
    }
    /** One preset's form (null: a new one): 이름, 할 일, its AI at the end of its line, 최근 몇 시간; 저장 and, for one kept, 지우기. */
    static Ui.Sheet edit(Activity a, Ui ui, List<AgentPresets.Preset> list, AgentPresets.Preset p, Consumer<List<AgentPresets.Preset>> save) {
        Ui.Sheet sheet = ui.selectionSheet(p == null ? "새 에이전트" : "에이전트 편집", "누르면 이 일을 바로 시켜요");
        EditText name = ui.input("이름 (예: 증시 뉴스)", 1);
        EditText task = ui.input("할 일 (예: 최신 증시 뉴스만 알려 줘)", 4);
        EditText hours = ui.input("제한 없음", 1); hours.setInputType(InputType.TYPE_CLASS_NUMBER); hours.setGravity(Gravity.CENTER);
        String[] engines = {"Grok", "메인 대화 AI"};
        String[] engine = {p == null ? AgentPresets.GROK : p.engine()};
        if (p != null) { name.setText(p.name()); task.setText(p.instruction()); if (p.hours() > 0) hours.setText(String.valueOf(p.hours())); }
        sheet.body.addView(caption(ui, "이름"));
        sheet.body.addView(name, new LinearLayout.LayoutParams(-1, -2));
        sheet.body.addView(caption(ui, "할 일"));
        sheet.body.addView(task, new LinearLayout.LayoutParams(-1, -2));
        LinearLayout ai = ui.row(); ai.setPadding(ui.dp(4), ui.dp(12), 0, 0);
        TextView aiWords = ui.text("AI", SUBHEAD, 600, TEXT); ai.addView(aiWords, new LinearLayout.LayoutParams(0, -2, 1));
        LinearLayout pick = ui.switcher(engines, AgentPresets.MAIN.equals(engine[0]) ? 1 : 0, i -> engine[0] = i == 1 ? AgentPresets.MAIN : AgentPresets.GROK);
        pick.setContentDescription("AI 고르기");
        ai.addView(pick);
        sheet.body.addView(ai);
        LinearLayout recent = ui.row(); recent.setPadding(ui.dp(4), ui.dp(10), 0, 0);
        recent.addView(ui.text("최근 몇 시간 안에 나온 것만", SUBHEAD, 600, TEXT), new LinearLayout.LayoutParams(0, -2, 1));
        hours.setPadding(ui.dp(8), ui.dp(7), ui.dp(8), ui.dp(7)); hours.setTextSize(SUBHEAD);
        recent.addView(hours, new LinearLayout.LayoutParams(ui.dp(84), -2));
        TextView unit = ui.text("시간", SUBHEAD, 500, MUTED); unit.setPadding(ui.dp(8), 0, 0, 0); recent.addView(unit);
        sheet.body.addView(recent);
        TextView note = ui.footer("Grok은 웹과 X를 함께 찾아요. 시간을 적으면 지금 시각과 기준 시각을 함께 보내 그 안의 것만 받아요.");
        note.setPadding(ui.dp(4), ui.dp(10), ui.dp(4), 0);
        sheet.body.addView(note);
        sheet.primary.setText("저장");
        sheet.primary.setOnClickListener(v -> {
            String n = name.getText().toString().strip();
            if (n.isEmpty()) { Toast.makeText(a, "이름을 적어 줘", Toast.LENGTH_SHORT).show(); name.requestFocus(); return; }
            int h; try { h = hours.getText().toString().isBlank() ? 0 : Integer.parseInt(hours.getText().toString().strip()); } catch (NumberFormatException big) { h = 0; }
            String id = p != null ? p.id() : AgentPresets.newId(list, new java.util.Random());
            List<AgentPresets.Preset> next = AgentPresets.put(list, new AgentPresets.Preset(id, n, task.getText().toString(), engine[0], h));
            sheet.dismiss(); save.accept(next);
            presets(a, ui, next, save).show();
        });
        if (p != null) {
            TextView remove = ui.ghost("지우기", () -> ui.confirm("‘" + p.name() + "’ 바로가기를 지울까요?", "지우기", () -> {
                sheet.dismiss(); List<AgentPresets.Preset> next = AgentPresets.remove(list, p.id()); save.accept(next); presets(a, ui, next, save).show();
            }).show());
            remove.setTextColor(ERROR);
            LinearLayout.LayoutParams rp = new LinearLayout.LayoutParams(-2, -2); rp.gravity = Gravity.CENTER_HORIZONTAL; rp.topMargin = ui.dp(2);
            sheet.footer.addView(remove, rp);
        }
        return sheet;
    }
    private static TextView caption(Ui ui, String words) {
        TextView t = ui.text(words, FOOTNOTE, 650, MUTED); t.setPadding(ui.dp(4), ui.dp(10), 0, ui.dp(6)); return t;
    }
}
