package dev.jun.gyeot;

import android.content.Context;
import android.content.SharedPreferences;

import org.json.JSONObject;

import java.io.File;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

/**
 * The Live2D-style avatars made on this phone (아바타 만들기): one folder each under files/live-avatars (rig.json, the layer PNGs,
 * work/ with the GPT candidates and every Nano Banana try), which one is in use, and its two switches: shown as the agent's face
 * in the main chat's header, and saying 음성조작's answers aloud while its stage is open. Nothing leaves the phone from here.
 */
final class LiveAvatarStore {
    private LiveAvatarStore() {}
    static final String DIR = "live-avatars", RIG = "rig.json", WORK = "work", JOB = "job.json";
    private static final String PREFS = "live_avatar", CURRENT = "current", FACE = "face", ALOUD = "aloud";

    /** One avatar: finished (rig.json there) or still being made (its job.json only). */
    record Entry(String id, String name, long made, boolean done, File dir) {}

    static File root(Context c) { return new File(c.getFilesDir(), DIR); }
    static File dir(Context c, String id) { return new File(root(c), safe(id)); }
    static File work(Context c, String id) { return new File(dir(c, id), WORK); }
    static String newId() { return "a" + Long.toString(System.currentTimeMillis(), 36) + UUID.randomUUID().toString().substring(0, 6); }
    private static String safe(String id) { return id == null ? "_" : id.replaceAll("[^A-Za-z0-9_-]", "_"); }

    private static SharedPreferences prefs(Context c) { return c.getSharedPreferences(PREFS, Context.MODE_PRIVATE); }
    /** The avatar in use, "" for none. */
    static String current(Context c) { String id = prefs(c).getString(CURRENT, ""); return id.isEmpty() || !new File(dir(c, id), RIG).isFile() ? "" : id; }
    static void current(Context c, String id) { prefs(c).edit().putString(CURRENT, id == null ? "" : id).apply(); AssistantProfile.refreshAll(); }
    /** Whether the avatar in use is the agent's face in the main chat's header (instead of the profile picture). */
    static boolean face(Context c) { return prefs(c).getBoolean(FACE, false); }
    static void face(Context c, boolean on) { prefs(c).edit().putBoolean(FACE, on).apply(); AssistantProfile.refreshAll(); }
    /** Whether 음성조작's answers are said aloud while the avatar's stage is open (on until turned off). */
    static boolean aloud(Context c) { return prefs(c).getBoolean(ALOUD, true); }
    static void aloud(Context c, boolean on) { prefs(c).edit().putBoolean(ALOUD, on).apply(); }

    /** Every avatar, newest first (IO thread). */
    static List<Entry> list(Context c) {
        List<Entry> out = new ArrayList<>();
        File[] dirs = root(c).listFiles(File::isDirectory);
        if (dirs == null) return out;
        for (File d : dirs) {
            JSONObject rig = read(new File(d, RIG)), job = read(new File(new File(d, WORK), JOB));
            if (rig == null && job == null) continue;
            JSONObject about = rig != null ? rig : job;
            out.add(new Entry(d.getName(), about.optString("name", "아바타"), about.optLong("made", d.lastModified()), rig != null, d));
        }
        out.sort((a, b) -> Long.compare(b.made(), a.made()));
        return out;
    }
    /** The rig of an avatar, null when it is not finished or unreadable. */
    static JSONObject rig(Context c, String id) { return read(new File(dir(c, id), RIG)); }
    static JSONObject read(File f) {
        try { return f.isFile() ? new JSONObject(new String(Files.readAllBytes(f.toPath()), StandardCharsets.UTF_8)) : null; }
        catch (Exception unreadable) { return null; }
    }
    static void write(File f, JSONObject json) throws java.io.IOException {
        File parent = f.getParentFile(); if (parent != null && !parent.isDirectory() && !parent.mkdirs()) throw new java.io.IOException("폴더를 만들지 못했어요.");
        File tmp = new File(f.getPath() + ".tmp");
        Files.write(tmp.toPath(), json.toString().getBytes(StandardCharsets.UTF_8));
        if (!tmp.renameTo(f)) { Files.copy(tmp.toPath(), f.toPath(), java.nio.file.StandardCopyOption.REPLACE_EXISTING); tmp.delete(); }
    }
    /** Renames an avatar. */
    static void rename(Context c, String id, String name) throws Exception {
        File f = new File(dir(c, id), RIG); JSONObject rig = read(f); if (rig == null) return;
        rig.put("name", name); write(f, rig); AssistantProfile.refreshAll();
    }
    /** Deletes an avatar and everything made for it. */
    static void delete(Context c, String id) {
        delete(dir(c, id));
        if (id.equals(prefs(c).getString(CURRENT, ""))) current(c, "");
    }
    private static void delete(File f) {
        File[] children = f.listFiles();
        if (children != null) for (File child : children) delete(child);
        //noinspection ResultOfMethodCallIgnored
        f.delete();
    }
}
