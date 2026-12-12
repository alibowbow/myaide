package dev.jun.gyeot;

import android.content.Context;
import dev.jun.gyeot.core.GitHubFunctions;
import dev.jun.gyeot.core.HiFi;
import dev.jun.gyeot.core.ToolSchemas;
import org.json.JSONArray;
import org.json.JSONObject;
import static dev.jun.gyeot.core.Jsons.*;

/**
 * 들퍼레 하이파이 for the main chat's model: hifi (core/HiFi's one declaration, the one 퍼레, 음성조작 and the voice assistant have)
 * drives YouTube Music on the phone and answers with what its session then says. Offered when the words are about YouTube
 * Music or the music's controls (HiFi.asks). The reply runs off the main thread, so the call waits for the checked result.
 */
final class HiFiWorkTools extends WorkTools {
    private final Context context;
    HiFiWorkTools(Context context) { this.context = context.getApplicationContext(); }
    /** How long the reply waits for a call (a search for an artist's songs takes a few seconds; YouTube Music a few more). */
    static final long WAIT_MS = 45_000;

    @Override JSONArray declarations() { return ToolSchemas.canonical(arr(HiFi.declaration())); }

    @Override JSONObject run(String name, Object arguments) {
        try {
            if (!HiFi.FUNCTION.equals(name)) return GitHubFunctions.failure("허용하지 않은 도구예요.");
            return HiFiRunner.call(context, ToolSchemas.arguments(arguments), false, WAIT_MS);
        } catch (Exception e) {
            return GitHubFunctions.failure(e.getMessage() == null ? "유튜브 뮤직을 조작하지 못했어요." : e.getMessage());
        }
    }
}
