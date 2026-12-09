package dev.jun.gyeot;

import android.content.Intent;
import android.view.View;
import android.widget.EditText;
import dev.jun.gyeot.core.GitHubRepos;
import dev.jun.gyeot.core.WorkBook;
import java.util.List;
import org.json.JSONObject;
import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.annotation.Config;
import org.robolectric.shadows.ShadowDialog;
import static org.junit.Assert.*;
import static org.robolectric.Shadows.shadowOf;

@RunWith(RobolectricTestRunner.class)
@Config(sdk = 35, application = GyeotApp.class)
public class WorkRepoPickerTests {
    private GyeotApp app;
    private AppStore store;

    @Before public void setUp() {
        app = (GyeotApp) RuntimeEnvironment.getApplication();
        store = app.store();
    }

    private MainActivity openWork(String id) {
        Intent intent = new Intent().putExtra("tab", 3).putExtra("work", id);
        MainActivity work = Robolectric.buildActivity(MainActivity.class, intent).setup().get();
        PopupMenuTests.idle();
        return work;
    }

    private Ui.Sheet picker(MainActivity work, String current) {
        View chip = PopupMenuTests.described(work.getWindow().getDecorView(), "GitHub 저장소, 지금 " + current + ", 눌러서 바꾸기");
        assertNotNull(current, chip);
        assertTrue(chip.performClick());
        PopupMenuTests.idle();
        return (Ui.Sheet) ShadowDialog.getLatestDialog();
    }

    private Ui.ListRow row(View parent, String title) {
        Ui.ListRow row = (Ui.ListRow) PopupMenuTests.find(parent, v -> v.isShown() && v instanceof Ui.ListRow r && title.contentEquals(r.parts.title().getText()));
        assertNotNull(title, row);
        return row;
    }

    @Test public void disconnectedDraftCanOptOutBeforeThereIsADefaultAndSendOrdinaryWork() throws Exception {
        app.getSharedPreferences("secret", 0).edit().putString(SecretStore.NIM, "iv:sealed").commit();
        ScopedModels draft = new ScopedModels(store, "");
        draft.chooseEngine(WorkBook.NIM);
        MainActivity work = openWork("");
        Ui.Sheet sheet = picker(work, "저장소 없음");
        Ui.ListRow none = row(sheet.controls, "저장소 없이");
        assertTrue(none.isSelected());
        assertTrue(none.performClick());
        assertFalse(sheet.isShowing());

        store.settings.edit().putString("githubRepo", "team/default").commit();
        ScopedModels.draftFollowsDefault(store);
        assertEquals("", new ScopedModels(store, "").snapshot().getString(ScopedModels.REPO));
        View root = work.getWindow().getDecorView();
        EditText input = (EditText) PopupMenuTests.find(root, v -> v.isShown() && v instanceof EditText e
            && String.valueOf(e.getHint()).endsWith("새 일 맡기기"));
        assertNotNull(input);
        input.setText("회의 메모를 요약해 줘");
        PopupMenuTests.idle();
        View send = PopupMenuTests.described(root, "보내기");
        assertNotNull(send);
        assertTrue(send.performClick());
        Intent sent;
        do { sent = shadowOf(app).getNextStartedService(); } while (sent != null && !AssistantService.WORK_SEND.equals(sent.getAction()));
        assertNotNull("ordinary work reached the service", sent);
        assertEquals("", new JSONObject(sent.getStringExtra("modelSelection")).getString(ScopedModels.REPO));
        assertEquals("team/default", store.githubRepo());
    }

    @Test public void roomCanClearDuringSearchThenReopenAndReselectFromTheList() throws Exception {
        app.getSharedPreferences("secret", 0).edit().putString(SecretStore.GITHUB_CODE, "iv:sealed").commit();
        var repo = new GitHubRepos.Repo("team/project", false, false, false, "", "main", true);
        store.settings.edit().putString("githubRepo", repo.name()).putString("githubUser", "team")
            .putString(GitHubRepoList.CACHE, GitHubRepos.cache("team", System.currentTimeMillis(), List.of(repo)).toString()).commit();
        String id = PopupMenuTests.room("저장소 해제"), other = PopupMenuTests.room("다른 작업");
        JSONObject sentBeforeClear = new ScopedModels(store, id).snapshot();
        MainActivity work = openWork(id);
        Ui.Sheet sheet = picker(work, repo.name());
        EditText search = (EditText) PopupMenuTests.described(sheet.controls, "저장소 이름 검색");
        assertNotNull(search);
        search.setText("no-match");
        assertTrue(row(sheet.controls, "저장소 없이").performClick());
        PopupMenuTests.idle();
        assertEquals("", store.githubRepo(id));
        assertEquals(repo.name(), store.githubRepo(other));
        assertEquals(repo.name(), sentBeforeClear.getString(ScopedModels.REPO));
        assertNotNull(PopupMenuTests.text(work.getWindow().getDecorView(), "저장소 없음"));

        sheet = picker(openWork(id), "저장소 없음");
        assertTrue(row(sheet.controls, "저장소 없이").isSelected());
        assertTrue(row(sheet.body, repo.name()).performClick());
        assertEquals(repo.name(), store.githubRepo(id));
    }
}
