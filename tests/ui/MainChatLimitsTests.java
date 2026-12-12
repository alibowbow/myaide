package dev.jun.gyeot;

import dev.jun.gyeot.core.Fallback;
import dev.jun.gyeot.core.ModelLimit;
import dev.jun.gyeot.core.WorkBook;
import java.util.concurrent.atomic.AtomicReference;
import org.json.JSONObject;
import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;
import static org.junit.Assert.*;

/**
 * 메인 대화의 쓸데없는 제약 (준: "제약덩어리 앱"): a long message is kept whole (it was refused past 12,000 characters, and a
 * filter cut a paste without a word); turning the memory or summary switch over resets the summary and leaves every reply
 * running or waiting as it was sent (it stopped them, as a model change did); a reply stops only when its own connection
 * went away or changed; and Groq's main-chat request is sized to its free tier's tokens a minute (131k window, 8,000 a
 * minute: it waited for a minute that never came), a spent minute being a limit core/Fallback hands to the next model.
 */
@RunWith(RobolectricTestRunner.class)
@Config(sdk=35, application=GyeotApp.class)
public class MainChatLimitsTests {
    static final String OSS = "openai/gpt-oss-120b";
    private AppStore store;
    private static String repeat(String piece, int chars) { StringBuilder b = new StringBuilder(); while (b.length() < chars) b.append(piece); return b.substring(0, chars); }
    private static JSONObject selection(String engine, String model) throws Exception {
        return new JSONObject().put("engine", engine).put("models", new JSONObject().put(engine, model)).put("efforts", new JSONObject()).put("speeds", new JSONObject());
    }
    @Before public void setUp() {
        store = ((GyeotApp) org.robolectric.RuntimeEnvironment.getApplication()).store();
        assertTrue("the main chat's store opens", store.mainChat.available());
    }

    @Test public void longMessagesAreKeptWhole() throws Exception {
        String pasted = repeat("긴 글을 그대로 붙여 넣었어요. ", 50_000);
        MainChatStore.Turn turn = store.mainChat.enqueue(pasted, null, selection(WorkBook.GROQ, OSS), "connection");
        assertEquals("a 50,000-character message is kept whole (1~12,000자 before)", pasted, store.mainChat.message(turn.user()).optString("text"));
        String longer = pasted + repeat(" 더 붙였어요.", 20_000);
        store.mainChat.edit(turn.user(), longer);
        assertEquals("an edit as long is kept too", longer, store.mainChat.message(turn.user()).optString("text"));
        assertFalse("a long task goes to 작업창 (작업 지시는 1~12,000자예요 before)", store.mainChat.createJob(0, longer, selection(WorkBook.GROQ, OSS), "connection").isBlank());
        try { store.mainChat.enqueue("   ", null, selection(WorkBook.GROQ, OSS), "connection"); fail("an empty message is still said"); }
        catch (IllegalArgumentException said) { assertTrue(said.getMessage(), said.getMessage().contains("적어 주세요")); }
    }

    @Test public void theMemorySwitchKeepsRepliesGoing() throws Exception {
        MainChatStore.Turn turn = store.mainChat.enqueue("오늘 날씨 어때?", null, selection(WorkBook.GROQ, OSS), "connection");
        long generation = store.mainChat.generation();
        store.mainChat.resetSummary();
        assertEquals("the conversation is the same one: nothing pending is stopped", generation, store.mainChat.generation());
        assertTrue("the reply waiting its turn still starts (중단했어요 before)", store.mainChat.start(turn));
        assertTrue("and stays live", store.mainChat.live(turn));
        store.mainChat.resetSummary();
        assertTrue("a reply being written goes on through a reset too", store.mainChat.live(turn));
    }

    @Test public void onlyItsOwnConnectionStopsAReply() {
        assertFalse("the same connection: it goes on, whatever the picker says now", MainChatEngine.stale("fingerprint", "fingerprint"));
        assertTrue("its connection went away", MainChatEngine.stale("fingerprint", ""));
        assertTrue("another account on its engine", MainChatEngine.stale("fingerprint", "other"));
        assertTrue("a turn with no connection never goes", MainChatEngine.stale("", ""));
    }

    @Test public void groqIsSizedToItsMinute() throws Exception {
        String instructions = repeat("Answer the user. ", 4_000);
        int room = GroqModels.room(OSS, instructions);
        assertTrue("one minute's allowance holds the request: " + room, GroqModels.tokens(instructions) + room + GroqModels.ANSWER <= 8_000);
        int budget = MainChatEngine.budget(store, selection(WorkBook.GROQ, OSS), instructions);
        assertTrue("the main chat sends Groq what its minute holds, not its 131k window: " + budget, budget <= room);
        assertTrue("other engines keep their windows", MainChatEngine.budget(store, selection(WorkBook.CLAUDE, "claude-opus-5-5"), instructions) > 100_000);
        String conversation = "처음 이야기" + repeat("그동안의 긴 대화. ", 40_000) + "마지막 질문: 오늘 뭐 먹지?";
        String sent = GroqModels.fit(OSS, instructions, conversation);
        assertTrue("a conversation too big for any minute is shortened, not refused", GroqModels.tokens(sent) <= room);
        assertTrue("its newest part and the question go, after a note", sent.startsWith("…(Groq 무료 한도") && sent.endsWith("마지막 질문: 오늘 뭐 먹지?"));
        assertEquals("one that fits goes as it is", "짧은 질문", GroqModels.fit(OSS, instructions, "짧은 질문"));
        assertEquals("a model with no known minute is not shortened", Integer.MAX_VALUE, GroqModels.room("someone/unknown-model", instructions));
    }

    @Test public void aSpentMinuteHandsTheTurnOn() throws Exception {
        // Groq connected; the key itself is never read: the minute is spent before anything would be sent.
        org.robolectric.RuntimeEnvironment.getApplication().getSharedPreferences("secret", android.content.Context.MODE_PRIVATE).edit().putString(SecretStore.GROQ, "iv:sealed").commit();
        assertTrue(store.groq.connected());
        GeminiQuotas.used(OSS, 8_000);
        try { store.groqModels.ask(OSS, "", "rules", "질문", new AtomicReference<>()); fail("a spent minute is a limit"); }
        catch (ModelLimit limit) {
            assertEquals("worded and typed as a limit, so 막히면 다음 모델로 hands it on (한도를 기다리는 중 never matched before)", Fallback.Why.LIMIT, Fallback.why(limit));
            assertTrue(limit.getMessage(), limit.getMessage().contains("사용 한도"));
        }
    }
}
