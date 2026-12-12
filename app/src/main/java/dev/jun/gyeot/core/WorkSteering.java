package dev.jun.gyeot.core;

import org.json.JSONArray;
import org.json.JSONObject;
import static dev.jun.gyeot.core.Jsons.*;

/** Additional user instructions for an existing run, consumed only at a model-request boundary. */
public interface WorkSteering {
    boolean pending();
    /** The lead's explicitly requested safe-response interruption, never Stop. */
    default WorkInterrupt interrupt() { return null; }
    default void interrupted(String retainedText) throws Exception {}
    /** 모델 API가 제공하는 공개 추론 요약의 누적 스냅샷. 답변 본문과 분리하며 미지원 경로는 요청하지 않는다. */
    default java.util.function.Consumer<String> reasoningSummary() { return null; }
    /** 지속 추론 요청 단위로 대기 상태를 시작한다. */
    default void beginPersistentResponse() {}
    /** 실제 응답 진척과 서버가 반환한 지속 추론 설정의 확인 여부를 구분한다. */
    default void persistentSignal(boolean advanced, boolean reported) {}
    /** 성공·오류·취소·재시도 모두에서 현재 요청의 대기 상태를 정리한다. */
    default void endPersistentResponse() {}
    /** Durably move accepted instructions to the conversation before returning user turns. */
    JSONArray take() throws Exception;
    WorkSteering NONE = new WorkSteering() {
        public boolean pending() { return false; }
        public JSONArray take() { return arr(); }
    };
    String GUIDANCE = " Additional user messages can arrive while this task runs. Apply the latest user corrections to the ongoing task, retaining the original goal unless changed. Keep actual tool results; do not repeat completed actions. A tool result marked skipped_for_user_instruction means that call never ran: reconsider it under the new instructions before doing anything else.";
    static void append(JSONArray target, JSONArray items) {
        for (int i = 0; items != null && i < items.length(); i++) target.put(items.opt(i));
    }
    static JSONObject skipped() {
        return obj("ok", false, "skipped_for_user_instruction", true,
            "error", "A new user instruction arrived before this call executed. This call did not run. Read the additional user messages and reconsider the next action.");
    }
}
