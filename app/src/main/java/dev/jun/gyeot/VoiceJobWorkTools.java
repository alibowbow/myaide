package dev.jun.gyeot;

import android.content.Context;
import dev.jun.gyeot.core.GitHubFunctions;
import dev.jun.gyeot.core.ToolSchemas;
import java.util.Set;
import org.json.JSONArray;
import org.json.JSONObject;

/**
 * The app's own jobs for a spoken hand-over (음성조작 → 메인 대화, core/VoiceBrief; 준: "들퍼레앱 기능을 음성지시로만 다 실행할 수
 * 있게"): work_job (작업창), research_job (연구실), schedule_job (예약 작업) and when_event (조건 알림), the very tools 퍼레 has
 * (BuddyTools), run by the same runner (BuddyActs → BuddyHands, BuddyTriggers) with the owner's words as heard as their authority:
 * the model's request says what to do, the gates read only what the owner said. Offered only to a reply the voice control
 * handed over (MainChatEngine), where nobody can tap '작업으로 맡기기'. Each answers with what the runner said, started or not.
 */
final class VoiceJobWorkTools extends WorkTools {
    /** The tools offered, by their names in BuddyTools. */
    static final Set<String> NAMES = Set.of("work_job", "research_job", "schedule_job", "when_event");
    private final Context context; private final String heard;
    VoiceJobWorkTools(Context context, String heard) { this.context = context.getApplicationContext(); this.heard = heard == null ? "" : heard.strip(); }

    /** BuddyTools' own declarations of NAMES, as the main chat takes them (name, description, parameters). */
    static JSONArray declared() {
        JSONArray out = new JSONArray();
        for (int i = 0; i < BuddyTools.TOOLS.length(); i++) {
            JSONObject f = BuddyTools.TOOLS.optJSONObject(i); f = f == null ? null : f.optJSONObject("function");
            if (f != null && NAMES.contains(f.optString("name"))) out.put(f);
        }
        return ToolSchemas.canonical(out);
    }
    @Override JSONArray declarations() { return declared(); }

    /** The main chat's instruction while they are offered. */
    static final String INSTRUCTIONS = " Exception: this spoken request also offers the app's own jobs: work_job hands a long task to 작업창 (a report, a long analysis, code),"
        + " research_job starts a study in 연구실, schedule_job runs a task at set times, when_event sets something to do when an event happens."
        + " Use one only when the user asked for that kind of work; for a question you can answer now (a chart, the news), answer it yourself."
        + " After starting one, say in one sentence what was started and that its result comes later.";
    @Override String instructions() { return INSTRUCTIONS; }

    @Override JSONObject run(String name, Object arguments) {
        if (!NAMES.contains(name)) return GitHubFunctions.failure("허용하지 않은 도구예요.");
        try {
            JSONObject act = ToolSchemas.arguments(arguments);
            act.put("tool", name);
            BuddyVoice.Outcome o = BuddyActs.run(context, act, heard.isEmpty() ? act.optString("request", act.optString("question")) : heard, false);
            if (o == null || o.missed()) return GitHubFunctions.failure(o == null || o.say().isBlank() ? "맡기지 못했어요." : o.say());
            return new JSONObject().put("ok", true).put("say", o.say().isBlank() ? "맡겼어요." : o.say());
        } catch (Exception e) {
            return GitHubFunctions.failure(e.getMessage() == null ? "맡기지 못했어요." : e.getMessage());
        }
    }
}
