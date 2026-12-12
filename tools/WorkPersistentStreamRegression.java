package dev.jun.gyeot;

import dev.jun.gyeot.core.OpenAiProtocol;
import dev.jun.gyeot.core.Reasoning;
import dev.jun.gyeot.core.WorkInterrupt;
import dev.jun.gyeot.core.WorkPlans;
import dev.jun.gyeot.core.WorkRunState;
import dev.jun.gyeot.core.WorkSteering;
import java.util.concurrent.atomic.AtomicInteger;
import org.json.JSONArray;
import org.json.JSONObject;
import static dev.jun.gyeot.core.Jsons.*;

/** 네트워크나 실제 계정 없이 지속 추론의 요청 및 응답 경계를 검사한다. */
public final class WorkPersistentStreamRegression {
    private static void check(boolean condition, String reason) {
        if (!condition) throw new AssertionError(reason);
    }

    private static void continuity() throws Exception {
        JSONArray functions = arr(obj("name", "read_fixture", "parameters",
            obj("type", "object", "properties", obj(), "required", arr())));
        JSONObject state = obj("type", "reasoning", "id", "rs_fixture",
            "encrypted_content", "opaque-fixture", "summary", arr(obj("type", "summary_text", "text", "화면 전용")));
        JSONArray original = arr(state, state,
            obj("type", "reasoning", "id", "rs_missing"),
            obj("type", "reasoning", "encrypted_content", "missing-id"),
            obj("type", "function_call", "name", "untrusted_call", "call_id", "unexpected"),
            obj("type", "web_search_call", "id", "web_fixture"));
        String command = obj("tool", "read_fixture", "args", obj(), "message", "").toString();
        WorkPlans.Reply reply = WorkPlans.persistentReply(command, functions, null, original);
        check(reply.output().length() == 2, "암호화 상태 하나와 검증한 명령 하나만 보존");
        JSONObject kept = reply.output().getJSONObject(0);
        check("rs_fixture".equals(kept.optString("id")), "상태 식별자 유지");
        check("opaque-fixture".equals(kept.optString("encrypted_content")), "불투명 상태 유지");
        check(kept.getJSONArray("summary").length() == 0, "표시용 요약은 상태에서 분리");
        JSONObject call = reply.output().getJSONObject(1);
        check("read_fixture".equals(call.optString("name")), "검증한 명령만 실행 후보");
        check(!call.toString().contains("opaque-fixture"), "도구 인자에 상태 미포함");
        check(!reply.output().toString().contains("untrusted_call"), "서버 원본의 함수 호출 제외");
        check(!reply.output().toString().contains("web_fixture"), "서버 도구 항목 제외");
        check(reply.text().isEmpty(), "상태를 답변으로 표시하지 않음");
        JSONArray input = arr(obj("role", "user", "content", "읽기 검사"));
        WorkSteering.append(input, reply.output());
        input.put(obj("type", "function_call_output", "call_id", call.optString("call_id"), "output", "fixture-result"));
        input.put(state);
        JSONObject request = WorkPlans.request("gpt-6.3-astra", "", input, functions, Reasoning.PERSISTENT, null);
        check(OpenAiProtocol.persistent(request), "호환 요청의 지속 추론 설정 유지");
        check(request.optJSONArray("include") != null && request.getJSONArray("include").toString().contains("reasoning.encrypted_content"), "암호화 상태 반환 요청");
        JSONArray messages = request.getJSONArray("input");
        int states = 0;
        for (int i = 0; i < messages.length(); i++) {
            JSONObject item = messages.optJSONObject(i);
            if (item != null && "reasoning".equals(item.optString("type"))) states++;
        }
        check(states == 1, "같은 상태의 중복 전송 방지");
        check(messages.toString().contains("fixture-result"), "완료한 로컬 도구 결과 유지");
        check(!messages.toString().contains("화면 전용"), "표시용 요약을 후속 명령에 삽입하지 않음");
        JSONObject ordinary = WorkPlans.request("gpt-6.3-astra", "", input, functions, "", null);
        check(!ordinary.getJSONArray("input").toString().contains("opaque-fixture"), "기본 추론으로 전환 시 호환 상태 제외");
        boolean rejected = false;
        try {
            WorkPlans.persistentReply(obj("tool", "not_declared", "args", obj(), "message", "").toString(), functions, null, original);
        } catch (IllegalStateException expected) { rejected = true; }
        check(rejected, "미선언 도구 거절");
        rejected = false;
        try {
            WorkPlans.persistentReply(command, functions, "other_required_tool", original);
        } catch (IllegalStateException expected) { rejected = true; }
        check(rejected, "필수 도구 제약 유지");
    }

    private static void streamSignals() {
        OpenAiProtocol.Stream stream = new OpenAiProtocol.Stream();
        check(stream.workProgressVersion() == 0 && !stream.persistentReported(), "새 요청은 서버 확인 전");
        stream.line(": keep-alive"); stream.line("");
        stream.line("event: ping"); stream.line("data: {}"); stream.line("");
        stream.event(obj("type", "response.in_progress", "response", obj()));
        stream.event(obj("type", "response.output_text.delta", "delta", ""));
        check(stream.workProgressVersion() == 0, "빈 이벤트와 연결 유지는 진척이 아님");
        check(!stream.persistentReported(), "연결 신호만으로 서버 확인 처리 금지");
        stream.event(obj("type", "response.created", "response", obj("reasoning",
            obj("experimental", obj("persistent", obj("deadline", "24h"))))));
        check(stream.persistentReported(), "서버가 반환한 지속 추론 설정 확인");
        check(stream.workProgressVersion() == 0, "설정 확인과 응답 진척 분리");
        stream.event(obj("type", "response.reasoning_summary_text.delta", "output_index", 0,
            "summary_index", 0, "delta", "공개 요약"));
        long revision = stream.workProgressVersion();
        check(revision > 0, "공개 요약 수신은 실제 진척");
        check(stream.text().isEmpty(), "공개 요약은 최종 본문과 분리");
        check("공개 요약".equals(stream.takeThinking()), "공개 요약 전달");
        check(stream.takeThinking().isEmpty(), "같은 공개 요약의 중복 전달 방지");
        stream.event(obj("type", "response.in_progress", "response", obj()));
        check(stream.workProgressVersion() == revision, "반복되는 연결 상태는 진척이 아님");
        stream.event(obj("type", "response.output_text.delta", "output_index", 1, "content_index", 0, "delta", "답변"));
        check(stream.workProgressVersion() > revision && stream.text().contains("답변"), "실제 본문 수신");
        OpenAiProtocol.Stream next = new OpenAiProtocol.Stream();
        check(!next.persistentReported() && next.workProgressVersion() == 0, "새 응답에 이전 서버 확인 상태 이월 금지");
    }

    private static void timing() {
        WorkRunState state = new WorkRunState(4, 8, 120_000L);
        Object owner = new Object(), stale = new Object();
        state.begin("room", owner, 1000L);
        state.beginPersistentResponse("room", owner, 1100L);
        state.activity("room", owner, 121100L);
        check(!state.snapshot("room", 121100L).stalled, "정체 기준 시간 경계");
        WorkRunState.Snapshot stalled = state.snapshot("room", 121101L);
        check(stalled.running && stalled.stalled && stalled.persistentWaiting, "연결 유지 중에도 실제 진척 정체 감지");
        check(stalled.inactiveMs == 1L && stalled.progressIdleMs == 120001L, "연결 활동과 실제 진척 시간 분리");
        check(!stalled.persistentReported, "실제 서버 확인 전 적용 미확인");
        state.persistentSignal("room", owner, false, true, 121102L);
        check(state.snapshot("room", 121103L).persistentReported, "서버 확인 기록");
        check(state.snapshot("room", 121103L).stalled, "설정 확인만으로 정체 해제 금지");
        state.persistentSignal("room", owner, true, false, 121104L);
        check(!state.snapshot("room", 121105L).stalled, "실제 진척 시 지연 해제");
        check(state.snapshot("room", 121105L).persistentReported, "확인 상태를 같은 요청 내 유지");
        state.persistentSignal("room", owner, true, false, 120000L);
        check(state.snapshot("room", 121105L).progressIdleMs == 1L, "시간 역행 방지");
        state.endPersistentResponse("room", stale, 121106L);
        check(state.snapshot("room", 121106L).persistentWaiting, "다른 실행의 종료 신호 무시");
        state.endPersistentResponse("room", owner, 121107L);
        check(!state.snapshot("room", 121108L).persistentWaiting, "응답 종료 시 대기 상태 해제");
        state.beginPersistentResponse("room", owner, 121109L);
        check(!state.snapshot("room", 121110L).persistentReported, "다음 요청은 확인 상태 초기화");
        state.finish("room", owner, "완료", 121111L);
        state.persistentSignal("room", owner, true, true, 900000L);
        WorkRunState.Snapshot done = state.snapshot("room", 900001L);
        check(!done.running && !done.stalled && !done.persistentWaiting && !done.persistentReported, "종료 이후 콜백 무시");
        check(done.finishedAtMs == 121111L, "완료 시각 고정");
        state.begin("room", stale, 910000L);
        state.beginPersistentResponse("room", owner, 910001L);
        check(!state.snapshot("room", 910002L).persistentWaiting, "교체된 실행의 오래된 콜백 차단");
    }

    private static final class Listener implements WorkSteering {
        int begins, signals, ends;
        boolean advanced, confirmed;
        public boolean pending() { return false; }
        public JSONArray take() { return arr(); }
        @Override public void beginPersistentResponse() { begins++; }
        @Override public void persistentSignal(boolean moved, boolean reported) {
            signals++; advanced |= moved; confirmed |= reported;
        }
        @Override public void endPersistentResponse() { ends++; }
    }

    private static void lifecycle() {
        Listener listener = new Listener();
        OpenAiProtocol.Stream stream = new OpenAiProtocol.Stream();
        WorkClient.PersistentProgress progress = new WorkClient.PersistentProgress(listener);
        try (progress) {
            progress.accept(stream);
            check(listener.begins == 1 && listener.signals == 0, "초기화만으로 진척 알림 금지");
            stream.event(obj("type", "response.created", "response", obj("reasoning",
                obj("experimental", obj("persistent", obj("deadline", "24h"))))));
            progress.accept(stream); progress.accept(stream);
            check(listener.signals == 1 && listener.confirmed && !listener.advanced, "최초 서버 확인만 전달");
            stream.event(obj("type", "response.output_text.delta", "delta", "진척", "output_index", 0, "content_index", 0));
            progress.accept(stream); progress.accept(stream);
            check(listener.signals == 2 && listener.advanced, "이벤트별 진척 중복 알림 방지");
        }
        progress.close(); progress.accept(stream);
        check(listener.ends == 1 && listener.signals == 2, "종료 처리의 멱등성");
        Listener failed = new Listener();
        try (WorkClient.PersistentProgress ignored = new WorkClient.PersistentProgress(failed)) {
            throw new java.util.concurrent.CancellationException();
        } catch (java.util.concurrent.CancellationException expected) { }
        check(failed.begins == 1 && failed.ends == 1, "취소 예외에서도 대기 상태 해제");
    }

    private static void interruption() {
        check(WorkClient.canSteerResponse(obj()), "일반 응답 중단 가능");
        check(WorkClient.canSteerResponse(obj("tools", arr(obj("type", "function"), obj("type", "clock")))), "로컬 함수와 시계만 있는 응답 중단 가능");
        check(!WorkClient.canSteerResponse(obj("background", true)), "백그라운드 작업 중단 제외");
        check(!WorkClient.canSteerResponse(obj("tools", "invalid")), "알 수 없는 도구 형식 제외");
        check(!WorkClient.canSteerResponse(null), "빈 요청 제외");
        for (String type : new String[]{"image_generation", "code_interpreter", "web_search", "mcp", "unknown"})
            check(!WorkClient.canSteerResponse(obj("tools", arr(obj("type", "function"), obj("type", type)))), "원격 실행 가능성 차단: " + type);
        AtomicInteger oldCalls = new AtomicInteger(), newCalls = new AtomicInteger();
        WorkInterrupt gate = new WorkInterrupt(() -> {});
        WorkInterrupt.Ticket old = gate.open(oldCalls::incrementAndGet);
        String token = gate.token();
        check(gate.request("wrong-ticket") == null && gate.available(), "다른 요청의 중단 티켓 거절");
        Runnable closeOld = gate.request(token);
        check(closeOld != null && old.requested() && gate.request(token) == null, "한 요청에 중단 한 번");
        gate.end(old);
        WorkInterrupt.Ticket current = gate.open(newCalls::incrementAndGet);
        closeOld.run();
        check(oldCalls.get() == 1 && newCalls.get() == 0, "지연된 중단은 이전 연결에만 적용");
        check(gate.request(token) == null && gate.available(), "이전 티켓으로 새로운 연결 중단 금지");
        gate.end(current); gate.close();
        check(!gate.available(), "실행 종료 시 중단 버튼 비활성화");
    }

    private static void summaryRollback() throws Exception {
        String[] visible = {""};
        WorkClient.SummaryPreview preview = new WorkClient.SummaryPreview(value -> visible[0] = value);
        JSONObject request = obj("reasoning", obj("experimental", obj("persistent", obj("deadline", "24h"))));
        check(preview.prepare(request, Reasoning.PERSISTENT), "지속 추론과 공개 요약 동시 요청");
        check(OpenAiProtocol.persistent(request), "공개 요약 준비 후에도 지속 추론 설정 유지");
        OpenAiProtocol.Stream first = new OpenAiProtocol.Stream();
        first.event(obj("type", "response.reasoning_summary_text.delta", "delta", "이전 요약", "output_index", 0, "summary_index", 0));
        preview.accept(first);
        check(visible[0].contains("이전 요약"), "공개 요약 표시");
        preview.prepare(request, Reasoning.PERSISTENT);
        OpenAiProtocol.Stream second = new OpenAiProtocol.Stream();
        second.event(obj("type", "response.reasoning_summary_text.delta", "delta", "미완성 요약", "output_index", 0, "summary_index", 0));
        preview.accept(second);
        check(visible[0].contains("미완성 요약"), "현재 응답 요약 표시");
        preview.rollback();
        check(visible[0].contains("이전 요약") && !visible[0].contains("미완성 요약"), "중단된 응답 요약만 되돌리기");
        preview.clear();
        check(visible[0].isEmpty(), "새 지시 반영 시 임시 요약 정리");
        preview.disable();
        check(!preview.prepare(request, Reasoning.PERSISTENT), "미지원 공개 요약 재요청 방지");
    }

    public static void main(String[] args) throws Exception {
        continuity(); streamSignals(); timing(); lifecycle(); interruption(); summaryRollback();
        System.out.println("작업창 지속 추론 스트림·추가 지시·공개 요약 회귀 검사 통과");
    }
}
