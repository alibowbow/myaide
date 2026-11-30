package dev.jun.gyeot.core;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;

/**
 * 와이파이 해킹 방어 (준: "와이파이 통한 해킹 방어"): what the network the phone is on says about someone listening in or steering
 * it, decided on the phone from what Android tells any app (WifiCheck gathers it; nothing is looked up or sent). An open or WEP
 * Wi-Fi anyone nearby can read; the same name seen before with a password, now without one (or on another maker's router), may be
 * a fake twin; a proxy on the network, a certificate the user installed and another app's VPN each put a middleman on the line;
 * Private DNS stops a router from sending an address to a fake site. It cannot see inside the router (ARP spoofing, other devices,
 * the router's own password) and says so. A finding says "의심" only for the twin; the rest say what it is and what to do.
 */
public final class WifiRisk {
    private WifiRisk() {}
    /** WifiInfo.SECURITY_TYPE_* (Android 12+). */
    public static final int UNKNOWN = -1, OPEN = 0, WEP = 1, PSK = 2, EAP = 3, SAE = 4, EAP_192 = 5, OWE = 6, WAPI_PSK = 7, WAPI_CERT = 8,
        EAP_WPA3 = 9, OSEN = 10, PASSPOINT = 11, PASSPOINT_R3 = 12, DPP = 13;
    /** An app that can run a VPN (it declares a VpnService): who may be behind "another app's VPN". */
    public record VpnApp(String id, String label, boolean trusted) {}
    /**
     * The network now. wifi: on Wi-Fi. ssid, bssid: "" when Android keeps them back (no location permission). security: a
     * SECURITY_TYPE. proxy: "host:port" or a PAC address, "" for none. userCas: the names of the certificates the user installed.
     * vpn: a VPN is up; ownVpn: it is this app's 인터넷 차단. privateDns: 1 in use, 0 not, -1 unknown; dnsHost: the strict
     * hostname. openAutoConnect: Android's 공개 네트워크 자동 연결, 1 on, 0 off, -1 not readable.
     */
    public record Net(boolean wifi, String ssid, String bssid, int security, String proxy, List<String> userCas, boolean vpn, boolean ownVpn,
                      List<VpnApp> vpnApps, int privateDns, String dnsHost, int openAutoConnect) {
        public boolean nameKnown() { return ssid != null && !ssid.isBlank(); }
        public boolean bare() { return wifi && (security == OPEN || security == WEP); }
    }
    /** What this app remembers of a Wi-Fi name it joined before: how often, with which security, on which makers' routers. */
    public record Seen(int times, Set<Integer> securities, Set<String> makers) {
        public static final Seen NONE = new Seen(0, Set.of(), Set.of());
    }
    /** A warning told once (key) as a notification: title, text, and what its button opens (a Finding action). */
    public record Notice(String key, String title, String text, String action, String button) {}

    /** What 퍼레 and the AI browser do on any network, said where the network is not safe (true of the app as it is). */
    public static final String CARE = "퍼레·AI 브라우저는 비밀번호·인증번호를 대신 넣지 않고, 들퍼레의 AI 연결은 암호화(HTTPS)로만 해요.";
    /** What an app cannot see, said under the findings. */
    public static final String BLIND = "앱은 공유기 안(같은 Wi-Fi의 다른 기기, 공유기 관리자 암호, 내부 주소 가로채기)은 볼 수 없어요. 그래서 개인 DNS와 모바일 데이터가 가장 확실한 방어예요.";
    public static final String DNS_HOST = "dns.google";
    static final String DNS_WAY = "설정 → 연결 → 기타 연결 설정 → 개인 DNS → ‘개인 DNS 제공자 호스트 이름’에 " + DNS_HOST + "을 넣으세요.";

    public static String kind(int security) {
        return switch (security) {
            case OPEN -> "암호 없음";
            case WEP -> "WEP(옛 방식)";
            case PSK -> "WPA2";
            case SAE -> "WPA3";
            case OWE -> "보안 강화 공개(OWE)";
            case EAP, EAP_192, EAP_WPA3, PASSPOINT, PASSPOINT_R3, OSEN -> "기업용(EAP)";
            case WAPI_PSK, WAPI_CERT -> "WAPI";
            case DPP -> "Easy Connect";
            default -> "알 수 없음";
        };
    }
    private static boolean locked(int security) { return security != OPEN && security != WEP && security != OWE && security != UNKNOWN; }
    private static boolean enterprise(int security) { return security == EAP || security == EAP_192 || security == EAP_WPA3 || security == PASSPOINT || security == PASSPOINT_R3 || security == OSEN; }
    /** A router's name as it came from the box (iptime, NETGEAR …): thousands of different networks share it, secured in one place and open in another. */
    private static final java.util.regex.Pattern DEFAULT_NAME = java.util.regex.Pattern.compile("(?i)(?:iptime|netgear|linksys|dlink|d-link|tp-link|tplink|asus|tenda|default|wireless|wifi|wi-fi|setup)(?:[ _-]?(?:5g|2\\.?4g|2g))?");
    /**
     * A name one operator runs in many places on many makers' routers (통신사 T wifi zone·U+zone·KT WiFi, eduroam, 공공 와이파이):
     * another maker's router under it is no sign of a twin (검토).
     */
    private static final java.util.regex.Pattern SHARED_NAME = java.util.regex.Pattern.compile("(?i)t\\s*wifi\\s*zone.*|u\\+\\s*zone.*|kt[ _]?(?:free[ _]?)?wi-?fi.*|kt_?wlan.*|olleh\\s*wi-?fi.*|eduroam|public\\s*wi-?fi.*|seoul[ _]?wi-?fi.*|.*free[ _]?wi-?fi.*|.*[ _-]guest|guest.*");
    static boolean defaultName(String ssid) { return ssid != null && DEFAULT_NAME.matcher(ssid.strip()).matches(); }
    static boolean sharedName(String ssid) { return ssid != null && (SHARED_NAME.matcher(ssid.strip()).matches() || defaultName(ssid)); }
    private static String name(Net n) { return n.nameKnown() ? n.ssid() : "이 Wi-Fi"; }

    /** The router maker part of an access point address (aa:bb:cc), "" for none or a made-up (locally administered) one. */
    public static String maker(String bssid) {
        if (bssid == null || !bssid.matches("(?i)[0-9a-f]{2}(:[0-9a-f]{2}){5}") || bssid.equals("02:00:00:00:00:00") || bssid.equalsIgnoreCase("ff:ff:ff:ff:ff:ff")) return "";
        int first = Integer.parseInt(bssid.substring(0, 2), 16);
        if ((first & 0x02) != 0) return "";
        return bssid.substring(0, 8).toLowerCase(Locale.ROOT);
    }
    /** How a network is remembered: a hash of its name (the name itself is not kept), or "" when Android did not give the name. */
    public static String key(String ssid) {
        if (ssid == null || ssid.isBlank()) return "";
        try {
            byte[] digest = MessageDigest.getInstance("SHA-256").digest(("wifi:" + ssid).getBytes(StandardCharsets.UTF_8));
            StringBuilder hex = new StringBuilder();
            for (int i = 0; i < 8; i++) hex.append(String.format(Locale.ROOT, "%02x", digest[i]));
            return hex.toString();
        } catch (java.security.NoSuchAlgorithmException impossible) { return Integer.toHexString(ssid.hashCode()); }
    }
    /** The memory after one more connection to this name. */
    public static Seen remember(Seen old, Net n) {
        Seen s = old == null ? Seen.NONE : old;
        Set<Integer> securities = new LinkedHashSet<>(s.securities());
        if (n.security() != UNKNOWN) securities.add(n.security());
        Set<String> makers = new LinkedHashSet<>(s.makers());
        String m = maker(n.bssid());
        if (!m.isEmpty()) makers.add(m);
        return new Seen(s.times() + 1, securities, makers);
    }

    /** The twin sign, or null: the name joined with a password before is open now, or a regular network is on another maker's router. */
    private static PhoneRisk.Finding twin(Net n, Seen seen) {
        if (!n.wifi() || !n.nameKnown() || seen == null || seen.times() == 0) return null;
        boolean everLocked = !seen.securities().isEmpty() && seen.securities().stream().allMatch(WifiRisk::locked);
        // 의심 needs a network the phone has really used with its password (joined twice or more), under a name of its own: a name
        // seen once at a friend's, or a router's default name (iptime), is secured in one place and open in another (검토).
        if (everLocked && n.bare() && seen.times() >= 2 && !defaultName(n.ssid())) {
            String was = seen.securities().stream().map(WifiRisk::kind).distinct().reduce((a, b) -> a + "·" + b).orElse("");
            return new PhoneRisk.Finding(PhoneRisk.Level.DANGER, "같은 이름의 가짜 Wi-Fi 의심 · " + n.ssid(),
                "전에 이 이름은 암호가 있는 Wi-Fi(" + was + ")였는데 지금은 " + (n.security() == OPEN ? "암호 없이" : "옛 방식(WEP)으로") + " 연결됐어요. 근처에서 누가 같은 이름으로 만든 Wi-Fi일 수 있어요. "
                    + "공유기 설정을 바꾸지 않았다면 Wi-Fi를 끄고, 이 네트워크를 ‘삭제’한 뒤 암호를 다시 넣어 연결하세요.", "wifi");
        }
        String m = maker(n.bssid());
        if (seen.times() >= 5 && seen.makers().size() == 1 && !m.isEmpty() && !seen.makers().contains(m) && !enterprise(n.security()) && !sharedName(n.ssid()))
            return new PhoneRisk.Finding(PhoneRisk.Level.CAUTION, "처음 보는 공유기 · " + n.ssid(),
                "이 이름으로 " + seen.times() + "번 같은 회사 공유기에 연결했는데 지금은 다른 회사 공유기예요. 공유기를 바꾸지 않았다면 같은 이름의 가짜 Wi-Fi일 수 있어요. "
                    + "은행·로그인은 모바일 데이터로 하세요.", "wifi");
        if (seen.times() >= 2 && seen.securities().equals(Set.of(SAE)) && n.security() == PSK)
            return new PhoneRisk.Finding(PhoneRisk.Level.INFO, "Wi-Fi 보안 방식이 낮아졌어요 · " + n.ssid(),
                "전에는 WPA3로 연결했는데 지금은 WPA2예요. 공유기 설정을 바꿨다면 괜찮아요.", "wifi");
        return null;
    }

    /**
     * The findings for the network now, most serious first in PhoneRisk's order. seen: what was remembered of this name before this
     * connection (Seen.NONE for a name not seen, or null when the name is unknown). Actions: "wifi" (Wi-Fi settings), "vpn"
     * (VPN settings), "certs" (the user's certificates), "dns" (Private DNS), "location" (the permission that shows the name).
     */
    public static List<PhoneRisk.Finding> findings(Net n, Seen seen) {
        List<PhoneRisk.Finding> out = new ArrayList<>();
        PhoneRisk.Finding twin = twin(n, seen);
        if (twin != null) out.add(twin);
        if (!n.wifi()) out.add(new PhoneRisk.Finding(PhoneRisk.Level.OK, "Wi-Fi에 연결돼 있지 않아요", "모바일 데이터는 통신사 암호화로 보호돼요.", ""));
        else if (n.security() == OPEN)
            out.add(new PhoneRisk.Finding(PhoneRisk.Level.CAUTION, "암호 없는 공개 Wi-Fi · " + name(n),
                "같은 Wi-Fi에 있는 누구나 암호화 안 된 연결(http)을 엿볼 수 있고, 가짜 로그인 화면으로 보낼 수 있어요. 은행·결제·로그인은 모바일 데이터로 하세요. " + CARE, "wifi"));
        else if (n.security() == WEP)
            out.add(new PhoneRisk.Finding(PhoneRisk.Level.CAUTION, "WEP Wi-Fi · " + name(n),
                "WEP은 몇 분이면 풀리는 옛 방식이라 암호가 없는 것과 비슷해요. 집 공유기면 설정에서 WPA2·WPA3로 바꾸세요. " + CARE, "wifi"));
        else if (n.security() == OWE)
            out.add(new PhoneRisk.Finding(PhoneRisk.Level.INFO, "암호 없이 들어가는 Wi-Fi · " + name(n), "연결은 암호화돼요(보안 강화 공개). 누구나 들어올 수 있으니 공유 폴더·기기 찾기는 꺼 두세요.", "wifi"));
        else if (n.security() == UNKNOWN)
            out.add(new PhoneRisk.Finding(PhoneRisk.Level.INFO, "Wi-Fi 보안 방식을 알 수 없어요 · " + name(n), "Wi-Fi 설정에서 이 네트워크를 눌러 보안 방식을 확인하세요.", "wifi"));
        else out.add(new PhoneRisk.Finding(PhoneRisk.Level.OK, "Wi-Fi 암호화 · " + kind(n.security()) + " · " + name(n), "", ""));
        if (n.proxy() != null && !n.proxy().isBlank())
            out.add(new PhoneRisk.Finding(PhoneRisk.Level.CAUTION, "프록시가 설정돼 있어요 · " + n.proxy(),
                "웹 연결이 이 프록시를 거쳐서 주고받는 내용을 볼 수 있어요. 직접 설정한 게 아니면 Wi-Fi 설정 → 이 네트워크 → 프록시를 ‘없음’으로 바꾸세요.", "wifi"));
        if (n.userCas() != null && !n.userCas().isEmpty()) {
            String names = String.join(", ", n.userCas().subList(0, Math.min(3, n.userCas().size()))) + (n.userCas().size() > 3 ? " 외 " + (n.userCas().size() - 3) + "개" : "");
            out.add(new PhoneRisk.Finding(PhoneRisk.Level.CAUTION, "직접 설치한 인증서 " + n.userCas().size() + "개 · " + names,
                "이 인증서를 가진 쪽은 암호화된 연결(HTTPS)도 중간에서 열어 볼 수 있어요. 회사·학교가 준 것이거나 직접 설치한 게 아니면 지우세요: 보안 및 개인정보 보호 → 기타 보안 설정 → 사용자 인증서.", "certs"));
        }
        if (n.vpn() && !n.ownVpn()) {
            List<VpnApp> apps = n.vpnApps() == null ? List.of() : n.vpnApps();
            boolean outside = apps.stream().anyMatch(a -> !a.trusted());
            String who = apps.isEmpty() ? "어느 앱인지 Android가 알려 주지 않아요." : "VPN을 만들 수 있는 앱: " + String.join(", ", apps.stream().map(a -> a.label() + (a.trusted() ? "" : "(스토어 밖)")).toList()) + ".";
            out.add(new PhoneRisk.Finding(outside ? PhoneRisk.Level.CAUTION : PhoneRisk.Level.INFO, "다른 앱의 VPN이 켜져 있어요",
                "모든 인터넷이 그 VPN을 거쳐요. " + who + " 직접 켠 VPN이면 괜찮아요. 모르면 VPN 설정에서 끄세요.", "vpn"));
        }
        if (n.privateDns() == 1)
            out.add(new PhoneRisk.Finding(PhoneRisk.Level.OK, "개인 DNS 사용 중" + (n.dnsHost() == null || n.dnsHost().isBlank() ? "" : " · " + n.dnsHost()), "", ""));
        else if (n.privateDns() == 0) {
            boolean exposed = n.bare() || (n.proxy() != null && !n.proxy().isBlank()) || twin != null;
            out.add(new PhoneRisk.Finding(exposed ? PhoneRisk.Level.CAUTION : PhoneRisk.Level.INFO, "개인 DNS가 쓰이지 않아요",
                "켜면 공유기나 공개 Wi-Fi가 주소를 가짜 사이트로 돌리는 것(DNS 가로채기)을 막아요. " + DNS_WAY, "dns"));
        }
        if (n.openAutoConnect() == 1)
            out.add(new PhoneRisk.Finding(PhoneRisk.Level.INFO, "공개 Wi-Fi 자동 연결이 켜져 있어요", "모르는 공개 Wi-Fi에 저절로 붙을 수 있어요. Wi-Fi 설정의 자동 연결을 끄세요.", "wifi"));
        if (n.wifi() && !n.nameKnown())
            out.add(new PhoneRisk.Finding(PhoneRisk.Level.INFO, "Wi-Fi 이름이 보이지 않아요",
                "위치 권한과 위치가 켜져 있어야 Android가 Wi-Fi 이름과 공유기 주소를 알려 줘요. 같은 이름의 가짜 Wi-Fi를 알아보는 데 써요: 기기 안에서만 비교하고, 이름 대신 바꾼 값만 기억해요.", "location"));
        return PhoneRisk.sorted(out);
    }

    /**
     * The one warning worth a notification for the network now, or null: a twin, a bare Wi-Fi, a proxy, or a certificate set not
     * told before. The key says what was told about which network (the caller tells each key once). now: the time (ms); a network
     * whose name Android keeps back (location allowed only while the app is open) is told once a day, not on every connection
     * (검토: Android's id changes with each one, so the same bus Wi-Fi was told again at every rejoin).
     */
    public static Notice notice(Net n, Seen seen, long now) {
        String id = n.nameKnown() ? key(n.ssid()) : "unnamed" + Math.floorDiv(now + 9 * 3_600_000L, 86_400_000L);
        PhoneRisk.Finding twin = twin(n, seen);
        if (twin != null && twin.level() != PhoneRisk.Level.INFO)
            return new Notice(id + ":twin:" + n.security() + ":" + maker(n.bssid()), twin.title(), twin.detail(), "wifi", "Wi-Fi 설정");
        if (n.bare())
            return new Notice(id + ":bare:" + n.security(), (n.security() == WEP ? "WEP Wi-Fi 주의 · " : "공개 Wi-Fi 주의 · ") + name(n),
                "암호화 안 된 연결은 근처에서 엿볼 수 있어요. 은행·결제·로그인은 모바일 데이터로 하세요. " + CARE, n.privateDns() == 1 ? "wifi" : "dns", n.privateDns() == 1 ? "Wi-Fi 설정" : "개인 DNS 켜기");
        if (n.proxy() != null && !n.proxy().isBlank())
            return new Notice(id + ":proxy:" + n.proxy(), "프록시가 설정된 연결 · " + name(n), "웹 연결이 " + n.proxy() + "를 거쳐요. 직접 설정한 게 아니면 프록시를 ‘없음’으로 바꾸세요.", "wifi", "Wi-Fi 설정");
        if (n.userCas() != null && !n.userCas().isEmpty()) {
            List<String> sorted = new ArrayList<>(n.userCas()); java.util.Collections.sort(sorted);
            return new Notice("ca:" + key(String.join("|", sorted)), "직접 설치한 인증서 " + n.userCas().size() + "개",
                "이 인증서를 가진 쪽은 암호화된 연결도 열어 볼 수 있어요. 직접 설치한 게 아니면 지우세요.", "certs", "인증서 확인");
        }
        return null;
    }
}
