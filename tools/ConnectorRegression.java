package dev.jun.gyeot.core;

import org.json.JSONArray;
import org.json.JSONObject;

/**
 * 커넥터 (core/Mcp, McpOAuth; 준: "들퍼레앱을 트레이딩뷰 mcp 연결해줘", "커넥터당 16개 제한을 없애면 되잖아"): every tool a
 * connector lists is kept (TradingView's 38, not 16), a request still carries at most 128 functions with the app's own first
 * and connectors filling the room left, and TradingView's sign-in as its server describes it (2026-12-04, fetched): its 401
 * names the resource metadata, that names www.tradingview.com, whose metadata lists registration, PKCE S256 and the scopes
 * mcp:read mcp:tools that the client registers and signs in with, since the MCP server names none. Run by tools/build.py.
 */
public final class ConnectorRegression {
    private static int checks;
    /** TradingView's tools as its docs list them (tradingview.com/mcp/docs, 38 in 9 groups): name, read-only. */
    static final String[][] TRADINGVIEW_TOOLS = {
        {"list_watchlists", "r"}, {"get_watchlist", "r"}, {"get_active_watchlist", "w"}, {"create_watchlist", "w"}, {"delete_watchlist", "w"},
        {"add_to_watchlist", "w"}, {"remove_from_watchlist", "w"}, {"update_watchlist", "w"}, {"get_ohlcv", "r"}, {"get_economic_data", "r"},
        {"get_economic_symbols", "r"}, {"search_symbols", "r"}, {"get_symbol_data", "r"}, {"run_screener", "r"}, {"get_symbol_data_batch", "r"},
        {"get_screener_columns", "r"}, {"get_technicals_rating", "r"}, {"get_news", "r"}, {"get_news_story", "r"}, {"get_documents", "r"},
        {"get_document_view", "r"}, {"get_economic_calendar", "r"}, {"create_alert", "w"}, {"update_alert", "w"}, {"delete_alert", "w"},
        {"stop_alerts", "w"}, {"restart_alerts", "w"}, {"list_alerts", "r"}, {"get_alerts", "r"}, {"get_alerts_log", "r"},
        {"search_pine_scripts", "r"}, {"get_pine_script_info", "r"}, {"get_pine_script_source", "r"}, {"validate_pine_script", "r"},
        {"create_pine_script", "w"}, {"update_pine_script", "w"}, {"run_pine_indicator", "r"}, {"run_pine_backtest", "r"}};
    static final String PRM = "{\"resource\":\"https://mcp.tradingview.com/mcp\",\"authorization_servers\":[\"https://www.tradingview.com\"],\"bearer_methods_supported\":[\"header\"]}";
    static final String ASM = "{\"issuer\": \"https://www.tradingview.com\", \"authorization_endpoint\": \"https://www.tradingview.com/mcp/oauth/authorize\", \"token_endpoint\": \"https://www.tradingview.com/mcp/oauth/token\", \"jwks_uri\": \"https://www.tradingview.com/mcp/oauth/jwks.json\", \"revocation_endpoint\": \"https://www.tradingview.com/mcp/oauth/revoke\", \"response_types_supported\": [\"code\"], \"grant_types_supported\": [\"authorization_code\", \"refresh_token\"], \"token_endpoint_auth_methods_supported\": [\"none\", \"client_secret_basic\", \"client_secret_post\"], \"code_challenge_methods_supported\": [\"S256\"], \"scopes_supported\": [\"mcp:read\", \"mcp:tools\"], \"registration_endpoint\": \"https://www.tradingview.com/mcp/oauth/register\"}";
    static final String CHALLENGE = "Bearer resource_metadata=\"https://mcp.tradingview.com/.well-known/oauth-protected-resource/mcp\"";

    public static void main(String[] args) throws Exception {
        everyTool();
        fit();
        voice();
        signIn();
        System.out.println("ConnectorRegression: " + checks + " checks passed");
    }

    static JSONArray listed() throws Exception {
        JSONArray out = new JSONArray();
        for (String[] t : TRADINGVIEW_TOOLS)
            out.put(new JSONObject().put("name", t[0]).put("description", "TradingView " + t[0].replace('_', ' '))
                .put("inputSchema", new JSONObject().put("type", "object").put("properties", new JSONObject().put("symbol", new JSONObject().put("type", "string"))))
                .put("annotations", new JSONObject().put("readOnlyHint", "r".equals(t[1]))));
        return out;
    }

    private static void everyTool() throws Exception {
        JSONArray tools = Mcp.tools("TradingView", "tradingview", listed());
        is(tools.length(), 38, "트레이딩뷰 도구 38개 모두 (전에는 16개)");
        is(tools.getJSONObject(0).getString("function"), "tradingview__list_watchlists", "함수 이름");
        is(tools.getJSONObject(37).getString("tool"), "run_pine_backtest", "마지막 도구도");
        int reads = 0; for (int i = 0; i < tools.length(); i++) if (tools.getJSONObject(i).getBoolean("readOnly")) reads++;
        is(reads, 25, "읽기 도구 25개 (문서의 Read-only)");
        yes(!tools.getJSONObject(2).getBoolean("readOnly"), "get_active_watchlist는 쓰기 (서버가 그렇게 표시)");
        yes(!Mcp.readOnlyTarget(tools.getJSONObject(2)), "서버가 표시했으면 이름(get)보다 표시: 바꾸기 전에 묻는다");
        yes(Mcp.readOnlyTarget(tools.getJSONObject(0)), "list_watchlists는 읽기");
        yes(Mcp.readOnlyTarget(new JSONObject().put("tool", "get_active_watchlist").put("readOnly", false)), "표시를 몰랐던 옛 저장은 이름으로 (전처럼)");
        yes(Mcp.readOnlyTarget(Mcp.tools("X", "x", new JSONArray().put(new JSONObject().put("name", "get_notes"))).getJSONObject(0)), "표시하지 않는 서버는 이름으로");
        yes(tools.getJSONObject(22).getJSONObject("declaration").getString("description").startsWith("[TradingView connector, may change data]"), "create_alert는 바꿀 수 있다고 표시");
        // A large server: every tool, nothing cut.
        JSONArray big = new JSONArray(); for (int i = 0; i < 300; i++) big.put(new JSONObject().put("name", "t" + i).put("description", "d"));
        is(Mcp.tools("Big", "big", big).length(), 300, "도구 300개 서버도 모두");
    }

    private static void fit() throws Exception {
        is(Mcp.FUNCTIONS_MAX, 128, "한 요청 최대 128");
        is(Mcp.room(50), 78, "자기 도구 50개 옆에 78개");
        is(Mcp.room(200), 0, "넘쳐도 0");
        JSONArray decl = new JSONArray(); java.util.Set<String> connector = new java.util.HashSet<>();
        for (int i = 0; i < 100; i++) decl.put(new JSONObject().put("name", "own" + i));
        for (int i = 0; i < 38; i++) { decl.put(new JSONObject().put("name", "tradingview__t" + i)); connector.add("tradingview__t" + i); }
        JSONArray fitted = Mcp.fit(decl, connector, 124);
        is(fitted.length(), 124, "124개로 맞춤");
        is(fitted.getJSONObject(99).getString("name"), "own99", "앱 자기 도구는 모두 남음");
        is(fitted.getJSONObject(123).getString("name"), "tradingview__t23", "커넥터는 뒤에서부터 뺌");
        yes(Mcp.fit(decl, connector, 200) == decl, "들어가면 그대로");
        // Own functions are never left out, even past the ceiling.
        JSONArray own = new JSONArray(); for (int i = 0; i < 130; i++) own.put(new JSONObject().put("name", "own" + i));
        is(Mcp.fit(own, connector, 124).length(), 130, "자기 도구는 안 뺌");
        is(Mcp.names(decl).size(), 138, "이름 모음");
    }

    private static void voice() throws Exception {
        JSONArray tools = Mcp.tools("TradingView", "tradingview", listed());
        GeminiProtocol.Options o = new GeminiProtocol.Options();
        o.connectorTools = new JSONArray(); for (int i = 0; i < tools.length(); i++) o.connectorTools.put(tools.getJSONObject(i).getJSONObject("declaration"));
        o.memory = true; o.archive = true; o.screenView = true; o.think = true;
        JSONArray f = functions(GeminiProtocol.setup("assistant", o, ""));
        int tv = 0; for (int i = 0; i < f.length(); i++) if (f.getJSONObject(i).getString("name").startsWith("tradingview__")) tv++;
        is(tv, 38, "음성 비서에 트레이딩뷰 38개 모두 (전에는 합쳐서 40개까지)");
        yes(f.length() <= Mcp.FUNCTIONS_MAX, "음성 비서 함수 128개 이하: " + f.length());
        yes(has(f, "end_voice_session") && has(f, "hifi"), "자기 함수는 그대로");
        // Many connectors: the voice keeps all its own and fills only up to the ceiling.
        JSONArray many = new JSONArray(); for (int i = 0; i < 200; i++) many.put(new JSONObject().put("name", "c__t" + i).put("description", "d").put("parameters", new JSONObject().put("type", "object")));
        o.connectorTools = many;
        JSONArray g = functions(GeminiProtocol.setup("assistant", o, ""));
        is(g.length(), Mcp.FUNCTIONS_MAX, "커넥터가 많아도 128개에서 멈춤");
        yes(has(g, "end_voice_session") && has(g, "hifi"), "커넥터가 많아도 자기 함수는 모두");
    }

    private static void signIn() throws Exception {
        is(Mcp.address(McpOAuth.TRADINGVIEW), "https://mcp.tradingview.com/mcp", "트레이딩뷰 주소");
        is(McpOAuth.challengeMetadata(CHALLENGE), "https://mcp.tradingview.com/.well-known/oauth-protected-resource/mcp", "401이 알려 준 메타데이터");
        is(McpOAuth.challengeScope(CHALLENGE), "", "401은 범위를 말하지 않음");
        is(McpOAuth.resourceMetadataUrls(McpOAuth.TRADINGVIEW, McpOAuth.challengeMetadata(CHALLENGE)).get(0), "https://mcp.tradingview.com/.well-known/oauth-protected-resource/mcp", "그 주소부터");
        JSONObject target = McpOAuth.resource(new JSONObject(PRM), McpOAuth.TRADINGVIEW, "");
        is(target.getString("resource"), "https://mcp.tradingview.com/mcp", "리소스");
        is(target.getString("issuer"), "https://www.tradingview.com", "로그인 서버");
        is(target.getString("scope"), "", "MCP 서버는 범위를 말하지 않음");
        is(McpOAuth.serverMetadataUrls("https://www.tradingview.com").get(0), "https://www.tradingview.com/.well-known/oauth-authorization-server", "로그인 서버 메타데이터 주소");
        JSONObject server = McpOAuth.server(new JSONObject(ASM), "https://www.tradingview.com");
        is(server.getString("authorize"), "https://www.tradingview.com/mcp/oauth/authorize", "로그인 페이지");
        is(server.getString("token"), "https://www.tradingview.com/mcp/oauth/token", "토큰");
        is(server.getString("register"), "https://www.tradingview.com/mcp/oauth/register", "앱 등록");
        is(server.getString("scopes"), "mcp:read mcp:tools", "로그인 서버의 범위");
        String scope = McpOAuth.scope(target, server);
        is(scope, "mcp:read mcp:tools", "MCP 서버가 말하지 않으면 로그인 서버의 범위로");
        // The 401's or the MCP server's own scopes still come first.
        is(McpOAuth.scope(new JSONObject().put("scope", "files:read"), server), "files:read", "MCP 서버가 말한 범위가 먼저");
        is(McpOAuth.scope(target, null), "", "로그인 서버도 없으면 없음");
        // Registration names the scope (TradingView keeps it: registered with none, it had none), a public client on loopback.
        JSONObject reg = McpOAuth.registration("http://127.0.0.1:43517/callback", "들퍼레", scope);
        is(reg.getString("scope"), "mcp:read mcp:tools", "등록에 범위");
        is(reg.getString("token_endpoint_auth_method"), "none", "비밀 없는 앱");
        is(reg.getJSONArray("redirect_uris").getString(0), "http://127.0.0.1:43517/callback", "폰 안으로만 받음");
        yes(!McpOAuth.registration("http://127.0.0.1:1/callback", "들퍼레").has("scope"), "범위가 없으면 등록에도 없음 (Runpod 그대로)");
        String page = McpOAuth.authorizeUrl(server.getString("authorize"), "abc", "http://127.0.0.1:43517/callback", "s", "v".repeat(43), target.getString("resource"), scope);
        yes(page.startsWith("https://www.tradingview.com/mcp/oauth/authorize?") && (page.contains("scope=mcp%3Aread+mcp%3Atools") || page.contains("scope=mcp%3Aread%20mcp%3Atools")), "로그인 페이지에 범위: " + page);
        yes(page.contains("resource=https%3A%2F%2Fmcp.tradingview.com%2Fmcp") && page.contains("code_challenge_method=S256"), "리소스와 PKCE");
    }

    private static JSONArray functions(JSONObject setup) throws Exception {
        JSONObject s = setup.has("setup") ? setup.getJSONObject("setup") : setup;
        JSONArray tools = s.getJSONArray("tools"), out = new JSONArray();
        for (int i = 0; i < tools.length(); i++) { JSONArray f = tools.getJSONObject(i).optJSONArray("functionDeclarations"); if (f != null) for (int j = 0; j < f.length(); j++) out.put(f.get(j)); }
        return out;
    }
    private static boolean has(JSONArray f, String name) throws Exception { for (int i = 0; i < f.length(); i++) if (name.equals(f.getJSONObject(i).getString("name"))) return true; return false; }
    private static void yes(boolean b, String what) { checks++; if (!b) throw new AssertionError(what); }
    private static void is(Object got, Object want, String what) { checks++; if (got == null ? want != null : !got.equals(want)) throw new AssertionError(what + ": " + got + " ≠ " + want); }
}
