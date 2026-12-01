package dev.jun.gyeot.core;

import java.io.File;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.StandardCopyOption;
import java.util.ArrayList;
import java.util.List;
import org.json.JSONArray;
import org.json.JSONObject;
import static dev.jun.gyeot.core.Jsons.*;

/**
 * 마이튜브's own files in the app's private storage, on this phone only: the feeds (feeds.json), each feed's last choice
 * with when it was made (feed-<id>.json), and each feed's taste (taste-<id>.json: liked, skipped and already played).
 * Writes go to a temporary file first and replace the old one. Pure Java; every method is synchronized.
 */
public final class MyTubeBook {
    /** How many likes, skips and plays a feed remembers. */
    static final int LIKED = 60, SKIPPED = 80, PLAYED = 300;
    private final File dir;
    /**
     * Feeds deleted while this book is open (one for the app: MyTubeClient.book): what still writes for one afterwards (a
     * 라이브만 보기 check that ends after the delete, the player still on its videos marking one played or liked, a 저장 the AI
     * chose it for before it went) makes none of its files again; a 저장 into one is refused (keep). They came back as files
     * no list showed, holding the history 준 had deleted.
     */
    private final java.util.Set<String> removed = new java.util.HashSet<>();
    public MyTubeBook(File dir) { this.dir = dir; }
    public File dir() { return dir; }

    public synchronized List<MyTube.Feed> feeds() {
        List<MyTube.Feed> out = new ArrayList<>();
        JSONArray list = read("feeds.json").optJSONArray("feeds");
        for (int i = 0; list != null && i < list.length(); i++) { JSONObject o = list.optJSONObject(i); if (o != null && !o.optString("id").isEmpty()) out.add(MyTube.Feed.of(o)); }
        return out;
    }
    public synchronized MyTube.Feed feed(String id) { for (MyTube.Feed f : feeds()) if (f.id().equals(id)) return f; return null; }
    /** Adds the feed (a new id when it has none) or replaces the one with its id; returns it as saved. */
    public synchronized MyTube.Feed save(MyTube.Feed feed) throws IOException {
        List<MyTube.Feed> all = feeds();
        MyTube.Feed saved = feed;
        if (feed.id() == null || feed.id().isEmpty()) {
            // Never another feed's id (one made in the same millisecond, after one was deleted, had the same count).
            String id; int n = all.size();
            do { id = "f" + Long.toString(System.currentTimeMillis(), 36) + Integer.toString(n++, 36); } while (taken(all, id) || removed.contains(id));
            saved = feed.with(id);
        }
        removed.remove(saved.id()); // saved again by its id: its files are its own again
        boolean replaced = false;
        for (int i = 0; i < all.size(); i++) if (all.get(i).id().equals(saved.id())) { all.set(i, saved); replaced = true; }
        if (!replaced) all.add(saved);
        writeFeeds(all);
        return saved;
    }
    private static boolean taken(List<MyTube.Feed> all, String id) { for (MyTube.Feed f : all) if (f.id().equals(id)) return true; return false; }
    public synchronized void remove(String id) throws IOException {
        List<MyTube.Feed> all = feeds(); all.removeIf(f -> f.id().equals(id)); writeFeeds(all);
        removed.add(id);
        new File(dir, "feed-" + id + ".json").delete(); new File(dir, "taste-" + id + ".json").delete(); new File(dir, "pins-" + id + ".json").delete();
    }
    /**
     * Moves a feed one place earlier (up) or later in its own row: a 저장 목록 among the 저장 목록s, any other feed among the 추천
     * feeds. It used to swap with the next feed of either row, so a list moved past a feed the 저장 row does not show and the row
     * stayed as it was (준: "마이튜브 저장목록 편집이 안돼"). Returns whether it moved (false at the row's end).
     */
    public synchronized boolean move(String id, boolean up) throws IOException {
        List<MyTube.Feed> all = feeds();
        for (int i = 0; i < all.size(); i++) if (all.get(i).id().equals(id)) {
            boolean saved = all.get(i).saved();
            for (int j = up ? i - 1 : i + 1; j >= 0 && j < all.size(); j += up ? -1 : 1) {
                if (all.get(j).saved() != saved) continue;
                MyTube.Feed f = all.get(i); all.set(i, all.get(j)); all.set(j, f); writeFeeds(all); return true;
            }
            return false;
        }
        return false;
    }
    private void writeFeeds(List<MyTube.Feed> all) throws IOException {
        JSONArray list = new JSONArray(); for (MyTube.Feed f : all) list.put(f.json());
        write("feeds.json", obj("feeds", list));
    }

    // ── 저장 목록 (the 저장 row): the user's own lists of saved videos and channels ─────────
    /** The 저장 목록s in the order the 저장 row shows them (their order among the feeds). */
    public synchronized List<MyTube.Feed> lists() { List<MyTube.Feed> out = new ArrayList<>(); for (MyTube.Feed f : feeds()) if (f.saved()) out.add(f); return out; }
    /** The 저장 목록 by this name (spaces and case aside) or id; null when there is none. */
    public synchronized MyTube.Feed list(String named) { return MyTube.listNamed(lists(), named); }
    /**
     * A 저장 목록 made by 준 (＋ 새 목록, a list he named to save into, or one he renamed): the AI never renames, deletes or
     * empties it on its own (its own rename asks him first). Lists the AI named while saving are not.
     */
    public synchronized boolean mine(String id) { return read("pins-" + id + ".json").optBoolean("mine", false); }
    public synchronized void mine(String id, boolean on) throws IOException {
        JSONObject file = read("pins-" + id + ".json"); put(file, "mine", on); write("pins-" + id + ".json", file);
    }
    /**
     * A 저장 목록 by this name, empty, at the end of the 저장 row, ready for videos and channels; the one there already when a
     * list has this name (spaces and case aside), so a name is never made twice. mine: made by 준 (kept so).
     */
    public synchronized MyTube.Feed makeList(String name, boolean mine) throws IOException {
        String clean = name == null ? "" : name.strip().replaceAll("\\s+", " ");
        if (clean.isEmpty()) throw new IOException("목록 이름을 적어 주세요.");
        MyTube.Feed there = MyTube.listNamed(lists(), clean);
        if (there == null) there = save(MyTube.savedList(clean));
        if (mine && !mine(there.id())) mine(there.id(), true);
        return there;
    }
    /**
     * The 저장 목록 a video is saved into by name (the AI's {"do":"save","list":"운동 목록"}, said as 준 said it): the list of that
     * name, else the one named before the words that only say "a list" (운동 목록, 운동 영상 → 운동), else a new list by the name
     * without 목록 (홈트 목록 → 홈트), 준's. Saving into a list that is there leaves whose it is as it was. Saving cannot lose
     * anything, so the name is read more loosely than a rename or a delete (MyTube.feedToChange), which never takes a near name.
     */
    public synchronized MyTube.Feed listToSave(String named) throws IOException {
        MyTube.Feed there = MyTube.listToSave(lists(), named);
        return there != null ? there : makeList(MyTube.newListName(named), true);
    }
    /**
     * Lists from before 준 could make them by hand carry no mark of whose they are, though the old 마이튜브 made and renamed lists
     * for him too (the channel 저장 sheet's 새 목록, 목록 편집's name): each becomes his, but 저장, the app's own. Done once
     * (lists.json remembers it), as 마이튜브 first opens after the update: a list the AI names later stays the AI's. Returns how
     * many it marked.
     */
    public synchronized int claimLists() throws IOException {
        JSONObject done = read("lists.json"); if (done.optBoolean("claimed")) return 0;
        int marked = 0;
        for (MyTube.Feed f : lists()) {
            if (MyTube.SAVED_FEED_NAME.equals(f.name()) || mine(f.id())) continue;
            mine(f.id(), true); marked++;
        }
        put(done, "claimed", true); write("lists.json", done);
        return marked;
    }
    /** A 저장 목록's new name: its id, videos, channels and settings stay. Another list's name (spaces and case aside) is refused. */
    public synchronized MyTube.Feed renameList(String id, String name) throws IOException {
        String clean = name == null ? "" : name.strip().replaceAll("\\s+", " ");
        if (clean.isEmpty()) throw new IOException("목록 이름을 적어 주세요.");
        MyTube.Feed f = feed(id); if (f == null || !f.saved()) throw new IOException("그 목록을 찾지 못했어요.");
        MyTube.Feed same = MyTube.listNamed(lists(), clean);
        if (same != null && !same.id().equals(id)) throw new IOException("‘" + same.name() + "’ 목록이 이미 있어요. 다른 이름을 적어 주세요.");
        return clean.equals(f.name()) ? f : save(new MyTube.Feed(f.id(), clean, f.kind(), f.about(), f.channel(), f.days()));
    }
    /** The 저장 목록s in this order (ids not given keep theirs after), in the places the 저장 row has among the feeds. */
    public synchronized void orderLists(List<String> ids) throws IOException {
        List<MyTube.Feed> all = feeds(), lists = new ArrayList<>(), ordered = new ArrayList<>();
        for (MyTube.Feed f : all) if (f.saved()) lists.add(f);
        for (String id : ids) for (MyTube.Feed f : lists) if (f.id().equals(id) && !ordered.contains(f)) ordered.add(f);
        for (MyTube.Feed f : lists) if (!ordered.contains(f)) ordered.add(f);
        int next = 0; for (int i = 0; i < all.size(); i++) if (all.get(i).saved()) all.set(i, ordered.get(next++));
        writeFeeds(all);
    }
    /** The 저장 목록 a video is saved in (the first in the row's order); null when none holds it. */
    public synchronized MyTube.Feed savedIn(String videoId) {
        for (MyTube.Feed f : lists()) for (MyTube.Video v : pinned(f.id())) if (v.id().equals(videoId)) return f;
        return null;
    }
    /**
     * Takes a saved video from one 저장 목록 into another (at its top, as 저장 puts it): kept there first and only then taken
     * out here, so a failure in between leaves it in both, never in neither. Returns it as it is now kept; null when from holds
     * no such video.
     */
    public synchronized MyTube.Video moveVideo(String from, String to, String videoId) throws IOException {
        if (from.equals(to)) return null;
        MyTube.Video found = null;
        for (MyTube.Video v : pinned(from)) if (v.id().equals(videoId)) { found = v; break; }
        if (found == null) for (MyTube.Video v : videos(from)) if (v.id().equals(videoId)) { found = v; break; }
        if (found == null) return null;
        keep(to, found);
        unpin(from, videoId);
        return found;
    }
    /** Moves a saved video one place up (earlier) or down in its 저장 목록; what the list shows follows (a 라이브만 보기 list shows its broadcasts). */
    public synchronized boolean shift(String list, String videoId, boolean up) throws IOException {
        List<MyTube.Video> pins = pinned(list);
        for (int i = 0; i < pins.size(); i++) if (pins.get(i).id().equals(videoId)) {
            int j = up ? i - 1 : i + 1; if (j < 0 || j >= pins.size()) return false;
            MyTube.Video v = pins.get(i); pins.set(i, pins.get(j)); pins.set(j, v);
            orderPins(list, pins);
            return true;
        }
        return false;
    }
    /** To the top of its 저장 목록. */
    public synchronized boolean toTop(String list, String videoId) throws IOException {
        List<MyTube.Video> pins = pinned(list); MyTube.Video found = null;
        for (MyTube.Video v : pins) if (v.id().equals(videoId)) found = v;
        if (found == null || pins.get(0) == found) return false;
        pins.remove(found); pins.add(0, found); orderPins(list, pins); return true;
    }
    private void orderPins(String list, List<MyTube.Video> pins) throws IOException {
        JSONArray out = new JSONArray(); for (MyTube.Video v : pins) out.put(v.json());
        JSONObject file = read("pins-" + list + ".json"); put(file, "videos", out); write("pins-" + list + ".json", file);
        if (liveWatch(list)) return;
        // What the list shows: its saved videos in their new order, anything else it showed after them.
        List<MyTube.Video> shown = new ArrayList<>(pins);
        for (MyTube.Video v : videos(list)) if (shown.stream().noneMatch(k -> k.id().equals(v.id()))) shown.add(v);
        videos(list, shown, refreshedAt(list));
    }

    /** 피드 목록 자동 정리: the feeds in this order (ids not listed keep their place after), with new names where given. */
    public synchronized void arrange(List<String> order, java.util.Map<String, String> renames) throws IOException {
        List<MyTube.Feed> all = feeds(), out = new ArrayList<>();
        for (String id : order) for (MyTube.Feed f : all) if (f.id().equals(id) && !out.contains(f)) out.add(f);
        for (MyTube.Feed f : all) if (!out.contains(f)) out.add(f);
        for (int i = 0; i < out.size(); i++) {
            MyTube.Feed f = out.get(i); String name = renames == null ? null : renames.get(f.id());
            if (name != null && !name.isBlank()) out.set(i, new MyTube.Feed(f.id(), name.strip(), f.kind(), f.about(), f.channel(), f.days()));
        }
        writeFeeds(out);
    }

    // ── 라이브 채널 (channels.json): channels saved to go straight to their live broadcast ──
    public synchronized List<MyTube.Channel> channels() {
        List<MyTube.Channel> out = new ArrayList<>(); JSONArray list = read("channels.json").optJSONArray("channels");
        for (int i = 0; list != null && i < list.length(); i++) { JSONObject o = list.optJSONObject(i); if (o != null && !o.optString("id").isEmpty()) out.add(MyTube.Channel.of(o)); }
        return out;
    }
    /** Saves a channel (once; again moves it first), at most 20. */
    public synchronized void saveChannel(MyTube.Channel channel) throws IOException {
        List<MyTube.Channel> all = channels(); all.removeIf(c -> c.id().equals(channel.id())); all.add(0, channel);
        while (all.size() > 20) all.remove(all.size() - 1);
        JSONArray list = new JSONArray(); for (MyTube.Channel c : all) list.put(c.json());
        write("channels.json", obj("channels", list));
    }
    public synchronized void removeChannel(String id) throws IOException {
        List<MyTube.Channel> all = channels(); all.removeIf(c -> c.id().equals(id));
        JSONArray list = new JSONArray(); for (MyTube.Channel c : all) list.put(c.json());
        write("channels.json", obj("channels", list));
    }

    // ── 마이튜브 AI's conversation (chat.json), the newest CHAT lines ───────
    static final int CHAT = 200;
    /** One line of the conversation: the user's (typed or spoken), the AI's, or what the app did (note). */
    public record Line(long id, String role, String text, boolean spoken, long at) {
        public JSONObject json() { return obj("id", id, "role", role, "text", text, "spoken", spoken, "at", at); }
    }
    public synchronized List<Line> chat() {
        List<Line> out = new ArrayList<>(); JSONArray list = read("chat.json").optJSONArray("lines");
        for (int i = 0; list != null && i < list.length(); i++) {
            JSONObject o = list.optJSONObject(i);
            if (o != null) out.add(new Line(o.optLong("id"), o.optString("role"), o.optString("text"), o.optBoolean("spoken"), o.optLong("at")));
        }
        return out;
    }
    /** Writes a line; returns its id (increasing, never 0). */
    public synchronized long say(String role, String text, boolean spoken) throws IOException {
        String clean = text == null ? "" : text.strip(); if (clean.isEmpty()) return 0;
        if (clean.length() > 8000) clean = clean.substring(0, 8000);
        List<Line> lines = chat();
        long id = Math.max(System.currentTimeMillis(), lines.isEmpty() ? 0 : lines.get(lines.size() - 1).id() + 1);
        lines.add(new Line(id, role, clean, spoken, System.currentTimeMillis()));
        while (lines.size() > CHAT) lines.remove(0);
        JSONArray list = new JSONArray(); for (Line l : lines) list.put(l.json());
        write("chat.json", obj("lines", list));
        return id;
    }
    public synchronized void clearChat() throws IOException { write("chat.json", obj("lines", new JSONArray())); }

    /** The feed's last choice, best first. */
    public synchronized List<MyTube.Video> videos(String feed) { return list(read("feed-" + feed + ".json").optJSONArray("videos")); }
    /** When the feed's last choice was made (epoch ms; 0 for never). */
    public synchronized long refreshedAt(String feed) { return read("feed-" + feed + ".json").optLong("at"); }
    public synchronized void videos(String feed, List<MyTube.Video> videos, long at) throws IOException {
        JSONArray list = new JSONArray(); for (MyTube.Video v : videos) list.put(v.json());
        write("feed-" + feed + ".json", obj("at", at, "videos", list));
    }

    /**
     * 저장: the video at the top of the feed's list (once), liked, and kept there through every 새로 고르기. A 라이브만 보기
     * list shows only broadcasts on air, so a video that is not one is kept without joining what it shows (목록 편집 lists it).
     */
    public synchronized void keep(String feed, MyTube.Video video) throws IOException {
        if (removed.contains(feed)) throw new IOException("그 목록은 지워졌어요.");
        if (video.live() || !liveWatch(feed)) {
            List<MyTube.Video> list = videos(feed); list.removeIf(v -> v.id().equals(video.id())); list.add(0, video);
            videos(feed, list, refreshedAt(feed));
        }
        // Every one kept: it used to keep 200 and drop the oldest without a word (CLAUDE.md: no count limit on what is saved).
        List<MyTube.Video> pins = pinned(feed); pins.removeIf(v -> v.id().equals(video.id())); pins.add(0, video);
        JSONArray out = new JSONArray(); for (MyTube.Video v : pins) out.put(v.json());
        JSONObject file = read("pins-" + feed + ".json"); put(file, "videos", out); write("pins-" + feed + ".json", file);
        mark(feed, video, true);
    }
    /** How many the feed holds (곡 수 · 영상 수): one of MyTube.SIZES, MyTube.SIZE unless chosen. */
    public synchronized int size(String feed) { int n = read("pins-" + feed + ".json").optInt("size", MyTube.SIZE); return n > 0 ? Math.min(100, n) : MyTube.SIZE; }
    public synchronized void size(String feed, int n) throws IOException {
        JSONObject file = read("pins-" + feed + ".json"); put(file, "size", Math.max(1, Math.min(100, n))); write("pins-" + feed + ".json", file);
    }
    /** 라이브만 보기 of a 저장 목록: it shows only the broadcasts on air now of the channels saved in it. */
    public synchronized boolean liveWatch(String feed) { return read("pins-" + feed + ".json").optBoolean("live", false); }
    public synchronized void liveWatch(String feed, boolean on) throws IOException {
        JSONObject file = read("pins-" + feed + ".json"); put(file, "live", on); write("pins-" + feed + ".json", file);
    }
    /** The videos saved into the feed by hand: they stay at its top whatever the AI chooses next. */
    public synchronized List<MyTube.Video> pinned(String feed) { return list(read("pins-" + feed + ".json").optJSONArray("videos")); }
    /** Takes a saved video out of the feed: off its pins and off what it shows now (a broadcast on air comes back with the next check). */
    public synchronized void unpin(String feed, String id) throws IOException {
        List<MyTube.Video> pins = pinned(feed); pins.removeIf(v -> v.id().equals(id));
        JSONArray out = new JSONArray(); for (MyTube.Video v : pins) out.put(v.json());
        JSONObject file = read("pins-" + feed + ".json"); put(file, "videos", out); write("pins-" + feed + ".json", file);
        List<MyTube.Video> shown = videos(feed);
        if (shown.removeIf(v -> v.id().equals(id))) videos(feed, shown, refreshedAt(feed));
    }
    /** What the feed shows is out of date (its channels changed): it keeps showing it, and the next showing checks again. */
    public synchronized void stale(String feed) throws IOException { videos(feed, videos(feed), 0); }
    /** The channels saved into a feed (a live broadcast kept there): each 새로 고르기 looks at them first. */
    public synchronized List<MyTube.Channel> sources(String feed) {
        List<MyTube.Channel> out = new ArrayList<>(); JSONArray list = read("pins-" + feed + ".json").optJSONArray("channels");
        for (int i = 0; list != null && i < list.length(); i++) { JSONObject o = list.optJSONObject(i); if (o != null && !o.optString("path").isEmpty()) out.add(MyTube.Channel.of(o)); }
        return out;
    }
    public synchronized void addSource(String feed, MyTube.Channel channel) throws IOException {
        if (channel == null || channel.path().isEmpty()) return;
        // Every one kept (a 21st took the first one's place before).
        List<MyTube.Channel> all = sources(feed); all.removeIf(c -> c.path().equalsIgnoreCase(channel.path())); all.add(channel);
        JSONArray out = new JSONArray(); for (MyTube.Channel c : all) out.put(c.json());
        JSONObject file = read("pins-" + feed + ".json"); put(file, "channels", out); write("pins-" + feed + ".json", file);
    }
    public synchronized void removeSource(String feed, String path) throws IOException {
        List<MyTube.Channel> all = sources(feed); all.removeIf(c -> c.path().equalsIgnoreCase(path));
        JSONArray out = new JSONArray(); for (MyTube.Channel c : all) out.put(c.json());
        JSONObject file = read("pins-" + feed + ".json"); put(file, "channels", out); write("pins-" + feed + ".json", file);
    }
    public synchronized MyTube.Taste taste(String feed) {
        JSONObject t = read("taste-" + feed + ".json");
        return new MyTube.Taste(list(t.optJSONArray("liked")), list(t.optJSONArray("skipped")));
    }
    /** The ids played in this feed lately, so a music feed keeps finding new songs. */
    public synchronized List<String> played(String feed) {
        JSONArray ids = read("taste-" + feed + ".json").optJSONArray("played"); List<String> out = new ArrayList<>();
        for (int i = 0; ids != null && i < ids.length(); i++) out.add(ids.optString(i));
        return out;
    }
    public synchronized boolean liked(String feed, String id) { for (MyTube.Video v : taste(feed).liked()) if (v.id().equals(id)) return true; return false; }
    /** A like (true) or a skip (false): it leaves the other list, newest first, each list capped. */
    public synchronized void mark(String feed, MyTube.Video video, boolean like) throws IOException {
        JSONObject t = read("taste-" + feed + ".json");
        JSONArray liked = without(t.optJSONArray("liked"), video.id()), skipped = without(t.optJSONArray("skipped"), video.id());
        JSONObject entry = obj("id", video.id(), "title", video.title(), "channel", video.channel());
        put(t, "liked", like ? first(entry, liked, LIKED) : liked);
        put(t, "skipped", like ? skipped : first(entry, skipped, SKIPPED));
        write("taste-" + feed + ".json", t);
    }
    /** Takes back a like. */
    public synchronized void unlike(String feed, String id) throws IOException {
        JSONObject t = read("taste-" + feed + ".json"); put(t, "liked", without(t.optJSONArray("liked"), id)); write("taste-" + feed + ".json", t);
    }
    public synchronized void playedNow(String feed, String id) throws IOException {
        JSONObject t = read("taste-" + feed + ".json");
        JSONArray ids = t.optJSONArray("played"), out = new JSONArray().put(id);
        for (int i = 0; ids != null && i < ids.length() && out.length() < PLAYED; i++) if (!ids.optString(i).equals(id)) out.put(ids.optString(i));
        put(t, "played", out); write("taste-" + feed + ".json", t);
    }

    private static JSONArray without(JSONArray list, String id) {
        JSONArray out = new JSONArray();
        for (int i = 0; list != null && i < list.length(); i++) { JSONObject o = list.optJSONObject(i); if (o != null && !id.equals(o.optString("id"))) out.put(o); }
        return out;
    }
    private static JSONArray first(JSONObject entry, JSONArray rest, int cap) {
        JSONArray out = new JSONArray().put(entry);
        for (int i = 0; i < rest.length() && out.length() < cap; i++) out.put(rest.opt(i));
        return out;
    }
    private static List<MyTube.Video> list(JSONArray a) {
        List<MyTube.Video> out = new ArrayList<>();
        for (int i = 0; a != null && i < a.length(); i++) { JSONObject o = a.optJSONObject(i); if (o != null && !o.optString("id").isEmpty()) out.add(MyTube.Video.of(o)); }
        return out;
    }
    /** The feed a file belongs to (feed-, taste-, pins-<id>.json); "" for the book's own files. */
    private static String owner(String name) {
        for (String head : new String[]{"feed-", "taste-", "pins-"}) if (name.startsWith(head) && name.endsWith(".json")) return name.substring(head.length(), name.length() - 5);
        return "";
    }
    private JSONObject read(String name) {
        File f = new File(dir, name);
        try { return f.isFile() ? new JSONObject(Files.readString(f.toPath(), StandardCharsets.UTF_8)) : new JSONObject(); }
        catch (Exception unreadable) { return new JSONObject(); }
    }
    private void write(String name, JSONObject value) throws IOException {
        if (removed.contains(owner(name))) return; // a deleted feed's file is not made again
        if (!dir.isDirectory() && !dir.mkdirs()) throw new IOException("마이튜브 저장 폴더를 만들지 못했어요.");
        File tmp = new File(dir, name + ".tmp");
        Files.writeString(tmp.toPath(), value.toString(), StandardCharsets.UTF_8);
        Files.move(tmp.toPath(), new File(dir, name).toPath(), StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE);
    }
}
