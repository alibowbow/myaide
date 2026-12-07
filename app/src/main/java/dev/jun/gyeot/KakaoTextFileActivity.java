package dev.jun.gyeot;

import android.app.Activity;
import android.content.Intent;
import android.net.Uri;
import android.os.Bundle;
import android.text.Editable;
import android.text.TextWatcher;
import android.view.View;
import android.view.ViewGroup;
import android.view.WindowManager;
import android.widget.BaseAdapter;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.ListView;
import android.widget.TextView;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;

/** Search a text export explicitly picked by the user. All text and matches live only in this activity. */
public final class KakaoTextFileActivity extends Activity {
    private final ExecutorService worker = Executors.newSingleThreadExecutor();
    private Future<?> pending;
    private List<String> lines = List.of();
    private List<KakaoTextSearch.Hit> hits = List.of();
    private int generation;
    private Ui ui;
    private EditText term, range;
    private KakaoExportIndex index;
    private TextView status;
    private BaseAdapter adapter;
    private KakaoDeskLog log;
    private Uri source;
    private boolean ready, streaming, showingDates;
    private static final int CACHE_CHARS = 4_000_000;
    @Override protected void onCreate(Bundle state) {
        super.onCreate(state);
        getWindow().addFlags(WindowManager.LayoutParams.FLAG_SECURE);
        ui = new Ui(this); log = new KakaoDeskLog(this);
        var box = ui.column(); box.setBackgroundColor(Ui.BG);
        box.setOnApplyWindowInsetsListener((v, insets) -> {
            var bars = insets.getInsets(android.view.WindowInsets.Type.systemBars());
            int gap = ui.dp(12); v.setPadding(bars.left + gap, bars.top + gap, bars.right + gap, bars.bottom + gap); return insets;
        });
        var header = ui.row();
        header.addView(ui.text("대화 파일 검색", 19, 700, Ui.TEXT), new LinearLayout.LayoutParams(0,-2,1));
        header.addView(ui.chip("닫기", this::finish)); box.addView(header);
        term = ui.input("파일 전체에서 찾을 단어", 1, 200); term.setSingleLine(true);
        term.setText(state == null ? getIntent().getStringExtra("query") : state.getString("query"));
        ui.add(box, term, 4);
        range = ui.input("기간 · 2024 / 2024-05 / 2024-05-18", 1, 10); range.setSingleLine(true);
        range.setText(state == null ? getIntent().getStringExtra("period") : state.getString("period"));
        ui.add(box, range, 3);
        var periods = ui.row();
        periods.addView(ui.chip("연도 선택", () -> choosePeriod(0, null)), new LinearLayout.LayoutParams(0,-2,1));
        periods.addView(ui.chip("전체 기간", () -> range.setText("")), new LinearLayout.LayoutParams(0,-2,1));
        box.addView(periods);
        status = ui.label("텍스트 파일을 선택해 주세요.", 13, Ui.MUTED); ui.add(box, status, 4);
        var results = new ListView(this); results.setFastScrollEnabled(true);
        adapter = new BaseAdapter() {
            public int getCount() { return hits.size(); }
            public KakaoTextSearch.Hit getItem(int i) { return hits.get(i); }
            public long getItemId(int i) { return i; }
            public View getView(int i, View convert, ViewGroup parent) {
                TextView row = convert instanceof TextView t ? t : ui.label("", 15, Ui.TEXT);
                int pad = ui.dp(9); row.setPadding(pad, pad, pad, pad);
                var day = index.at(getItem(i).message().row());
                row.setText(showingDates && day != null ? day.toString() : (hits.size() - i) + ". " + (day == null ? "" : day + " · ") + getItem(i).excerpt()); return row;
            }
        };
        results.setAdapter(adapter); results.setOnItemClickListener((parent, v, i, id) -> {
            var hit = hits.get(i); int at = hit.message().row();
            if (showingDates) { range.setText(index.at(at).toString()); return; }
            if (!streaming) showContext(i, hit, lines.subList(Math.max(0, at - 2), Math.min(lines.size(), at + 3)));
            else {
                int ticket = generation;
                worker.submit(() -> {
                    List<String> nearby = new ArrayList<>();
                    int first = Math.max(0,at-2);
                    var point = index.checkpoints.floorEntry(first).getValue();
                    try (var reader = openAt(source, index.encoding, point.offset())) {
                        int n = point.row();
                        for (String line; n < at + 3 && (line = reader.next()) != null; n++) {
                            if (Thread.currentThread().isInterrupted()) return;
                            if (n >= at - 2) nearby.add(line);
                        }
                    } catch (Exception gone) { nearby.add(hit.message().text()); }
                    runOnUiThread(() -> { if (!isDestroyed() && generation == ticket) showContext(i, hit, nearby); });
                });
            }
        });
        box.addView(results, new LinearLayout.LayoutParams(-1,0,1));
        setContentView(box);
        TextWatcher watch = new TextWatcher() {
            public void beforeTextChanged(CharSequence s, int start, int count, int after) {}
            public void onTextChanged(CharSequence s, int start, int before, int count) { if (ready) search(); }
            public void afterTextChanged(Editable s) {}
        };
        term.addTextChangedListener(watch); range.addTextChangedListener(watch);
        if (state == null) {
            try { startActivityForResult(new Intent(Intent.ACTION_OPEN_DOCUMENT).addCategory(Intent.CATEGORY_OPENABLE).setType("text/*"), 7); }
            catch (android.content.ActivityNotFoundException unavailable) { status.setText("텍스트 파일을 고를 수 있는 앱이 없어요."); }
        }
        else if (state.getString("uri") != null) load(Uri.parse(state.getString("uri")));
    }
    private void showContext(int index, KakaoTextSearch.Hit hit, List<String> nearby) {
        TextView context = ui.label(String.join("\n\n", nearby), 15, Ui.TEXT);
        int pad = ui.dp(15); context.setPadding(pad,pad,pad,pad); context.setTextIsSelectable(true);
        var scroll = new android.widget.ScrollView(this); scroll.addView(context);
        Ui.dialog(this).setTitle((hits.size() - index) + "번째 · " + (hit.message().row() + 1) + "줄")
            .setView(scroll).setPositiveButton("닫기", null).show();
    }
    private KakaoExportIndex.Reader openAt(Uri uri, java.nio.charset.Charset encoding, long offset) throws java.io.IOException {
        return new KakaoExportIndex.Reader(getContentResolver().openInputStream(uri), encoding, offset);
    }
    private void choosePeriod(int depth, String prefix) {
        if (!ready) return;
        var dates = new java.util.TreeSet<String>(java.util.Comparator.reverseOrder());
        for (var span : index.sections) {
            String day = span.date().toString();
            if (prefix == null || day.startsWith(prefix + "-")) dates.add(day.substring(0,depth == 0 ? 4 : depth == 1 ? 7 : 10));
        }
        if (dates.isEmpty()) { status.setText("이 파일에서 카톡 날짜 표시를 찾지 못했어요."); return; }
        var options = new ArrayList<String>();
        if (prefix != null) options.add(prefix + " 전체");
        options.addAll(dates);
        ui.menu(depth == 0 ? "연도 선택" : depth == 1 ? "연도 전체 또는 월" : "월 전체 또는 날짜")
            .items(options.toArray(new String[0]), i -> {
                if (prefix != null && i == 0) range.setText(prefix);
                else if (depth == 2) range.setText(options.get(i));
                else choosePeriod(depth + 1, options.get(i));
            }).show(range);
    }
    @Override protected void onActivityResult(int code, int result, Intent data) {
        super.onActivityResult(code, result, data); if (code != 7) return;
        if (result != RESULT_OK || data == null || data.getData() == null) { finish(); return; }
        load(data.getData());
    }
    @Override protected void onSaveInstanceState(Bundle state) {
        super.onSaveInstanceState(state); state.putString("query", term.getText().toString()); state.putString("period", range.getText().toString());
        if (source != null) state.putString("uri", source.toString());
    }
    private void load(Uri uri) {
        source = uri; status.setText("선택한 대화를 읽고 있어요…");
        worker.submit(() -> {
            List<String> read = new ArrayList<>();
            boolean large = false; var dates = new KakaoExportIndex();
            try (var reader = openAt(uri,null,0)) {
                int chars = 0, row = 0; dates.encoding = reader.encoding;
                for (;;) {
                    if (Thread.currentThread().isInterrupted()) return;
                    long offset = reader.offset; String line = reader.next(); if (line == null) break;
                    dates.row(row++,offset,line);
                    if (!large) {
                        chars += line.length()+1;
                        if (chars > CACHE_CHARS || row > 100_000) { large = true; read.clear(); }
                        else read.add(line);
                    }
                }
                dates.finish(row,reader.offset);
            } catch (Exception error) {
                runOnUiThread(() -> { if (!isDestroyed()) status.setText("선택한 파일을 읽지 못했어요."); }); return;
            }
            boolean useStream = large;
            runOnUiThread(() -> { if (!isDestroyed()) { index = dates; streaming = useStream; lines = read; ready = true; search(); } });
        });
    }
    private void search() {
        int ticket = ++generation; String query = term.getText().toString().strip();
        if (pending != null) pending.cancel(true);
        hits = List.of(); showingDates=false; adapter.notifyDataSetChanged();
        KakaoPeriod period;
        try { period = KakaoPeriod.parse(range.getText().toString()); }
        catch (IllegalArgumentException invalid) { status.setText(invalid.getMessage()); return; }
        var spans = index.range(period);
        int lineCount = spans.stream().mapToInt(s -> s.end().row()-s.first().row()).sum();
        String scope = period == null ? "전체" : period.label();
        if (period != null && index.sections.isEmpty()) { status.setText("이 파일에서 카톡 날짜 표시를 찾지 못했어요."); return; }
        if (spans.isEmpty()) { status.setText(scope + " · 대화가 없어요."); return; }
        if (query.isBlank() && period == null) { status.setText("대화 " + lineCount + "줄 · 검색어나 기간을 선택해 주세요."); return; }
        if (query.isEmpty() && period != null && !period.first().equals(period.last())) {
            var days = new java.util.TreeMap<java.time.LocalDate,Integer>(java.util.Comparator.reverseOrder());
            for (var section : index.sections) if (period.contains(section.date())) days.putIfAbsent(section.date(),section.first().row());
            showingDates = true;
            hits = days.entrySet().stream().map(e -> new KakaoTextSearch.Hit(
                new dev.jun.gyeot.core.KakaoChatPreview.Message(e.getValue(),e.getKey().toString()),0,0)).toList();
            adapter.notifyDataSetChanged(); status.setText(scope + " · 대화가 있는 날짜 " + hits.size()+"일"); return;
        }
        status.setText(scope + " 대화에서 찾고 있어요…");
        long began = android.os.SystemClock.elapsedRealtime();
        pending = worker.submit(() -> {
            var matcher = query.isEmpty() ? null : new KakaoTextSearch(query);
            List<KakaoTextSearch.Hit> found = new ArrayList<>();
            try {
                for (var segment : spans) {
                    if (Thread.currentThread().isInterrupted()) return;
                    try (var reader = streaming ? openAt(source,index.encoding,segment.first().offset()) : null) {
                        for (int row = segment.first().row(); row < segment.end().row(); row++) {
                            if (Thread.currentThread().isInterrupted()) return;
                            String line = reader == null ? lines.get(row) : reader.next();
                            if (line == null) throw new java.io.IOException();
                            if (line.isBlank()) continue;
                            var msg = new dev.jun.gyeot.core.KakaoChatPreview.Message(row,line);
                            if (matcher == null) found.add(new KakaoTextSearch.Hit(msg,0,0));
                            else {
                                int start = found.size(); matcher.appendNewestFirst(msg,found);
                                java.util.Collections.reverse(found.subList(start,found.size()));
                            }
                        }
                    }
                }
            } catch (Exception error) {
                runOnUiThread(() -> { if (generation == ticket && !isDestroyed()) status.setText("선택한 기간을 읽지 못했어요."); }); return;
            }
            java.util.Collections.reverse(found);
            runOnUiThread(() -> {
                if (ticket != generation || isDestroyed()) return;
                hits = found; adapter.notifyDataSetChanged(); status.setText(scope + " " + lineCount + "줄 · " + (query.isEmpty() ? "표시 " : "일치 ") + hits.size() + "곳");
                log.record(KakaoDeskLog.Action.FILE_SEARCH, KakaoDeskLog.State.DONE, hits.size(), -1, began);
            });
        });
    }
    @Override protected void onDestroy() { generation++; worker.shutdownNow(); super.onDestroy(); }
}
