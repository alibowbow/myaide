package dev.jun.gyeot.core;

import java.util.List;
import java.util.Set;

/**
 * 휴대폰 보안 · 해킹·좀비폰 방어 (준: "해킹 방어기능 좀비폰 공격 방어 데이터 탈취 방어"): which apps could take over or watch the
 * phone (core/ZombieCheck), the warning on a smishing text or messenger message (core/Smishing), the phone's own settings
 * (core/PhoneRisk.device, installSources), what quietly sends data out (ZombieCheck.traffic) and the Wi-Fi the phone is on
 * (core/WifiRisk: 준, "와이파이 통한 해킹 방어"). Everything here is decided on the
 * phone from what Android tells the app; nothing is sent anywhere. A Samsung/Google system app and an app from a store are never
 * called a suspect for having a power the owner gave it.
 */
public final class PhoneDefenseRegression {
    private static void check(boolean yes, String message) { if (!yes) throw new AssertionError(message); }
    static final long NOW = 1_764_500_000_000L, DAY = 86_400_000L;
    static PhoneRisk.App app(String id, String label, String installer, boolean launcher, boolean accessibility, boolean admin, boolean notifications,
                             Set<String> granted, boolean overlay, boolean installs, long installed) {
        return new PhoneRisk.App(id, label, false, installer, launcher, accessibility, admin, notifications, granted, false, true, overlay, installs, installed, installed);
    }

    public static void main(String[] args) {
        zombies();
        alerts();
        dataTheft();
        device();
        smishing();
        wifi();
        System.out.println("Phone defense regression checks passed");
    }

    private static void zombies() {
        // A remote-control trojan: installed from a file a messenger handed over, no icon, starts at boot, reads the screen and texts.
        var trojan = app("com.android.security.update", "보안 업데이트", "com.kakao.talk", false, true, true, false,
            Set.of("READ_SMS", "RECEIVE_SMS", "SEND_SMS", "RECEIVE_BOOT_COMPLETED", "CALL_PHONE", "READ_CALL_LOG"), true, false, NOW - 2 * DAY);
        // An SMS stealer: notification access and texts, from a browser download.
        var stealer = app("kr.delivery.check", "택배 조회", "com.android.chrome", true, false, false, true, Set.of("RECEIVE_SMS", "READ_SMS"), false, false, NOW - 20 * DAY);
        var vault = app("com.x8bit.bitwarden", "Bitwarden", "com.android.vending", true, true, false, false, Set.of(), true, false, NOW - 400 * DAY);
        var watch = app("com.google.android.apps.wearables.maestro.companion", "Pixel Buds", "com.android.vending", true, false, false, true, Set.of(), false, false, NOW - 90 * DAY);
        var moved = app("com.example.reader", "알림 읽기", "com.sec.android.easyMover", true, false, false, true, Set.of(), false, false, NOW - 30 * DAY);
        var game = app("com.example.game", "게임", "com.sec.android.app.myfiles", true, false, false, false, Set.of("INTERNET"), false, false, NOW - 5 * DAY);
        var hidden = app("com.example.helper", "도우미", "", false, false, false, false, Set.of("RECEIVE_BOOT_COMPLETED", "INTERNET"), false, false, NOW - 3 * DAY);
        var chat = app("com.facebook.orca", "Messenger", "com.android.vending", true, false, false, false, Set.of("RECEIVE_BOOT_COMPLETED"), true, false, NOW - 700 * DAY);
        var sms = app("com.textra", "Textra", "com.android.vending", true, false, false, false, Set.of("SEND_SMS", "READ_SMS", "RECEIVE_SMS"), false, false, NOW - 700 * DAY);
        var samsung = new PhoneRisk.App("com.samsung.accessibility", "접근성", true, "", false, true, false, true, Set.of("SEND_SMS"), false, true, true, true, 0, 0);
        var self = new PhoneRisk.App("dev.jun.gyeot", "들퍼레", false, "", true, true, false, true, Set.of("READ_CONTACTS"), true, true, true, true, NOW, NOW);
        var ranked = ZombieCheck.rank(List.of(vault, watch, samsung, self, game, chat, moved, sms, hidden, stealer, trojan), NOW);
        check(ranked.get(0).app() == trojan && ranked.get(0).level() == ZombieCheck.Level.HIGH, "the trojan first: " + ranked.get(0));
        check(ranked.get(1).app() == stealer && ranked.get(1).level() == ZombieCheck.Level.HIGH, "the SMS stealer next: " + ranked.get(1));
        var t = ranked.get(0);
        check(String.join(" ", t.reasons()).contains("접근성") && String.join(" ", t.reasons()).contains("기기 관리자") && String.join(" ", t.reasons()).contains("문자"), "plain reasons: " + t.reasons());
        check(String.join(" ", t.reasons()).contains("아이콘") && String.join(" ", t.reasons()).contains("스스로"), "hidden + boot said: " + t.reasons());
        check(t.source().contains("카카오톡") && t.source().contains("스토어 밖"), "where it came from: " + t.source());
        check(t.guide().contains("기기 관리자") && t.guide().contains("해제"), "an admin app is released before it can be removed: " + t.guide());
        check(String.join(" ", t.reasons()).contains("2일 전"), "installed lately: " + t.reasons());
        for (var s : ranked) {
            check(s.app() != samsung && s.app() != self, "never a system app or this app: " + s.app().id());
            if (PhoneRisk.fromStore(s.app()) || s.app() == moved) check(s.level() != ZombieCheck.Level.HIGH, "a store or moved app is never a suspect: " + s);
        }
        check(level(ranked, vault) == ZombieCheck.Level.CHECK && find(ranked, vault).guide().contains("직접"), "a store app with accessibility: check, calmly: " + find(ranked, vault));
        check(level(ranked, watch) == ZombieCheck.Level.CHECK, "a store app reading notifications: check");
        check(level(ranked, moved) == ZombieCheck.Level.CHECK && find(ranked, moved).source().contains("스마트 스위치"), "an app moved from the old phone: " + find(ranked, moved));
        check(level(ranked, sms) == ZombieCheck.Level.CHECK, "a store SMS app: check");
        check(level(ranked, hidden) == ZombieCheck.Level.CHECK && find(ranked, hidden).source().contains("알 수 없"), "a hidden app that starts at boot, from nowhere: " + find(ranked, hidden));
        check(level(ranked, game) == ZombieCheck.Level.NOTE, "a sideloaded game with no powers: a note only");
        check(find(ranked, chat) == null, "a store chat app with chat heads is not listed");
        for (int i = 1; i < ranked.size(); i++)
            check(ranked.get(i - 1).level().ordinal() <= ranked.get(i).level().ordinal(), "most serious first: " + ranked);
        // Overlay over a store app is not control; overlay with accessibility outside a store is the fake-screen pair.
        // Samsung's watch plugin, installed by Galaxy Wearable, reads notifications and answers texts for the watch: not a suspect.
        var plugin = app("com.samsung.android.geargplugin", "Galaxy Watch Plugin", "com.samsung.android.app.watchmanager", false, false, false, true,
            Set.of("READ_SMS", "SEND_SMS", "RECEIVE_BOOT_COMPLETED"), false, false, NOW - 3 * DAY);
        var watched = ZombieCheck.rank(List.of(plugin), NOW);
        check(watched.size() == 1 && watched.get(0).level() == ZombieCheck.Level.CHECK && watched.get(0).source().contains("Galaxy Wearable"), "a watch plugin: " + watched);
        check(ZombieCheck.alert(plugin, List.of("알림 접근"), false).title().startsWith("새 알림 접근"), "told calmly when it gets notification access");
        var overlayOnly = app("com.example.overlay", "필기", "com.sec.android.app.samsungapps", true, false, false, false, Set.of(), true, false, NOW - 100 * DAY);
        check(ZombieCheck.rank(List.of(overlayOnly), NOW).isEmpty(), "overlay alone from a store is nothing to rank");
        check(String.join(" ", t.reasons()).contains("덮"), "overlay with accessibility explained: " + t.reasons());
        smishingApps();
        remoteControl();
    }

    /**
     * The usual Korean smishing app (검토): a fake 택배 조회 installed from a link in a text, reading and sending texts (the codes),
     * keeping its icon, no accessibility. It came from outside a store and reads the codes: 의심, told at once when it appears.
     */
    private static void smishingApps() {
        var fake = app("kr.cj.parcel", "CJ택배조회", "com.samsung.android.messaging", true, false, false, false,
            Set.of("RECEIVE_SMS", "READ_SMS", "SEND_SMS", "READ_CONTACTS"), false, false, NOW - DAY);
        var ranked = ZombieCheck.rank(List.of(fake), NOW);
        check(ranked.size() == 1 && ranked.get(0).level() == ZombieCheck.Level.HIGH, "a sideloaded app reading texts is a suspect: " + ranked);
        check(!ranked.get(0).guide().contains("그대로"), "never told to leave it: " + ranked.get(0).guide());
        check(ranked.get(0).source().contains("문자로 받은"), "where it came from: " + ranked.get(0).source());
        var told = ZombieCheck.alert(fake, List.of(), true);
        check(told != null && told.title().contains("의심") && told.text().contains("문자"), "told as a suspect when it appears: " + told);
        var later = ZombieCheck.alert(app("kr.x.viewer", "뷰어", "com.android.chrome", true, false, false, false, Set.of("READ_SMS"), false, false, NOW - 90 * DAY), List.of("READ_SMS"), false);
        check(later != null && later.title().contains("의심"), "a sideloaded app newly reading texts is told: " + later);
        // A developer's own app over adb with an SMS permission is to check, not a suspect.
        var adb = app("org.example.smsdebug", "SMS 테스트", "com.android.shell", true, false, false, false, Set.of("READ_SMS"), false, false, NOW - DAY);
        check(ZombieCheck.rank(List.of(adb), NOW).get(0).level() == ZombieCheck.Level.CHECK, "adb-installed SMS app: check");
    }

    /**
     * The voice-phishing takeover (검토): a caller has the victim install a remote-support app from Play and switch it on. A remote
     * app is named as one, listed even with no power this check reads (TeamViewer QuickSupport works through Samsung's own path),
     * a suspect when installed lately, and never told "직접 켠 기능이면 그대로".
     */
    private static void remoteControl() {
        var anydesk = app("com.anydesk.anydeskandroid", "AnyDesk", "com.android.vending", true, true, false, false, Set.of(), true, false, NOW - DAY);
        var quick = app("com.teamviewer.quicksupport.market", "TeamViewer QuickSupport", "com.android.vending", true, false, false, false, Set.of(), false, false, NOW - 2 * DAY);
        var old = app("com.carriez.flutter_hbb", "RustDesk", "com.android.vending", true, false, false, false, Set.of(), false, false, NOW - 400 * DAY);
        var viewer = app("com.teamviewer.teamviewer.market.mobile", "TeamViewer Remote Control", "com.android.vending", true, false, false, false, Set.of(), false, false, NOW - DAY);
        var ranked = ZombieCheck.rank(List.of(old, quick, anydesk, viewer), NOW);
        check(level(ranked, anydesk) == ZombieCheck.Level.HIGH && String.join(" ", find(ranked, anydesk).reasons()).contains("원격"), "AnyDesk installed yesterday: " + find(ranked, anydesk));
        check(level(ranked, quick) == ZombieCheck.Level.HIGH, "QuickSupport listed with no power read: " + ranked);
        check(level(ranked, old) == ZombieCheck.Level.CHECK, "a remote app used for a year: check: " + find(ranked, old));
        for (var s : ranked) check(!s.guide().contains("그대로 두세요. 기억에") && s.guide().contains("전화"), "the remote guide names the phone call: " + s.guide());
        check(find(ranked, viewer) == null, "a client that controls other computers is not listed");
        var a = ZombieCheck.alert(anydesk, List.of("접근성"), false);
        check(a != null && a.title().contains("원격 조종") && a.text().contains("보이스피싱") && !a.text().contains("직접 켠 게 아니면"), "the alert tells the victim who did turn it on: " + a);
        var installed = ZombieCheck.alert(quick, List.of(), true);
        check(installed != null && installed.title().contains("원격 조종"), "a remote app installed from Play is told: " + installed);
    }
    private static ZombieCheck.Suspect find(List<ZombieCheck.Suspect> all, PhoneRisk.App app) {
        for (var s : all) if (s.app() == app) return s;
        return null;
    }
    private static ZombieCheck.Level level(List<ZombieCheck.Suspect> all, PhoneRisk.App app) { var s = find(all, app); return s == null ? null : s.level(); }

    /** A new watcher, admin, notification reader or sideloaded app is told at once, naming the app and the switch that turns it off. */
    private static void alerts() {
        var outside = app("com.evil.viewer", "뷰어", "com.android.chrome", true, true, false, false, Set.of(), false, false, NOW);
        var a = ZombieCheck.alert(outside, List.of("접근성"), false);
        check(a != null && a.title().contains("의심") && a.title().contains("뷰어") && a.text().contains("화면") && a.kind().equals("접근성"), "a sideloaded app given accessibility: " + a);
        var store = app("com.x8bit.bitwarden", "Bitwarden", "com.android.vending", true, true, false, false, Set.of(), false, false, NOW);
        var s = ZombieCheck.alert(store, List.of("접근성"), false);
        check(s != null && !s.title().contains("의심") && s.title().contains("접근성"), "a store app: named, not suspected: " + s);
        var admin = ZombieCheck.alert(outside, List.of("기기 관리자"), false);
        check(admin != null && admin.kind().equals("기기 관리자") && admin.text().contains("해제"), "a new device admin: " + admin);
        var reader = ZombieCheck.alert(outside, List.of("알림 접근"), false);
        check(reader != null && reader.kind().equals("알림 접근") && reader.text().contains("인증번호"), "a new notification reader: " + reader);
        var fresh = app("com.example.apk", "무료 영화", "com.sec.android.app.myfiles", true, false, false, false, Set.of(), false, false, NOW);
        var n = ZombieCheck.alert(fresh, List.of(), true);
        check(n != null && n.kind().equals("스토어 밖 설치") && n.text().contains("파일"), "a sideloaded app appearing: " + n);
        check(ZombieCheck.alert(app("com.example.store", "스토어 앱", "com.android.vending", true, false, false, false, Set.of(), false, false, NOW), List.of(), true) == null, "a store install is not news");
        check(ZombieCheck.alert(app("com.example.sms", "문자 앱", "com.android.vending", true, false, false, false, Set.of(), false, false, NOW), List.of("READ_SMS"), false) == null, "a store app's SMS permission is in the history only");
        var self = new PhoneRisk.App("dev.jun.gyeot", "들퍼레", false, "", true, true, false, true, Set.of(), true, true, true, true, NOW, NOW);
        check(ZombieCheck.alert(self, List.of("접근성"), false) == null, "never this app itself");
        // Many changes at once (검토: a scan deferred during voice chat): the most serious told first, the rest counted in the summary.
        var plugin = app("com.samsung.android.geargplugin", "Galaxy Watch Plugin", "com.samsung.android.app.watchmanager", false, false, false, true, Set.of(), false, false, NOW);
        var dropper1 = app("a.dropper.one", "도우미1", "com.sec.android.app.myfiles", true, false, false, false, Set.of(), false, false, NOW);
        var dropper2 = app("b.dropper.two", "도우미2", "com.sec.android.app.myfiles", true, false, false, false, Set.of(), false, false, NOW);
        var payload = app("z.payload", "업데이트", "com.sec.android.app.myfiles", true, true, false, false, Set.of(), false, false, NOW);
        var all = List.of(ZombieCheck.alert(dropper1, List.of(), true), ZombieCheck.alert(dropper2, List.of(), true), ZombieCheck.alert(plugin, List.of("알림 접근"), false),
            ZombieCheck.alert(payload, List.of("접근성"), true));
        var telling = ZombieCheck.telling(all, 5);
        check(telling.each().size() == 3 && telling.each().get(0).id().equals("z.payload"), "the payload's accessibility told first: " + telling.each());
        check(telling.summary() == 2, "the summary counts the urgent one not shown and the other change: " + telling.summary());
    }

    private static void dataTheft() {
        var spy = app("com.example.spy", "손전등", "com.android.chrome", true, false, false, false, Set.of("READ_CONTACTS", "ACCESS_BACKGROUND_LOCATION", "RECORD_AUDIO"), false, false, NOW);
        var store = app("com.kakao.talk", "카카오톡", "com.android.vending", true, false, false, false, Set.of("READ_CONTACTS", "READ_SMS"), false, false, NOW);
        var readers = ZombieCheck.readers(List.of(spy, store));
        check(readers.size() == 1 && readers.get(0).app() == spy, "only an app from outside a store is listed for reading private data: " + readers);
        String why = String.join(" ", readers.get(0).reasons());
        check(why.contains("연락처") && why.contains("항상 위치") && why.contains("마이크"), "what it can read: " + why);
        check(readers.get(0).guide().contains("권한"), "how to turn it off: " + readers.get(0).guide());
        var hidden = app("com.example.hidden", "서비스", "", false, false, false, false, Set.of(), false, false, NOW);
        var backup = app("com.google.android.apps.photos", "Google 포토", "com.android.vending", true, false, false, false, Set.of(), false, false, NOW);
        var uses = ZombieCheck.traffic(List.of(new ZombieCheck.Traffic("com.example.spy", 40L << 20, 2L << 20),
            new ZombieCheck.Traffic("com.google.android.apps.photos", 900L << 20, 10L << 20), new ZombieCheck.Traffic("com.example.hidden", 8L << 20, 1L << 20),
            new ZombieCheck.Traffic("com.kakao.talk", 30L << 20, 300L << 20), new ZombieCheck.Traffic("com.unknown.uid", 99L << 20, 0)), List.of(spy, store, hidden, backup));
        check(uses.get(0).app() == spy && uses.get(0).flagged() && uses.get(0).reason().contains("보냈"), "a sideloaded app sending in the background, first: " + uses);
        check(uses.stream().anyMatch(u -> u.app() == hidden && u.flagged()), "a hidden app sending: flagged");
        check(uses.stream().noneMatch(u -> u.app() == backup && u.flagged()) && uses.stream().anyMatch(u -> u.app() == backup && u.reason().contains("백업")), "a store backup app: listed, not suspected");
        check(uses.stream().noneMatch(u -> u.app() == store && u.flagged()), "a store messenger: not suspected");
        check(uses.stream().noneMatch(u -> u.app() == null), "only apps it can name");
    }

    static WifiRisk.Net net(String ssid, String bssid, int security) {
        return new WifiRisk.Net(true, ssid, bssid, security, "", List.of(), false, false, List.of(), 0, "", -1);
    }
    /** 와이파이 해킹 방어: open and WEP Wi-Fi, a fake twin, a proxy, a user certificate, another app's VPN, Private DNS; home Wi-Fi calm. */
    private static void wifi() {
        // A home WPA3 network with Private DNS on: nothing to check, nothing to tell.
        var home = new WifiRisk.Net(true, "우리집", "88:36:6c:11:22:33", WifiRisk.SAE, "", List.of(), false, false, List.of(), 1, "dns.google", 0);
        var calm = WifiRisk.findings(home, WifiRisk.Seen.NONE);
        check(calm.stream().allMatch(f -> f.level() == PhoneRisk.Level.OK), "a WPA3 home Wi-Fi is calm: " + calm);
        check(WifiRisk.notice(home, WifiRisk.Seen.NONE, NOW) == null, "nothing told on a home Wi-Fi");
        // An open café Wi-Fi: what, why, what 퍼레 and the browser do, and one tap.
        var cafe = net("Free_Cafe_WiFi", "f4:f2:6d:00:00:01", WifiRisk.OPEN);
        var open = WifiRisk.findings(cafe, WifiRisk.Seen.NONE);
        var bare = open.stream().filter(f -> f.title().contains("공개 Wi-Fi")).findFirst().orElseThrow();
        check(bare.level() == PhoneRisk.Level.CAUTION && bare.title().contains("Free_Cafe_WiFi") && bare.detail().contains("모바일 데이터") && bare.detail().contains("퍼레"), "open Wi-Fi: " + bare);
        check(open.stream().noneMatch(f -> f.title().contains("의심")), "an open Wi-Fi is not called a fake: " + open);
        check(open.stream().anyMatch(f -> f.action().equals("dns") && f.level() == PhoneRisk.Level.CAUTION), "Private DNS off matters on an open Wi-Fi: " + open);
        var told = WifiRisk.notice(cafe, WifiRisk.Seen.NONE, 7);
        check(told != null && told.title().contains("공개 Wi-Fi") && told.action().equals("dns") && told.button().contains("개인 DNS"), "told once with one tap: " + told);
        check(told.key().equals(WifiRisk.notice(cafe, WifiRisk.remember(WifiRisk.Seen.NONE, cafe), 8).key()), "the same open Wi-Fi is the same warning on the next connection (told once)");
        var wep = WifiRisk.findings(net("OldRouter", "", WifiRisk.WEP), WifiRisk.Seen.NONE);
        check(wep.stream().anyMatch(f -> f.title().startsWith("WEP") && f.level() == PhoneRisk.Level.CAUTION), "WEP: " + wep);
        var owe = WifiRisk.findings(net("Airport", "", WifiRisk.OWE), WifiRisk.Seen.NONE);
        check(owe.stream().noneMatch(f -> f.level() == PhoneRisk.Level.CAUTION && f.action().equals("wifi")), "Enhanced Open is encrypted: not a warning: " + owe);
        // The same name seen with a password before, now open: a fake twin.
        WifiRisk.Seen known = WifiRisk.Seen.NONE;
        for (int i = 0; i < 3; i++) known = WifiRisk.remember(known, net("우리집", "88:36:6c:11:22:33", WifiRisk.PSK));
        var twin = WifiRisk.findings(net("우리집", "aa:bb:cc:dd:ee:01", WifiRisk.OPEN), known);
        check(twin.get(0).level() == PhoneRisk.Level.DANGER && twin.get(0).title().contains("가짜 Wi-Fi 의심") && twin.get(0).detail().contains("WPA2"), "a fake twin, first: " + twin.get(0));
        var twinNote = WifiRisk.notice(net("우리집", "aa:bb:cc:dd:ee:01", WifiRisk.OPEN), known, 9);
        check(twinNote != null && twinNote.title().contains("가짜") && twinNote.key().contains("twin"), "the twin told: " + twinNote);
        // The same name on another maker's router after many visits to one: 확인 권장, told. A mesh's second band (made-up address) is not.
        WifiRisk.Seen regular = WifiRisk.Seen.NONE;
        for (int i = 0; i < 6; i++) regular = WifiRisk.remember(regular, net("우리집", "88:36:6c:11:22:3" + i, WifiRisk.PSK));
        check(regular.makers().size() == 1 && regular.times() == 6, "makers remembered: " + regular);
        var other = WifiRisk.findings(net("우리집", "00:11:22:33:44:55", WifiRisk.PSK), regular);
        check(other.get(0).level() == PhoneRisk.Level.CAUTION && other.get(0).title().contains("처음 보는 공유기"), "another maker's router: " + other.get(0));
        var mesh = WifiRisk.findings(net("우리집", "8a:36:6c:11:22:39", WifiRisk.PSK), regular);
        check(mesh.stream().noneMatch(f -> f.title().contains("공유기")), "a made-up (locally administered) address is no sign: " + mesh);
        check(WifiRisk.findings(net("우리집", "00:11:22:33:44:55", WifiRisk.PSK), WifiRisk.remember(WifiRisk.Seen.NONE, net("우리집", "88:36:6c:11:22:33", WifiRisk.PSK)))
            .stream().noneMatch(f -> f.title().contains("공유기")), "one visit is not a pattern");
        WifiRisk.Seen meshed = WifiRisk.Seen.NONE;
        for (String ap : new String[]{"88:36:6c:11:22:33", "00:11:22:33:44:55", "88:36:6c:11:22:34", "00:11:22:33:44:56", "88:36:6c:11:22:35"}) meshed = WifiRisk.remember(meshed, net("Office", ap, WifiRisk.EAP));
        check(WifiRisk.findings(net("Office", "70:3a:cb:00:00:01", WifiRisk.EAP), meshed).stream().noneMatch(f -> f.title().contains("공유기")), "a network already on several makers: no sign");
        // The name is kept as a hash only.
        check(!WifiRisk.key("우리집").contains("우리집") && WifiRisk.key("우리집").equals(WifiRisk.key("우리집")) && !WifiRisk.key("우리집").equals(WifiRisk.key("우리집2")), "a hash of the name");
        // A proxy, a user certificate, another app's VPN.
        var proxied = new WifiRisk.Net(true, "Hotel", "", WifiRisk.PSK, "10.0.0.5:8080", List.of("mitmproxy"), true, false,
            List.of(new WifiRisk.VpnApp("com.free.vpn", "Free VPN", false), new WifiRisk.VpnApp("com.nordvpn.android", "NordVPN", true)), 0, "", 1);
        var middle = WifiRisk.findings(proxied, WifiRisk.Seen.NONE);
        check(middle.stream().anyMatch(f -> f.title().contains("프록시") && f.title().contains("10.0.0.5:8080") && f.level() == PhoneRisk.Level.CAUTION), "a proxy: " + middle);
        check(middle.stream().anyMatch(f -> f.title().contains("인증서") && f.title().contains("mitmproxy") && f.action().equals("certs") && f.detail().contains("HTTPS")), "a user certificate: " + middle);
        var vpn = middle.stream().filter(f -> f.title().contains("VPN")).findFirst().orElseThrow();
        check(vpn.level() == PhoneRisk.Level.CAUTION && vpn.detail().contains("Free VPN(스토어 밖)") && vpn.detail().contains("NordVPN") && vpn.action().equals("vpn"), "another app's VPN, the candidates named: " + vpn);
        check(middle.stream().anyMatch(f -> f.title().contains("자동 연결")), "auto-connect to open Wi-Fi when Android says so");
        check(WifiRisk.notice(proxied, WifiRisk.Seen.NONE, 3).title().contains("프록시"), "a proxy is told");
        var storeVpn = new WifiRisk.Net(true, "우리집", "", WifiRisk.SAE, "", List.of(), true, false, List.of(new WifiRisk.VpnApp("com.nordvpn.android", "NordVPN", true)), 1, "", -1);
        check(WifiRisk.findings(storeVpn, WifiRisk.Seen.NONE).stream().filter(f -> f.title().contains("VPN")).allMatch(f -> f.level() == PhoneRisk.Level.INFO), "a store VPN app: 참고 only");
        check(WifiRisk.notice(storeVpn, WifiRisk.Seen.NONE, 4) == null, "a VPN is not a notification");
        var own = new WifiRisk.Net(true, "우리집", "", WifiRisk.SAE, "", List.of(), true, true, List.of(), 1, "", -1);
        check(WifiRisk.findings(own, WifiRisk.Seen.NONE).stream().noneMatch(f -> f.title().contains("VPN")), "this app's own 인터넷 차단 is not another app's VPN");
        var certs = new WifiRisk.Net(false, "", "", WifiRisk.UNKNOWN, "", List.of("Charles Proxy CA"), false, false, List.of(), -1, "", -1);
        var c1 = WifiRisk.notice(certs, null, 0);
        check(c1 != null && c1.key().startsWith("ca:") && c1.action().equals("certs"), "a certificate is told even on mobile data: " + c1);
        check(WifiRisk.findings(certs, null).stream().anyMatch(f -> f.title().contains("연결돼 있지 않아요") && f.level() == PhoneRisk.Level.OK), "mobile data is calm");
        // Without the name (no location): the twin cannot be told, and that is said with one tap to fix.
        var nameless = net("", "", WifiRisk.PSK);
        check(WifiRisk.findings(nameless, null).stream().anyMatch(f -> f.action().equals("location")), "the name needs location: " + WifiRisk.findings(nameless, null));
        // Without the name (location not allowed in the background), rejoining the same open Wi-Fi is not told again and again (검토):
        // once a day for any unnamed open Wi-Fi, whatever Android's id for the connection.
        var first = WifiRisk.notice(net("", "", WifiRisk.OPEN), null, NOW);
        var again = WifiRisk.notice(net("", "", WifiRisk.OPEN), null, NOW + 3 * 3_600_000L);
        check(first != null && first.key().equals(again.key()), "an unnamed open Wi-Fi: once a day, not per connection: " + first.key() + " / " + again.key());
        check(!first.key().equals(WifiRisk.notice(net("", "", WifiRisk.OPEN), null, NOW + DAY).key()), "told again the next day");
        // Networks one name covers in many places (검토): a carrier's, a school's on many makers; a router's default name.
        WifiRisk.Seen carrier = WifiRisk.Seen.NONE;
        for (int i = 0; i < 5; i++) carrier = WifiRisk.remember(carrier, net("T wifi zone_secure", "88:36:6c:11:22:3" + i, WifiRisk.EAP));
        check(WifiRisk.findings(net("T wifi zone_secure", "00:11:22:33:44:55", WifiRisk.EAP), carrier).stream().noneMatch(f -> f.title().contains("공유기")), "a carrier's enterprise Wi-Fi on another maker: no sign");
        check(WifiRisk.notice(net("T wifi zone_secure", "00:11:22:33:44:55", WifiRisk.EAP), carrier, NOW) == null, "and nothing told");
        WifiRisk.Seen uzone = WifiRisk.Seen.NONE;
        for (int i = 0; i < 6; i++) uzone = WifiRisk.remember(uzone, net("U+zone", "88:36:6c:11:22:3" + i, WifiRisk.PSK));
        check(WifiRisk.findings(net("U+zone", "00:11:22:33:44:55", WifiRisk.PSK), uzone).stream().noneMatch(f -> f.title().contains("공유기")), "a carrier's public name on another maker: no sign");
        var friend = WifiRisk.remember(WifiRisk.Seen.NONE, net("iptime", "88:36:6c:11:22:33", WifiRisk.PSK));
        check(WifiRisk.findings(net("iptime", "00:26:66:00:00:01", WifiRisk.OPEN), friend).stream().noneMatch(f -> f.level() == PhoneRisk.Level.DANGER), "a router's default name, open elsewhere: not a twin");
        var once = WifiRisk.remember(WifiRisk.Seen.NONE, net("민수네", "88:36:6c:11:22:33", WifiRisk.PSK));
        check(WifiRisk.findings(net("민수네", "aa:bb:cc:dd:ee:01", WifiRisk.OPEN), once).stream().noneMatch(f -> f.level() == PhoneRisk.Level.DANGER), "seen once with a password: not enough for 의심");
        check(WifiRisk.maker("8a:36:6c:11:22:33").isEmpty() && WifiRisk.maker("02:00:00:00:00:00").isEmpty() && WifiRisk.maker("88:36:6C:11:22:33").equals("88:36:6c"), "router maker");
        check(WifiRisk.BLIND.contains("볼 수 없어요"), "says what an app cannot see");
    }

    private static void device() {
        var on = new PhoneRisk.Device(true, "2026-11-01", NOW, false, true, false, 1, "16", 1);
        var findings = PhoneRisk.device(on);
        check(findings.stream().anyMatch(f -> f.level() == PhoneRisk.Level.CAUTION && f.title().contains("무선 디버깅") && f.action().contains("DEVELOPMENT")), "wireless debugging on: " + findings);
        var dev = PhoneRisk.device(new PhoneRisk.Device(true, "2026-11-01", NOW, false, true, false, 1, "16", 0));
        var developer = dev.stream().filter(f -> f.title().contains("개발자 옵션")).findFirst().orElseThrow();
        check(developer.level() == PhoneRisk.Level.INFO && developer.detail().contains("그대로"), "developer options the owner uses (animation scale) are not alarmed: " + developer);
        var chrome = app("com.android.chrome", "Chrome", "com.android.vending", true, false, false, false, Set.of(), false, true, NOW);
        var files = new PhoneRisk.App("com.sec.android.app.myfiles", "내 파일", true, "", true, false, false, false, Set.of(), false, true, false, true, 0, 0);
        var self = new PhoneRisk.App("dev.jun.gyeot", "들퍼레", false, "", true, true, false, true, Set.of(), true, true, true, true, NOW, NOW);
        var store = new PhoneRisk.App("com.sec.android.app.samsungapps", "Galaxy Store", true, "", true, false, false, false, Set.of(), false, true, false, true, 0, 0);
        // Samsung's IMS 서비스 (2026-12-09 02:39): a system app with no screen is no door for a link.
        var ims = new PhoneRisk.App("com.sec.imsservice", "IMS 서비스", true, "", false, false, false, false, Set.of(), false, true, false, true, 0, 0);
        var sources = PhoneRisk.installSources(List.of(chrome, files, self, store, ims));
        check(sources.stream().noneMatch(f -> f.title().contains("IMS")), "a system app with nothing to open is not a door: " + sources);
        check(sources.size() == 2 && sources.stream().allMatch(f -> f.level() == PhoneRisk.Level.CAUTION), "Chrome and My Files may install apps: " + sources);
        check(sources.stream().anyMatch(f -> f.action().equals("install:com.android.chrome") && f.title().contains("Chrome")), "one tap to that app's switch: " + sources);
    }

    private static void smishing() {
        String sms = "com.samsung.android.messaging", kakao = "com.kakao.talk";
        // Warned, with the reason (real-looking Korean smishing).
        warn(sms, "메시지", "010-1234-5678", "[Web발신] 고객님 택배가 주소지 불명으로 보관 중입니다. 주소 확인 바랍니다 han.gl/abc12", "택배", "han.gl");
        warn(sms, "메시지", "+82 10", "[국외발신] 우체국 택배 미배달 안내 주소 수정 http://epost-kr.top/x", "택배", "epost-kr.top");
        warn(sms, "메시지", "02-123", "모바일 청첩장 보내드립니다 https://bit.ly/3xYz", "경조사", "bit.ly");
        warn(kakao, "카카오톡", "김민수", "모바일 청첩장 보내드려요 https://bit.ly/3xYz", "경조사", "bit.ly");
        warn(sms, "메시지", "", "[부고] 故 홍길동님께서 별세하셨기에 삼가 알려드립니다 http://123.45.67.8/bugo", "경조사", "123.45.67.8");
        warn(sms, "메시지", "", "[경찰청] 교통법규 위반 과태료 고지서 확인 https://police-go-kr.com/f", "공공기관", "police-go-kr.com");
        warn(sms, "메시지", "", "[KB국민카드] 해외결제 승인 980,000원. 본인이 아닐 경우 https://kbcard-safe.com 에서 취소", "카드 결제", "kbcard-safe.com");
        warn(sms, "메시지", "", "정부지원금 신청 대상자입니다. 기간 내 신청하세요 https://support-gov.kr/apply", "지원금", "support-gov.kr");
        warn(sms, "메시지", "", "네이버 계정 해외 로그인 차단 안내 https://nid.naver.com.login-check.site/", "계정 보안", "login-check.site");
        warn(sms, "메시지", "", "[쿠팡] 결제 완료 1,290,000원 본인 아니면 https://coupang-cs.shop", "카드 결제", "coupang-cs.shop");
        warn(kakao, "카카오톡", "이벤트", "카카오페이 포인트 지급 https://kakaopay-event.click", "", "kakaopay-event.click");
        warn(sms, "메시지", "", "보안 업데이트를 설치하세요 https://sec-update.com/v3.apk", "계정 보안", "sec-update.com");
        warn(kakao, "카카오톡", "엄마", "엄마 나 폰 액정 깨져서 임시폰으로 문자해. 신분증 사진이랑 카드 번호 좀 보내줘", "가족 사칭", "");
        warn(sms, "메시지", "", "엄마 폰 고장나서 이 번호로 연락해 앱 하나 깔아줘 https://bit.ly/abc", "가족 사칭", "bit.ly");
        // Not warned: real notices with their own domains, friends' links, plain words.
        quiet(sms, "메시지", "CJ대한통운", "[CJ대한통운] 고객님의 상품이 배송 완료되었습니다. https://www.cjlogistics.com/ko/tool/parcel/tracking?gnbInvcNo=123");
        quiet(sms, "메시지", "쿠팡", "[쿠팡] 주문하신 상품 배송 완료 https://www.coupang.com/np/order");
        quiet(sms, "메시지", "신한카드", "[신한카드] 승인 홍*동 12,000원 일시불 11/30 14:02 스타벅스");
        quiet(kakao, "카카오톡", "지수", "내일 결혼식 와줘서 고마워! 사진 https://photos.app.goo.gl/xxxx");
        quiet(kakao, "카카오톡", "엄마", "엄마 나 오늘 늦어");
        quiet(kakao, "카카오톡", "아들", "엄마 핸드폰 액정 깨져서 수리 맡겼어");
        quiet(kakao, "카카오톡", "친구", "유튜브 이거 봐 https://youtu.be/abc");
        quiet(kakao, "카카오톡", "팀장", "회의 링크 https://zoom.us/j/123");
        quiet(sms, "메시지", "국민건강보험", "[국민건강보험] 건강검진 대상자 안내 https://www.nhis.or.kr");
        quiet(sms, "메시지", "네이버", "네이버 예약 확정 https://naver.me/abc");
        quiet(kakao, "카카오톡", "택배기사", "택배 왔어요 문 앞에 두고 갑니다");
        quiet(kakao, "카카오톡", "동창회", "부고 알림 장례식장 https://bugo.example/view/1");
        quiet(kakao, "카카오톡", "친구", "내 번호 바뀌었어 저장해줘");
        quiet(sms, "메시지", "", "[Web발신] 인증번호 [123456]를 입력해주세요");
        // Ordinary order and delivery texts from stores and couriers on their own sites (검토: each was '사기 의심').
        quiet(sms, "메시지", "11번가", "[11번가] 주문하신 상품 배송 중 · 부재 시 경비실 보관 https://m.11st.co.kr/o/1");
        quiet(sms, "메시지", "무신사", "[무신사] 상품이 배송 시작되었습니다. 배송조회는 아래 링크에서 확인하세요 https://www.musinsa.com/order/1");
        quiet(sms, "메시지", "오늘의집", "[오늘의집] 주문이 접수됐어요. 배송지 변경은 https://ohou.se/orders/123 에서 확인하세요");
        quiet(sms, "메시지", "대신택배", "[대신택배] 고객님 물품이 영업소에 보관중입니다 https://www.ds3211.co.kr/freight/1");
        quiet(sms, "메시지", "교보문고", "[교보문고] 주문 결제 완료. 취소요청은 https://m.kyobobook.co.kr/order");
        quiet(sms, "메시지", "SSG", "[SSG] 해외직구 통관 고유부호 확인 요청 https://m.ssg.com/x");
        quiet(sms, "메시지", "CJ대한통운", "[CJ대한통운] 해외직구 상품 통관 진행 중입니다 https://m.cjlogistics.com/x");
        quiet(kakao, "카카오톡", "친구", "여기 가 봐 https://www.google.com.au/maps/place/x");
        // The same words with the smishing request still warn.
        warn(sms, "메시지", "", "[Web발신] 배송 주소지 오류로 반송 예정. 주소 수정 https://delivery-check.com/a", "택배", "delivery-check.com");
        warn(sms, "메시지", "", "[해외직구] 관세 미납으로 통관 보류 https://customs-pay.com/a", "택배", "customs-pay.com");
        quiet("com.example.notes", "메모", "", "택배 주소 확인 han.gl/abc12");
        // A friend's https link with a lure word through a messenger is not a smishing text; the same by SMS from nowhere is.
        quiet(kakao, "카카오톡", "친구", "청첩장 보내 https://wedding.example/invite/1");
        var bySms = Smishing.check(sms, "메시지", "", "청첩장 보내드립니다 https://wedding.example/invite/1");
        check(bySms.warn() && bySms.level() == Smishing.Level.CAUTION, "an invitation link by SMS from an unknown site: 주의 only: " + bySms);
    }
    private static void warn(String pkg, String label, String title, String text, String kind, String host) {
        var r = Smishing.check(pkg, label, title, text);
        check(r.warn(), "warned: " + text + " → " + r);
        if (!kind.isEmpty()) check(r.kind().equals(kind), "kind " + kind + ": " + text + " → " + r);
        check(!r.reasons().isEmpty() && !r.why().isBlank(), "says why: " + r);
        if (!host.isEmpty()) check(r.link().contains(host), "the link to check: " + host + " → " + r.link());
        else check(r.link().isEmpty(), "no link: " + r.link());
    }
    private static void quiet(String pkg, String label, String title, String text) {
        var r = Smishing.check(pkg, label, title, text);
        check(!r.warn(), "not warned: " + text + " → " + r);
    }
}
