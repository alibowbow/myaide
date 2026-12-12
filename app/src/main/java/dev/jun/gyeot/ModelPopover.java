package dev.jun.gyeot;

import android.content.Context;
import android.content.res.ColorStateList;
import android.graphics.drawable.ColorDrawable;
import android.text.TextUtils;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.PopupWindow;
import android.widget.ScrollView;
import android.widget.TextView;
import dev.jun.gyeot.core.Reasoning;
import dev.jun.gyeot.core.WorkBook;
import java.util.List;
import java.util.function.Consumer;
import org.json.JSONArray;
import org.json.JSONObject;
import static dev.jun.gyeot.Ui.*;

/**
 * The model menu that opens over a composer's model chip, the way ChatGPT's and Claude's sites do it: one small card
 * above the chip whose pages change in place. Its first page lists the AI's models with a check, then 생각 깊이 ›, 다른 AI ›,
 * 모델 설정 › and 에이전트 팀; 생각 깊이 and 다른 AI open as pages of the same card (‹ back), and an AI chosen there goes on
 * to its own models. A final choice (a model, a level) closes it. The card is placed once, against where the chip was
 * when it opened: pages grow and shrink from that edge, so a composer redrawn by a choice never moves it. Choices go
 * to the room's own selection (ScopedModels), exactly as the full sheet does.
 */
final class ModelPopover {
    /** What the menu reads from 작업창: catalogs, names and the levels' words. */
    interface Catalog {
        JSONArray models(String engine);
        String label(String engine, String model);
        Reasoning.Profile profile(String engine, String model);
        String effortLabel(String engine, String effort);
        String effortHint(String effort, String fallback);
        String team();
        /**
         * What this screen cannot do with an AI ("" for nothing), said under its name and beside it among 다른 AI, never left
         * out of the list: the AI 브라우저 works from the page's words with an AI whose requests take no picture (Antigravity).
         */
        default String note(String engine) { return ""; }
    }
    private static final String[] ENGINES = dev.jun.gyeot.core.TeamPlan.ENGINES.toArray(new String[0]);
    /** More models than this put the list under the menu's own rows. */
    static final int LONG = 8;
    private final Context context;
    private final Ui ui;
    private final AppStore store;
    private final ScopedModels selection;
    private final Catalog catalog;
    private final Consumer<String> chooseEngine;
    private final Runnable more, team, changed;
    private final LinearLayout card;
    private PopupWindow window;
    /** Every change goes through this (the main chat asks first when replies being prepared would stop); by default at once. */
    private Consumer<Runnable> confirm = Runnable::run;
    /** Where the chip was when the menu opened (window coordinates: right edge, top, bottom) and the window it is in. */
    private int chipRight, chipTop, chipBottom; private View host;
    private boolean below;

    ModelPopover(Context context, Ui ui, AppStore store, ScopedModels selection, Catalog catalog, Consumer<String> chooseEngine, Runnable more, Runnable team, Runnable changed) {
        this.context = context; this.ui = ui; this.store = store; this.selection = selection; this.catalog = catalog;
        this.chooseEngine = chooseEngine; this.more = more; this.team = team; this.changed = changed;
        card = ui.column(); card.setBackground(ui.shape(CARD, 18)); card.setPadding(0, ui.dp(4), 0, ui.dp(4)); card.setElevation(ui.dp(14));
        card.setClipToOutline(true);
    }

    /**
     * One choice in a side card of this screen's own (extraSide): its name, a quiet detail, a check when it is the one. On a
     * Front's first page a pick with side picks is a row (›) that opens them in a side card (음성조작's OpenRouter models); with an
     * empty side list it runs action instead (the key sheet when there is no key).
     */
    record Pick(String label, String detail, boolean on, Runnable action, List<Pick> side) {
        Pick(String label, String detail, boolean on, Runnable action) { this(label, detail, on, action, null); }
    }
    /** Rows of this screen's own under 모델 설정 (메타 레이더's 자동 and 실패하면): {title, value, on, action, picks or null}. */
    private final List<Object[]> extras = new java.util.ArrayList<>();
    /** A row that does one thing (a check when it is the one in effect); the menu closes. */
    ModelPopover extra(String title, String value, boolean on, Runnable action) { extras.add(new Object[]{title, value, on, action, null}); return this; }
    /** A row that opens a side card of picks, as 생각 깊이 does; a pick closes the menu. */
    ModelPopover extraSide(String title, String value, List<Pick> picks) { extras.add(new Object[]{title, value, false, null, picks}); return this; }
    /**
     * A first page before the AI's own (음성조작: its judge first, its AI apart; 준: "음성조작은 디시전을 메인으로 하고 디시전은
     * 다른 모델이랑 같이 두지마"): a caption, the picks with a check on the one in use, and one row that turns the card to the
     * AI's page, whose head is ‹ that row's title and whose first row is the 자동 pick (null: none), above its models.
     */
    record Front(String title, List<Pick> picks, String aiTitle, String aiValue, Pick auto) {}
    private Front front;
    private boolean onAi;
    ModelPopover front(Front page) { front = page; return this; }
    /** Runs when the model or level already chosen is chosen again (a screen where that means "this one, not the app's pick"). */
    private Runnable same;
    ModelPopover onSame(Runnable then) { same = then; return this; }

    /** Whether the chosen model is checked: not while the screen thinks with something this menu does not list (퍼레's quick brains). */
    private boolean marked = true;
    ModelPopover unmarked() { marked = false; return this; }
    /** AIs this menu does not offer (퍼레's brain: not Antigravity, too slow for a turn of talk). */
    private final java.util.Set<String> without = new java.util.HashSet<>();
    ModelPopover without(String engine) { without.add(engine); return this; }

    /**
     * 생각 깊이 자동 (core/EffortJudge) heads the depth card: a free model rates each request and picks the level; choosing a
     * level by hand turns it off. Only where the choice's autoEffort is read (작업창, its team's roles).
     */
    private boolean autoDepth;
    ModelPopover autoDepth() { autoDepth = true; return this; }
    // 같은 팝업을 사용하는 음성조작·키보드·브라우저에는 작업창의 속도 설정을 노출하지 않는다.
    private boolean workModes;
    ModelPopover workModes() { workModes = true; return this; }
    /** What the 생각 깊이 row says when 자동 is on. */
    static final String AUTO_DEPTH = "자동";

    private Runnable dismissed;
    /** Runs once the card is closed (a see-through window that holds only this menu closes with it). */
    ModelPopover onDismiss(Runnable then) { dismissed = then; return this; }
    PopupWindow window() { return window; }
    /** Changes go through confirm (it runs them, at once or after asking). */
    ModelPopover guarded(Consumer<Runnable> confirm) { this.confirm = confirm == null ? Runnable::run : confirm; return this; }
    void show(View anchor) {
        // A list a day old is read again (any screen's menu, not only 설정's): the next opening has the newer models.
        try { store.refreshModelListsIfDue(); } catch (RuntimeException ignored) {}
        main();
        ScrollView scroll = new ScrollView(context); scroll.setVerticalScrollBarEnabled(false); scroll.addView(card);
        int width = Math.min(ui.dp(264), context.getResources().getDisplayMetrics().widthPixels - ui.dp(24));
        window = new PopupWindow(scroll, width, ViewGroup.LayoutParams.WRAP_CONTENT, true);
        window.setBackgroundDrawable(new ColorDrawable(0)); window.setOutsideTouchable(true); window.setElevation(ui.dp(14));
        window.setAnimationStyle(android.R.style.Animation_Dialog);
        // Screen coordinates whatever window the chip is in (a sheet over the screen included).
        window.setIsLaidOutInScreen(true); window.setOnDismissListener(() -> { closeSide(); if (dismissed != null) dismissed.run(); });
        place(anchor, width);
    }
    void dismiss() { closeSide(); if (window != null && window.isShowing()) window.dismiss(); }
    private android.graphics.Rect screen() { return context.getSystemService(android.view.WindowManager.class).getCurrentWindowMetrics().getBounds(); }

    // ── A side card, as claude.ai has it (준: "생각깊이가 너무 동떨어진 곳에 떠", "부모 플로팅창을 지우지말고 클로드처럼 해줘") ──
    private PopupWindow side;
    private int mainX, mainY, mainWidth;
    /**
     * A second card beside the main one, at the row that opened it: left of it when there is room, else right of it, else
     * over its left part (a phone held upright); its bottom lined up with the row's. The main card stays as it is.
     */
    private void openSide(View row, java.util.function.Consumer<LinearLayout> fill) {
        closeSide();
        LinearLayout box = ui.column(); box.setBackground(ui.shape(CARD, 18)); box.setPadding(0, ui.dp(4), 0, ui.dp(4)); box.setElevation(ui.dp(16)); box.setClipToOutline(true);
        fill.accept(box);
        ScrollView scroll = new ScrollView(context); scroll.setVerticalScrollBarEnabled(false); scroll.addView(box);
        android.graphics.Rect screen = screen(); int width = mainWidth > 0 ? mainWidth : ui.dp(264);
        box.measure(View.MeasureSpec.makeMeasureSpec(width, View.MeasureSpec.EXACTLY), View.MeasureSpec.makeMeasureSpec(0, View.MeasureSpec.UNSPECIFIED));
        int height = Math.min(box.getMeasuredHeight(), screen.height() - ui.dp(96)), gap = ui.dp(6);
        int[] at = new int[2]; row.getLocationOnScreen(at); int rowBottom = at[1] + row.getHeight();
        int x = mainX - width - gap >= screen.left + ui.dp(8) ? mainX - width - gap
            : mainX + mainWidth + gap + width <= screen.right - ui.dp(8) ? mainX + mainWidth + gap
            : Math.max(screen.left + ui.dp(8), mainX - ui.dp(40));
        int y = Math.max(screen.top + ui.dp(12), Math.min(rowBottom - height, screen.bottom - height - ui.dp(12)));
        side = new PopupWindow(scroll, width, height, true);
        side.setBackgroundDrawable(new ColorDrawable(0)); side.setOutsideTouchable(true); side.setElevation(ui.dp(16));
        side.setAnimationStyle(android.R.style.Animation_Dialog); side.setIsLaidOutInScreen(true);
        side.showAtLocation(host, Gravity.NO_GRAVITY, x, y);
    }
    private void closeSide() { PopupWindow open = side; side = null; if (open != null && open.isShowing()) open.dismiss(); }
    /** Above the chip, right edges lined up, inside the screen; below it when there is no room above. Read once. */
    private void place(View anchor, int width) {
        int[] at = new int[2]; anchor.getLocationOnScreen(at);
        chipRight = at[0] + anchor.getWidth(); chipTop = at[1]; chipBottom = at[1] + anchor.getHeight(); host = anchor.getRootView();
        int height = measure(width), tallest = height;
        // A menu of two pages (Front) is placed for the taller one, so turning to the AI's page never lays the card over its chip.
        if (front != null) { onAi = !onAi; main(); tallest = Math.max(tallest, measure(width)); onAi = !onAi; main(); height = measure(width); }
        // Above unless the tallest page (the models) would not fit there; fitting on neither side (a chip in the middle of a short
        // window: 음성조작 모드's model button on a Fold held sideways), on the roomier side, cut to it (its rows scroll): the card
        // never lies over its chip.
        android.graphics.Rect s = screen();
        int roomAbove = chipTop - ui.dp(8) - (s.top + ui.dp(48)), roomBelow = s.bottom - ui.dp(12) - (chipBottom + ui.dp(8));
        below = tallest > roomAbove && roomBelow > roomAbove;
        if (tallest > roomAbove && tallest > roomBelow) { room = Math.max(ui.dp(160), Math.max(roomAbove, roomBelow)); height = Math.min(height, room); }
        window.setHeight(height);
        int[] xy = position(width, height);
        window.showAtLocation(host, Gravity.NO_GRAVITY, xy[0], xy[1]);
    }
    /** The tallest the card may be where it was placed (less than the screen only when it fits on neither side of its chip). */
    private int room = Integer.MAX_VALUE;
    private int measure(int width) {
        card.measure(View.MeasureSpec.makeMeasureSpec(width, View.MeasureSpec.EXACTLY), View.MeasureSpec.makeMeasureSpec(0, View.MeasureSpec.UNSPECIFIED));
        return Math.min(Math.min(card.getMeasuredHeight(), screen().height() - ui.dp(96)), room);
    }
    /** Where a card of this size sits: its bottom just above the chip (or its top just under it), right edges lined up. */
    int[] position(int width, int height) {
        android.graphics.Rect screen = screen();
        int x = Math.max(screen.left + ui.dp(12), Math.min(chipRight - width, screen.right - width - ui.dp(12)));
        int y = below ? chipBottom + ui.dp(8) : Math.max(screen.top + ui.dp(12), chipTop - height - ui.dp(8));
        mainX = x; mainY = y; mainWidth = width;
        return new int[] {x, y};
    }
    /** A page changed: its new size, its edge against the chip kept where it was (PopupWindow.update alone keeps the top). */
    private void resize() {
        if (window == null || !window.isShowing() || host == null) return;
        int width = window.getWidth(), height = measure(width);
        int[] xy = position(width, height);
        window.update(xy[0], xy[1], width, height);
    }

    // ── Pages ───────────────────────────────────────────────────────────────

    /** The AI's models (all of them), then depth, other AIs, everything, team. */
    private void main() {
        if (front != null && !onAi) { frontPage(); return; }
        card.removeAllViews();
        if (front != null) card.addView(back(front.aiTitle()));
        String engine = selection.engine(), current = selection.model(engine);
        // The chosen model's rough price beside its AI's name (core/Prices: "Claude · 100만 토큰 $4/$20", "ChatGPT · 구독", "NVIDIA NIM · 무료");
        // nothing where the table has no price (it said "요금 모름" there).
        String price = current.isBlank() ? "" : WorkBook.GEMINI.equals(engine) ? dev.jun.gyeot.core.Prices.geminiTag(current) : dev.jun.gyeot.core.Prices.tag(engine, store.usageRoute(engine), current, false, true);
        if (price.equals("요금 모름")) price = "";
        card.addView(caption(WorkBook.author(engine) + (price.isEmpty() ? "" : " · " + price)));
        String note = catalog.note(engine);
        if (!note.isEmpty()) { TextView said = ui.text(note, 12, 450, MUTED); said.setPadding(ui.dp(18), 0, ui.dp(18), ui.dp(4)); said.setMaxLines(2); card.addView(said); }
        if (front != null && front.auto() != null) { Pick auto = front.auto(); card.addView(choice(auto.label(), auto.detail(), auto.on(), () -> { dismiss(); auto.action().run(); })); }
        boolean api = WorkBook.OPENAI.equals(engine); String group = null;
        JSONArray models = catalog.models(engine); boolean currentShown = false;
        if (api) models = dev.jun.gyeot.core.OpenAiApiModels.grouped(models);
        LinearLayout list = ui.column();
        // Every model the AI offers, the card scrolling when they are many (준: "항상 모델 고르는 메뉴들을 보면 모델들이 다
        // 누락되고 있어": the card showed five and kept the rest behind 더 많은 모델·설정; Antigravity twelve). OpenAI API's in
        // its groups, each under its name (core/OpenAiApiModels.group: GPT, 전문 모델, o 시리즈 …), its price quiet on the right.
        for (int i = 0; i < models.length(); i++) {
            JSONObject model = models.optJSONObject(i); if (model == null) continue;
            String id = model.optString("id");
            currentShown |= id.equals(current);
            String detail = api ? apiDetail(model) : "";
            if (api) { String g = dev.jun.gyeot.core.OpenAiApiModels.group(id); if (!g.equals(group)) { group = g; list.addView(subhead(g)); } }
            list.addView(choice(catalog.label(engine, id), detail, marked && id.equals(current), () -> {
                dismiss();
                if (!id.equals(selection.model(engine))) confirm.accept(() -> {
                    try { selection.model(engine, id); } catch (Exception e) { store.error(e.getMessage()); return; }
                    changed.run();
                });
                else if (same != null) same.run();
            }));
        }
        if (!currentShown && !current.isBlank()) list.addView(choice(catalog.label(engine, current), "", marked, () -> { dismiss(); if (same != null) same.run(); }));
        // A long list (NVIDIA's, an API key's) goes under 생각 깊이 · 다른 AI · 모델 설정, so they are there without scrolling
        // past every model; a short one above them, as before.
        boolean longList = list.getChildCount() > LONG;
        if (!longList) { card.addView(list); card.addView(divider()); }
        Reasoning.Profile profile = catalog.profile(engine, current);
        if (!current.isBlank() && !profile.efforts.isEmpty()) {
            View[] depthRow = new View[1];
            String depthWord = autoDepth && selection.autoEffort() ? AUTO_DEPTH : catalog.effortLabel(engine, shown(engine, profile, selection.effort(engine, current)));
            depthRow[0] = row("생각 깊이", depthWord, true, () -> openSide(depthRow[0], this::depth));
            card.addView(depthRow[0]);
        }
        // Astra의 지속 추론과 처리 속도는 서로 다른 설정이다. 현재 작업창에서 각각 직접 선택한다.
        if (workModes && WorkBook.gpt(engine) && Reasoning.persistentModel(current)) {
            if (profile.efforts.contains(Reasoning.PERSISTENT)) {
                boolean persistent = !selection.autoEffort() && Reasoning.PERSISTENT.equals(selection.effort(engine, current));
                card.addView(row("Persistent", persistent ? "기본으로 전환" : "지속 추론", false, persistent, () -> {
                    if (!engine.equals(selection.engine()) || !current.equals(selection.model(engine))) {
                        dismiss(); store.error("선택한 모델이 바뀌었어요. 모델 메뉴를 다시 열어 주세요."); return;
                    }
                    set(engine, current, persistent ? "" : Reasoning.PERSISTENT);
                }));
            }
            LinearLayout speedBox = ui.column();
            speedBox.setPadding(ui.dp(12), 0, ui.dp(12), ui.dp(4));
            GptSpeedUi.addWork(context, ui, speedBox, store, selection, engine, current, () -> {
                dismiss(); changed.run();
            });
            card.addView(speedBox);
            card.addView(divider());
        }
        View[] aiRow = new View[1];
        aiRow[0] = row("다른 AI", WorkBook.author(engine), true, () -> openSide(aiRow[0], this::engines));
        card.addView(aiRow[0]);
        card.addView(row("모델 설정", "", true, () -> { dismiss(); more.run(); }));
        boolean under = false;
        for (Object[] x : extras) { if (!under) { card.addView(divider()); under = true; } card.addView(extraRow(x)); }
        // A screen without agent teams (마이튜브) passes no team: no row for it.
        if (team != null) { card.addView(divider()); card.addView(row("에이전트 팀", catalog.team(), true, () -> { dismiss(); team.run(); })); }
        if (longList) { card.addView(divider()); card.addView(list); }
        resize();
    }
    /** The first page (Front): its caption, its picks, and the row that turns the card to the AI's page. */
    private void frontPage() {
        card.removeAllViews();
        card.addView(caption(front.title()));
        for (Pick p : front.picks()) {
            if (p.side() == null) { card.addView(choice(p.label(), p.detail(), p.on(), () -> { dismiss(); p.action().run(); })); continue; }
            View[] sideRow = new View[1];
            sideRow[0] = row(p.label(), p.detail(), true, () -> {
                if (p.side().isEmpty()) { dismiss(); if (p.action() != null) p.action().run(); return; }
                openSide(sideRow[0], box -> {
                    box.addView(caption(p.label()));
                    for (Pick q : p.side()) box.addView(row(q.label(), q.detail(), false, q.on(), () -> { dismiss(); q.action().run(); }));
                });
            });
            card.addView(sideRow[0]);
        }
        card.addView(divider());
        card.addView(row(front.aiTitle(), front.aiValue(), true, () -> { closeSide(); onAi = true; main(); }));
        resize();
    }
    /** ‹ and the AI page's name at its head: back to the first page. */
    private View back(String title) {
        LinearLayout row = ui.row(); row.setMinimumHeight(ui.dp(40)); row.setPadding(ui.dp(12), 0, ui.dp(14), 0); row.setGravity(Gravity.CENTER_VERTICAL);
        row.addView(ui.text("‹", 20, 500, MUTED), new LinearLayout.LayoutParams(ui.dp(20), -2));
        row.addView(ui.text(title, 14.5f, 600, TEXT), new LinearLayout.LayoutParams(0, -2, 1));
        row.setContentDescription("뒤로, " + title);
        row.setOnClickListener(v -> { closeSide(); onAi = false; main(); }); Ui.pressable(row, true);
        return row;
    }
    /** A group's name over its models (OpenAI API's GPT, 전문 모델 …): small and quiet, not a row to press. */
    private TextView subhead(String value) {
        TextView view = ui.text(value, 11.5f, 600, MUTED); view.setPadding(ui.dp(16), ui.dp(8), ui.dp(16), ui.dp(2)); return view;
    }
    /** One of the screen's own rows: a single action, or a side card of picks. */
    private View extraRow(Object[] x) {
        String title = (String) x[0], value = (String) x[1];
        @SuppressWarnings("unchecked") List<Pick> picks = (List<Pick>) x[4];
        if (picks == null) { Runnable act = (Runnable) x[3]; return row(title, value, false, (Boolean) x[2], () -> { dismiss(); act.run(); }); }
        View[] sideRow = new View[1];
        sideRow[0] = row(title, value, true, () -> openSide(sideRow[0], box -> {
            box.addView(caption(title));
            for (Pick p : picks) box.addView(row(p.label(), p.detail(), false, p.on(), () -> { dismiss(); p.action().run(); }));
        }));
        return sideRow[0];
    }
    /** The level in effect: the saved one, else the model's default (Claude, which advertises none, thinks at 높음 by default). */
    static String shown(String engine, Reasoning.Profile profile, String saved) {
        if (!saved.isEmpty()) return saved;
        if (!profile.defaultEffort.isEmpty()) return profile.defaultEffort;
        return WorkBook.CLAUDE.equals(engine) && profile.efforts.contains("high") ? "high" : "";
    }
    /** The level marked 추천: the model's default, Claude's 중간 as on claude.ai. */
    static String recommended(String engine, Reasoning.Profile profile) {
        if (!profile.defaultEffort.isEmpty()) return profile.defaultEffort;
        return WorkBook.CLAUDE.equals(engine) && profile.efforts.contains("medium") ? "medium" : "";
    }
    /** Levels from the lightest to the deepest, whatever order a provider lists them in. */
    private static final List<String> ORDER = List.of("none", "minimal", "low", "medium", "high", "xhigh", "max", "ultra", Reasoning.PERSISTENT);
    /**
     * 생각 깊이 in a side card beside the main one (openSide, as claude.ai has it): each level with 추천 on the recommended one and a check on
     * the chosen one, lightest first. Claude's page is claude.ai's: 최대 says what it costs, and Ultracode is a switch under
     * the levels. Other AIs get a line on what depth costs. Choosing a level closes the menu.
     */
    private void depth(LinearLayout card) {
        String engine = selection.engine(), model = selection.model(engine);
        Reasoning.Profile profile = catalog.profile(engine, model);
        List<String> levels = new java.util.ArrayList<>(profile.efforts); if (levels.isEmpty()) return;
        levels.sort(java.util.Comparator.comparingInt(l -> ORDER.indexOf(l) < 0 ? ORDER.size() : ORDER.indexOf(l)));
        boolean claude = WorkBook.CLAUDE.equals(engine);
        String shown = shown(engine, profile, selection.effort(engine, model)), recommended = recommended(engine, profile);
        card.addView(caption("생각 깊이 · " + catalog.label(engine, model)));
        if (!claude) {
            TextView hint = ui.text("깊이 생각할수록 답이 철저해지지만, 시간이 더 걸리고 사용량이 늘어요.", 12, 450, MUTED);
            hint.setPadding(ui.dp(16), 0, ui.dp(16), ui.dp(6)); hint.setLineSpacing(ui.dp(1.5f), 1); card.addView(hint);
        }
        boolean auto = autoDepth && selection.autoEffort();
        if (autoDepth) {
            card.addView(row(AUTO_DEPTH, "무료 AI가 요청마다 골라요", false, auto, () -> {
                dismiss();
                if (auto) { if (same != null) same.run(); return; }
                confirm.accept(() -> { selection.autoEffort(true); changed.run(); });
            }));
        }
        for (String level : levels) {
            boolean on = !auto && level.equals(shown);
            LinearLayout row = ui.row(); row.setMinimumHeight(ui.dp(40)); row.setPadding(ui.dp(16), 0, ui.dp(14), 0); row.setGravity(Gravity.CENTER_VERTICAL);
            String name = catalog.effortLabel(engine, level);
            row.addView(ui.text(name, 14.5f, on ? 600 : 450, TEXT), new LinearLayout.LayoutParams(-2, -2));
            boolean costly = claude && "max".equals(level);
            if (level.equals(recommended) || costly) {
                // 추천 in a quiet pill; Claude's 최대 says, in an amber pill, that it uses far more.
                TextView badge = ui.text(costly ? "⚠ 3.5× 이상 사용량" : "추천", 10.5f, 600, costly ? WARNING : MUTED);
                badge.setBackground(ui.shape(costly ? (WARNING & 0x00ffffff) | 0x26000000 : FILL, PILL)); badge.setPadding(ui.dp(7), ui.dp(1), ui.dp(7), ui.dp(2)); badge.setMaxLines(1);
                LinearLayout.LayoutParams at = new LinearLayout.LayoutParams(-2, -2); at.leftMargin = ui.dp(7); row.addView(badge, at);
            }
            row.addView(new View(context), new LinearLayout.LayoutParams(0, 1, 1));
            TextView check = ui.text(on ? "✓" : "", 17, 700, ACCENT); check.setGravity(Gravity.END); row.addView(check, new LinearLayout.LayoutParams(ui.dp(28), -2));
            row.setSelected(on); row.setContentDescription("생각 깊이 " + name + (level.equals(recommended) ? ", 추천" : "") + (costly ? ", 3.5배 이상 사용량" : "") + (on ? ", 선택됨" : ""));
            row.setOnClickListener(v -> set(engine, model, level)); Ui.pressable(row, true);
            card.addView(row);
        }
        if (claude) { card.addView(divider()); card.addView(ultracode()); }
    }
    /** Claude's Ultracode switch: big work split up, each conclusion checked, gaps closed (ClaudeClient.ULTRACODE). Saved at once. */
    private View ultracode() {
        LinearLayout row = ui.row(); row.setMinimumHeight(ui.dp(40)); row.setPadding(ui.dp(14), 0, ui.dp(10), 0); row.setGravity(Gravity.CENTER_VERTICAL);
        row.addView(ui.text("Ultracode", 14.5f, 500, TEXT), new LinearLayout.LayoutParams(0, -2, 1));
        android.widget.Switch toggle = ui.toggle("", store.claude.ultracode(), on -> {
            store.claude.ultracode(on); describe(row, on);
        });
        toggle.setPadding(0, 0, 0, 0); toggle.setSwitchPadding(0); toggle.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
        row.addView(toggle, new LinearLayout.LayoutParams(-2, -2));
        describe(row, toggle.isChecked()); row.setOnClickListener(v -> toggle.setChecked(!toggle.isChecked())); Ui.pressable(row, true);
        return row;
    }
    private static void describe(View row, boolean on) { row.setContentDescription("Ultracode, " + (on ? "켜짐" : "꺼짐") + " · 큰 일은 나눠서 끝까지 검증해 답해요"); }
    /** A level chosen: saved, and the menu closes, as a model choice does. */
    private void set(String engine, String model, String effort) {
        dismiss();
        boolean wasAuto = autoDepth && selection.autoEffort();
        if (!wasAuto && effort.equals(selection.effort(engine, model))) { if (same != null) same.run(); return; }
        confirm.accept(() -> {
            try { if (wasAuto) selection.autoEffort(false); selection.effort(engine, model, effort); } catch (Exception e) { store.error(e.getMessage()); return; }
            changed.run();
        });
    }
    /** The five AIs: the one answering checked, each with its model or what it still needs. */
    private void engines(LinearLayout card) {
        card.addView(caption("다른 AI"));
        String engine = selection.engine();
        for (String option : ENGINES) {
            if (without.contains(option)) continue;
            String model = selection.model(option);
            String note = catalog.note(option);
            String detail = store.ready(option) ? (model.isBlank() ? "" : catalog.label(option, model)) + (note.isEmpty() ? "" : (model.isBlank() ? "" : " · ") + note) : "연결 필요";
            // Picking an AI goes straight on to its models (and 생각 깊이) in the same menu, as choosing a model should;
            // only an AI still to be connected closes it (its settings open instead).
            card.addView(row(WorkBook.author(option), detail, false, marked && option.equals(engine), () -> {
                if (option.equals(selection.engine())) { closeSide(); return; }
                confirm.accept(() -> {
                    chooseEngine.accept(option);
                    // The main card shows the new AI's models (and 생각 깊이) at once; the side card closes.
                    closeSide();
                    if (window != null && window.isShowing() && store.ready(option) && option.equals(selection.engine())) main(); else dismiss();
                });
            }));
        }
    }

    // ── Rows ────────────────────────────────────────────────────────────────

    private TextView caption(String value) {
        TextView view = ui.text(value, 12, 600, MUTED); view.setPadding(ui.dp(18), ui.dp(8), ui.dp(18), ui.dp(4)); return view;
    }
    /** A plain 44dp icon button (no tile), tinted. */
    private ImageView icon(int res, int tint, String description, Runnable action) {
        ImageView view = new ImageView(context); view.setImageResource(res); view.setImageTintList(ColorStateList.valueOf(tint));
        view.setScaleType(ImageView.ScaleType.CENTER_INSIDE); view.setPadding(ui.dp(12), ui.dp(12), ui.dp(12), ui.dp(12));
        view.setContentDescription(description); view.setOnClickListener(v -> action.run()); Ui.pressable(view, true);
        return view;
    }
    /**
     * OpenAI API's quiet word for a model: its price on the key, 100만 토큰 input/output ("$1.75/$14"), nothing when the table has
     * none (준: "구독에도가 뭐야", "너무 이상한 표기법": it said "구독에도" on every model ChatGPT's plan has too).
     */
    static String apiDetail(JSONObject model) {
        dev.jun.gyeot.core.Prices.Price price = dev.jun.gyeot.core.Prices.of(model.optString("id"));
        return price == null ? "" : price.pair();
    }
    /** A model: its name, a quiet detail when there is one, and a check when it answers now. */
    private View choice(String name, String detail, boolean on, Runnable action) {
        LinearLayout row = ui.row(); row.setMinimumHeight(ui.dp(40)); row.setPadding(ui.dp(16), 0, ui.dp(14), 0);
        TextView label = ui.text(name, 14.5f, on ? 600 : 450, TEXT); label.setMaxLines(1); label.setEllipsize(TextUtils.TruncateAt.END);
        row.addView(label, new LinearLayout.LayoutParams(0, -2, 1));
        if (!detail.isEmpty()) { TextView quiet = ui.text(detail, 12, 450, MUTED); quiet.setMaxLines(1); quiet.setPadding(ui.dp(8), 0, 0, 0); row.addView(quiet, new LinearLayout.LayoutParams(-2, -2)); }
        TextView check = ui.text(on ? "✓" : "", 17, 700, ACCENT); check.setGravity(Gravity.END); row.addView(check, new LinearLayout.LayoutParams(ui.dp(28), -2));
        row.setSelected(on); row.setContentDescription(name + (detail.isEmpty() ? "" : ", " + detail) + (on ? ", 선택됨" : "")); row.setOnClickListener(v -> action.run()); Ui.pressable(row, true);
        return row;
    }
    private View row(String title, String value, boolean arrow, Runnable action) { return row(title, value, arrow, false, action); }
    /** A setting: its name in bold, its value quiet on the right, a chevron when it opens more, a check when chosen. */
    private View row(String title, String value, boolean arrow, boolean on, Runnable action) {
        LinearLayout row = ui.row(); row.setMinimumHeight(ui.dp(40)); row.setPadding(ui.dp(16), 0, ui.dp(14), 0);
        row.addView(ui.text(title, 14.5f, 600, TEXT), new LinearLayout.LayoutParams(-2, -2));
        TextView detail = ui.text(value, 13, 450, MUTED); detail.setMaxLines(1); detail.setEllipsize(TextUtils.TruncateAt.END); detail.setGravity(Gravity.END);
        detail.setPadding(ui.dp(12), 0, ui.dp(6), 0); row.addView(detail, new LinearLayout.LayoutParams(0, -2, 1));
        TextView end = ui.text(on ? "✓" : arrow ? "›" : "", on ? 17 : 20, on ? 700 : 500, on ? ACCENT : MUTED); end.setGravity(Gravity.END);
        row.addView(end, new LinearLayout.LayoutParams(ui.dp(18), -2));
        row.setSelected(on); row.setContentDescription(title + (value.isEmpty() ? "" : ", " + value) + (on ? ", 선택됨" : ""));
        row.setOnClickListener(v -> action.run()); Ui.pressable(row, true);
        return row;
    }
    private View divider() {
        View line = new View(context); line.setBackgroundColor(SEPARATOR);
        LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(-1, Math.max(1, ui.dp(1))); p.setMargins(ui.dp(16), ui.dp(6), ui.dp(16), ui.dp(6)); line.setLayoutParams(p);
        return line;
    }
    private static boolean contains(JSONArray models, String id) {
        for (int i = 0; i < models.length(); i++) if (models.optJSONObject(i) != null && id.equals(models.optJSONObject(i).optString("id"))) return true;
        return false;
    }

}
