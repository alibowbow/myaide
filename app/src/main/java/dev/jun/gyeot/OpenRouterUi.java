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
        // Which it is when OpenRouter 디시전 cannot be asked (2026-12-09, 준: "키 잘 작동하는데 왜 안된다그래?"): the key OpenRouter does
        // not know, a management key, or a key it knows that only the 디시전 refused; the key's last four to find it on OpenRouter.
        String title = !on ? "연결 안 됨" : o.rejected() ? (OpenRouterKey.MANAGEMENT.equals(o.rejectedWhy()) ? "관리용 키" : "키 거절됨") : o.decisionsDown() ? "연결됨 · 디시전 거절 중" : "연결됨";
        page.addView(ui.statusCard(R.drawable.ic_key, Ui.INDIGO, title,
            on ? OpenRouterKey.masked(o.key()) + label : "키 하나로 여러 회사의 모델을 쓰는 OpenRouter의 API 키를 넣어 둬요", null));
        if (on && !o.downWhy().isBlank()) {
            TextView down = ui.label(o.downWhy(), 13, Ui.TEXT); down.setPadding(ui.dp(16), ui.dp(10), ui.dp(16), 0); page.addView(down);
            String mine = OpenRouterKey.masked(o.key());
            TextView find = ui.quietRow("OpenRouter의 API Keys에서 " + (mine.isEmpty() ? "이" : mine) + " 키 찾아보기 ›", () -> open(activity, OpenRouterKey.KEYS));
            find.setPadding(ui.dp(16), ui.dp(4), ui.dp(16), 0); page.addView(find);
        }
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
            String said = o.reading ? "읽는 중…" : !o.why.isBlank() && !o.why.equals(o.downWhy()) ? o.why : money.isEmpty() ? "눌러서 읽어요" : OpenRouterKey.spendNote(info);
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
        ui.addRow(group, ui.switchRow("새 무료 디시전 모델 자동 평가", "새로 나온 무료 디시전 모델을 화면·작업별 문항·웹 단계(Mind2Web)로 시험해요 · 유료 모델은 직접 누를 때만",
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

    /** 모든 모델 보기's kinds (the switcher), its extra filters and its orders (the 보기 card). */
    static final String[] KINDS = {"전체", "디시전", "대화", "추출"};
    static final String[] FILTERS = {"모두", "무료", "그림 읽기", "신규"};
    static final String[] SORTS = {"새로운 순", "싼 순", "이름 순"};
    /** Up to this many models in a view, every company's card is open at first (the 디시전 view, about 47, and most searches). */
    static final int OPEN_UP_TO = 60;
    /** Rows an open card draws before its "N개 더 보기". */
    static final int PER_CARD = 40;
    /** The card of the models OpenRouter no longer lists (제공 종료): last, closed at first. */
    private static final String GONE = "\u0000gone";

    /**
     * Every model in the kept catalog (준, 2026-12-09: "모두보기를 일렬로 나열하지 말고 체계적으로 볼 수 있게 정리": 762 models in one
     * list, 40 at a time): a search line, the kind at the end of the count's line (전체 · 디시전 · 대화 · 추출), more filters and the
     * order in the 보기 card, and the models in one card per company (OpenRouterCatalog.makerLabel), the companies with the most
     * models first. A card's header opens and closes it; up to OPEN_UP_TO models every card starts open, more and they start
     * closed. Models OpenRouter no longer lists sit in one last card. Only open cards draw their rows, PER_CARD at a time.
     */
    static void browse(Activity activity, Ui ui, AppStore store) {
        OpenRouterCatalog.Kept k = store.openrouterModels.kept;
        Ui.Sheet sheet = ui.selectionSheet("OpenRouter 모델", k.models().size() + "개 · 저장된 목록");
        android.widget.EditText search = ui.input("이름·회사로 찾기", 1); search.setSingleLine(true);
        sheet.controls.addView(search);
        int[] kind = {0}, filter = {0}, sort = {0};
        java.util.Map<String, Boolean> toggled = new java.util.HashMap<>();
        java.util.Map<String, Integer> shown = new java.util.HashMap<>();
        Runnable[] draw = {null};
        // The count, with the kind at the end of its line.
        LinearLayout head = ui.row();
        android.widget.TextView count = ui.text("", Ui.FOOTNOTE, 550, Ui.MUTED);
        count.setPadding(ui.dp(4), 0, ui.dp(8), 0); count.setMaxLines(1); count.setEllipsize(android.text.TextUtils.TruncateAt.END);
        head.addView(count, new LinearLayout.LayoutParams(0, -2, 1));
        head.addView(ui.switcher(KINDS, 0, i -> { kind[0] = i; shown.clear(); draw[0].run(); }), new LinearLayout.LayoutParams(-2, -2));
        LinearLayout.LayoutParams hp = new LinearLayout.LayoutParams(-1, -2); hp.topMargin = ui.dp(8);
        sheet.controls.addView(head, hp);
        LinearLayout pickRow = ui.listRow(0, 0, "보기 · 모두 · 새로운 순", null, ui.chevron(), null);
        LinearLayout cards = ui.column();
        draw[0] = () -> {
            cards.removeAllViews();
            String q = search.getText().toString().strip().toLowerCase(java.util.Locale.ROOT);
            long now = System.currentTimeMillis();
            java.util.Map<String, java.util.List<OpenRouterCatalog.Model>> byMaker = new java.util.LinkedHashMap<>();
            java.util.List<OpenRouterCatalog.Model> gone = new java.util.ArrayList<>();
            for (OpenRouterCatalog.Model x : k.models()) {
                if (!q.isEmpty() && !(x.id().toLowerCase(java.util.Locale.ROOT).contains(q) || x.name().toLowerCase(java.util.Locale.ROOT).contains(q)
                    || OpenRouterCatalog.makerLabel(x).toLowerCase(java.util.Locale.ROOT).contains(q))) continue;
                boolean ok = switch (kind[0]) { case 1 -> x.decision(); case 2 -> x.chat(); case 3 -> x.extraction(); default -> true; };
                if (ok) ok = switch (filter[0]) {
                    case 1 -> x.free(); case 2 -> x.takes("image"); case 3 -> OpenRouterCatalog.fresh(x, k.firstAt(), now);
                    default -> true;
                };
                if (!ok) continue;
                if (x.gone()) { gone.add(x); continue; }
                String key = OpenRouterCatalog.maker(x.id()); if (key.isEmpty()) key = OpenRouterCatalog.makerLabel(x);
                byMaker.computeIfAbsent(key, z -> new java.util.ArrayList<>()).add(x);
            }
            java.util.Comparator<OpenRouterCatalog.Model> order = switch (sort[0]) {
                case 1 -> java.util.Comparator.comparingDouble((OpenRouterCatalog.Model x) -> { double v = OpenRouterCatalog.perCall(x, OpenRouterCatalog.CALL_TOKENS); return Double.isNaN(v) ? Double.MAX_VALUE : v; });
                case 2 -> java.util.Comparator.comparing((OpenRouterCatalog.Model x) -> x.name().toLowerCase(java.util.Locale.ROOT));
                default -> java.util.Comparator.comparingLong((OpenRouterCatalog.Model x) -> -x.created());
            };
            java.util.List<Card> list = new java.util.ArrayList<>();
            int total = 0;
            for (java.util.Map.Entry<String, java.util.List<OpenRouterCatalog.Model>> e : byMaker.entrySet()) {
                e.getValue().sort(order); total += e.getValue().size();
                list.add(new Card(e.getKey(), label(e.getValue()), e.getValue()));
            }
            list.sort(java.util.Comparator.comparingInt((Card c) -> -c.models().size()).thenComparing(c -> c.label().toLowerCase(java.util.Locale.ROOT)));
            boolean openAll = total + gone.size() <= OPEN_UP_TO;
            count.setText(total + "개 · 회사 " + list.size() + "곳");
            ((Ui.ListRow) pickRow).parts.title().setText("보기 · " + FILTERS[filter[0]] + " · " + SORTS[sort[0]]);
            if (list.isEmpty() && gone.isEmpty()) {
                android.widget.TextView none = ui.text("이 보기에 맞는 모델이 없어요", Ui.SUBHEAD, 450, Ui.MUTED);
                none.setPadding(ui.dp(16), ui.dp(12), ui.dp(16), ui.dp(12));
                cards.addView(none);
                return;
            }
            for (Card c : list) card(ui, cards, c, kind[0], filter[0], openAll, toggled, shown, draw[0]);
            if (!gone.isEmpty()) { gone.sort(order); card(ui, cards, new Card(GONE, "제공 종료 · 목록에서 빠진 모델", gone), kind[0], filter[0], false, toggled, shown, draw[0]); }
        };
        pickRow.setOnClickListener(v -> {
            Ui.Menu menu = ui.menu("보기");
            menu.section("거르기");
            for (int i = 0; i < FILTERS.length; i++) { int at = i; menu.choice(FILTERS[i], filter[0] == i, () -> { filter[0] = at; shown.clear(); draw[0].run(); }); }
            menu.section("순서");
            for (int i = 0; i < SORTS.length; i++) { int at = i; menu.choice(SORTS[i], sort[0] == i, () -> { sort[0] = at; draw[0].run(); }); }
            menu.show(pickRow);
        });
        Ui.pressable(pickRow, true);
        LinearLayout top = ui.group(); ui.addRow(top, pickRow, false);
        ui.add(sheet.body, top, 8);
        ui.add(sheet.body, cards, 8);
        search.addTextChangedListener(new android.text.TextWatcher() {
            @Override public void beforeTextChanged(CharSequence s, int a, int b, int c) {}
            @Override public void onTextChanged(CharSequence s, int a, int b, int c) {}
            @Override public void afterTextChanged(android.text.Editable e) { shown.clear(); draw[0].run(); }
        });
        sheet.primary.setText("닫기"); sheet.primary.setOnClickListener(v -> sheet.dismiss());
        draw[0].run();
        sheet.show();
    }
    /** One company's card on 모든 모델 보기: its key (the maker id, or GONE), the name shown and its models in order. */
    private record Card(String key, String label, java.util.List<OpenRouterCatalog.Model> models) {}
    /** The name most of a company's models give it ("Google: …"). */
    private static String label(java.util.List<OpenRouterCatalog.Model> models) {
        java.util.Map<String, Integer> seen = new java.util.HashMap<>();
        String best = ""; int most = 0;
        for (OpenRouterCatalog.Model m : models) {
            String l = OpenRouterCatalog.makerLabel(m); int n = seen.merge(l, 1, Integer::sum);
            if (n > most) { most = n; best = l; }
        }
        return best;
    }
    /** A company's card: the header (open or closed) and, open, its rows. */
    private static void card(Ui ui, LinearLayout cards, Card c, int kind, int filter, boolean openAll, java.util.Map<String, Boolean> toggled,
                             java.util.Map<String, Integer> shown, Runnable redraw) {
        boolean gone = GONE.equals(c.key());
        boolean open = toggled.getOrDefault(c.key(), openAll && !gone);
        int free = 0, image = 0, decision = 0;
        for (OpenRouterCatalog.Model m : c.models()) { if (m.free()) free++; if (m.takes("image")) image++; if (m.decision()) decision++; }
        java.util.List<String> parts = new java.util.ArrayList<>();
        parts.add(c.models().size() + "개");
        if (kind == 0 && decision > 0) parts.add("디시전 " + decision);
        if (filter != 1 && free > 0) parts.add("무료 " + free);
        if (filter != 2 && image > 0) parts.add("그림 " + image);
        String detail = String.join(" · ", parts);
        LinearLayout group = ui.group();
        android.widget.TextView chevron = ui.chevron();
        chevron.setRotation(open ? 90 : 0);
        LinearLayout header = ui.listRow(0, 0, c.label(), detail, chevron, () -> { toggled.put(c.key(), !open); redraw.run(); });
        header.setContentDescription(c.label() + ", " + c.models().size() + "개, " + (open ? "펼침" : "접힘"));
        ui.addRow(group, header, false);
        if (open) {
            int limit = shown.getOrDefault(c.key(), PER_CARD), n = 0;
            for (OpenRouterCatalog.Model x : c.models()) {
                if (n >= limit) break;
                ui.addRow(group, ui.listRow(0, 0, OpenRouterCatalog.shortName(x), modelLine(x, gone), null, null), false);
                n++;
            }
            if (c.models().size() > limit)
                ui.addRow(group, ui.listRow(0, 0, (c.models().size() - limit) + "개 더 보기", null, ui.chevron(), () -> { shown.put(c.key(), limit + PER_CARD); redraw.run(); }), false);
        }
        ui.add(cards, group, 8);
    }
    /** What is known of one model, its company left out (its card says it; the 제공 종료 card says whose). */
    private static String modelLine(OpenRouterCatalog.Model x, boolean gone) {
        java.util.List<String> parts = new java.util.ArrayList<>();
        if (gone) parts.add(OpenRouterCatalog.makerLabel(x));
        java.util.List<String> what = new java.util.ArrayList<>();
        if (x.chat()) what.add("대화"); if (x.decision()) what.add("디시전"); if (x.extraction()) what.add("추출");
        if (!what.isEmpty()) parts.add(String.join("·", what));
        parts.add(OpenRouterCatalog.price(x));
        if (x.context() > 0) parts.add(OpenRouterCatalog.tokens(x.context()));
        if (x.takes("image")) parts.add("그림");
        if (!Double.isNaN(x.decisionIndex())) parts.add("외부 지수 " + Math.round(x.decisionIndex() * 10) / 10.0);
        if (x.alias()) parts.add("별칭" + (x.aliasOf().isEmpty() ? "" : " → " + x.aliasOf()));
        if (!x.expires().isEmpty()) parts.add("종료 예정 " + x.expires());
        if (gone) parts.add("제공 종료");
        if (x.decision() && !dev.jun.gyeot.core.DecisionRegistry.directOf(x.id()).isEmpty()) parts.add("직접 연결 · OpenRouter");
        return String.join(" · ", parts);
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
