package dev.jun.gyeot;

import android.app.Activity;
import android.view.*;
import android.widget.*;
import dev.jun.gyeot.core.*;
import java.util.*;
import java.util.function.*;
import org.json.*;
import static dev.jun.gyeot.Ui.*;

/**
 * 작업창's 에이전트 팀 (core/TeamCrew; 준: "mixdog 이 프로젝트를 벤치마킹해서 우리의 팀 기능을 완전히 갈아엎자"): the room's 위임
 * 방식 at the end of one line (Ui.switcher), the 팀장's 실패하면, and one row per role whose menu is the same ModelPopover every
 * chat has (모델 · 생각 깊이 with 자동 · 다른 AI, then 자동 (앱이 고름), 실패하면, 끄기). The team's progress in a room and under its
 * answers (reports).
 */
final class WorkTeamUi {
    private final Activity activity;
    private final Ui ui;
    private final AppStore store;
    private final ScopedModels room;
    private final TeamSeats seats;
    private final BiFunction<String, String, String> labels;
    private final Runnable changed;
    WorkTeamUi(Activity activity, Ui ui, AppStore store, ScopedModels room, BiFunction<String, String, String> labels, Runnable changed) {
        this.activity = activity; this.ui = ui; this.store = store; this.room = room; this.labels = labels; this.changed = changed;
        seats = new TeamSeats(store);
    }

    /** What the 에이전트 팀 row and the room's icon say: the 위임 방식. */
    String word() { return TeamCrew.modeLabel(room.teamMode()); }

    /** The team's card, at the button it was opened from (a compact card, not a sheet across the bottom). */
    void show(View anchor) {
        seats.migrate();
        Ui.Sheet sheet = ui.selectionSheet("에이전트 팀", "역할의 모델은 모든 작업창에 같아요");
        Runnable[] fill = {null};
        fill[0] = () -> { sheet.body.removeAllViews(); draw(sheet.body, fill[0]); };
        fill[0].run();
        sheet.primary.setVisibility(View.GONE);
        if (anchor != null) ui.popup(sheet, anchor); else sheet.show();
    }
    private void draw(LinearLayout body, Runnable refresh) {
        Runnable again = () -> { refresh.run(); changed.run(); };
        // 위임 방식 at the end of its own line, the note under it.
        String mode = room.teamMode();
        LinearLayout line = ui.row(); line.setGravity(Gravity.CENTER_VERTICAL); line.setPadding(ui.dp(4), ui.dp(4), 0, 0);
        // "위임" alone: on a phone the card is ~300dp and the four modes take most of it ("위임 방식" broke onto two lines).
        TextView label = ui.text("위임", 14.5f, 600, TEXT); label.setSingleLine(true); label.setContentDescription("위임 방식");
        line.addView(label, new LinearLayout.LayoutParams(0, -2, 1));
        String[] names = new String[TeamCrew.MODES.size()];
        for (int i = 0; i < names.length; i++) names[i] = TeamCrew.modeLabel(TeamCrew.MODES.get(i));
        line.addView(ui.switcher(names, TeamCrew.MODES.indexOf(mode), index -> {
            try { room.teamMode(TeamCrew.MODES.get(index)); } catch (Exception e) { store.error(e.getMessage()); return; }
            again.run();
        }));
        body.addView(line);
        TextView note = ui.label(TeamCrew.modeNote(mode), 13, MUTED); note.setPadding(ui.dp(4), ui.dp(8), ui.dp(4), ui.dp(12)); body.addView(note);

        // 팀장: the room's own model; its 실패하면 when a usage limit stops it.
        LinearLayout leadGroup = ui.group();
        String lead = room.engine();
        String leadWho = lead.isBlank() || !store.ready(lead) ? "작업창에서 고른 AI" : WorkBook.author(lead) + " " + labels.apply(lead, room.model(lead));
        LinearLayout[] leadRow = {null};
        leadRow[0] = ui.listRow(R.drawable.ic_person, Ui.INDIGO, "팀장", leadWho + " · 한도에 닿으면 " + seats.fallbackWord(TeamCrew.LEAD), ui.chevron(),
            () -> fallbackMenu(TeamCrew.LEAD, "팀장이 한도에 닿으면", leadRow[0], again));
        ui.addRow(leadGroup, leadRow[0], true);
        body.addView(leadGroup);

        // The roles, each its model (자동 or chosen), depth and 실패하면.
        TextView rolesTitle = ui.text("역할", 13, 600, MUTED); rolesTitle.setPadding(ui.dp(4), ui.dp(18), 0, ui.dp(8)); rolesTitle.setAccessibilityHeading(true);
        body.addView(rolesTitle);
        LinearLayout roles = ui.group();
        for (TeamCrew.Role role : TeamCrew.ROLES) {
            LinearLayout[] row = {null};
            row[0] = ui.listRow(R.drawable.ic_team, Ui.INDIGO, role.label(), roleLine(role), ui.chevron(), () -> roleMenu(role, row[0], again));
            ui.addRow(roles, row[0], true);
        }
        body.addView(roles);
        body.addView(ui.footer("자동은 역할마다 연결된 무료·구독 AI에서 맞는 모델을 골라 여러 AI에 나눠 앉혀요: 어려운 일꾼·조언자는 가장 강한 모델, 검토자는 일꾼과 다른 회사, 조사원은 웹 검색이 되는 AI, 탐색은 빠른 모델. API 키처럼 돈이 드는 연결은 직접 고를 때만 써요. "
            + "팀원은 팀장이 쓴 짧은 지시만 보고 일하고, 사용자와 말하거나 GitHub에 쓰지 않아요."));
    }
    /** A role's line: who plays it (자동 or chosen), its depth, and its 실패하면 when not 자동. */
    private String roleLine(TeamCrew.Role role) {
        if (seats.off(role.id())) return "꺼짐";
        TeamSeats.Seat seat = seats.seat(role, room);
        if (seat == null) return "쓸 AI가 없어요 · 연결이 필요해요";
        JSONObject p = seat.profile();
        String depth = p.optBoolean("autoEffort") ? "깊이 자동" : p.optString("effort").isBlank() ? "" : MyTubeChat.effortWord(seat.engine(), p.optString("effort"));
        String fallback = seats.fallbackWord(role.id());
        return (seat.picked() ? "" : "자동 · ") + WorkBook.author(seat.engine()) + " " + labels.apply(seat.engine(), seat.model())
            + (depth.isBlank() ? "" : " · " + depth) + ("자동".equals(fallback) ? "" : " · 실패하면 " + fallback)
            + (seat.note().isBlank() ? "" : " · " + seat.note());
    }
    /** The role's menu: the same ModelPopover every chat has, with 자동, 실패하면 and 끄기 under 모델 설정. */
    private void roleMenu(TeamCrew.Role role, View anchor, Runnable again) {
        String id = role.id();
        ScopedModels choice;
        try { choice = seats.choice(id, room); } catch (Exception e) { store.error(e.getMessage()); return; }
        // A model or level chosen makes the role the user's; 생각 깊이 자동 alone keeps the app's pick.
        Runnable settled = () -> {
            String[] pick = seats.auto(id, room); String e = choice.engine(), m = choice.model(e);
            boolean same = pick != null && pick[0].equals(e) && pick[1].equals(m) && choice.effort(e, m).isEmpty();
            seats.own(id, seats.own(id) || !same); again.run();
        };
        Runnable mine = () -> { seats.own(id, true); again.run(); };
        Runnable all = () -> FileExplorerModelUi.show(activity, store, () -> ScopedModels.team(store, id, "", "", false), role.label(), "이 역할에 적용",
            () -> !activity.isDestroyed(), android.app.Dialog::show, mine);
        String engine = choice.engine();
        if (engine == null || engine.isBlank() || !store.ready(engine)) { all.run(); return; }
        TeamRoster roster = new TeamRoster(store, choice);
        String[] pick = seats.auto(id, room);
        String autoWord = pick == null ? "쓸 AI 없음" : WorkBook.author(pick[0]) + " " + labels.apply(pick[0], pick[1]);
        List<ModelPopover.Pick> fallbacks = fallbackPicks(id, again);
        boolean off = seats.off(id);
        new ModelPopover(activity, ui, store, choice, new ModelPopover.Catalog() {
            @Override public JSONArray models(String e) { return roster.catalog(e); }
            @Override public String label(String e, String m) { return roster.label(e, m); }
            @Override public Reasoning.Profile profile(String e, String m) { return new TeamRoster(store).profile(e, m); }
            @Override public String effortLabel(String e, String effort) { return MyTubeChat.effortWord(e, effort); }
            @Override public String effortHint(String effort, String fallback) { return MainActivity.effortHint(effort, fallback); }
            @Override public String team() { return ""; }
        }, e -> {
            try { choice.chooseEngine(e); } catch (Exception failed) { Toast.makeText(activity, failed.getMessage(), Toast.LENGTH_LONG).show(); return; }
            if (!store.ready(e)) Toast.makeText(activity, WorkBook.author(e) + "를 설정에서 먼저 연결해 주세요.", Toast.LENGTH_LONG).show();
            mine.run();
        }, all, null, settled)
            .autoDepth()
            .onSame(mine)
            .extra("자동 (앱이 고름)", autoWord, !seats.own(id), () -> { seats.own(id, false); again.run(); })
            .extraSide("실패하면", seats.fallbackWord(id), fallbacks)
            .extra(off ? "이 역할 켜기" : "이 역할 끄기", off ? "팀장이 다시 맡길 수 있어요" : "팀장이 맡기지 않아요", false, () -> { seats.off(id, !off); again.run(); })
            .show(anchor);
    }
    /** 실패하면's choices: 자동 (free and subscription AIs in turn), 넘기지 않음, or one connected AI. */
    private List<ModelPopover.Pick> fallbackPicks(String role, Runnable again) {
        String now = seats.fallback(role);
        List<ModelPopover.Pick> out = new ArrayList<>();
        out.add(new ModelPopover.Pick("자동", "무료·구독 AI 차례로", now.isBlank(), () -> { seats.fallback(role, ""); again.run(); }));
        out.add(new ModelPopover.Pick("넘기지 않음", "", TeamSeats.NONE.equals(now), () -> { seats.fallback(role, TeamSeats.NONE); again.run(); }));
        for (String e : TeamPlan.ENGINES) {
            if (!store.ready(e)) continue;
            out.add(new ModelPopover.Pick(WorkBook.author(e), TeamSeats.paid(store, e) ? "요금이 들어요" : "", e.equals(now), () -> { seats.fallback(role, e); again.run(); }));
        }
        return out;
    }
    /** The 팀장's 실패하면 as a small menu at its row. */
    private void fallbackMenu(String role, String title, View anchor, Runnable again) {
        String now = seats.fallback(role);
        Ui.Menu menu = ui.menu(title)
            .choice("자동 · 무료·구독 AI 차례로", now.isBlank(), () -> { seats.fallback(role, ""); again.run(); })
            .choice("넘기지 않음", TeamSeats.NONE.equals(now), () -> { seats.fallback(role, TeamSeats.NONE); again.run(); });
        for (String e : TeamPlan.ENGINES) {
            if (!store.ready(e) || e.equals(room.engine())) continue;
            menu.choice(WorkBook.author(e) + (TeamSeats.paid(store, e) ? " · 요금이 들어요" : ""), e.equals(now), () -> { seats.fallback(role, e); again.run(); });
        }
        menu.show(anchor);
    }

    // ── 진행 ───────────────────────────────────────────────────────────────────

    /** One line for the room's progress chip: how many work, wait, finished. */
    String summary(JSONArray agents) {
        int running = 0, queued = 0, finished = 0, failed = 0, members = 0;
        for (int i = 0; agents != null && i < agents.length(); i++) {
            JSONObject a = agents.optJSONObject(i); if (a == null) continue; members++;
            switch (a.optString("state")) {
                case "running" -> running++;
                case "queued" -> queued++;
                case "failed", "stalled", "timed_out" -> { failed++; finished++; }
                default -> finished++;
            }
        }
        if (running > 0 || queued > 0) return "팀 · " + running + "명 일하는 중" + (queued > 0 ? " · " + queued + "명 대기" : "");
        return "팀 · " + finished + "/" + members + "명 끝남" + (failed > 0 ? " · 실패 " + failed : "");
    }
    /** The members (role, model, state, time, last line) and the model changes, each member's report a tap away. */
    View reports(JSONArray agents, JSONArray switches) {
        LinearLayout group = ui.group();
        if (agents != null && agents.length() > 0) {
            TextView title = ui.text(summary(agents), 14, 650, ACCENT); title.setPadding(ui.dp(16), ui.dp(12), ui.dp(16), ui.dp(8)); group.addView(title);
            for (int i = 0; i < agents.length(); i++) {
                JSONObject a = agents.optJSONObject(i); if (a == null) continue;
                String state = state(a.optString("state"));
                String who = a.optString("roleLabel", ""), name = a.optString("title");
                String line = (who.isBlank() ? "" : who + " · ") + model(a) + " · " + state + (a.optLong("seconds") > 0 ? " · " + time(a.optLong("seconds")) : "")
                    + (a.optBoolean("quiet") ? " · 한동안 응답 없음" : "");
                String last = "running".equals(a.optString("state")) ? a.optString("last") : "";
                LinearLayout row = ui.listRow(0, 0, name.isBlank() ? who : name, line + (last.isBlank() ? "" : "\n" + last), ui.chevron(), () -> details(a));
                row.setContentDescription((name.isBlank() ? who : name) + ", " + line + ", 보고 자세히 보기");
                ui.addRow(group, row, false);
            }
        }
        for (int i = 0; switches != null && i < switches.length(); i++) {
            JSONObject event = switches.optJSONObject(i); if (event == null) continue; String next = event.optString("to");
            TextView note = ui.text("팀장 · " + event.optString("from") + (next.isBlank() ? " 사용 한도 도달" : " → " + next + "로 이어서"), 13, 550, ACCENT);
            note.setPadding(ui.dp(16), ui.dp(10), ui.dp(16), ui.dp(10)); group.addView(note);
        }
        return group;
    }
    private String model(JSONObject a) {
        String engine = a.optString("engine"), model = a.optString("model");
        if (engine.isBlank()) return "모델 고르는 중";
        String effort = a.optString("effort");
        return WorkBook.author(engine) + " " + labels.apply(engine, model)
            + (effort.isBlank() ? "" : " · " + (a.optBoolean("autoEffort") ? "자동 " : "") + MyTubeChat.effortWord(engine, effort));
    }
    private static String time(long seconds) { return seconds < 60 ? seconds + "초" : seconds / 60 + "분 " + seconds % 60 + "초"; }
    /** States from the team (core/TeamBoard) and from answers saved before it was rebuilt. */
    static String state(String value) {
        return switch (value) {
            case "queued" -> "대기"; case "running" -> "일하는 중"; case "done", "completed" -> "완료"; case "partial" -> "일부만";
            case "blocked" -> "막힘"; case "cancelled" -> "멈춤"; case "stalled" -> "응답 없어 멈춤"; case "timed_out" -> "시간 초과";
            default -> "실패";
        };
    }
    private void details(JSONObject a) {
        String title = a.optString("title").isBlank() ? a.optString("roleLabel") : a.optString("title");
        Ui.Sheet sheet = ui.selectionSheet(title, model(a) + " · " + state(a.optString("state")));
        String result = a.optString("result"), error = a.optString("error");
        TextView text = ui.text(!error.isBlank() ? error + (result.isBlank() ? "" : "\n\n그때까지 한 것\n" + result) : result.isBlank() ? "아직 보고가 없어요." : result, 15, 400, TEXT);
        text.setTextIsSelectable(true); text.setLineSpacing(ui.dp(4), 1); sheet.body.addView(text);
        JSONArray events = a.optJSONArray("switches");
        for (int i = 0; events != null && i < events.length(); i++) {
            JSONObject e = events.optJSONObject(i); if (e == null) continue;
            TextView hop = ui.text(e.optString("from") + " → " + e.optString("to") + ("quota".equals(e.optString("reason")) ? " (사용 한도)" : " (실패)"), 13, 550, ACCENT);
            hop.setPadding(0, ui.dp(10), 0, 0); sheet.body.addView(hop);
        }
        sheet.primary.setText("닫기"); sheet.show();
    }
}
