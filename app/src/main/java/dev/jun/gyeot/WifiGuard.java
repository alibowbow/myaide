package dev.jun.gyeot;

import android.Manifest;
import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.content.pm.ApplicationInfo;
import android.content.pm.PackageManager;
import android.content.pm.ResolveInfo;
import android.net.ConnectivityManager;
import android.net.LinkProperties;
import android.net.Network;
import android.net.NetworkCapabilities;
import android.net.NetworkRequest;
import android.net.ProxyInfo;
import android.net.VpnService;
import android.net.wifi.WifiInfo;
import android.net.wifi.WifiManager;
import android.provider.Settings;
import dev.jun.gyeot.core.PhoneRisk;
import dev.jun.gyeot.core.WifiRisk;
import dev.jun.gyeot.core.ZombieCheck;
import java.security.KeyStore;
import java.security.cert.Certificate;
import java.security.cert.X509Certificate;
import java.util.ArrayList;
import java.util.Enumeration;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import java.util.function.Function;
import org.json.JSONArray;
import org.json.JSONObject;

/**
 * 와이파이 해킹 방어, the Android side: reads what Android tells any app of the network the phone is on (the Wi-Fi's security,
 * its name and access point when location is allowed, a proxy, Private DNS, another app's VPN, certificates the user installed),
 * remembers each Wi-Fi name it joins as a hash with the security and router makers seen (core/WifiRisk), and when a joined
 * network is risky (open, WEP, a fake twin, a proxy, a new certificate) tells it once as a notification with the one tap that
 * helps. It listens through a ConnectivityManager callback in this process: Android calls it only when a network changes. Nothing
 * here is sent anywhere; no network is contacted.
 */
final class WifiGuard {
    private WifiGuard() {}
    static final String CHANNEL = "phone-security-wifi";
    private static final int NOTE = 34850;
    /** One reading: the network and Android's id for this connection (0 when not on Wi-Fi). */
    record Reading(WifiRisk.Net net, long handle) {}
    /** For tests: the reading to use instead of Android's. */
    static volatile Function<Context, Reading> reader;
    private static ConnectivityManager.NetworkCallback callback;
    private static final ExecutorService IO = Executors.newSingleThreadExecutor(r -> { Thread t = new Thread(r, "wifi-guard"); t.setDaemon(true); return t; });
    /** The connection last looked at (handle, name, access point, security) and its link (proxy, DNS), so a repeat does nothing. */
    private static volatile String lastSeen = "", lastLink = "";
    private static volatile Network lastNetwork;
    private static volatile WifiInfo lastInfo;

    static boolean on(Context c) { return SecurityWatch.prefs(c).getBoolean("wifiWarn", true); }
    static void set(Context c, boolean on) {
        SecurityWatch.prefs(c).edit().putBoolean("wifiWarn", on).apply();
        if (on) start(c); else stop(c);
    }

    /** Listens for Wi-Fi changes (main process, on start and when turned on). Cheap: no polling, Android calls back on a change. */
    static synchronized void start(Context context) {
        if (callback != null || !on(context)) return;
        Context c = context.getApplicationContext();
        ConnectivityManager cm = c.getSystemService(ConnectivityManager.class);
        if (cm == null) return;
        ConnectivityManager.NetworkCallback listen = new ConnectivityManager.NetworkCallback(ConnectivityManager.NetworkCallback.FLAG_INCLUDE_LOCATION_INFO) {
            // Android calls again for every signal-strength step: only a new connection, access point or security is looked at.
            @Override public void onCapabilitiesChanged(Network network, NetworkCapabilities caps) {
                WifiInfo info = caps.getTransportInfo() instanceof WifiInfo w ? w : null;
                if (info == null) return;
                String seen = network.getNetworkHandle() + "|" + info.getSSID() + "|" + info.getBSSID() + "|" + info.getCurrentSecurityType();
                lastNetwork = network; lastInfo = info;
                if (seen.equals(lastSeen)) return;
                lastSeen = seen;
                look(c, network, info);
            }
            // A proxy or Private DNS set on the network comes as a change of its link, not of its capabilities.
            @Override public void onLinkPropertiesChanged(Network network, LinkProperties link) {
                String now = proxy(link.getHttpProxy()) + "|" + link.isPrivateDnsActive();
                if (!network.equals(lastNetwork) || lastInfo == null || now.equals(lastLink)) return;
                lastLink = now;
                look(c, network, lastInfo);
            }
            @Override public void onLost(Network network) { if (network.equals(lastNetwork)) { lastSeen = ""; lastLink = ""; lastNetwork = null; lastInfo = null; } }
        };
        try {
            cm.registerNetworkCallback(new NetworkRequest.Builder().addTransportType(NetworkCapabilities.TRANSPORT_WIFI).build(), listen);
            callback = listen;
        } catch (RuntimeException refused) { /* the page still checks when opened */ }
    }
    static synchronized void stop(Context context) {
        if (callback == null) return;
        try { context.getApplicationContext().getSystemService(ConnectivityManager.class).unregisterNetworkCallback(callback); } catch (RuntimeException gone) { /* none */ }
        callback = null; lastSeen = ""; lastLink = ""; lastNetwork = null; lastInfo = null;
    }

    private static void look(Context c, Network network, WifiInfo info) {
        try { IO.execute(() -> { try { joined(c, network, info); } catch (RuntimeException unreadable) { /* the next change looks again */ } }); }
        catch (RuntimeException stopped) { /* none */ }
    }
    /** A Wi-Fi connection Android told of (off the main thread): remembered, and its warning told once. */
    static void joined(Context c, Network network, WifiInfo info) {
        if (!on(c) || info == null) return;
        WifiRisk.Net net = snapshot(c, network, info);
        long handle = network.getNetworkHandle();
        tell(c, WifiRisk.notice(net, observe(c, net, handle), System.currentTimeMillis()));
    }

    /** The network now (off the main thread): the Wi-Fi Android shows this app, with its name when location is allowed. */
    static Reading read(Context context) {
        Function<Context, Reading> fake = reader;
        if (fake != null) return fake.apply(context);
        Context c = context.getApplicationContext();
        ConnectivityManager cm = c.getSystemService(ConnectivityManager.class);
        Network wifi = null;
        try {
            for (Network n : cm.getAllNetworks()) {
                NetworkCapabilities caps = cm.getNetworkCapabilities(n);
                if (caps != null && caps.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) && !caps.hasTransport(NetworkCapabilities.TRANSPORT_VPN)) { wifi = n; break; }
            }
        } catch (RuntimeException unknown) { wifi = null; }
        if (wifi == null) return new Reading(snapshot(c, null, null), 0);
        // A plain question gets the name blanked out; a callback asked with location info gets it (when location is allowed).
        WifiInfo[] info = {null};
        CountDownLatch got = new CountDownLatch(1);
        Network target = wifi;
        ConnectivityManager.NetworkCallback once = new ConnectivityManager.NetworkCallback(ConnectivityManager.NetworkCallback.FLAG_INCLUDE_LOCATION_INFO) {
            @Override public void onCapabilitiesChanged(Network network, NetworkCapabilities caps) {
                if (network.equals(target) && caps.getTransportInfo() instanceof WifiInfo w) { info[0] = w; got.countDown(); }
            }
        };
        try {
            cm.registerNetworkCallback(new NetworkRequest.Builder().addTransportType(NetworkCapabilities.TRANSPORT_WIFI).build(), once);
            got.await(1500, TimeUnit.MILLISECONDS);
        } catch (RuntimeException | InterruptedException unavailable) { /* what the plain question says */ }
        finally { try { cm.unregisterNetworkCallback(once); } catch (RuntimeException none) { /* not registered */ } }
        if (info[0] == null) {
            try { NetworkCapabilities caps = cm.getNetworkCapabilities(wifi); if (caps != null && caps.getTransportInfo() instanceof WifiInfo w) info[0] = w; }
            catch (RuntimeException unknown) { /* none */ }
        }
        return new Reading(snapshot(c, wifi, info[0]), wifi.getNetworkHandle());
    }

    /** Everything about the network that Android tells any app. wifi null: not on Wi-Fi (the active network's proxy and DNS). */
    static WifiRisk.Net snapshot(Context c, Network wifi, WifiInfo info) {
        ConnectivityManager cm = c.getSystemService(ConnectivityManager.class);
        String ssid = "", bssid = "";
        int security = WifiRisk.UNKNOWN;
        if (info != null) {
            String name = info.getSSID();
            if (name != null && !name.equals(WifiManager.UNKNOWN_SSID) && !name.isBlank()) ssid = name.startsWith("\"") && name.endsWith("\"") && name.length() >= 2 ? name.substring(1, name.length() - 1) : name;
            String ap = info.getBSSID();
            if (ap != null && !ap.equals("02:00:00:00:00:00")) bssid = ap;
            try { security = info.getCurrentSecurityType(); } catch (RuntimeException unknown) { security = WifiRisk.UNKNOWN; }
        }
        Network active = null;
        try { active = cm.getActiveNetwork(); } catch (RuntimeException unknown) { /* none */ }
        LinkProperties link = null;
        try { link = cm.getLinkProperties(wifi != null ? wifi : active); } catch (RuntimeException unknown) { /* none */ }
        String proxy = proxy(link == null ? null : link.getHttpProxy());
        if (proxy.isEmpty()) { try { proxy = proxy(cm.getDefaultProxy()); } catch (RuntimeException unknown) { /* none */ } }
        int dns = -1; String dnsHost = "";
        if (link != null) { dns = link.isPrivateDnsActive() ? 1 : 0; dnsHost = link.getPrivateDnsServerName() == null ? "" : link.getPrivateDnsServerName(); }
        try { if ("off".equals(Settings.Global.getString(c.getContentResolver(), "private_dns_mode"))) dns = 0; } catch (RuntimeException hidden) { /* Android may keep it back */ }
        boolean vpn = false, own = false;
        try {
            for (Network n : cm.getAllNetworks()) {
                NetworkCapabilities caps = cm.getNetworkCapabilities(n);
                if (caps == null || !caps.hasTransport(NetworkCapabilities.TRANSPORT_VPN)) continue;
                vpn = true;
                if (caps.getOwnerUid() == android.os.Process.myUid()) own = true;
            }
        } catch (RuntimeException unknown) { /* none seen */ }
        if (vpn && !AppFirewall.blocked().isEmpty()) own = true;
        int auto;
        try { String pkg = Settings.Global.getString(c.getContentResolver(), "use_open_wifi_package"); auto = pkg == null || pkg.isBlank() ? 0 : 1; }
        catch (RuntimeException hidden) { auto = -1; }
        return new WifiRisk.Net(wifi != null, ssid, bssid, security, proxy, userCas(), vpn, own, vpn && !own ? vpnApps(c) : List.of(), dns, dnsHost, auto);
    }
    private static String proxy(ProxyInfo p) {
        if (p == null) return "";
        if (p.getPacFileUrl() != null && !android.net.Uri.EMPTY.equals(p.getPacFileUrl()) && !p.getPacFileUrl().toString().isBlank()) return p.getPacFileUrl().toString();
        return p.getHost() == null || p.getHost().isBlank() ? "" : p.getHost() + ":" + p.getPort();
    }
    /** The names of the certificates the user installed (Android's "user:" entries), each by its common name. */
    static List<String> userCas() {
        List<String> out = new ArrayList<>();
        try {
            KeyStore store = KeyStore.getInstance("AndroidCAStore");
            store.load(null);
            for (Enumeration<String> aliases = store.aliases(); aliases.hasMoreElements();) {
                String alias = aliases.nextElement();
                if (!alias.startsWith("user:")) continue;
                Certificate cert = store.getCertificate(alias);
                String name = alias.substring(5);
                if (cert instanceof X509Certificate x) {
                    String dn = x.getSubjectX500Principal().getName();
                    java.util.regex.Matcher cn = java.util.regex.Pattern.compile("(?:^|,)\\s*CN=([^,]+)").matcher(dn);
                    java.util.regex.Matcher org = java.util.regex.Pattern.compile("(?:^|,)\\s*O=([^,]+)").matcher(dn);
                    name = cn.find() ? cn.group(1) : org.find() ? org.group(1) : dn;
                }
                out.add(name.strip());
            }
        } catch (Exception unavailable) { /* none read */ }
        return out;
    }
    /** The apps that can run a VPN (they declare a VpnService), not this one: who may be behind another app's VPN. */
    static List<WifiRisk.VpnApp> vpnApps(Context c) {
        List<WifiRisk.VpnApp> out = new ArrayList<>();
        PackageManager pm = c.getPackageManager();
        Set<String> seen = new HashSet<>();
        try {
            for (ResolveInfo r : pm.queryIntentServices(new Intent(VpnService.SERVICE_INTERFACE), 0)) {
                if (r.serviceInfo == null) continue;
                String id = r.serviceInfo.packageName;
                if (id.equals(c.getPackageName()) || !seen.add(id)) continue;
                ApplicationInfo about = r.serviceInfo.applicationInfo;
                boolean system = about != null && (about.flags & (ApplicationInfo.FLAG_SYSTEM | ApplicationInfo.FLAG_UPDATED_SYSTEM_APP)) != 0;
                String installer = "";
                try { var source = pm.getInstallSourceInfo(id); installer = source.getInstallingPackageName() == null ? "" : source.getInstallingPackageName(); } catch (Exception unknown) { /* "" */ }
                String label = about == null ? id : pm.getApplicationLabel(about).toString();
                out.add(new WifiRisk.VpnApp(id, label, ZombieCheck.trusted(new PhoneRisk.App(id, label, system, installer, true, false, false, false, Set.of(), false))));
            }
        } catch (RuntimeException unknown) { /* none named */ }
        return out;
    }

    /**
     * What was remembered of this Wi-Fi name before this connection (WifiRisk.Seen.NONE for a new name, null when the name is not
     * known), counting this connection once (handle: Android's id for it). Kept as a hash of the name, with the securities and
     * router makers seen; at most 300 names, the oldest going first.
     */
    static synchronized WifiRisk.Seen observe(Context c, WifiRisk.Net net, long handle) {
        if (!net.wifi() || !net.nameKnown()) return null;
        SharedPreferences p = SecurityWatch.prefs(c);
        String key = WifiRisk.key(net.ssid());
        try {
            JSONObject all = new JSONObject(p.getString("wifiSeen", "{}"));
            JSONObject mine = all.optJSONObject(key);
            if (mine != null && mine.optLong("h", Long.MIN_VALUE) == handle) return seen(mine.optJSONObject("b"));
            WifiRisk.Seen before = mine == null ? WifiRisk.Seen.NONE : seen(mine);
            WifiRisk.Seen after = WifiRisk.remember(before, net);
            JSONObject next = json(after).put("h", handle).put("at", System.currentTimeMillis()).put("b", json(before));
            all.put(key, next);
            if (all.length() > 300) {
                String oldest = null; long at = Long.MAX_VALUE;
                for (var it = all.keys(); it.hasNext();) { String k = it.next(); long t = all.getJSONObject(k).optLong("at"); if (t < at) { at = t; oldest = k; } }
                if (oldest != null) all.remove(oldest);
            }
            p.edit().putString("wifiSeen", all.toString()).apply();
            return before;
        } catch (org.json.JSONException broken) {
            p.edit().remove("wifiSeen").apply();
            return WifiRisk.Seen.NONE;
        }
    }
    private static JSONObject json(WifiRisk.Seen s) throws org.json.JSONException {
        return new JSONObject().put("t", s.times()).put("s", new JSONArray(s.securities())).put("m", new JSONArray(s.makers()));
    }
    private static WifiRisk.Seen seen(JSONObject o) {
        if (o == null) return WifiRisk.Seen.NONE;
        Set<Integer> securities = new java.util.LinkedHashSet<>(); Set<String> makers = new java.util.LinkedHashSet<>();
        JSONArray s = o.optJSONArray("s"), m = o.optJSONArray("m");
        if (s != null) for (int i = 0; i < s.length(); i++) securities.add(s.optInt(i));
        if (m != null) for (int i = 0; i < m.length(); i++) makers.add(m.optString(i));
        return new WifiRisk.Seen(o.optInt("t"), securities, makers);
    }

    /** Marks a warning as told without a notification (the owner is looking at it on the Wi-Fi page). */
    static boolean told(Context c, WifiRisk.Notice notice) {
        if (notice == null) return true;
        synchronized (WifiGuard.class) {
            SharedPreferences p = SecurityWatch.prefs(c);
            JSONArray told;
            try { told = new JSONArray(p.getString("wifiTold", "[]")); } catch (org.json.JSONException broken) { told = new JSONArray(); }
            for (int i = 0; i < told.length(); i++) if (notice.key().equals(told.optString(i))) return true;
            told.put(notice.key());
            while (told.length() > 200) told.remove(0);
            p.edit().putString("wifiTold", told.toString()).apply();
            return false;
        }
    }
    /** The warning as a notification, once per key: what, where, why, and the one tap that helps. */
    static void tell(Context c, WifiRisk.Notice notice) {
        if (notice == null || told(c, notice)) return;
        NotificationManager nm = c.getSystemService(NotificationManager.class);
        if (nm == null || !nm.areNotificationsEnabled()) return;
        nm.createNotificationChannel(new NotificationChannel(CHANNEL, "Wi-Fi 경고", NotificationManager.IMPORTANCE_HIGH));
        // One id for the Wi-Fi warnings, each its own notification by its tag and each tap its own PendingIntent by its identifier
        // (검토: a hash-picked id overlapped the zombie and smishing alerts' and could replace one of them).
        int id = NOTE;
        String tag = "wifi:" + notice.key();
        PendingIntent look = PendingIntent.getActivity(c, id, SecurityWatch.unique(new Intent(c, PhoneSecurityActivity.class).putExtra("page", "wifi").addFlags(Intent.FLAG_ACTIVITY_NEW_TASK), tag),
            PendingIntent.FLAG_IMMUTABLE | PendingIntent.FLAG_UPDATE_CURRENT);
        Intent fix = SecurityWatch.unique(switch (notice.action()) {
            case "dns" -> new Intent(c, PhoneSecurityActivity.class).putExtra("page", "wifi").putExtra("fix", "dns").addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
            case "certs" -> SecurityPages.best(c, SecurityPages.certs());
            default -> SecurityPages.best(c, SecurityPages.wifi());
        }, tag + ":fix");
        Notification.Builder note = new Notification.Builder(c, CHANNEL).setSmallIcon(R.drawable.ic_lock)
            .setContentTitle(notice.title()).setContentText(notice.text()).setStyle(new Notification.BigTextStyle().bigText(notice.text()))
            .setVisibility(Notification.VISIBILITY_PRIVATE).setContentIntent(look).setAutoCancel(true);
        if (fix != null) note.addAction(new Notification.Action.Builder(null, notice.button(),
            PendingIntent.getActivity(c, id + 1000, fix, PendingIntent.FLAG_IMMUTABLE | PendingIntent.FLAG_UPDATE_CURRENT)).build());
        note.addAction(new Notification.Action.Builder(null, "Wi-Fi 점검", look).build());
        nm.notify(tag, id, note.build());
        try { ((GyeotApp) c.getApplicationContext()).store().phoneLog("● Wi-Fi 경고: " + notice.title().replaceAll(" · .*$", "")); }
        catch (RuntimeException noStore) { /* told */ }
    }
    /** Location allowed: what lets Android give the Wi-Fi's name. */
    static boolean nameAllowed(Context c) { return c.checkSelfPermission(Manifest.permission.ACCESS_FINE_LOCATION) == PackageManager.PERMISSION_GRANTED; }
}
