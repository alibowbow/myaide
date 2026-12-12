package dev.jun.gyeot;

import android.content.Context;
import dev.jun.gyeot.core.GitHubFunctions;
import dev.jun.gyeot.core.SchoolBook;
import dev.jun.gyeot.core.ToolSchemas;
import java.util.regex.Pattern;
import org.json.JSONArray;
import org.json.JSONObject;
import static dev.jun.gyeot.core.Jsons.*;

/**
 * 나의학교 for the main chat's model (준: "나의학교에 세상의 모든 궁금증을 물어보고 알려주는 친절한 선생님 세팅해줘" — the reply only
 * searched for a project; "나의학교에서 선생님 세팅을 요청에 따라 자동 세팅할 수 있게 해줘", "선택한 ai 모델로 세팅진행"): the model the
 * user chose for the chat reads the request and makes the teacher itself, every field filled to match it; the new teacher
 * answers with that same model (ScopedModels.tutor starts from the main chat's choice). Offered when the words are about
 * 나의학교 or a teacher.
 */
final class SchoolWorkTools extends WorkTools {
    static final String LIST = "school_teachers", MAKE = "school_teacher_make", EDIT = "school_teacher_edit";
    private static final Pattern WANTED = Pattern.compile("나의\\s*학교|선생님|과외|튜터|강사|가정교사|tutor|teacher", Pattern.CASE_INSENSITIVE);
    /** The words are about 나의학교 or a teacher. */
    static boolean wanted(String words) { return words != null && WANTED.matcher(words).find(); }

    private final Context context;
    SchoolWorkTools(Context context) { this.context = context.getApplicationContext(); }
    private SchoolBook book() { return SchoolActivity.book(context); }

    @Override JSONArray declarations() {
        JSONObject fields = obj(
            "name", obj("type", "string", "description", "The teacher's Korean name (family name + given name, 2–4 characters) fitting the subject and manner; never a real famous person's"),
            "subject", obj("type", "string", "description", "Subject or field, short (e.g. 중학 수학, 영어 회화, 세상의 모든 궁금증)"),
            "level", obj("type", "string", "description", "The learner's level, short (e.g. 중학교 2학년, 회화 초급, 누구나)"),
            "style", obj("type", "string", "description", "Personality, tone and way of teaching in 2–3 Korean sentences: how they explain, how they check understanding, how they talk"),
            "method", obj("type", "string", "enum", methods(), "description", "Teaching method: '' 기본 과외 (one concept at a time, checks and practice) or another preset"));
        return ToolSchemas.canonical(arr(
            obj("name", LIST, "description", "List the teachers in 나의학교: id, name, subject, level, style.",
                "parameters", obj("type", "object", "properties", obj())),
            obj("name", MAKE, "description", "Make a new teacher in 나의학교 at once from the user's request. Fill every field yourself to match the request (invent what it leaves out); do not ask the user to fill them.",
                "parameters", obj("type", "object", "required", arr("name", "subject", "style"), "properties", fields)),
            obj("name", EDIT, "description", "Change a teacher in 나의학교 by id; send only the fields that change.",
                "parameters", obj("type", "object", "required", arr("id"), "properties", merged(obj("id", obj("type", "string")), fields)))));
    }
    private static JSONArray methods() { JSONArray ids = new JSONArray(); for (SchoolBook.Method m : SchoolBook.METHODS) ids.put(m.id()); return ids; }
    private static JSONObject merged(JSONObject a, JSONObject b) { try { for (java.util.Iterator<String> k = b.keys(); k.hasNext(); ) { String key = k.next(); a.put(key, b.get(key)); } } catch (Exception ignored) {} return a; }

    @Override JSONObject run(String name, Object arguments) {
        try {
            JSONObject args = ToolSchemas.arguments(arguments);
            switch (name) {
                case LIST -> {
                    JSONArray list = new JSONArray();
                    for (SchoolBook.Teacher t : book().teachers()) list.put(obj("id", t.id(), "name", t.name(), "subject", t.subject(), "level", t.level(), "style", t.style()));
                    return obj("ok", true, "teachers", list);
                }
                case MAKE -> {
                    SchoolBook.Teacher made = book().add(args.optString("name"), args.optString("subject"), args.optString("style"), args.optString("level"), "app", args.optString("method"));
                    // Answers with the model chosen for this chat now (a teacher's own choice starts from the main chat's).
                    ScopedModels.tutor(((GyeotApp) context).store(), made.id());
                    SchoolActivity.changed();
                    return obj("ok", true, "made", true, "id", made.id(), "name", made.name(), "subject", made.subject(), "level", made.level(), "style", made.style(),
                        "next", "Tell the user " + made.name() + " 선생님 is ready in 나의학교 (the app's 나의학교 screen), in one or two sentences.");
                }
                case EDIT -> {
                    SchoolBook.Teacher was = book().teacher(args.optString("id"));
                    if (was == null) return GitHubFunctions.failure("그 선생님을 찾지 못했어요. school_teachers로 id를 확인해 주세요.");
                    SchoolBook.Teacher now = was.with(args.optString("name", was.name()), args.optString("subject", was.subject()), args.optString("style", was.style()),
                        args.optString("level", was.level()), args.has("method") ? args.optString("method") : was.method());
                    book().save(now); SchoolActivity.changed();
                    return obj("ok", true, "changed", true, "id", now.id(), "name", now.name(), "subject", now.subject(), "level", now.level(), "style", now.style());
                }
                default -> { return GitHubFunctions.failure("허용하지 않은 도구예요."); }
            }
        } catch (Exception e) { return GitHubFunctions.failure(e.getMessage() == null ? "나의학교에 저장하지 못했어요." : e.getMessage()); }
    }
}
