package dev.jun.gyeot;

import android.os.Handler;
import android.os.Looper;

import java.util.concurrent.atomic.AtomicReference;
import java.util.function.Consumer;

import dev.jun.gyeot.core.TextFix;
import dev.jun.gyeot.core.WorkBook;

/**
 * 들퍼레 자판의 AI 문장 교정: 설정 → 들퍼레 자판의 'AI 교정 모델'(ScopedModels.keyboard, 처음엔 메인 대화의 선택; 생각 깊이를 안 골랐으면 낮게)로 한 번 묻는다(CaptionTranslator와 같은 길).
 * 준이 ✦를 눌렀을 때만, 그 글만 보낸다. 폰 기록에는 모델·글자 수·시간만 남긴다(글은 남기지 않음).
 */
final class KeyboardFix {
    private KeyboardFix() {}
    private static final Handler MAIN = new Handler(Looper.getMainLooper());

    /** 모델 이름(보일 이름): 없으면 null. */
    static String modelName(AppStore store) {
        try {
            ScopedModels models = ScopedModels.keyboard(store); String engine = models.engine();
            if (engine == null || engine.isBlank() || !store.ready(engine)) return null;
            String model = models.model(engine);
            return model == null || model.isBlank() ? WorkBook.author(engine) : new TeamRoster(store, models).label(engine, model);
        } catch (RuntimeException e) { return null; }
    }

    static void ask(AppStore store, String text, String kind, int level, AtomicReference<Runnable> cancel, Consumer<String> done, Consumer<String> failed) {
        Thread work = new Thread(() -> {
            long started = System.currentTimeMillis();
            try {
                ScopedModels models = ScopedModels.keyboard(store); String engine = models.engine();
                if (engine == null || engine.isBlank() || !store.ready(engine)) { MAIN.post(() -> failed.accept("설정 → 들퍼레 자판에서 교정 AI를 골라 주세요")); return; }
                String model = models.model(engine);
                // 고른 생각 깊이, 안 골랐으면 빠르게 낮음.
                String picked = models.effort(engine, model);
                String effort = new TeamRoster(store).profile(engine, model).normalize(picked == null || picked.isBlank() ? "low" : picked);
                String answer = TextFix.clean(FileAiOperationsUi.complete(store, FileAiOperationsUi.Connection.capture(store, engine), model, effort,
                    TextFix.instructions(kind, level), TextFix.input(text), () -> {}, cancel), text);
                long ms = System.currentTimeMillis() - started;
                store.phoneLog("들퍼레 자판 · AI " + (TextFix.PROMPT.equals(kind) ? "프롬프트 " : "교정 ") + level + "단계 · " + model + " · " + text.length() + "자 → " + answer.length() + "자 · " + ms + "ms");
                if (answer.isEmpty()) { MAIN.post(() -> failed.accept("교정 결과가 비어 있어요")); return; }
                MAIN.post(() -> done.accept(answer));
            } catch (Exception e) {
                String why = e.getMessage();
                try { store.phoneLog("들퍼레 자판 · AI 교정 못 함 · " + e.getClass().getSimpleName()); } catch (RuntimeException ignored) { }
                MAIN.post(() -> failed.accept("교정하지 못했어요" + (why == null || why.isBlank() ? "" : " · " + (why.length() > 80 ? why.substring(0, 80) + "…" : why))));
            }
        }, "keyboard-text-fix");
        work.setDaemon(true);
        work.start();
    }
}
