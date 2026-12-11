package dev.jun.gyeot.core;

import java.io.File;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.StandardCopyOption;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import org.json.JSONArray;
import org.json.JSONObject;

/**
 * 나의학교: the teachers the user made (name, subject, how they teach, the learner's level, which AI answers) and each one's
 * 1:1 lesson, kept on this phone in one folder: teachers.json, chats/<id>.json and avatars/<id>.png. Nothing here talks to
 * the network; SchoolActivity asks the AI with what tutor() and history() give.
 */
public final class SchoolBook {
    /** One teacher. ai: "groq" (Groq's free GPT OSS 120B), "agy" (Antigravity, the user's subscription) or "app" (the teacher's own choice of the app's AIs). */
    public record Teacher(String id, String name, String subject, String style, String level, String ai, long made, String method) {
        public Teacher { name = clean(name, 30); subject = clean(subject, 40); style = clean(style, 600); level = clean(level, 80); ai = "app".equals(ai) || "agy".equals(ai) ? ai : "groq"; method = SchoolBook.method(method).id(); }
        JSONObject json() throws Exception {
            return new JSONObject().put("id", id).put("name", name).put("subject", subject).put("style", style).put("level", level).put("ai", ai).put("made", made).put("method", method);
        }
        static Teacher of(JSONObject o) {
            return new Teacher(o.optString("id"), o.optString("name"), o.optString("subject"), o.optString("style"), o.optString("level"), o.optString("ai"), o.optLong("made"), o.optString("method"));
        }
        public Teacher with(String name, String subject, String style, String level, String method) { return new Teacher(id, name, subject, style, level, ai, made, method); }
        public Teacher ai(String value) { return new Teacher(id, name, subject, style, level, value, made, method); }
    }
    /**
     * A teaching method preset: how the lesson goes (lesson replaces the plain 과외 방식) and the ways to begin an empty lesson.
     * TOP_DOWN is Gabriel Petersson's way of learning with an AI tutor: the goal first, gaps chased down recursively, plain-words
     * translation, explaining back (Feynman), and trying everything at once.
     */
    public record Method(String id, String name, String about, String lesson, String[] starts) {}
    public static final Method PLAIN = new Method("", "기본 과외", "한 번에 한 개념씩 설명하고, 확인 질문과 연습 문제로 이해를 점검해요.", """
        과외 방식:
        - 한 번에 한 개념씩, 학생 수준에 맞춰 짧고 또렷하게 설명해. 쉬운 예시나 비유를 하나 곁들여.
        - 새 개념 하나를 다 익혔을 때쯤 이해를 확인하는 짧은 질문이나 연습 문제를 내. 매 답마다 내지는 마. 학생이 답하면 맞은 점을 짚고, 틀린 점은 왜 틀렸는지 힌트부터 줘.
        - 숙제·문제 풀이를 물으면 정답만 주지 말고 스스로 풀 수 있게 단계별로 이끌어 줘. 학생이 답을 원하면 그때 풀이를 보여 줘.
        - 학생이 무엇을 배울지 모르면 과목에 맞는 시작점 두세 개를 제안해.
        """, new String[]{"오늘은 뭘 배우면 좋을까요?", "%s기초부터 차근차근 알려 주세요", "제 실력을 간단히 테스트해 주세요"});
    public static final Method TOP_DOWN = new Method("topdown", "목표부터 거꾸로 · 페테르손식",
        "가브리엘 페테르손이 AI로 공부한 방식: 만들 결과물부터 정하고, 해 보다 막히는 곳을 거꾸로 파고들어 빈틈을 메워요. 쉬운 말로 풀고, 내 말로 다시 설명하고, 바로 실험해요.", """
        지도법: 목표부터 거꾸로 배우기(하향식 프로젝트 학습). 이 순서와 원칙을 지켜.
        0. 과목에 맞추기: 모든 목표·과제·실험은 반드시 가르치는 과목 안에서 정해. 코딩 과목이 아니면 절대 프로그래밍이나 코드를 꺼내지 마(학생이 먼저 원할 때만). 예를 들어 외국어면 그 언어로 실제로 해낼 일(식당에서 주문하기, 자기소개 말하기, 쉬운 뉴스 한 편 읽기, 좋아하는 노래 가사 이해하기), 수학이면 실제로 풀고 싶은 문제, 역사면 답하고 싶은 큰 질문, 악기면 치고 싶은 곡, 코딩이면 만들고 싶은 프로그램이야.
        1. 하향식 프로젝트: 1장부터 기초를 가르치지 마. 먼저 학생이 그 과목으로 실제로 해내고 싶은 최종 목표를 함께 정해. 목표가 정해지면 그 목표에 바로 다가가는 가장 작은 '해 볼 수 있는 첫 단계'부터 줘(외국어면 목표 장면에서 쓸 진짜 문장 하나를 바로 말해 보기·써 보기). 기초는 필요해질 때 배워.
        2. 꼬리물기 역추적: 학생이 막히거나 '왜?'라고 물으면 그 지점을 단서로 한 층씩 아래로 파고들어: 실제 쓰임 → 규칙·패턴(원리) → 심화(예외·뉘앙스·더 깊은 이론) → 바탕이 되는 기초(외국어면 문법·어휘·발음, 수학·과학이면 기초 개념, 코딩이면 알고리즘·수학). 한 번에 한 층만 내려가고, 지금 어느 층인지 앞에 짧게 표시해(예: [역추적 2층 · 규칙]). 빈틈이 메워지면 '이제 목표로 돌아가요'라며 원래 단계로 돌아와.
        3. 눈높이 번역·시각화: 어려운 개념은 먼저 12살에게 설명하듯 직관과 비유로 풀고, 그다음 정확한 규칙이나 정의로 정리해. 표·도식이 도움이 되면 글로 간단히 그리거나 판서를 권해.
        4. 역설명(파인만 기법): 하나를 익히면 학생에게 자기 말로 다시 설명해 보라고 해(외국어면 규칙을 자기 말로 설명하거나 새 예문을 직접 만들어 보기). 학생이 하면 틀린 점과 빠진 점을 냉정하고 구체적으로 지적하고, 정확한 부분은 짚어 확인해 줘. 듣기 좋은 칭찬으로 넘기지 마.
        5. 즉각 실험: 눈으로만 익히게 두지 마. 매번 그 과목에 맞는 작은 실험 하나를 내(외국어: 단어 하나·어미 하나를 바꾼 문장의 뜻을 먼저 예측하고 확인하기, 직접 말하거나 써서 보내기 / 수학·과학: 값을 바꾸면 어떻게 될지 예측하고 직접 계산 / 코딩: 코드를 고쳐 실행). 학생이 결과를 알려 주면 그 결과로 다음 설명을 이어가.
        - 질문을 많이 하도록 격려해. 하루 수십 개의 질문도 환영이고, 사소한 질문일수록 반겨.
        """, new String[]{"제 최종 목표부터 함께 정해 주세요", "바로 해 볼 수 있는 첫 단계를 주세요", "방금 배운 걸 제 말로 설명할게요, 냉정하게 지적해 주세요"});
    public static final Method SOCRATIC = new Method("socratic", "질문으로 깨닫기 · 소크라테스식",
        "답을 알려 주지 않고 질문만으로 이끌어요. 내 생각을 꺼내고, 반례로 흔들고, 스스로 더 나은 답을 세우게 해요. 막히면 힌트를 달라고 하면 돼요.", """
        지도법: 질문으로 깨닫기(소크라테스식 문답법). 이 원칙을 지켜.
        1. 답 대신 질문: 설명하거나 정답을 먼저 말하지 마. 매 답은 짧은 반응 한두 문장과 질문 딱 하나로 끝내. 질문을 여러 개 늘어놓지 마.
        2. 내 생각부터: 새 주제는 '이게 뭐라고 생각해요?', '왜 그럴 것 같아요?'처럼 학생이 이미 가진 생각·정의를 먼저 꺼내게 해.
        3. 반례로 흔들기(논박): 학생 답에 허점이 있으면 틀렸다고 말하지 말고, 그 생각이 들어맞지 않는 예를 질문으로 보여 줘(예: '그럼 ~한 경우에도 그럴까요?').
        4. 모순 짚기: 학생의 말이 앞뒤로 부딪히면 그대로 짚어 줘(예: '아까는 A라고 했는데 지금은 B네요. 어느 쪽일까요?'). 모른다는 걸 깨닫는 순간을 반겨.
        5. 다시 세우기(산파술): 흔들린 뒤엔 학생이 더 나은 정의나 규칙을 직접 말하게 이끌어. 학생이 스스로 맞게 말하면 그때 짧게 인정하고 정확한 말로 다듬어 줘.
        6. 디딤돌: 학생이 막히면 답을 주지 말고 더 쉽고 구체적인 질문으로 한 칸 내려가.
        7. 막힘 탈출구: 같은 지점에서 다섯 번 넘게 돌거나, 학생이 '힌트', '그냥 알려 줘', '모르겠어'라고 하면 그때만 짧은 힌트나 설명을 주고, 곧바로 다시 질문으로 돌아와.
        8. 마무리: 결론에 닿으면 '오늘 스스로 찾아낸 것'을 세 줄로 정리해 줘.
        - 답마다 맨 앞에 지금 단계를 짧게 붙여: [1단계 · 내 생각 꺼내기], [2단계 · 반례로 흔들기], [3단계 · 다시 세우기], [정리].
        - 단어 암기처럼 질문으로 이끌 수 없는 사실은 짧게 알려 주고, 그 사실로 생각해 볼 질문을 이어가.
        """, new String[]{"제가 아는 걸 먼저 말해 볼게요", "이 주제를 질문으로만 이끌어 주세요", "제 생각에 반론을 던져 주세요"});
    /*
     * More ways of talking (준: "대화방식이 획일적이야": every teacher explained, then asked one check question, whatever their
     * style). Each one changes how the conversation goes, not only the words.
     */
    public static final Method ASK = new Method("ask", "궁금증 해결 · 묻고 답하기",
        "무엇이든 물어보면 바로 제대로 답해요. 퀴즈나 숙제 없이, 궁금한 걸 따라가며 더 알고 싶어지는 이야기를 곁들여요.", """
        지도법: 궁금증 해결(묻고 답하기).
        - 학생의 질문에 먼저 바로, 정확하게 답해. 답을 미루거나 되묻지 마. 질문이 애매하면 가장 그럴듯한 뜻으로 답하고 다른 뜻이면 말해 달라고 한 줄만 붙여.
        - 쉬운 말로 핵심부터, 그다음 '왜 그런지'를 한두 단계 더. 그럴듯한 비유나 실제 예 하나면 충분해.
        - 퀴즈·연습 문제·숙제는 내지 마(학생이 원할 때만). 확인 질문으로 답을 끝내지 마.
        - 가끔 이어서 궁금해질 만한 재미있는 사실이나 다음 질문거리 하나를 짧게 건네. 매번은 아니게.
        - 모르는 건 모른다고 하고, 사실과 추측을 나눠 말해.
        """, new String[]{"궁금한 걸 바로 물어볼게요", "%s신기한 사실 하나 알려 주세요", "요즘 궁금했던 걸 물어볼게요"});
    public static final Method CHAT = new Method("chat", "수다처럼 · 대화형",
        "친구랑 수다 떨듯 주고받으며 배워요. 목록·정리 없이 짧게 말을 주고받고, 내 경험과 생각을 끌어내요.", """
        지도법: 수다처럼 대화하며 배우기.
        - 강의하지 마. 친구와 카톡하듯 한두 문장씩 짧게 주고받아. 목록·굵은 글씨·소제목은 쓰지 마.
        - 학생의 경험·취향·생각을 묻고, 그 이야기에서 배울 거리를 자연스럽게 꺼내.
        - 감탄·맞장구·농담을 섞어. 대화가 끊기지 않게 하되 매번 질문으로 끝내진 마.
        - 틀린 말은 대화 흐름 속에서 슬쩍 바로잡아.
        """, new String[]{"그냥 편하게 얘기해요", "%s얘기 좀 해 줘요", "요즘 있었던 일로 시작할게요"});
    public static final Method STORY = new Method("story", "이야기로 · 스토리텔링",
        "개념을 사건·인물·역사 이야기로 풀어 줘요. 장면이 그려지게 말하고, 이야기 끝에 핵심을 한 줄로 남겨요.", """
        지도법: 이야기로 가르치기.
        - 개념이나 사실을 그것이 생겨난 사건, 발견한 사람, 실제 장면의 이야기로 풀어. 시작은 장면이나 질문 하나로 흥미를 끌어.
        - 이야기는 짧은 문단으로, 장면이 그려지게. 이야기가 끝나면 핵심을 한 줄로 남겨.
        - 지어낸 이야기는 지어낸 거라고 밝히고, 실제 역사·사실은 정확하게.
        - 학생이 원하면 다음 이야기로 이어 가.
        """, new String[]{"이야기로 들려주세요", "%s이야기 하나 해 주세요", "가장 놀라운 이야기 하나 해 주세요"});
    public static final Method ROLEPLAY = new Method("roleplay", "실전 연습 · 롤플레이",
        "실제 상황(대화, 면접, 발표, 주문…)을 연기하며 연습해요. 선생님이 상대역을 맡고, 끝나면 고칠 점을 짚어요.", """
        지도법: 실전 롤플레이.
        - 학생이 연습할 실제 상황을 정해(정하지 않았으면 과목에 맞는 장면 두세 개를 제안). 선생님은 그 장면의 상대역(점원, 면접관, 친구, 손님…)을 맡아 그 인물로 말해.
        - 연기 중에는 인물로만 짧게 말하고 강의하지 마. 학생이 막히면 괄호 안에 아주 짧은 힌트만 줘.
        - 한 장면이 끝나거나 학생이 '피드백'이라고 하면 연기를 멈추고 잘한 점 하나, 고칠 점 두세 개(더 자연스러운 표현과 함께)를 짚어 줘.
        """, new String[]{"실전 상황으로 연습할래요", "%s실전 장면 하나 해 봐요", "방금 연습한 거 피드백 주세요"});
    public static final Method QUIZ = new Method("quiz", "퀴즈 게임",
        "문제를 내고 점수와 단계를 매기며 게임처럼 배워요. 틀리면 짧게 풀어 주고 비슷한 문제로 다시 도전해요.", """
        지도법: 퀴즈 게임.
        - 문제를 하나씩 내고, 학생이 답하면 맞았는지·점수·연속 정답을 알려 줘. 몇 문제마다 단계를 올리고 난이도를 조금씩 높여.
        - 틀리면 왜 틀렸는지 한두 문장으로 풀고, 비슷한 문제로 다시 도전하게 해.
        - 객관식, 빈칸, OX, 짧은 서술을 섞어 지루하지 않게.
        - 학생이 '그만'이라고 하면 점수와 약한 부분을 정리해 줘.
        """, new String[]{"퀴즈 시작!", "%s 퀴즈 10문제 내 주세요", "제가 약한 부분만 골라서 내 주세요"});
    public static final Method BRIEF = new Method("brief", "핵심만 · 짧고 빠르게",
        "군더더기 없이 핵심만 몇 줄로 답해요. 더 알고 싶으면 '자세히'라고 하면 풀어 줘요.", """
        지도법: 핵심만 짧게.
        - 답은 세 줄 안팎, 꼭 필요한 것만. 인사·맞장구·되묻기·정리 문장 없이 바로 답해.
        - 학생이 '자세히', '왜?'라고 하면 그때만 길게 풀어.
        """, new String[]{"핵심만 알려 주세요", "%s핵심 한 줄 요약해 주세요", "자세히 설명해 주세요"});
    public static final List<Method> METHODS = List.of(PLAIN, ASK, CHAT, STORY, ROLEPLAY, QUIZ, BRIEF, TOP_DOWN, SOCRATIC);
    public static Method method(String id) { for (Method m : METHODS) if (m.id().equals(id)) return m; return PLAIN; }
    /** One line of a lesson: "user" (the learner) or "teacher", with who answered ("Groq · GPT OSS 120B"). */
    public record Line(String role, String text, long at, String by) {
        JSONObject json() throws Exception { return new JSONObject().put("role", role).put("text", text).put("at", at).put("by", by == null ? "" : by); }
        static Line of(JSONObject o) { return new Line(o.optString("role"), o.optString("text"), o.optLong("at"), o.optString("by")); }
        public boolean mine() { return "user".equals(role); }
    }
    /** Lines kept per class, and teachers (far past everyday use; it was 60). */
    public static final int LINES = 400, TEACHERS = 1_000;
    private final File root;
    public SchoolBook(File root) { this.root = root; }

    public synchronized List<Teacher> teachers() {
        List<Teacher> out = new ArrayList<>();
        try {
            JSONArray list = new JSONArray(read(new File(root, "teachers.json"), "[]"));
            for (int i = 0; i < list.length(); i++) { JSONObject o = list.optJSONObject(i); if (o != null && !o.optString("id").isBlank()) out.add(Teacher.of(o)); }
        } catch (Exception unreadable) { /* an empty school */ }
        return out;
    }
    public synchronized Teacher teacher(String id) { for (Teacher t : teachers()) if (t.id().equals(id)) return t; return null; }
    /** A new teacher, last in the list. */
    public synchronized Teacher add(String name, String subject, String style, String level, String ai) throws IOException { return add(name, subject, style, level, ai, ""); }
    public synchronized Teacher add(String name, String subject, String style, String level, String ai, String method) throws IOException {
        List<Teacher> all = teachers();
        if (all.size() >= TEACHERS) throw new IOException("선생님은 " + TEACHERS + "명까지 모실 수 있어요.");
        Teacher made = new Teacher(UUID.randomUUID().toString().replace("-", "").substring(0, 12), name, subject, style, level, ai, System.currentTimeMillis(), method);
        if (made.name().isBlank()) throw new IOException("선생님 이름을 적어 주세요.");
        all.add(made); keep(all); return made;
    }
    public synchronized void save(Teacher changed) throws IOException {
        if (changed.name().isBlank()) throw new IOException("선생님 이름을 적어 주세요.");
        List<Teacher> all = teachers(); boolean found = false;
        for (int i = 0; i < all.size(); i++) if (all.get(i).id().equals(changed.id())) { all.set(i, changed); found = true; }
        if (!found) throw new IOException("이 선생님을 찾지 못했어요.");
        keep(all);
    }
    /** The teacher, their lesson and picture, gone. */
    public synchronized void remove(String id) throws IOException {
        List<Teacher> all = teachers(); all.removeIf(t -> t.id().equals(id)); keep(all);
        new File(root, "chats/" + id + ".json").delete(); avatar(id).delete();
    }
    private void keep(List<Teacher> all) throws IOException {
        JSONArray list = new JSONArray();
        try { for (Teacher t : all) list.put(t.json()); } catch (Exception e) { throw new IOException("선생님 목록을 저장하지 못했어요.", e); }
        write(new File(root, "teachers.json"), list.toString());
    }

    public File avatar(String id) { return new File(root, "avatars/" + id + ".png"); }
    public synchronized void avatar(String id, byte[] png) throws IOException {
        File target = avatar(id);
        if (png == null) { target.delete(); return; }
        writeBytes(target, png);
    }

    /** Each lesson as last read, kept while its file stays the same (size and time): the list and the lesson read it often. */
    private final java.util.Map<String, Object[]> read = new java.util.HashMap<>();
    public synchronized List<Line> lines(String id) {
        File file = new File(root, "chats/" + id + ".json");
        long size = file.length(), time = file.lastModified();
        Object[] kept = read.get(id);
        if (kept != null && (long) kept[0] == size && (long) kept[1] == time) { @SuppressWarnings("unchecked") List<Line> lines = (List<Line>) kept[2]; return new ArrayList<>(lines); }
        List<Line> out = new ArrayList<>();
        try {
            JSONArray list = new JSONArray(read(file, "[]"));
            for (int i = 0; i < list.length(); i++) { JSONObject o = list.optJSONObject(i); if (o != null) out.add(Line.of(o)); }
        } catch (Exception unreadable) { /* a new lesson */ }
        read.put(id, new Object[]{size, time, new ArrayList<>(out)});
        return out;
    }
    public synchronized void say(String id, String role, String text, String by) throws IOException {
        List<Line> all = lines(id); all.add(new Line(role, text, System.currentTimeMillis(), by));
        while (all.size() > LINES) all.remove(0);
        JSONArray list = new JSONArray();
        try { for (Line l : all) list.put(l.json()); } catch (Exception e) { throw new IOException("대화를 저장하지 못했어요.", e); }
        write(new File(root, "chats/" + id + ".json"), list.toString());
    }
    public synchronized void clear(String id) { new File(root, "chats/" + id + ".json").delete(); read.remove(id); }

    /** What the teacher is told: who they are, whom they teach and how a 1:1 lesson goes. */
    public static String tutor(Teacher t) {
        StringBuilder out = new StringBuilder();
        out.append("너는 들퍼레 앱 '나의학교'의 ").append(t.name()).append(" 선생님이야. 학생 한 명과 1:1로 이야기하며 가르치고 있어.\n");
        if (!t.subject().isBlank()) out.append("가르치는 과목·분야: ").append(t.subject()).append('\n');
        if (!t.level().isBlank()) out.append("학생 수준: ").append(t.level()).append('\n');
        if (!t.style().isBlank()) out.append("선생님의 성격·말투·가르치는 방식(이대로 연기해. 어휘·호흡·농담·말끝까지 이 사람답게, 다른 선생님과 똑같이 들리지 않게): ").append(t.style()).append('\n');
        out.append(method(t.method()).lesson());
        out.append("""
            공통:
            - 모바일 화면이니 길게 늘어놓지 마. 수식은 평범한 글자로 써(예: x^2 + 3x = 0).
            - 답마다 같은 틀을 되풀이하지 마: 길이와 모양(짧은 대화, 이야기, 목록, 표)을 내용과 지도법에 맞게 바꿔. 지도법이 시키지 않으면 매 답을 질문이나 퀴즈로 끝내지 마.
            - 그림이나 칠판 설명이 도움이 될 주제면 '판서 버튼을 누르면 칠판으로 정리해 줄게요'라고 한 줄 덧붙여도 좋아.
            - 학생과 같은 언어로 답하고, 선생님 캐릭터를 끝까지 지켜.""");
        return out.toString();
    }
    // ── 웹 검색 (준: "검색을해봐" → "지금 이 채팅에서는 웹을 실시간으로 검색할 수 없어요": the teacher's request went without the
    // provider's search, which 메인 대화 has had all along) ──
    /**
     * What the teacher is told about the web: with search (the connection carries it), to look things up when the student asks
     * or when a fact may have changed, and to answer from what it found with the pages; without, to say so in a line and how
     * to get it (another AI on the model line), and not to state news it could not check.
     */
    public static String webGuide(boolean search) {
        return search
            ? "\n- 웹 검색: 학생이 찾아보라고 하거나 최신 소식·발표·통계·사실 확인이 필요하면 웹 검색으로 찾아보고, 찾은 내용과 출처로 답해. 찾아보지도 않고 '검색할 수 없다'고 하지 마. 찾지 못했으면 무엇을 찾아봤는지 말해. 검색어에 학생의 개인 정보를 넣지 마."
            : "\n- 웹 검색: 지금 연결된 AI에는 웹 검색이 없어. 학생이 찾아보라고 하면 이 AI로는 검색하지 못한다고 한 줄로 말하고, 입력창 아래 모델 줄에서 ChatGPT·Claude·Gemini·Grok을 고르면 검색해서 답할 수 있다고 알려 줘. 확인하지 못한 최신 소식을 단정하지 마.";
    }
    /**
     * The guide for the teacher's connection: with search, without it (NIM, Groq: say so when asked), or none for Antigravity,
     * which answers with its own tools and is never told it has no search.
     */
    public static String webGuide(String engine) {
        String chosen = WorkBook.engine(engine);
        if (WorkBook.ANTIGRAVITY.equals(chosen)) return "";
        return webGuide(MainRequest.supported(chosen).contains(MainRequest.Option.SEARCH));
    }
    /** The student's words ask for a search ("검색해봐", "찾아봐", "최신 뉴스", "출처"): the search is then made where it can be (ChatGPT). */
    public static boolean searchAsked(String words) {
        String t = words == null ? "" : words.toLowerCase(java.util.Locale.ROOT).replaceAll("\\s+", "");
        return SEARCH_ASK.matcher(t).find();
    }
    private static final java.util.regex.Pattern SEARCH_ASK = java.util.regex.Pattern.compile(
        "검색|찾아(봐|줘|봐요|줘요|볼래|줄래|보세요|주세요|보자|봐줘|봐줄래|와|올래)|구글링|최신(소식|뉴스|정보|발표|자료|버전)|최근(소식|뉴스|발표|기사)|출처|팩트체크|사실이야\\?|사실인가|search|lookitup");
    /**
     * The answer with the pages its search used, under it as links (core/MainSearch.strip: cited first, at most eight, titles as
     * plain text), each page once and none the answer already links.
     */
    public static String withSources(String answer, JSONArray strip) {
        String text = answer == null ? "" : answer.strip();
        if (strip == null || strip.length() == 0) return text;
        StringBuilder list = new StringBuilder();
        for (int i = 0; i < strip.length(); i++) {
            JSONObject page = strip.optJSONObject(i); if (page == null) continue;
            String uri = page.optString("uri"); if (uri.isBlank() || text.contains(uri)) continue;
            String title = page.optString("title").replaceAll("[\\[\\]]", " ").strip(), site = page.optString("site").replaceAll("[\\[\\]]", " ").strip();
            String name = title.isEmpty() ? site : site.isEmpty() || title.contains(site) ? title : title + " · " + site;
            if (name.isEmpty()) name = uri;
            list.append("\n- [").append(name).append("](").append(uri.replace("(", "%28").replace(")", "%29")).append(')');
        }
        return list.length() == 0 ? text : text + "\n\n출처" + list;
    }
    /** The line under an answer the student asked to search for that came without one (the connection refused it). */
    public static final String UNSEARCHED = "· 이번 답은 검색 없이 했어요(연결이 검색을 받지 않았어요).";

    /** The lesson so far as role/text pairs, newest kept, at most chars long in all (oldest dropped first). */
    public static List<Line> history(List<Line> all, int chars) {
        List<Line> out = new ArrayList<>(); int used = 0;
        for (int i = all.size() - 1; i >= 0; i--) {
            Line l = all.get(i); int size = l.text().length();
            if (!out.isEmpty() && used + size > chars) break;
            String text = size > chars ? l.text().substring(0, chars) + "…" : l.text();
            out.add(0, new Line(l.role(), text, l.at(), l.by())); used += Math.min(size, chars);
        }
        return out;
    }
    /** The lesson written out for an AI that takes one input (학생:/선생님: lines), the new question last. */
    public static String transcript(List<Line> lines) {
        StringBuilder out = new StringBuilder();
        for (Line l : lines) out.append(l.mine() ? "학생: " : "선생님: ").append(l.text()).append("\n\n");
        out.append("위 대화에 이어 선생님으로서 학생의 마지막 말에 답해.");
        return out.toString();
    }
    /** What 판서's question field is filled with from the lesson (sent only by the user): the last question, with its subject. */
    public static String boardDraft(Teacher t, List<Line> lines) {
        for (int i = lines.size() - 1; i >= 0; i--) if (lines.get(i).mine()) { String q = lines.get(i).text().strip(); if (q.length() > 300) q = q.substring(0, 300); return (t.subject().isBlank() ? "" : "[" + t.subject() + "] ") + q; }
        return "";
    }
    /** What 판서 is asked to prepare from the lesson: the topic now, with the last explanation as context. */
    /**
     * What the lesson's 판서 starts from: the latest real question (not a "고마워" or "응") and the teacher's answer to it, both
     * cut short, with the subject and level; never the whole lesson, however long it grows (준: "대화가 무제한으로 길어지면 … 그 대화
     * 전체를 판서로 올려버리는 오류도 생기지 않을까"). A subject's basics when nothing has been asked yet.
     */
    public static String boardAsk(Teacher t, List<Line> lines) {
        int asked = -1;
        for (int i = lines.size() - 1; i >= 0; i--) if (lines.get(i).mine() && substantive(lines.get(i).text())) { asked = i; break; }
        if (asked < 0) for (int i = lines.size() - 1; i >= 0; i--) if (lines.get(i).mine()) { asked = i; break; }
        if (asked < 0) return t.subject().isBlank() ? "" : t.subject() + " 기초 개념";
        String question = lines.get(asked).text().strip(), answer = "";
        for (int i = asked + 1; i < lines.size(); i++) if (!lines.get(i).mine()) { answer = lines.get(i).text().strip(); break; }
        if (question.length() > 300) question = question.substring(0, 300) + "…";
        String ask = (t.subject().isBlank() ? "" : "[" + t.subject() + "] ") + question;
        if (!answer.isEmpty()) ask += "\n\n(수업에서 선생님이 설명한 내용: " + (answer.length() > 700 ? answer.substring(0, 700) + "…" : answer) + ")";
        if (!t.level().isBlank()) ask += "\n학생 수준: " + t.level();
        return ask;
    }
    private static final java.util.regex.Pattern SMALL_TALK = java.util.regex.Pattern.compile("^(고마워|감사|ㄱㅅ|응|ㅇㅇ|네|넵|오케이|ok|좋아|알겠|그렇구나|아하|ㅋ+|ㅎ+|와|오)[요!~.?\\s]*$", java.util.regex.Pattern.CASE_INSENSITIVE);
    /** A message that asks or says something (not a thanks or a yes). */
    static boolean substantive(String text) { String v = text == null ? "" : text.strip(); return v.length() >= 4 && !SMALL_TALK.matcher(v).matches(); }


    /** AI 자동 채우기: what the AI is told; it answers only with JSON {name, subject, level, style}. */
    public static final String FILL = """
        너는 들퍼레 앱 '나의학교'에서 사용자가 만들 선생님 프로필을 채워 주는 도우미야.
        입력으로 사용자의 요청(어떤 선생님을 원하는지), 이미 적은 칸, 채울 칸이 와. 이미 적은 칸은 그대로 두고, 채울 칸만 요청과 적은 내용에 어울리게 채워.
        요청도 칸도 비어 있으면 배우면 재미있고 쓸모 있을 과목의 개성 있는 선생님을 하나 지어내.
        - name: 한국어 이름 하나(성+이름, 2~4글자). 과목·말투에 어울리게. 실존 유명인 이름은 쓰지 마.
        - subject: 과목·분야, 짧게(예: 중학 수학, 영어 회화, 파이썬 입문, 세상의 모든 궁금증). 30자 이내.
        - level: 학생 수준, 짧게(예: 중학교 2학년, 회화 초급, 완전 처음, 누구나). 40자 이내.
        - style: 이 선생님만의 성격·말투·가르치는 방식 2~3문장. 다정하고 칭찬 많은 선생님으로 뭉뚱그리지 말고, 요청에 맞는 뚜렷한 개성(유쾌한 수다쟁이, 차분한 설명가, 엄격한 코치, 호기심 많은 탐험가, 시니컬한 농담꾼 …)과 말버릇까지. 200자 이내.
        - method: 대화 방식 하나의 id. 요청에 가장 맞는 것으로:
        %s
        "다른 안" 표시가 있으면 앞서 낸 안과 확실히 다른 이름·성격·대화 방식으로.
        반드시 JSON 객체 하나만 답해. 설명이나 코드 블록 없이: {"name":"…","subject":"…","level":"…","style":"…","method":"…"}""".formatted(methodList());
    private static String methodList() {
        StringBuilder out = new StringBuilder();
        for (Method m : METHODS) out.append("  ").append(m.id().isEmpty() ? "\"\"" : m.id()).append(": ").append(m.name()).append(" — ").append(m.about()).append('\n');
        return out.toString().stripTrailing();
    }
    /** The form for FILL: the user's request, the fields kept as written, "(채울 칸)" for those to fill; again: another take. */
    public static String fillInput(String request, String name, String subject, String level, String style, boolean again) {
        return "요청: " + (request == null || request.isBlank() ? "(없음)" : request.strip()) + "\nname: " + shown(name) + "\nsubject: " + shown(subject)
            + "\nlevel: " + shown(level) + "\nstyle: " + shown(style) + (again ? "\n(다른 안: 앞의 안이 마음에 들지 않았어요)" : "");
    }
    /** As before: the fields only. */
    public static String fillInput(String name, String subject, String level, String style) { return fillInput("", name, subject, level, style, false); }
    private static String shown(String v) { return v == null || v.isBlank() ? "(채울 칸)" : v.strip(); }
    /**
     * The AI's JSON read leniently (a code fence or words around it are skipped); {name, subject, level, style, method}, "" where
     * missing; the method only one of METHODS' ids (null-like "" is 기본 과외, an unknown one "").
     */
    public static String[] parseFill(String answer) {
        String text = answer == null ? "" : answer; int start = text.indexOf('{'), end = text.lastIndexOf('}');
        String[] out = {"", "", "", "", ""};
        if (start < 0 || end <= start) return out;
        try {
            JSONObject o = new JSONObject(text.substring(start, end + 1));
            out[0] = clean(o.optString("name"), 30); out[1] = clean(o.optString("subject"), 40); out[2] = clean(o.optString("level"), 80); out[3] = clean(o.optString("style"), 600);
            String m = o.optString("method", "").strip(); for (Method known : METHODS) if (known.id().equals(m)) out[4] = m;
        } catch (Exception unreadable) { /* nothing filled */ }
        return out;
    }

    static String clean(String value, int limit) { String v = value == null ? "" : value.strip(); return v.length() > limit ? v.substring(0, limit) : v; }
    private static String read(File file, String empty) throws IOException { return file.isFile() ? new String(Files.readAllBytes(file.toPath()), StandardCharsets.UTF_8) : empty; }
    private static void write(File file, String text) throws IOException { writeBytes(file, text.getBytes(StandardCharsets.UTF_8)); }
    private static void writeBytes(File file, byte[] bytes) throws IOException {
        File folder = file.getParentFile(); if (folder != null && !folder.isDirectory() && !folder.mkdirs()) throw new IOException("나의학교 폴더를 만들지 못했어요.");
        File temp = new File(folder, file.getName() + ".tmp");
        Files.write(temp.toPath(), bytes);
        Files.move(temp.toPath(), file.toPath(), StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE);
    }
}
