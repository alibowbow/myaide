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
import android.view.View;
import android.widget.Button;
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
 * the home screen, its satellite, the voice pill): the answer with its links (no list of sources under it), a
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
                roomy(this, s);
                // Opening only reads (준, 2026-12-02: "단순 열람을 위해 팝업을 열어도 서치가 시작돼서 내가 원할때 조사 가능하게"):
                // a run that goes on is followed; otherwise the last result, and 찾기 · 다시 찾기 searches.
                if (going != null) follow(ui, s, id, p, run, going.state(), going.job());
                else fill(this, ui, s, p, run, () -> search(ui, s, id));
                s.setOnDismissListener(d -> finish());
                sheet = s; s.show();
            });
        }, "gyeot-agent-result").start();
    }
    /**
     * 찾기 · 다시 찾기: the preset runs (one run: a second tap while it goes follows it) and this sheet follows it in place; one
     * that ends at once (its AI not connected) shows its result here. Off the main thread for the prefs.
     */
    private void search(Ui ui, Ui.Sheet s, String id) {
        Context app = getApplicationContext();
        s.primary.setEnabled(false);
        new Thread(() -> {
            String say;
            try { say = AgentRunner.start(app, id); }
            catch (RuntimeException failed) {
                // It could not start (its store, its prefs): said, and the button back with the result kept (never left greyed out).
                say = "찾기를 시작하지 못했어요. 다시 눌러 줘.";
            }
            AgentRunner.Live going = AgentRunner.going(id);
            AgentPresets.Preset p; JSONObject run;
            try { p = AgentPresets.find(AgentRunner.presets(app), id); run = AgentRunner.result(app, id); }
            catch (RuntimeException unreadable) { p = null; run = null; }
            String said = say; AgentPresets.Preset kept = p; JSONObject result = run;
            main.post(() -> {
                if (isFinishing() || isDestroyed()) return;
                if (!said.isEmpty()) Toast.makeText(app, said, Toast.LENGTH_SHORT).show();
                if (going != null) follow(ui, s, id, kept, result, going.state(), going.job());
                else fill(this, ui, s, kept, result, () -> search(ui, s, id));
            });
        }, "gyeot-agent-search").start();
    }
    /**
     * A little bigger on a wide window (준, 2026-12-02: "바탕화면 에이전트 창 약간 더 키우고"): on an unfolded Fold the sheet
     * was 480dp at most; from 600dp it takes the window less 96dp, up to 580dp, and 88% of the height. A phone's is as before.
     */
    static void roomy(Activity a, Ui.Sheet s) {
        if (a.getResources().getConfiguration().screenWidthDp < 600) return;
        s.widest = WIDE; s.sides = 96; s.tallest = 0.88f;
    }
    /** An item's meta line: a finger's height (dp), its words drawn small in the middle. */
    static final int META = 32;
    /** The sheet's widest on a wide window (dp). */
    static final int WIDE = 580;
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
        actions(ui, s);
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
                            fill(AgentActivity.this, ui, s, kept == null ? p : kept, run, () -> search(ui, s, id));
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
                    if (!text.isBlank()) answer(AgentActivity.this, ui, answer, text, live.started);
                    else if (good(last) != null) lastResult(AgentActivity.this, ui, answer, good(last));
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
        LinearLayout actions = actions(ui, sheet);
        sheet.heading.setText(name(p, run));
        boolean ok = run != null && run.optBoolean("ok"), failed = run != null && !ok && !run.optString("error").isEmpty();
        // What can be read and copied: this result, or when it failed, the one before it (review: a failed 다시 찾기 wiped it).
        JSONObject readable = good(run);
        long cut = run == null ? 0 : run.optLong("cut");
        int hours = run != null && run.has("hours") ? run.optInt("hours") : p == null ? 0 : p.hours();
        String window = hours > 0 ? " · 최근 " + hours + "시간" : "";
        // When it was found and how long ago first: what one opens it to read (준: "단순 열람").
        long found = run == null ? 0 : run.optLong("at");
        String age = dev.jun.gyeot.core.AgentItems.age(found, System.currentTimeMillis()), ago = age.isEmpty() ? "" : " · " + age;
        // Kept from runs before while still in the window (core/AgentMerge): how many are new and how many from before, kept
        // on one line when the subtitle wraps (no break inside "새 5 · 이전 6").
        String counts = ok && run.optInt("carried") > 0 ? " · 새\u00a0" + run.optInt("fresh") + "\u00a0·\u00a0이전\u00a0" + run.optInt("carried") : "";
        String sub = ok ? when(found) + ago + " · " + run.optString("by", "") + window + counts : failed ? when(found) + ago + " · 찾지 못했어요"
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
            answer(a, ui, sheet.body, run.optString("text"), run.optLong("started", run.optLong("at")));
            // No list of every page searched under the answer (준, 2026-11-30: "하단에 이 출처표시 없애자"): each item already
            // links its own source in the text; the full list stays in the kept result (copy, the notification).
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
            if (readable != null) {
                LinearLayout before = ui.column(); before.setPadding(0, ui.dp(12), 0, 0);
                lastResult(a, ui, before, readable);
                sheet.body.addView(before, new LinearLayout.LayoutParams(-1, -2));
            }
        } else if (cut <= 0) {
            TextView none = ui.text("아직 찾은 결과가 없어요. 찾기를 누르면 시작해요.", SUBHEAD, 450, MUTED); none.setPadding(ui.dp(4), ui.dp(4), ui.dp(4), ui.dp(4));
            sheet.body.addView(none);
        }
        sheet.primary.setEnabled(true);
        sheet.primary.setText(run == null ? "찾기" : "다시 찾기");
        // Searching is this button's alone (opening the sheet never searches); the sheet stays and follows it.
        sheet.primary.setOnClickListener(v -> { if (again != null) again.run(); else sheet.dismiss(); });
        if (readable != null) {
            // 복사 beside it (준, 2026-12-02: "출처랑 마크다운 자동 제거해서 텍스트로 복사하는 버튼"): the answer as plain text.
            TextView copy = pill(a, ui, "복사", R.drawable.ic_copy, () -> copyPlain(a, readable.optString("text")));
            copy.setContentDescription("텍스트로 복사");
            LinearLayout.LayoutParams cp = new LinearLayout.LayoutParams(-2, ui.dp(40)); cp.rightMargin = ui.dp(8);
            actions.addView(copy, 0, cp);
        }
    }

    /** The result that can be read: run itself when it found something, else the one before it a failed run carried ("last"). */
    static JSONObject good(JSONObject run) {
        if (run == null) return null;
        if (run.optBoolean("ok")) return run;
        JSONObject last = run.optJSONObject("last");
        return last != null && !last.optString("text").isBlank() ? last : null;
    }
    /** The result before, dimmed under "지난 결과 · 12월 2일 15:05" (while a run goes on, or under what failed). */
    private static void lastResult(Activity a, Ui ui, LinearLayout into, JSONObject last) {
        TextView head = ui.text("지난 결과 · " + when(last.optLong("at")), FOOTNOTE, 650, MUTED); head.setPadding(ui.dp(4), ui.dp(4), 0, ui.dp(6)); head.setAccessibilityHeading(true);
        into.addView(head);
        LinearLayout before = ui.column(); before.setAlpha(0.55f);
        answer(a, ui, before, last.optString("text"), last.optLong("started", last.optLong("at")));
        into.addView(before, new LinearLayout.LayoutParams(-1, -2));
    }

    // ── laid out to read ────────────────────────────────────────
    /**
     * The answer as items easy to scan (준, 2026-12-02: "디자인을 가독성 좀 좋게 해줘": each bullet was one dense run): above each
     * item's words a quiet line with when it came out ("15:03") and its source (@handle, the site: a tap opens it), its
     * citations as small marks at that line's end; the words below at a comfortable size and leading, links in the accent
     * without an underline; room and a hairline between items. Headings and paragraphs around them as written (RichAnswer).
     */
    static void answer(Activity a, Ui ui, LinearLayout into, String text, long ranAt) {
        RichAnswer.Host host = host(a);
        boolean first = true;
        for (dev.jun.gyeot.core.AgentItems.Part part : dev.jun.gyeot.core.AgentItems.parts(text, ranAt)) {
            if (!part.isItem()) {
                TextView prose = read(RichAnswer.prose(ui, part.prose(), host));
                LinearLayout.LayoutParams pp = new LinearLayout.LayoutParams(-1, -2); pp.topMargin = first ? 0 : ui.dp(12); pp.bottomMargin = ui.dp(4);
                into.addView(prose, pp); first = false; continue;
            }
            dev.jun.gyeot.core.AgentItems.Item item = part.item();
            if (!first) {
                View rule = new View(a); rule.setBackgroundColor(SEPARATOR);
                // The meta line below is 32dp for the finger, its words in the middle: the room above them is partly its own.
                LinearLayout.LayoutParams rp = new LinearLayout.LayoutParams(-1, Math.max(1, ui.dp(1) / 2)); rp.topMargin = ui.dp(14); rp.bottomMargin = ui.dp(7);
                into.addView(rule, rp);
            }
            first = false;
            LinearLayout one = ui.column(); one.setPadding(ui.dp(4), 0, ui.dp(4), 0);
            boolean meta = !item.time().isEmpty() || !item.source().isEmpty() || !item.cites().isEmpty();
            if (meta) {
                // 32dp tall for the finger (the source and each mark take its whole height), drawn as small as before.
                LinearLayout line = ui.row(); line.setGravity(Gravity.CENTER_VERTICAL); line.setMinimumHeight(ui.dp(META));
                if (!item.time().isEmpty()) {
                    TextView time = ui.text(item.time(), FOOTNOTE, 600, MUTED); time.setFontFeatureSettings("tnum"); time.setSingleLine(true);
                    // TalkBack: when, in words, not a bare number and a dot as stops of their own.
                    time.setContentDescription(item.time() + "에 나온 소식");
                    line.addView(time);
                }
                if (!item.source().isEmpty()) {
                    if (!item.time().isEmpty()) {
                        TextView dot = ui.text("·", FOOTNOTE, 600, MUTED); dot.setPadding(ui.dp(6), 0, 0, 0);
                        dot.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO); line.addView(dot);
                    }
                    TextView source = ui.text(item.source(), FOOTNOTE, 600, item.sourceUrl().isEmpty() ? MUTED : ACCENT);
                    source.setSingleLine(true); source.setEllipsize(android.text.TextUtils.TruncateAt.END); source.setGravity(Gravity.CENTER_VERTICAL);
                    source.setPadding(ui.dp(6), 0, ui.dp(8), 0);
                    if (!item.sourceUrl().isEmpty()) {
                        source.setOnClickListener(v -> open(a, item.sourceUrl())); source.setContentDescription(item.source() + " 출처 열기");
                        Ui.pressable(source, true);
                    }
                    line.addView(source, new LinearLayout.LayoutParams(-2, ui.dp(META), 0));
                }
                line.addView(new View(a), new LinearLayout.LayoutParams(0, 1, 1));
                for (String[] cite : item.cites()) {
                    // A small mark (18dp) in a 32dp-square target: [1][2][3] side by side are each a finger wide.
                    android.widget.FrameLayout target = new android.widget.FrameLayout(a);
                    TextView mark = ui.text(cite[0], 11, 600, MUTED); mark.setGravity(Gravity.CENTER); mark.setBackground(ui.shape(FILL, PILL));
                    mark.setPadding(ui.dp(6), 0, ui.dp(6), 0); mark.setMinWidth(ui.dp(20)); mark.setIncludeFontPadding(false);
                    mark.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
                    target.addView(mark, new android.widget.FrameLayout.LayoutParams(-2, ui.dp(18), Gravity.CENTER));
                    target.setMinimumWidth(ui.dp(META)); target.setContentDescription("출처 " + cite[0] + " 열기");
                    target.setOnClickListener(v -> open(a, cite[1])); Ui.pressable(target, true);
                    line.addView(target, new LinearLayout.LayoutParams(-2, ui.dp(META)));
                }
                one.addView(line, new LinearLayout.LayoutParams(-1, -2));
            }
            if (!item.body().isBlank()) {
                TextView words = read(RichAnswer.prose(ui, item.body(), host, true));
                LinearLayout.LayoutParams wp = new LinearLayout.LayoutParams(-1, -2); wp.topMargin = 0;
                one.addView(words, wp);
            }
            into.addView(one, new LinearLayout.LayoutParams(-1, -2));
        }
    }
    /**
     * Words to read: lines 1.45 times the letters' size whatever the phone's font (prose for a chat adds 0.42em to the font's
     * own line: on the Fold the lines stood almost two letters apart), links in the accent without an underline.
     */
    private static TextView read(TextView words) {
        words.setLineHeight(Math.round(words.getTextSize() * 1.45f));
        if (words.getText() instanceof android.text.Spannable spans) {
            for (android.text.style.URLSpan link : spans.getSpans(0, spans.length(), android.text.style.URLSpan.class)) {
                int start = spans.getSpanStart(link), end = spans.getSpanEnd(link), flags = spans.getSpanFlags(link);
                spans.removeSpan(link);
                spans.setSpan(new android.text.style.URLSpan(link.getURL()) {
                    @Override public void updateDrawState(android.text.TextPaint paint) { paint.setColor(ACCENT); paint.setUnderlineText(false); }
                }, start, end, flags);
            }
        }
        return words;
    }
    /** A small capsule button (40dp), an icon before its words. */
    private static TextView pill(Activity a, Ui ui, String words, int icon, Runnable action) {
        TextView b = ui.text(words, CALLOUT, 600, TEXT); b.setGravity(Gravity.CENTER); b.setBackground(ui.shape(FILL, PILL));
        b.setPadding(ui.dp(14), 0, ui.dp(16), 0); b.setSingleLine(true);
        android.graphics.drawable.Drawable glyph = a.getDrawable(icon);
        if (glyph != null) { glyph = glyph.mutate(); glyph.setTint(TEXT); glyph.setBounds(0, 0, ui.dp(16), ui.dp(16)); b.setCompoundDrawables(glyph, null, null, null); b.setCompoundDrawablePadding(ui.dp(6)); }
        b.setOnClickListener(v -> action.run()); Ui.pressable(b, false);
        return b;
    }
    /**
     * The footer as one short row at its end (CLAUDE.md: no full-width bars): the main button as a 40dp capsule, and room for 복사
     * before it. Made once; what was there besides the main button goes each time (the row is returned to add to).
     */
    static LinearLayout actions(Ui ui, Ui.Sheet sheet) {
        Button primary = sheet.primary;
        LinearLayout row;
        if (primary.getParent() instanceof LinearLayout parent && parent != sheet.footer) row = parent;
        else {
            row = ui.row(); row.setGravity(Gravity.END | Gravity.CENTER_VERTICAL);
            sheet.footer.removeView(primary);
            primary.setBackground(ui.shape(ACCENT, PILL)); primary.setMinHeight(ui.dp(40)); primary.setMinimumHeight(ui.dp(40)); primary.setMinWidth(0); primary.setMinimumWidth(0);
            primary.setPadding(ui.dp(20), 0, ui.dp(20), 0); primary.setTextSize(CALLOUT);
            row.addView(primary, new LinearLayout.LayoutParams(-2, ui.dp(40)));
            sheet.footer.addView(row, new LinearLayout.LayoutParams(-1, -2));
        }
        for (int i = row.getChildCount() - 1; i >= 0; i--) if (row.getChildAt(i) != primary) row.removeViewAt(i);
        for (int i = sheet.footer.getChildCount() - 1; i >= 0; i--) if (sheet.footer.getChildAt(i) != row) sheet.footer.removeViewAt(i);
        return row;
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
    /** 복사: the answer as plain text (core/PlainCopy: no Markdown, citations, addresses or list of sources). */
    static void copyPlain(Context c, String markdown) {
        ClipboardManager clipboard = c.getSystemService(ClipboardManager.class);
        if (clipboard == null) return;
        String plain = dev.jun.gyeot.core.PlainCopy.of(markdown);
        if (plain.isBlank()) { Toast.makeText(c, "복사할 글이 없어요", Toast.LENGTH_SHORT).show(); return; }
        clipboard.setPrimaryClip(ClipData.newPlainText("에이전트", plain));
        Toast.makeText(c, "텍스트로 복사했어요", Toast.LENGTH_SHORT).show();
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
        Ui.Sheet sheet = ui.selectionSheet("에이전트 바로가기", "누르면 지난 결과가 열려요 · 찾기로 새로 찾아요");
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
        Ui.Sheet sheet = ui.selectionSheet(p == null ? "새 에이전트" : "에이전트 편집", "찾기를 누르면 이 일을 시켜요");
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
