package dev.jun.gyeot;

import android.app.Activity;
import android.content.Intent;
import android.content.res.ColorStateList;
import android.net.Uri;
import android.view.View;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;
import dev.jun.gyeot.core.OpenAiApiModels;
import dev.jun.gyeot.core.OpenAiDecisions;
import dev.jun.gyeot.core.Prices;
import dev.jun.gyeot.core.Reasoning;
import dev.jun.gyeot.core.WorkBook;
import java.util.function.Consumer;
import org.json.JSONArray;
import org.json.JSONObject;

/**
 * 설정 → AI 연결 → OpenAI API (준: "구독으로 쓰는것과 api로 쓰는건 구분해줘", "제미나이 api와 안티그래비티 구분하듯이", "구독에 없는
 * 모델 위주로 gpt api모델 구성하자", "제대로 활용할 수 있게 디자인해줘"): GPT on an API key as its own AI (WorkBook.OPENAI,
 * store.openaiApi), apart from the ChatGPT sign-in as Gemini's key is from Antigravity. The page says, top to bottom: the key
 * (넣기, or 바꾸기 · 연결 해제), the models with their price and those the plan has too (OpenAiApiModels: the API's own first), the
 * default model and its level, what the key is for (any chat's model line, 작업창's code execution the plan refuses, 음성조작's
 * GPT 디시전; never taken on its own), and what it cost as the app counted it with the way to OpenAI's billing and limits.
 */
final class OpenAiApiUi {
    static final String KEYS = "https://platform.openai.com/api-keys";
    static final String BILLING = "https://platform.openai.com/settings/organization/billing/overview";
    static final String LIMITS = "https://platform.openai.com/settings/organization/limits";
    /** Whether the plan's models are open on the page (until the app closes). */
    private static boolean sharedOpen;
    /** The last spending line read off the main thread, shown at once when the page is drawn again. */
    private static volatile String spendSeen = "";

    private final Activity activity; private final Ui ui; private final AppStore store; private final Runnable redraw; private final Consumer<String> openPage;
    OpenAiApiUi(Activity activity, Ui ui, AppStore store, Runnable redraw, Consumer<String> openPage) {
        this.activity = activity; this.ui = ui; this.store = store; this.redraw = redraw; this.openPage = openPage;
    }

    /** What the page shows; MainActivity draws it again only when this changes, so a sheet or a scroll is not lost. */
    static String fingerprint(AppStore store) {
        OpenAiAccount a = store.openaiApi;
        String model = a.model();
        return a.connected() + "\u0000" + a.keyShown() + a.keyBusy + "\u0000" + a.notice + "\u0000" + a.modelsStatus() + "\u0000" + model + "\u0000"
            + (model.isBlank() ? "" : a.reasoningEffort(model)) + "\u0000" + new TeamRoster(store).catalog(WorkBook.OPENAI) + "\u0000" + sharedOpen;
    }

    LinearLayout page() {
        LinearLayout page = ui.column();
        OpenAiAccount a = store.openaiApi;
        boolean on = a.connected();
        page.addView(ui.statusCard(R.drawable.ic_key, Ui.MINT, a.keyBusy ? "키를 확인하는 중…" : on ? "연결됨" : "연결 안 됨",
            on ? "API 키 " + a.keyShown() + " · 요금은 OpenAI Platform 계정" : "GPT를 API 키로 써요 · ChatGPT 구독과 따로예요", null));
        if (!a.notice.isBlank()) {
            boolean bad = a.notice.startsWith("OpenAI가") || a.notice.contains("못");
            TextView notice = ui.label(a.notice, 13, bad && !a.keyBusy ? Ui.ERROR : Ui.TEXT); notice.setPadding(ui.dp(16), ui.dp(10), ui.dp(16), 0); page.addView(notice);
        }
        if (!on) {
            page.addView(ui.sectionHeader("API 키"));
            page.addView(ui.button("API 키 넣기", true, () -> keySheet(activity, ui, store)));
            TextView get = ui.quietRow("키가 없나요? OpenAI Platform에서 만들어요 ›", () -> open(activity, KEYS));
            get.setPadding(ui.dp(16), ui.dp(4), ui.dp(16), 0); page.addView(get);
            page.addView(ui.footer("ChatGPT 구독 로그인과 따로 쓰는 AI예요(Gemini API 키와 Antigravity가 따로이듯). 구독에 없는 모델, 작업창 코드 실행, 음성조작의 GPT 디시전을 이 키로 해요. 요금은 OpenAI Platform 계정으로 나가고, 고른 곳에서만 써요."));
        } else {
            models(page, a);
            uses(page);
            spending(page);
            page.addView(ui.sectionHeader("API 키"));
            LinearLayout key = ui.group();
            ui.addRow(key, ui.listRow(0, 0, "키 바꾸기", "OpenAI에 확인되면 새 키로 바꿔요", ui.chevron(), () -> keySheet(activity, ui, store)), false);
            ui.addRow(key, ui.listRow(0, 0, "모델 목록 새로고침", "이 키로 쓸 수 있는 모델을 다시 받아요", null, a::refreshModelsAsync), false);
            page.addView(key);
            LinearLayout off = ui.group();
            ui.addRow(off, ui.dangerRow("연결 해제", "이 기기의 OpenAI API 키를 지워요", () -> Ui.dialog(activity).setTitle("이 기기의 OpenAI API 키를 지울까요?")
                .setMessage("ChatGPT 구독 로그인은 그대로예요. OpenAI API를 고른 대화는 다음 질문부터 연결이 없다고 말하고, 음성조작이 GPT 디시전이면 무료 AI가 판단해요.")
                .setNegativeButton("취소", null).setPositiveButton("지우기", (d, w) -> { a.disconnect(); redraw.run(); }).show()), false);
            LinearLayout.LayoutParams gap = new LinearLayout.LayoutParams(-1, -2); gap.topMargin = ui.dp(16); page.addView(off, gap);
        }
        page.addView(ui.footer("키는 이 기기에만 암호화해 두고(백업에 넣지 않아요) api.openai.com에만 보내요."));
        return page;
    }

    /** 모델: the API's own first, each with its price; the plan's behind one row; the default one checked, then its level. */
    private void models(LinearLayout page, OpenAiAccount a) {
        a.refreshModelsIfDue();
        JSONArray list = new TeamRoster(store).catalog(WorkBook.OPENAI);
        int only = OpenAiApiModels.apiOnly(list), shared = list.length() - only;
        page.addView(ui.sectionHeader("모델"));
        String chosen = a.model();
        if (list.length() > 0) {
            LinearLayout group = ui.group();
            for (int i = 0; i < list.length(); i++) {
                JSONObject m = list.optJSONObject(i); if (m == null) continue;
                if (m.optBoolean("inPlan") && !sharedOpen) continue;
                ui.addRow(group, modelRow(a, m, m.optString("id").equals(chosen)), false);
            }
            if (shared > 0) ui.addRow(group, ui.listRow(0, 0, sharedOpen ? "ChatGPT 구독에 있는 모델 접기" : "ChatGPT 구독에 있는 모델 " + shared + "개",
                sharedOpen ? "" : "ChatGPT 구독으로 쓰면 무료 · 이 키로는 코드 실행이 돼요", null, () -> { sharedOpen = !sharedOpen; redraw.run(); }), false);
            page.addView(group);
        }
        String status = a.modelsStatus();
        if (list.length() == 0) page.addView(ui.footer(OpenAiAccount.MODELS_FRESH.equals(status) ? "이 키로 쓸 수 있는 모델이 없어요." : "모델 목록이 아직 없어요 · 아래 ‘모델 목록 새로고침’을 눌러 주세요."));
        if (!OpenAiAccount.MODELS_FRESH.equals(status) && list.length() > 0) page.addView(ui.footer(status));
        page.addView(ui.footer(orderNote(store, list)));
        if (!chosen.isBlank() && list.length() > 0) {
            Reasoning.Profile profile = a.reasoningProfile(chosen);
            String[] efforts = profile.values();
            if (efforts.length > 1) {
                int selected = 0; String effort = a.reasoningEffort(chosen);
                for (int i = 0; i < efforts.length; i++) if (efforts[i].equals(effort)) selected = i;
                LinearLayout level = ui.group();
                ui.addRow(level, ui.choiceRow("생각 깊이", "생각 깊이", "고른 모델의 기본 · 높을수록 깊게 생각하지만 느리고 요금이 늘어요", profile.gptLabels(), selected,
                    position -> a.reasoningEffort(chosen, efforts[position])), false);
                LinearLayout.LayoutParams gap = new LinearLayout.LayoutParams(-1, -2); gap.topMargin = ui.dp(10); page.addView(level, gap);
            }
        }
    }
    /** One model: its name, its price (and that the plan has it), checked when it is the default; a tap makes it the default. */
    private LinearLayout modelRow(OpenAiAccount a, JSONObject m, boolean on) {
        String id = m.optString("id"), name = m.optString("name");
        if (name.isBlank() || name.equals(id)) name = OpenAiApiModels.name(id);
        ImageView check = new ImageView(activity); check.setImageResource(R.drawable.ic_check); check.setImageTintList(ColorStateList.valueOf(Ui.ACCENT));
        check.setVisibility(on ? View.VISIBLE : View.INVISIBLE); check.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
        LinearLayout row = ui.listRow(0, 0, name, MainActivity.apiModelLine(m), check, () -> { if (!id.equals(a.model())) a.model(id); });
        row.setContentDescription(name + ", " + MainActivity.apiModelLine(m) + (on ? ", 기본 모델" : ""));
        return row;
    }
    /** What the list's order means: the plan's models after the API's own. */
    static String orderNote(AppStore store, JSONArray list) {
        int only = OpenAiApiModels.apiOnly(list);
        String base = "체크한 모델은 대화창에서 OpenAI API를 처음 고를 때의 기본이에요(대화마다 모델 줄에서 바꿔요).";
        if (!store.openai.connected() || list.length() == 0) return base + " 가격은 100만 토큰당 입력/출력이에요.";
        return (only > 0 ? "ChatGPT 구독에 없는 모델 " + only + "개가 먼저예요. " : "") + base + " 가격은 100만 토큰당 입력/출력이에요.";
    }

    /** 이 키로 하는 것: where the key is used, and that it is used nowhere by itself. */
    private void uses(LinearLayout page) {
        page.addView(ui.sectionHeader("이 키로 하는 것"));
        LinearLayout group = ui.group();
        ui.addRow(group, ui.listRow(R.drawable.ic_sparkle, Ui.MINT, "대화창에서 고르기", "메인 대화·작업창·퍼레·브라우저 … 입력창 아래 모델 줄 → OpenAI API", null, null), false);
        ui.addRow(group, ui.listRow(R.drawable.ic_file, Ui.INDIGO, "작업창 코드 실행", "구독이 거절하는 코드 실행(파일 만들기)을 이 키로 해요", null, null), false);
        Prices.Price decision = Prices.of(OpenAiDecisions.MODEL);
        ui.addRow(group, ui.listRow(R.drawable.ic_mic, Ui.ORANGE, OpenAiDecisions.LABEL, "음성 대화 · 조작 → 폰 조작 디시전 · 음성조작 모델" + (decision == null ? "" : " · 100만 토큰 입력 $" + Prices.money(decision.input())),
            ui.chevron(), () -> openPage.accept("control")), false);
        // OpenAI's voice models, each where it belongs (core/OpenAiVoice; 준: "이런걸 해당기능에서 선택할 수는 없어?", "Api").
        ui.addRow(group, ui.listRow(R.drawable.ic_wave, Ui.ORANGE, "GPT 실시간 음성", "음성 대화 · 조작 → GPT 음성 → 연결: OpenAI API 키 · gpt-realtime-2.1 / mini",
            ui.chevron(), () -> openPage.accept("voice")), false);
        ui.addRow(group, ui.listRow(R.drawable.ic_wave, Ui.ORANGE, "GPT 통역", "통역 · 받아쓰기 → 통역 엔진 → GPT Realtime Translate", ui.chevron(), () -> openPage.accept("interpret")), false);
        ui.addRow(group, ui.listRow(R.drawable.ic_mic, Ui.ORANGE, "GPT Transcribe 받아쓰기", "음성 대화 · 조작 → 음성조작 모드 → 받아쓰기 → GPT Transcribe", ui.chevron(), () -> openPage.accept("control")), false);
        page.addView(group);
        page.addView(ui.footer("저절로 쓰지 않아요: 한도에 닿아 넘겨받는 작업, 자동 팀, 다른 AI 대신 답하기에는 넣지 않고 고른 곳에서만 써요. 음성 모델은 분·초 단위로 요금이 매겨져 아래 어림에는 들지 않아요(OpenAI 사용량에서 보세요). GPT-Live(gpt-live-1.1)는 아직 ChatGPT 구독 연결에서만 써요."));
    }

    /** 요금: the last 30 days as the app counted them (read off the main thread), and OpenAI's own pages. */
    private void spending(LinearLayout page) {
        page.addView(ui.sectionHeader("요금"));
        TextView spend = ui.label(spendSeen.isBlank() ? "최근 30일 요금을 세는 중…" : spendSeen, 15, Ui.TEXT);
        spend.setPadding(ui.dp(16), ui.dp(4), ui.dp(16), ui.dp(8)); page.addView(spend);
        Thread count = new Thread(() -> {
            String line;
            try { line = UsageUi.apiSpend(store.usage.tokens(System.currentTimeMillis() - UsageUi.MONTH_MS)); }
            catch (RuntimeException unreadable) { line = "최근 30일 요금을 읽지 못했어요"; }
            spendSeen = line; String shown = line;
            activity.runOnUiThread(() -> spend.setText(shown));
        }, "gyeot-openai-spend");
        count.setDaemon(true); count.start();
        LinearLayout group = ui.group();
        ui.addRow(group, ui.listRow(0, 0, "사용량 · 남은 한도", "모델·화면별로 센 토큰과 예상 비용", ui.chevron(), () -> openPage.accept("usage")), false);
        ui.addRow(group, ui.listRow(0, 0, "OpenAI 결제·크레딧", "남은 크레딧과 실제 청구 · OpenAI Platform", ui.chevron(), () -> open(activity, BILLING)), false);
        ui.addRow(group, ui.listRow(0, 0, "사용 한도 정하기", "한 달에 쓸 금액을 정해 두면 그 넘어선 요청은 OpenAI가 거절해요", ui.chevron(), () -> open(activity, LIMITS)), false);
        page.addView(group);
        page.addView(ui.footer("앱이 센 토큰에 공개 가격을 곱한 어림이에요. 실제 청구와 남은 크레딧은 OpenAI Platform에서만 보여요(API 키로는 읽을 수 없어요). 무료 크레딧이 끝난 뒤 돈이 나가지 않게 사용 한도를 정해 두세요."));
    }

    /** The key's sheet: typed here only, checked with OpenAI (its model list, no charge), then kept (OpenAiAccount.saveKey). */
    static void keySheet(Activity activity, Ui ui, AppStore store) {
        OpenAiAccount a = store.openaiApi;
        Ui.Sheet sheet = ui.secretSheet(a.connected() ? "OpenAI API 키 바꾸기" : "OpenAI API 키", "ChatGPT 구독과 따로 · 이 기기에 암호화해 보관해요", "sk-로 시작하는 OpenAI API 키", 300, "저장", (s, field) -> {
            if (a.keyBusy) return;
            try { a.saveKey(field.getText().toString()); }
            catch (Exception e) { field.setError(e.getMessage() == null ? "API 키를 저장하지 못했어요." : e.getMessage()); return; }
            s.dismiss();
        });
        sheet.body.addView(ui.label("저장하기 전에 OpenAI에 모델 목록을 한 번 읽어 키를 확인해요(요금 없음). 요금은 OpenAI Platform 계정으로 나가요.", 12, Ui.MUTED));
        sheet.body.addView(ui.actions(ui.chip("OpenAI에서 키 만들기", () -> open(activity, KEYS))));
        sheet.show();
    }
    private static void open(Activity activity, String url) {
        try { activity.startActivity(new Intent(Intent.ACTION_VIEW, Uri.parse(url))); } catch (Exception none) { /* no browser */ }
    }
}
