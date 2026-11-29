package dev.jun.gyeot;

import android.content.ContentProvider;
import android.content.ContentValues;
import android.database.Cursor;
import android.database.MatrixCursor;
import android.net.Uri;
import android.os.ParcelFileDescriptor;
import android.provider.OpenableColumns;
import dev.jun.gyeot.core.WorkBook;
import java.io.ByteArrayOutputStream;
import java.io.File;
import java.nio.charset.StandardCharsets;
import java.util.zip.ZipEntry;
import java.util.zip.ZipOutputStream;
import org.json.JSONArray;
import org.json.JSONObject;
import org.junit.After;
import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;
import static org.junit.Assert.*;

/**
 * 준: "제약덩어리 앱". The screens' side of what was refused at everyday use: a Word or 한글 file attached in 작업창 and the main
 * chat goes as its text, the file AI reads documents and saves beside a same-named file, a screen whose AI was disconnected
 * answers with the main chat's AI and says so, and a full board's lesson goes on to a new board. An installer stays refused.
 */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = 35, application = GyeotApp.class)
public class UnblockTests {
    /** Serves one file by name, as the system picker's provider would. */
    public static final class Files extends ContentProvider {
        static final String AUTHORITY = "dev.jun.gyeot.test.files";
        static File dir;
        @Override public boolean onCreate() { return true; }
        @Override public Cursor query(Uri uri, String[] projection, String selection, String[] args, String order) {
            File file = new File(dir, uri.getLastPathSegment());
            MatrixCursor cursor = new MatrixCursor(new String[]{OpenableColumns.DISPLAY_NAME, OpenableColumns.SIZE});
            cursor.addRow(new Object[]{file.getName(), file.length()}); return cursor;
        }
        @Override public String getType(Uri uri) { return null; }
        @Override public ParcelFileDescriptor openFile(Uri uri, String mode) throws java.io.FileNotFoundException { return ParcelFileDescriptor.open(new File(dir, uri.getLastPathSegment()), ParcelFileDescriptor.MODE_READ_ONLY); }
        @Override public Uri insert(Uri uri, ContentValues values) { return null; }
        @Override public int delete(Uri uri, String selection, String[] args) { return 0; }
        @Override public int update(Uri uri, ContentValues values, String selection, String[] args) { return 0; }
    }
    private GyeotApp app;
    @Before public void setUp() throws Exception {
        app = (GyeotApp) org.robolectric.RuntimeEnvironment.getApplication();
        Files.dir = java.nio.file.Files.createTempDirectory("picked").toFile();
        Robolectric.setupContentProvider(Files.class, Files.AUTHORITY);
    }
    @After public void tearDown() { app.getSharedPreferences("secret", android.content.Context.MODE_PRIVATE).edit().clear().commit(); }

    private Uri picked(String name, byte[] body) throws Exception {
        java.nio.file.Files.write(new File(Files.dir, name).toPath(), body);
        return Uri.parse("content://" + Files.AUTHORITY + "/" + Uri.encode(name));
    }
    private static byte[] zip(String... nameThenBody) throws Exception {
        ByteArrayOutputStream bytes = new ByteArrayOutputStream();
        try (ZipOutputStream out = new ZipOutputStream(bytes, StandardCharsets.UTF_8)) {
            for (int i = 0; i + 1 < nameThenBody.length; i += 2) { out.putNextEntry(new ZipEntry(nameThenBody[i])); out.write(nameThenBody[i + 1].getBytes(StandardCharsets.UTF_8)); out.closeEntry(); }
        }
        return bytes.toByteArray();
    }

    /** 작업창 and the main chat refused these ("보낼 수 없는 형식이에요"): a Word file goes as its text, an old 한글 as its name. */
    @Test public void documentsAreAttachedAsTheirText() throws Exception {
        byte[] word = zip("word/document.xml", "<w:document xmlns:w=\"w\"><w:body><w:p><w:r><w:t>분기 보고서</w:t></w:r></w:p><w:p><w:r><w:t>매출이 늘었어요</w:t></w:r></w:p></w:body></w:document>");
        JSONObject file = WorkFiles.add(app, app.store(), picked("보고서.docx", word), () -> {});
        assertEquals(WorkBook.TEXT, file.getString("kind"));
        assertEquals("보고서.docx", file.getString("name"));
        assertTrue(file.getString("text"), file.getString("text").startsWith("[앱이 ‘보고서.docx’에서 꺼낸 글"));
        assertTrue(file.getString("text"), file.getString("text").contains("분기 보고서\n매출이 늘었어요"));
        assertFalse("what was left out is said", file.optString("note").isBlank());
        assertTrue("the main chat takes it too", dev.jun.gyeot.core.MainAttachments.KINDS.contains(file.getString("kind")));
        // Stored on a message, the note stays for the model's line.
        assertEquals(file.optString("note"), WorkBook.attachments(new JSONArray().put(file)).getJSONObject(0).optString("note"));

        JSONObject old = WorkFiles.add(app, app.store(), picked("옛날.hwp", "HWP Document File V3.00 \u001a".getBytes(StandardCharsets.ISO_8859_1)), () -> {});
        assertEquals("an old 한글 file is named with why, not refused", WorkBook.TEXT, old.getString("kind"));
        assertTrue(old.getString("text"), old.getString("text").contains("옛날.hwp") && old.getString("text").contains("옛 형식"));

        try { WorkFiles.add(app, app.store(), picked("설치.apk", "PK\u0003\u0004".getBytes(StandardCharsets.ISO_8859_1)), () -> {}); fail("an installer"); }
        catch (IllegalArgumentException refused) { assertTrue(refused.getMessage(), refused.getMessage().contains("보낼 수 없는 형식")); }
    }

    /** The file AI read five kinds up to 128KB and refused a revision named like its original. */
    @Test public void theFileAiReadsDocumentsAndSavesBeside() throws Exception {
        for (String name : new String[]{"메모.txt", "data.json", "코드.py", "보고서.docx", "표.xlsx", "공문.hwp", "자료.zip"}) assertTrue(name, FileAiOperations.supported(name));
        assertFalse("a picture's content is not read", FileAiOperations.supported("사진.jpg"));
        assertFalse("nor an installer", FileAiOperations.supported("앱.apk"));
        assertEquals("a revision of a document is saved as text", "보고서-수정.txt", FileAiOperations.fileName("보고서-수정.docx"));
        assertEquals("요약.md", FileAiOperations.fileName("요약.md"));
        try { FileAiOperations.fileName("../밖.txt"); fail("a path"); } catch (IllegalArgumentException path) { assertNotNull(path.getMessage()); }
        String big = "가".repeat(300_000);
        FileAiOperations.Proposal made = FileAiOperations.parse(new JSONObject().put("operation", "create").put("name", "긴글.md").put("text", big).toString(), FileAiOperations.Mode.CREATE, null);
        assertEquals("a 300,000-character file is written (the cap was 128KB)", big, made.text());
        FileAiOperations.Proposal answer = FileAiOperations.parse(new JSONObject().put("operation", "ask").put("name", "x.md").put("text", "답이에요").toString(), FileAiOperations.Mode.ASK,
            new FileAiOperations.Snapshot(new FileExplorerRepository.Entry("primary:들퍼레/a.txt", "a.txt", "text/plain", 3, 0, Uri.parse("content://x/a"), "primary:들퍼레"), "abc", 3, "00"));
        assertEquals("an answer that also named a file is still an answer", "", answer.name());
        assertTrue(FileAiOperations.request(FileAiOperations.Mode.CREATE, "지".repeat(20_000), null).contains("지지지"));
    }

    /** 판서, 퍼레 and the others copied the main chat's AI once; after it was disconnected they refused. */
    @Test public void aDisconnectedScreenAiFallsBackAndSaysSo() throws Exception {
        AppStore store = app.store();
        store.settings.edit().putString("boardModels", "{\"engine\":\"claude\",\"models\":{\"claude\":\"claude-opus-4-7\"},\"efforts\":{}}")
            .putString("mainChatModels", "{\"engine\":\"nim\",\"models\":{\"nim\":\"" + dev.jun.gyeot.core.NimProtocol.MODEL + "\"},\"efforts\":{}}").commit();
        assertNull("with no AI connected at all, none answers", ScopedModels.board(store).answering());
        app.getSharedPreferences("secret", android.content.Context.MODE_PRIVATE).edit().putString(SecretStore.NIM, "iv:sealed").commit();
        assertTrue(store.ready(WorkBook.NIM));
        ScopedModels.Answer by = ScopedModels.board(store).answering();
        assertNotNull("판서's Claude is gone: the main chat's NIM answers", by);
        assertEquals(WorkBook.NIM, by.engine()); assertTrue(by.fallback());
        assertTrue(by.label(store), by.label(store).contains("NVIDIA NIM") && by.label(store).contains("대신 답함"));
        assertEquals("the selection sent names it", WorkBook.NIM, by.selection().getString("engine"));
        store.settings.edit().putString("mainChatModels", "{\"engine\":\"claude\",\"models\":{},\"efforts\":{}}").commit();
        ScopedModels.Answer any = ScopedModels.buddy(store).answering();
        assertNotNull("the main chat's gone too: any connected AI answers", any);
        assertEquals(WorkBook.NIM, any.engine());
        store.settings.edit().putString("boardModels", "{\"engine\":\"nim\",\"models\":{\"nim\":\"" + dev.jun.gyeot.core.NimProtocol.MODEL + "\"},\"efforts\":{}}").commit();
        assertFalse("its own connected AI is its own", ScopedModels.board(store).answering().fallback());
    }

    /** A lesson past the end of a full board used to stop: compose says Full, and the job lays it out on a new board. */
    @Test public void aFullBoardSaysFull() throws Exception {
        JSONArray items = new JSONArray();
        items.put(dev.jun.gyeot.core.Board.text(40, dev.jun.gyeot.core.Board.DEEPEST - 100, "끝자락", dev.jun.gyeot.core.Board.NORMAL, dev.jun.gyeot.core.Board.INK, false, 600, dev.jun.gyeot.core.Board.ME));
        BoardStore.Doc full = new BoardStore.Doc(items, new JSONArray(), new JSONObject());
        dev.jun.gyeot.core.Board.Measure ruler = dev.jun.gyeot.core.Board.ROUGH;
        dev.jun.gyeot.core.BoardScript.Lesson lesson = dev.jun.gyeot.core.BoardScript.parse("{\"title\":\"덧셈\",\"steps\":[{\"say\":\"하나 더하기 하나\",\"draw\":[{\"op\":\"write\",\"text\":\"1 + 1 = 2\"}]}]}");
        try { BoardJobs.compose(full, lesson, "l1", ruler, 1f, false); fail("full"); } catch (BoardJobs.Full expected) { assertNotNull(expected.getMessage()); }
        BoardStore.Doc fresh = BoardJobs.compose(new BoardStore.Doc(new JSONArray(), new JSONArray(), new JSONObject()), lesson, "l1", ruler, 1f, false);
        assertTrue("the same lesson fits a new board", fresh.items().length() > 0);
    }
}
