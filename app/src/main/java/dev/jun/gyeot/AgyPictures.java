package dev.jun.gyeot;

import android.content.Context;
import android.graphics.BitmapFactory;
import dev.jun.gyeot.core.Drawing;
import java.io.File;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.LinkOption;
import java.nio.file.Path;
import java.util.Base64;
import java.util.Comparator;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicReference;
import org.json.JSONArray;
import org.json.JSONObject;
import static dev.jun.gyeot.core.Jsons.obj;

/** A fresh CLI conversation per picture. Only verified generate_image output enters the gallery. */
final class AgyPictures {
    static final String LABEL = "Antigravity", LOGIN = "설정 → Antigravity에서 CLI를 설치하고 로그인해 주세요.";
    private static final String JOBS = "/root/gyeot-images/";
    private static final int MAX_BYTES = 40 * 1024 * 1024;
    interface Turn { String run(String workspace, String prompt) throws Exception; }

    static JSONObject draw(AppStore store, JSONObject args, JSONArray sources, AtomicReference<Runnable> cancel, Runnable guard) throws Exception {
        if (!store.antigravity.connected()) throw new IllegalStateException(LOGIN);
        Context context = store.antigravity.context();
        File root = LinuxRuntime.rootfs(context);
        return draw(root, args, sources, guard, (workspace, prompt) -> AgyRunner.run((conversation, bridge) ->
            LinuxRuntime.start(context, root, "cd " + workspace + " && exec " + AntigravityCli.BINARY
                + " --agent gyeot-image --input-format stream-json --output-format stream-json --disable-slash-commands", AntigravityCli.env()),
            "", prompt, prompt, null, null, null, guard, cancel, 360_000, null, "").conversation());
    }

    static JSONObject draw(File root, JSONObject args, JSONArray sources, Runnable guard, Turn turn) throws Exception {
        guard.run();
        String key = "gyeot_" + UUID.randomUUID().toString().replace("-", "");
        String workspace = JOBS + key;
        Path filesystem = root.toPath().toRealPath();
        Path job = filesystem.resolve(workspace.substring(1));
        Files.createDirectories(job.resolve(".agents/agents"));
        try {
            JSONArray paths = new JSONArray();
            if (args.optBoolean("edit")) {
                if (sources == null || sources.length() == 0) throw new IllegalArgumentException("고칠 사진을 먼저 첨부해 주세요.");
                for (int i = 0; i < sources.length(); i++) {
                    guard.run();
                    byte[] bytes = Base64.getDecoder().decode(sources.getJSONObject(i).getString("data"));
                    String name = "source-" + (i + 1) + "." + format(bytes);
                    Files.write(job.resolve(name), bytes);
                    paths.put(workspace + "/" + name);
                }
            }
            String[] shape = Drawing.shape(args.optString("aspect"));
            String description = args.getString("prompt") + "\nOutput aspect ratio: " + (shape == null ? "1:1" : shape[1]) + ".";
            JSONObject parameters = obj("Prompt", description, "ImageName", key);
            if (paths.length() > 0) parameters.put("ImagePaths", paths);
            // The pre-hook fixes the tool arguments from the app. The post-hook records what the tool actually received.
            write(job.resolve("request.json"), obj("decision", "allow", "overwrite", parameters).toString());
            JSONObject hooks = obj("PreToolUse", hook("cat " + workspace + "/request.json"),
                "PostToolUse", hook("cat > " + workspace + "/receipt.json && echo '{}'"));
            write(job.resolve(".agents/hooks.json"), obj("gyeot-image", hooks).toString());
            write(job.resolve(".agents/agents/gyeot-image.md"), "---\nname: gyeot-image\ndescription: Create or edit one image\n"
                + "mainAgent: true\nsubagent: false\ninheritMcp: false\ncommandExecutionPolicy: off\nexcludeDefaultComponents: true\ntools:\n  - generate_image\n---\n"
                + "# Instructions\nUse only generate_image. Return after one call.\n");
            String prompt = "Call generate_image once using these tool arguments, then finish. ImagePaths are the exact photos to edit. "
                + "If editing is unavailable, report it without generating a substitute.\n" + parameters;
            String conversation = turn.run(workspace, prompt);
            guard.run();
            Path receipt = job.resolve("receipt.json");
            if (!Files.isRegularFile(receipt, LinkOption.NOFOLLOW_LINKS) || Files.size(receipt) > 1024 * 1024)
                throw new IOException("이미지 도구의 실행을 확인하지 못했어요. 설정 → Antigravity에서 CLI를 업데이트하고 계정의 이미지 사용 권한을 확인해 주세요.");
            JSONObject event = new JSONObject(new String(Files.readAllBytes(receipt), StandardCharsets.UTF_8));
            JSONObject call = event.getJSONObject("toolCall"), actual = call.getJSONObject("args");
            if (!"generate_image".equals(call.optString("name")) || !key.equals(actual.optString("ImageName"))
                || !event.isNull("error") && !event.optString("error").isBlank()) throw new IOException("Antigravity 이미지 도구가 작업을 마치지 못했어요. " + event.optString("error"));
            JSONArray used = actual.optJSONArray("ImagePaths");
            if ((used == null ? 0 : used.length()) != paths.length() || used != null && !used.toString().equals(paths.toString()))
                throw new IOException("Antigravity가 편집 원본을 받지 못했어요. CLI를 업데이트해 주세요.");
            String id = event.optString("conversationId");
            if (!id.matches("[A-Za-z0-9_-]{4,150}") || !conversation.isEmpty() && !conversation.equals(id))
                throw new IOException("그림이 이번 요청의 결과인지 확인하지 못했어요.");
            Path nativeDir = filesystem.resolve((AntigravityCli.HOME + "/.gemini/antigravity-cli/brain/" + id).substring(1));
            Path file = output(nativeDir, key);
            if (file == null) file = output(job, key);
            if (file == null) throw new IOException("Antigravity가 이번 요청의 이미지 파일을 반환하지 않았어요.");
            byte[] result = Files.readAllBytes(file);
            String format = format(result);
            guard.run();
            return obj("data", Base64.getEncoder().encodeToString(result), "format", format, "model", LABEL, "revised", "");
        } finally {
            // Do not follow links when removing this turn's temporary input copies.
            try (var paths = Files.walk(job)) {
                for (Path path : paths.sorted(Comparator.reverseOrder()).toArray(Path[]::new)) Files.deleteIfExists(path);
            } catch (IOException ignored) { }
        }
    }

    private static JSONArray hook(String command) {
        return new JSONArray().put(obj("matcher", "generate_image", "hooks",
            new JSONArray().put(obj("type", "command", "command", command, "timeout", 10))));
    }
    private static void write(Path file, String text) throws IOException { Files.write(file, text.getBytes(StandardCharsets.UTF_8)); }
    private static Path output(Path dir, String key) throws IOException {
        if (!Files.isDirectory(dir, LinkOption.NOFOLLOW_LINKS) || !dir.toRealPath().equals(dir.toAbsolutePath().normalize())) return null;
        try (var files = Files.newDirectoryStream(dir, key + "*")) {
            for (Path file : files) {
                if (file.getFileName().toString().matches(key + "(?:_[0-9]+)?\\.(?i:png|jpe?g|webp)")
                    && Files.isRegularFile(file, LinkOption.NOFOLLOW_LINKS) && Files.size(file) > 0 && Files.size(file) <= MAX_BYTES) return file;
            }
        }
        return null;
    }
    private static String format(byte[] bytes) throws IOException {
        if (bytes.length == 0 || bytes.length > MAX_BYTES) throw new IOException("이미지 파일의 크기를 확인해 주세요.");
        BitmapFactory.Options info = new BitmapFactory.Options();
        info.inJustDecodeBounds = true; BitmapFactory.decodeByteArray(bytes, 0, bytes.length, info);
        if (info.outWidth <= 0 || info.outHeight <= 0 || (long)info.outWidth * info.outHeight > 72_000_000L) throw new IOException("읽을 수 없는 이미지예요.");
        return switch (dev.jun.gyeot.core.FolderTools.sniff(bytes)) {
            case "jpg" -> "jpeg"; case "png" -> "png"; case "webp" -> "webp";
            default -> throw new IOException("PNG, JPEG, WebP 이미지를 사용해 주세요.");
        };
    }
}
