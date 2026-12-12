package dev.jun.gyeot;

import android.os.SystemClock;
import dev.jun.gyeot.core.OpenRouterKey;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import org.json.JSONObject;

/**
 * OpenRouter (openrouter.ai): 준's API key (준: "설정에 오픈라우터 api키 입력할 수 있게 추가해줘"), kept encrypted on the device
 * (SecretStore.OPENROUTER) and sent only to openrouter.ai. A pasted key is read with OpenRouter's "current key" answer (no charge,
 * core/OpenRouterKey): one OpenRouter says no to (401, 403) is not kept; one that could not be asked (no network, a busy server) is
 * kept and read again when its page opens. The page and the settings home show what that answer says of the key: the dollars used,
 * the key's cap and what is left of it, and the free models' requests today when OpenRouter counts them. It is read at most once in
 * two minutes as the page opens (refresh), never in the background. A paid key: nothing uses it by itself.
 */
final class OpenRouterAccount {
    private final SecretStore secrets; private final Runnable changed;
    private final ExecutorService network = Executors.newSingleThreadExecutor(r -> { Thread t = new Thread(r, "gyeot-openrouter"); t.setDaemon(true); return t; });
    /** A line for the page (checked, refused, saved unchecked); busy while a pasted key is checked; reading while the key is read. */
    volatile String notice = ""; volatile boolean busy, reading;
    /** The key's information as last read, why the last read failed, and a number that goes up whenever either changes. */
    volatile long lastSnapshot;
    volatile OpenRouterKey.Info info; volatile String why = ""; volatile int version; private volatile long readAt;
    /** What follows a key saved (the model list read, its job set) and a key removed (the job gone): AppStore puts them. */
    volatile Runnable afterSave, afterRemove;
    OpenRouterAccount(SecretStore secrets, Runnable changed) { this.secrets = secrets; this.changed = changed; }

    boolean connected() { return secrets.has(SecretStore.OPENROUTER); }
    String key() { try { return secrets.get(SecretStore.OPENROUTER); } catch (Exception e) { return ""; } }
    /** The settings home's row. */
    String state() {
        if (!connected()) return "연결 안 됨 · 여러 회사 모델을 한 키로";
        if (rejected()) return OpenRouterKey.MANAGEMENT.equals(rejected) ? "관리용 키 · 일반 API 키를 넣어 주세요" : "키 거절됨 · 키를 다시 넣어 주세요";
        if (decisionsDown()) return "연결됨 · 디시전이 이 키를 거절 중";
        String shown = OpenRouterKey.shortState(info);
        return "연결됨 · " + (shown.isEmpty() ? OpenRouterKey.masked(key()) : shown);
    }
    /** Why OpenRouter 디시전 cannot be asked now ("" when it can): the key refused, or only the 디시전 refusing a key OpenRouter knows. */
    String downWhy() { return rejected() ? rejected : decisionsDown() ? decisionsRefused : ""; }

    /**
     * Why OpenRouter refused the saved key on its last call ("" when it did not): a 401 from a 디시전 ("User not found.": the
     * key was deleted at OpenRouter or pasted wrong; 2026-12-09 02:33 every 음성조작 utterance asked again with it and waited) or
     * from the page's own read. Kept until a key is saved again or a read of it answers; the page and the menus say so.
     */
    private volatile String rejected = "";
    boolean rejected() { return connected() && !rejected.isEmpty(); }
    String rejectedWhy() { return rejected; }
    void rejected(String why) {
        String now = why == null || why.isBlank() ? "OpenRouter가 이 키를 모른대요" : why;
        if (now.equals(rejected)) return;
        rejected = now; this.why = now; version++; changed.run();
    }

    /**
     * A 디시전 refused with 401 while the key may still be one OpenRouter knows (준, 2026-12-09: "키 잘 작동하는데 왜 안된다그래?"):
     * the 디시전 waits (DOWN_MS) so no utterance asks again meanwhile, and the key's own answer (free) is asked once to tell which it
     * was: a key OpenRouter does not know (rejected), a management key (rejected: models refuse it), or a key it knows (not called
     * wrong: only the 디시전 refused it, said so, asked again after DOWN_MS). Each verdict is one phone log line with the key's last four.
     */
    static final long DOWN_MS = 10 * 60_000L;
    private volatile String decisionsRefused = ""; private volatile long decisionsRefusedAt; volatile boolean checking;
    boolean decisionsDown() { return connected() && !decisionsRefused.isEmpty() && SystemClock.elapsedRealtime() - decisionsRefusedAt < DOWN_MS; }
    void decisionRefused(String key, String said, java.util.function.Consumer<String> log) {
        if (key == null || key.isBlank() || checking) return;
        checking = true;
        decisionsRefused = said == null || said.isBlank() ? "OpenRouter 디시전이 이 키를 거절했어요" : said; decisionsRefusedAt = SystemClock.elapsedRealtime();
        version++; changed.run();
        network.execute(() -> {
            try {
                Read r = reader.apply(key);
                int status = r == null ? 0 : r.status();
                OpenRouterKey.Info got = status == 200 ? OpenRouterKey.read(r == null ? null : r.body()) : null;
                OpenRouterKey.After401 v = OpenRouterKey.after401(status, got);
                if (got != null) { lastSnapshot = System.currentTimeMillis(); info = got; readAt = SystemClock.elapsedRealtime(); }
                switch (v) {
                    case KEY_UNKNOWN -> { decisionsRefused = ""; rejected(OpenRouterKey.refusal(status, r == null ? null : r.body())); }
                    case MANAGEMENT -> { decisionsRefused = ""; rejected(OpenRouterKey.MANAGEMENT); }
                    case KEY_FINE -> { why = ""; decisionsRefused = "키는 OpenRouter가 알아요 · 디시전만 이 키를 거절했어요 · " + (said == null ? "" : said) + " · 10분 뒤 다시 물어요"; decisionsRefusedAt = SystemClock.elapsedRealtime(); }
                    case UNCHECKED -> decisionsRefusedAt = SystemClock.elapsedRealtime();
                }
                if (log != null) log.accept("  · " + OpenRouterKey.after401Line(v, OpenRouterKey.masked(key), got, said));
                version++;
            } finally { checking = false; changed.run(); }
        });
    }

    /** OpenRouter's answer: its HTTP status (0 when not reached) and body. */
    record Read(int status, JSONObject body) {}
    /** Asks OpenRouter about a key; tests put their own. */
    static volatile java.util.function.Function<String, Read> reader = OpenRouterAccount::ask;
    private static Read ask(String key) {
        Map<String, String> headers = new LinkedHashMap<>();
        headers.put("Authorization", "Bearer " + key.strip()); headers.put("Accept", "application/json");
        try (OpenAiAccount.Http.Exchange response = OpenAiAccount.Http.open("GET", OpenRouterKey.KEY_URL, headers, null, 15_000, null)) {
            String text = OpenAiAccount.Http.read(response.body, 256 * 1024);
            JSONObject json; try { json = new JSONObject(text); } catch (Exception notJson) { json = new JSONObject(); }
            return new Read(response.status, json);
        } catch (Exception unreachable) { return new Read(0, null); }
    }

    /** Checks a pasted key with OpenRouter, then keeps it; says why when it does not. */
    void save(String value) {
        String key = value == null ? "" : value.strip();
        if (!OpenRouterKey.keyShape(key)) { notice("키 형식을 확인해 주세요. OpenRouter 키는 sk-or-로 시작해요."); return; }
        busy = true; notice("키를 확인하는 중이에요…");
        network.execute(() -> {
            try {
                Read r = reader.apply(key);
                int status = r == null ? 0 : r.status();
                if (OpenRouterKey.refused(status)) { notice(OpenRouterKey.refusal(status, r.body()) + " · 저장하지 않았어요"); return; }
                OpenRouterKey.Info got = status == 200 ? OpenRouterKey.read(r.body()) : null;
                if (got != null && got.management()) { notice(OpenRouterKey.MANAGEMENT + " · 저장하지 않았어요"); return; }
                secrets.put(SecretStore.OPENROUTER, key);
                rejected = ""; decisionsRefused = "";
                lastSnapshot = System.currentTimeMillis(); info = got; why = got != null ? "" : OpenRouterKey.refusal(status, r == null ? null : r.body()); readAt = SystemClock.elapsedRealtime(); version++;
                notice(got != null ? "연결됐어요 · 키를 확인했어요" : "키를 저장했어요 · 지금은 OpenRouter에 물어보지 못해서 다음에 이 페이지를 열 때 다시 확인해요");
                Runnable then = afterSave; if (then != null) then.run();
            } catch (Exception e) { notice(e.getMessage() == null ? "키를 저장하지 못했어요." : e.getMessage()); }
            finally { busy = false; changed.run(); }
        });
    }

    /** At most once in two minutes (force: 준 asked), as the page opens or its row is pressed: the key's information read again. */
    void refresh(boolean force) {
        if (!connected() || busy || reading) return;
        long now = SystemClock.elapsedRealtime();
        if (!force && readAt != 0 && now - readAt < 2 * 60_000L) return;
        reading = true; readAt = now;
        String key = key();
        network.execute(() -> {
            try {
                Read r = reader.apply(key);
                int status = r == null ? 0 : r.status();
                OpenRouterKey.Info got = status == 200 ? OpenRouterKey.read(r.body()) : null;
                if (got != null) lastSnapshot = System.currentTimeMillis();
                if (got != null && got.management()) { info = got; why = OpenRouterKey.MANAGEMENT; rejected = why; }
                else if (got != null) { info = got; why = ""; rejected = ""; }
                else why = status == 200 ? "OpenRouter의 답을 읽지 못했어요" : OpenRouterKey.refusal(status, r == null ? null : r.body());
                if (OpenRouterKey.refused(status)) rejected = why;
                version++;
            } finally { reading = false; changed.run(); }
        });
    }

    void remove() {
        try { secrets.put(SecretStore.OPENROUTER, ""); } catch (Exception ignored) {}
        info = null; why = ""; rejected = ""; decisionsRefused = ""; readAt = 0; version++;
        notice("");
        Runnable then = afterRemove; if (then != null) then.run();
    }
    private void notice(String value) { notice = value; changed.run(); }
}
