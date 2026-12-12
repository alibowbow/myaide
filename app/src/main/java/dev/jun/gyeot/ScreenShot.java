package dev.jun.gyeot;

import android.content.Context;
import android.os.Environment;
import android.os.Handler;
import android.os.Looper;
import java.io.File;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.function.Consumer;

/**
 * 화면 캡처 by voice (준, 2026-12-10: "음성조작으로 화면 캡쳐 할 수 있게해줘"): the phone's own screenshot, asked through 들퍼레
 * 폰 조작 (GLOBAL_ACTION_TAKE_SCREENSHOT: the same as power + volume down, with the phone's toolbar, sound and save place as it
 * has them), with the voice's bubble and model button out of the picture (RecordControl.forShot). Said only as far as it is
 * seen: with 모든 파일 access the new picture in the Screenshots folder is looked for, LOOK_MS; without it, that it was taken.
 * A screen that forbids capture (a bank app, a secure window) is taken by nothing: the phone says so itself, and no picture
 * shows up here either, which is said.
 */
final class ScreenShot {
    record Result(boolean ok, String line, String fix) {}
    static final long LOOK_MS = 3000;
    private static final Handler MAIN = new Handler(Looper.getMainLooper());
    /** Tests: where screenshots land (null: the phone's DCIM/Screenshots and Pictures/Screenshots, with 모든 파일 access). */
    static List<File> folders;

    private ScreenShot() {}

    /** Takes the screenshot and answers once seen (done on a thread of its own, or the main one when nothing is looked for). */
    static void take(Context context, Consumer<Result> done) {
        AppStore store = ((GyeotApp) context.getApplicationContext()).store();
        if (!PhoneService.connected() && PhoneService.keys == null) {
            store.phoneLog("✗ 화면 캡처 · 폰 조작(접근성)이 꺼져 있음");
            done.accept(new Result(false, "화면 캡처는 접근성에서 ‘" + dev.jun.gyeot.core.Brand.NAME + " 폰 조작’을 켜 주면 바로 할게.", "accessibility"));
            return;
        }
        long asked = System.currentTimeMillis();
        List<File> where = places();
        MAIN.post(() -> RecordControl.forShot(() -> {
            if (!PhoneService.key("screenshot")) {
                store.phoneLog("✗ 화면 캡처 · 휴대폰이 캡처 요청을 받지 않음");
                done.accept(new Result(false, "화면을 캡처하지 못했어.", ""));
                return;
            }
            if (where.isEmpty()) { store.phoneLog("✓ 화면 캡처 · 휴대폰 캡처를 눌렀음 (저장 폴더는 볼 수 없음)"); done.accept(new Result(true, "화면 캡처했어.", "")); return; }
            new Thread(() -> {
                File shot = look(where, asked);
                if (shot != null) {
                    store.phoneLog("✓ 화면 캡처 · " + shot.getParentFile().getName() + "/" + shot.getName());
                    done.accept(new Result(true, "화면 캡처해서 갤러리에 저장했어.", ""));
                } else {
                    store.phoneLog("· 화면 캡처 · 눌렀지만 " + LOOK_MS / 1000 + "초 안에 Screenshots에 새 사진이 없음 (캡처가 막힌 화면이거나 다른 곳에 저장)");
                    done.accept(new Result(true, "화면 캡처를 눌렀는데 저장된 사진은 아직 못 찾았어.", ""));
                }
            }, "screen-shot").start();
        }));
    }

    /** Where the phone keeps screenshots, when this app may look there. */
    private static List<File> places() {
        if (folders != null) return folders;
        List<File> out = new ArrayList<>();
        try {
            if (!Environment.isExternalStorageManager()) return out;
            out.add(new File(Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DCIM), "Screenshots"));
            out.add(new File(Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_PICTURES), "Screenshots"));
        } catch (RuntimeException unavailable) { out.clear(); }
        return out;
    }

    /** The newest picture made since the screenshot was asked for (a second of clock slack), looked for until LOOK_MS. */
    static File look(List<File> where, long asked) {
        long until = System.currentTimeMillis() + LOOK_MS;
        do {
            File best = null;
            for (File folder : where) {
                File[] files = folder.listFiles();
                if (files == null) continue;
                for (File f : files) {
                    String name = f.getName().toLowerCase(Locale.ROOT);
                    if (!f.isFile() || name.startsWith(".") || !(name.endsWith(".png") || name.endsWith(".jpg") || name.endsWith(".jpeg") || name.endsWith(".webp"))) continue;
                    if (f.lastModified() < asked - 1000) continue;
                    if (best == null || f.lastModified() > best.lastModified()) best = f;
                }
            }
            if (best != null) return best;
            try { Thread.sleep(250); } catch (InterruptedException stop) { Thread.currentThread().interrupt(); return null; }
        } while (System.currentTimeMillis() < until);
        return null;
    }
}
