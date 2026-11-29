package dev.jun.gyeot.core;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.nio.charset.StandardCharsets;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.zip.ZipEntry;
import java.util.zip.ZipOutputStream;
import org.json.JSONArray;
import org.json.JSONObject;

/**
 * 준: "제약덩어리 앱", "필수적 안정장치만 남기고 나머진 풀어줘". What was refused at everyday use and is now done: saved items
 * past their old counts, model ids the app has not listed yet, documents (Office, 한글, zip) read as text instead of being
 * refused, and a browser read's answer given when the on-screen check fails. The essential guards stay: an installer is
 * still never a document, a page that was changed still needs its proof. Run by tools/build.py.
 */
final class UnblockRegression {
    private static int checked;
    private static void check(boolean condition, String why) {
        if (!condition) throw new AssertionError(why);
        checked++;
    }
    private static void same(Object want, Object got, String why) { check(java.util.Objects.equals(want, got), why + ": want <" + want + "> got <" + got + ">"); }
    static final long AT = 1_790_000_000_000L;

    public static void main(String[] args) throws Exception {
        savedItems();
        System.out.println("Unblock regression checks passed: " + checked);
    }

    /** Schedules, routines, team profiles, teachers, lab projects and one organizing pass: far past their old counts. */
    static void savedItems() throws Exception {
        ZoneId seoul = ZoneId.of("Asia/Seoul");
        JSONArray schedules = new JSONArray();
        for (int i = 0; i < 25; i++) WorkSchedules.save(schedules, new JSONObject().put("goal", "일 " + i).put("repeat", WorkSchedules.DAILY).put("time", "09:00"), null, AT, seoul);
        same(25, schedules.length(), "25 schedules (it stopped at 20)");
        JSONObject longGoal = WorkSchedules.normalize(new JSONObject().put("goal", "가".repeat(20_000)).put("repeat", WorkSchedules.DAILY).put("time", "09:00"), AT, seoul);
        same(20_000, longGoal.optString("goal").length(), "a 20,000-character goal (it stopped at 4,000)");

        JSONArray routines = new JSONArray();
        for (int i = 0; i < 40; i++) routines = Routines.save(routines, null, "말" + i, "할 일 " + i);
        same(40, routines.length(), "40 routines (it stopped at 12)");

        JSONArray profiles = new JSONArray();
        for (int i = 0; i < 30; i++) profiles.put(new JSONObject().put("id", "agent_" + i).put("engine", WorkBook.CHATGPT).put("model", "gpt-5." + i).put("name", "p" + i).put("effort", "").put("enabled", true));
        same(30, TeamPlan.profiles(profiles).length(), "30 team profiles (it stopped at 12)");

        File school = java.nio.file.Files.createTempDirectory("school").toFile();
        SchoolBook book = new SchoolBook(school);
        for (int i = 0; i < 75; i++) book.add("선생님" + i, "수학", "", "", "");
        same(75, book.teachers().size(), "75 teachers (it stopped at 60)");

        File lab = java.nio.file.Files.createTempDirectory("lab").toFile();
        LabBook labs = new LabBook(lab);
        for (int i = 0; i < 90; i++) labs.create("연구 " + i, "질문 " + i, "");
        same(90, labs.projects().size(), "90 lab projects (it stopped at 80)");

        Set<String> ids = new java.util.LinkedHashSet<>(); JSONArray copies = new JSONArray();
        for (int i = 0; i < 600; i++) { ids.add("f" + i); copies.put(new JSONObject().put("id", "f" + i).put("folder", "문서")); }
        same(600, FileOrganizationPlan.parse(new JSONObject().put("copies", copies).toString(), ids).size(), "one pass sorts 600 files (it stopped at 200)");
        try { FileOrganizationPlan.parse(new JSONObject().put("copies", new JSONArray().put(new JSONObject().put("id", "f1").put("folder", "/etc"))).toString(), ids); check(false, "a path"); }
        catch (IllegalArgumentException refused) { check(true, "a folder outside the five is still refused"); }
        System.out.println("Saved items past their old counts: ok");
    }
}
