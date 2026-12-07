package dev.jun.gyeot;

import android.app.Activity;
import android.app.AlertDialog;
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
import java.io.BufferedReader;
import java.io.InputStreamReader;
import java.io.PushbackInputStream;
import java.nio.charset.Charset;
import java.nio.charset.StandardCharsets;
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
    private EditText term;
    private TextView status;
    private BaseAdapter adapter;
    private KakaoDeskLog log;
    private Uri source;
    private boolean ready, streaming;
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
        ui.add(box, term, 4); status = ui.label("텍스트 파일을 선택해 주세요.", 13, Ui.MUTED); ui.add(box, status, 4);
        var results = new ListView(this); results.setFastScrollEnabled(true);
        adapter = new BaseAdapter() {
            public int getCount() { return hits.size(); }
            public KakaoTextSearch.Hit getItem(int i) { return hits.get(i); }
            public long getItemId(int i) { return i; }
            public View getView(int i, View convert, ViewGroup parent) {
                TextView row = convert instanceof TextView t ? t : ui.label("", 15, Ui.TEXT);
                int pad = ui.dp(9); row.setPadding(pad, pad, pad, pad);
                row.setText((hits.size() - i) + ". " + getItem(i).excerpt()); return row;
            }
        };
        results.setAdapter(adapter); results.setOnItemClickListener((parent, v, i, id) -> {
            var hit = hits.get(i); int at = hit.message().row();
            if (!streaming) showContext(i, hit, lines.subList(Math.max(0, at - 2), Math.min(lines.size(), at + 3)));
            else {
                int ticket = generation;
                worker.submit(() -> {
                    List<String> nearby = new ArrayList<>();
                    try (var reader = openText(source)) {
                        int n = 0;
                        for (String line; n < at + 3 && (line = reader.readLine()) != null; n++) {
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
        term.addTextChangedListener(new TextWatcher() {
            public void beforeTextChanged(CharSequence s, int start, int count, int after) {}
            public void onTextChanged(CharSequence s, int start, int before, int count) { if (ready) search(); }
            public void afterTextChanged(Editable s) {}
        });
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
        new AlertDialog.Builder(this).setTitle((hits.size() - index) + "번째 · " + (hit.message().row() + 1) + "줄")
            .setView(scroll).setPositiveButton("닫기", null).show();
    }
    private BufferedReader openText(Uri uri) throws java.io.IOException {
        var input = getContentResolver().openInputStream(uri);
        if (input == null) throw new java.io.IOException();
        var stream = new PushbackInputStream(input, 3);
        try {
            byte[] bom = stream.readNBytes(3); int skip = 0; Charset encoding = StandardCharsets.UTF_8;
            if (bom.length >= 2 && bom[0] == (byte)0xff && bom[1] == (byte)0xfe) { encoding = StandardCharsets.UTF_16LE; skip = 2; }
            else if (bom.length >= 2 && bom[0] == (byte)0xfe && bom[1] == (byte)0xff) { encoding = StandardCharsets.UTF_16BE; skip = 2; }
            else if (bom.length == 3 && bom[0] == (byte)0xef && bom[1] == (byte)0xbb && bom[2] == (byte)0xbf) skip = 3;
            stream.unread(bom, skip, bom.length - skip);
            return new BufferedReader(new InputStreamReader(stream, encoding));
        } catch (java.io.IOException error) { stream.close(); throw error; }
    }
    @Override protected void onActivityResult(int code, int result, Intent data) {
        super.onActivityResult(code, result, data); if (code != 7) return;
        if (result != RESULT_OK || data == null || data.getData() == null) { finish(); return; }
        load(data.getData());
    }
    @Override protected void onSaveInstanceState(Bundle state) {
        super.onSaveInstanceState(state); state.putString("query", term.getText().toString());
        if (source != null) state.putString("uri", source.toString());
    }
    private void load(Uri uri) {
        source = uri; status.setText("선택한 대화를 읽고 있어요…");
        worker.submit(() -> {
            List<String> read = new ArrayList<>();
            boolean large = false;
            try (var reader = openText(uri)) {
                int chars = 0;
                for (String line; (line = reader.readLine()) != null;) {
                    if (Thread.currentThread().isInterrupted()) return;
                    chars += line.length() + 1;
                    if (chars > CACHE_CHARS || read.size() >= 100_000) { large = true; read.clear(); break; }
                    read.add(line);
                }
            } catch (Exception error) {
                runOnUiThread(() -> { if (!isDestroyed()) status.setText("선택한 파일을 읽지 못했어요."); }); return;
            }
            boolean useStream = large;
            runOnUiThread(() -> { if (!isDestroyed()) { streaming = useStream; lines = read; ready = true; search(); } });
        });
    }
    private void search() {
        int ticket = ++generation; String query = term.getText().toString().strip();
        if (pending != null) pending.cancel(true);
        hits = List.of(); adapter.notifyDataSetChanged();
        if (query.isEmpty()) { status.setText(streaming ? "파일 전체에서 찾을 검색어를 입력해 주세요." : "대화 " + lines.size() + "줄 · 검색어를 입력해 주세요."); return; }
        status.setText("파일 전체에서 찾고 있어요…");
        long began = android.os.SystemClock.elapsedRealtime();
        pending = worker.submit(() -> {
            var matcher = new KakaoTextSearch(query);
            List<KakaoTextSearch.Hit> found;
            int total = 0;
            if (streaming) {
                found = new ArrayList<>();
                try (var reader = openText(source)) {
                    for (String line; (line = reader.readLine()) != null; total++) {
                        if (Thread.currentThread().isInterrupted()) return;
                        int start = found.size();
                        matcher.appendNewestFirst(new dev.jun.gyeot.core.KakaoChatPreview.Message(total, line), found);
                        java.util.Collections.reverse(found.subList(start, found.size()));
                    }
                } catch (Exception error) {
                    runOnUiThread(() -> { if (generation == ticket && !isDestroyed()) status.setText("텍스트 파일을 다시 읽지 못했어요."); }); return;
                }
                java.util.Collections.reverse(found);
            } else { found = matcher.fromLines(lines); total = lines.size(); }
            int lineCount = total;
            runOnUiThread(() -> {
                if (ticket != generation || isDestroyed()) return;
                hits = found; adapter.notifyDataSetChanged(); status.setText("전체 " + lineCount + "줄 · 일치 " + hits.size() + "곳");
                log.record(KakaoDeskLog.Action.FILE_SEARCH, KakaoDeskLog.State.DONE, hits.size(), -1, began);
            });
        });
    }
    @Override protected void onDestroy() { generation++; worker.shutdownNow(); super.onDestroy(); }
}
