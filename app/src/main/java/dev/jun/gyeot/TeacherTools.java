package dev.jun.gyeot;

import android.content.Context;
import dev.jun.gyeot.core.GitHubFunctions;
import dev.jun.gyeot.core.ToolSchemas;
import java.util.function.BooleanSupplier;
import org.json.JSONArray;
import org.json.JSONObject;
import static dev.jun.gyeot.core.Jsons.*;

/**
 * What a 나의학교 teacher can reach for while answering (준: "필요에 따라 자유로운 시각화 html 답변, 파이썬 이용한 답변, 마이튜브로
 * 관련영상 틀어주는 것 mcp로 마인드맵 작성 등등 툴을 자유자재로 다루는 선생님이 필요"): Python on this phone (once 연구실's 계산 환경 is
 * ready), the MCP connectors set up in 설정 → 커넥터, and 마이튜브 to play a video on the topic. Visuals (HTML, SVG, charts, a Mermaid
 * mind map) need no tool: the answer's own blocks are drawn as cards (RichBlocks.FORMAT, RichAnswer).
 */
final class TeacherTools extends WorkTools {
    static final String PLAY = "mytube_play";
    /** How the teacher is told of them, after the lesson's own rules. */
    static final String GUIDE = """

        도구와 시각화: 필요하다고 판단되면 묻지 말고 자유롭게 써. 매번 쓰지는 말고, 말로 설명하는 것보다 확실히 나을 때만.
        - 시각화: 개념도·흐름·마인드맵은 ```mermaid(마인드맵은 mindmap), 수치·그래프는 ```html(차트 라이브러리) 또는 ```svg, 작은 실험·시뮬레이션은 ```html로 답 안에 넣어. 앱이 카드로 바로 그려 줘.
        - 계산·그래프를 정확히 해야 하면 python_run이 있을 때 파이썬으로 계산해서 그 결과로 답해.
        - 영상으로 보면 더 잘 이해될 주제면 mytube_play로 관련 유튜브 영상을 마이튜브에서 틀어 줘. 검색어는 구체적으로(예: '피타고라스 정리 증명 애니메이션').
        - 연결된 커넥터 도구(마인드맵·노트·문서 등)가 있으면 학생이 원하거나 도움이 될 때 써.
        도구가 실제로 해냈다고 결과가 확인한 것만 말해.""";

    private final Context context;
    TeacherTools(Context context) { this.context = context.getApplicationContext(); }

    /** The teacher's tools for one answer: Python when ready, the connectors, 마이튜브. */
    static WorkTools build(Context context, AppStore store, String teacher, BooleanSupplier stopped) {
        WorkTools tools = new TeacherTools(context);
        tools = WorkTools.combine(tools, PythonWorkTools.offered(context, "school:" + teacher, stopped));
        // Every connector tool that fits one request beside the teacher's own (Mcp.FUNCTIONS_MAX, no cap per connector).
        if (store.connectorDeclarations().length() > 0)
            tools = WorkTools.combine(tools, new MainTools.Connectors(store, stopped, dev.jun.gyeot.core.Mcp.room(tools.declarations().length() + dev.jun.gyeot.core.Mcp.PROVIDER_TOOLS)));
        return tools;
    }

    @Override JSONArray declarations() {
        return ToolSchemas.canonical(arr(obj("name", PLAY,
            "description", "Play a YouTube video on the topic in the app's 마이튜브: searches YouTube with the query and plays the first result. Use when watching would help the student understand.",
            "parameters", obj("type", "object", "required", arr("query"), "properties", obj(
                "query", obj("type", "string", "description", "What to search on YouTube, specific (e.g. '피타고라스 정리 증명 애니메이션')"))))));
    }
    @Override JSONObject run(String name, Object arguments) {
        if (!PLAY.equals(name)) return GitHubFunctions.failure("허용하지 않은 도구예요.");
        String query = ToolSchemas.arguments(arguments).optString("query").strip();
        if (query.isEmpty()) return GitHubFunctions.failure("무엇을 찾을지 query를 적어 주세요.");
        MyTubeActivity.play(context, query);
        return obj("ok", true, "played", true, "query", query, "next", "Tell the student in one short line that 마이튜브 is playing a video found for '" + query + "'.");
    }
}
