package dev.jun.gyeot.core;

import java.util.List;
import java.util.Map;

/** API 맵 (core/ApiMap): which use reaches which API, the lines the page says, the red and the paid. */
public final class ApiMapRegression {
    private static int checks;
    private static void check(boolean ok, String what) { checks++; if (!ok) throw new AssertionError(what); }
    private static void same(Object want, Object got, String what) { check(want.equals(got), what + ": want ‘" + want + "’, got ‘" + got + "’"); }

    public static void main(String[] args) {
        ApiMap.Api claude = new ApiMap.Api("claude", "Claude", ApiMap.AI, true, "API 키 ••••ab12", ApiMap.Cost.PAID, "claude");
        ApiMap.Api grok = new ApiMap.Api("grok", "Grok", ApiMap.AI, true, "구독 로그인", ApiMap.Cost.PLAN, "grok");
        ApiMap.Api groq = new ApiMap.Api("groq", "Groq", ApiMap.AI, true, "API 키 ••••9f0e", ApiMap.Cost.FREE, "groq");
        ApiMap.Api gemini = new ApiMap.Api("gemini", "Gemini", ApiMap.AI, false, "", ApiMap.Cost.TIER, "key");
        ApiMap.Api phone = new ApiMap.Api(ApiMap.DEVICE, "휴대폰", ApiMap.VOICE, true, "기기 안", ApiMap.Cost.DEVICE, "");
        ApiMap.Api nasdaq = new ApiMap.Api("nasdaq", "Nasdaq · SEC", ApiMap.OPEN, true, "키 없음", ApiMap.Cost.NONE, "");
        List<ApiMap.Api> apis = List.of(nasdaq, claude, grok, groq, gemini, phone);

        ApiMap.Use main = new ApiMap.Use("main", ApiMap.TALK, "메인 대화", "Claude · Opus 5.5 · 높음", "다음 큰 모델로 한 번", List.of("claude", "grok"), "");
        ApiMap.Use buddy = new ApiMap.Use("buddy", ApiMap.TALK, "퍼레 두뇌", "Grok · Grok 4.7", "GPT OSS", List.of("grok", "groq"), "");
        ApiMap.Use ear = new ApiMap.Use("ear", ApiMap.EARS, "퍼레 귀", "Gemini Transcribe Live 1", "Groq Whisper", List.of("gemini", "groq"), "");
        ApiMap.Use mic = new ApiMap.Use("mic", ApiMap.EARS, "입력창 마이크", "휴대폰 음성 인식", "", List.of(ApiMap.DEVICE), "");
        ApiMap.Use chores = new ApiMap.Use("chores", ApiMap.BACKGROUND, "잡일", "Groq · GPT OSS 120B", "Gemma 4 → Flash-Lite", List.of("groq", "gemini"), "");
        ApiMap.Use radar = new ApiMap.Use("radar", ApiMap.BACKGROUND, "메타 레이더", "", "", List.of("nasdaq", "grok"), "");
        List<ApiMap.Use> uses = List.of(main, buddy, ear, mic, chores, radar);

        // Which uses reach an API: those that go to it now first, then those it stands in for, each once.
        same(List.of("buddy", "main", "radar"), ApiMap.usesOf("grok", uses).stream().map(ApiMap.Use::id).toList(), "Grok: 퍼레 now, then 메인 대화 and the radar");
        same(List.of("chores", "buddy", "ear"), ApiMap.usesOf("groq", uses).stream().map(ApiMap.Use::id).toList(), "Groq: 잡일 now, the rest stand-ins");
        same(List.of(), ApiMap.usesOf("openrouter", uses), "an API nobody uses");
        same(2, ApiMap.leading("grok", uses) + ApiMap.leading("claude", uses), "leading counts the first API only");

        // The names under an API, cut after max.
        same("퍼레 두뇌, 메인 대화 외 1", ApiMap.names(ApiMap.usesOf("grok", uses), 2), "names, then how many more");
        same("메인 대화", ApiMap.names(List.of(main), 3), "one name");
        same("", ApiMap.names(List.of(), 3), "none");

        // An API's line.
        same("구독 로그인 · 지금 1곳 · 대신 2곳", ApiMap.apiLine(grok, uses), "a sign-in used now and as a stand-in (구독 said once)");
        same("API 키 ••••ab12 · 유료 · 지금 1곳", ApiMap.apiLine(claude, uses), "a paid key");
        same("연결 안 됨 · 쓰려는 곳 1", ApiMap.apiLine(gemini, uses), "not connected, a use waits on it");
        ApiMap.Api openrouter = new ApiMap.Api("openrouter", "OpenRouter", ApiMap.VOICE, true, "API 키 ••••1c96", ApiMap.Cost.PAID, "openrouter");
        same("API 키 ••••1c96 · 유료 · 쓰는 곳 없음", ApiMap.apiLine(openrouter, uses), "connected, used by nothing");
        same("키 없음 · 지금 1곳", ApiMap.apiLine(nasdaq, uses), "no cost word for public data");
        ApiMap.Api plan = new ApiMap.Api("x", "X", ApiMap.AI, true, "구독 로그인 · 구독", ApiMap.Cost.PLAN, "");
        same("구독 로그인 · 구독 · 쓰는 곳 없음", ApiMap.apiLine(plan, uses), "the cost word is not said twice");

        // An account or a connector no use row names says what it is for.
        ApiMap.Api github = new ApiMap.Api("github", "GitHub", ApiMap.SERVICE, true, "로그인됨", ApiMap.Cost.NONE, "github", "작업창·메인 대화가 저장소를 읽고 고침");
        same("로그인됨 · 작업창·메인 대화가 저장소를 읽고 고침", ApiMap.apiLine(github, uses), "an account's role");
        ApiMap.Api drive = new ApiMap.Api("drive", "Google Drive", ApiMap.SERVICE, false, "연결 안 됨", ApiMap.Cost.NONE, "drive", "앱 백업 · 파일 첨부");
        same("연결 안 됨 · 앱 백업 · 파일 첨부", ApiMap.apiLine(drive, uses), "not connected, what it would be for");
        check(new ApiMap.Api("a", "A", ApiMap.AI, true, null, null, null).role().isEmpty(), "the short form has no role, nulls are empty");

        // A use's line.
        same("Claude · Opus 5.5 · 높음", ApiMap.useLine(main), "now only: who takes over is not on the row");
        same("Claude · Opus 5.5 · 높음 · 안 되면 다음 큰 모델로 한 번", ApiMap.useDetail(main), "read out whole");
        ApiMap.Use follows = new ApiMap.Use("board", ApiMap.TALK, "판서 AI", "Grok · Grok 4.7", "", List.of("grok"), "메인 대화 따라감");
        same("Grok · Grok 4.7 · 메인 대화 따라감", ApiMap.useLine(follows), "why it is so, in a few words");
        same("휴대폰 음성 인식", ApiMap.useLine(mic), "nothing takes over");
        same("고르지 않음", ApiMap.useLine(radar), "nothing chosen");

        // Red: a use whose API now is not connected; the phone is always there; paid: a connected paid key now.
        check(ApiMap.waiting(ear, apis), "퍼레 귀 waits on Gemini");
        check(!ApiMap.waiting(mic, apis) && !ApiMap.waiting(main, apis), "the phone and a connected API do not wait");
        check(ApiMap.paid(main, apis) && !ApiMap.paid(buddy, apis) && !ApiMap.paid(ear, apis), "only a connected paid key is paid");
        same("연결 3곳 · 기능 6곳 · 유료 1곳 · 연결 필요 1곳", ApiMap.summary(apis, uses), "the summary (the phone and public data are not connections)");
        same("[3, 6, 1, 1]", java.util.Arrays.toString(ApiMap.counts(apis, uses)), "the summary's numbers");

        // The dot of a use: red waits, orange a paid key, green there, gray none.
        same(ApiMap.Health.WAITING, ApiMap.health(ear, apis), "퍼레 귀 waits");
        same(ApiMap.Health.PAID, ApiMap.health(main, apis), "메인 대화 on a paid key");
        same(ApiMap.Health.OK, ApiMap.health(buddy, apis), "퍼레 두뇌 on a plan");
        same(ApiMap.Health.OK, ApiMap.health(mic, apis), "the phone is there");
        same(ApiMap.Health.NONE, ApiMap.health(new ApiMap.Use("n", ApiMap.TALK, "N", "", "", List.of(), ""), apis), "nothing to go to");

        // The API's sections: used, waited on, connected unused, neither (folded), public data.
        ApiMap.Api liquid = new ApiMap.Api("liquid", "Liquid AI", ApiMap.VOICE, false, "", ApiMap.Cost.PAID, "liquid", "디시전 모델");
        List<ApiMap.Api> all = List.of(nasdaq, claude, grok, groq, gemini, phone, openrouter, liquid);
        same(ApiMap.State.USED, ApiMap.state(grok, uses), "Grok is used");
        same(ApiMap.State.WAITING, ApiMap.state(gemini, uses), "Gemini is waited on");
        same(ApiMap.State.IDLE, ApiMap.state(openrouter, uses), "OpenRouter is there, unused");
        same(ApiMap.State.OFF, ApiMap.state(liquid, uses), "Liquid is neither");
        same(ApiMap.State.OPEN, ApiMap.state(nasdaq, uses), "public data");
        same(List.of(ApiMap.State.USED, ApiMap.State.WAITING, ApiMap.State.IDLE, ApiMap.State.OFF, ApiMap.State.OPEN), List.copyOf(ApiMap.byState(all, uses).keySet()), "sections in order");
        same(List.of("grok", "groq", "claude", "device"), ApiMap.byState(all, uses).get(ApiMap.State.USED).stream().map(ApiMap.Api::id).toList(), "used, the most used first (ties as given)");
        same("1곳", ApiMap.count(nasdaq, uses), "public data is read beside, not in its stead");
        // Their one lines and counts.
        same("구독 로그인 · 퍼레 두뇌, 메인 대화, 메타 레이더", ApiMap.apiShort(grok, uses), "how, then where");
        same("1곳 · 대신 2", ApiMap.count(grok, uses), "now and taking over");
        same("대신 2", ApiMap.count(new ApiMap.Api("x", "X", ApiMap.AI, true, "", ApiMap.Cost.NONE, ""), List.of(
            new ApiMap.Use("a", ApiMap.TALK, "A", "", "", List.of("y", "x"), ""), new ApiMap.Use("b", ApiMap.TALK, "B", "", "", List.of("y", "x"), ""))), "only taking over");
        same("퍼레 귀", ApiMap.apiShort(gemini, uses), "waited on: who waits (the stand-ins are not)");
        same("API 키 ••••1c96 · 쓰는 곳 없음", ApiMap.apiShort(openrouter, uses), "unused");
        same("디시전 모델", ApiMap.apiShort(liquid, uses), "neither: what it is for");
        same("", ApiMap.count(liquid, uses), "nothing goes to it");
        same("연결 0곳 · 기능 0곳", ApiMap.summary(List.of(), List.of()), "an empty map");

        // Groups in the page's order, each API once, an unknown group last.
        ApiMap.Api odd = new ApiMap.Api("odd", "Odd", "다른 것", true, "", ApiMap.Cost.NONE, "");
        Map<String, List<ApiMap.Api>> kinds = ApiMap.byKind(List.of(nasdaq, odd, claude, phone, grok));
        same(List.of(ApiMap.AI, ApiMap.VOICE, ApiMap.OPEN, "다른 것"), List.copyOf(kinds.keySet()), "groups in order, the empty ones left out");
        same(List.of("claude", "grok"), kinds.get(ApiMap.AI).stream().map(ApiMap.Api::id).toList(), "in the order given");
        same(List.of(ApiMap.TALK, ApiMap.EARS, ApiMap.BACKGROUND), List.copyOf(ApiMap.byArea(uses).keySet()), "areas in order");

        // A key is said by its last four only.
        same("••••1c96", ApiMap.keyTail("sk-or-v1-0123456789abcdef1c96"), "last four");
        same("••••", ApiMap.keyTail("short"), "a short key says nothing of itself");
        same("••••", ApiMap.keyTail(null), "none");
        check(!ApiMap.keyTail("sk-or-v1-0123456789abcdef1c96").contains("sk-or"), "never the start of a key");

        // The Use record keeps what it was given, never null.
        ApiMap.Use bare = new ApiMap.Use("b", ApiMap.TALK, "B", null, null, null, null);
        check(bare.apis().isEmpty() && bare.first().isEmpty() && bare.now().isEmpty() && bare.then().isEmpty() && bare.note().isEmpty(), "nulls are empty");
        System.out.println("API map regression checks passed: " + checks);
    }
}
