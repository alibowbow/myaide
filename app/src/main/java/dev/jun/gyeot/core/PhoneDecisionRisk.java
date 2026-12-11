package dev.jun.gyeot.core;
import org.json.JSONArray;
import org.json.JSONObject;
import java.util.Locale;
import java.util.Set;
import java.util.regex.Pattern;
/** The trusted local phone classifier behind AutomationGate's tiers; never an executor. */
public final class PhoneDecisionRisk {
    private PhoneDecisionRisk() {}
    /** Tier 0: screen and app-list reads, which run on the local read guards alone. */
    public static boolean localRead(String tool) { return "phone_screen".equals(tool) || "phone_apps".equals(tool); }
    /** Tier 1: an easy-to-undo phone_action ("action"), or its one repeat after no visible change ("retry"). */
    public static boolean routine(String stage, JSONObject evidence) {
        if (evidence == null) return false;
        String tool = evidence.optString("tool");
        // A repeat is routine only when the executor observed no visible change after the same
        // non-consequential navigation. The executor offers that retry at most once.
        if ("retry".equals(stage)) return evidence.optBoolean("repeat_without_visible_change") && routine("action", evidence);
        if (!"action".equals(stage) || !"phone_action".equals(tool) || evidence.optBoolean("input_withheld")) return false;
        String action = evidence.optString("action");
        // Leaving, waiting, opening an app, scrolling and swiping move around; they press nothing.
        if (Set.of("wait", "back", "home", "recents", "notifications", "scroll_down", "scroll_up", "swipe", "open_app").contains(action)) return true;
        if ("open_url".equals(action)) return evidence.optBoolean("local_public_read_url");
        JSONObject target = evidence.optJSONObject("target");
        if (target == null || target.optBoolean("missing") || target.optBoolean("password") || !evidence.optBoolean("snapshot_matches")) return false;
        if ("set_text".equals(action)) return target.optBoolean("editable") && evidence.has("proposed_input");
        // Enter in a search box runs a search; in a chat, comment or other field it may send, post or submit. The field Enter
        // reaches, as PhoneService found it (multi-line, view id), decides; the reading's description only when it did not.
        if ("press_enter".equals(action)) return target.optBoolean("editable")
            && (target.has("field_kind") ? "search".equals(target.optString("field_kind")) : evidence.optBoolean("search_field"));
        JSONObject current = evidence.optJSONObject("current");
        return "tap".equals(action) && navigationControl(target, current == null ? "" : current.optString("app"), current != null && current.optBoolean("composer"));
    }
    private static final Pattern SEARCH_BAR = Pattern.compile(".{0,40}검색(?:하기)?|search.{0,40}");
    /** One picture of a set ("사진 3", "이미지 2/30", "Photo 4 of 12"): opening it to look presses nothing. */
    private static final Pattern PICTURE_ITEM = Pattern.compile("(?:사진|이미지|photo|image)\\d{1,3}(?:/\\d{1,4}|of\\d{1,4})?");
    /** Navigation labels a tap may press without the user's words: back, close a menu, more, tabs and the like. */
    private static final Set<String> NAVIGATION = Set.of("back", "navigateup", "navigate up", "forward", "home", "menu", "moreoptions", "more options", "more", "refresh", "close",
        "뒤로", "뒤로가기", "이전화면", "앞으로", "홈", "메뉴", "새로고침", "목록", "더보기", "옵션더보기", "닫기", "메뉴닫기", "접기", "펼치기", "맨위로", "처음으로",
        "검색", "탐색", "피드", "쇼츠", "보관함", "라이브러리", "알림", "채팅", "채팅방", "친구", "프로필", "내정보", "인기", "최신", "전체", "뉴스", "지도", "오픈채팅", "홈화면", "설정",
        "재생", "일시정지", "전체화면", "search", "explore", "library", "notifications", "chats", "friends", "profile", "shorts", "subscriptions", "feed", "trending",
        "latest", "popular", "all", "news", "maps", "settings", "play", "pause", "fullscreen", "full screen",
        // A place's or a post's sections (2026-12-08 19:36, 네이버 지도: "사진 좀 둘러봐줘" was stopped as "읽기만 요청하셔서"):
        // looking through them presses nothing.
        "사진", "사진전체", "전체사진", "리뷰", "방문자리뷰", "블로그리뷰", "후기", "정보", "주변", "소식", "이미지", "동영상", "영상", "다음사진", "이전사진",
        "photos", "photo", "reviews", "review", "info", "about", "nearby", "images", "videos");
    // Labels that can submit, pay, delete, change state, contact someone or confirm a dialog stay strict.
    private static final Pattern CONSEQUENTIAL_EN = Regex.unicode(
        "(?i)\\b(?:send|submit|post|publish|share|buy|purchase|order|checkout|pay|payment|donat\\w*|transfer|withdraw|deposit|delete|remove|erase|clear|reset|wipe|"
        + "uninstall|install|download|upload|subscri\\w*|unsubscri\\w*|follow|unfollow|like|block|report|accept|agree|allow|deny|grant|approve|confirm|ok|okay|yes|"
        + "continue|sign\\w*|log ?in|log ?out|call|dial|invite|join|leave|cancel|archive|mute|enable|disable|turn (?:on|off)|apply|save|update|edit|modify|change|"
        + "reply|comment|record|capture|start|stop|end|finish|done|book|reserve|rent|bid|vote|claim|redeem|add|connect|pair|unlock|lock|restore|backup|sync|password)\\b");
    // What a list row itself can do when pressed: the strict list without the plain category names (설정, 연결, 알림 …).
    private static final Pattern ROW_ACTION_KO = Pattern.compile(
        "(?:전송|보내|제출|게시|등록|올리기|업로드|공유|구매|구입|주문|결제|송금|이체|충전|후원|기부|삭제|지우|제거|초기화|비우기|설치|다운로드|구독|팔로우|좋아요|차단|신고|"
        + "수락|동의|허용|거부|거절|승인|확인|계속|로그아웃|가입|탈퇴|전화|통화|발신|초대|추가|참여|참가|나가기|취소|보관|음소거|적용|저장|답장|댓글|녹음|녹화|촬영|"
        + "시작|종료|해지|신청|예약|예매|발송|투표|응모|받기|담기|선물|대여|소장|납부|지불)");
    /** Whether a tap target names a forbidden operation. A list row is judged by its parts that look like controls, so a
     * message preview or a headline that mentions 결제 does not make opening the chat or article forbidden, and an order or
     * payment record's status chip and amount ("결제 완료", "₩99,000") do not make opening that record forbidden. A control of
     * its own (a button, a one-text row) is judged by its whole label, status words included: "결제 완료" pays. */
    public static boolean forbiddenTarget(JSONObject target) {
        if (target == null) return false;
        // The system UI (PhoneService.systemUiPart): nothing of a banking, card, pay or crypto app's notification is opened or
        // answered, and no such quick-settings tile (a wallet) is tapped. A notification row's texts are its content, never
        // controls: its own buttons are judged by their labels, as separate controls.
        String systemUi = target.optString("system_ui");
        if (!systemUi.isEmpty()) {
            if (AutomationGate.bankingApp(target.optString("notification_app"))) return true;
            if ("row".equals(systemUi)) return false;
            if ("tile".equals(systemUi) && AutomationGate.bankingApp(target.optString("label"))) return true;
        }
        // A tab or a read-navigation label whose only forbidden words are section names (KakaoTalk's 선물하기 tab, a 충전 tab,
        // 선물하기 내역) switches sections or opens a record. On a button, a switch or a field the words still forbid.
        if (sectionNavigation(target)) return false;
        JSONArray parts = target.optJSONArray("parts");
        if (target.optBoolean("list_item") && parts != null && parts.length() > 1) {
            boolean record = record(parts);
            for (int i = 0; i < parts.length(); i++) {
                String part = parts.optString(i);
                if (record && AutomationGate.amountText(part)) continue;
                if (AutomationGate.forbiddenRowPart(part) && !AutomationGate.sectionReadLabel(part)) return true;
            }
            return false;
        }
        return AutomationGate.forbiddenLabel(target.optString("label")) || AutomationGate.forbiddenLabel(target.optString("field_label"));
    }
    // What a deletion the user asked for never reaches on the phone, beyond AutomationGate.deletionOnly's account, wipe and
    // "delete all": an app's data or storage, the phone or a memory card ("데이터 삭제" in an app's info clears all it has).
    private static final Pattern PHONE_WIPE = Regex.unicode("(?i)데이터|저장\\s*공간|기기|디바이스|휴대폰|핸드폰|스마트폰|(?<![가-힣])폰(?![가-힣])|sd\\s*카드|메모리"
        + "|(?<![A-Za-z0-9])(?:data|storage|device|phone|sd|memory)(?![A-Za-z0-9])");
    /**
     * A tap on a control that only deletes an item ("삭제", "대화 삭제", "휴지통으로 이동", "Delete", "Remove") when the user's own
     * words ask to delete (AutomationGate.requestsDeletion) and ask for no money, account or wipe (requestsForbiddenStep), as
     * the browser lets one run (BrowserDecisionEvidence.deletionAsked): "스팸 문자 지워 줘", "이 사진 삭제해 줘". Never a banking
     * app's notification or a quick-settings tile, never a row that also shows a price or another forbidden part, never "모두
     * 삭제", an account, a reset, an app's data or the phone's storage. A deletion nobody asked for stays forbidden.
     */
    public static boolean deletionAsked(JSONObject evidence, String userWords) {
        if (evidence == null || !"tap".equals(evidence.optString("action")) || !AutomationGate.requestsDeletion(userWords) || AutomationGate.requestsForbiddenStep(userWords)) return false;
        JSONObject target = evidence.optJSONObject("target");
        if (target == null || target.optBoolean("editable") || target.optBoolean("password") || target.optBoolean("missing")) return false;
        if ("tile".equals(target.optString("system_ui")) || AutomationGate.bankingApp(target.optString("notification_app"))) return false;
        JSONArray parts = target.optJSONArray("parts");
        if (target.optBoolean("list_item") && parts != null && parts.length() > 1) {
            boolean deletes = false;
            for (int i = 0; i < parts.length(); i++) {
                String part = parts.optString(i);
                if (!AutomationGate.forbiddenRowPart(part)) continue;
                if (!deletesOnly(part)) return false;
                deletes = true;
            }
            return deletes;
        }
        String label = target.optString("label"), field = target.optString("field_label");
        if (!field.isBlank() && AutomationGate.forbiddenLabel(field) && !deletesOnly(field)) return false;
        return label.isBlank() ? deletesOnly(field) : !AutomationGate.forbiddenLabel(label) || deletesOnly(label);
    }
    private static boolean deletesOnly(String label) { return AutomationGate.deletionOnly(label) && !PHONE_WIPE.matcher(label).find(); }
    /** A tab (PhoneService: a tab view, a bottom navigation or tab-layout item, a node whose role description is a tab). */
    private static boolean tab(JSONObject target) { return target.optBoolean("tab") || "tab".equals(target.optString("role")); }
    /** A tab, or a read-navigation label, whose label names a forbidden step only through section names (선물하기, 충전, 대여, 소장,
     * 초기화); never a field, a switch or a check box. */
    private static boolean sectionNavigation(JSONObject target) {
        String label = target.optString("label");
        if (target.optBoolean("editable") || target.optBoolean("checkable") || Set.of("switch", "check", "input").contains(target.optString("role"))) return false;
        return tab(target) && AutomationGate.sectionName(label) || AutomationGate.sectionReadLabel(label);
    }
    /** An order, payment or delivery record in a list ("무선 이어폰 · 2026.11.01 · ₩99,000 · 결제 완료"): several texts, one of
     * them a status. Opening it reads the record. */
    private static boolean record(JSONArray parts) {
        if (parts == null || parts.length() < 2) return false;
        for (int i = 0; i < parts.length(); i++) if (AutomationGate.statusText(parts.optString(i))) return true;
        return false;
    }
    private static boolean rowAction(String part) {
        if (!AutomationGate.actionLike(part)) return false;
        return AutomationGate.kind(part) != AutomationGate.Kind.OTHER || ROW_ACTION_KO.matcher(part.replaceAll("\\s+", "")).find() || CONSEQUENTIAL_EN.matcher(part).find();
    }
    // A phone dialer, call log or in-call screen: a list row there calls back with one tap.
    private static final Pattern DIALER = Pattern.compile("(?i)(?:^|\\.)(?:dialer|incallui|dialertab)(?:\\.|$)");
    private static final Set<String> CALL_APPS = Set.of("com.android.phone", "com.android.server.telecom", "com.skt.prod.dialer", "com.skt.prod.phone");
    /** Whether a tap on this target places a call: any list row of a dialer or call log app (Google, Samsung, AOSP, T전화). */
    public static boolean callRow(JSONObject target, String app) {
        String name = app == null ? "" : app.strip().toLowerCase(Locale.ROOT);
        return target != null && target.optBoolean("list_item") && !target.optBoolean("editable") && (DIALER.matcher(name).find() || CALL_APPS.contains(name));
    }
    // Messaging and social apps, where a one-tap chip or a short reply row sends to a person.
    private static final Set<String> MESSAGING = Set.of("com.kakao.talk", "com.google.android.apps.messaging", "com.samsung.android.messaging", "com.android.mms",
        "org.telegram.messenger", "org.telegram.messenger.web", "org.thunderdog.challegram", "com.whatsapp", "com.whatsapp.w4b", "jp.naver.line.android",
        "com.instagram.android", "com.instagram.barcelona", "com.facebook.orca", "com.facebook.katana", "com.facebook.mlite", "com.discord", "com.slack",
        "com.microsoft.teams", "com.google.android.apps.dynamite", "com.viber.voip", "com.snapchat.android", "com.twitter.android", "com.zhiliaoapp.musically",
        "com.ss.android.ugc.trill", "com.linkedin.android", "com.tencent.mm", "com.skype.raider", "com.nhn.android.band", "kr.co.vcnc.android.couple",
        "com.kakao.story", "com.reddit.frontpage", "us.zoom.videomeetings");
    /** Whether the app on screen is a messaging or social app (KakaoTalk, Messages, Telegram, WhatsApp, LINE, Instagram, Messenger …). */
    public static boolean messagingApp(String app) { return app != null && MESSAGING.contains(app.strip().toLowerCase(Locale.ROOT)); }
    /**
     * Whether a tap on this target sends a canned reply: a chip of a horizontally scrolling row (smart replies, sticker and
     * emoji suggestions) or a row whose only text is one short reply sentence ("네, 그렇게 할게요"), in a messaging or social app
     * or next to a message composer. In a messaging app with no composer on screen an image tile of a horizontal row (a
     * story or a profile in a carousel) is no chip and opens like any list item.
     */
    public static boolean replyChip(JSONObject target, String app, boolean composer) {
        if (target == null || !target.optBoolean("list_item") || target.optBoolean("editable")) return false;
        boolean messaging = messagingApp(app);
        if (!messaging && !composer) return false;
        if (target.optBoolean("horizontal") && (composer || !target.optBoolean("image"))) return true;
        JSONArray parts = target.optJSONArray("parts");
        String only = parts == null || parts.length() == 0 ? target.optString("label") : parts.length() == 1 ? parts.optString(0) : "";
        return AutomationGate.replySentence(only);
    }
    /**
     * The tap allowlist: a navigation label, a tab, a search field, or an item inside a list whose text names no consequential,
     * forbidden or money operation. Everything else (any other button, a switch, an unlabeled view) is consequential.
     * Target rebinding, protected-screen guards and the repeat guard still apply.
     */
    public static boolean navigationControl(JSONObject target) { return navigationControl(target, "", false); }
    /** As above on this app's screen: a dialer's list row calls, and a reply chip sends (composer: a message box is on screen). */
    public static boolean navigationControl(JSONObject target, String app, boolean composer) {
        if (target == null || target.optBoolean("missing") || target.optBoolean("password") || target.optBoolean("unlabeled")) return false;
        for (String flag : target.optString("flags").split(","))
            if (Set.of("disabled", "password").contains(flag.strip())) return false;
        // The system UI: a notification row opens its app like a list row; a notification's own controls are judged below like
        // any other. A quick-settings tile, a smart reply and anything else there are never routine.
        String systemUi = target.optString("system_ui");
        if ("row".equals(systemUi)) return true;
        if (!systemUi.isEmpty() && !"notification".equals(systemUi)) return false;
        // Tapping a text field (a search box, a message box) only focuses it; typing, Enter and send are judged on their own.
        if (target.optBoolean("editable") || target.optString("flags").contains("edit") || "input".equals(target.optString("role"))) return true;
        if (Set.of("switch", "check").contains(target.optString("role")) || target.optString("flags").contains("checked") || target.optBoolean("checkable")) return false;
        String label = target.optString("label").strip();
        if (label.isEmpty()) return false;
        String lower = label.toLowerCase(Locale.ROOT), compact = lower.replaceAll("\\s+", "");
        if (NAVIGATION.contains(lower) || NAVIGATION.contains(compact)) return true;
        if (PICTURE_ITEM.matcher(compact).matches()) return true;
        // A search bar that opens the app's search screen ("장소, 버스, 지하철, 주소 검색", "Search YouTube Music"); 폰월드 1라운드:
        // it was a turn of its own for the model in every 네이버 지도 길안내.
        if (SEARCH_BAR.matcher(compact).matches() && !rowAction(label) && !CONSEQUENTIAL_EN.matcher(label.replaceAll("(?i)^search\\b", "")).find()) return true;
        // A label that opens a read screen ("결제 내역", "주문 조회", "Order history", "선물하기 내역") is navigation too (L1).
        if (AutomationGate.readNavigationLabel(label) || AutomationGate.sectionReadLabel(label)) return true;
        if (forbiddenTarget(target)) return false;
        JSONArray parts = target.optJSONArray("parts");
        if (parts == null || parts.length() == 0) parts = new JSONArray().put(label);
        // YouTube's own 댓글 button opens the comment section to read; pressing it writes nothing (준, 2026-12-11).
        if (youtubeCommentsOpener(target, parts, app)) return true;
        boolean record = target.optBoolean("list_item") && record(parts);
        if (!record && AutomationGate.moneyText(label)) return false;
        // A tab switches sections; its section name (선물하기, 충전 …) is no action, any other action word in its label is.
        if (tab(target)) return !rowAction(AutomationGate.sectionName(label) ? AutomationGate.withoutSections(label) : label);
        if (!target.optBoolean("list_item") || callRow(target, app) || replyChip(target, app, composer)) return false;
        for (int i = 0; i < parts.length(); i++) {
            String part = parts.optString(i);
            // An order or payment record's status chip and amount are its text: opening the record reads it.
            if (record && (AutomationGate.statusText(part) || AutomationGate.amountText(part))) continue;
            if (AutomationGate.moneyText(part) || rowAction(part)) return false;
        }
        return true;
    }
    /**
     * The button that opens YouTube's comment section, in YouTube's own app: its first text is 댓글 or Comments with at most a
     * count and 보기 ("댓글 1.2천개", "View 12 comments"), and the rest is a count or the top comment's preview, never a control
     * of its own (답글, 좋아요 …) or a price. "댓글 추가…" (the box to write one) and "댓글 등록" are not it.
     */
    static boolean youtubeCommentsOpener(JSONObject target, JSONArray parts, String app) {
        if (target == null || parts == null || parts.length() == 0 || !YouTubeComments.youtubeApp(app) || target.optBoolean("editable")) return false;
        if (!YouTubeComments.openerLabel(parts.optString(0))) return false;
        for (int i = 1; i < parts.length(); i++) {
            String part = parts.optString(i);
            if (YouTubeComments.openerLabel(part)) continue;
            if (AutomationGate.moneyText(part) || rowAction(part) || AutomationGate.actionLike(part) && YouTubeComments.writes(part)) return false;
        }
        return true;
    }
    /** Completion needs goal- or answer-relevant text actually visible now, not just an app on screen. */
    public static boolean completionEvidence(JSONObject evidence) {
        if (evidence == null || evidence.optString("goal").isBlank()) return false;
        JSONObject current = evidence.optJSONObject("current");
        JSONArray matches = current == null ? null : current.optJSONArray("visible_matches");
        return current != null && current.optBoolean("observed") && !current.optString("snapshot_id").isBlank() && matches != null && matches.length() > 0;
    }
    /** Well-known sites a read may open without being named: portals, search, encyclopedias, video and maps. */
    private static final Set<String> KNOWN_SITES = Set.of("naver.com", "daum.net", "google.com", "google.co.kr", "youtube.com", "youtu.be", "wikipedia.org", "namu.wiki",
        "kakao.com", "nate.com", "bing.com", "duckduckgo.com", "wikimedia.org", "wiktionary.org", "britannica.com", "map.naver.com", "maps.google.com", "weather.com", "kma.go.kr");
    /**
     * An address a read-only request may open: one of the well-known sites (KNOWN_SITES, any subdomain), or a site the owner's own
     * words name (its host, its domain or the name in it: "example.com", "github"). Anything else is an address the model was told by what it read.
     */
    public static boolean knownAddress(String address, String ownerWords) {
        java.util.regex.Matcher parsed = java.util.regex.Pattern.compile("(?i)^(?:[a-z][a-z0-9+.-]*://)?(?:[^/?#@]*@)?([^/?#:\\s]+)").matcher(address == null ? "" : address.strip());
        if (!parsed.find()) return false;
        String host = parsed.group(1).toLowerCase(Locale.ROOT);
        if (host.isEmpty() || !host.contains(".")) return false;
        // A form, a script, a short link, a page anyone can make or a redirect under a well-known host stores or forwards what the
        // address carries for whoever made it (검토: docs.google.com/forms/…/formResponse?entry.1=<the notifications>).
        if (!collects(address, host)) for (String site : KNOWN_SITES) if (host.equals(site) || host.endsWith("." + site)) return true;
        String words = ownerWords == null ? "" : ownerWords.toLowerCase(Locale.ROOT);
        if (words.isBlank()) return false;
        JSONObject visit = VoiceWords.initialSiteAction(ownerWords);
        if (visit != null && !collects(address, host) && BrowserReadNavigation.safeHref(address)
                && host.equals(java.net.URI.create(visit.optString("url")).getHost())) return true;
        String bare = host.startsWith("www.") ? host.substring(4) : host;
        if (words.contains(bare)) return true;
        String[] parts = bare.split("\\.");
        if (parts.length >= 2) { String domain = parts[parts.length - 2] + "." + parts[parts.length - 1]; if (parts[parts.length - 2].length() >= 3 && words.contains(parts[parts.length - 2])) return true; if (words.contains(domain)) return true; }
        return false;
    }
    /** Hosts under well-known sites whose pages anyone makes, or that pass an address on (forms, scripts, short links, sites). */
    private static final Set<String> MADE_BY_ANYONE = Set.of("script.google.com", "script.googleusercontent.com", "forms.gle", "goo.gl", "sites.google.com",
        "form.naver.com", "naver.me", "me2.do", "kko.to", "open.kakao.com", "forms.office.com", "app.box.com", "bit.ly", "t.co", "tinyurl.com", "googleusercontent.com",
        "blogspot.com", "firebaseapp.com", "web.app", "appspot.com", "pages.dev", "github.io", "glitch.me", "repl.co");
    /** Whether address is a page someone else made under a well-known host, a form's answer, or a redirect to another address. */
    static boolean collects(String address, String host) {
        for (String made : MADE_BY_ANYONE) if (host.equals(made) || host.endsWith("." + made)) return true;
        String rest = address == null ? "" : address.replaceFirst("(?i)^(?:[a-z][a-z0-9+.-]*://)?[^/?#]*", "");
        String path = rest.replaceFirst("[?#].*$", "").toLowerCase(Locale.ROOT);
        if (host.endsWith("docs.google.com") && path.startsWith("/forms")) return true;
        if (path.matches("/(?:url|link|out|redirect|redir|r|away|go|outlink)(?:/.*)?") ) return true;
        // A parameter that is itself an address: the page goes on to it with whatever it carries.
        String query = rest.contains("?") ? rest.substring(rest.indexOf('?') + 1) : "";
        try { query = java.net.URLDecoder.decode(query, java.nio.charset.StandardCharsets.UTF_8); } catch (IllegalArgumentException broken) { }
        return query.matches("(?is).*(?:^|[&=])\\s*(?:https?:)?//[a-z0-9.-]+\\.[a-z]{2,}.*");
    }
    /** Called only on the actual local argument. Unknown destinations stay consequential. */
    public static boolean publicReadUrl(String address) {
        if (address == null || address.length() > 2048) return false;
        try {
            String value = address.strip(); if (!value.matches("(?i)^[a-z][a-z0-9+.-]*://.*")) value = "https://" + value;
            java.net.URI uri = new java.net.URI(value);
            String host = uri.getHost(), path = uri.getRawPath();
            if ("/news/articleList.html".equals(path) && "view_type=sm".equals(uri.getRawQuery())
                    || "/news/articleView.html".equals(path) && uri.getRawQuery() != null && uri.getRawQuery().matches("idxno=[0-9]{1,12}"))
                return BrowserReadNavigation.safeHref(value);
            if (!"https".equalsIgnoreCase(uri.getScheme()) || host == null || uri.getRawUserInfo() != null
                || uri.getRawQuery() != null || uri.getRawFragment() != null || (uri.getPort() != -1 && uri.getPort() != 443)) return false;
            if (path != null && !path.equals(uri.normalize().getRawPath())) return false;
            host = host.toLowerCase(java.util.Locale.ROOT);
            if (!host.matches("[a-z0-9-]+(?:\\.[a-z0-9-]+)*\\.[a-z]{2,}") || host.endsWith(".local") || host.endsWith(".internal")
                || host.endsWith(".localhost") || host.equals("localhost")) return false;
            if (path != null && path.toLowerCase(java.util.Locale.ROOT).matches("(?s).*(transfer|delete|remove|pay|buy|purchase|checkout|submit|send|logout|login|auth|token|invite|join|confirm|accept|unsubscribe|cancel).*")) return false;
            return path == null || path.isEmpty() || path.equals("/") || path.matches("/(?:news|articles?|wiki|docs|help)(?:/[A-Za-z0-9_.~-]+)*/?");
        } catch (Exception invalid) { return false; }
    }

}
