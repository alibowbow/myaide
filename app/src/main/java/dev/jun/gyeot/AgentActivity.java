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
import dev.jun.gyeot.core.AgentLive;
import dev.jun.gyeot.core.AgentPresets;
import dev.jun.gyeot.core.BuddyJobs;
import dev.jun.gyeot.core.MainSearch;
import java.util.List;
import java.util.function.Consumer;
import org.json.JSONArray;
import org.json.JSONObject;
import static dev.jun.gyeot.Ui.*;

/**
 * 에이전트 바로가기's screens. A preset's result, see-through over whatever shows (its notification, its line and passing word on
 * the home screen, its satellite, the voice pill): the answer with its links, its sources as small rows that open the page, a
 * note when a search was left out, or what failed and when with its connection one tap away, and 다시 찾기. While its run goes
 * on (준, 2026-11-30: "에이전트 눌러도 검색중이라고만 뜨고 뉴스는 안 떠") the same sheet follows it: what the AI does now with
 * the query it searched, its searches so far, the time, and the answer as it is written (the last result under it until the
 * new one starts), 중지; when it ends, the result in its place. The list of presets and one preset's form (이름, 할 일, AI,
 * 최근 몇 시간) are shown in place on the home screen (presets, edit). Compact sheets (Ui.Sheet): rows of 44dp, the AI a
 * switcher at the end of its line. The kept result is read off the main thread; the run that goes on, from memory.
 */
public final class AgentActivity extends Activity {
    static final String PRESET = "preset";
    /** How often the sheet looks at a run that goes on (in memory: its words, its searches, the answer so far). */
    private static final long FOLLOW_MS = 400;
    private final Handler main = new Handler(Looper.getMainLooper());
    /** The sheet while it shows (tests). */
    Dialog sheet;
    private Runnable following;
    /** In front (resumed): a result that ends while it shows here was seen, so its passing word is not said again. */
    private boolean front;
    /** The job this sheet follows ("" for none): while it is in front, the run's end shows here (watching). */
    private String followed = "";
    /** The job a sheet in front follows now, "" for none: its end needs no notification, it shows in place. */
    private static volatile String watched = "";
    /** Whether a sheet in front follows this job (AgentRunner.told posts no notification for what is on screen). */
    static boolean watching(BuddyJobs.Job job) { return job != null && !job.id.isEmpty() && job.id.equals(watched); }
    private void watch() {
        if (front && !followed.isEmpty()) watched = followed;
        else if (!followed.isEmpty() && followed.equals(watched)) watched = "";
    }

    /**
     * A preset's result over whatever shows, always afresh: an older sheet left behind (a source opened, Home pressed) is
     * cleared, not brought back with its old result (it reads its preset once, in onCreate); a run that goes on is followed.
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
            // Whether it runs, before its result: a run that ends in between is followed to its end (its result is kept before
            // its job ends), never shown as the result before it.
            AgentRunner.Live going = AgentRunner.going(id);
            AgentPresets.Preset p = AgentPresets.find(AgentRunner.presets(app), id);
            JSONObject run = AgentRunner.result(app, id);
            main.post(() -> {
                if (isFinishing() || isDestroyed()) return;
                Ui ui = new Ui(this);
                Ui.Sheet s = ui.selectionSheet(name(p, run), "찾는 중");
                if (going != null) follow(ui, s, id, p, run, going.state(), going.job());
                else fill(this, ui, s, p, run, () -> again(app, id));
                s.setOnDismissListener(d -> finish());
                sheet = s; s.show();
            });
        }, "gyeot-agent-result").start();
    }
    private static void again(Context app, String id) {
        new Thread(() -> {
            String say = AgentRunner.start(app, id);
            Handler ui = new Handler(Looper.getMainLooper());
            // Searching again: the sheet that follows it, at once.
            if (say.isEmpty()) ui.post(() -> { try { app.startActivity(result(app, id)); } catch (RuntimeException none) { /* its line still shows it */ } });
            else ui.post(() -> Toast.makeText(app, say, Toast.LENGTH_SHORT).show());
        }, "gyeot-agent-again").start();
    }
    @Override protected void onResume() { super.onResume(); front = true; watch(); }
    @Override protected void onPause() { front = false; watch(); super.onPause(); }
    @Override public void finish() { super.finish(); overridePendingTransition(0, 0); }
    @Override protected void onDestroy() {
        front = false; watch();
        if (following != null) main.removeCallbacks(following);
        if (sheet != null) { sheet.setOnDismissListener(null); if (sheet.isShowing()) sheet.dismiss(); }
        super.onDestroy();
    }

    // ── a run that goes on ──────────────────────────────────────
    /**
     * Follows the preset's run in s: what its AI does now ("X 검색 중 · ‘코스피 외국인’"), its searches so far, how long it has
     * run, and the answer as it is written (until it starts, the last result, dimmed, under 지난 결과); 중지 stops it. When it
     * ends, the result takes its place, and its passing word is not said again (it was just seen).
     */
    private void follow(Ui ui, Ui.Sheet s, String id, AgentPresets.Preset p, JSONObject last, AgentLive live, BuddyJobs.Job job) {
        Context app = getApplicationContext();
        String engine = p == null ? "Grok · 웹·X 검색" : p.engineLabel();
        s.body.removeAllViews();
        LinearLayout status = ui.row(); status.setGravity(Gravity.CENTER_VERTICAL); status.setPadding(ui.dp(4), ui.dp(2), ui.dp(4), 0);
        android.view.View dot = new android.view.View(this); dot.setBackground(ui.shape(ACCENT, 4));
        LinearLayout.LayoutParams dp = new LinearLayout.LayoutParams(ui.dp(8), ui.dp(8)); dp.rightMargin = ui.dp(8); status.addView(dot, dp);
        ShimmerText now = new ShimmerText(this, MUTED, TEXT); now.setTextSize(SUBHEAD); now.setTypeface(Ui.weight(600)); now.setSingleLine(true); now.setEllipsize(android.text.TextUtils.TruncateAt.END);
        status.addView(now, new LinearLayout.LayoutParams(0, -2, 1));
        s.body.addView(status, new LinearLayout.LayoutParams(-1, -2));
        TextView tally = ui.text("", FOOTNOTE, 500, MUTED); tally.setPadding(ui.dp(20), ui.dp(2), ui.dp(4), 0);
        s.body.addView(tally, new LinearLayout.LayoutParams(-1, -2));
        LinearLayout answer = ui.column(); answer.setPadding(0, ui.dp(12), 0, 0);
        s.body.addView(answer, new LinearLayout.LayoutParams(-1, -2));
        s.primary.setText("중지"); s.primary.setEnabled(true);
        s.primary.setOnClickListener(v -> { if (BuddyJobs.stop(job.id)) { s.primary.setText("멈추는 중"); s.primary.setEnabled(false); } });
        // Its end shows here while this is in front (kept so after it ends: the result takes its place in this sheet).
        followed = job.id; watch();
        int[] drawn = {-1};
        Runnable step = new Runnable() {
            @Override public void run() {
                if (isFinishing() || isDestroyed()) return;
                if (AgentRunner.live(id) != live) {
                    // It ended: its result here, read off the main thread; its word was seen here.
                    following = null;
                    new Thread(() -> {
                        AgentPresets.Preset kept = AgentPresets.find(AgentRunner.presets(app), id);
                        JSONObject run = AgentRunner.result(app, id);
                        main.post(() -> {
                            if (isFinishing() || isDestroyed()) return;
                            fill(AgentActivity.this, ui, s, kept == null ? p : kept, run, () -> again(app, id));
                            if (front && s.isShowing()) BuddyJobs.claim(job);
                        });
                    }, "gyeot-agent-ended").start();
                    return;
                }
                long at = System.currentTimeMillis();
                s.subheading.setText(engine + " · 찾는 중 " + AgentLive.elapsed(at - live.started));
                String doing = live.now(); if (!doing.contentEquals(now.getText())) now.setText(doing);
                String counted = live.tally(); tally.setText(counted); tally.setVisibility(counted.isEmpty() ? android.view.View.GONE : android.view.View.VISIBLE);
                int version = live.version();
                if (version != drawn[0]) {
                    drawn[0] = version;
                    String text = live.text();
                    answer.removeAllViews();
                    if (!text.isBlank()) answer.addView(RichAnswer.prose(ui, text, host(AgentActivity.this)), new LinearLayout.LayoutParams(-1, -2));
                    else if (last != null && last.optBoolean("ok")) {
                        TextView head = ui.text("지난 결과 · " + when(last.optLong("at")), FOOTNOTE, 650, MUTED); head.setPadding(ui.dp(4), ui.dp(4), 0, ui.dp(6)); head.setAccessibilityHeading(true);
                        answer.addView(head);
                        TextView before = RichAnswer.prose(ui, last.optString("text"), host(AgentActivity.this)); before.setAlpha(0.55f);
                        answer.addView(before, new LinearLayout.LayoutParams(-1, -2));
                    }
                }
                main.postDelayed(this, FOLLOW_MS);
            }
        };
        following = step; step.run();
    }

    // ── the result ──────────────────────────────────────────────
    /** "11월 29일 15:04". */
    static String when(long ms) {
        if (ms <= 0) return "";
        java.time.ZonedDateTime t = java.time.Instant.ofEpochMilli(ms).atZone(AgentPresets.KST);
        return t.getMonthValue() + "월 " + t.getDayOfMonth() + "일 " + String.format(java.util.Locale.ROOT, "%02d:%02d", t.getHour(), t.getMinute());
    }
    private static String name(AgentPresets.Preset p, JSONObject run) {
        return run != null ? run.optString("name", p == null ? "에이전트" : p.name()) : p == null ? "에이전트" : p.name();
    }
    /**
     * A preset's result in sheet (what was there before goes): its answer and sources, or what failed and when, and above them
     * when a later run was cut short by the app's end (cut); again runs it once more (다시 찾기). p may be gone (its result shows
     * under its kept name); run may be null (nothing found yet: 찾기).
     */
    static void fill(Activity a, Ui ui, Ui.Sheet sheet, AgentPresets.Preset p, JSONObject run, Runnable again) {
        sheet.body.removeAllViews();
        for (int i = sheet.footer.getChildCount() - 1; i >= 0; i--) if (sheet.footer.getChildAt(i) != sheet.primary) sheet.footer.removeViewAt(i);
        sheet.heading.setText(name(p, run));
        boolean ok = run != null && run.optBoolean("ok"), failed = run != null && !ok && !run.optString("error").isEmpty();
        long cut = run == null ? 0 : run.optLong("cut");
        int hours = run != null && run.has("hours") ? run.optInt("hours") : p == null ? 0 : p.hours();
        String window = hours > 0 ? " · 최근 " + hours + "시간" : "";
        String sub = ok ? run.optString("by", "") + " · " + when(run.optLong("at")) + window : failed ? when(run.optLong("at")) + " · 찾지 못했어요"
            : cut > 0 ? when(cut) + " · 끝나지 못했어요" : "아직 찾은 적이 없어요";
        if (sheet.subheading != null) sheet.subheading.setText(sub);
        if (cut > 0) {
            // The app ended while it searched: said, never left as a run that seems to go on.
            TextView gone = ui.banner(AgentRunner.clock(cut, System.currentTimeMillis()) + "에 시작한 찾기는 앱이 닫혀서 끝나지 못했어요. 다시 찾기를 눌러 줘요.", ERROR);
            gone.setLineSpacing(ui.dp(2), 1);
            LinearLayout.LayoutParams gp = new LinearLayout.LayoutParams(-1, -2); gp.bottomMargin = ui.dp(ok || failed ? 12 : 0);
            sheet.body.addView(gone, gp);
        }
        if (ok) {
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
        } else if (failed) {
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
        } else if (cut <= 0) {
            TextView none = ui.text("아직 찾은 결과가 없어요. 찾기를 누르면 바로 시작해요.", SUBHEAD, 450, MUTED); none.setPadding(ui.dp(4), ui.dp(4), ui.dp(4), ui.dp(4));
            sheet.body.addView(none);
        }
        sheet.primary.setEnabled(true);
        sheet.primary.setText(run == null ? "찾기" : "다시 찾기");
        sheet.primary.setOnClickListener(v -> { sheet.dismiss(); if (again != null) again.run(); });
        if (ok) {
            TextView copy = ui.ghost("복사", () -> copy(a, run.optString("text")));
            LinearLayout.LayoutParams cp = new LinearLayout.LayoutParams(-2, -2); cp.gravity = Gravity.CENTER_HORIZONTAL; cp.topMargin = ui.dp(2);
            sheet.footer.addView(copy, cp);
        }
    }
    private static RichAnswer.Host host(Activity a) {
        return new RichAnswer.Host() {
            @Override public void copy(String text) { AgentActivity.copy(a, text); }
            @Override public void open(String url) { AgentActivity.open(a, url); }
            @Override public void expand(dev.jun.gyeot.core.RichBlocks.Block block) {}
            @Override public void menu(android.view.View at) {}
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
