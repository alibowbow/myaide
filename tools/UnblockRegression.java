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
        modelIds();
        documents();
        sameNames();
        browserReads();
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

    /** NVIDIA and xAI ids the app has not listed yet are sent as they are; a retired, blank or malformed one is the default. */
    static void modelIds() {
        same("nvidia/nemotron-4-ultra-next", NimProtocol.model("nvidia/nemotron-4-ultra-next"), "a newer NVIDIA id goes as it is (it was refused)");
        same(NimProtocol.MODEL, NimProtocol.model(NimProtocol.RETIRED.iterator().next()), "a retired one is the default");
        same(NimProtocol.MODEL, NimProtocol.model(""), "a blank one is the default");
        same(NimProtocol.MODEL, NimProtocol.model("bad id\nwith lines"), "a malformed one is the default");
        same("nvidia/nemotron-4-ultra-next", NimProtocol.request("nvidia/nemotron-4-ultra-next", "x", new JSONArray().put(new JSONObject().put("role", "user").put("content", "안녕")), null).optString("model"), "and the request carries it");
        same("grok-5", GrokWork.model("grok-5"), "a newer Grok id goes as it is (it was refused)");
        same(GrokWork.MODEL, GrokWork.model(""), "a blank Grok id is the default");
        same("grok-5", GrokWork.request("grok-5", "x", new JSONArray().put(new JSONObject().put("role", "user").put("content", "hi")), false, false, null, "", "").optString("model"), "and the request carries it");
        System.out.println("Unlisted model ids sent: ok");
    }

    /** A save beside a file of the same name goes as "name (2)", never over it and never refused. */
    static void sameNames() {
        same("곡.mp3", FileOrganizationPlan.freeName("곡.mp3", Set.of("다른.mp3")), "a free name stays");
        same("곡 (2).mp3", FileOrganizationPlan.freeName("곡.mp3", Set.of("곡.mp3")), "a taken one gets (2)");
        same("곡 (4).mp3", FileOrganizationPlan.freeName("곡.mp3", Set.of("곡.mp3", "곡 (2).mp3", "곡 (3).mp3")), "and the next free number");
        same("메모 (2)", FileOrganizationPlan.freeName("메모", Set.of("메모")), "without an extension too");
        String longName = "가".repeat(198) + ".md", free = FileOrganizationPlan.freeName(longName, Set.of(longName));
        check(free.endsWith(" (2).md") && FileOrganizationPlan.safeName(free).length() <= 200, "a long name still fits: " + free.length());
        System.out.println("Same names saved beside: ok");
    }

    /** A browser read whose proof did not show again keeps its answer; a page that was changed keeps its gate. */
    static void browserReads() throws Exception {
        JSONObject candidate = new JSONObject().put("ok", true).put("outcome", "completed").put("answer", "오늘 주요 뉴스는 세 가지예요.");
        JSONObject read = BrowserCompletionEvidence.unverifiedRead(candidate, false, "이 페이지 요약해 줘", "read");
        check(read != null && read.optBoolean("ok"), "a read's answer is given (it was dropped as unverified)");
        check(read.optString("answer").startsWith("오늘 주요 뉴스는 세 가지예요.") && read.optString("answer").contains(BrowserCompletionEvidence.UNVERIFIED_READ), "with the line that the screen did not confirm it");
        same("unverified_read", read.optString("completion_verification"), "and marked so");
        check(BrowserCompletionEvidence.unverifiedRead(candidate, true, "댓글 달아 줘", "state") == null, "a page that may have been changed keeps its gate");
        check(BrowserCompletionEvidence.unverifiedRead(candidate, false, "간단한 게임 앱 만들어 줘", "") == null, "a goal that makes something still needs its output seen");
        check(BrowserCompletionEvidence.unverifiedRead(new JSONObject().put("ok", true), false, "요약해 줘", "read") == null, "no answer, nothing to give");
        JSONObject notRun = BrowserCompletionEvidence.actionNotRun(candidate);
        check(!notRun.optBoolean("ok") && "requested_action_not_run".equals(notRun.optString("error_code")), "an asked-for action that did not run is not done");
        check(notRun.optString("error").contains("오늘 주요 뉴스는 세 가지예요.") && notRun.optString("error").startsWith(BrowserCompletionEvidence.ACTION_NOT_RUN), "but what was read is still given");
        System.out.println("Browser read answers kept: ok");
    }

    // ── documents ─────────────────────────────────────────────────────────────

    static byte[] zip(String... nameThenBody) throws Exception {
        ByteArrayOutputStream bytes = new ByteArrayOutputStream();
        try (ZipOutputStream out = new ZipOutputStream(bytes, StandardCharsets.UTF_8)) {
            for (int i = 0; i + 1 < nameThenBody.length; i += 2) { out.putNextEntry(new ZipEntry(nameThenBody[i])); out.write(nameThenBody[i + 1].getBytes(StandardCharsets.UTF_8)); out.closeEntry(); }
        }
        return bytes.toByteArray();
    }
    static byte[] zipWith(byte[] inner, String innerName, String... nameThenBody) throws Exception {
        ByteArrayOutputStream bytes = new ByteArrayOutputStream();
        try (ZipOutputStream out = new ZipOutputStream(bytes, StandardCharsets.UTF_8)) {
            for (int i = 0; i + 1 < nameThenBody.length; i += 2) { out.putNextEntry(new ZipEntry(nameThenBody[i])); out.write(nameThenBody[i + 1].getBytes(StandardCharsets.UTF_8)); out.closeEntry(); }
            out.putNextEntry(new ZipEntry(innerName)); out.write(inner); out.closeEntry();
        }
        return bytes.toByteArray();
    }
    static DocumentText.Result read(byte[] data, String name) throws Exception { return DocumentText.read(new java.io.ByteArrayInputStream(data), name, "", 60_000); }

    /** Word, Excel, PowerPoint, 한글 (hwpx and hwp 5), OpenDocument, zip and old binary Word: their text comes out. */
    static void documents() throws Exception {
        // 작업창, the main chat and the file AI took none of these ("보낼 수 없는 형식이에요"); now they are text.
        for (String name : List.of("보고서.docx", "표.xlsx", "발표.pptx", "공문.hwp", "공문.hwpx", "자료.zip", "옛문서.doc", "옛표.xls", "책.epub", "문서.odt"))
            same(WorkBook.TEXT, WorkBook.kind("", name), name + " is sent as its text");
        same(WorkBook.TEXT, WorkBook.kind("application/vnd.openxmlformats-officedocument.wordprocessingml.document", ""), "a Word type without a name too");
        same("", WorkBook.kind("application/zip", "설치.apk"), "an installer is never a document");
        same("", WorkBook.kind("", "run.exe"), "nor a program");
        same("", WorkBook.kind("application/java-archive", "lib.jar"), "nor a jar");
        check(WorkBook.textName("메모.md") && WorkBook.textName("data.json") && !WorkBook.textName("보고서.docx"), "plain-text names, the file AI's list too");

        String document = "<?xml version=\"1.0\" encoding=\"UTF-8\"?><w:document xmlns:w=\"w\" xmlns:mc=\"mc\"><w:body>"
            + "<w:p><w:pPr><w:tabs><w:tab w:val=\"left\" w:pos=\"720\"/></w:tabs></w:pPr><w:r><w:t>회의록</w:t></w:r></w:p>"
            + "<w:p><w:r><w:t xml:space=\"preserve\">참석: </w:t></w:r><w:r><w:t>준 &amp; 퍼레</w:t></w:r><w:r><w:tab/><w:t>오후 3시</w:t></w:r></w:p>"
            + "<w:p><w:r><w:fldChar/><w:instrText>HYPERLINK \"x\"</w:instrText><w:t>링크 글</w:t></w:r></w:p>"
            + "<w:p><mc:AlternateContent><mc:Choice><w:t>상자 안 글</w:t></mc:Choice><mc:Fallback><w:t>상자 안 글</w:t></mc:Fallback></mc:AlternateContent></w:p>"
            + "<w:tbl><w:tr><w:tc><w:p><w:r><w:t>항목</w:t></w:r></w:p></w:tc><w:tc><w:p><w:r><w:t>값</w:t></w:r></w:p></w:tc></w:tr></w:tbl>"
            + "<w:p><w:r><w:delText>지운 글</w:delText><w:t>남은 글</w:t></w:r></w:p></w:body></w:document>";
        DocumentText.Result word = read(zip("[Content_Types].xml", "<Types/>", "word/document.xml", document, "word/footnotes.xml", "<w:footnotes xmlns:w=\"w\"><w:footnote><w:p><w:r><w:t>각주 하나</w:t></w:r></w:p></w:footnote></w:footnotes>"), "회의록.docx");
        check(word.text().startsWith("회의록\n참석: 준 & 퍼레\t오후 3시"), "Word paragraphs, a run's space, an entity and a tab: " + word.text());
        check(word.text().contains("링크 글") && !word.text().contains("HYPERLINK"), "a field's code is left out, its text kept");
        same(1, word.text().split("상자 안 글", -1).length - 1, "a text box once, not its fallback copy too");
        check(word.text().contains("항목") && word.text().contains("값") && word.text().contains("남은 글") && !word.text().contains("지운 글"), "table cells, and deleted text left out");
        check(word.text().contains("[각주]\n각주 하나"), "footnotes after the body");
        check(!word.note().isBlank(), "and a line about what was left out");

        String workbook = "<workbook><sheets><sheet name=\"매출\" sheetId=\"1\"/><sheet name=\"비용\" sheetId=\"2\"/></sheets></workbook>";
        String shared = "<sst><si><t>품목</t></si><si><t>사과</t></si><si/><si><r><t>배</t></r><r><t>즙</t></r><rPh><t>はい</t></rPh></si></sst>";
        String sheet1 = "<worksheet><sheetData><row r=\"1\"><c r=\"A1\" t=\"s\"><v>0</v></c><c r=\"B1\" t=\"inlineStr\"><is><t>수량</t></is></c></row>"
            + "<row r=\"2\"><c r=\"A2\" t=\"s\"><v>1</v></c><c r=\"B2\"><f>SUM(1,2)</f><v>3</v></c><c r=\"C2\" t=\"b\"><v>1</v></c></row>"
            + "<row r=\"3\"><c r=\"A3\" t=\"s\"><v>3</v></c><c r=\"B3\"/></row></sheetData></worksheet>";
        String sheet2 = "<worksheet><sheetData><row><c><v>42</v></c></row></sheetData></worksheet>";
        // Sheets before the shared strings in the archive: the strings are still found.
        DocumentText.Result excel = read(zip("xl/worksheets/sheet2.xml", sheet2, "xl/worksheets/sheet1.xml", sheet1, "xl/sharedStrings.xml", shared, "xl/workbook.xml", workbook), "매출.xlsx");
        check(excel.text().startsWith("[매출]\n품목\t수량\n사과\t3\tTRUE\n배즙"), "sheet names, shared and inline strings, a formula's value, a boolean: " + excel.text());
        check(excel.text().contains("[비용]\n42") && !excel.text().contains("はい"), "the second sheet, and no phonetic reading");

        DocumentText.Result slides = read(zip("ppt/slides/slide10.xml", "<p:sld><a:p><a:r><a:t>열 번째</a:t></a:r></a:p></p:sld>",
            "ppt/slides/slide2.xml", "<p:sld><a:p><a:r><a:t>둘째 장</a:t></a:r><a:br/><a:r><a:t>다음 줄</a:t></a:r></a:p></p:sld>",
            "ppt/slides/slide1.xml", "<p:sld><a:p><a:r><a:t>첫 장</a:t></a:r></a:p></p:sld>",
            "ppt/notesSlides/notesSlide1.xml", "<p:notes><a:p><a:r><a:t>말할 것</a:t></a:r></a:p></p:notes>"), "발표.pptx");
        check(slides.text().startsWith("[슬라이드 1]\n첫 장\n(발표자 노트) 말할 것"), "slides in order with their notes: " + slides.text());
        check(slides.text().indexOf("둘째 장\n다음 줄") > 0 && slides.text().indexOf("둘째 장") < slides.text().indexOf("열 번째"), "slide 2 before slide 10, a line break kept");

        DocumentText.Result hwpx = read(zip("mimetype", "application/hwp+zip", "Contents/section0.xml",
            "<hs:sec xmlns:hp=\"hp\"><hp:p><hp:run><hp:t>한글 문서의</hp:t></hp:run><hp:run><hp:t> 첫 문단</hp:t></hp:run></hp:p><hp:p><hp:run><hp:t>둘째 문단</hp:t><hp:tab/><hp:t>탭 뒤</hp:t></hp:run></hp:p></hs:sec>"), "공문.hwpx");
        same("한글 문서의 첫 문단\n둘째 문단\t탭 뒤", hwpx.text(), "hwpx paragraphs");

        DocumentText.Result odt = read(zip("mimetype", "application/vnd.oasis.opendocument.text", "content.xml",
            "<office:document-content><office:body><office:text><text:h>제목</text:h><text:p>하나<text:s text:c=\"3\"/>셋 칸</text:p></office:text></office:body></office:document-content>"), "글.odt");
        same("제목\n하나   셋 칸", odt.text(), "OpenDocument headings, paragraphs and spaces");

        byte[] nested = zip("word/document.xml", "<w:document xmlns:w=\"w\"><w:body><w:p><w:r><w:t>안쪽 워드</w:t></w:r></w:p></w:body></w:document>");
        DocumentText.Result archive = read(zipWith(nested, "폴더/안쪽.docx", "읽어 주세요.txt", "압축 안의 메모", "사진/풍경.jpg", "ÿØbinary"), "자료.zip");
        check(archive.text().contains("- 읽어 주세요.txt") && archive.text().contains("- 사진/풍경.jpg") && archive.text().contains("(파일 3개)"), "a zip's list: " + archive.text());
        check(archive.text().contains("[읽어 주세요.txt]\n압축 안의 메모") && archive.text().contains("[폴더/안쪽.docx]\n안쪽 워드"), "its text files, and a document inside it");
        check(archive.note().contains("1개(사진·영상·프로그램 등)는 이름만"), "what was only named: " + archive.note());

        // hwp 5: an OLE compound file, the body deflated in paragraph records with controls; also the uncompressed form.
        String first = "안녕하세요 한글 문서예요", second = "표 앞", third = "탭 뒤 글";
        for (boolean compressed : new boolean[]{true, false}) {
            byte[] section0 = records(para(first), paraWithControls(second, third), para("가".repeat(3000)));
            byte[] section1 = records(para("둘째 구역"));
            byte[] header = new byte[256]; System.arraycopy("HWP Document File".getBytes(StandardCharsets.US_ASCII), 0, header, 0, 17); header[36] = (byte) (compressed ? 1 : 0);
            Cfb cfb = new Cfb();
            int head = cfb.add("FileHeader", 2, header), body = cfb.add("BodyText", 1, null), s0 = cfb.add("Section0", 2, compressed ? deflate(section0) : section0), s1 = cfb.add("Section1", 2, compressed ? deflate(section1) : section1);
            int preview = cfb.add("PrvText", 2, "미리보기 글".getBytes(StandardCharsets.UTF_16LE));
            cfb.child(0, head); cfb.right(head, body); cfb.right(body, preview); cfb.child(body, s1); cfb.left(s1, s0);
            DocumentText.Result hwp = read(cfb.build(), "공문.hwp");
            check(hwp.text().startsWith(first + "\n" + second + "\t" + third + "\n"), "hwp paragraphs, a table control skipped, a tab kept (" + (compressed ? "deflated" : "plain") + "): " + hwp.text().substring(0, Math.min(80, hwp.text().length())));
            check(hwp.text().contains("가".repeat(3000)) && hwp.text().endsWith("둘째 구역"), "a long record (its size past 4095 bytes) and Section1 after Section0");
            check(!hwp.text().contains("미리보기"), "the body, not the preview");
        }
        // A password-locked hwp gives its preview text, and says so.
        byte[] lockedHeader = new byte[256]; System.arraycopy("HWP Document File".getBytes(StandardCharsets.US_ASCII), 0, lockedHeader, 0, 17); lockedHeader[36] = 3;
        Cfb locked = new Cfb(); int lh = locked.add("FileHeader", 2, lockedHeader), lp = locked.add("PrvText", 2, "잠긴 문서의 미리보기".getBytes(StandardCharsets.UTF_16LE));
        locked.child(0, lh); locked.right(lh, lp);
        DocumentText.Result shut = read(locked.build(), "비밀.hwp");
        check(shut.text().equals("잠긴 문서의 미리보기") && shut.note().contains("잠긴"), "a locked hwp: its preview, said so: " + shut.note());
        DocumentText.Result old = read("HWP Document File V3.00 \u001a\u0001\u0002".getBytes(StandardCharsets.ISO_8859_1), "옛날.hwp");
        check(old.text().isEmpty() && old.note().contains("옛 형식"), "a 한글 97 file is named with why, not refused: " + old.note());

        // Old binary Word: its UTF-16 text among binary noise.
        java.util.Random noise = new java.util.Random(7); byte[] junk = new byte[6000]; noise.nextBytes(junk);
        ByteArrayOutputStream wordStream = new ByteArrayOutputStream(); wordStream.write(junk, 0, 3000);
        wordStream.write("이 문서는 옛 워드 문서예요. Hello World\r".getBytes(StandardCharsets.UTF_16LE)); wordStream.write(junk, 3000, 3000);
        Cfb doc = new Cfb(); int wd = doc.add("WordDocument", 2, wordStream.toByteArray()); doc.child(0, wd);
        DocumentText.Result legacy = read(doc.build(), "옛문서.doc");
        check(legacy.text().contains("이 문서는 옛 워드 문서예요. Hello World"), "old Word's text found: " + legacy.text());
        check(legacy.text().length() < 200, "and little noise: " + legacy.text().length());

        try { read("PK\u0003\u0004 not really a zip at all".getBytes(StandardCharsets.ISO_8859_1), "깨진.docx"); check(false, "broken"); }
        catch (java.io.IOException broken) { check(true, "a broken document is still refused, with why"); }
        DocumentText.Result clipped = DocumentText.read(new java.io.ByteArrayInputStream(zip("word/document.xml", "<w:document xmlns:w=\"w\"><w:body><w:p><w:r><w:t>" + "긴글".repeat(5000) + "</w:t></w:r></w:p></w:body></w:document>")), "긴.docx", "", 1000);
        check(clipped.text().length() == 1000 && clipped.note().contains("앞 1,000자"), "a long document is clipped with a line, not refused");
        System.out.println("Documents read as text: ok");
    }
    static byte[] deflate(byte[] raw) {
        java.util.zip.Deflater deflater = new java.util.zip.Deflater(java.util.zip.Deflater.DEFAULT_COMPRESSION, true);
        deflater.setInput(raw); deflater.finish(); ByteArrayOutputStream out = new ByteArrayOutputStream(); byte[] buffer = new byte[4096];
        while (!deflater.finished()) out.write(buffer, 0, deflater.deflate(buffer));
        deflater.end(); return out.toByteArray();
    }
    /** A HWPTAG_PARA_HEADER (66) then a HWPTAG_PARA_TEXT (67) record for the text and a paragraph end. */
    static byte[] para(String text) { return paraUnits(text.getBytes(StandardCharsets.UTF_16LE), true); }
    /** First text, a table control (11, eight units), a tab (9, eight units), then the second text. */
    static byte[] paraWithControls(String before, String after) {
        ByteArrayOutputStream units = new ByteArrayOutputStream();
        units.writeBytes(before.getBytes(StandardCharsets.UTF_16LE));
        units.writeBytes(control(11)); units.writeBytes(control(9));
        units.writeBytes(after.getBytes(StandardCharsets.UTF_16LE));
        return paraUnits(units.toByteArray(), true);
    }
    static byte[] control(int code) { byte[] c = new byte[16]; c[0] = (byte) code; c[14] = (byte) code; java.util.Arrays.fill(c, 2, 12, (byte) 0x41); return c; }
    static byte[] paraUnits(byte[] units, boolean end) {
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        out.writeBytes(record(66, new byte[22]));
        ByteArrayOutputStream text = new ByteArrayOutputStream(); text.writeBytes(units); if (end) { text.write(13); text.write(0); }
        out.writeBytes(record(67, text.toByteArray()));
        return out.toByteArray();
    }
    static byte[] record(int tag, byte[] body) {
        ByteArrayOutputStream out = new ByteArrayOutputStream(); int size = body.length;
        int head = tag | (size >= 0xFFF ? 0xFFF : size) << 20;
        out.writeBytes(new byte[]{(byte) head, (byte) (head >> 8), (byte) (head >> 16), (byte) (head >> 24)});
        if (size >= 0xFFF) out.writeBytes(new byte[]{(byte) size, (byte) (size >> 8), (byte) (size >> 16), (byte) (size >> 24)});
        out.writeBytes(body); return out.toByteArray();
    }
    static byte[] records(byte[]... parts) { ByteArrayOutputStream out = new ByteArrayOutputStream(); for (byte[] p : parts) out.writeBytes(p); return out.toByteArray(); }

    /** A minimal OLE compound file writer (512-byte sectors, one FAT sector, small streams in the mini stream). */
    static final class Cfb {
        final List<String> names = new ArrayList<>(); final List<Integer> types = new ArrayList<>(); final List<byte[]> data = new ArrayList<>();
        final List<int[]> links = new ArrayList<>(); // left, right, child
        Cfb() { add("Root Entry", 5, null); }
        int add(String name, int type, byte[] body) { names.add(name); types.add(type); data.add(body); links.add(new int[]{-1, -1, -1}); return names.size() - 1; }
        void left(int at, int to) { links.get(at)[0] = to; }
        void right(int at, int to) { links.get(at)[1] = to; }
        void child(int at, int to) { links.get(at)[2] = to; }
        byte[] build() {
            int n = names.size(), dirSectors = (n * 128 + 511) / 512;
            ByteArrayOutputStream miniStream = new ByteArrayOutputStream(); List<Integer> miniFat = new ArrayList<>(); int[] start = new int[n]; int[] size = new int[n];
            for (int i = 1; i < n; i++) {
                byte[] body = data.get(i); if (body == null) continue; size[i] = body.length;
                if (body.length >= 4096) continue;
                int sectors = Math.max(1, (body.length + 63) / 64); start[i] = miniFat.size();
                for (int s = 0; s < sectors; s++) miniFat.add(s == sectors - 1 ? -2 : miniFat.size() + 1);
                byte[] padded = java.util.Arrays.copyOf(body, sectors * 64); miniStream.writeBytes(padded);
            }
            int miniFatSectors = (miniFat.size() * 4 + 511) / 512, miniStreamSectors = (miniStream.size() + 511) / 512;
            List<Integer> fat = new ArrayList<>(); fat.add(-3);
            int dirStart = fat.size(); for (int s = 0; s < dirSectors; s++) fat.add(s == dirSectors - 1 ? -2 : fat.size() + 1);
            int miniFatStart = miniFatSectors == 0 ? -2 : fat.size(); for (int s = 0; s < miniFatSectors; s++) fat.add(s == miniFatSectors - 1 ? -2 : fat.size() + 1);
            int miniStart = miniStreamSectors == 0 ? -2 : fat.size(); for (int s = 0; s < miniStreamSectors; s++) fat.add(s == miniStreamSectors - 1 ? -2 : fat.size() + 1);
            ByteArrayOutputStream big = new ByteArrayOutputStream();
            for (int i = 1; i < n; i++) {
                byte[] body = data.get(i); if (body == null || body.length < 4096) continue;
                int sectors = (body.length + 511) / 512; start[i] = fat.size();
                for (int s = 0; s < sectors; s++) fat.add(s == sectors - 1 ? -2 : fat.size() + 1);
                big.writeBytes(java.util.Arrays.copyOf(body, sectors * 512));
            }
            if (fat.size() > 128) throw new IllegalStateException("test file too big");
            start[0] = miniStart; size[0] = miniStream.size();
            java.nio.ByteBuffer header = java.nio.ByteBuffer.allocate(512).order(java.nio.ByteOrder.LITTLE_ENDIAN);
            header.put(new byte[]{(byte) 0xD0, (byte) 0xCF, 0x11, (byte) 0xE0, (byte) 0xA1, (byte) 0xB1, 0x1A, (byte) 0xE1});
            header.putShort(0x18, (short) 0x3E).putShort(0x1A, (short) 3).putShort(0x1C, (short) 0xFFFE).putShort(0x1E, (short) 9).putShort(0x20, (short) 6);
            header.putInt(0x2C, 1).putInt(0x30, dirStart).putInt(0x38, 4096).putInt(0x3C, miniFatStart).putInt(0x40, miniFatSectors).putInt(0x44, -2).putInt(0x48, 0);
            header.putInt(0x4C, 0); for (int i = 1; i < 109; i++) header.putInt(0x4C + i * 4, -1);
            java.nio.ByteBuffer fatSector = java.nio.ByteBuffer.allocate(512).order(java.nio.ByteOrder.LITTLE_ENDIAN);
            for (int i = 0; i < 128; i++) fatSector.putInt(i < fat.size() ? fat.get(i) : -1);
            java.nio.ByteBuffer dir = java.nio.ByteBuffer.allocate(dirSectors * 512).order(java.nio.ByteOrder.LITTLE_ENDIAN);
            for (int i = 0; i < n; i++) {
                int at = i * 128; byte[] name = (names.get(i) + "\u0000").getBytes(StandardCharsets.UTF_16LE);
                dir.position(at); dir.put(name); dir.putShort(at + 0x40, (short) name.length); dir.put(at + 0x42, (byte) (int) types.get(i)); dir.put(at + 0x43, (byte) 1);
                dir.putInt(at + 0x44, links.get(i)[0]).putInt(at + 0x48, links.get(i)[1]).putInt(at + 0x4C, links.get(i)[2]);
                dir.putInt(at + 0x74, types.get(i) == 1 ? 0 : start[i]).putInt(at + 0x78, size[i]);
            }
            for (int i = n; i < dirSectors * 4; i++) { dir.putInt(i * 128 + 0x44, -1).putInt(i * 128 + 0x48, -1).putInt(i * 128 + 0x4C, -1); }
            java.nio.ByteBuffer miniFatBytes = java.nio.ByteBuffer.allocate(miniFatSectors * 512).order(java.nio.ByteOrder.LITTLE_ENDIAN);
            for (int i = 0; i < miniFatSectors * 128; i++) miniFatBytes.putInt(i < miniFat.size() ? miniFat.get(i) : -1);
            ByteArrayOutputStream file = new ByteArrayOutputStream();
            file.writeBytes(header.array()); file.writeBytes(fatSector.array()); file.writeBytes(dir.array()); file.writeBytes(miniFatBytes.array());
            file.writeBytes(java.util.Arrays.copyOf(miniStream.toByteArray(), miniStreamSectors * 512)); file.writeBytes(big.toByteArray());
            return file.toByteArray();
        }
    }
}
