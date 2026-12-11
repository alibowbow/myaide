package dev.jun.gyeot;

import android.app.Application;
import dev.jun.gyeot.core.ChatImages;
import dev.jun.gyeot.core.Drawing;
import dev.jun.gyeot.core.WorkBook;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Base64;
import java.util.concurrent.CancellationException;
import java.util.concurrent.atomic.AtomicReference;
import org.json.JSONArray;
import org.json.JSONObject;
import org.junit.Rule;
import org.junit.Test;
import org.junit.rules.TemporaryFolder;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;
import static dev.jun.gyeot.core.Jsons.obj;
import static org.junit.Assert.*;

@RunWith(RobolectricTestRunner.class)
@Config(sdk=35, application=Application.class)
public class AgyPictureTests {
    @Rule public TemporaryFolder temporary = new TemporaryFolder();
    private static final String PNG = "iVBORw0KGgoAAAANSUhEUgAAAAQAAAAECAIAAAAmkwkpAAAAFElEQVR4nGOUs4pngAEmBiSAmwMAJIEAvyRr2gUAAAAASUVORK5CYII=";
    private static final String SESSION = "1234abcd";
    private static JSONArray originals() { return new JSONArray().put(obj("mime", "image/png", "data", PNG)); }

    private JSONObject run(boolean edit, String fault) throws Exception {
        Path root = temporary.newFolder().toPath();
        AtomicReference<Path> lastJob = new AtomicReference<>();
        try {
            return AgyPictures.draw(root.toFile(), obj("prompt", "파란 하늘", "edit", edit, "aspect", "9:16"), originals(), () -> {}, (workspace, prompt) -> {
                Path job = root.resolve(workspace.substring(1));
                lastJob.set(job);
                JSONObject params = new JSONObject(Files.readString(job.resolve("request.json"))).getJSONObject("overwrite");
                String name = params.getString("ImageName");
                assertTrue(params.getString("Prompt").contains("9:16")); assertTrue(prompt.contains("generate_image"));
                JSONArray paths = params.optJSONArray("ImagePaths");
                assertEquals(edit ? 1 : 0, paths == null ? 0 : paths.length());
                if (edit) assertArrayEquals(Base64.getDecoder().decode(PNG), Files.readAllBytes(root.resolve(paths.getString(0).substring(1))));
                if (fault.equals("stopped")) throw new CancellationException();
                if (fault.equals("no-original")) params.remove("ImagePaths");
                JSONObject call = obj("name", "generate_image", "args", params);
                JSONObject event = obj("toolCall", call, "conversationId", SESSION, "error", JSONObject.NULL);
                if (!fault.equals("text-only")) Files.writeString(job.resolve("receipt.json"), event.toString());
                Path dir = root.resolve("root/antigravity/.gemini/antigravity-cli/brain/" + SESSION);
                Files.createDirectories(dir);
                if (fault.equals("wrong-file")) name = "old_image";
                Files.write(dir.resolve(name + "_12345.png"), Base64.getDecoder().decode(PNG));
                if (fault.equals("nb3")) Files.writeString(dir.resolve("trajectory.json"), "{\"imageModel\":\"gemini-nano-banana-3\"}");
                if (fault.equals("nb2")) Files.writeString(dir.resolve("trajectory.json"), "{\"imageModel\":\"gemini-3.1-flash-image\"}");
                return fault.equals("wrong-session") ? "different-session" : SESSION;
            });
        } finally { if (lastJob.get() != null) assertFalse(Files.exists(lastJob.get())); }
    }

    @Test public void generatesRealImageAndUsesOnlyEditSources() throws Exception {
        for (boolean edit : new boolean[]{false, true}) {
            JSONObject image = run(edit, "");
            assertEquals(PNG, image.getString("data")); assertEquals("png", image.getString("format"));
            assertEquals("Antigravity", image.getString("model"));
        }
    }
    @Test public void namesTheImageModelTheCliRecorded() throws Exception {
        assertEquals("unknown", run(true, "").getString("imageModelKind"));
        JSONObject nb3 = run(true, "nb3");
        assertEquals("nb3", nb3.getString("imageModelKind")); assertEquals("gemini-nano-banana-3", nb3.getString("imageModel"));
        assertEquals("Antigravity", nb3.getString("model"));
        assertEquals("other", run(true, "nb2").getString("imageModelKind"));
    }
    @Test public void refusesMissingSourceTextOnlyWrongSessionAndStaleFile() {
        for (String fault : new String[]{"no-original", "text-only", "wrong-session", "wrong-file"})
            assertThrows(fault, java.io.IOException.class, () -> run(true, fault));
        assertThrows(CancellationException.class, () -> run(true, "stopped"));
    }
    @Test @Config(application=GyeotApp.class) public void attachedEditInMainChatReachesGalleryWithoutTextCompletion() throws Exception {
        AppStore store = BrowserModelTests.antigravity();
        ScopedModels.main(store).chooseEngine(WorkBook.ANTIGRAVITY);
        store.settings.edit().putBoolean(MainChatPictures.SETTING, true).commit();
        String id = "a1234567890";
        Files.write(store.mainAttachmentFile(id).toPath(), Base64.getDecoder().decode(PNG));
        JSONArray files = new JSONArray().put(obj("id", id, "name", "photo.png", "kind", WorkBook.IMAGE, "mime", "image/png", "size", PNG.length()));
        try (var engine = new MainChatEngine(store.antigravity.context(), store, store.mainChat,
                (selection, instructions, input, guard, cancel) -> { throw new IllegalStateException("text provider called for edit"); })) {
            AtomicReference<String> received = new AtomicReference<>();
            engine.pictures.drawer = (args, sources, cancel, guard, codex) -> {
                if (!Drawing.antigravity(args) || !args.optBoolean("edit") || codex) throw new IllegalStateException("wrong renderer");
                received.set(sources.getJSONObject(0).getString("data"));
                return obj("data", PNG, "format", "png", "model", "Antigravity");
            };
            engine.pictures.saver = (key,name,mime,bytes,guard) -> android.net.Uri.parse("content://test/" + name);
            long reply = engine.enqueue("이 사진의 배경을 바다로 바꿔줘", files);
            for (int i = 0; i < 200 && store.gallery().length() == 0; i++) {
                Thread.sleep(25);
                org.robolectric.Shadows.shadowOf(android.os.Looper.getMainLooper()).idle();
            }
            assertEquals(store.mainChat.message(reply).toString(), PNG, received.get());
            JSONObject entry = store.gallery().getJSONObject(0);
            assertTrue(entry.optBoolean("photo")); assertEquals("Antigravity", entry.optString("model"));
        }
    }

    @Test public void explicitAndQueuedRequestsKeepTheProviderAndReferences() {
        JSONObject args = Drawing.directArguments(obj("prompt","그려 줘","renderer",WorkBook.ANTIGRAVITY,"codex",true,"edit",true).toString());
        assertTrue(Drawing.antigravity(args)); assertFalse(args.optBoolean("codex")); assertTrue(args.optBoolean("edit"));
        JSONArray files = new JSONArray().put(obj("kind", WorkBook.IMAGE));
        JSONObject ask = MainChatPictures.attachedEdit(WorkBook.ANTIGRAVITY, "이 사진의 배경을 바다로 바꿔줘", files);
        assertNotNull(ask);
        JSONObject retry = ChatImages.ask(ChatImages.failure(ChatImages.ask(ChatImages.pending(ask, "test-token")), "끊김"));
        assertTrue(retry.optBoolean("attachedPhotos")); assertEquals(WorkBook.ANTIGRAVITY, retry.optString("renderer"));
        assertNull(MainChatPictures.attachedEdit(WorkBook.ANTIGRAVITY, "이 사진에 뭐가 있어?", files));
        assertNull(MainChatPictures.attachedEdit(WorkBook.ANTIGRAVITY, "이 사진을 고쳐줘", files.put(obj("kind", WorkBook.PDF))));
    }
}
