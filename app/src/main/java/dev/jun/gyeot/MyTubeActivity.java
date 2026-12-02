package dev.jun.gyeot;

import android.app.Activity;
import android.app.Dialog;
import android.content.Intent;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.Insets;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.text.TextUtils;
import android.util.LruCache;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.view.WindowInsets;
import android.widget.Button;
import android.widget.EditText;
import android.widget.HorizontalScrollView;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;
import dev.jun.gyeot.core.MyTube;
import dev.jun.gyeot.core.VideoChat;
import dev.jun.gyeot.core.MyTubeBook;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.atomic.AtomicReference;
import org.mozilla.geckoview.GeckoView;
import static dev.jun.gyeot.Ui.*;

/**
 * 마이튜브: YouTube without its algorithm. Feeds the user keeps (videos like a channel or on a topic, only recent news,
 * songs to their taste), each chosen by their AI from YouTube's own pages (MyTubeClient), shown with a frame from the
 * middle of the video instead of its thumbnail and a line on why it was chosen. A tap plays the feed from there in the
 * player above (MyTubePlayer: the app's browser engine, so a YouTube sign-in, Premium included, is its own); likes and
 * 안 볼래요 steer the next choice. The feeds, the choices and the taste stay on this phone.
 */
public final class MyTubeActivity extends Activity implements MyTubeChat.Actions {
    static final String PLAY = "mytube_play";
    /** A feed a voice request asked to play (its name, or news / music), taken when the screen shows. */
    static volatile String requested;
    static void ask(String feedOrKind) { requested = feedOrKind == null || feedOrKind.isBlank() ? null : feedOrKind.strip(); }
    /** Words to search YouTube for, the first video then played (a 나의학교 teacher's mytube_play). */
    static volatile String searchAndPlay;
    /** 나의학교's teacher (TeacherTools): 마이튜브 brought up, YouTube searched for the words and the first video played. */
    static void play(android.content.Context c, String words) {
        if (words == null || words.isBlank()) return;
        searchAndPlay = words.strip();
        new android.os.Handler(android.os.Looper.getMainLooper()).post(() -> {
            try { c.startActivity(new Intent(c, MyTubeActivity.class).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_REORDER_TO_FRONT | Intent.FLAG_ACTIVITY_SINGLE_TOP)); }
            catch (RuntimeException none) { searchAndPlay = null; }
        });
    }
    /** The 마이튜브 screen in front, for 음성 대화's functions (VoiceTargets.mytube); null when none. */
    private static java.lang.ref.WeakReference<MyTubeActivity> front = new java.lang.ref.WeakReference<>(null);
    static MyTubeActivity front() { MyTubeActivity a = front.get(); return a == null || a.isDestroyed() ? null : a; }
    /** 마이튜브 AI: its conversation card, composer and voice bar. */
    private MyTubeChat chat;

    private final Handler main = new Handler(Looper.getMainLooper());
    private final ExecutorService work = Executors.newFixedThreadPool(3);
    /**
     * The 저장 목록s' own line: their small file changes and look-ups (a list's menu, 목록 지우기's question, every change), one at a
     * time in the order asked, never behind the network. They went through work, whose three threads the phone fills for seconds
     * or minutes with the list's pictures (each render asks for them again), a feed being chosen by the AI, a 라이브만 보기 check
     * and an MP3: a chip held showed nothing, 지우기 changed nothing on the screen, and leaving the screen meanwhile dropped the
     * delete (work.shutdownNow), so the list stayed (준: "마이튜브 저장목록 지우는게 안돼"). Robolectric's network answered at once,
     * so the tests passed (MyTubeListDeleteTests holds the network as the phone does). 저장 writes here too (its AI choice alone
     * waits on work). Never closed: a change asked for is finished even when the screen closes right after, also one that only
     * arrives then (a 저장 whose AI choice ends after the screen); its one thread ends by itself when idle.
     */
    private final ExecutorService edits = new java.util.concurrent.ThreadPoolExecutor(0, 1, 10, java.util.concurrent.TimeUnit.SECONDS,
        new java.util.concurrent.LinkedBlockingQueue<>(), r -> new Thread(r, "mytube-lists"));
    private final List<Dialog> dialogs = new ArrayList<>();
    private static final LruCache<String, Bitmap> FRAMES = new LruCache<>(80);
    private Ui ui; private MyTubeBook book; private MyTubePlayer player; private AppStore store;
    private MainNavigation navigation; private LinearLayout root, playerCard, list, chips, savedChips, content; private GeckoView screen;
    /** 새로 고르기 (라이브 확인 on a live 저장 목록) and 피드 편집 (목록 편집): their words follow what is shown. */
    private Button refreshChip, editChip;
    private TextView nowTitle, nowLine, header, about, when; private ShimmerText statusLine; private View feedActions;
    /** The screen's two parts: the video with its play buttons, pinned on top across the full width, and the list scrolling under it. */
    private LinearLayout body, videoPane, searchBar, listPane, controlsRow; private ScrollView scroll;
    /** 유튜브 검색 folded into a magnifier (on the 추천 row) until it is wanted. */
    private View lensButton, foldButton;
    /** 나란히 보기: the room under the video (what plays, the search box, the 추천 · 저장 rows), scrolling when short; the two rows as one block. */
    private LinearLayout underVideo, feedRows; private ScrollView underScroll;
    /**
     * 보기: 가로 꽉 (the video across the width, the list under it), 나란히 (a wide screen: the video on the left, the list on the
     * right; a Short always so) or 전체화면 (the video alone). The video sits on a stage, with the way out of 전체화면 on it.
     */
    static final String VIEW = "mytubeView";
    private String viewMode = "wide", lastView = "wide", arranged = ""; private android.widget.FrameLayout stage; private View exitFull, sideToggle, gripView;
    /** The keyboard is up (and how tall): while the search box is typed in, the video shrinks so the box stays in sight over it. */
    private boolean keyboardUp; private int keyboardHeight; private boolean typing;
    /** Under the video, one capsule: 이전 · 10초 뒤로 · 5초 뒤로 · 재생 · 5초 앞으로 · 10초 앞으로 · 다음; 끝내기 beside it (on a YouTube page, ← 목록으로). */
    private ImageView previous, toggle, next; private View transport, backChip; private Ui.Dial endDial;
    private Button heart, skipChip, speedChip, qualityChip, captureChip, mp3Chip, summaryChip, saveChip; private int videoHeight;
    /** What a search or a channel lists (videos · shorts · live), and whether by views; the channel shown, when one is. */
    private String listKind = "videos"; private boolean byViews; private MyTube.Channel shownChannel; private LinearLayout listTools;
    /** 크기 조절: the video's height as a share of the screen's, chosen by dragging the bar under the controls (0: fitted). */
    static final String VIDEO_SIZE = "mytubeVideoSize";
    /** A Short's own size (0 작게, 1 보통: as tall as the room, 2 크게), apart from a video's: the size bar does not suit a Short. */
    static final String SHORTS_SIZE = "mytubeShortsSize";
    private int shortsSize = 1; private LinearLayout shortsSizer;
    private float sizeRatio, dragFrom; private int dragHeight; private boolean dragging; private TextView sizeToggle;
    /** 직접 검색: the words searched (null when the feeds show), what YouTube found, and the box itself. */
    private String searched; private List<MyTube.Video> found = List.of(); private EditText searchBox; private View searchActions; private Button searchPlayAll;
    /** A search on its way (its results show in place, with the line that it is looking); the newest search wins. */
    private boolean searching; private int searchTicket;
    /** The channels the words name (shown above the videos found); a channel opened shows its newest videos. */
    private List<MyTube.Channel> foundChannels = List.of();
    /** 라이브 채널: saved channels, one tap each to their broadcast on air now. */
    private LinearLayout liveChannels; private View liveScroll;
    /** 내용 정리 made in this run, by video. */
    /** 이 영상에 대해 물어보세요: the panel that takes the list's place while it is open. */
    private VideoAskPanel askPanel;
    private String feedId; private boolean destroyed;
    /** The video whose 저장 목록 is known (savedWhere: the list it is in, null for none), looked up off the main thread as it starts. */
    private String savedFor; private MyTube.Feed savedWhere;
    /** Older shapes made today's once, as the screen opens (migrate). */
    private boolean migrated;
    /**
     * Feeds being chosen or checked now, each with its own stop and its own status line: one feed's AI choosing no longer blocks
     * another's 라이브 확인, and a 저장 목록 no longer shows another feed's "AI가 검색어를 고르는 중" (준: "이건 저장리스트인데 ai검색이 돌아가",
     * "오션의 증시 라이브가 목록에 안 떠": its check never ran while 최신 AI 뉴스 was being chosen). Main thread.
     */
    private final java.util.Map<String, AtomicReference<Runnable>> feedJobs = new java.util.HashMap<>();
    private final java.util.Map<String, String> feedStatus = new java.util.HashMap<>();
    private boolean refreshing(MyTube.Feed f) { return f != null && feedJobs.containsKey(f.id()); }
    private final AtomicReference<Runnable> cancel = new AtomicReference<>();
    private final Runnable playerChanged = () -> main.post(this::showPlayer);

    private void noTransition() { if (android.os.Build.VERSION.SDK_INT >= 34) { overrideActivityTransition(OVERRIDE_TRANSITION_OPEN, 0, 0); overrideActivityTransition(OVERRIDE_TRANSITION_CLOSE, 0, 0); } else overridePendingTransition(0, 0); }
    @Override public void finish() { super.finish(); noTransition(); }
    @Override public void onCreate(Bundle state) {
        super.onCreate(state); noTransition();
        ui = new Ui(this); store = ((GyeotApp) getApplication()).store(); book = MyTubeClient.book(this); player = MyTubePlayer.get(this);
        feedId = state != null ? state.getString("feed") : store.settings.getString("mytubeFeed", null);
        root = ui.column(); root.setBackgroundColor(BG);
        // The video stays in sight while the list scrolls: edge to edge on top (phone or unfolded), its play buttons under it.
        body = ui.column();
        videoPane = ui.column(); videoPane.setVisibility(View.GONE); videoPane.setBackgroundColor(BG);
        searchBar = ui.row(); searchBar.setGravity(Gravity.CENTER_VERTICAL); searchBar.setBackgroundColor(BG); searchBar.setPadding(ui.dp(12), ui.dp(6), ui.dp(12), ui.dp(6));
        scroll = new ScrollView(this); scroll.setFillViewport(true);
        content = ui.column(); content.setPadding(ui.dp(16), ui.dp(4), ui.dp(16), ui.dp(24));
        scroll.addView(content);
        listPane = ui.column(); listPane.addView(searchBar, new LinearLayout.LayoutParams(-1, -2)); listPane.addView(scroll, new LinearLayout.LayoutParams(-1, 0, 1));
        body.addView(videoPane, new LinearLayout.LayoutParams(-1, -2)); body.addView(listPane, new LinearLayout.LayoutParams(-1, 0, 1));
        askPanel = new VideoAskPanel(this, ui, store, work, main, new VideoAskPanel.Host() {
            @Override public MyTubePlayer player() { return player; }
            @Override public void closed() { arranged = ""; showPlayer(); }
            @Override public boolean gone() { return destroyed; }
            @Override public void prepareAudio(Runnable then) { MyTubeActivity.this.prepareAudio("Groq Whisper로 받아 적기", then); }
        });
        body.addView(askPanel.view, new LinearLayout.LayoutParams(-1, 0, 1));
        // The room changed (the composer, the keyboard, turning the phone): a dragged size is kept within it again.
        body.addOnLayoutChangeListener((v, l, t, r, b, ol, ot, or, ob) -> { if (b - t != ob - ot && sizeRatio > 0f && !dragging) main.post(this::showPlayer); });
        root.addView(body, new LinearLayout.LayoutParams(-1, 0, 1));
        root.post(() -> {
            // Under the page: 음성 대화's bar while it talks, else the composer.
            LinearLayout.LayoutParams barAt = new LinearLayout.LayoutParams(-1, -2); barAt.setMargins(ui.dp(12), ui.dp(4), ui.dp(12), ui.dp(6));
            // The conversation sits right over the composer it belongs to (never up among the feeds).
            LinearLayout.LayoutParams talkAt = new LinearLayout.LayoutParams(-1, -2); talkAt.setMargins(ui.dp(12), ui.dp(4), ui.dp(12), 0);
            root.addView(chat.panel, talkAt);
            root.addView(chat.voice.bar(), barAt);
            chat.composer.setBackgroundColor(BG); root.addView(chat.composer, new LinearLayout.LayoutParams(-1, -2));
        });
        root.setOnApplyWindowInsetsListener((v, insets) -> {
            Insets bars = insets.getInsets(WindowInsets.Type.systemBars() | WindowInsets.Type.displayCutout()), keys = insets.getInsets(WindowInsets.Type.ime());
            v.setPadding(bars.left, bars.top, bars.right, Math.max(bars.bottom, keys.bottom));
            keyboard(v);
            return insets;
        });
        // A window that resizes for the keyboard takes its inset before the root sees it: ask the window on each layout too.
        root.getViewTreeObserver().addOnGlobalLayoutListener(() -> keyboard(root));
        root.setFocusableInTouchMode(true);
        // 직접 검색: words search YouTube; a YouTube link (watch, Shorts, youtu.be …) opens that very video.
        searchBox = ui.searchField(ui.input("유튜브 검색 · 영상 주소를 붙여넣어도 돼요", 1, 500));
        searchBox.setImeOptions(android.view.inputmethod.EditorInfo.IME_ACTION_SEARCH);
        searchBox.setInputType(android.text.InputType.TYPE_CLASS_TEXT | android.text.InputType.TYPE_TEXT_VARIATION_URI);
        searchBox.setOnEditorActionListener((v, action, event) -> { if (action == android.view.inputmethod.EditorInfo.IME_ACTION_SEARCH || event != null && event.getKeyCode() == android.view.KeyEvent.KEYCODE_ENTER) { search(searchBox.getText().toString()); return true; } return false; });
        searchBox.setContentDescription("유튜브 검색. 영상 주소를 붙여넣으면 그 영상을 바로 틀어요");
        // Slim and round, pinned between the video and the lists: search is always at hand, whatever the list shows.
        searchBox.setTextSize(14); searchBox.setMinHeight(ui.dp(40)); searchBox.setMinimumHeight(ui.dp(40)); searchBox.setPadding(ui.dp(14), ui.dp(8), ui.dp(14), ui.dp(8));
        android.graphics.drawable.StateListDrawable pill = new android.graphics.drawable.StateListDrawable();
        android.graphics.drawable.GradientDrawable focused = ui.shape(CARD, PILL); focused.setStroke(ui.dp(1), ACCENT);
        pill.addState(new int[]{android.R.attr.state_focused}, focused); pill.addState(new int[]{}, ui.shape(FILL, PILL)); searchBox.setBackground(pill);
        android.graphics.drawable.Drawable lens = searchBox.getCompoundDrawablesRelative()[0]; if (lens != null) lens.setBounds(0, 0, ui.dp(17), ui.dp(17));
        searchBox.setCompoundDrawablePadding(ui.dp(8));
        searchBar.addView(searchBox, new LinearLayout.LayoutParams(0, -2, 1));
        // 검색 button: not every keyboard shows a search key.
        ImageView go = ui.quietIcon(R.drawable.ic_search, "검색", () -> search(searchBox.getText().toString()));
        go.setImageTintList(android.content.res.ColorStateList.valueOf(ON_ACCENT)); go.setBackground(ui.shape(ACCENT, PILL)); go.setPadding(ui.dp(9), ui.dp(9), ui.dp(9), ui.dp(9));
        LinearLayout.LayoutParams goAt = new LinearLayout.LayoutParams(ui.dp(38), ui.dp(38)); goAt.leftMargin = ui.dp(6); searchBar.addView(go, goAt);
        // ✕ folds the box back into the magnifier.
        foldButton = ui.bareIcon(R.drawable.ic_close, MUTED, "검색창 닫기", () -> foldSearch(true));
        searchBar.addView(foldButton, new LinearLayout.LayoutParams(ui.dp(40), ui.dp(40)));
        // While a video plays it folds into the magnifier at the end of the 추천 row; with none it stays open (searchLooks).
        searchBox.setOnFocusChangeListener((v, hasFocus) -> { if (!hasFocus && searchBox.getText().toString().isBlank()) foldSearch(false); main.post(this::showPlayer); });
        // Its own search button and the keyboard's search key both search (the composer is out of the way meanwhile).
        // 라이브 채널: the channels saved from a search, each straight to its live broadcast.
        liveChannels = ui.row(); HorizontalScrollView liveRow = new HorizontalScrollView(this); liveRow.setHorizontalScrollBarEnabled(false); liveRow.addView(liveChannels); liveScroll = liveRow;
        LinearLayout.LayoutParams liveGap = new LinearLayout.LayoutParams(-1, -2); liveGap.bottomMargin = ui.dp(8); content.addView(liveRow, liveGap);
        // 마이튜브 AI: say what to watch or do (typed below, or spoken with 음성 대화).
        chat = new MyTubeChat(this, ui, store, book, work, main, this);
        buildPlayer(content);
        // Two rows: 추천, the feeds the AI fills; 저장, the lists of what the user saved (never replaced). One block, which
        // 나란히 보기 sets under the video (arrange).
        feedRows = ui.column();
        chips = ui.row(); chips.setGravity(Gravity.CENTER_VERTICAL); HorizontalScrollView chipScroll = new HorizontalScrollView(this); chipScroll.setHorizontalScrollBarEnabled(false); chipScroll.addView(chips);
        // The 추천 row, with the magnifier at its end: a tap opens the search box on its own line (openSearch).
        LinearLayout recommendLine = ui.row(); recommendLine.setGravity(Gravity.CENTER_VERTICAL);
        recommendLine.addView(chipScroll, new LinearLayout.LayoutParams(0, -2, 1));
        // The same round accent button as the search box's own (검색), so it is as easy to find and tap.
        ImageView opener = ui.quietIcon(R.drawable.ic_search, "유튜브 검색 열기", this::openSearch);
        opener.setImageTintList(android.content.res.ColorStateList.valueOf(ON_ACCENT)); opener.setBackground(ui.shape(ACCENT, PILL)); opener.setPadding(ui.dp(9), ui.dp(9), ui.dp(9), ui.dp(9));
        lensButton = opener;
        LinearLayout.LayoutParams lensAt = new LinearLayout.LayoutParams(ui.dp(38), ui.dp(38)); lensAt.leftMargin = ui.dp(6); lensAt.rightMargin = ui.dp(4); recommendLine.addView(lensButton, lensAt);
        // The three lines (the video's buttons, 추천, 저장) close together: the chips' own height keeps them apart.
        LinearLayout.LayoutParams chipGap = new LinearLayout.LayoutParams(-1, -2); feedRows.addView(recommendLine, chipGap);
        savedChips = ui.row(); savedChips.setGravity(Gravity.CENTER_VERTICAL); HorizontalScrollView savedScroll = new HorizontalScrollView(this); savedScroll.setHorizontalScrollBarEnabled(false); savedScroll.addView(savedChips);
        LinearLayout.LayoutParams savedGap = new LinearLayout.LayoutParams(-1, -2); savedGap.topMargin = ui.dp(-4); feedRows.addView(savedScroll, savedGap);
        content.addView(feedRows, new LinearLayout.LayoutParams(-1, -2));
        header = ui.title("", 17); header.setPadding(0, ui.dp(12), 0, 0); content.addView(header);
        about = ui.label("", 13, MUTED); about.setPadding(0, ui.dp(2), 0, 0); content.addView(about);
        when = ui.label("", 12, MUTED); when.setPadding(0, ui.dp(2), 0, 0); content.addView(when);
        refreshChip = withIcon(ui.smallChip("새로 고르기", this::refresh), R.drawable.ic_refresh);
        editChip = ui.smallChip("피드 편집", () -> { MyTube.Feed f = feed(); if (f != null) { if (f.saved()) listMenu(f, editChip); else editFeed(f); } });
        feedActions = ui.actions(refreshChip, withIcon(ui.smallChip("모두 재생", () -> playFrom(0)), R.drawable.ic_play), editChip);
        content.addView(feedActions);
        searchPlayAll = withIcon(ui.smallChip("모두 재생", () -> playFound(0)), R.drawable.ic_play);
        // A search's or a channel's tools in one slim row: 모두 재생 · 동영상|쇼츠(|라이브) · 최신|조회수 · 유튜브 화면 · 닫기.
        listTools = ui.row(); listTools.setGravity(Gravity.CENTER_VERTICAL); listTools.setPadding(0, ui.dp(6), 0, 0);
        HorizontalScrollView toolScroll = new HorizontalScrollView(this); toolScroll.setHorizontalScrollBarEnabled(false); toolScroll.addView(listTools);
        searchActions = toolScroll; searchActions.setVisibility(View.GONE); content.addView(searchActions);
        statusLine = new ShimmerText(this, ACCENT, TEXT); statusLine.setTextSize(13); statusLine.setTypeface(Ui.weight(600)); statusLine.setPadding(0, ui.dp(8), 0, 0); statusLine.setVisibility(View.GONE); content.addView(statusLine);
        list = ui.column(); LinearLayout.LayoutParams listGap = new LinearLayout.LayoutParams(-1, -2); listGap.topMargin = ui.dp(10); content.addView(list, listGap);
        buildSettings(content);
        navigation = new MainNavigation(this, root, "mytube", target -> MainNavigation.open(this, target), false);
        setContentView(navigation); root.requestApplyInsets();
        render();
        takeRequest();
        confirmShown();
        // Made again (the phone took the screen back while the user was away): the summary panel opens where it was.
        String[] asked = state == null ? null : state.getStringArray("askVideo");
        if (asked != null && asked.length == 3 && askPanel != null) summarize(new MyTube.Video(asked[0], asked[1], asked[2], "", "", "", ""));
    }
    @Override protected void onNewIntent(Intent intent) { super.onNewIntent(intent); setIntent(intent); takeRequest(); confirmShown(); }
    /** A voice request to open 마이튜브 (app_open_screen mytube) is answered once this screen is really in front. */
    private void confirmShown() { root.post(() -> { if (!destroyed && hasWindowFocus()) AppNavigator.shown(getIntent(), dev.jun.gyeot.core.AppNavigation.MYTUBE); }); }
    @Override public void onWindowFocusChanged(boolean focus) { super.onWindowFocusChanged(focus); if (focus) AppNavigator.shown(getIntent(), dev.jun.gyeot.core.AppNavigation.MYTUBE); }
    /** Folding or unfolding keeps this screen (and the video playing); the video's box follows the new width. */
    @Override public void onConfigurationChanged(android.content.res.Configuration config) { super.onConfigurationChanged(config); videoPane.requestLayout(); showPlayer(); }
    @Override protected void onSaveInstanceState(Bundle state) {
        super.onSaveInstanceState(state); state.putString("feed", feedId);
        MyTube.Video asking = askPanel == null ? null : askPanel.shown();
        if (asking != null) state.putStringArray("askVideo", new String[]{asking.id(), asking.title(), asking.channel()});
    }
    @Override protected void onResume() {
        super.onResume(); AppNavigator.inFront("mytube"); front = new java.lang.ref.WeakReference<>(this); if (chat != null) chat.attach();
        player.listen(playerChanged); if (player.active()) player.attach(screen); player.checkAccount(); showPlayer();
    }
    @Override protected void onPause() { if (!isFinishing()) AppNavigator.inFront("mytube"); super.onPause(); }
    @Override protected void onStop() { player.unlisten(playerChanged); player.detach(screen); if (chat != null) chat.detach(); super.onStop(); }
    @Override public void onRequestPermissionsResult(int code, String[] permissions, int[] results) {
        super.onRequestPermissionsResult(code, permissions, results);
        if (chat != null) chat.permissionResult(code, results);
    }
    @Override protected void onDestroy() {
        destroyed = true; Runnable abort = cancel.getAndSet(null); if (abort != null) abort.run();
        for (AtomicReference<Runnable> job : feedJobs.values()) { Runnable stop = job.getAndSet(null); if (stop != null) stop.run(); }
        for (Dialog d : new ArrayList<>(dialogs)) d.dismiss();
        // A 저장 whose AI choice never started is kept all the same, in 저장 (it was dropped, the video in no list).
        for (Runnable dropped : work.shutdownNow()) if (dropped instanceof SavePick pick) savePicked(pick.video, null, pick.done);
        super.onDestroy();
    }
    @Override public void onBackPressed() { if (navigation != null && navigation.close()) return; if (askPanel != null && askPanel.isOpen()) { askPanel.close(); return; } if ("full".equals(viewMode)) { setView(lastView); return; } if (!HtmlWallpaper.backHome(this)) super.onBackPressed(); }
    /** 보기 바꾸기: 가로 꽉 · 나란히 are remembered; 전체화면 lasts until it is left (✕ on the video, or back). */
    private void setView(String mode) {
        viewMode = mode; if (!"full".equals(mode)) { lastView = mode; store.settings.edit().putString(VIEW, mode).apply(); }
        showPlayer();
    }
    /**
     * Lays the screen out for the view: returns whether the video takes the whole height it is given (전체화면, or a Short or
     * a YouTube page beside the list). Only what changed is laid out again.
     */
    private boolean arrange(boolean shown, boolean page) {
        boolean wideScreen = getResources().getConfiguration().screenWidthDp >= 600;
        boolean shorts = page && player.browseUrl().contains("/shorts/");
        if (!shown && "full".equals(viewMode)) viewMode = lastView;
        boolean full = shown && "full".equals(viewMode), side = shown && !full && wideScreen && ("side".equals(viewMode) || shorts), fill = full || side && page;
        sideToggle.setVisibility(wideScreen ? View.VISIBLE : View.GONE); sideToggle.setAlpha(side ? 1f : 0.6f);
        sideToggle.setContentDescription(side ? "가로 꽉 차게 보기 · 목록은 아래로" : "나란히 보기 · 왼쪽 영상, 오른쪽 목록");
        // Side by side, under the video: what plays and its buttons; beside a video (not a YouTube page, which needs the room)
        // the search box and the 추천 · 저장 rows as well.
        boolean under = side && !shorts, tools = under && !page;
        // Typing in the search box with the keyboard up (one column, or side by side with the box under the video): the play
        // buttons, the size bar and the composer step aside, and the video shrinks so the box stays over the keyboard.
        boolean searching = searchBox.hasFocus();
        typing = shown && searching && !full && (!side || tools);
        // A Short has its own size buttons; the video's 작게 ↔ 크게 and size bar step aside for it.
        sizeToggle.setVisibility(shorts ? View.GONE : View.VISIBLE); shortsSizer.setVisibility(shorts && !full ? View.VISIBLE : View.GONE);
        if (side && shorts && body.getWidth() == 0) body.post(this::showPlayer);
        boolean asking = askPanel != null && askPanel.isOpen() && !full;
        String key = full + "/" + side + "/" + fill + "/" + shorts + "/" + typing + "/" + searching + "/" + asking + (side && shorts ? "/" + shortsSize + "/" + body.getWidth() + "x" + body.getHeight() : "");
        if (key.equals(arranged)) return fill;
        arranged = key;
        body.setOrientation(side ? LinearLayout.HORIZONTAL : LinearLayout.VERTICAL);
        // Side by side: what plays and its buttons (안 볼래요 · 화질 · 캡처 · 저장 …) under the video, then beside a video the
        // search box and the 추천 · 저장 rows, in the room left there; the list on its own beside it. Otherwise each in its place:
        // what plays at the top of the list, the search box over it, the rows before the feed's heading.
        LinearLayout.LayoutParams card = new LinearLayout.LayoutParams(-1, -2); card.setMargins(ui.dp(16), ui.dp(4), ui.dp(16), 0);
        LinearLayout.LayoutParams rows = new LinearLayout.LayoutParams(-1, -2); rows.setMargins(ui.dp(16), 0, ui.dp(16), ui.dp(12));
        place(playerCard, under ? underVideo : content, 0, under ? card : new LinearLayout.LayoutParams(-1, -2));
        place(searchBar, tools ? underVideo : listPane, tools ? underVideo.indexOfChild(playerCard) + 1 : 0, new LinearLayout.LayoutParams(-1, -2));
        place(feedRows, tools ? underVideo : content, tools ? underVideo.indexOfChild(searchBar) + 1 : content.indexOfChild(header), tools ? rows : new LinearLayout.LayoutParams(-1, -2));
        underScroll.setVisibility(under ? View.VISIBLE : View.GONE);
        // Beside a video it takes the height left (scrolling when short); beside a YouTube page, only what it holds.
        underScroll.setLayoutParams(tools ? new LinearLayout.LayoutParams(-1, 0, 1) : new LinearLayout.LayoutParams(-1, -2));
        videoPane.setLayoutParams(side && shorts ? new LinearLayout.LayoutParams(shortsWidth(), -1) : side ? new LinearLayout.LayoutParams(0, -1, 1.3f)
            : full ? new LinearLayout.LayoutParams(-1, 0, 1) : new LinearLayout.LayoutParams(-1, -2));
        stage.setLayoutParams(fill ? new LinearLayout.LayoutParams(-1, 0, 1) : new LinearLayout.LayoutParams(-1, -2));
        // One column on a phone: a band of the stage's black over the video, so it does not sit hard against the top.
        stage.setPadding(0, !side && !full && !typing ? ui.dp(16) : 0, 0, 0);
        listPane.setLayoutParams(side ? new LinearLayout.LayoutParams(0, -1, 1) : new LinearLayout.LayoutParams(-1, 0, 1));
        // 이 동영상에 대해 물어보세요 takes the list's place (beside the video, side by side) while it is open.
        listPane.setVisibility(full || asking ? View.GONE : View.VISIBLE);
        if (askPanel != null) {
            LinearLayout.LayoutParams panelAt = side ? new LinearLayout.LayoutParams(0, -1, 1) : new LinearLayout.LayoutParams(-1, 0, 1);
            panelAt.setMargins(ui.dp(8), ui.dp(4), ui.dp(8), ui.dp(8)); askPanel.view.setLayoutParams(panelAt); askPanel.view.setVisibility(asking ? View.VISIBLE : View.GONE); }
        controlsRow.setVisibility(full || typing ? View.GONE : View.VISIBLE); gripView.setVisibility(fill || typing || shorts ? View.GONE : View.VISIBLE); exitFull.setVisibility(full ? View.VISIBLE : View.GONE);
        // The search box in use: 마이튜브에게 말하기 steps aside, so it never covers the box; it comes back when the search ends.
        if (chat != null) { chat.composer.setVisibility(full || searching || asking ? View.GONE : View.VISIBLE); chat.away(full || searching || asking); }
        if (navigation != null) navigation.immersive(full);
        android.view.WindowInsetsController bars = getWindow().getInsetsController();
        if (bars != null) {
            if (full) { bars.setSystemBarsBehavior(android.view.WindowInsetsController.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE); bars.hide(WindowInsets.Type.systemBars()); }
            else bars.show(WindowInsets.Type.systemBars());
        }
        return fill;
    }
    /** Moves a part of the screen into the group the view puts it in, at that place; one already there stays as it is. */
    private static void place(View part, ViewGroup group, int at, ViewGroup.LayoutParams params) {
        if (part == null || part.getParent() == group) return;
        if (part.getParent() instanceof ViewGroup was) was.removeView(part);
        group.addView(part, Math.max(0, Math.min(at, group.getChildCount())), params);
    }

    // ── the player ───────────────────────────────────────────────────────────
    /**
     * The player in two parts: pinned on top, the video across the whole width (16:9, at most half the screen's height) with
     * its play buttons under it; at the top of the list, what plays (title, channel, why) and 화질 · 캡처 · 내용 정리 · 저장.
     */
    private void buildPlayer(LinearLayout content) {
        screen = new GeckoView(this);
        videoHeight = videoFit(getResources().getDisplayMetrics().widthPixels);
        videoPane.addOnLayoutChangeListener((v, l, t, r, b, ol, ot, or, ob) -> {
            if (r - l <= 0 || r - l == or - ol) return;
            int fit = videoFit(r - l); if (fit != videoHeight) { videoHeight = fit; main.post(this::showPlayer); }
        });
        stage = new android.widget.FrameLayout(this); stage.setBackgroundColor(0xff000000);
        stage.addView(screen, new android.widget.FrameLayout.LayoutParams(-1, videoHeight));
        ImageView leave = ui.quietIcon(R.drawable.ic_close, "전체화면 끝내기", () -> setView(lastView)); leave.setImageTintList(android.content.res.ColorStateList.valueOf(0xffffffff));
        leave.setBackground(ui.shape(0x66000000, PILL)); leave.setPadding(ui.dp(9), ui.dp(9), ui.dp(9), ui.dp(9)); leave.setVisibility(View.GONE); exitFull = leave;
        android.widget.FrameLayout.LayoutParams leaveAt = new android.widget.FrameLayout.LayoutParams(ui.dp(38), ui.dp(38), Gravity.TOP | Gravity.END); leaveAt.setMargins(0, ui.dp(10), ui.dp(10), 0);
        stage.addView(leave, leaveAt);
        videoPane.addView(stage, new LinearLayout.LayoutParams(-1, -2));
        viewMode = lastView = "side".equals(store.settings.getString(VIEW, "wide")) ? "side" : "wide";
        playerCard = ui.column(); playerCard.setVisibility(View.GONE); playerCard.setPadding(0, ui.dp(2), 0, ui.dp(2));
        nowTitle = ui.text("", 14, 650, TEXT); nowTitle.setMaxLines(2); nowTitle.setEllipsize(TextUtils.TruncateAt.END);
        nowLine = ui.label("", 12, MUTED); nowLine.setMaxLines(3);
        playerCard.addView(nowTitle); playerCard.addView(nowLine);
        LinearLayout controls = ui.row(); controls.setGravity(Gravity.CENTER); controls.setPadding(ui.dp(6), ui.dp(5), ui.dp(6), ui.dp(1));
        LinearLayout capsule = ui.row(); capsule.setGravity(Gravity.CENTER_VERTICAL); capsule.setBackground(ui.shape(FILL, PILL)); capsule.setPadding(ui.dp(3), ui.dp(2), ui.dp(3), ui.dp(2));
        previous = roundIcon(R.drawable.ic_previous, "이전 영상", () -> player.previous()); capsule.addView(previous, new LinearLayout.LayoutParams(ui.dp(34), ui.dp(34)));
        capsule.addView(seekButton("−10", "10초 뒤로", -10)); capsule.addView(seekButton("−5", "5초 뒤로", -5));
        toggle = roundIcon(R.drawable.ic_pause, "멈춤", () -> player.toggle()); toggle.setBackground(ui.shape(ACCENT, PILL)); toggle.setImageTintList(android.content.res.ColorStateList.valueOf(ON_ACCENT));
        LinearLayout.LayoutParams playAt = new LinearLayout.LayoutParams(ui.dp(34), ui.dp(34)); playAt.leftMargin = ui.dp(2); playAt.rightMargin = ui.dp(2); capsule.addView(toggle, playAt);
        capsule.addView(seekButton("+5", "5초 앞으로", 5)); capsule.addView(seekButton("+10", "10초 앞으로", 10));
        next = roundIcon(R.drawable.ic_next, "다음 영상", () -> player.next()); capsule.addView(next, new LinearLayout.LayoutParams(ui.dp(34), ui.dp(34)));
        transport = capsule; controls.addView(capsule, new LinearLayout.LayoutParams(-2, -2));
        // 보기: 나란히 (a wide screen only) and 전체화면, one small group.
        LinearLayout views = ui.row(); views.setGravity(Gravity.CENTER_VERTICAL); views.setBackground(ui.shape(FILL, PILL)); views.setPadding(ui.dp(3), ui.dp(2), ui.dp(3), ui.dp(2));
        // 작게 ↔ 크게: a smaller video, so more of the list shows (the size bar still sets any size in between).
        sizeToggle = ui.text("작게", 12.5f, 650, TEXT); sizeToggle.setGravity(Gravity.CENTER); sizeToggle.setMinWidth(ui.dp(40)); sizeToggle.setMinimumWidth(ui.dp(40)); sizeToggle.setHeight(ui.dp(34));
        sizeToggle.setPadding(ui.dp(6), 0, ui.dp(6), 0); sizeToggle.setOnClickListener(v -> toggleSmall()); Ui.pressable(sizeToggle, true);
        views.addView(sizeToggle, new LinearLayout.LayoutParams(-2, ui.dp(34)));
        // A Short's own size buttons, shown in place of 작게 ↔ 크게 while a Short plays.
        shortsSizer = ui.switcher(new String[]{"작게", "보통", "크게"}, store.settings.getInt(SHORTS_SIZE, 1), i -> {
            shortsSize = i; store.settings.edit().putInt(SHORTS_SIZE, i).apply(); arranged = null; showPlayer();
        });
        shortsSizer.setContentDescription("쇼츠 크기"); shortsSizer.setVisibility(View.GONE);
        views.addView(shortsSizer, new LinearLayout.LayoutParams(-2, -2));
        sideToggle = roundIcon(R.drawable.ic_layers, "나란히 보기 · 왼쪽 영상, 오른쪽 목록", () -> setView("side".equals(viewMode) ? "wide" : "side"));
        views.addView(sideToggle, new LinearLayout.LayoutParams(ui.dp(34), ui.dp(34)));
        views.addView(roundIcon(R.drawable.ic_expand, "전체화면 · 영상만", () -> setView("full")), new LinearLayout.LayoutParams(ui.dp(34), ui.dp(34)));
        // 공유 (준: "마이튜브 재생시 그 유튜브 주소를 복사할 수가 없어", "공유아이콘 추가하고 유튜브주소 복사할 수 있게 해줘").
        ImageView share = roundIcon(R.drawable.ic_share, "공유 · 유튜브 주소 복사", null);
        share.setOnClickListener(this::shareMenu); shareButton = share;
        views.addView(share, new LinearLayout.LayoutParams(ui.dp(34), ui.dp(34)));
        LinearLayout.LayoutParams viewsAt = new LinearLayout.LayoutParams(-2, -2); viewsAt.leftMargin = ui.dp(6); controls.addView(views, viewsAt);
        // On a YouTube page (a channel, Shorts, the sign-in): YouTube's own controls play it; this goes back to the list.
        backChip = withIcon(ui.smallChip("목록으로", () -> player.stop()), R.drawable.ic_back); backChip.setContentDescription("유튜브 화면 닫고 마이튜브 목록으로");
        controls.addView(backChip, new LinearLayout.LayoutParams(-2, -2));
        endDial = ui.dial(R.drawable.ic_stop, "끝내기", true, () -> player.stop()).compact();
        LinearLayout.LayoutParams endAt = new LinearLayout.LayoutParams(-2, -2); endAt.leftMargin = ui.dp(6); controls.addView(endDial, endAt);
        controlsRow = controls; videoPane.addView(controls);
        // 크기 조절: a small bar under the controls; dragged down the video grows, up it shrinks; a double tap fits it again.
        sizeRatio = store.settings.getFloat(VIDEO_SIZE, 0f); shortsSize = Math.max(0, Math.min(2, store.settings.getInt(SHORTS_SIZE, 1)));
        android.widget.FrameLayout grip = new android.widget.FrameLayout(this);
        View bar = new View(this); bar.setBackground(ui.shape(SEPARATOR, PILL));
        grip.addView(bar, new android.widget.FrameLayout.LayoutParams(ui.dp(36), ui.dp(4), Gravity.CENTER));
        grip.setContentDescription("영상 크기 조절 · 위아래로 끌기, 두 번 누르면 원래 크기"); grip.setTooltipText("끌어서 영상 크기 조절");
        android.view.GestureDetector taps = new android.view.GestureDetector(this, new android.view.GestureDetector.SimpleOnGestureListener() {
            @Override public boolean onDown(android.view.MotionEvent e) { return true; }
            @Override public boolean onDoubleTap(android.view.MotionEvent e) { sizeRatio = 0f; store.settings.edit().remove(VIDEO_SIZE).apply(); showPlayer(); return true; }
        });
        grip.setOnTouchListener((v, e) -> {
            taps.onTouchEvent(e);
            int screenHeight = getResources().getDisplayMetrics().heightPixels;
            switch (e.getActionMasked()) {
                case android.view.MotionEvent.ACTION_DOWN -> { dragFrom = e.getRawY(); dragHeight = screen.getHeight(); dragging = false; v.getParent().requestDisallowInterceptTouchEvent(true); }
                case android.view.MotionEvent.ACTION_MOVE -> {
                    if (!dragging && Math.abs(e.getRawY() - dragFrom) < ui.dp(4)) return true;
                    dragging = true; int h = clampVideo(dragHeight + Math.round(e.getRawY() - dragFrom), screenHeight);
                    if (screen.getLayoutParams().height != h) { screen.getLayoutParams().height = h; screen.requestLayout(); }
                }
                case android.view.MotionEvent.ACTION_UP, android.view.MotionEvent.ACTION_CANCEL -> {
                    if (dragging) { sizeRatio = screen.getLayoutParams().height / (float) screenHeight; store.settings.edit().putFloat(VIDEO_SIZE, sizeRatio).apply(); }
                    dragging = false;
                }
                default -> {}
            }
            return true;
        });
        gripView = grip; videoPane.addView(grip, new LinearLayout.LayoutParams(-1, ui.dp(14)));
        // 나란히 보기: the room under the video and its buttons (arrange fills it), scrolling when the screen or the keyboard leaves it short.
        underVideo = ui.column(); underScroll = new ScrollView(this); underScroll.setBackgroundColor(BG); underScroll.setVisibility(View.GONE); underScroll.addView(underVideo);
        videoPane.addView(underScroll, new LinearLayout.LayoutParams(-1, -2));
        // The picture quality, as chosen and as it plays now.
        qualityChip = ui.smallChip("화질", this::chooseQuality);
        LinearLayout qualityRow = ui.row(); qualityRow.setGravity(Gravity.CENTER); qualityRow.setPadding(0, ui.dp(4), 0, 0);
        qualityRow.setGravity(Gravity.START | Gravity.CENTER_VERTICAL);
        // 좋아요 is not offered here any more (the AI learns from 안 볼래요 and what is watched); kept off the row.
        heart = withIcon(ui.smallChip("좋아요", () -> player.like()), R.drawable.ic_heart); heart.setVisibility(View.GONE);
        // 안 볼래요: only its ✕, at the end of the row right of 저장 (its name for long press and TalkBack).
        skipChip = withIcon(ui.smallChip("", this::confirmSkip), R.drawable.ic_close); skipChip.setCompoundDrawablePadding(0);
        skipChip.setContentDescription("안 볼래요 · 다음 추천에서 빼고 다음 영상"); skipChip.setTooltipText("안 볼래요");
        qualityRow.addView(qualityChip, new LinearLayout.LayoutParams(-2, -2));
        // 배속: 0.5× to 2×, kept for the next videos.
        speedChip = ui.smallChip("1×", this::chooseSpeed);
        LinearLayout.LayoutParams speedAt = new LinearLayout.LayoutParams(-2, -2); speedAt.leftMargin = ui.dp(6); qualityRow.addView(speedChip, speedAt);
        // 캡처: the frame now, into 들퍼레/마이튜브 캡처. 요약: 이 동영상에 대해 물어보세요 (VideoAskPanel).
        captureChip = withIcon(ui.smallChip("캡처", () -> player.capture(this::toast)), R.drawable.ic_gallery);
        summaryChip = withAiMark(ui.smallChip("요약", () -> { MyTube.Video v = player.current(); if (v != null) summarize(v); }));
        LinearLayout.LayoutParams chipGapLeft = new LinearLayout.LayoutParams(-2, -2); chipGapLeft.leftMargin = ui.dp(6);
        qualityRow.addView(captureChip, chipGapLeft);
        // MP3: the video's sound, made in the app's Linux, into 들퍼레/마이튜브 오디오 (YouTubeAudio).
        mp3Chip = withIcon(ui.smallChip("MP3", this::saveMp3), R.drawable.ic_download); mp3Chip.setContentDescription("MP3로 받기 · 들퍼레/" + SharedMediaOutput.AUDIO);
        LinearLayout.LayoutParams mp3At = new LinearLayout.LayoutParams(-2, -2); mp3At.leftMargin = ui.dp(6); qualityRow.addView(mp3Chip, mp3At);
        LinearLayout.LayoutParams chipGapLeft2 = new LinearLayout.LayoutParams(-2, -2); chipGapLeft2.leftMargin = ui.dp(6);
        qualityRow.addView(summaryChip, chipGapLeft2);
        // 저장: a tap saves where 마이튜브 AI picks (저장 without one); held, 준 picks the list. Saved, it reads 저장됨 · 운동 ⌄ and a
        // tap changes the list (paintSave).
        saveChip = withIcon(ui.smallChip("저장", this::saveTap), R.drawable.ic_add);
        saveChip.setSingleLine(true); saveChip.setEllipsize(TextUtils.TruncateAt.END); saveChip.setMaxWidth(ui.dp(200));
        saveChip.setOnLongClickListener(v -> { MyTube.Video now = player.current(); if (now != null) saveMenu(saveChip, now); return true; });
        paintSave(null);
        LinearLayout.LayoutParams chipGapLeft3 = new LinearLayout.LayoutParams(-2, -2); chipGapLeft3.leftMargin = ui.dp(6);
        qualityRow.addView(saveChip, chipGapLeft3);
        LinearLayout.LayoutParams skipAt = new LinearLayout.LayoutParams(-2, -2); skipAt.leftMargin = ui.dp(6); qualityRow.addView(skipChip, skipAt);
        // Square around its ✕ once laid out (a chip is as tall as it is, so the same width).
        skipChip.post(() -> { int h = skipChip.getHeight(); if (h > 0) { skipChip.setMinWidth(h); skipChip.setMinimumWidth(h); skipChip.setPadding((h - ui.dp(16)) / 2, 0, (h - ui.dp(16)) / 2, 0); } });
        HorizontalScrollView qualityScroll = new HorizontalScrollView(this); qualityScroll.setHorizontalScrollBarEnabled(false); qualityScroll.addView(qualityRow);
        playerCard.addView(qualityScroll);
        content.addView(playerCard, 0);
    }
    /** A round icon button for the controls capsule. */
    /** The share icon by the player's view buttons (for the screen tests). */
    ImageView shareButton;
    /** The video playing on YouTube: its own address (a Short plays at it too). Null with none. */
    static String link(MyTube.Video video) {
        return video == null || video.id() == null || video.id().isBlank() ? null : "https://www.youtube.com/watch?v=" + video.id();
    }
    /** 공유: a small menu from the icon, the address copied or handed to another app. */
    private void shareMenu(View anchor) {
        MyTube.Video video = player == null ? null : player.current(); String url = link(video);
        if (url == null) { toast("지금 재생 중인 영상이 없어요."); return; }
        // The app's menu at the icon (Ui.Menu), as every menu is; Android's PopupMenu looked like no other menu in the app.
        ui.menu(video.title() == null || video.title().isBlank() ? "공유" : video.title())
            .item(R.drawable.ic_copy, "유튜브 주소 복사", () -> copyLink(this, url))
            .item(R.drawable.ic_share, "공유하기", () -> {
                android.content.Intent send = new android.content.Intent(android.content.Intent.ACTION_SEND).setType("text/plain").putExtra(android.content.Intent.EXTRA_TEXT, url);
                if (video.title() != null && !video.title().isBlank()) send.putExtra(android.content.Intent.EXTRA_SUBJECT, video.title());
                try { startActivity(android.content.Intent.createChooser(send, "유튜브 주소 공유")); } catch (RuntimeException none) { copyLink(this, url); }
            })
            .show(anchor);
    }
    /** The address on the clipboard (the phone says so itself). */
    static void copyLink(android.content.Context c, String url) {
        android.content.ClipboardManager clip = c.getSystemService(android.content.ClipboardManager.class);
        if (clip != null) clip.setPrimaryClip(android.content.ClipData.newPlainText("유튜브 주소", url));
    }
    private ImageView roundIcon(int icon, String name, Runnable action) {
        ImageView b = ui.quietIcon(icon, name, action); b.setPadding(ui.dp(8), ui.dp(8), ui.dp(8), ui.dp(8)); b.setImageTintList(android.content.res.ColorStateList.valueOf(TEXT)); return b;
    }
    /** 앞뒤 이동: −10 · −5 · +5 · +10, small figures in the capsule. */
    private TextView seekButton(String label, String name, int seconds) {
        TextView b = ui.text(label, 12.5f, 650, TEXT); b.setGravity(Gravity.CENTER); b.setMinWidth(ui.dp(30)); b.setMinimumWidth(ui.dp(30)); b.setHeight(ui.dp(34));
        b.setPadding(ui.dp(3), 0, ui.dp(3), 0); b.setContentDescription(name); b.setTooltipText(name);
        b.setOnClickListener(v -> { v.performHapticFeedback(android.view.HapticFeedbackConstants.VIRTUAL_KEY); player.seek(seconds); }); Ui.pressable(b, false);
        return b;
    }
    private static final float[] SPEEDS = {0.5f, 0.75f, 1f, 1.25f, 1.5f, 1.75f, 2f};
    private static String speedLabel(float r) { return (r == Math.rint(r) ? String.valueOf((int) r) : String.valueOf(r)) + "×"; }
    private void chooseSpeed() {
        String[] labels = new String[SPEEDS.length]; int at = 2;
        for (int i = 0; i < SPEEDS.length; i++) { labels[i] = speedLabel(SPEEDS[i]); if (Math.abs(SPEEDS[i] - player.rate()) < 0.01f) at = i; }
        // A small menu at the button; the speed stays for the next videos.
        ui.miniMenu(speedChip, labels, at, i -> player.rate(SPEEDS[i]));
    }
    /** The small size: three quarters of the fitted video, at most 40% of the screen, never under 160dp. */
    private int smallVideo(int screenHeight) { return Math.max(ui.dp(160), Math.min(videoHeight * 3 / 4, screenHeight * 40 / 100)); }
    private boolean small(int screenHeight) { return sizeRatio > 0f && Math.round(screenHeight * sizeRatio) <= smallVideo(screenHeight) + ui.dp(4); }
    /** 작게 ↔ 크게 (fitted), remembered like a dragged size. */
    private void toggleSmall() {
        int screenHeight = getResources().getDisplayMetrics().heightPixels;
        if (small(screenHeight)) { sizeRatio = 0f; store.settings.edit().remove(VIDEO_SIZE).apply(); }
        else { sizeRatio = smallVideo(screenHeight) / (float) screenHeight; store.settings.edit().putFloat(VIDEO_SIZE, sizeRatio).apply(); }
        showPlayer();
    }
    /** A dragged height kept between a small strip (120dp) and most of the screen (80%). */
    /**
     * A dragged video height kept in reach: at least 120dp, at most 80% of the screen and never so tall that the buttons and
     * the size bar under it leave the room there is (so the bar can always be dragged back up).
     */
    private int clampVideo(int height, int screenHeight) {
        int most = screenHeight * 80 / 100;
        if (body != null && body.getHeight() > 0) {
            int under = (controlsRow != null && controlsRow.getVisibility() == View.VISIBLE ? Math.max(controlsRow.getHeight(), ui.dp(56)) : 0) + ui.dp(14) + ui.dp(24);
            most = Math.min(most, body.getHeight() - (stage == null ? 0 : stage.getPaddingTop()) - under);
        }
        return Math.max(ui.dp(120), Math.min(height, most));
    }
    /** The video's height for a width: 16:9, never under 160dp nor over half the screen. */
    private int videoFit(int width) { return Math.max(ui.dp(160), Math.min(width * 9 / 16, getResources().getDisplayMetrics().heightPixels / 2)); }
    /**
     * The keyboard shown or gone, read from the window (whatever way it makes room). Gone while the search box still has
     * the focus: the search is over, so the focus leaves it and 마이튜브에게 말하기 comes back.
     */
    private void keyboard(View v) {
        WindowInsets now = v.getRootWindowInsets(); if (now == null) return;
        boolean up = now.isVisible(WindowInsets.Type.ime()); int height = now.getInsets(WindowInsets.Type.ime()).bottom;
        if (up == keyboardUp && height == keyboardHeight) return;
        boolean closed = keyboardUp && !up; keyboardUp = up; keyboardHeight = height;
        if (closed && searchBox.hasFocus()) root.requestFocus();
        main.post(this::showPlayer);
    }
    /**
     * A Short beside the list: as wide as a 9:16 picture as tall as the room (보통), three quarters of it (작게) or a quarter
     * more (크게), never under 30% nor over 70% of the width, so no black band sits above or below it.
     */
    private int shortsWidth() {
        int width = body.getWidth() > 0 ? body.getWidth() : getResources().getDisplayMetrics().widthPixels;
        int height = (body.getHeight() > 0 ? body.getHeight() : getResources().getDisplayMetrics().heightPixels) - ui.dp(56);
        int fit = Math.max(1, height) * 9 / 16, wanted = shortsSize == 0 ? fit * 3 / 4 : shortsSize == 2 ? fit * 5 / 4 : fit;
        return Math.max(width * 30 / 100, Math.min(width * 70 / 100, wanted));
    }
    private void showPlayer() {
        if (accountLine != null) { String state = accountState(); if (!state.contentEquals(accountLine.getText())) accountLine.setText(state); }
        if (destroyed) return;
        MyTube.Video now = player.current();
        boolean signingIn = !player.active() && player.signingIn(), browsing = !player.active() && !signingIn && player.browsing();
        playerCard.setVisibility(player.active() || signingIn || browsing ? View.VISIBLE : View.GONE);
        videoPane.setVisibility(playerCard.getVisibility()); searchLooks();
        boolean fill = arrange(player.active() || signingIn || browsing, browsing);
        // A YouTube page (a channel, Shorts, the sign-in) needs room to read and use; a video fills its 16:9 box.
        int screenHeight = getResources().getDisplayMetrics().heightPixels;
        boolean shortsPage = browsing && player.browseUrl().contains("/shorts/");
        int height = shortsPage ? screenHeight * (shortsSize == 0 ? 48 : shortsSize == 2 ? 80 : 64) / 100 // a Short in one column: its own size
            : browsing ? Math.max(videoHeight, screenHeight * 64 / 100) : signingIn ? Math.max(videoHeight, screenHeight / 2) : videoHeight;
        if (sizeRatio > 0f && !shortsPage) height = clampVideo(Math.round(screenHeight * sizeRatio), screenHeight); // the size the user dragged it to
        boolean smallNow = small(screenHeight); sizeToggle.setText(smallNow ? "크게" : "작게");
        sizeToggle.setContentDescription(smallNow ? "영상 크게 · 원래 크기로" : "영상 작게 · 목록이 더 많이 보이게");
        if (fill) height = -1; // 전체화면, or a Short / YouTube page beside the list: the whole height it has
        else if (typing) {
            // The keyboard leaves little room: a strip of video (none when there is no room for one), the search box over the keyboard.
            int given = root.getHeight() - root.getPaddingTop() - root.getPaddingBottom();
            int room = (keyboardUp && given > 0 ? given : screenHeight - keyboardHeight) - ui.dp(56) - ui.dp(120);
            height = room < ui.dp(72) ? 0 : Math.min(height, room);
        }
        if (!dragging && screen.getLayoutParams() != null && screen.getLayoutParams().height != height) { screen.getLayoutParams().height = height; screen.requestLayout(); }
        if (player.active() || signingIn || browsing) player.attach(screen);
        transport.setVisibility(player.active() ? View.VISIBLE : View.GONE); endDial.setVisibility(player.active() ? View.VISIBLE : View.GONE);
        backChip.setVisibility(player.active() ? View.GONE : View.VISIBLE);
        nowTitle.setText(now != null ? now.title() : signingIn ? "유튜브 로그인 · 로그인한 뒤 ‘목록으로’를 누르면 돌아와요" : browsing ? "유튜브 화면 · 채널·쇼츠·정렬을 유튜브 그대로" : "");
        nowLine.setText(now == null ? signingIn && !"유튜브 로그인".equals(player.status()) ? player.status() : browsing ? "다 보면 영상 아래 ‘목록으로’" : ""
            : now.channel() + (player.status().isEmpty() ? "" : " · " + player.status()) + (now.reason().isEmpty() ? "" : "\n" + now.reason()));
        boolean going = player.playing() || "불러오는 중".equals(player.status());
        toggle.setImageResource(going ? R.drawable.ic_pause : R.drawable.ic_play); toggle.setContentDescription(going ? "멈춤" : "재생");
        heart.setText(player.liked() ? "좋아요 취소" : "좋아요");
        android.graphics.drawable.Drawable mark = getDrawable(player.liked() ? R.drawable.ic_heart_filled : R.drawable.ic_heart);
        if (mark != null) { mark = mark.mutate(); mark.setTint(player.liked() ? ACCENT : TEXT); mark.setBounds(0, 0, ui.dp(16), ui.dp(16)); heart.setCompoundDrawablesRelative(mark, null, null, null); }
        previous.setEnabled(player.index() > 0); previous.setAlpha(player.index() > 0 ? 1f : 0.35f);
        next.setEnabled(player.active());
        speedChip.setText(speedLabel(player.rate())); speedChip.setContentDescription("배속 " + speedLabel(player.rate()) + ", 눌러서 바꾸기");
        for (View chip : new View[]{skipChip, speedChip}) chip.setVisibility(player.active() ? View.VISIBLE : View.GONE);
        String chosen = MyTube.QUALITY_LABELS[MyTube.qualityIndex(player.quality())], playingAt = player.qualityNow();
        qualityChip.setText(chosen + (playingAt.isEmpty() || playingAt.equals(chosen) ? "" : " · 지금 " + playingAt));
        qualityChip.setContentDescription("화질, " + chosen + (playingAt.isEmpty() ? "" : ", 지금 " + playingAt) + ", 눌러서 바꾸기");
        qualityChip.setVisibility(player.active() ? View.VISIBLE : View.GONE);
        captureChip.setVisibility(player.active() ? View.VISIBLE : View.GONE); summaryChip.setVisibility(player.active() ? View.VISIBLE : View.GONE);
        saveChip.setVisibility(player.active() ? View.VISIBLE : View.GONE); paintSave(now);
        markPlaying();
    }

    // ── feeds and their videos ───────────────────────────────────────────────
    private MyTube.Feed feed() {
        List<MyTube.Feed> feeds = book.feeds();
        for (MyTube.Feed f : feeds) if (f.id().equals(feedId)) return f;
        return feeds.isEmpty() ? null : feeds.get(0);
    }
    private void render() {
        renderLiveChannels();
        if (!migrated) { migrated = true; migrate(); }
        List<MyTube.Feed> feeds = new ArrayList<>(book.feeds()); MyTube.Feed shown = searched != null ? null : feed();
        if (shown != null) { feedId = shown.id(); store.settings.edit().putString("mytubeFeed", feedId).apply(); }
        // 추천: the feeds the AI fills. 저장: the lists of what the user saved, in the order 준 gives them (앞으로 · 뒤로).
        List<MyTube.Feed> lists = new ArrayList<>(); for (MyTube.Feed f : feeds) if (f.saved()) lists.add(f);
        feeds.removeAll(lists);
        chips.removeAllViews(); savedChips.removeAllViews();
        rowLabel(chips, "추천");
        for (MyTube.Feed f : feeds) chips.addView(feedChip(f), chipAfter());
        Button add = ui.smallChip("＋ 피드", () -> editFeed(null)); chips.addView(add);
        rowLabel(savedChips, "저장");
        for (MyTube.Feed f : lists) savedChips.addView(feedChip(f), chipAfter());
        if (lists.isEmpty()) { TextView hint = ui.label("영상의 ‘저장’으로 모여요", 12, MUTED); hint.setGravity(Gravity.CENTER_VERTICAL); savedChips.addView(hint, chipAfter()); }
        // ＋ 새 목록: 준 makes a list himself (it was made only by the AI while saving).
        Button make = ui.smallChip("＋ 새 목록", this::newList); make.setContentDescription("새 저장 목록 만들기");
        savedChips.addView(make, chipAfter());
        savedChips.addView(summarizedChip(), chipAfter());
        list.removeAllViews();
        searchActions.setVisibility(searched != null && !searching ? View.VISIBLE : View.GONE);
        searchPlayAll.setVisibility(found.isEmpty() ? View.GONE : View.VISIBLE);
        if (searched != null) {
            feedActions.setVisibility(View.GONE);
            String kindName = "shorts".equals(listKind) ? "쇼츠" : "live".equals(listKind) ? "라이브" : "동영상";
            header.setText(shownChannel != null ? "‘" + shownChannel.title() + "’ 채널 · " + kindName : "‘" + searched + "’ " + ("shorts".equals(listKind) ? "쇼츠" : "검색 결과"));
            about.setText(searching || found.isEmpty() ? "" : kindName + " " + found.size() + "개"
                + (byViews ? " · 조회수 순" + (shownChannel != null ? "(최근 것 중)" : "") : "")
                + ("shorts".equals(listKind) ? " · 누르면 유튜브 쇼츠 화면에서 넘겨 봐요" : " · 누르면 여기서부터 재생해요")); when.setText("");
            renderListTools();
            if (!"shorts".equals(listKind)) for (MyTube.Channel c : foundChannels) list.addView(channelRow(c));
            List<MyTube.Video> rows = shownList();
            for (int i = 0; i < rows.size(); i++) { int index = i; list.addView(videoRow(rows.get(i), () -> playFound(index))); }
            markPlaying(); tidyHeadings();
            return;
        }
        feedActions.setVisibility(shown == null ? View.GONE : View.VISIBLE);
        if (shown == null) { header.setText("피드를 만들어 볼까요?"); about.setText("볼 것을 정해 두면 AI가 유튜브에서 골라 와요. 하나를 눌러 바로 시작하세요."); when.setText(""); starters(); tidyHeadings(); return; }
        boolean savedList = shown.saved(), liveList = savedList && book.liveWatch(shown.id());
        refreshChip.setText(liveList ? "라이브 확인" : "새로 고르기"); refreshChip.setVisibility(savedList && !liveList ? View.GONE : View.VISIBLE);
        editChip.setText(savedList ? "목록 편집" : "피드 편집");
        if (savedList) {
            // A 저장 목록: what was saved, as saved; with 라이브만 보기, its channels' broadcasts on air now.
            List<MyTube.Channel> kept = book.sources(shown.id());
            StringBuilder names = new StringBuilder(); for (MyTube.Channel c : kept) names.append(names.length() == 0 ? "" : " · ").append(c.title());
            header.setText(shown.name() + " · " + (liveList ? "라이브만" : "저장 목록"));
            about.setText(liveList ? (kept.isEmpty() ? "채널이 아직 없어요 · ‘목록 편집’의 ‘영상·채널 정리’나 채널의 ‘저장’으로 넣어 주세요" : "채널 · " + names + "\n지금 방송 중인 라이브만 보여요")
                : "직접 저장한 영상 · AI가 바꾸지 않아요" + (kept.isEmpty() ? "" : "\n채널 · " + names));
            long checked = book.refreshedAt(shown.id());
            when.setText(liveList && checked > 0 ? "확인한 때 · " + ago(checked) : "");
            List<MyTube.Video> saved = book.videos(shown.id());
            if (saved.isEmpty() && !refreshing(shown)) { TextView empty = ui.label(liveList ? "지금 방송 중인 라이브가 없어요" : "비어 있어요 · 영상의 ‘저장’을 길게 누르면 이 목록을 골라 넣어요", 14, MUTED); empty.setPadding(0, ui.dp(12), 0, 0); list.addView(empty); }
            // A page at a time (a list keeps every video saved into it): the rest with "N개 더 보기".
            if (!shown.id().equals(savedRowsOf)) { savedRowsOf = shown.id(); savedRows = LIST_PAGE; }
            int drawn = Math.min(savedRows, saved.size());
            for (int i = 0; i < drawn; i++) { int index = i; list.addView(videoRow(saved.get(i), () -> playFrom(index))); }
            if (saved.size() > drawn) {
                // In a row of its own: markPlaying sets each line of the list's background (and would take the chip's capsule).
                LinearLayout moreRow = ui.row(); moreRow.setPadding(0, ui.dp(6), 0, ui.dp(6));
                moreRow.addView(ui.smallChip((saved.size() - drawn) + "개 더 보기", () -> { savedRows += LIST_PAGE; render(); }));
                list.addView(moreRow);
            }
            markPlaying(); tidyHeadings();
            return;
        }
        header.setText(shown.name() + " · " + shown.label() + shown.periodNote());
        StringBuilder sources = new StringBuilder(); for (MyTube.Channel c : book.sources(shown.id())) sources.append(sources.length() == 0 ? "" : " · ").append(c.title());
        about.setText(shown.about() + (shown.kind() == MyTube.Kind.VIDEOS && !shown.channel().isBlank() ? "\n기준 채널 · " + shown.channel() : "")
            + (sources.length() == 0 ? "" : "\n저장한 채널 · " + sources + (shown.liveOnly() ? " (방송 중이면 맨 위)" : "")));
        long at = book.refreshedAt(shown.id());
        when.setText(at == 0 ? "아직 고르지 않았어요" : "고른 때 · " + ago(at));
        List<MyTube.Video> videos = book.videos(shown.id());
        if (videos.isEmpty() && !refreshing(shown)) { TextView empty = ui.label("‘새로 고르기’를 누르면 AI가 유튜브에서 골라 와요.", 14, MUTED); empty.setPadding(0, ui.dp(12), 0, 0); list.addView(empty); }
        for (int i = 0; i < videos.size(); i++) { int index = i; list.addView(videoRow(videos.get(i), () -> playFrom(index))); }
        markPlaying(); tidyHeadings();
    }
    /** How many of the 저장 목록 on screen are drawn (LIST_PAGE more with each "N개 더 보기"), and which list that is. */
    private int savedRows = LIST_PAGE; private String savedRowsOf = "";
    /** A feed's or a list's chip: the slim capsule of ＋ 피드 beside it, the accent when shown; ● before a list that shows live broadcasts. */
    private Button feedChip(MyTube.Feed f) {
        Button chip = ui.smallChip((f.saved() && book.liveWatch(f.id()) ? "● " : "") + f.name(), () -> { searched = null; feedId = f.id(); render(); status(feedStatus.getOrDefault(f.id(), "")); refreshIfStale(); });
        boolean on = searched == null && f.id().equals(feedId);
        chip.setBackground(ui.centeredCapsule(on ? ACCENT : FILL, ui.dp(28))); chip.setPadding(ui.dp(12), 0, ui.dp(12), 0);
        chip.setTextColor(on ? ON_ACCENT : TEXT); chip.setSelected(on);
        chip.setTag(f.id());
        // A 저장 목록 held: its menu (이름 바꾸기, 영상·채널 정리, 라이브만 보기, 앞으로 · 뒤로, 목록 지우기).
        if (f.saved()) { chip.setOnLongClickListener(v -> { listMenu(f, v); return true; }); chip.setContentDescription(f.name() + " 저장 목록 · 길게 누르면 이름 바꾸기, 정리, 순서, 지우기"); }
        return chip;
    }
    // ── MP3 ────────────────────────────────────────────────────────────

    private boolean mp3Busy;
    /** An MP3 is being made now (RunningWork: an update would stop it). */
    static volatile boolean mp3Running;
    /**
     * The playing video's sound as an MP3 in 들퍼레/마이튜브 오디오. The first time, the app's Linux and its tools (Python,
     * ffmpeg, yt-dlp) are put in, each after the user says so; then the MP3 is made off the main thread.
     */
    private void saveMp3() {
        MyTube.Video v = player.current();
        if (v == null) { toast("재생 중인 영상이 없어요"); return; }
        if (v.live()) { toast("실시간 방송은 MP3로 받을 수 없어요"); return; }
        if (mp3Busy) { toast("MP3를 만드는 중이에요"); return; }
        if (!YouTubeAudio.mp3Ready(this)) { prepareAudio("MP3", this::saveMp3); return; }
        mp3Busy = true; mp3Chip.setEnabled(false); mp3Chip.setText("MP3 만드는 중…");
        android.content.Context app = getApplicationContext();
        work.execute(() -> {
            String done = makeMp3(app, v.id(), v.title());
            main.post(() -> { mp3Busy = false; if (isDestroyed()) return; mp3Chip.setEnabled(true); mp3Chip.setText("MP3"); toast(done); });
        });
    }
    /** The video MP3 is being made of now: {id, title}, or null (RunningWork: an update makes it again, into the same file). */
    static volatile String[] mp3Now;
    /**
     * The video's sound as an MP3 in 들퍼레/마이튜브 오디오, on the calling (worker) thread; what to say of it. Also what an
     * update starts again (RunningWork): the same video goes to the same name, never a second file.
     */
    static String makeMp3(android.content.Context app, String id, String title) {
        mp3Running = true; mp3Now = new String[]{id, title == null ? "" : title}; RunningWork.poke();
        String said; java.io.File file = null;
        try {
            file = YouTubeAudio.mp3(app, id, null);
            String name = mp3Name(title, id);
            try (java.io.InputStream in = new java.io.FileInputStream(file)) {
                SharedMediaOutput.save(app, "mytube-mp3-" + id + "-" + file.length(), SharedMediaOutput.AUDIO, name, "audio/mpeg", in, () -> {});
            }
            said = "들퍼레/" + SharedMediaOutput.AUDIO + "에 저장했어요 · " + name;
        } catch (Exception e) { said = "MP3를 만들지 못했어요" + (e.getMessage() == null || e.getMessage().isBlank() ? "" : ": " + e.getMessage()); }
        finally { YouTubeAudio.forget(file); mp3Running = false; mp3Now = null; RunningWork.poke(); }
        return said;
    }
    /**
     * The audio tools (Python, ffmpeg, yt-dlp) in the app's Linux, each step after the user says so, then then (for the MP3,
     * or 대본 보기 with Groq Whisper). why: what they are for, in the question.
     */
    void prepareAudio(String why, Runnable then) {
        if (!LinuxRuntime.supported(this)) { toast("이 휴대폰에서는 앱 안 리눅스를 쓸 수 없어서 오디오 도구를 쓸 수 없어요"); return; }
        if (!LinuxRuntime.installed(this)) { installLinuxThen(why, () -> prepareAudio(why, then)); return; }
        if (YouTubeAudio.mp3Ready(this)) { then.run(); return; }
        ui.confirm(why + "에는 앱 안 리눅스의 오디오 도구가 필요해요. 처음 한 번 Python·ffmpeg·yt-dlp를 받아요(몇십 MB, 몇 분). MP3 받기와, 자막 없는 영상을 Groq Whisper가 받아 적을 때 같이 써요.", "도구 받기", () -> {
            LabPython.prepare(this);
            LinuxTerminal.show(this, ui, "유튜브 오디오 도구 준비", "pacman으로 Python과 ffmpeg를, GitHub에서 yt-dlp를 받아요. 끝나면 닫아 주세요.", YouTubeAudio.installCommand(), null,
                () -> { if (!isDestroyed() && YouTubeAudio.mp3Ready(this)) then.run(); });
        }).show();
    }
    private void installLinuxForMp3() { installLinuxThen("MP3", this::saveMp3); }
    /** The app's Linux, put in after the user says so (as 연구실's 진행판 does), then then. */
    private void installLinuxThen(String why, Runnable then) {
        if (LinuxRuntime.busy) { toast("앱 안 리눅스를 설치하는 중이에요"); return; }
        if (LinuxRuntime.free(this) < LinuxRuntime.needed()) { toast("저장 공간이 부족해요. " + LinuxRuntime.mb(LinuxRuntime.needed()) + "가 필요해요."); return; }
        ui.confirm(why + "는 앱 안 리눅스(" + LinuxRuntime.DISTRIBUTION + ")에서 해요. 리눅스를 먼저 설치할까요? 다운로드 " + LinuxRuntime.mb(LinuxRuntime.ARCHIVE_BYTES) + ".", "리눅스 설치", () -> {
            mp3Busy = true; mp3Chip.setEnabled(false); mp3Chip.setText("리눅스 설치 중…");
            android.content.Context app = getApplicationContext();
            new Thread(() -> {
                String failed = null;
                try { LinuxRuntime.install(app, () -> {}); } catch (Exception e) { failed = e.getMessage() == null ? "설치하지 못했어요." : e.getMessage(); }
                String trouble = failed;
                main.post(() -> { mp3Busy = false; if (isDestroyed()) return; mp3Chip.setEnabled(true); mp3Chip.setText("MP3"); if (trouble != null) toast(trouble); else then.run(); });
            }, "gyeot-linux-install").start();
        }).show();
    }
    /** The video's title as a file name (no slashes, quotes or control characters), at most 80 characters. */
    private static String mp3Name(String title, String id) {
        String base = title == null ? "" : title.replaceAll("[\\\\/:*?\"<>|\\p{Cntrl}]+", " ").replaceAll("\\s+", " ").strip();
        if (base.length() > 80) base = base.substring(0, 80).strip();
        if (base.isEmpty() || base.equals(".") || base.equals("..")) base = id;
        return base + ".mp3";
    }

    // ── 요약한 영상 ────────────────────────────────────────────────────

    /** 요약한 영상: at the end of the 저장 row, the videos summed up or asked about here (VideoAskPanel keeps the last VideoChat.KEPT). */
    private Button summarizedChip() {
        Button chip = withAiMark(ui.smallChip("요약한 영상", this::showSummarized));
        chip.setBackground(ui.centeredCapsule(FILL, ui.dp(28))); chip.setPadding(ui.dp(12), 0, ui.dp(12), 0); chip.setTextColor(TEXT);
        chip.setContentDescription("요약한 영상 목록 보기");
        return chip;
    }
    /** The kept conversations are read off the main thread (the file once), then listed. */
    private void showSummarized() {
        android.content.Context app = getApplicationContext();
        work.execute(() -> { List<VideoChat.Kept> kept = VideoAskPanel.saved(app); main.post(() -> { if (!isFinishing() && !isDestroyed()) summarizedSheet(kept); }); });
    }
    /** All of them, newest first, one slim row each (a small frame, the title, channel · when); a tap plays it with its summary open. */
    private void summarizedSheet(List<VideoChat.Kept> kept) {
        List<VideoChat.Kept> newest = new ArrayList<>(kept); newest.sort((a, b) -> Long.compare(b.at(), a.at()));
        Ui.Sheet sheet = ui.selectionSheet("요약한 영상", newest.isEmpty() ? "영상에서 ‘요약’을 누르면 여기에 모여요" : "최근 " + newest.size() + "개 · 누르면 영상과 요약이 함께 열려요");
        sheet.primary.setVisibility(View.GONE);
        dialogs.add(sheet); sheet.setOnDismissListener(d -> dialogs.remove(sheet));
        List<MyTube.Video> videos = new ArrayList<>();
        for (VideoChat.Kept k : newest) videos.add(new MyTube.Video(k.id(), k.title(), k.channel(), "", "", "", ""));
        MyTube.Feed from = new MyTube.Feed("summarized", "요약한 영상", MyTube.Kind.VIDEOS, "", "", 0);
        for (int i = 0; i < newest.size(); i++) {
            VideoChat.Kept k = newest.get(i); int index = i;
            LinearLayout row = ui.row(); row.setPadding(ui.dp(4), ui.dp(5), ui.dp(4), ui.dp(5));
            ImageView frame = new ImageView(this); frame.setScaleType(ImageView.ScaleType.CENTER_CROP); frame.setBackground(ui.shape(FILL, 8)); frame.setClipToOutline(true);
            frame.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
            row.addView(frame, new LinearLayout.LayoutParams(ui.dp(64), ui.dp(36))); loadFrame(frame, k.id(), false);
            LinearLayout words = ui.column(); words.setPadding(ui.dp(10), 0, 0, 0);
            TextView title = ui.text(k.title().isBlank() ? "제목 없는 영상" : k.title(), 14, 560, TEXT); title.setSingleLine(true); title.setEllipsize(TextUtils.TruncateAt.END);
            TextView meta = ui.label(join(k.channel(), ago(k.at())), 12, MUTED); meta.setSingleLine(true); meta.setEllipsize(TextUtils.TruncateAt.END);
            words.addView(title); words.addView(meta);
            row.addView(words, new LinearLayout.LayoutParams(0, -2, 1));
            row.setContentDescription(title.getText() + ", " + meta.getText() + ". 누르면 영상과 요약이 함께 열려요");
            row.setOnClickListener(v -> { sheet.dismiss(); player.play(from, videos, index); player.attach(screen); summarize(videos.get(index)); });
            Ui.pressable(row, true);
            sheet.body.addView(row, new LinearLayout.LayoutParams(-1, -2));
        }
        sheet.show();
    }
    private LinearLayout.LayoutParams chipAfter() { LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(-2, -2); p.rightMargin = ui.dp(8); return p; }
    /** 추천 · 저장 at the start of their rows, the same width so both rows' chips line up. */
    private void rowLabel(LinearLayout row, String name) {
        TextView label = ui.text(name, 12, 650, MUTED); label.setGravity(Gravity.CENTER_VERTICAL);
        row.addView(label, new LinearLayout.LayoutParams(ui.dp(34), ui.dp(36)));
    }
    /**
     * Older shapes into today's: shorter names (저장한 영상 → 저장, 내 취향 음악 → 내 음악), the older 저장 feed a 저장 목록, and the
     * 라이브 채널 saved before into a 저장 목록 ‘라이브’ that shows their broadcasts on air.
     */
    private void migrate() {
        try {
            for (MyTube.Feed f : book.feeds()) {
                if (f.saved() && book.mine(f.id())) continue; // a name 준 gave stays
                String name = MyTube.RENAMED.getOrDefault(f.name(), f.name());
                boolean toList = MyTube.SAVED_FEED_NAME.equals(name) && !f.saved();
                if (toList) book.save(new MyTube.Feed(f.id(), name, MyTube.Kind.SAVED, "직접 저장한 영상", "", 0));
                else if (!name.equals(f.name())) book.save(new MyTube.Feed(f.id(), name, f.kind(), f.about(), f.channel(), f.days()));
            }
            List<MyTube.Channel> earlier = book.channels();
            if (!earlier.isEmpty()) {
                MyTube.Feed live = null; for (MyTube.Feed f : book.feeds()) if (f.saved() && "라이브".equals(f.name())) live = f;
                if (live == null) live = book.save(MyTube.savedList("라이브"));
                for (MyTube.Channel c : earlier) book.addSource(live.id(), c);
                book.liveWatch(live.id(), true);
                for (MyTube.Channel c : earlier) book.removeChannel(c.id());
            }
            // Lists from before carry no mark of whose they are (the old screen made and renamed lists for 준 too): his, but 저장, once.
            book.claimLists();
            // 저장 used to be pinned first in the 저장 row; 준 orders the row now, so it starts where it showed, once.
            if (!store.settings.getBoolean(LIST_ORDER, false)) {
                MyTube.Feed kept = book.list(MyTube.SAVED_FEED_NAME);
                if (kept != null) book.orderLists(List.of(kept.id()));
                store.settings.edit().putBoolean(LIST_ORDER, true).apply();
            }
        } catch (Exception ignored) {}
    }
    /** The 저장 row's order is 준's (set once from the old one, 저장 first). */
    static final String LIST_ORDER = "mytubeListOrder";
    /** Every channel kept in a 저장 목록 (for 라이브 by name). */
    private List<MyTube.Channel> savedChannels() {
        List<MyTube.Channel> out = new ArrayList<>(book.channels());
        for (MyTube.Feed f : book.feeds()) if (f.saved()) out.addAll(book.sources(f.id()));
        return out;
    }
    /** Lines with nothing to say take no room (a search has no 고른 때, a fresh one no count yet). */
    private void tidyHeadings() { for (TextView t : new TextView[]{about, when}) t.setVisibility(t.getText().length() == 0 ? View.GONE : View.VISIBLE); }
    private void starters() {
        LinearLayout group = ui.group();
        for (MyTube.Feed s : MyTube.starters()) ui.addRow(group, ui.listRow(R.drawable.ic_add, ACCENT, s.name(), s.kind().label + " · " + s.about(), ui.chevron(), () -> {
            if (s.kind() == MyTube.Kind.VIDEOS) { editFeed(s); return; } // needs the channel it is measured against
            try { MyTube.Feed saved = book.save(s); feedId = saved.id(); render(); refresh(); organizeSoon(); } catch (Exception e) { toast(e.getMessage()); }
        }), true);
        list.addView(group);
    }
    private View videoRow(MyTube.Video v, Runnable play) {
        LinearLayout row = ui.row(); row.setGravity(Gravity.TOP); row.setPadding(0, ui.dp(8), 0, ui.dp(8)); row.setTag(v.id());
        ImageView frame = new ImageView(this); frame.setScaleType(ImageView.ScaleType.CENTER_CROP); frame.setBackground(ui.shape(FILL, 12)); frame.setClipToOutline(true);
        frame.setContentDescription("영상 중간 장면");
        row.addView(frame, new LinearLayout.LayoutParams(ui.dp(132), ui.dp(74)));
        loadFrame(frame, v.id(), v.live());
        LinearLayout text = ui.column(); text.setPadding(ui.dp(12), 0, 0, 0);
        TextView title = ui.text(v.title(), 14, 600, TEXT); title.setMaxLines(2); title.setEllipsize(TextUtils.TruncateAt.END);
        // A broadcast on air: 실시간 in the accent where its length would be, with how many watch.
        TextView line = ui.label(v.live() ? join(v.channel(), "● 실시간 방송", v.views()) : v.shortForm() ? join(v.channel(), "쇼츠", v.views()) : join(v.channel(), v.published(), v.length(), byViews ? v.views() : ""), 12, v.live() ? ACCENT : MUTED);
        line.setSingleLine(true); line.setEllipsize(TextUtils.TruncateAt.END);
        text.addView(title); text.addView(line);
        if (!v.reason().isEmpty()) { TextView why = ui.label(v.reason(), 12, ACCENT); why.setMaxLines(2); text.addView(why); }
        row.addView(text, new LinearLayout.LayoutParams(0, -2, 1));
        row.setOnClickListener(view -> play.run()); Ui.pressable(row, false);
        // 길게 누르면 내용 정리 (what the video says, without playing it).
        row.setOnLongClickListener(view -> { summarize(v); return true; });
        row.setContentDescription(v.title() + ", " + line.getText() + (v.reason().isEmpty() ? "" : ", " + v.reason()) + ". 누르면 여기서부터 재생, 길게 누르면 내용 정리");
        return row;
    }
    /** The row of what plays now stands out. */
    private void markPlaying() {
        MyTube.Video now = player.current(); MyTube.Feed playingFeed = player.feed(); MyTube.Feed shown = feed();
        String shownId = searched != null ? MyTube.SEARCH_FEED : shown == null ? "" : shown.id();
        boolean here = playingFeed != null && playingFeed.id().equals(shownId);
        for (int i = 0; i < list.getChildCount(); i++) {
            View row = list.getChildAt(i);
            row.setBackground(here && now != null && now.id().equals(row.getTag()) ? ui.shape(ACCENT_SOFT, 14) : null);
        }
    }
    private void playFrom(int index) {
        MyTube.Feed f = feed(); if (f == null) return;
        List<MyTube.Video> videos = book.videos(f.id());
        if (videos.isEmpty()) { refresh(); return; }
        player.play(f, videos, index); player.attach(screen); showPlayer();
    }
    private void playFound(int index) {
        List<MyTube.Video> rows = shownList(); if (searched == null || rows.isEmpty() || index >= rows.size()) return;
        // A Short opens in YouTube's own Shorts screen (vertical, swipe for the next).
        if (rows.get(index).shortForm()) { player.browse(MyTube.shortsPage(rows.get(index).id())); player.attach(screen); showPlayer(); scroll.smoothScrollTo(0, 0); return; }
        player.play(MyTube.searchFeed(searched), rows, index); player.attach(screen); showPlayer();
    }
    /** What the list shows: as found, or by views. */
    private List<MyTube.Video> shownList() { return byViews ? MyTube.byViews(found) : found; }
    /** The slim row over a search's or a channel's list: 모두 재생, 동영상|쇼츠(|라이브), 최신|조회수 (관련|조회수 for a search), 유튜브 화면, 닫기. */
    private void renderListTools() {
        listTools.removeAllViews();
        if (!found.isEmpty() && !"shorts".equals(listKind)) addTool(searchPlayAll);
        boolean channel = shownChannel != null;
        String[] kinds = channel ? new String[]{"동영상", "쇼츠", "라이브"} : new String[]{"동영상", "쇼츠"};
        int kindAt = "shorts".equals(listKind) ? 1 : "live".equals(listKind) ? 2 : 0;
        addTool(ui.switcher(kinds, kindAt, i -> { String next = i == 1 ? "shorts" : i == 2 ? "live" : "videos"; if (!next.equals(listKind)) { listKind = next; reload(); } }));
        addTool(ui.switcher(new String[]{channel ? "최신" : "관련", "조회수"}, byViews ? 1 : 0, i -> { boolean views = i == 1; if (views != byViews) { byViews = views; render(); } }));
        // A channel shown: 저장 into a 저장 목록 (with 라이브만 보기, its broadcasts on air show there).
        if (channel) { MyTube.Channel shownNow = shownChannel; Button[] keep = {null}; keep[0] = withIcon(ui.smallChip("저장", () -> saveChannel(shownNow, keep[0])), R.drawable.ic_add); addTool(keep[0]); }
        // YouTube itself: the channel's own page (인기순, playlists, community …) or the full results (every kind).
        Button youtube = withIcon(ui.smallChip(channel ? "채널 화면" : "유튜브에서", () -> {
            player.browse(channel ? MyTube.channelPage(shownChannel.path()) : MyTube.resultsPage(searched)); player.attach(screen); showPlayer(); scroll.smoothScrollTo(0, 0);
        }), R.drawable.ic_globe);
        youtube.setContentDescription(channel ? "유튜브 채널 화면 열기 · 인기순·재생목록도 볼 수 있어요" : "유튜브 검색 화면 열기");
        addTool(youtube);
        Button close = withIcon(ui.smallChip("닫기", this::closeSearch), R.drawable.ic_close); close.setContentDescription(channel ? "채널 닫기" : "검색 닫기"); addTool(close);
    }
    private void addTool(View tool) {
        LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(-2, -2); p.rightMargin = ui.dp(6);
        if (tool.getParent() instanceof android.view.ViewGroup g) g.removeView(tool);
        listTools.addView(tool, p);
    }
    /** The list again for the kind chosen (a search's videos or Shorts; a channel's videos, Shorts or broadcasts). */
    private void reload() {
        String w = searched; MyTube.Channel c = shownChannel; String kind = listKind;
        if (w == null) return;
        int ticket = ++searchTicket; searching = true; found = List.of(); foundChannels = List.of(); render();
        status((c != null ? "‘" + c.title() + "’ " : "‘" + w + "’ ") + ("shorts".equals(kind) ? "쇼츠" : "live".equals(kind) ? "라이브" : "영상") + " 불러오는 중"); revealResults();
        work.execute(() -> {
            List<MyTube.Video> got; String why = null;
            try {
                if (c != null) got = "shorts".equals(kind) ? MyTubeClient.channelShorts(c.path(), c.title(), cancel) : "live".equals(kind) ? MyTubeClient.channelLive(c.path(), cancel) : MyTubeClient.channelVideos(c.path(), cancel);
                else got = "shorts".equals(kind) ? MyTubeClient.searchShorts(w, cancel) : MyTubeClient.search(w, cancel);
            } catch (Exception e) { got = List.of(); why = friendly(e, "불러오지 못했어요."); }
            List<MyTube.Channel> channels = c == null && "videos".equals(kind) && why == null ? MyTubeClient.channels(w, cancel) : List.of();
            List<MyTube.Video> result = got; String failure = why;
            main.post(() -> {
                if (destroyed || ticket != searchTicket) return;
                searching = false; found = result; foundChannels = channels;
                status(failure != null ? failure : result.isEmpty() ? "보여 줄 영상이 없어요." : "");
                render(); revealResults();
            });
        });
    }
    /** 직접 검색 (or a link: that video at once). */
    /** The magnifier: the search box comes out on its own line, ready to type in. */
    private void openSearch() {
        searchOpened = true; searchLooks();
        searchBox.requestFocus();
        android.view.inputmethod.InputMethodManager keyboard = getSystemService(android.view.inputmethod.InputMethodManager.class);
        if (keyboard != null) searchBox.post(() -> keyboard.showSoftInput(searchBox, 0));
        showPlayer();
    }
    /** Folds the search box back into the magnifier (clear: its words go too); with no video it stays open (searchLooks). */
    private void foldSearch(boolean clear) {
        if (clear) searchBox.setText("");
        android.view.inputmethod.InputMethodManager keyboard = getSystemService(android.view.inputmethod.InputMethodManager.class);
        if (keyboard != null) keyboard.hideSoftInputFromWindow(searchBox.getWindowToken(), 0);
        searchOpened = false;
        if (searchBox.hasFocus()) searchBox.clearFocus();
        searchLooks();
        main.post(this::showPlayer);
    }
    /** The search box opened by the magnifier (folded again by a search, ✕ or leaving it empty). */
    private boolean searchOpened;
    /**
     * Whether the search box shows: always while no video plays (searching is what there is to do then), else only when the
     * magnifier opened it or it is in use; the magnifier and ✕ show when it can fold.
     */
    private void searchLooks() {
        boolean video = playerCard != null && playerCard.getVisibility() == View.VISIBLE;
        boolean open = !video || searchOpened || searchBox.hasFocus();
        searchBar.setVisibility(open ? View.VISIBLE : View.GONE);
        if (lensButton != null) lensButton.setVisibility(open ? View.GONE : View.VISIBLE);
        if (foldButton != null) foldButton.setVisibility(video ? View.VISIBLE : View.GONE);
    }
    private void search(String words) { search(words, false, null); }
    /** playFirst: the best match plays at once (마이튜브 AI's play); done hears what came of it. */
    private void search(String words, boolean playFirst, java.util.function.Consumer<String> done) {
        String w = words == null ? "" : words.strip(); if (w.isEmpty()) { if (done != null) done.accept(""); return; }
        android.view.inputmethod.InputMethodManager keyboard = getSystemService(android.view.inputmethod.InputMethodManager.class);
        if (keyboard != null) keyboard.hideSoftInputFromWindow(searchBox.getWindowToken(), 0);
        searchBox.clearFocus();
        // Searched: the box folds back into the magnifier; the results show below.
        foldSearch(false);
        String linked = MyTube.linkedVideo(w);
        // A new search: no channel shown; Shorts stay Shorts if that is what was being looked at.
        shownChannel = null; if ("live".equals(listKind)) listKind = "videos"; boolean shorts = "shorts".equals(listKind) && linked.isEmpty();
        // At once: the results' place shows the search and that it is looking, scrolled into view.
        int ticket = ++searchTicket; searching = true;
        searched = linked.isEmpty() ? w : "영상 주소"; found = List.of(); foundChannels = List.of(); render();
        status(linked.isEmpty() ? "‘" + w + "’ 찾는 중" : "영상을 여는 중"); revealResults();
        work.execute(() -> {
            List<MyTube.Video> got; String why = null;
            try { got = !linked.isEmpty() ? List.of(MyTubeClient.video(linked, cancel)) : shorts ? MyTubeClient.searchShorts(w, cancel) : MyTubeClient.search(w, cancel); }
            catch (Exception e) { got = List.of(); why = friendly(e, "찾지 못했어요."); }
            // A channel's name searched: the channel too, above the videos.
            List<MyTube.Channel> channels = linked.isEmpty() && !shorts && why == null ? MyTubeClient.channels(w, cancel) : List.of();
            List<MyTube.Video> result = got; String failure = why;
            main.post(() -> {
                if (destroyed) return;
                if (ticket != searchTicket) { if (done != null) done.accept("검색을 바꿨어요"); return; } // closed, or a newer search
                searching = false;
                status(failure != null ? failure : result.isEmpty() ? "찾은 영상이 없어요. 다른 말로 찾아보세요." : "");
                searched = linked.isEmpty() ? w : "영상 주소"; found = result; foundChannels = channels; render(); revealResults();
                boolean play = (!linked.isEmpty() || playFirst) && !result.isEmpty();
                if (play) playFound(0);
                if (done != null) done.accept(failure != null ? failure : result.isEmpty() ? "‘" + w + "’로 찾은 영상이 없어요"
                    : play ? "재생: " + result.get(0).title() : "‘" + w + "’ 검색 결과 " + result.size() + "개");
            });
        });
    }
    /**
     * 저장: the playing video into the 저장 목록 it fits, chosen by 마이튜브 AI from each list's name and what is in it (or a new
     * list it names, made at once); without an AI, the list 저장. Named (the AI's {"do":"save","list":"운동"}), into that list,
     * also when said as ‘운동 목록’ or ‘운동 영상’ (MyTubeBook.listToSave), made when there is none: then it is 준's. It goes to
     * the top of the list and counts as liked there; the AI never renames one.
     */
    private void saveCurrent() { saveCurrent(null, null); }
    private void saveCurrent(String listNamed, java.util.function.Consumer<String> done) {
        MyTube.Video v = player.current(); if (v == null) { if (done != null) done.accept("재생 중인 영상이 없어요"); return; }
        boolean named = listNamed != null && !listNamed.isBlank();
        status(named ? "‘" + listNamed.strip() + "’에 저장하는 중" : "어느 목록에 넣을지 고르는 중");
        // On the lists' line, never behind the network (검토: it waited on work behind the pictures, and leaving dropped it);
        // only the AI's choice waits on work, and its answer comes back here.
        edits.execute(() -> {
            if (named) { keepSaved(v, null, () -> book.listToSave(listNamed), done); return; }
            if (MyTubeClient.myTubeModel(store).isEmpty()) { keepSaved(v, null, null, done); return; } // no AI: 저장
            List<MyTube.Feed> lists = book.lists();
            SavePick ask = new SavePick(v, lists, MyTube.saveListInput(lists, book::pinned, v), done);
            try { work.execute(ask); } catch (java.util.concurrent.RejectedExecutionException closed) { keepSaved(v, null, null, done); }
        });
    }
    /** 마이튜브 AI choosing the list for a 저장 (network, on work); whatever comes of it goes to savePicked. */
    private final class SavePick implements Runnable {
        final MyTube.Video video; final List<MyTube.Feed> lists; final String asked; final java.util.function.Consumer<String> done;
        SavePick(MyTube.Video video, List<MyTube.Feed> lists, String asked, java.util.function.Consumer<String> done) { this.video = video; this.lists = lists; this.asked = asked; this.done = done; }
        @Override public void run() {
            MyTube.SavePick pick = null;
            try { pick = MyTube.savePick(MyTubeClient.askMyTube(store, MyTube.SAVE, asked, cancel), lists); } catch (Exception noChoice) { /* 저장 */ }
            savePicked(video, pick, done);
        }
    }
    /** The AI's choice for a 저장 (null: none, or the screen closed first), kept on the lists' line. */
    void savePicked(MyTube.Video v, MyTube.SavePick pick, java.util.function.Consumer<String> done) { edits.execute(() -> keepSaved(v, pick, null, done)); }
    /**
     * A 저장 kept (on edits): into the list named, else the one the AI chose as it is now (deleted while it chose: 저장, and said),
     * else a new list it named (not 준's), else 저장. done (the AI's) hears it even when the screen has closed meanwhile.
     */
    private void keepSaved(MyTube.Video v, MyTube.SavePick pick, Change<MyTube.Feed> named, java.util.function.Consumer<String> done) {
        String said; MyTube.Feed target = null;
        try {
            String gone = null;
            if (named != null) target = named.run();
            else if (pick != null && pick.feed() != null) { target = book.feed(pick.feed().id()); if (target == null) gone = pick.feed().name(); }
            // A new name: the list there by that name (spaces aside), else a new one at the end of the row (not 준's).
            else if (pick != null && pick.made() != null) target = book.makeList(pick.made().name(), false);
            if (target == null) target = book.makeList(MyTube.SAVED_FEED_NAME, false);
            book.keep(target.id(), v.because("직접 저장"));
            said = (gone == null ? "" : "‘" + gone + "’ 목록이 지워져서 ") + "‘" + target.name() + "’ 목록에 저장했어요" + (hiddenIn(target, v) ? SHOWN_IN_EDIT : "")
                + (done == null ? " · 다른 목록은 ‘저장됨’을 눌러요" : "");
        } catch (Exception e) { said = "저장하지 못했어요" + (e.getMessage() == null ? "." : " · " + e.getMessage()); target = null; }
        String told = said; MyTube.Feed into = target;
        main.post(() -> {
            if (done != null) done.accept(told);
            if (destroyed) return;
            status("");
            if (into != null) { savedFor = v.id(); savedWhere = into; }
            if (done == null) toast(told);
            render(); showPlayer();
            if (into != null && v.live()) keepChannelOf(into, v);
        });
    }
    /** The app's own words for a failure; a network error's ("Connection refused", a timeout) becomes a Korean one. */
    static String friendly(Exception e, String fallback) {
        String said = e.getMessage();
        if (said != null && said.codePoints().anyMatch(c -> Character.UnicodeScript.of(c) == Character.UnicodeScript.HANGUL)) return said;
        if (e instanceof java.io.IOException) return "유튜브에 연결하지 못했어요. 인터넷 연결을 확인하고 다시 해 주세요.";
        return fallback;
    }
    // ── 피드 목록 자동 정리 ─────────────────────────────────────────────────
    /** A feed was added: the list is put in order by 마이튜브 AI shortly after (quietly; nothing happens without an AI). */
    private void organizeSoon() { main.removeCallbacks(organizer); main.postDelayed(organizer, 1500); }
    private final Runnable organizer = () -> { if (!destroyed && book.feeds().size() >= 2) organize(null); };
    /** 정리: the feeds in an order that makes sense (related ones together), unclear names made clear; never dropped or merged. */
    private void organize(java.util.function.Consumer<String> done) {
        List<MyTube.Feed> feeds = new ArrayList<>(); for (MyTube.Feed f : book.feeds()) if (!f.saved()) feeds.add(f); // the 추천 row only
        if (feeds.size() < 2) { if (done != null) done.accept("정리할 피드가 아직 적어요"); return; }
        work.execute(() -> {
            String said;
            try {
                MyTube.Order order = MyTube.order(MyTubeClient.askMyTube(store, MyTube.ORGANIZE, MyTube.organizeInput(feeds), cancel), feeds);
                book.arrange(order.ids(), order.renames());
                said = "피드 목록을 정리했어요" + (order.renames().isEmpty() ? "" : " · 이름 " + order.renames().size() + "개를 알아보기 쉽게 바꿨어요");
            } catch (Exception e) { said = done == null ? null : MyTubeActivity.friendly(e, "피드 목록을 정리하지 못했어요."); }
            String told = said;
            main.post(() -> { if (destroyed) return; render(); if (done != null) done.accept(told == null ? "" : told); });
        });
    }

    // ── 마이튜브 AI's actions (MyTubeChat; 음성 대화 through VoiceTargets.mytube) ──
    @Override public String input(String asked, List<String> conversation) {
        MyTube.Feed playing = player.feed(); MyTube.Feed shown = feed();
        List<MyTube.Video> onScreen = searched != null ? found : shown == null ? List.of() : book.videos(shown.id());
        return MyTube.agentInput(asked, book.feeds(), player.current(), playing == null ? "" : playing.name(), player.status(), onScreen, conversation, java.time.LocalDate.now().toString());
    }
    @Override public void act(org.json.JSONObject a, java.util.function.Consumer<String> done) {
        String what = a.optString("do");
        switch (what) {
            case "search" -> search(a.optString("query"), false, done);
            case "play" -> {
                String link = MyTube.linkedVideo(a.optString("link")), id = a.optString("video").strip();
                if (!link.isEmpty()) { search(a.optString("link"), true, done); return; }
                if (!id.isEmpty()) {
                    // A video the screen lists: it plays from there, with the rest after it.
                    if (searched != null) for (int i = 0; i < found.size(); i++) if (found.get(i).id().equals(id)) { int at = i; playFound(at); done.accept("재생: " + found.get(at).title()); return; }
                    for (MyTube.Feed f : book.feeds()) { List<MyTube.Video> vs = book.videos(f.id()); for (int i = 0; i < vs.size(); i++) if (vs.get(i).id().equals(id)) { feedId = f.id(); searched = null; render(); int at = i; playFrom(at); done.accept("재생: " + vs.get(at).title()); return; } }
                    search("https://www.youtube.com/watch?v=" + id, true, done); return;
                }
                search(a.optString("query"), true, done);
            }
            case "play_live" -> {
                String named = a.optString("channel").strip();
                MyTube.Channel saved = MyTube.channelNamed(savedChannels(), named);
                if (saved != null) { playLive(saved, done); return; }
                if (named.isEmpty()) { done.accept("어느 채널의 라이브인지 몰라요"); return; }
                work.execute(() -> {
                    List<MyTube.Channel> channels = MyTubeClient.channels(named, cancel);
                    main.post(() -> { if (destroyed) return; if (channels.isEmpty()) done.accept("‘" + named + "’ 채널을 찾지 못했어요"); else playLive(channels.get(0), done); });
                });
            }
            case "play_results" -> { if (searched == null || found.isEmpty()) { done.accept("보이는 검색 결과가 없어요"); return; } int at = Math.max(0, Math.min(found.size() - 1, a.optInt("from"))); playFound(at); done.accept("재생: " + found.get(at).title()); }
            case "play_feed", "refresh" -> {
                MyTube.Feed f = MyTube.feedNamed(book.feeds(), a.optString("feed")); if (f == null) { done.accept("‘" + a.optString("feed") + "’ 피드를 찾지 못했어요"); return; }
                searched = null; feedId = f.id(); render();
                if ("refresh".equals(what)) { refresh(); done.accept("‘" + f.name() + "’를 새로 고르는 중이에요"); return; }
                if (book.videos(f.id()).isEmpty() || System.currentTimeMillis() - book.refreshedAt(f.id()) > f.freshMs()) { playWhenReady = true; refresh(); done.accept("‘" + f.name() + "’를 골라서 틀게요"); }
                else { playFrom(0); done.accept("‘" + f.name() + "’ 재생"); }
            }
            case "list_create" -> makeListAsked(a.optString("name"), done);
            case "feed_create" -> {
                // A 저장 목록 asked as a feed: a list, made empty (nothing is chosen into it).
                if (MyTube.Kind.SAVED.name().equalsIgnoreCase(a.optString("kind").strip())) { makeListAsked(a.optString("name"), done); return; }
                MyTube.Feed made = MyTube.feedFrom(a); if (made == null) { done.accept("피드 이름이 없어서 만들지 않았어요"); return; }
                try {
                    MyTube.Feed saved = book.save(made); searched = null; feedId = saved.id(); render();
                    playWhenReady = a.optBoolean("play"); refresh(); organizeSoon();
                    done.accept("새 피드 ‘" + saved.name() + "’" + saved.periodNote() + "를 만들고 고르는 중이에요");
                } catch (Exception e) { done.accept("피드를 만들지 못했어요 · " + e.getMessage()); }
            }
            case "feed_edit" -> {
                // By its id or exact name; a near name only among the 추천 feeds, never onto one of 준's lists.
                MyTube.Feed f = MyTube.feedToChange(book.feeds(), a.optString("feed")); if (f == null) { done.accept("‘" + a.optString("feed") + "’ 피드를 찾지 못했어요"); return; }
                if (f.saved()) { renameAsked(f, a, done); return; }
                MyTube.Feed changed = MyTube.feedEdited(f, a);
                if (changed.equals(f)) { done.accept("‘" + f.name() + "’에서 바꿀 내용이 없었어요"); return; }
                try {
                    MyTube.Feed saved = book.save(changed); searched = null; feedId = saved.id();
                    boolean gathers = !changed.about().equals(f.about()) || !changed.channel().equals(f.channel()) || changed.window() != f.window();
                    if (gathers) book.stale(saved.id());
                    render(); if (gathers) refresh();
                    StringBuilder note = new StringBuilder("‘" + saved.name() + "’ 피드를 고쳤어요");
                    if (!changed.name().equals(f.name())) note.append(" · 이름 ‘").append(f.name()).append("’ → ‘").append(changed.name()).append("’");
                    if (!changed.about().equals(f.about())) note.append(" · 수집: ").append(changed.about());
                    if (changed.window() != f.window()) note.append(" · 기간 ").append(changed.window() > 0 ? "최근 " + MyTube.period(changed.window()) : MyTube.period(0));
                    if (!changed.channel().equals(f.channel())) note.append(" · 기준 채널 ").append(changed.channel().isEmpty() ? "없음" : changed.channel());
                    if (gathers) note.append(" · 새로 고르는 중");
                    done.accept(note.toString());
                } catch (Exception e) { done.accept("피드를 고치지 못했어요 · " + e.getMessage()); }
            }
            case "feed_delete" -> {
                MyTube.Feed f = MyTube.feedToChange(book.feeds(), a.optString("feed")); if (f == null) { done.accept("‘" + a.optString("feed") + "’ 피드를 찾지 못했어요"); return; }
                // Asked first, always (a 저장 목록 says what goes with it): the AI never deletes a list or a feed by itself.
                askDelete(f, done);
            }
            case "organize_feeds" -> organize(done);
            case "control" -> {
                if (!player.active()) { done.accept("재생 중인 영상이 없어요"); return; }
                switch (a.optString("action")) {
                    case "pause" -> { player.pause(); done.accept("멈췄어요"); }
                    case "resume" -> { player.resume(); done.accept("다시 재생해요"); }
                    case "next" -> { player.next(); done.accept("다음 영상"); }
                    case "previous" -> { player.previous(); done.accept("이전 영상"); }
                    case "stop" -> { player.stop(); done.accept("재생을 끝냈어요"); }
                    case "like" -> { if (!player.liked()) player.like(); done.accept("좋아요를 눌렀어요"); }
                    case "skip" -> { player.skip(); done.accept("다음 추천에서 빼고 넘겼어요"); }
                    default -> done.accept("");
                }
            }
            case "save" -> saveCurrent(a.optString("list"), done);
            case "capture" -> player.capture(done);
            case "summary" -> { MyTube.Video v = player.current(); if (v == null) { done.accept("재생 중인 영상이 없어요"); return; } summarize(v); done.accept("내용 정리를 열었어요"); }
            case "quality" -> { String code = a.optString("value"); int at = MyTube.qualityIndex(code); player.quality(MyTube.QUALITY_CODES[at]); done.accept("화질 · " + MyTube.QUALITY_LABELS[at]); }
            case "background" -> { boolean on = a.optBoolean("on"); store.settings.edit().putBoolean(MyTubePlayer.BACKGROUND, on).apply(); if (on && player.playing()) MyTubeService.start(this); if (!on) MyTubeService.stop(this); done.accept(on ? "화면이 꺼져도 계속 재생해요" : "화면을 떠나면 멈춰요"); }
            default -> done.accept("");
        }
    }
    /** The AI's list_create (and feed_create of a 저장 목록): an empty list, 준's (he asked for it), shown at once. */
    private void makeListAsked(String name, java.util.function.Consumer<String> done) {
        if (name == null || name.isBlank()) { done.accept("목록 이름이 없어서 만들지 않았어요"); return; }
        change(() -> { boolean was = book.list(name) != null; return new Made(book.makeList(name, true), was); }, made -> {
            searched = null; feedId = made.list().id(); render(); scrollToChip(made.list());
            done.accept(made.was() ? "‘" + made.list().name() + "’ 목록은 이미 있어요" : "‘" + made.list().name() + "’ 목록을 만들었어요 · 영상의 ‘저장’을 길게 누르거나 ‘" + made.list().name() + "에 저장해’처럼 말하면 넣어요");
        }, why -> done.accept("‘" + name.strip() + "’ 목록을 만들지 못했어요" + (why.isEmpty() ? "" : " · " + why)));
    }
    /**
     * The AI's feed_edit on a 저장 목록: only its name can change (it gathers nothing). A list 준 made is renamed only once he
     * says so (asked once); one the AI named while saving is renamed at once.
     */
    private void renameAsked(MyTube.Feed f, org.json.JSONObject a, java.util.function.Consumer<String> done) {
        String name = a.optString("name").strip();
        if (name.isEmpty() || MyTube.nameKey(name).equals(MyTube.nameKey(f.name()))) {
            done.accept("저장 목록 ‘" + f.name() + "’에는 직접 저장한 영상만 담겨요 · 바꿀 수 있는 건 이름이에요"); return;
        }
        Runnable rename = () -> change(() -> book.renameList(f.id(), name), renamed -> done.accept("‘" + f.name() + "’ 목록 이름을 ‘" + renamed.name() + "’(으)로 바꿨어요"),
            why -> done.accept("‘" + f.name() + "’ 목록 이름을 바꾸지 못했어요" + (why.isEmpty() ? "" : " · " + why)));
        if (!book.mine(f.id())) { rename.run(); return; }
        boolean[] answered = {false};
        android.app.AlertDialog d = Ui.dialog(this).setTitle("‘" + f.name() + "’ 목록 이름을 ‘" + name + "’(으)로 바꿀까요?")
            .setMessage("직접 만든 목록이라 AI가 바꾸기 전에 물어봐요.").setNegativeButton("그대로 두기", null)
            .setPositiveButton("바꾸기", (x, w) -> { answered[0] = true; rename.run(); }).create();
        dialogs.add(d);
        d.setOnDismissListener(x -> { dialogs.remove(d); if (!answered[0]) done.accept("‘" + f.name() + "’ 목록 이름은 그대로 뒀어요"); });
        d.show();
    }
    /** 음성 대화's mytube_do: the actions in order, each outcome kept (and written in the conversation), then finished. */
    void runAll(List<org.json.JSONObject> list, List<String> outcomes, Runnable finished) {
        runFrom(list, 0, outcomes, finished);
    }
    private void runFrom(List<org.json.JSONObject> list, int at, List<String> outcomes, Runnable finished) {
        if (at >= list.size() || destroyed) { finished.run(); return; }
        act(list.get(at), outcome -> {
            if (outcome != null && !outcome.isBlank()) { outcomes.add(outcome); try { book.say("note", outcome, false); } catch (Exception ignored) {} chatChanged(); }
            runFrom(list, at + 1, outcomes, finished);
        });
    }
    /** 음성 대화: a spoken line of the conversation was written; the card shows it. */
    void chatChanged() { if (chat != null && !destroyed) chat.render(); }

    private void closeSearch() { searchTicket++; searching = false; searched = null; found = List.of(); foundChannels = List.of(); shownChannel = null; listKind = "videos"; byViews = false; searchBox.setText(""); status(""); render(); }
    /** Brings the results' heading to the top of the list (the search box stays a short scroll up). */
    private void revealResults() {
        scroll.post(() -> { if (!destroyed) scroll.smoothScrollTo(0, Math.max(0, header.getTop() - ui.dp(6))); });
    }
    /** A channel the search found: its picture, name, handle and subscribers; a tap shows its newest videos. */
    private View channelRow(MyTube.Channel c) {
        LinearLayout row = ui.row(); row.setGravity(Gravity.CENTER_VERTICAL); row.setPadding(0, ui.dp(8), 0, ui.dp(8));
        ImageView face = new ImageView(this); face.setScaleType(ImageView.ScaleType.CENTER_CROP);
        android.graphics.drawable.GradientDrawable round = new android.graphics.drawable.GradientDrawable(); round.setShape(android.graphics.drawable.GradientDrawable.OVAL); round.setColor(FILL);
        face.setBackground(round); face.setClipToOutline(true); face.setContentDescription(c.title() + " 채널 사진");
        LinearLayout.LayoutParams faceAt = new LinearLayout.LayoutParams(ui.dp(56), ui.dp(56)); faceAt.leftMargin = ui.dp(38); faceAt.rightMargin = ui.dp(50);
        row.addView(face, faceAt);
        if (!c.picture().isEmpty()) loadPicture(face, c.picture());
        LinearLayout text = ui.column();
        TextView name = ui.text(c.title(), 15, 650, TEXT); name.setSingleLine(true); name.setEllipsize(TextUtils.TruncateAt.END);
        TextView line = ui.label(join(c.handle(), c.subscribers()), 12, MUTED); line.setSingleLine(true); line.setEllipsize(TextUtils.TruncateAt.END);
        text.addView(name); text.addView(line);
        row.addView(text, new LinearLayout.LayoutParams(0, -2, 1));
        // ● 라이브: its broadcast on air now; 저장: one tap from the top of 마이튜브 from now on.
        Button live = withIcon(ui.smallChip("라이브", () -> playLive(c, this::toast)), R.drawable.ic_play); live.setTextColor(ACCENT);
        boolean saved = savedChannels().stream().anyMatch(k -> k.path().equalsIgnoreCase(c.path()));
        Button[] held = {null}; held[0] = ui.smallChip(saved ? "저장됨" : "저장", () -> saveChannel(c, held[0])); Button keep = held[0];
        LinearLayout.LayoutParams gap = new LinearLayout.LayoutParams(-2, -2); gap.leftMargin = ui.dp(6);
        row.addView(live, new LinearLayout.LayoutParams(-2, -2)); row.addView(keep, gap);
        row.setOnClickListener(v -> openChannel(c)); Ui.pressable(row, false);
        row.setContentDescription(c.title() + " 채널, " + line.getText() + ". 누르면 이 채널의 최신 영상");
        return row;
    }
    /** 라이브 채널 above the feeds: ● and the name, a tap to its broadcast; a long press takes it off. */
    private void renderLiveChannels() {
        List<MyTube.Channel> saved = book.channels();
        liveChannels.removeAllViews(); liveScroll.setVisibility(saved.isEmpty() ? View.GONE : View.VISIBLE);
        for (MyTube.Channel c : saved) {
            Button chip = ui.smallChip("● " + c.title(), () -> playLive(c, this::toast)); chip.setTextColor(ACCENT);
            chip.setContentDescription(c.title() + " 라이브 바로 보기, 길게 누르면 목록에서 빼기");
            chip.setOnLongClickListener(v -> { try { book.removeChannel(c.id()); toast("‘" + c.title() + "’를 라이브 채널에서 뺐어요"); } catch (Exception e) { toast(e.getMessage()); } render(); return true; });
            LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(-2, -2); p.rightMargin = ui.dp(8); liveChannels.addView(chip, p);
        }
    }
    /**
     * A channel's live broadcast on air now, played at once (its 라이브 tab, then its videos after it); when it is not on air,
     * its newest videos show instead and say so.
     */
    private void playLive(MyTube.Channel c, java.util.function.Consumer<String> done) {
        status("‘" + c.title() + "’ 라이브를 찾는 중");
        work.execute(() -> {
            List<MyTube.Video> got; String why = null;
            try { got = MyTubeClient.channelVideos(c.path(), cancel); } catch (Exception e) { got = List.of(); why = friendly(e, "채널을 읽지 못했어요."); }
            List<MyTube.Video> result = got; String failure = why;
            main.post(() -> {
                if (destroyed) return;
                if (failure != null) { status(failure); if (done != null) done.accept(failure); return; }
                searchTicket++; searching = false; shownChannel = c; listKind = "videos"; byViews = false; searched = c.title() + " 채널"; found = result; foundChannels = List.of(); render(); revealResults();
                int at = -1; for (int i = 0; i < result.size(); i++) if (result.get(i).live()) { at = i; break; }
                if (at >= 0) { status(""); playFound(at); if (done != null) done.accept("라이브 재생: " + result.get(at).title()); }
                else { String said = "‘" + c.title() + "’는 지금 라이브 방송 중이 아니에요 · 최신 영상을 보여 줄게요"; status(said); if (done != null) done.accept(said); }
            });
        });
    }
    /** A channel in place of the search: its 동영상 (then 쇼츠, 라이브 by the switch), newest first or by views, and 채널 화면 for YouTube's own page. */
    private void openChannel(MyTube.Channel c) {
        shownChannel = c; listKind = "videos"; byViews = false; searched = c.title() + " 채널";
        reload();
    }
    /** A picture from the web (a channel's), kept like the frames. */
    private void loadPicture(ImageView view, String url) {
        Bitmap kept = FRAMES.get(url); view.setTag(url);
        if (kept != null) { view.setImageBitmap(kept); return; }
        work.execute(() -> {
            try {
                java.net.HttpURLConnection http = (java.net.HttpURLConnection) new java.net.URL(url).openConnection();
                http.setConnectTimeout(10_000); http.setReadTimeout(15_000);
                Bitmap bitmap;
                try (java.io.InputStream in = http.getInputStream()) { bitmap = BitmapFactory.decodeStream(in); } finally { http.disconnect(); }
                if (bitmap == null) return;
                FRAMES.put(url, bitmap);
                main.post(() -> { if (!destroyed && url.equals(view.getTag())) view.setImageBitmap(bitmap); });
            } catch (Exception unavailable) { /* the gray circle stays */ }
        });
    }
    /** 이 영상에 대해 물어보세요: the panel in place of the list, under (or beside) the video (VideoAskPanel). */
    private void summarize(MyTube.Video v) { if (askPanel == null) return; askPanel.open(v); arranged = ""; showPlayer(); }
    private void refreshIfStale() {
        MyTube.Feed f = feed(); if (f == null) return;
        long at = book.refreshedAt(f.id());
        if (at == 0 || System.currentTimeMillis() - at > f.freshMs()) refresh();
    }
    private void refresh() { refreshFeed(feed()); }
    /** Chooses this feed afresh in the background (a 라이브만 보기 list: checks its channels); the screen shows it when done. */
    private void refreshFeed(MyTube.Feed f) {
        if (f == null || refreshing(f) || destroyed) return;
        AtomicReference<Runnable> stop = new AtomicReference<>(); feedJobs.put(f.id(), stop);
        feedStatus(f, f.saved() ? "라이브 확인 시작" : "고르기 시작");
        String[] note = {""};
        work.execute(() -> {
            String failure = null;
            try { MyTubeClient.refresh(this, store, f, step -> main.post(() -> { if (step.startsWith(MyTubeClient.NOTE)) note[0] = step.substring(MyTubeClient.NOTE.length()); else feedStatus(f, step); }), stop); }
            catch (java.util.concurrent.CancellationException stopped) { failure = ""; }
            catch (Exception e) { failure = friendly(e, "고르지 못했어요."); }
            String why = failure;
            main.post(() -> {
                if (destroyed) return;
                feedJobs.remove(f.id());
                // Its list changed while it ran (라이브만 보기 turned off or on, its channels): what it found was for before, so the
                // list is checked again at once (otherwise the broadcasts it found stayed for 5 minutes on a list showing its videos).
                if (checkAgain.remove(f.id())) { MyTube.Feed now = book.feed(f.id()); if (now != null) { refreshFeed(now); return; } }
                feedStatus(f, why != null ? why : note[0]);
                render();
                // Asked by voice to play this feed: it plays once its choice is ready.
                MyTube.Feed shownNow = feed();
                if (why == null && playWhenReady && shownNow != null && shownNow.id().equals(f.id())) { playWhenReady = false; playFrom(0); }
            });
        });
    }
    private boolean playWhenReady;
    /** Lists whose check is running for how they were before a change: checked again once it ends. */
    private final java.util.Set<String> checkAgain = new java.util.HashSet<>();
    /** A list checked for what it is now: a check still running for what it was is stopped and followed by a new one. */
    private void recheck(MyTube.Feed f) {
        if (f == null || destroyed) return;
        AtomicReference<Runnable> running = feedJobs.get(f.id());
        if (running == null) { refreshFeed(f); return; }
        checkAgain.add(f.id()); dev.jun.gyeot.core.RequestAbort.cancel(running);
    }
    /** A feed's own status: kept for it, and shown when it is the feed on screen. */
    private void feedStatus(MyTube.Feed f, String text) {
        if (text == null || text.isEmpty()) feedStatus.remove(f.id()); else feedStatus.put(f.id(), text);
        MyTube.Feed shown = feed();
        if (searched == null && shown != null && shown.id().equals(f.id())) status(text == null ? "" : text);
    }
    private void status(String text) {
        statusLine.setText(text == null ? "" : text); statusLine.setVisibility(text == null || text.isEmpty() ? View.GONE : View.VISIBLE);
        statusLine.shimmer(text != null && !text.isEmpty() && (text.endsWith("중") || refreshing(feed()))); // still working: the line's light sweeps
    }

    /** A voice request named a feed (or news / music): it shows, and plays (choosing first when it has nothing yet). */
    private void takeRequest() {
        String words = searchAndPlay; searchAndPlay = null;
        if (words != null) { search(words, true, null); return; }
        String wanted = requested; requested = null;
        if (wanted == null) { refreshIfStale(); return; }
        MyTube.Feed match = null; String w = wanted.toLowerCase(java.util.Locale.ROOT);
        for (MyTube.Feed f : book.feeds()) if (f.name().toLowerCase(java.util.Locale.ROOT).contains(w) || w.contains(f.name().toLowerCase(java.util.Locale.ROOT))) { match = f; break; }
        if (match == null) {
            MyTube.Kind kind = w.contains("음악") || w.contains("노래") || w.contains("music") ? MyTube.Kind.MUSIC : w.contains("라이브") || w.contains("생방송") || w.contains("live") ? MyTube.Kind.LIVE : w.contains("뉴스") || w.contains("소식") || w.contains("news") ? MyTube.Kind.NEWS : null;
            if (kind != null) for (MyTube.Feed f : book.feeds()) if (f.kind() == kind) { match = f; break; }
            if (match == null && kind != null) for (MyTube.Feed s : MyTube.starters()) if (s.kind() == kind) { try { match = book.save(s); } catch (Exception ignored) {} break; }
        }
        if (match == null) { toast("‘" + wanted + "’ 피드를 찾지 못했어요."); return; }
        feedId = match.id(); render();
        long at = book.refreshedAt(match.id());
        if (at == 0 || System.currentTimeMillis() - at > match.freshMs() || book.videos(match.id()).isEmpty()) { playWhenReady = true; refresh(); }
        else playFrom(0);
    }

    // ── editing a feed ───────────────────────────────────────────────────────
    private void editFeed(MyTube.Feed editing) {
        boolean fresh = editing == null || editing.id().isEmpty();
        Ui.Sheet sheet = ui.selectionSheet(fresh ? "새 피드" : "피드 편집", "무엇을 보고 싶은지 적으면 AI가 유튜브에서 골라 와요 · 이 휴대폰에만 저장돼요");
        dialogs.add(sheet); sheet.setOnDismissListener(d -> dialogs.remove(sheet));
        MyTube.Kind[] kinds = java.util.Arrays.stream(MyTube.Kind.values()).filter(k -> k != MyTube.Kind.SAVED).toArray(MyTube.Kind[]::new);
        int[] kind = {editing == null ? 0 : Math.max(0, java.util.Arrays.asList(kinds).indexOf(editing.kind()))};
        // 기간 (준: "피드 추가하려는데 기간설정이 안 돼"): 최신 소식 always has one (3일 unless chosen); 영상 추천 and 음악 none (제한 없음)
        // unless chosen. Two rows, the one for the kind shown; what each holds is kept while the kind is changed back and forth.
        boolean newsNow = editing != null && editing.kind() == MyTube.Kind.NEWS;
        int[] newsDays = {newsNow && editing.days() > 0 ? editing.days() : 3}, openDays = {editing != null && !newsNow && editing.kind().dated() ? Math.max(0, editing.days()) : 0};
        // 개수: how many songs or videos the AI chooses each time (20 unless chosen).
        int[] size = {fresh ? MyTube.SIZE : book.size(editing.id())};
        String[] sizeLabels = new String[MyTube.SIZES.length]; int sizeAt = 0;
        for (int i = 0; i < MyTube.SIZES.length; i++) { sizeLabels[i] = MyTube.SIZES[i] + "개"; if (MyTube.SIZES[i] == size[0]) sizeAt = i; }
        LinearLayout sizeRow = ui.choiceRow("개수", "곡 수 · 영상 수", "새로 고를 때 AI가 이만큼 골라요 · 많을수록 오래 걸려요", sizeLabels, sizeAt, i -> size[0] = MyTube.SIZES[i]);
        EditText name = ui.input("이름 · 예: 최신 AI 뉴스", 1, 40); name.setText(editing == null ? "" : editing.name());
        EditText what = ui.input("원하는 것 · 예: AI 업계 새 소식, 원래 발표 위주", 3, 400); what.setText(editing == null ? "" : editing.about());
        EditText channel = ui.input("기준 채널 주소 (선택) · 예: @내채널 또는 youtube.com/@내채널", 1, 200); channel.setText(editing == null ? "" : editing.channel());
        LinearLayout group = ui.group();
        String[] kindLabels = new String[kinds.length]; for (int i = 0; i < kinds.length; i++) kindLabels[i] = kinds[i].label + " · " + kinds[i].about;
        TextView channelNote = ui.footer("영상 추천에 채널 주소를 넣으면 그 채널과 비슷한 다른 사람들의 영상을 골라요. 그 채널 영상은 빼요.");
        LinearLayout newsRow = periodRow(MyTube.NEWS_DAYS, newsDays), openRow = periodRow(MyTube.OPEN_DAYS, openDays);
        java.util.function.IntSupplier days = () -> kinds[kind[0]] == MyTube.Kind.NEWS ? newsDays[0] : kinds[kind[0]].dated() ? openDays[0] : 0;
        Runnable shape = () -> {
            MyTube.Kind k = kinds[kind[0]]; boolean videos = k == MyTube.Kind.VIDEOS;
            channel.setVisibility(videos ? View.VISIBLE : View.GONE); channelNote.setVisibility(videos ? View.VISIBLE : View.GONE);
            newsRow.setVisibility(k == MyTube.Kind.NEWS ? View.VISIBLE : View.GONE); openRow.setVisibility(k != MyTube.Kind.NEWS && k.dated() ? View.VISIBLE : View.GONE);
            sizeRow.setVisibility(k == MyTube.Kind.LIVE ? View.GONE : View.VISIBLE);
        };
        ui.addRow(group, ui.choiceRow("종류", "피드 종류", "무엇을 고를지", kindLabels, kind[0], i -> { kind[0] = i; shape.run(); }), false);
        ui.addRow(group, newsRow, false);
        ui.addRow(group, openRow, false);
        ui.addRow(group, sizeRow, false);
        sheet.body.addView(group);
        LinearLayout.LayoutParams gap = new LinearLayout.LayoutParams(-1, -2); gap.topMargin = ui.dp(10);
        sheet.body.addView(name, gap);
        LinearLayout.LayoutParams gap2 = new LinearLayout.LayoutParams(-1, -2); gap2.topMargin = ui.dp(8); sheet.body.addView(what, gap2);
        // 원하는 것, written by the AI from the name (준: "Ai로 자동으로 채워넣을 수 있게 해줘"): a small chip under the field; an
        // empty one is filled the same way when 저장 is pressed.
        Button fill = ui.smallChip("✨ AI로 채우기", () -> {});
        fill.setContentDescription("원하는 것을 이름에 맞춰 AI로 채우기");
        LinearLayout fillRow = ui.row(); fillRow.setGravity(Gravity.END); fillRow.setPadding(0, ui.dp(4), 0, 0); fillRow.addView(fill);
        sheet.body.addView(fillRow);
        fill.setOnClickListener(v -> fillWant(name, what, channel, kinds[kind[0]], days.getAsInt(), fill, null));
        LinearLayout.LayoutParams gap3 = new LinearLayout.LayoutParams(-1, -2); gap3.topMargin = ui.dp(8); sheet.body.addView(channel, gap3);
        sheet.body.addView(channelNote);
        // 저장한 채널: the channels kept in this feed (a live feed shows their broadcasts first); ✕ takes one off.
        if (!fresh && !book.sources(editing.id()).isEmpty()) {
            sheet.body.addView(ui.sectionHeader("저장한 채널"));
            LinearLayout kept = ui.row(); HorizontalScrollView keptScroll = new HorizontalScrollView(this); keptScroll.setHorizontalScrollBarEnabled(false); keptScroll.addView(kept);
            for (MyTube.Channel c : book.sources(editing.id())) {
                Button chip = withIcon(ui.smallChip(c.title(), () -> {}), R.drawable.ic_close); chip.setContentDescription(c.title() + " 저장한 채널에서 빼기");
                chip.setOnClickListener(v -> { try { book.removeSource(editing.id(), c.path()); kept.removeView(chip); render(); toast("‘" + c.title() + "’를 뺐어요"); } catch (Exception e) { toast(e.getMessage()); } });
                LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(-2, -2); p.rightMargin = ui.dp(6); kept.addView(chip, p);
            }
            sheet.body.addView(keptScroll);
        }
        shape.run();
        if (!fresh) sheet.body.addView(ui.actions(ui.chip("앞으로", () -> { try { book.move(editing.id(), true); render(); } catch (Exception ignored) {} }),
            ui.chip("뒤로", () -> { try { book.move(editing.id(), false); render(); } catch (Exception ignored) {} }),
            ui.chip("피드 지우기", () -> { try { book.remove(editing.id()); feedId = null; sheet.dismiss(); render(); } catch (Exception e) { toast(e.getMessage()); } })));
        sheet.primary.setText("저장");
        sheet.primary.setOnClickListener(v -> {
            String title = name.getText().toString().strip(), want = what.getText().toString().strip(), from = channel.getText().toString().strip();
            MyTube.Kind chosen = kinds[kind[0]];
            if (title.isEmpty()) { name.setError("이름을 적어 주세요."); return; }
            // Left empty: the AI writes it from the name, then 저장 goes on (no "적어 주세요").
            if (want.isEmpty() && !(chosen == MyTube.Kind.VIDEOS && !from.isEmpty())) { fillWant(name, what, channel, chosen, days.getAsInt(), fill, () -> sheet.primary.performClick()); return; }
            if (chosen == MyTube.Kind.VIDEOS && !from.isEmpty() && MyTube.channelPath(from).isEmpty()) { channel.setError("@채널이름이나 youtube.com/@채널이름 형식으로 적어 주세요."); return; }
            try {
                MyTube.Feed saved = book.save(new MyTube.Feed(fresh ? "" : editing.id(), title, chosen, want, chosen == MyTube.Kind.VIDEOS ? from : "", days.getAsInt()));
                book.size(saved.id(), size[0]);
                feedId = saved.id(); sheet.dismiss(); render(); refresh(); if (fresh) organizeSoon();
            } catch (Exception e) { toast(e.getMessage()); }
        });
        sheet.show();
    }

    /**
     * 기간 as one row of the feed's sheet: these periods (days, 0 for 제한 없음) and the one in held (a period the AI set, such as
     * 14일, is offered too rather than changed), that one marked; a pick goes into held.
     */
    private LinearLayout periodRow(int[] periods, int[] held) {
        int[] values = java.util.stream.IntStream.concat(java.util.Arrays.stream(periods), java.util.stream.IntStream.of(held[0])).distinct().sorted().toArray();
        String[] labels = new String[values.length]; int at = 0;
        for (int i = 0; i < values.length; i++) { labels[i] = MyTube.period(values[i]); if (values[i] == held[0]) at = i; }
        return ui.choiceRow("기간", "기간", "이 기간 안에 올라온 영상만 골라요", labels, at, i -> held[0] = values[i]);
    }

    /**
     * 원하는 것 from the feed's name (and its kind, days, reference channel), in the user's words' style: one short sentence of the
     * subject, the kind of videos wanted and what to leave out. 잡일 (Chores: Groq first). then: what to do once it is filled.
     */
    private void fillWant(EditText name, EditText what, EditText channel, MyTube.Kind kind, int days, Button chip, Runnable then) {
        String title = name.getText().toString().strip();
        if (title.isEmpty()) { name.setError("이름을 먼저 적어 주세요. 그 이름에 맞춰 채워요."); return; }
        if (!chip.isEnabled()) return;
        chip.setEnabled(false); CharSequence was = chip.getText(); chip.setText("AI가 쓰는 중…"); what.setError(null);
        String input = "피드 이름: " + title + "\n종류: " + kind.label + " · " + kind.about + (MyTube.window(kind, days) > 0 ? "\n기간: 최근 " + MyTube.period(MyTube.window(kind, days)) : "")
            + (channel.getVisibility() == View.VISIBLE && !channel.getText().toString().isBlank() ? "\n기준 채널: " + channel.getText().toString().strip() : "")
            + (what.getText().toString().isBlank() ? "" : "\n지금 적힌 것: " + what.getText().toString().strip());
        String rules = "유튜브에서 영상을 골라 오는 피드의 '원하는 것' 칸을 채워. 피드 이름과 종류를 보고, 이 피드에서 보고 싶어 할 것을 한국어 한두 문장(80자 안쪽)으로 써: "
            + "다룰 주제와 그 범위, 원하는 영상 성격(원래 발표·실제 시연·해설·리뷰 …), 빼고 싶은 것(낚시성 요약, 재업로드 …). 지금 적힌 것이 있으면 그 뜻을 살려 다듬어. "
            + "따옴표·머리말·설명 없이 그 문장만.";
        try {
            work.execute(() -> {
                String said; try { said = Chores.run(store, rules, input, true); } catch (Exception e) { said = null; String why = e.getMessage();
                    main.post(() -> { chip.setEnabled(true); chip.setText(was); toast(why == null ? "AI가 채우지 못했어요." : why); }); return; }
                String text = said == null ? "" : said.replaceAll("(?s)<think>.*?</think>", "").replaceAll("^[\"'“”‘’\\s]+|[\"'“”‘’\\s]+$", "").strip();
                if (text.length() > 400) text = text.substring(0, 400);
                String done = text;
                main.post(() -> {
                    chip.setEnabled(true); chip.setText(was);
                    if (isFinishing() || isDestroyed()) return;
                    if (done.isEmpty()) { toast("AI가 빈 답을 보냈어요. 직접 적어 주세요."); return; }
                    what.setText(done); what.setSelection(done.length());
                    if (then != null) then.run();
                });
            });
        } catch (java.util.concurrent.RejectedExecutionException closed) { chip.setEnabled(true); chip.setText(was); }
    }

    // ── 저장 목록: 준's own lists (＋ 새 목록, the chip held or 목록 편집, 저장 held) ─────────────
    // 준: "마이튜브 저장목록 편집이 안돼", "새로운 저장목록 만들고 싶은데". The old 목록 편집 was a sheet across the bottom whose name
    // and 라이브만 보기 were kept only by its own 저장 button (closed any other way, they were dropped), whose 앞으로 · 뒤로 swapped
    // the list with a 추천 feed the 저장 row does not show (the row never changed), and whose 목록 지우기 deleted at once; a list
    // could be made only by the AI while saving, and a video could not be moved to another list or reordered. Now every change
    // here is done at once, from a small menu at the chip, and is kept.

    /** A change to the lists off the main thread; then the screen redraws and after hears what it gave (a failure is said). */
    private interface Change<T> { T run() throws Exception; }
    private <T> void change(Change<T> act, java.util.function.Consumer<T> after) { change(act, after, null); }
    /** As change; a failure goes to failed (the AI's outcome) instead of a toast. */
    private <T> void change(Change<T> act, java.util.function.Consumer<T> after, java.util.function.Consumer<String> failed) {
        try {
            edits.execute(() -> {
                T got = null; String error = null;
                try { got = act.run(); } catch (Exception e) { error = e.getMessage() == null || e.getMessage().isBlank() ? "바꾸지 못했어요." : e.getMessage(); }
                T result = got; String why = error;
                main.post(() -> {
                    if (destroyed) return;
                    savedFor = null; // where the playing video is saved may have changed
                    if (why != null) { if (failed != null) failed.accept(why); else toast(why); render(); showPlayer(); return; }
                    render(); showPlayer();
                    if (after != null) after.accept(result);
                });
            });
        } catch (java.util.concurrent.RejectedExecutionException closed) { if (failed != null) failed.accept(""); else if (!destroyed) toast("바꾸지 못했어요 · 마이튜브를 다시 열어 주세요"); }
    }
    /** A list made, or the one of that name that was there. */
    private record Made(MyTube.Feed list, boolean was) {}
    /**
     * A list's name asked in one line (Ui.dialog): the keyboard up, 완료 on it the same as the button; an empty name keeps the
     * question open and says so.
     */
    void nameList(String title, String current, String action, java.util.function.Consumer<String> named) {
        LinearLayout form = ui.column(); form.setPadding(ui.dp(22), ui.dp(8), ui.dp(22), 0);
        EditText name = ui.input("이름 · 예: 운동", 1); name.setSingleLine(true); name.setText(current == null ? "" : current); name.setSelectAllOnFocus(true);
        name.setImeOptions(android.view.inputmethod.EditorInfo.IME_ACTION_DONE); name.setContentDescription("목록 이름");
        form.addView(name, new LinearLayout.LayoutParams(-1, -2));
        TextView note = ui.label("직접 만든 목록은 AI가 이름을 바꾸거나 지우지 않아요.", 12, MUTED); note.setPadding(0, ui.dp(8), 0, 0); form.addView(note);
        android.app.AlertDialog d = Ui.dialog(this).setTitle(title).setView(form).setNegativeButton("취소", null).setPositiveButton(action, null).create();
        Runnable done = () -> {
            if (!d.isShowing()) return; // the keyboard's 완료 and Enter both heard: once
            String value = name.getText().toString().strip();
            if (value.isEmpty()) { name.setError("이름을 적어 주세요."); return; }
            d.dismiss(); named.accept(value);
        };
        d.setOnShowListener(x -> d.getButton(android.app.AlertDialog.BUTTON_POSITIVE).setOnClickListener(v -> done.run()));
        name.setOnEditorActionListener((v, actionId, event) -> {
            if (actionId == android.view.inputmethod.EditorInfo.IME_ACTION_DONE || event != null && event.getAction() == android.view.KeyEvent.ACTION_DOWN && event.getKeyCode() == android.view.KeyEvent.KEYCODE_ENTER) done.run();
            return true;
        });
        if (d.getWindow() != null) d.getWindow().setSoftInputMode(android.view.WindowManager.LayoutParams.SOFT_INPUT_STATE_VISIBLE);
        dialogs.add(d); d.setOnDismissListener(x -> dialogs.remove(d));
        d.show(); name.requestFocus();
    }
    /** ＋ 새 목록: named, it shows in the 저장 row at once, empty and on screen, ready for videos and channels. */
    void newList() {
        nameList("새 목록", "", "만들기", name -> change(() -> { boolean was = book.list(name) != null; return new Made(book.makeList(name, true), was); }, made -> {
            searched = null; feedId = made.list().id(); render(); scrollToChip(made.list());
            toast(made.was() ? "‘" + made.list().name() + "’ 목록이 이미 있어요" : "‘" + made.list().name() + "’ 목록을 만들었어요 · 영상의 ‘저장’을 길게 누르면 이 목록에 넣어요");
        }));
    }
    /** The 저장 row scrolled to show a list's chip (one just made at its end). */
    private void scrollToChip(MyTube.Feed f) {
        if (!(savedChips.getParent() instanceof HorizontalScrollView row)) return;
        row.post(() -> { for (int i = 0; i < savedChips.getChildCount(); i++) if (f.id().equals(savedChips.getChildAt(i).getTag())) row.smoothScrollTo(Math.max(0, savedChips.getChildAt(i).getRight() - row.getWidth() + ui.dp(120)), 0); });
    }
    /**
     * A list's menu, from its chip held in the 저장 row or from 목록 편집 (the same menu, at the button pressed): 이름 바꾸기,
     * 영상·채널 정리, 라이브만 보기, 앞으로 · 뒤로 in the 저장 row, 목록 지우기 (asked once). Each is done at once.
     */
    void listMenu(MyTube.Feed f, View anchor) {
        try {
            edits.execute(() -> {
                List<MyTube.Feed> lists = book.lists(); int found = -1;
                for (int i = 0; i < lists.size(); i++) if (lists.get(i).id().equals(f.id())) found = i;
                int at = found; boolean live = at >= 0 && book.liveWatch(f.id());
                main.post(() -> {
                    if (destroyed) return;
                    if (at < 0) { render(); return; } // gone meanwhile
                    MyTube.Feed now = lists.get(at);
                    Ui.Menu menu = ui.menu(now.name())
                        .item(R.drawable.ic_pen, "이름 바꾸기", () -> renameList(now))
                        .item(R.drawable.ic_tune, "영상·채널 정리", () -> editList(now, anchor))
                        .item(R.drawable.ic_record, live ? "라이브만 보기 끄기 · 지금 켜짐" : "라이브만 보기 켜기 · 지금 꺼짐", () -> liveOnly(now, !live));
                    if (at > 0) menu.item(R.drawable.ic_nav_back, "앞으로 옮기기", () -> change(() -> book.move(now.id(), true), moved -> scrollToChip(now)));
                    if (at < lists.size() - 1) menu.item(R.drawable.ic_nav_forward, "뒤로 옮기기", () -> change(() -> book.move(now.id(), false), moved -> scrollToChip(now)));
                    menu.line().danger(R.drawable.ic_close, "목록 지우기", () -> askDelete(now, null)).show(anchor);
                });
            });
        } catch (java.util.concurrent.RejectedExecutionException closed) {}
    }
    private void renameList(MyTube.Feed f) {
        nameList("이름 바꾸기", f.name(), "저장", name -> change(() -> { MyTube.Feed renamed = book.renameList(f.id(), name); book.mine(f.id(), true); return renamed; },
            renamed -> { if (!renamed.name().equals(f.name())) toast("‘" + f.name() + "’ → ‘" + renamed.name() + "’"); }));
    }
    /** 라이브만 보기 on (the list shows its channels' broadcasts on air, checked at once) or off (its saved videos again). */
    private void liveOnly(MyTube.Feed f, boolean on) {
        change(() -> { book.liveWatch(f.id(), on); book.stale(f.id()); return book.sources(f.id()).size(); }, channels -> {
            searched = null; feedId = f.id(); render();
            MyTube.Feed now = book.feed(f.id()); if (now != null) recheck(now);
            toast(!on ? "라이브만 보기를 껐어요 · 저장한 영상을 보여요" : channels == 0 ? "라이브만 보기를 켰어요 · 채널을 넣으면 방송 중인 라이브가 떠요" : "라이브만 보기 · 방송 중인지 확인할게요");
        });
    }
    /**
     * 목록 지우기 (or the AI's feed_delete): asked once, with what goes with it; done (when given, the AI's) hears what came of it,
     * also when the question is closed without an answer. Every list can go, 저장 too (the question says a 저장 with no list
     * chosen makes it again); the list on screen gives way to the first feed, and a check still running for it stops.
     */
    private void askDelete(MyTube.Feed f, java.util.function.Consumer<String> done) {
        try {
            edits.execute(() -> {
                int videos = f.saved() ? book.pinned(f.id()).size() : book.videos(f.id()).size(), channels = book.sources(f.id()).size();
                main.post(() -> {
                    if (destroyed) { if (done != null) done.accept(""); return; }
                    String whatObj = f.saved() ? "목록을" : "피드를", whatTopic = f.saved() ? "목록은" : "피드는";
                    String with = (videos == 0 ? "" : "저장한 영상 " + videos + "개") + (channels == 0 ? "" : (videos == 0 ? "" : "와 ") + "채널 " + channels + "개");
                    String held = f.saved() ? (with.isEmpty() ? "비어 있는 목록이에요." : with + "도 함께 지워져요. 유튜브의 영상은 그대로예요.")
                        + (MyTube.SAVED_FEED_NAME.equals(f.name()) ? "\n목록을 고르지 않고 저장하면 ‘저장’ 목록이 다시 생겨요." : "")
                        : "모아 둔 영상 목록도 함께 지워져요.";
                    boolean[] answered = {false};
                    android.app.AlertDialog d = Ui.dialog(this).setTitle("‘" + f.name() + "’ " + whatObj + " 지울까요?").setMessage(held)
                        .setNegativeButton("취소", null).setPositiveButton("지우기", (x, w) -> {
                            answered[0] = true;
                            change(() -> { book.remove(f.id()); return null; }, gone -> {
                                // Its check (a 라이브만 보기 list's) has nothing to show any more: stopped, and its status line goes with it.
                                AtomicReference<Runnable> job = feedJobs.get(f.id()); if (job != null) dev.jun.gyeot.core.RequestAbort.cancel(job);
                                checkAgain.remove(f.id()); feedStatus.remove(f.id());
                                if (f.id().equals(feedId)) feedId = null; render();
                                MyTube.Feed shown = searched == null ? feed() : null; if (shown != null) status(feedStatus.getOrDefault(shown.id(), ""));
                                String said = "‘" + f.name() + "’ " + whatObj + " 지웠어요"; if (done != null) done.accept(said); else toast(said);
                            }, why -> {
                                String said = "‘" + f.name() + "’ " + whatObj + " 지우지 못했어요" + (why.isEmpty() ? "" : " · " + why);
                                if (done != null) done.accept(said); else toast(said);
                            });
                        }).create();
                    dialogs.add(d);
                    d.setOnDismissListener(x -> { dialogs.remove(d); if (!answered[0] && done != null) done.accept("‘" + f.name() + "’ " + whatTopic + " 그대로 뒀어요"); });
                    d.show();
                });
            });
        } catch (java.util.concurrent.RejectedExecutionException closed) { if (done != null) done.accept(""); }
    }
    /** How many of a list's videos the 영상·채널 정리 card draws at first (the rest with "N개 더 보기"). */
    private static final int LIST_PAGE = 40;
    /**
     * 영상·채널 정리: a small card at the button (not a sheet across the bottom), each change done at once: a video up or down,
     * to the top, to another list (or a new one), out of the list; channels added by address or taken off.
     */
    void editList(MyTube.Feed f, View anchor) {
        Ui.Sheet sheet = ui.selectionSheet(f.name(), "바꾸면 바로 저장돼요 · AI가 바꾸지 않아요");
        sheet.primary.setVisibility(View.GONE);
        boolean[] channelsChanged = {false};
        dialogs.add(sheet);
        sheet.setOnDismissListener(d -> {
            dialogs.remove(sheet);
            if (!channelsChanged[0] || destroyed) return;
            // Its channels changed: a 라이브만 보기 list is checked again as the card closes.
            try { edits.execute(() -> { MyTube.Feed now = book.feed(f.id()); boolean again = now != null && book.liveWatch(now.id()) && book.refreshedAt(now.id()) == 0; main.post(() -> { if (again && !destroyed) recheck(now); }); }); }
            catch (java.util.concurrent.RejectedExecutionException closed) {}
        });
        LinearLayout box = ui.column(); sheet.body.addView(box, new LinearLayout.LayoutParams(-1, -2));
        int[] page = {LIST_PAGE};
        Runnable[] fill = new Runnable[1];
        fill[0] = () -> {
            try {
                edits.execute(() -> {
                    List<MyTube.Video> pins = book.pinned(f.id()); List<MyTube.Channel> channels = book.sources(f.id());
                    main.post(() -> { if (!destroyed && sheet.isShowing()) drawListCard(box, f, pins, channels, page, fill[0], () -> channelsChanged[0] = true); });
                });
            } catch (java.util.concurrent.RejectedExecutionException closed) {}
        };
        ui.popup(sheet, anchor);
        fill[0].run();
    }
    private void drawListCard(LinearLayout box, MyTube.Feed f, List<MyTube.Video> pins, List<MyTube.Channel> channels, int[] page, Runnable refill, Runnable channelsChanged) {
        box.removeAllViews();
        TextView head = ui.text(pins.isEmpty() ? "저장한 영상" : "저장한 영상 " + pins.size() + "개", 12.5f, 650, MUTED); head.setPadding(ui.dp(8), ui.dp(4), ui.dp(8), ui.dp(4)); box.addView(head);
        if (pins.isEmpty()) {
            TextView empty = ui.text("아직 없어요 · 영상의 ‘저장’을 길게 누르면 이 목록을 골라 넣어요", 12.5f, 450, MUTED); empty.setPadding(ui.dp(8), 0, ui.dp(8), ui.dp(6)); box.addView(empty);
        }
        for (int i = 0; i < Math.min(page[0], pins.size()); i++) box.addView(savedRow(f, pins.get(i), i, pins.size(), refill));
        if (pins.size() > page[0]) {
            Button more = ui.smallChip((pins.size() - page[0]) + "개 더 보기", () -> { page[0] += LIST_PAGE; refill.run(); });
            LinearLayout.LayoutParams at = new LinearLayout.LayoutParams(-2, -2); at.leftMargin = ui.dp(4); box.addView(more, at);
        }
        TextView channelHead = ui.text("채널", 12.5f, 650, MUTED); channelHead.setPadding(ui.dp(8), ui.dp(12), ui.dp(8), ui.dp(2)); box.addView(channelHead);
        LinearLayout kept = ui.row(); HorizontalScrollView keptScroll = new HorizontalScrollView(this); keptScroll.setHorizontalScrollBarEnabled(false); keptScroll.addView(kept);
        if (channels.isEmpty()) { TextView none = ui.text("없어요 · 라이브만 보기는 넣은 채널의 방송 중인 라이브를 보여요", 12.5f, 450, MUTED); none.setPadding(ui.dp(8), 0, ui.dp(8), 0); kept.addView(none); }
        for (MyTube.Channel c : channels) {
            Button chip = withIcon(ui.smallChip(c.title(), () -> {}), R.drawable.ic_close); chip.setContentDescription(c.title() + " 이 목록에서 빼기");
            chip.setOnClickListener(v -> change(() -> { book.removeSource(f.id(), c.path()); book.stale(f.id()); return null; }, x -> { channelsChanged.run(); refill.run(); }));
            kept.addView(chip, chipAfter());
        }
        box.addView(keptScroll);
        LinearLayout adding = ui.row(); adding.setGravity(Gravity.CENTER_VERTICAL); adding.setPadding(ui.dp(4), ui.dp(4), ui.dp(4), 0);
        EditText address = ui.input("채널 추가 · @채널이름 또는 주소", 1); address.setSingleLine(true);
        Button addChannel = ui.smallChip("추가", () -> {
            String path = MyTube.channelPath(address.getText().toString().strip());
            if (path.isEmpty()) { address.setError("@채널이름이나 youtube.com/@채널이름 형식으로 적어 주세요."); return; }
            String handle = path.startsWith("/") ? path.substring(1) : path;
            change(() -> { book.addSource(f.id(), new MyTube.Channel("", handle, path, handle, "", "")); book.stale(f.id()); return null; }, x -> { channelsChanged.run(); refill.run(); });
        });
        adding.addView(address, new LinearLayout.LayoutParams(0, -2, 1));
        LinearLayout.LayoutParams addAt = new LinearLayout.LayoutParams(-2, -2); addAt.leftMargin = ui.dp(6); adding.addView(addChannel, addAt);
        box.addView(adding);
    }
    /** One saved video in the card: its title and channel, ↑ ↓ to reorder, ⋯ for 맨 위로 · 다른 목록으로 · 빼기. */
    private View savedRow(MyTube.Feed f, MyTube.Video v, int index, int count, Runnable refill) {
        LinearLayout row = ui.row(); row.setGravity(Gravity.CENTER_VERTICAL); row.setPadding(ui.dp(8), ui.dp(3), 0, ui.dp(3)); row.setTag(v.id());
        LinearLayout words = ui.column();
        TextView title = ui.text(v.title().isBlank() ? "제목 없는 영상" : v.title(), 13.5f, 560, TEXT); title.setMaxLines(2); title.setEllipsize(TextUtils.TruncateAt.END);
        words.addView(title);
        if (!v.channel().isBlank()) { TextView channel = ui.text(v.channel(), 11.5f, 450, MUTED); channel.setSingleLine(true); channel.setEllipsize(TextUtils.TruncateAt.END); words.addView(channel); }
        row.addView(words, new LinearLayout.LayoutParams(0, -2, 1));
        String name = "‘" + title.getText() + "’";
        ImageView up = ui.bareIcon(R.drawable.ic_chevron_down, TEXT, name + " 위로", () -> change(() -> book.shift(f.id(), v.id(), true), x -> refill.run()));
        up.setRotation(180); up.setEnabled(index > 0); up.setAlpha(index > 0 ? 1f : 0.25f);
        ImageView down = ui.bareIcon(R.drawable.ic_chevron_down, TEXT, name + " 아래로", () -> change(() -> book.shift(f.id(), v.id(), false), x -> refill.run()));
        down.setEnabled(index < count - 1); down.setAlpha(index < count - 1 ? 1f : 0.25f);
        ImageView[] more = {null};
        more[0] = ui.bareIcon(R.drawable.ic_more, TEXT, name + " · 맨 위로, 다른 목록으로 옮기기, 빼기", () -> videoMenu(f, v, index, more[0], refill));
        for (ImageView icon : new ImageView[]{up, down, more[0]}) { icon.setPadding(ui.dp(7), ui.dp(7), ui.dp(7), ui.dp(7)); row.addView(icon, new LinearLayout.LayoutParams(ui.dp(34), ui.dp(34))); }
        row.setContentDescription(title.getText() + (v.channel().isBlank() ? "" : ", " + v.channel()));
        return row;
    }
    private void videoMenu(MyTube.Feed f, MyTube.Video v, int index, View anchor, Runnable refill) {
        Ui.Menu menu = ui.menu(v.title().isBlank() ? "제목 없는 영상" : v.title());
        if (index > 0) menu.item(R.drawable.ic_chevron_down, "맨 위로", () -> change(() -> book.toTop(f.id(), v.id()), x -> refill.run()));
        menu.item(R.drawable.ic_folder, "다른 목록으로 옮기기", () -> moveMenu(f, v, anchor, refill))
            .line().danger(R.drawable.ic_close, "이 목록에서 빼기", () -> change(() -> { book.unpin(f.id(), v.id()); return null; }, x -> { refill.run(); toast("‘" + v.title() + "’ · ‘" + f.name() + "’에서 뺐어요"); }))
            .show(anchor);
    }
    /**
     * 다른 목록으로 옮기기: the other lists (a 라이브만 보기 one marked), or a new one named then and there; the video leaves this
     * list only once it is in the other.
     */
    private void moveMenu(MyTube.Feed f, MyTube.Video v, View anchor, Runnable refill) {
        try {
            edits.execute(() -> {
                List<MyTube.Feed> lists = book.lists(); java.util.Set<String> live = new java.util.HashSet<>();
                for (MyTube.Feed to : lists) if (book.liveWatch(to.id())) live.add(to.id());
                main.post(() -> {
                    if (destroyed) return;
                    Ui.Menu menu = ui.menu("어느 목록으로 옮길까요?");
                    for (MyTube.Feed to : lists) if (!to.id().equals(f.id()))
                        menu.item(R.drawable.ic_folder, to.name() + (live.contains(to.id()) ? LIVE_MARK : ""), () -> moveInto(f, v, () -> to, refill));
                    menu.line().item(R.drawable.ic_add, "새 목록…", () -> nameList("새 목록", "", "만들고 옮기기", name -> moveInto(f, v, () -> book.makeList(name, true), refill)));
                    menu.show(anchor);
                });
            });
        } catch (java.util.concurrent.RejectedExecutionException closed) {}
    }
    private void moveInto(MyTube.Feed f, MyTube.Video v, Change<MyTube.Feed> target, Runnable refill) {
        change(() -> { MyTube.Feed to = target.run(); book.moveVideo(f.id(), to.id(), v.id()); return new Kept(to, hiddenIn(to, v)); },
            kept -> { refill.run(); toast("‘" + kept.list().name() + "’(으)로 옮겼어요" + (kept.hidden() ? SHOWN_IN_EDIT : "")); });
    }

    // ── 저장 (the playing video) ──────────────────────────────────────────
    /**
     * The 저장 chip: "저장" (a tap saves where the AI picks, or 저장; held, 준 picks the list), or once saved "저장됨 · 운동 ⌄"
     * (a tap or a hold changes the list). Where the playing video is saved is looked up off the main thread as it starts.
     */
    private void paintSave(MyTube.Video now) {
        if (now != null && !now.id().equals(savedFor)) {
            String id = now.id(); savedFor = id; savedWhere = null;
            try { edits.execute(() -> { MyTube.Feed in = book.savedIn(id); main.post(() -> { if (!destroyed && id.equals(savedFor)) { savedWhere = in; paintSave(player.current()); } }); }); }
            catch (java.util.concurrent.RejectedExecutionException closed) {}
        }
        boolean saved = now != null && now.id().equals(savedFor) && savedWhere != null;
        saveChip.setText(saved ? "저장됨 · " + savedWhere.name() : "저장");
        android.graphics.drawable.Drawable lead = getDrawable(saved ? R.drawable.ic_check : R.drawable.ic_add), tail = saved ? getDrawable(R.drawable.ic_chevron_down) : null;
        if (lead != null) { lead = lead.mutate(); lead.setTint(saved ? ACCENT : TEXT); lead.setBounds(0, 0, ui.dp(16), ui.dp(16)); }
        if (tail != null) { tail = tail.mutate(); tail.setTint(MUTED); tail.setBounds(0, 0, ui.dp(14), ui.dp(14)); }
        saveChip.setCompoundDrawablesRelative(lead, null, tail, null);
        saveChip.setContentDescription(saved ? "저장됨 · ‘" + savedWhere.name() + "’ 목록 · 눌러서 목록 바꾸기" : "저장 · 맞는 목록에 넣기 · 길게 누르면 목록 고르기");
    }
    private void saveTap() {
        MyTube.Video v = player.current(); if (v == null) return;
        if (savedWhere != null && v.id().equals(savedFor)) saveMenu(saveChip, v); else saveCurrent();
    }
    /**
     * Where to save a video, chosen by 준: his lists (✓ where it is; another one moves it there), 새 목록…, and taking it out.
     * From 저장 held, or 저장됨 tapped.
     */
    void saveMenu(View anchor, MyTube.Video v) {
        try {
            edits.execute(() -> {
                List<MyTube.Feed> lists = book.lists(); java.util.Set<String> holding = new java.util.HashSet<>(), live = new java.util.HashSet<>();
                for (MyTube.Feed f : lists) {
                    for (MyTube.Video kept : book.pinned(f.id())) if (kept.id().equals(v.id())) holding.add(f.id());
                    if (book.liveWatch(f.id())) live.add(f.id());
                }
                main.post(() -> {
                    if (destroyed) return;
                    String in = ""; for (MyTube.Feed f : lists) if (holding.contains(f.id())) { in = f.name(); break; }
                    Ui.Menu menu = ui.menu(holding.isEmpty() ? "어느 목록에 저장할까요?" : "목록 바꾸기", holding.isEmpty() ? v.title() : "‘" + in + "’에 있어요 · 다른 목록을 누르면 옮겨요");
                    for (MyTube.Feed f : lists) menu.choice(f.name() + (live.contains(f.id()) ? LIVE_MARK : ""), holding.contains(f.id()), () -> {
                        if (holding.contains(f.id())) { toast("‘" + f.name() + "’에 이미 있어요"); return; }
                        saveInto(v, () -> f, holding);
                    });
                    menu.line().item(R.drawable.ic_add, "새 목록…", () -> nameList("새 목록", "", holding.isEmpty() ? "만들고 저장" : "만들고 옮기기", name -> saveInto(v, () -> book.makeList(name, true), holding)));
                    if (!holding.isEmpty()) menu.danger(R.drawable.ic_close, "저장 목록에서 빼기", () -> change(() -> { for (String id : holding) book.unpin(id, v.id()); return null; }, x -> toast("‘" + v.title() + "’ · 저장 목록에서 뺐어요")));
                    menu.show(anchor);
                });
            });
        } catch (java.util.concurrent.RejectedExecutionException closed) {}
    }
    /** Into the list chosen (made first for a new name); out of those it was in, so it changes list rather than doubling. */
    private void saveInto(MyTube.Video v, Change<MyTube.Feed> target, java.util.Set<String> holding) {
        change(() -> {
            MyTube.Feed to = target.run();
            book.keep(to.id(), v.because("직접 저장"));
            for (String id : holding) if (!id.equals(to.id())) book.unpin(id, v.id());
            return new Kept(to, hiddenIn(to, v));
        }, kept -> {
            MyTube.Feed to = kept.list(); savedFor = v.id(); savedWhere = to; paintSave(player.current());
            toast((holding.isEmpty() ? "‘" + to.name() + "’ 목록에 저장했어요" : "‘" + to.name() + "’(으)로 옮겼어요") + (kept.hidden() ? SHOWN_IN_EDIT : ""));
            if (v.live()) keepChannelOf(to, v);
        });
    }
    /** A broadcast kept in a list: its channel too (라이브만 보기), looked up on the network (work), then kept on the lists' line. */
    private void keepChannelOf(MyTube.Feed list, MyTube.Video v) {
        try {
            work.execute(() -> {
                MyTube.Channel from; try { from = MyTubeClient.channelOf(v.id(), cancel); } catch (Exception unread) { return; }
                if (from == null) return;
                main.post(() -> { if (!destroyed) change(() -> { if (book.feed(list.id()) != null) book.addSource(list.id(), from); return null; }, null); });
            });
        } catch (java.util.concurrent.RejectedExecutionException closed) {}
    }
    /** Where a video went, and whether that list hides it (a 라이브만 보기 list shows only broadcasts on air). */
    private record Kept(MyTube.Feed list, boolean hidden) {}
    /**
     * A video kept in a 라이브만 보기 list that is not a broadcast is not among what the list shows (its channels' broadcasts on
     * air): the menus mark such a list ‘· 라이브만’ and the toast says where the video is. Blocking (reads the list's file).
     */
    private boolean hiddenIn(MyTube.Feed list, MyTube.Video v) { return !v.live() && book.liveWatch(list.id()); }
    private static final String SHOWN_IN_EDIT = " · 라이브만 보기 목록이라 ‘영상·채널 정리’에서 보여요";
    private static final String LIVE_MARK = " · 라이브만";

    /** A channel into a 저장 목록 (its broadcasts show there with 라이브만 보기): ✓ where it is (a tap takes it out), or a new list. */
    void saveChannel(MyTube.Channel c, View anchor) {
        if (c == null) return;
        try {
            edits.execute(() -> {
                List<MyTube.Feed> lists = book.lists(); java.util.Set<String> holding = new java.util.HashSet<>(), live = new java.util.HashSet<>();
                for (MyTube.Feed f : lists) {
                    if (book.sources(f.id()).stream().anyMatch(k -> k.path().equalsIgnoreCase(c.path()))) holding.add(f.id());
                    if (book.liveWatch(f.id())) live.add(f.id());
                }
                main.post(() -> {
                    if (destroyed) return;
                    Ui.Menu menu = ui.menu("‘" + c.title() + "’ 저장", "목록의 ‘라이브만 보기’를 켜면 방송 중인 라이브만 떠요");
                    for (MyTube.Feed f : lists) {
                        boolean in = holding.contains(f.id()), watching = live.contains(f.id());
                        menu.choice(f.name() + (watching ? LIVE_MARK : ""), in, () -> change(() -> {
                            if (in) book.removeSource(f.id(), c.path()); else book.addSource(f.id(), c);
                            book.stale(f.id()); return null;
                        }, x -> {
                            // A 라이브만 보기 list is checked again at once, so its broadcasts on air show without waiting.
                            if (watching) { MyTube.Feed now = book.feed(f.id()); if (now != null) recheck(now); }
                            toast(in ? "‘" + f.name() + "’에서 뺐어요" : "‘" + f.name() + "’에 넣었어요" + (watching ? " · 방송 중인지 확인할게요" : " · 목록 메뉴에서 라이브만 보기를 켤 수 있어요"));
                        }));
                    }
                    menu.line().item(R.drawable.ic_add, "새 목록…", () -> nameList("새 목록", "", "만들고 넣기", name -> change(() -> {
                        // A list made for channels shows their broadcasts on air (라이브만 보기 on; its menu turns it off).
                        boolean was = book.list(name) != null; MyTube.Feed made = book.makeList(name, true);
                        book.addSource(made.id(), c); if (!was) book.liveWatch(made.id(), true); book.stale(made.id());
                        return new Made(made, was);
                    }, made -> {
                        MyTube.Feed now = book.feed(made.list().id()); if (now != null && book.liveWatch(now.id())) refreshFeed(now);
                        toast("‘" + made.list().name() + "’ " + (made.was() ? "목록에 넣었어요" : "목록을 만들어 넣었어요 · 라이브만 보기 · 방송 중인지 확인할게요"));
                    })));
                    menu.show(anchor);
                });
            });
        } catch (java.util.concurrent.RejectedExecutionException closed) {}
    }

    // ── settings ─────────────────────────────────────────────────────────────
    /** The 유튜브 로그인 line: kept current as the player hears from YouTube, not only as this screen opens. */
    private TextView accountLine;
    private String accountState() {
        String account = player.account(); long at = player.accountAt(), ago = at <= 0 ? -1 : Math.max(0, System.currentTimeMillis() - at) / 60_000;
        String when = ago < 0 ? "" : ago < 1 ? " · 방금 확인" : ago < 60 ? " · " + ago + "분 전 확인" : ago < 1_440 ? " · " + ago / 60 + "시간 전 확인" : " · " + ago / 1_440 + "일 전 확인";
        return player.signingIn() ? "로그인하는 중 · 마치면 여기에 표시돼요"
            : "in".equals(account) ? "✓ 로그인됨" + when : "out".equals(account) ? "로그인 안 됨" + when + " · 눌러서 로그인" : "확인 전 · 영상을 하나 틀면 로그인 여부를 확인해요";
    }
    private static TextView findText(View view, String text) {
        if (view instanceof TextView t && text.contentEquals(t.getText())) return t;
        if (view instanceof ViewGroup g) for (int i = 0; i < g.getChildCount(); i++) { TextView found = findText(g.getChildAt(i), text); if (found != null) return found; }
        return null;
    }
    private void buildSettings(LinearLayout content) {
        content.addView(ui.sectionHeader("재생"));
        LinearLayout group = ui.group();
        // What YouTube itself last said of the sign-in (each played page asks), so it is plain whether it took.
        String state = accountState();
        LinearLayout login = ui.listRow(R.drawable.ic_person, ACCENT, "유튜브 로그인", state, ui.chevron(), () -> { player.signIn(); player.attach(screen); showPlayer(); });
        accountLine = findText(login, state);
        ui.addRow(group, login, true);
        // 오디오 도구: yt-dlp (and Python, ffmpeg) in the app's Linux, for MP3 and for Groq Whisper's transcripts of songs.
        boolean tools = YouTubeAudio.mp3Ready(this);
        ui.addRow(group, ui.listRow(R.drawable.ic_download, ACCENT, "오디오 도구 (yt-dlp)", tools ? "준비됨 · MP3 받기와 자막 없는 영상의 Whisper 대본에 써요" : "없음 · 누르면 받아요 (MP3, 노래 대본에 필요)",
            ui.chevron(), () -> { if (YouTubeAudio.mp3Ready(this)) toast("이미 준비돼 있어요"); else prepareAudio("MP3·노래 대본 받기", () -> toast("오디오 도구가 준비됐어요")); }), true);
        // 화질 is chosen only on the video's own button row (the small menu there); not repeated here.
        ui.addRow(group, ui.switchRow("화면 꺼져도 계속 재생", "유튜브 프리미엄 회원용 · 음악 앱처럼 화면을 끄거나 다른 앱으로 가도 이어서 나와요", player.background(),
            value -> { store.settings.edit().putBoolean(MyTubePlayer.BACKGROUND, value).apply(); if (value && player.playing()) MyTubeService.start(this); if (!value) MyTubeService.stop(this); }), false);
        content.addView(group);
        content.addView(ui.footer("유튜브 로그인은 AI 브라우저와 같은 로그인을 써요. 프리미엄이면 광고 없이 재생돼요(프리미엄 라이트는 음악 영상에 광고가 나오고 백그라운드 재생이 안 될 수 있어요). "
            + "피드와 고른 목록, 좋아요는 이 휴대폰에만 저장돼요. 고르는 AI는 메인 대화의 AI예요. 재생은 유튜브 페이지 그대로라, 업로더가 막은 영상은 건너뛰어요."));
    }

    /** The quality sheet: the choices, and what this video has (or that it is chosen on the video itself). */
    /** ✕ (안 볼래요) asks once, so a stray tap does not drop the video. */
    private void confirmSkip() {
        if (player.current() == null) return;
        android.app.AlertDialog dialog = Ui.dialog(this).setTitle("삭제하시겠습니까?")
            .setMessage("이 영상을 다음 추천에서 빼고 다음 영상으로 넘어가요.")
            .setNegativeButton("취소", null).setPositiveButton("삭제", (d, w) -> player.skip()).create();
        dialogs.add(dialog); dialog.setOnDismissListener(d -> dialogs.remove(dialog)); dialog.show();
    }
    /** 화질: a small menu at the button; a video whose quality the app cannot set says so instead. */
    private void chooseQuality() {
        if (!player.qualitySettable()) { toast("이 영상은 앱에서 화질을 바꿀 수 없어요 · 영상 화면의 ⚙에서 바꿔 주세요"); return; }
        ui.miniMenu(qualityChip, MyTube.QUALITY_LABELS, MyTube.qualityIndex(player.quality()), i -> player.quality(MyTube.QUALITY_CODES[i]));
    }

    // ── small things ─────────────────────────────────────────────────────────
    /** The AI 브라우저's AI mark (AiMark, drawn in code) before an AI action's label, in the label's color. */
    private Button withAiMark(Button chip) {
        AiMark mark = new AiMark(getResources().getDisplayMetrics().density); mark.setTint(TEXT); mark.setBounds(0, 0, ui.dp(20), ui.dp(20));
        chip.setCompoundDrawablesRelative(mark, null, null, null); chip.setCompoundDrawablePadding(ui.dp(4));
        return chip;
    }
    private Button withIcon(Button chip, int icon) {
        android.graphics.drawable.Drawable d = getDrawable(icon); if (d == null) return chip;
        d = d.mutate(); d.setTint(TEXT); d.setBounds(0, 0, ui.dp(16), ui.dp(16)); chip.setCompoundDrawablesRelative(d, null, null, null); chip.setCompoundDrawablePadding(ui.dp(6));
        return chip;
    }
    private void loadFrame(ImageView view, String id, boolean live) {
        // A broadcast's picture changes as it goes on: kept only for a few minutes (its own key), others for the session.
        String key = live ? id + "@live" + (System.currentTimeMillis() / (5 * 60_000)) : id;
        Bitmap kept = FRAMES.get(key); view.setTag(id);
        if (kept != null) { view.setImageBitmap(kept); return; }
        work.execute(() -> {
            for (String url : MyTube.frames(id, live)) {
                try {
                    java.net.HttpURLConnection http = (java.net.HttpURLConnection) new java.net.URL(url).openConnection();
                    http.setConnectTimeout(10_000); http.setReadTimeout(15_000);
                    Bitmap bitmap;
                    try (java.io.InputStream in = http.getInputStream()) { bitmap = BitmapFactory.decodeStream(in); } finally { http.disconnect(); }
                    // YouTube answers a missing picture with a tiny gray placeholder: try the next one.
                    if (bitmap == null || bitmap.getWidth() <= 120) continue;
                    FRAMES.put(key, bitmap);
                    main.post(() -> { if (!destroyed && id.equals(view.getTag())) view.setImageBitmap(bitmap); });
                    return;
                } catch (Exception unavailable) { /* the next picture */ }
            }
        });
    }
    private static String join(String... parts) { StringBuilder out = new StringBuilder(); for (String p : parts) if (p != null && !p.isBlank()) out.append(out.length() == 0 ? "" : " · ").append(p); return out.toString(); }
    private static String ago(long at) {
        long minutes = Math.max(0, (System.currentTimeMillis() - at) / 60_000);
        return minutes < 1 ? "방금" : minutes < 60 ? minutes + "분 전" : minutes < 1440 ? minutes / 60 + "시간 전" : minutes / 1440 + "일 전";
    }
    private void toast(String text) { if (text != null && !text.isBlank()) Toast.makeText(this, text, Toast.LENGTH_LONG).show(); }
}
