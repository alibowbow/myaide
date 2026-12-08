package dev.jun.gyeot;

import android.app.Activity;
import android.content.Intent;
import android.net.Uri;
import android.widget.LinearLayout;
import android.widget.TextView;
import dev.jun.gyeot.core.OpenRouterCatalog;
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
        if (on) models(page);
        page.addView(ui.footer("OpenRouter는 디시전에만 써요: 크레딧이 드는 건 OpenRouter 디시전의 판단(설정 → 음성 대화 · 조작 → 디시전에서 골랐을 때)과 누른 유료 모델 테스트뿐이에요. 대화·추출 모델은 목록에서 보기만 하고 부르지 않아요. 목록은 키 없이 받아요."));
        page.addView(ui.footer("키는 이 기기에만 암호화해 두고 openrouter.ai에만 보내요. 앱이 저절로 쓰지 않아요. 크레딧 잔액과 결제는 OpenRouter에서 봐요."));
        return page;
    }

    /**
     * 모델 목록 (준, 2026-12-08: "새로운 모델 자동 발견", "자동 업데이트", "변경 이력"): OpenRouter's catalog as kept on the phone
     * (OpenRouterModels): how many and when, read again now, how often by itself, 신규 무료 모델 자동 평가, every model to browse
     * (search and a filter), what changed, and the 디시전 page.
     */
    private void models(LinearLayout page) {
        OpenRouterModels m = store.openrouterModels;
        page.addView(ui.sectionHeader("모델 목록"));
        LinearLayout group = ui.group();
        ui.addRow(group, ui.listRow(R.drawable.ic_refresh, Ui.INDIGO, m.syncing() ? "받는 중…" : "지금 새로 받기", DecisionCenterUi.syncLine(m), null, () -> { m.sync("직접"); redraw.run(); }), true);
        int[] hours = OpenRouterModels.HOURS; String[] labels = {"6시간마다", "12시간마다", "하루에 한 번", "끔"};
        int at = 0; for (int i = 0; i < hours.length; i++) if (hours[i] == m.hours()) at = i;
        ui.addRow(group, ui.choiceRow("자동 업데이트", "목록을 저절로 새로 받기", "네트워크가 있을 때 받아요 · 못 받으면 지난 목록 그대로", labels, at, i -> { m.hours(activity, hours[i]); redraw.run(); }), false);
        ui.addRow(group, ui.switchRow("새 무료 디시전 모델 자동 평가", "새로 나온 무료 디시전 모델을 이 폰 화면 10개로 한 번 시험해요 · 유료 모델은 직접 누를 때만",
            m.autoBench(), v -> { m.autoBench(v); redraw.run(); }), false);
        OpenRouterCatalog.Kept k = m.kept;
        int chat = 0, dec = 0, ext = 0, free = 0, image = 0;
        for (OpenRouterCatalog.Model x : k.models()) { if (x.gone()) continue; if (x.chat()) chat++; if (x.decision()) dec++; if (x.extraction()) ext++; if (x.free()) free++; if (x.takes("image")) image++; }
        if (!k.models().isEmpty()) ui.addRow(group, ui.listRow(0, 0, "모든 모델 보기", "대화 " + chat + " · 디시전 " + dec + " · 추출 " + ext + " · 그림 " + image + " · 무료 " + free, ui.chevron(), () -> browse(activity, ui, store)), true);
        if (!k.changes().isEmpty()) {
            OpenRouterCatalog.Change first = k.changes().get(0);
            LinearLayout changes = ui.listRow(0, 0, "바뀐 기록", when(first.at()) + " · " + first.said(), ui.chevron(), null);
            changes.setOnClickListener(v -> changes(changes)); Ui.pressable(changes, true);
            ui.addRow(group, changes, true);
        }
        ui.addRow(group, ui.listRow(0, 0, "디시전 모델 · 이 폰 결과", "OpenRouter 디시전이 쓰는 모델 · " + (m.pick().none() ? m.pick().why() : m.pickName()), ui.chevron(),
            () -> activity.startActivity(new Intent(activity, MainActivity.class).putExtra(MainActivity.SETTINGS_PAGE, DecisionCenterUi.PAGE).addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP | Intent.FLAG_ACTIVITY_REORDER_TO_FRONT))), false);
        page.addView(group);
    }
    private static String when(long at) {
        return java.time.format.DateTimeFormatter.ofPattern("M/d HH:mm").format(java.time.Instant.ofEpochMilli(at).atZone(java.time.ZoneId.systemDefault()));
    }
    /** The last changes, newest first, in a small card by the row. */
    private void changes(LinearLayout anchor) {
        Ui.Menu card = ui.menu("바뀐 기록", "목록을 받을 때마다 새 모델·가격·무료·별칭·제공 종료를 남겨요");
        java.util.List<OpenRouterCatalog.Change> all = store.openrouterModels.kept.changes();
        for (int i = 0; i < all.size() && i < 30; i++) { OpenRouterCatalog.Change c = all.get(i); card.item(when(c.at()) + " · " + c.said(), null); }
        card.show(anchor);
    }

    private static final String[] KINDS = {"전체", "대화", "디시전", "추출", "그림 읽기", "무료", "신규"};
    private static final String[] SORTS = {"새로운 순", "싼 순", "이름 순"};
    /** Every model in the kept catalog: a search line, a filter and an order, 40 at a time (each row says what is known of it). */
    static void browse(Activity activity, Ui ui, AppStore store) {
        OpenRouterCatalog.Kept k = store.openrouterModels.kept;
        Ui.Sheet sheet = ui.selectionSheet("OpenRouter 모델", k.models().size() + "개 · 저장된 목록");
        android.widget.EditText search = ui.input("이름·회사로 찾기", 1); search.setSingleLine(true);
        sheet.controls.addView(search);
        int[] kind = {0}, sort = {0}, shown = {40};
        LinearLayout pickRow = ui.listRow(0, 0, "보기 · 전체 · 새로운 순", null, ui.chevron(), null);
        LinearLayout list = ui.group();
        Runnable[] draw = {null};
        draw[0] = () -> {
            list.removeAllViews();
            String q = search.getText().toString().strip().toLowerCase(java.util.Locale.ROOT);
            long now = System.currentTimeMillis();
            java.util.List<OpenRouterCatalog.Model> out = new java.util.ArrayList<>();
            for (OpenRouterCatalog.Model x : k.models()) {
                if (!q.isEmpty() && !(x.id().toLowerCase(java.util.Locale.ROOT).contains(q) || x.name().toLowerCase(java.util.Locale.ROOT).contains(q))) continue;
                boolean ok = switch (kind[0]) {
                    case 1 -> x.chat(); case 2 -> x.decision(); case 3 -> x.extraction(); case 4 -> x.takes("image"); case 5 -> x.free();
                    case 6 -> OpenRouterCatalog.fresh(x, k.firstAt(), now);
                    default -> true;
                };
                if (ok) out.add(x);
            }
            java.util.Comparator<OpenRouterCatalog.Model> order = switch (sort[0]) {
                case 1 -> java.util.Comparator.comparingDouble((OpenRouterCatalog.Model x) -> { double v = OpenRouterCatalog.perCall(x, OpenRouterCatalog.CALL_TOKENS); return Double.isNaN(v) ? Double.MAX_VALUE : v; });
                case 2 -> java.util.Comparator.comparing((OpenRouterCatalog.Model x) -> x.name().toLowerCase(java.util.Locale.ROOT));
                default -> java.util.Comparator.comparingLong((OpenRouterCatalog.Model x) -> -x.created());
            };
            out.sort(java.util.Comparator.comparing(OpenRouterCatalog.Model::gone).thenComparing(order));
            ((Ui.ListRow) pickRow).parts.title().setText("보기 · " + KINDS[kind[0]] + " · " + SORTS[sort[0]] + " · " + out.size() + "개");
            int n = 0;
            for (OpenRouterCatalog.Model x : out) {
                if (n >= shown[0]) break;
                java.util.List<String> parts = new java.util.ArrayList<>();
                parts.add(OpenRouterCatalog.maker(x.id()));
                java.util.List<String> what = new java.util.ArrayList<>();
                if (x.chat()) what.add("대화"); if (x.decision()) what.add("디시전"); if (x.extraction()) what.add("추출");
                if (!what.isEmpty()) parts.add(String.join("·", what));
                parts.add(OpenRouterCatalog.price(x));
                if (x.context() > 0) parts.add(OpenRouterCatalog.tokens(x.context()));
                if (x.takes("image")) parts.add("그림");
                if (!Double.isNaN(x.decisionIndex())) parts.add("외부 지수 " + Math.round(x.decisionIndex() * 10) / 10.0);
                if (x.alias()) parts.add("별칭" + (x.aliasOf().isEmpty() ? "" : " → " + x.aliasOf()));
                if (!x.expires().isEmpty()) parts.add("종료 예정 " + x.expires());
                if (x.gone()) parts.add("제공 종료");
                ui.addRow(list, ui.listRow(0, 0, OpenRouterCatalog.shortName(x), String.join(" · ", parts), null, null), true);
                n++;
            }
            if (out.size() > shown[0]) ui.addRow(list, ui.listRow(0, 0, (out.size() - shown[0]) + "개 더 보기", null, ui.chevron(), () -> { shown[0] += 40; draw[0].run(); }), false);
        };
        pickRow.setOnClickListener(v -> {
            Ui.Menu card = ui.menu("보기");
            card.section("종류");
            for (int i = 0; i < KINDS.length; i++) { int at = i; card.choice(KINDS[i], kind[0] == i, () -> { kind[0] = at; shown[0] = 40; draw[0].run(); }); }
            card.section("순서");
            for (int i = 0; i < SORTS.length; i++) { int at = i; card.choice(SORTS[i], sort[0] == i, () -> { sort[0] = at; draw[0].run(); }); }
            card.show(pickRow);
        });
        Ui.pressable(pickRow, true);
        LinearLayout top = ui.group(); ui.addRow(top, pickRow, false);
        ui.add(sheet.body, top, 8);
        ui.add(sheet.body, list, 8);
        search.addTextChangedListener(new android.text.TextWatcher() {
            @Override public void beforeTextChanged(CharSequence s, int a, int b, int c) {}
            @Override public void onTextChanged(CharSequence s, int a, int b, int c) {}
            @Override public void afterTextChanged(android.text.Editable e) { shown[0] = 40; draw[0].run(); }
        });
        sheet.primary.setText("닫기"); sheet.primary.setOnClickListener(v -> sheet.dismiss());
        draw[0].run();
        sheet.show();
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
