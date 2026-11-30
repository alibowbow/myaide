package dev.jun.gyeot;

import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.app.job.JobInfo;
import android.app.job.JobScheduler;
import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import dev.jun.gyeot.core.Proactive;
import dev.jun.gyeot.core.Proactive.Card;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.List;
import org.json.JSONArray;
import org.json.JSONObject;

/**
 * 먼저 챙기기 on the phone (core/Proactive): 나에 대한 이해 and 오늘의 제안, while the switch is on. The note is made again about
 * once a day when the app comes to the front; the morning cards are made by a job at the chosen time (BriefingJob, network
 * needed) with a notification, or when the app is opened after that time if the job has not run. Both are light work, Gemma
 * 4 or Groq first (Chores), on the Gemini or Groq key. Turning it off stops the job and the note no longer goes anywhere.
 */
final class Briefing {
    private Briefing() {}
    static final int JOB = 4107, NOTIFICATION = 4108, REVIEW_JOB = 4109, REVIEW_NOTIFICATION = 4110;
    /** The job's kind, in its extras: the morning cards or the evening review. */
    static final String KIND = "kind", MORNING = "morning", EVENING = "evening";
    private static final String CHANNEL = "suggestions";
    private static volatile boolean running;

    static boolean on(AppStore store) { return store.settings.getBoolean("proactive", false); }
    /** Turned on: the note and today's cards are made soon (when due), and the job is set. Off: the job goes. */
    static void turn(Context context, AppStore store, boolean on) {
        store.settings.edit().putBoolean("proactive", on).apply();
        if (on) { schedule(context, store); catchUp(context, store); }
        else { JobScheduler jobs = context.getSystemService(JobScheduler.class); if (jobs != null) { jobs.cancel(JOB); jobs.cancel(REVIEW_JOB); } }
        store.changed();
    }
    /** 나에 대한 이해 as it goes to the AIs: "" while 먼저 챙기기 is off. */
    static String profile(AppStore store) { return on(store) ? store.settings.getString("aboutAi", "").strip() : ""; }
    /** The note as kept (shown on its page even while off), and when it was made. */
    static String note(AppStore store) { return store.settings.getString("aboutAi", ""); }
    static long noteAt(AppStore store) { return store.settings.getLong("aboutAiAt", 0); }
    /** The user changed the note: kept as written, and the next one keeps their changes. */
    static void edit(AppStore store, String text) {
        String value = text == null ? "" : text.strip();
        if (value.length() > Proactive.PROFILE_LIMIT) value = value.substring(0, Proactive.PROFILE_LIMIT);
        store.settings.edit().putString("aboutAi", value).putBoolean("aboutAiEdited", true).apply(); store.changed();
    }
    /** 하루 돌아보기 (its own switch, under 먼저 챙기기) and when it comes. */
    static boolean reviewOn(AppStore store) { return on(store) && store.settings.getBoolean("reviewOn", false); }
    static void review(Context context, AppStore store, boolean value) {
        store.settings.edit().putBoolean("reviewOn", value).apply();
        if (reviewOn(store)) scheduleReview(context, store); else { JobScheduler jobs = context.getSystemService(JobScheduler.class); if (jobs != null) jobs.cancel(REVIEW_JOB); }
        store.changed();
    }
    static int reviewMinutes(AppStore store) { return store.settings.getInt("reviewMinutes", Proactive.EVENING); }
    static void reviewMinutes(Context context, AppStore store, int value) { store.settings.edit().putInt("reviewMinutes", value).apply(); if (reviewOn(store)) scheduleReview(context, store); store.changed(); }
    /**
     * Writes today's 하루 돌아보기 as a page (페이지 → 하루 돌아보기), and tells it (tell) with a notification that opens it.
     * Blocking; throws why it could not. Returns the page's id.
     */
    static String evening(Context context, AppStore store, boolean tell) throws Exception {
        long now = System.currentTimeMillis(); ZoneId zone = ZoneId.systemDefault(); long since = Proactive.startOfDay(now, zone);
        String schedule = "";
        try { schedule = MainChatCalendar.context(context, store, "오늘 일정 알려줘", now); } catch (RuntimeException unreadable) { /* No calendar. */ }
        String input = Proactive.reviewInput(now, zone, schedule, chatSince(store, since), worksSince(store, since), recordsSince(store, since));
        String text = Proactive.profile(Chores.run(store, Proactive.REVIEW, input, !tell));
        if (text.isBlank()) throw new IllegalStateException("돌아보기를 만들지 못했어요.");
        String day = Proactive.day(now, zone);
        dev.jun.gyeot.core.PageBook.Page page = PageStore.book(context).save(day + " 하루 돌아보기", "하루 돌아보기", dev.jun.gyeot.core.PageBook.MARKDOWN, text, "", "");
        store.settings.edit().putString("reviewDay", day).putString("reviewPage", page.id()).apply(); store.changed();
        if (tell) tellReview(context, page.id(), text);
        return page.id();
    }
    private static void tellReview(Context context, String pageId, String text) {
        NotificationManager notifications = context.getSystemService(NotificationManager.class); if (notifications == null) return;
        if (notifications.getNotificationChannel(CHANNEL) == null) notifications.createNotificationChannel(new NotificationChannel(CHANNEL, "오늘의 제안", NotificationManager.IMPORTANCE_DEFAULT));
        String first = text.strip().split("\n")[0].replace("**", "").strip();
        Intent open = new Intent(context, PagesActivity.class).putExtra(PagesActivity.OPEN, pageId).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TOP | Intent.FLAG_ACTIVITY_SINGLE_TOP);
        PendingIntent tap = PendingIntent.getActivity(context, REVIEW_NOTIFICATION, open, PendingIntent.FLAG_IMMUTABLE | PendingIntent.FLAG_UPDATE_CURRENT);
        Notification notification = new Notification.Builder(context, CHANNEL).setSmallIcon(R.drawable.ic_notification)
            .setContentTitle("오늘 하루 돌아보기").setContentText(first).setStyle(new Notification.BigTextStyle().bigText(first)).setContentIntent(tap).setAutoCancel(true).build();
        try { notifications.notify(REVIEW_NOTIFICATION, notification); } catch (SecurityException noPermission) { /* It waits in 페이지. */ }
    }
    /** The review's job, at its time next (today when still ahead and not made, else tomorrow). */
    static void scheduleReview(Context context, AppStore store) {
        JobScheduler jobs = context.getSystemService(JobScheduler.class); if (jobs == null) return;
        long now = System.currentTimeMillis();
        boolean made = Proactive.day(now, ZoneId.systemDefault()).equals(store.settings.getString("reviewDay", ""));
        long at = Proactive.nextMorning(now, ZoneId.systemDefault(), reviewMinutes(store), made), wait = Math.max(0, at - now);
        if (store.settings.getLong("reviewJobAt", 0) == at && jobs.getPendingJob(REVIEW_JOB) != null) return;
        android.os.PersistableBundle extras = new android.os.PersistableBundle(); extras.putString(KIND, EVENING);
        JobInfo job = new JobInfo.Builder(REVIEW_JOB, new ComponentName(context, BriefingJob.class)).setMinimumLatency(wait).setOverrideDeadline(wait + 2 * 3_600_000L)
            .setRequiredNetworkType(JobInfo.NETWORK_TYPE_ANY).setPersisted(true).setExtras(extras).build();
        try { if (jobs.schedule(job) == JobScheduler.RESULT_SUCCESS) store.settings.edit().putLong("reviewJobAt", at).apply(); } catch (RuntimeException refused) { /* Opening the app makes it. */ }
    }
    /** The review's job ran: today's review when due, then the next evening. Blocking. */
    static void eveningDue(Context context, AppStore store) {
        if (!reviewOn(store)) return;
        try { if (Proactive.morningDue(System.currentTimeMillis(), ZoneId.systemDefault(), reviewMinutes(store), store.settings.getString("reviewDay", ""))) evening(context, store, true); }
        catch (Exception quiet) { /* Tried again next evening, or with 지금 돌아보기. */ }
        finally { scheduleReview(context, store); }
    }

    /** When the morning cards come, in minutes after midnight. */
    static int minutes(AppStore store) { return store.settings.getInt("briefMinutes", Proactive.MORNING); }
    static void minutes(Context context, AppStore store, int value) { store.settings.edit().putInt("briefMinutes", value).apply(); if (on(store)) schedule(context, store); store.changed(); }
    static boolean busy() { return running; }

    /** The app came to the front: the job is set, and what is due (the note, today's cards) is made in the background. */
    static void catchUp(Context context, AppStore store) {
        if (!on(store) || running) return;
        long now = System.currentTimeMillis();
        boolean noteDue = now - noteAt(store) >= Proactive.PROFILE_EVERY;
        boolean cardsDue = Proactive.morningDue(now, ZoneId.systemDefault(), minutes(store), store.settings.getString("briefDay", ""));
        schedule(context, store); if (reviewOn(store)) scheduleReview(context, store);
        boolean reviewDue = reviewOn(store) && Proactive.morningDue(now, ZoneId.systemDefault(), reviewMinutes(store), store.settings.getString("reviewDay", ""));
        if (!noteDue && !cardsDue && !reviewDue) return;
        Context app = context.getApplicationContext();
        running = true;
        new Thread(() -> {
            try { if (noteDue) remake(app, store); } catch (Exception quiet) { /* Tried again next time. */ }
            try { if (cardsDue) morning(app, store, false); } catch (Exception quiet) { /* Tried again next time. */ }
            try { if (reviewDue) evening(app, store, true); } catch (Exception quiet) { /* Tried again next time. */ }
            finally { running = false; store.changed(); }
        }, "briefing").start();
    }
    /** Runs what is due now (the job): the note when old, and the cards with a notification. Blocking. */
    static void due(Context context, AppStore store) {
        if (!on(store)) return;
        running = true;
        try {
            if (System.currentTimeMillis() - noteAt(store) >= Proactive.PROFILE_EVERY) try { remake(context, store); } catch (Exception quiet) {}
            if (Proactive.morningDue(System.currentTimeMillis(), ZoneId.systemDefault(), minutes(store), store.settings.getString("briefDay", "")))
                try { morning(context, store, true); } catch (Exception quiet) {}
        } finally { running = false; store.changed(); schedule(context, store); }
    }

    /** Makes 나에 대한 이해 again now. Blocking; throws why it could not. */
    static String remake(Context context, AppStore store) throws Exception { return remake(context, store, false); }
    /** waiting: the user pressed 지금 다시 정리 (Groq first, Chores). */
    static String remake(Context context, AppStore store, boolean waiting) throws Exception {
        long now = System.currentTimeMillis(); ZoneId zone = ZoneId.systemDefault();
        String input = Proactive.profileInput(now, zone, note(store), store.settings.getBoolean("aboutAiEdited", false), store.persona(), memories(store), chat(chatRows(store, 80), now, zone), works(store, 12, false), records(store));
        // A date the material read as another year than the note alone would (3/14 of a 학회 발표 the chat dated next March) keeps that year.
        String made = Proactive.profile(Chores.run(store, Proactive.PROFILE, input, waiting), input, now, zone);
        if (made.isEmpty()) throw new IllegalStateException("노트를 만들지 못했어요.");
        store.settings.edit().putString("aboutAi", made).putLong("aboutAiAt", System.currentTimeMillis()).apply(); store.changed();
        return made;
    }
    /** Makes today's cards now (tell: with a notification). Blocking; throws why it could not. */
    static List<Card> morning(Context context, AppStore store, boolean tell) throws Exception {
        long now = System.currentTimeMillis(); ZoneId zone = ZoneId.systemDefault();
        String schedule = "";
        try { schedule = MainChatCalendar.context(context, store, "오늘 일정 알려줘", now); } catch (RuntimeException unreadable) { /* No calendar. */ }
        List<String> records = records(store), notices = new ArrayList<>();
        // 알림 비서, when on: what came in overnight (the last 12 hours), so a card can say what needs an answer.
        if (NoticeListener.on(context)) for (String line : dev.jun.gyeot.core.Notices.lines(dev.jun.gyeot.core.Notices.recent(NoticeListener.list(context), now, 12, 15), now)) notices.add("알림: " + line);
        records.addAll(notices);
        List<JSONObject> rows = chatRows(store, 60); String chat = chat(rows, now, zone);
        // 하루 기록: yesterday in short lines (places, orders, plans, apps), so a card can follow up on it.
        String yesterday = DayLogs.digest(context, java.time.Instant.ofEpochMilli(now).atZone(zone).toLocalDate().minusDays(1), Proactive.DAY_LIMIT);
        String input = Proactive.briefInput(now, zone, note(store), schedule, chat, works(store, 10, true), records, feedback(store), yesterday);
        // Made by the job (tell) nobody waits; from 지금 제안 받아 보기 the user does (Chores' order).
        List<Card> made = Proactive.cards(Chores.run(store, Proactive.BRIEF, input, !tell));
        if (made.isEmpty()) throw new IllegalStateException("오늘은 드릴 제안을 만들지 못했어요.");
        // What the user put away in the last 30 days, or like it, never comes back however the model words it.
        // Nothing about a day already over, however the model got there: the note can still hold a past trip, and a card can
        // leave its date out (준: "2주 지난 모임이야기를 자꾸 어떻게 할지 물어봐"), so the material dates it (Proactive.stale).
        // Nothing already done in the app (a finished work room, an answered request), however the model got there.
        JSONArray works = store.works(); List<String> done = finished(works, chat);
        List<Proactive.Said> said = material(store, works, rows, schedule, notices, yesterday, now, zone);
        List<Card> cards = new ArrayList<>(); JSONArray reacted = feedback(store); for (Card card : made) if (!Proactive.putAway(reacted, card, now, zone) && !Proactive.stale(card, now, zone, said) && !finishedWork(works, card) && !Proactive.done(card, done)) cards.add(card);
        JSONArray saved = new JSONArray(); for (Card card : cards) saved.put(card.json());
        store.settings.edit().putString("briefCards", saved.toString()).putString("briefDay", Proactive.day(now, zone)).apply(); store.changed();
        if (tell) tell(context, cards);
        return cards;
    }
    /** A card that continues a work room which has already finished. */
    private static boolean finishedWork(JSONArray all, Card card) {
        if (card.work().isEmpty()) return false;
        for (int i = 0; i < all.length(); i++) { JSONObject t = all.optJSONObject(i); if (t != null && card.work().equals(t.optString("id"))) return "[끝남]".equals(status(t)); }
        return false;
    }
    /** Today's cards still open (none from another day). */
    static List<Card> cards(AppStore store) {
        List<Card> out = new ArrayList<>();
        if (!on(store) || !Proactive.day(System.currentTimeMillis(), ZoneId.systemDefault()).equals(store.settings.getString("briefDay", ""))) return out;
        try {
            JSONArray saved = new JSONArray(store.settings.getString("briefCards", "[]"));
            JSONArray reacted = feedback(store); long now = System.currentTimeMillis();
            // A card put away (✕) stays away, also when a later list (or one being made while it was put away) brings it back.
            // Its own dates were read with the material when it was made (Proactive.stale): again, only its time today gone takes it off.
            JSONArray works = store.works(); List<String> done = finished(works, null);
            for (int i = 0; i < saved.length(); i++) { Card card = Card.of(saved.optJSONObject(i)); if (card != null && !card.title().isEmpty() && !Proactive.putAway(reacted, card, now, ZoneId.systemDefault()) && !Proactive.passed(card, now, ZoneId.systemDefault()) && !finishedWork(works, card) && !Proactive.done(card, done)) out.add(card); }
        } catch (Exception broken) { /* None. */ }
        return out;
    }
    /** The user took a card (used) or put it away: it leaves today's list, and the next mornings learn from it. */
    static void react(AppStore store, Card card, boolean used) {
        JSONArray left = new JSONArray();
        for (Card each : cards(store)) if (!each.title().equals(card.title())) left.put(each.json());
        store.settings.edit().putString("briefCards", left.toString()).putString("briefFeedback", Proactive.react(feedback(store), card, used, System.currentTimeMillis()).toString()).apply();
        store.changed();
    }

    // ── 나에 대한 질문 (음성 비서 화면 아래) ──────────────────────────
    private static volatile boolean asking;
    /** Today's questions still open (none from another day, none while 먼저 챙기기 is off). */
    static List<String> questions(AppStore store) {
        List<String> out = new ArrayList<>();
        if (!on(store) || !Proactive.day(System.currentTimeMillis(), ZoneId.systemDefault()).equals(store.settings.getString("aboutQuestionsDay", ""))) return out;
        try { JSONArray saved = new JSONArray(store.settings.getString("aboutQuestions", "[]")); for (int i = 0; i < saved.length(); i++) if (!saved.optString(i).isBlank()) out.add(saved.optString(i)); }
        catch (Exception broken) { /* None. */ }
        return out;
    }
    /** Whether today's questions are still to be made (once a day, while 먼저 챙기기 is on). */
    static boolean questionsDue(AppStore store) {
        return on(store) && !asking && !Proactive.day(System.currentTimeMillis(), ZoneId.systemDefault()).equals(store.settings.getString("aboutQuestionsDay", ""));
    }
    /** Makes today's questions (잡일: Groq first). Blocking; off the main thread. */
    static List<String> makeQuestions(AppStore store) throws Exception {
        if (asking) return questions(store);
        asking = true;
        try {
            List<String> asked = asked(store); long now = System.currentTimeMillis(); ZoneId zone = ZoneId.systemDefault();
            String answer = Chores.run(store, Proactive.QUESTIONS, Proactive.dated(Proactive.questionsInput(note(store), memories(store), asked), now, zone), false);
            List<String> made = Proactive.questions(answer, asked);
            // Nothing about a plan whose day is over (the note and memories date it), however the model got there.
            List<Proactive.Said> facts = facts(store);
            JSONArray kept = new JSONArray(); for (String q : made) if (!Proactive.stale(new Card(q, "", "", ""), now, zone, facts)) kept.put(q);
            JSONArray history = new JSONArray(); List<String> all = new ArrayList<>(asked); all.addAll(made);
            for (String q : all.subList(Math.max(0, all.size() - Proactive.ASKED_KEPT), all.size())) history.put(q);
            store.settings.edit().putString("aboutQuestions", kept.toString()).putString("aboutQuestionsDay", Proactive.day(System.currentTimeMillis(), ZoneId.systemDefault()))
                .putString("aboutAsked", history.toString()).apply();
            return made;
        } finally { asking = false; }
    }
    private static List<String> asked(AppStore store) {
        List<String> out = new ArrayList<>();
        try { JSONArray list = new JSONArray(store.settings.getString("aboutAsked", "[]")); for (int i = 0; i < list.length(); i++) out.add(list.optString(i)); } catch (Exception broken) { /* None. */ }
        return out;
    }
    /** The user answered (kept in memory, so every AI knows it) or put the question away: it leaves today's list. */
    static void answerQuestion(AppStore store, String question, String answer) throws Exception {
        if (answer != null && !answer.isBlank()) {
            long now = System.currentTimeMillis(); String note = Proactive.answered(question, answer);
            store.changeMemory(list -> dev.jun.gyeot.core.Memory.add(list, dev.jun.gyeot.core.Memory.ABOUT, note, null, now));
        }
        JSONArray left = new JSONArray(); for (String q : questions(store)) if (!q.equals(question)) left.put(q);
        store.settings.edit().putString("aboutQuestions", left.toString()).apply(); store.changed();
    }

    /** The job, at the chosen time next (today when still ahead and not made, else tomorrow); it waits for a network. */
    static void schedule(Context context, AppStore store) {
        JobScheduler jobs = context.getSystemService(JobScheduler.class); if (jobs == null) return;
        long now = System.currentTimeMillis();
        boolean made = Proactive.day(now, ZoneId.systemDefault()).equals(store.settings.getString("briefDay", ""));
        long at = Proactive.nextMorning(now, ZoneId.systemDefault(), minutes(store), made), wait = Math.max(0, at - now);
        // The same time already set: left alone, so opening the app does not push it back.
        long planned = store.settings.getLong("briefJobAt", 0);
        if (planned == at && jobs.getPendingJob(JOB) != null) return;
        JobInfo job = new JobInfo.Builder(JOB, new ComponentName(context, BriefingJob.class)).setMinimumLatency(wait).setOverrideDeadline(wait + 3 * 3_600_000L)
            .setRequiredNetworkType(JobInfo.NETWORK_TYPE_ANY).setPersisted(true).build();
        try { if (jobs.schedule(job) == JobScheduler.RESULT_SUCCESS) store.settings.edit().putLong("briefJobAt", at).apply(); } catch (RuntimeException refused) { /* Opening the app makes them. */ }
    }

    private static void tell(Context context, List<Card> cards) {
        NotificationManager notifications = context.getSystemService(NotificationManager.class); if (notifications == null) return;
        if (notifications.getNotificationChannel(CHANNEL) == null) notifications.createNotificationChannel(new NotificationChannel(CHANNEL, "오늘의 제안", NotificationManager.IMPORTANCE_DEFAULT));
        StringBuilder lines = new StringBuilder(); for (Card card : cards) lines.append("• ").append(card.title()).append('\n');
        Intent open = new Intent(context, MainActivity.class).putExtra(MainNavigation.TARGET, "chat").addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TOP | Intent.FLAG_ACTIVITY_SINGLE_TOP);
        PendingIntent tap = PendingIntent.getActivity(context, NOTIFICATION, open, PendingIntent.FLAG_IMMUTABLE | PendingIntent.FLAG_UPDATE_CURRENT);
        Notification notification = new Notification.Builder(context, CHANNEL).setSmallIcon(R.drawable.ic_notification)
            .setContentTitle("오늘의 제안 " + cards.size() + "개").setContentText(cards.get(0).title())
            .setStyle(new Notification.BigTextStyle().bigText(lines.toString().strip())).setContentIntent(tap).setAutoCancel(true).build();
        try { notifications.notify(NOTIFICATION, notification); } catch (SecurityException noPermission) { /* Notifications are off: the cards wait in 메인 대화. */ }
    }

    // ── the material ─────────────────────────────────────────────────────
    /** The main chat's messages since a moment, oldest first, each cut. */
    private static String chatSince(AppStore store, long since) {
        List<String> lines = new ArrayList<>();
        try {
            long before = 0;
            while (lines.size() < 200) {
                JSONArray rows = store.mainChat.page(before, 40); if (rows.length() == 0) break;
                List<String> page = new ArrayList<>(); boolean older = false;
                for (int i = 0; i < rows.length(); i++) {
                    JSONObject row = rows.optJSONObject(i); if (row == null) continue;
                    if (row.optLong("created") < since) { older = true; continue; }
                    String role = row.optString("role"), text = row.optString("text").strip().replaceAll("\\s+", " ");
                    if (text.isEmpty() || !("user".equals(role) || "assistant".equals(role))) continue;
                    page.add(("user".equals(role) ? "나: " : "답: ") + (text.length() > 300 ? text.substring(0, 300) + "…" : text));
                }
                lines.addAll(0, page);
                long first = rows.optJSONObject(0) == null ? 0 : rows.optJSONObject(0).optLong("id");
                if (older || first <= 1 || first == before) break; before = first;
            }
        } catch (RuntimeException closed) { /* The main chat is not open. */ }
        return String.join("\n", lines);
    }
    private static List<String> worksSince(AppStore store, long since) {
        List<String> out = new ArrayList<>();
        for (String line : works(store, 40, false)) out.add(line);
        // works() is newest first; keep those touched today.
        List<String> today = new ArrayList<>(); JSONArray all = store.works();
        java.util.Set<String> titles = new java.util.HashSet<>();
        for (int i = 0; i < all.length(); i++) { JSONObject t = all.optJSONObject(i); if (t != null && Math.max(t.optLong("updatedAt"), t.optLong("createdAt")) >= since) titles.add(t.optString("title")); }
        for (String line : out) for (String title : titles) if (line.startsWith(title)) { today.add(line); break; }
        return today;
    }
    private static List<String> recordsSince(AppStore store, long since) {
        List<String> out = new ArrayList<>(); JSONArray sessions = store.allSessions();
        for (int i = sessions.length() - 1; i >= 0; i--) {
            JSONObject session = sessions.optJSONObject(i); if (session == null || session.optLong("startedAt") < since) continue;
            String title = session.optString("title"), summary = session.optString("summary");
            out.add("음성: " + (title.isBlank() ? "대화" : title) + (summary.isBlank() ? "" : " — " + summary));
        }
        JSONArray recordings = store.recordings();
        for (int i = recordings.length() - 1; i >= 0; i--) {
            JSONObject recording = recordings.optJSONObject(i); if (recording == null || recording.optLong("createdAt") < since) continue;
            String summary = recording.optString("summary").strip().replaceAll("\\s+", " ");
            out.add("녹음: " + recording.optString("title") + (summary.isEmpty() ? "" : " — " + (summary.length() > 300 ? summary.substring(0, 300) + "…" : summary)));
        }
        return out;
    }
    private static JSONArray feedback(AppStore store) { try { return new JSONArray(store.settings.getString("briefFeedback", "[]")); } catch (Exception e) { return new JSONArray(); } }
    /** The memories as the material reads them: their 다음 주 토요일 … counted from when they were said (Memory.toldAt), not from their last update. */
    static List<String> memories(AppStore store) {
        List<String> out = new ArrayList<>(); JSONArray list = store.memories(); long now = System.currentTimeMillis();
        for (int i = list.length() - 1; i >= 0 && out.size() < 80; i--) {
            JSONObject note = list.optJSONObject(i);
            if (note != null && !dev.jun.gyeot.core.Memory.PHONE.equals(note.optString("kind"))) out.add(Proactive.remembered(note.optString("text"), dev.jun.gyeot.core.Memory.toldAt(note), now, ZoneId.systemDefault()));
        }
        return out;
    }
    /** The main chat's newest messages (the user's and the answers), oldest first. */
    private static List<JSONObject> chatRows(AppStore store, int most) {
        List<JSONObject> out = new ArrayList<>();
        try {
            long before = 0;
            while (out.size() < most) {
                JSONArray rows = store.mainChat.page(before, 40); if (rows.length() == 0) break;
                List<JSONObject> page = new ArrayList<>();
                for (int i = 0; i < rows.length(); i++) {
                    JSONObject row = rows.optJSONObject(i); if (row == null) continue;
                    String role = row.optString("role");
                    if (!row.optString("text").isBlank() && ("user".equals(role) || "assistant".equals(role))) page.add(row);
                }
                out.addAll(0, page);
                long first = rows.optJSONObject(0) == null ? 0 : rows.optJSONObject(0).optLong("id");
                if (first <= 1 || first == before) break; before = first;
            }
        } catch (RuntimeException closed) { /* The main chat is not open. */ }
        return out.size() > most ? new ArrayList<>(out.subList(out.size() - most, out.size())) : out;
    }
    /**
     * Those messages as the material reads them, each cut and led by when it was said ("[16일 전] 나: …"), so 내일, 다음 주
     * and 토요일 in an old message count from then: the model read a meeting planned two weeks before as still ahead.
     */
    static String chat(List<JSONObject> rows, long now, ZoneId zone) {
        List<String> lines = new ArrayList<>();
        for (JSONObject row : rows) {
            // 내일, 다음 주 토요일 … with the day they meant (Proactive.resolved).
            String text = Proactive.resolved(row.optString("text").strip().replaceAll("\\s+", " "), row.optLong("created"), now, zone), when = Proactive.ago(row.optLong("created"), now, zone);
            lines.add((when.isEmpty() ? "" : "[" + when + "] ") + ("user".equals(row.optString("role")) ? "나: " : "답: ") + (text.length() > 400 ? text.substring(0, 400) + "…" : text));
        }
        return String.join("\n", lines);
    }
    /** A material line's lead saying when it was said ("[16일 전] "). */
    private static final java.util.regex.Pattern WHEN = java.util.regex.Pattern.compile("^\\[[^\\]]{1,12}\\] ");
    /**
     * The material that tells a card about something over (Proactive.stale): the note and memories (facts kept, which date
     * plans), and the user's own doing with when: today's schedule, what came in overnight, yesterday's 하루 기록, the main chat,
     * what was asked in work rooms, voice records and recordings.
     */
    private static List<Proactive.Said> material(AppStore store, JSONArray works, List<JSONObject> rows, String schedule, List<String> notices, String yesterday, long now, ZoneId zone) {
        List<Proactive.Said> out = facts(store);
        if (schedule != null && !schedule.isBlank()) out.add(new Proactive.Said(schedule, now, true));
        for (String line : notices) out.add(new Proactive.Said(line, now, true));
        if (yesterday != null && !yesterday.isBlank()) out.add(new Proactive.Said(yesterday, Proactive.startOfDay(now, zone) - 1, true));
        for (JSONObject row : rows) out.add(new Proactive.Said(row.optString("text"), row.optLong("created"), "user".equals(row.optString("role"))));
        for (int i = 0; i < works.length(); i++) {
            JSONObject thread = works.optJSONObject(i); JSONArray messages = thread == null ? null : thread.optJSONArray("messages");
            for (int k = 0; messages != null && k < messages.length(); k++) {
                JSONObject m = messages.optJSONObject(k);
                if (m != null && dev.jun.gyeot.core.WorkBook.USER.equals(m.optString("role"))) out.add(new Proactive.Said(m.optString("text"), m.optLong("at", thread.optLong("updatedAt")), true));
            }
        }
        JSONArray sessions = store.allSessions();
        for (int i = 0; i < sessions.length(); i++) { JSONObject s = sessions.optJSONObject(i); if (s != null) out.add(new Proactive.Said(s.optString("title") + "\n" + s.optString("summary"), s.optLong("startedAt"), true)); }
        JSONArray recordings = store.recordings();
        for (int i = 0; i < recordings.length(); i++) { JSONObject r = recordings.optJSONObject(i); if (r != null) out.add(new Proactive.Said(r.optString("title") + "\n" + r.optString("summary"), r.optLong("createdAt"), true)); }
        return out;
    }
    /** The facts kept about the user (나에 대한 이해 and the memories), which can date a plan but never say it is still on. */
    static List<Proactive.Said> facts(AppStore store) {
        List<Proactive.Said> out = new ArrayList<>(); out.add(new Proactive.Said(note(store), 0, false));
        JSONArray list = store.memories();
        for (int i = 0; i < list.length(); i++) {
            JSONObject m = list.optJSONObject(i);
            if (m != null && !dev.jun.gyeot.core.Memory.PHONE.equals(m.optString("kind"))) out.add(new Proactive.Said(m.optString("text"), dev.jun.gyeot.core.Memory.toldAt(m), false));
        }
        return out;
    }
    /** The newest work rooms: title and the last request (with: their id first, for a card that continues one). */
    private static List<String> works(AppStore store, int most, boolean withId) {
        List<JSONObject> threads = new ArrayList<>(); JSONArray all = store.works();
        for (int i = 0; i < all.length(); i++) if (all.optJSONObject(i) != null) threads.add(all.optJSONObject(i));
        threads.sort((a, b) -> Long.compare(Math.max(b.optLong("updatedAt"), b.optLong("createdAt")), Math.max(a.optLong("updatedAt"), a.optLong("createdAt"))));
        List<String> out = new ArrayList<>();
        for (JSONObject thread : threads) {
            if (out.size() >= most) break;
            String last = ""; long lastAt = 0;
            JSONArray messages = thread.optJSONArray("messages");
            for (int k = messages == null ? -1 : messages.length() - 1; k >= 0; k--) {
                JSONObject message = messages.optJSONObject(k);
                if (message != null && "user".equals(message.optString("role")) && !message.optString("text").isBlank()) { last = message.optString("text").strip(); lastAt = message.optLong("at", thread.optLong("updatedAt")); break; }
            }
            last = Proactive.resolved(last, lastAt, System.currentTimeMillis(), ZoneId.systemDefault());
            if (last.length() > 160) last = last.substring(0, 160) + "…";
            // When it was last touched, so "untouched for many days" can be seen, and 다음 주 in its request counts from then.
            String when = Proactive.ago(Math.max(thread.optLong("updatedAt"), thread.optLong("createdAt")), System.currentTimeMillis(), ZoneId.systemDefault());
            out.add(status(thread) + " " + (withId ? thread.optString("id") + " · " : "") + thread.optString("title") + (when.isEmpty() ? "" : " [" + when + "]") + (last.isEmpty() ? "" : " · " + last));
        }
        return out;
    }
    /**
     * Where a work room stands, for the note and the cards (준: "이미 다 완료한 작업들을 자꾸 제안해"): [진행 중], [멈춤] (waiting to
     * be resumed), [실패] (its last word an error), [끝남] (its last word an answer), [대기] (nothing answered yet).
     */
    static String status(JSONObject thread) {
        String state = thread.optString("state");
        if (dev.jun.gyeot.core.WorkBook.RUNNING.equals(state)) return "[진행 중]";
        if (dev.jun.gyeot.core.WorkCheckpoint.PAUSED.equals(state)) return "[멈춤]";
        JSONArray messages = thread.optJSONArray("messages");
        for (int k = messages == null ? -1 : messages.length() - 1; k >= 0; k--) {
            JSONObject m = messages.optJSONObject(k); if (m == null) continue;
            String role = m.optString("role");
            if (dev.jun.gyeot.core.WorkBook.ERROR.equals(role)) return "[실패]";
            if (dev.jun.gyeot.core.WorkBook.ASSISTANT.equals(role)) return "[끝남]";
            if (dev.jun.gyeot.core.WorkBook.USER.equals(role)) return "[대기]";
        }
        return "[대기]";
    }
    /** What is done in the app: finished work rooms (title and what was asked) and main-chat requests that were answered. */
    static List<String> finished(JSONArray all, String chat) {
        List<String> out = new ArrayList<>();
        for (int i = 0; i < all.length(); i++) {
            JSONObject thread = all.optJSONObject(i); if (thread == null || !"[끝남]".equals(status(thread))) continue;
            StringBuilder asked = new StringBuilder(thread.optString("title"));
            JSONArray messages = thread.optJSONArray("messages");
            for (int k = 0; messages != null && k < messages.length(); k++) { JSONObject m = messages.optJSONObject(k); if (m != null && dev.jun.gyeot.core.WorkBook.USER.equals(m.optString("role"))) asked.append(" · ").append(m.optString("text").strip()); }
            out.add(asked.length() > 600 ? asked.substring(0, 600) : asked.toString());
        }
        if (chat != null) {
            String[] lines = chat.split("\n"); for (int i = 0; i < lines.length; i++) lines[i] = WHEN.matcher(lines[i]).replaceFirst("");
            for (int i = 0; i + 1 < lines.length; i++) if (lines[i].startsWith("나: ") && lines[i + 1].startsWith("답: ")) out.add(lines[i].substring(3));
        }
        return out;
    }
    /** The newest voice records (their titles and summaries) and recordings. */
    private static List<String> records(AppStore store) {
        List<String> out = new ArrayList<>(); JSONArray sessions = store.allSessions(); long now = System.currentTimeMillis(); ZoneId zone = ZoneId.systemDefault();
        for (int i = sessions.length() - 1; i >= 0 && out.size() < 8; i--) {
            JSONObject session = sessions.optJSONObject(i); if (session == null || session.optString("title").isBlank()) continue;
            String when = Proactive.ago(session.optLong("startedAt"), now, zone), summary = Proactive.resolved(session.optString("summary"), session.optLong("startedAt"), now, zone);
            out.add((when.isEmpty() ? "" : "[" + when + "] ") + "음성: " + session.optString("title") + (summary.isBlank() ? "" : " — " + summary));
        }
        JSONArray recordings = store.recordings();
        for (int i = recordings.length() - 1, n = 0; i >= 0 && n < 5; i--) {
            JSONObject recording = recordings.optJSONObject(i); if (recording == null) continue;
            String summary = Proactive.resolved(recording.optString("summary").strip().replaceAll("\\s+", " "), recording.optLong("createdAt"), now, zone), when = Proactive.ago(recording.optLong("createdAt"), now, zone);
            out.add((when.isEmpty() ? "" : "[" + when + "] ") + "녹음: " + recording.optString("title") + (summary.isEmpty() ? "" : " — " + (summary.length() > 200 ? summary.substring(0, 200) + "…" : summary))); n++;
        }
        return out;
    }
}
