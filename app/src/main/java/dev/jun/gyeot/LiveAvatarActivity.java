package dev.jun.gyeot;

import android.Manifest;
import android.animation.ValueAnimator;
import android.app.Activity;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.content.res.ColorStateList;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.Canvas;
import android.graphics.ColorFilter;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.PixelFormat;
import android.graphics.RadialGradient;
import android.graphics.RectF;
import android.graphics.Shader;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.GradientDrawable;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;
import android.speech.tts.TextToSpeech;
import android.speech.tts.UtteranceProgressListener;
import android.text.TextUtils;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.view.WindowInsets;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.HorizontalScrollView;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;
import android.widget.Toast;

import dev.jun.gyeot.core.LiveAvatarPlan;
import dev.jun.gyeot.core.LiveMotion;
import dev.jun.gyeot.core.VoiceControl;

import java.io.File;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Random;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/**
 * 아바타 만들기 (준: "live 2d캐릭터를 생성하는 아바타 만들기 기능을 구축해줘", "2d라이브 에이전트 아바타를 만드는거라고 보면돼"):
 * the stage (the avatar in use: it breathes, blinks, looks about, is touched as 퍼레 is, talks with its mouth moving to the
 * words, makes faces and gestures, and follows 음성조작 while it runs), its settings (the main chat's face, answers said aloud),
 * the avatars made, and making a new one: GPT image draws the character (as many candidates as 준 wants), 준 picks one, Nano
 * Banana (Antigravity) separates its parts (each tried again until it comes out well), and the rig is built (LiveAvatarMaker).
 * No camera and no microphone moves it (준: "나를 흉내내는 캐릭터를 만드는개 아니라서").
 *
 * Third layout (준, 0.4.881: "Ui가너무 널빤지 같아 컴팩트하고 애플같이 세련되고 편의성 좋게 고급지게", for this screen and the
 * making screens alike): no long page any more. The avatar fills the screen on a soft canvas; a floating glass bar at the top
 * (back, the avatar's name, 내 아바타, 새로 만들기, more); a floating dock at the bottom: a small tab bar (표정, 동작, 상태, 말
 * 시키기) whose tab opens one strip of chips above it, and the talk capsule (a round mic that pulses while it listens, the
 * field, send) with 음성조작's model as a tiny chip. 내 아바타 is a sheet of rounded tiles; making one is a sheet with the form,
 * the candidates as a grid, and the progress as a ring with small step chips; settings are a sheet from the menu.
 */
public final class LiveAvatarActivity extends Activity {
    private static final int PICK = 41, MIC = 42;
    private Ui ui;
    private AppStore store;
    private final Handler main = new Handler(Looper.getMainLooper());
    private final ExecutorService io = Executors.newSingleThreadExecutor(r -> { Thread t = new Thread(r, "gyeot-live-avatar-ui"); t.setDaemon(true); return t; });
    private final Random random = new Random();
    private boolean destroyed, resumed;
    private FrameLayout root;
    private LinearLayout topBar, dock, tray, tabs, emptyBox;
    private HorizontalScrollView trayScroll;
    private LiveAvatarView stage;
    private TextView bubble, empty, nameLine, subLine, jobPillText;
    private Ring jobRing;
    private LinearLayout jobPill;
    private View emptyAction;
    private EditText nameIn, descIn;
    private String style = LiveAvatarPlan.STYLES[0][0];
    private int count = 4, tries = 3;
    private byte[] reference;
    private TextView referenceNote;
    private ImageView referenceThumb;
    private final Map<String, Bitmap> thumbs = new java.util.concurrent.ConcurrentHashMap<>();
    private Voice voice;
    private LiveAvatarTalk talker;
    private boolean talking;
    private EditText chatIn;
    private TextView modelLine;
    private ImageView micButton;
    private View micHalo;
    private ValueAnimator pulse;
    private String lastPhase = "";
    private int stageTicket, openTab = -1;
    /** The making sheet while it is open (its body is rebuilt as the job moves), and 내 아바타's. */
    private Ui.Sheet makeSheet, avatarsSheet;
    private LinearLayout makeBody, avatarsBody;
    private String avatarName = "";

    @Override public void onCreate(Bundle state) {
        super.onCreate(state);
        ui = new Ui(this);
        store = ((GyeotApp) getApplication()).store();
        root = new FrameLayout(this);
        root.setBackground(new Backdrop());
        setContentView(root);
        draw();
        root.setOnApplyWindowInsetsListener((v, insets) -> {
            android.graphics.Insets bars = insets.getInsets(WindowInsets.Type.systemBars() | WindowInsets.Type.displayCutout());
            int ime = insets.getInsets(WindowInsets.Type.ime()).bottom;
            FrameLayout.LayoutParams tp = (FrameLayout.LayoutParams) topBar.getLayoutParams();
            tp.topMargin = bars.top + ui.dp(8); tp.leftMargin = bars.left + ui.dp(12); tp.rightMargin = bars.right + ui.dp(12); topBar.setLayoutParams(tp);
            FrameLayout.LayoutParams dp = (FrameLayout.LayoutParams) dock.getLayoutParams();
            dp.bottomMargin = Math.max(bars.bottom, ime) + ui.dp(10); dp.leftMargin = bars.left + ui.dp(12); dp.rightMargin = bars.right + ui.dp(12); dock.setLayoutParams(dp);
            // The avatar keeps its place when the keyboard opens: only the bars (and the dock's own height) move it.
            stageBars = bars; placeStage();
            insetTop = bars.top; placeBubble();
            FrameLayout.LayoutParams jp = (FrameLayout.LayoutParams) jobPill.getLayoutParams(); jp.topMargin = bars.top + ui.dp(70); jobPill.setLayoutParams(jp);
            return insets;
        });
        // the avatar stands above the dock and its open panel (표정, 동작…), so they never cover its body (준, after 0.4.903)
        dock.addOnLayoutChangeListener((v, l, t, r, b, ol, ot, or, ob) -> { if (b - t != ob - ot) v.post(this::placeStage); });
        root.requestApplyInsets();
        LiveAvatarMaker.Job unfinished = LiveAvatarMaker.job;
        if (unfinished == null) io.execute(this::reopenUnfinished);
    }

    // ── the look: glass, the canvas, the progress ring ──────────────────────────────
    /** A floating surface: the card color a little see-through, a hairline edge, fully round or with the given radius. */
    private GradientDrawable glass(int radius) {
        GradientDrawable g = new GradientDrawable();
        g.setColor((Ui.CARD & 0x00ffffff) | (Ui.DARK ? 0xd8000000 : 0xe0000000));
        g.setCornerRadius(ui.dp(radius));
        g.setStroke(Math.max(1, ui.dp(0.7f)), Ui.DARK ? 0x14ffffff : 0x0d000000);
        return g;
    }
    private void floatUp(View v) { ui.lift(v, 10); }
    /** The stage's canvas: a soft wash from the top, a warm glow behind the avatar and a faint dot grid. */
    private final class Backdrop extends Drawable {
        private final Paint fill = new Paint(), glow = new Paint(Paint.ANTI_ALIAS_FLAG), dot = new Paint(Paint.ANTI_ALIAS_FLAG);
        @Override protected void onBoundsChange(android.graphics.Rect b) {
            int top = Ui.DARK ? 0xff1a1917 : 0xfffbfaf7, bottom = Ui.BG;
            fill.setShader(new LinearGradient(0, b.top, 0, b.bottom, top, bottom, Shader.TileMode.CLAMP));
            float r = Math.max(1, Math.max(b.width(), b.height()) * 0.55f);
            glow.setShader(new RadialGradient(b.exactCenterX(), b.top + b.height() * 0.42f, r, (Ui.ACCENT & 0x00ffffff) | (Ui.DARK ? 0x16000000 : 0x10000000), 0x00000000, Shader.TileMode.CLAMP));
            dot.setColor(Ui.DARK ? 0x10ffffff : 0x12000000);
        }
        @Override public void draw(Canvas c) {
            android.graphics.Rect b = getBounds();
            c.drawRect(b, fill); c.drawRect(b, glow);
            float step = ui.dp(22), rad = ui.dp(1.1f);
            for (float y = b.top + step / 2; y < b.bottom; y += step) for (float x = b.left + step / 2; x < b.right; x += step) c.drawCircle(x, y, rad, dot);
        }
        @Override public void setAlpha(int a) {}
        @Override public void setColorFilter(ColorFilter f) {}
        @Override public int getOpacity() { return PixelFormat.OPAQUE; }
    }
    /** A small progress ring: the share done in the accent over a quiet track; spins when the share is not known (drawing). */
    private final class Ring extends View {
        private final Paint track = new Paint(Paint.ANTI_ALIAS_FLAG), arc = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final RectF box = new RectF();
        private float share = -1, spin;
        private ValueAnimator spinner;
        Ring(float stroke) {
            super(LiveAvatarActivity.this);
            for (Paint p : new Paint[]{track, arc}) { p.setStyle(Paint.Style.STROKE); p.setStrokeWidth(ui.dp(stroke)); p.setStrokeCap(Paint.Cap.ROUND); }
            track.setColor(Ui.FILL); arc.setColor(Ui.ACCENT);
            setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO);
        }
        void share(float s) {
            share = s;
            if (s < 0 && spinner == null && Ui.motion()) {
                spinner = ValueAnimator.ofFloat(0, 360); spinner.setDuration(1100); spinner.setRepeatCount(ValueAnimator.INFINITE); spinner.setInterpolator(new android.view.animation.LinearInterpolator());
                spinner.addUpdateListener(a -> { spin = (float) a.getAnimatedValue(); invalidate(); }); spinner.start();
            } else if (s >= 0 && spinner != null) { spinner.cancel(); spinner = null; }
            invalidate();
        }
        @Override protected void onDetachedFromWindow() { if (spinner != null) { spinner.cancel(); spinner = null; } super.onDetachedFromWindow(); }
        @Override protected void onDraw(Canvas c) {
            float in = track.getStrokeWidth() / 2 + 1; box.set(in, in, getWidth() - in, getHeight() - in);
            c.drawArc(box, 0, 360, false, track);
            if (share < 0) c.drawArc(box, spin - 90, 90, false, arc);
            else if (share > 0) c.drawArc(box, -90, 360 * Math.min(1, share), false, arc);
        }
    }

    // ── the screen ───────────────────────────────────────────────────────────────────
    private void draw() {
        // the stage fills the screen
        stage = new LiveAvatarView(this);
        root.addView(stage, new FrameLayout.LayoutParams(-1, -1));
        stage.onTouched(new LiveAvatarView.Touched() {
            @Override public void tapped(boolean head) { closeTray(); tap(head); }
            @Override public void held() { if (!talking) toggleTalk(); }
            @Override public void petted() { say(pick("헤헤, 좋아.", "쓰담쓰담 최고야!", "기분 좋아져."), false); }
            @Override public void dizzy() { say(pick("어질어질…", "그만 그만, 눈이 돌아가!", "우왓, 빙글빙글해."), false); }
        });

        // On a wide screen the top bar, the empty card and the dock share one centered column, so their edges line up.
        int wide = getResources().getConfiguration().screenWidthDp, column = wide > 600 ? ui.dp(480) : -1;
        // when there is no avatar to show
        emptyBox = ui.column(); emptyBox.setGravity(Gravity.CENTER_HORIZONTAL); emptyBox.setPadding(ui.dp(22), ui.dp(22), ui.dp(22), ui.dp(20));
        emptyBox.setBackground(glass(Ui.R_CARD)); floatUp(emptyBox);
        ImageView emptyIcon = new ImageView(this); emptyIcon.setImageResource(R.drawable.ic_person); emptyIcon.setImageTintList(ColorStateList.valueOf(Ui.ACCENT));
        emptyIcon.setBackground(ui.shape(Ui.ACCENT_SOFT, Ui.PILL)); emptyIcon.setPadding(ui.dp(12), ui.dp(12), ui.dp(12), ui.dp(12)); emptyIcon.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
        emptyBox.addView(emptyIcon, new LinearLayout.LayoutParams(ui.dp(48), ui.dp(48)));
        empty = ui.label("", 15, Ui.TEXT); empty.setGravity(Gravity.CENTER); empty.setLineSpacing(ui.dp(3), 1); empty.setPadding(0, ui.dp(12), 0, ui.dp(14));
        emptyBox.addView(empty, new LinearLayout.LayoutParams(-2, -2));
        emptyAction = ui.pill("새 아바타 만들기", R.drawable.ic_add, true, this::openMake);
        emptyBox.addView(emptyAction, new LinearLayout.LayoutParams(-2, -2));
        FrameLayout.LayoutParams ep = new FrameLayout.LayoutParams(column, -2, Gravity.CENTER);
        ep.bottomMargin = ui.dp(40); if (column < 0) ep.leftMargin = ep.rightMargin = ui.dp(12); root.addView(emptyBox, ep); emptyBox.setVisibility(View.GONE);

        // the top bar: back, who it is (a tap: 내 아바타), then 내 아바타, 새로 만들기 and more
        topBar = ui.row(); topBar.setBackground(glass(Ui.PILL)); topBar.setPadding(ui.dp(5), ui.dp(5), ui.dp(5), ui.dp(5)); floatUp(topBar);
        topBar.addView(round(R.drawable.ic_back, "뒤로", this::finish), new LinearLayout.LayoutParams(ui.dp(40), ui.dp(40)));
        LinearLayout who = ui.column(); who.setPadding(ui.dp(10), 0, ui.dp(6), 0); who.setGravity(Gravity.CENTER_VERTICAL);
        nameLine = ui.text("아바타", 15.5f, 700, Ui.TEXT); nameLine.setSingleLine(true); nameLine.setEllipsize(TextUtils.TruncateAt.END); nameLine.setLetterSpacing(-0.015f);
        android.graphics.drawable.Drawable down = getDrawable(R.drawable.ic_chevron_down);
        if (down != null) { down = down.mutate(); down.setTint(Ui.MUTED); down.setBounds(0, 0, ui.dp(14), ui.dp(14)); nameLine.setCompoundDrawablesRelative(null, null, down, null); nameLine.setCompoundDrawablePadding(ui.dp(3)); }
        subLine = ui.text("음성조작 AI로 대화해요", 11.5f, 480, Ui.MUTED); subLine.setSingleLine(true); subLine.setEllipsize(TextUtils.TruncateAt.END);
        // the name keeps its own width, so its chevron sits right after it instead of at the far end of the bar
        who.addView(nameLine, new LinearLayout.LayoutParams(-2, -2)); who.addView(subLine, new LinearLayout.LayoutParams(-2, -2));
        who.setOnClickListener(v -> openAvatars()); Ui.pressable(who, true); who.setContentDescription("내 아바타 열기"); who.setFocusable(true);
        topBar.addView(who, new LinearLayout.LayoutParams(0, ui.dp(40), 1));
        topBar.addView(round(R.drawable.ic_layers, "내 아바타", this::openAvatars), roundParams(4));
        topBar.addView(round(R.drawable.ic_add, "새 아바타 만들기", this::openMake), roundParams(4));
        ImageView[] more = {null};
        more[0] = round(R.drawable.ic_more, "아바타 메뉴", () -> menu(more[0]));
        topBar.addView(more[0], roundParams(4));
        root.addView(topBar, new FrameLayout.LayoutParams(column, -2, Gravity.TOP | Gravity.CENTER_HORIZONTAL));

        // the job under the bar while one is being made: a small ring and where it is; a tap opens the making sheet
        jobPill = ui.row(); jobPill.setBackground(glass(Ui.PILL)); jobPill.setPadding(ui.dp(8), ui.dp(6), ui.dp(14), ui.dp(6)); floatUp(jobPill);
        jobRing = new Ring(2.5f); jobPill.addView(jobRing, new LinearLayout.LayoutParams(ui.dp(20), ui.dp(20)));
        jobPillText = ui.text("", 12.5f, 600, Ui.TEXT); jobPillText.setSingleLine(true); jobPillText.setEllipsize(TextUtils.TruncateAt.END); jobPillText.setPadding(ui.dp(8), 0, 0, 0);
        jobPill.addView(jobPillText, new LinearLayout.LayoutParams(-2, -2));
        jobPill.setOnClickListener(v -> openMake()); Ui.pressable(jobPill, true); jobPill.setFocusable(true);
        FrameLayout.LayoutParams jp = new FrameLayout.LayoutParams(-2, -2, Gravity.TOP | Gravity.CENTER_HORIZONTAL); jp.topMargin = ui.dp(70);
        root.addView(jobPill, jp); jobPill.setVisibility(View.GONE);

        // what it says
        bubble = ui.text("", 15, 520, Ui.TEXT); bubble.setBackground(glass(Ui.R_GROUP)); bubble.setPadding(ui.dp(16), ui.dp(10), ui.dp(16), ui.dp(11));
        bubble.setMaxLines(4); bubble.setEllipsize(TextUtils.TruncateAt.END); bubble.setLineSpacing(ui.dp(2), 1); floatUp(bubble); bubble.setAlpha(0); bubble.setMaxWidth(ui.dp(320));
        bubble.setAccessibilityLiveRegion(View.ACCESSIBILITY_LIVE_REGION_POLITE);
        FrameLayout.LayoutParams bp = new FrameLayout.LayoutParams(-2, -2, Gravity.TOP | Gravity.CENTER_HORIZONTAL); bp.topMargin = ui.dp(74); bp.leftMargin = bp.rightMargin = ui.dp(24);
        root.addView(bubble, bp);

        // the dock: the open tab's chips, the tab bar, the talk capsule and the model
        dock = ui.column(); dock.setClipChildren(false); dock.setClipToPadding(false);
        tray = ui.row(); tray.setBackground(glass(Ui.PILL)); tray.setPadding(ui.dp(6), ui.dp(4), ui.dp(6), ui.dp(4)); floatUp(tray);
        trayScroll = new HorizontalScrollView(this); trayScroll.setHorizontalScrollBarEnabled(false); trayScroll.setOverScrollMode(View.OVER_SCROLL_NEVER);
        trayScroll.addView(tray); trayScroll.setVisibility(View.GONE); trayScroll.setClipToPadding(false); trayScroll.setPadding(0, ui.dp(4), 0, ui.dp(12));
        dock.addView(trayScroll, new LinearLayout.LayoutParams(-1, -2));

        tabs = ui.row(); tabs.setBackground(glass(Ui.PILL)); tabs.setPadding(ui.dp(4), ui.dp(4), ui.dp(4), ui.dp(4)); floatUp(tabs);
        String[] tabNames = {"표정", "동작", "상태", "말 시키기"};
        int[] tabIcons = {R.drawable.ic_smile, R.drawable.ic_hand, R.drawable.ic_wave, R.drawable.ic_sound};
        for (int i = 0; i < tabNames.length; i++) { int index = i; tabs.addView(tab(tabIcons[i], tabNames[i], () -> toggleTab(index)), new LinearLayout.LayoutParams(0, ui.dp(50), 1)); }
        LinearLayout.LayoutParams tbp = new LinearLayout.LayoutParams(-1, -2); tbp.bottomMargin = ui.dp(8); dock.addView(tabs, tbp);

        LinearLayout composer = ui.row(); composer.setClipChildren(false); composer.setBackground(glass(Ui.PILL)); composer.setPadding(ui.dp(5), ui.dp(5), ui.dp(5), ui.dp(5)); floatUp(composer);
        FrameLayout micBox = new FrameLayout(this); micBox.setClipChildren(false);
        micHalo = new View(this); micHalo.setBackground(ui.shape(Ui.ACCENT, Ui.PILL)); micHalo.setAlpha(0); micHalo.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
        micBox.addView(micHalo, new FrameLayout.LayoutParams(ui.dp(40), ui.dp(40), Gravity.CENTER));
        micButton = ui.iconButton(R.drawable.ic_mic, Ui.ACCENT_SOFT, Ui.ACCENT, "말로 대화하기", this::toggleTalk); micButton.setPadding(ui.dp(9), ui.dp(9), ui.dp(9), ui.dp(9));
        micBox.addView(micButton, new FrameLayout.LayoutParams(ui.dp(40), ui.dp(40), Gravity.CENTER));
        composer.addView(micBox, new LinearLayout.LayoutParams(ui.dp(44), ui.dp(44)));
        chatIn = new EditText(this); chatIn.setHint("글로 말 걸기"); chatIn.setContentDescription("아바타에게 할 말"); chatIn.setBackground(null);
        chatIn.setTextSize(15.5f); chatIn.setTextColor(Ui.TEXT); chatIn.setHintTextColor(Ui.MUTED); chatIn.setPadding(ui.dp(10), 0, ui.dp(6), 0);
        chatIn.setFilters(new android.text.InputFilter[]{new android.text.InputFilter.LengthFilter(400)});
        chatIn.setImeOptions(android.view.inputmethod.EditorInfo.IME_ACTION_SEND); chatIn.setSingleLine(true);
        chatIn.setOnEditorActionListener((v, action, event) -> { if (action == android.view.inputmethod.EditorInfo.IME_ACTION_SEND) { sendTyped(); return true; } return false; });
        chatIn.setOnFocusChangeListener((v, has) -> { if (has) closeTray(); });
        composer.addView(chatIn, new LinearLayout.LayoutParams(0, ui.dp(44), 1));
        ImageView send = ui.sendButton("보내기", this::sendTyped);
        composer.addView(send, new LinearLayout.LayoutParams(ui.dp(48), ui.dp(48)));
        dock.addView(composer, new LinearLayout.LayoutParams(-1, -2));

        // 음성조작's model, the same menu as every chat's: a tiny chip under the capsule
        modelLine = ModelLine.make(this, ui, v -> chooseModel());
        modelLine.setTextSize(12); modelLine.setMinHeight(ui.dp(28)); modelLine.setMinimumHeight(ui.dp(28)); modelLine.setBackground(glass(Ui.PILL)); modelLine.setPadding(ui.dp(12), 0, ui.dp(10), 0);
        LinearLayout modelRow = ui.row(); modelRow.setGravity(Gravity.CENTER); modelRow.setPadding(0, ui.dp(8), 0, 0);
        TextView modelWhat = ui.text("음성조작 AI", 11.5f, 500, Ui.MUTED); modelWhat.setPadding(0, 0, ui.dp(6), 0); modelWhat.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
        modelRow.addView(modelWhat); modelRow.addView(modelLine, new LinearLayout.LayoutParams(-2, ui.dp(28)));
        dock.addView(modelRow, new LinearLayout.LayoutParams(-1, -2));
        modelLabel();
        FrameLayout.LayoutParams dp = new FrameLayout.LayoutParams(column, -2, Gravity.BOTTOM | Gravity.CENTER_HORIZONTAL);
        root.addView(dock, dp);
        FrontAgent.put(this, "아바타와 대화", chatIn, this::sendTyped, () -> talker != null && talking, this::stopTalk);

        refreshJob(); loadStage();
    }
    /** A small round glass button of the bars: the glyph in ink on the soft fill. */
    private ImageView round(int icon, String description, Runnable action) {
        ImageView v = ui.iconButton(icon, Ui.FILL, Ui.TEXT, description, action); v.setPadding(ui.dp(10), ui.dp(10), ui.dp(10), ui.dp(10)); return v;
    }
    private LinearLayout.LayoutParams roundParams(int left) { LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(ui.dp(40), ui.dp(40)); p.leftMargin = ui.dp(left); return p; }
    /** One tab of the dock's bar: a small glyph over its name; the open one sits on the accent's soft wash. */
    private View tab(int icon, String name, Runnable action) {
        LinearLayout t = ui.column(); t.setGravity(Gravity.CENTER);
        ImageView glyph = new ImageView(this); glyph.setImageResource(icon); glyph.setImageTintList(ColorStateList.valueOf(Ui.MUTED)); glyph.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
        LinearLayout.LayoutParams gp = new LinearLayout.LayoutParams(ui.dp(20), ui.dp(20)); gp.gravity = Gravity.CENTER_HORIZONTAL; t.addView(glyph, gp);
        // the name centered right under its glyph (a match-parent label left it at the tab's left edge)
        TextView label = ui.text(name, 11, 600, Ui.MUTED); label.setGravity(Gravity.CENTER); label.setSingleLine(true); label.setIncludeFontPadding(false);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-2, -2); lp.gravity = Gravity.CENTER_HORIZONTAL; lp.topMargin = ui.dp(4); t.addView(label, lp);
        t.setContentDescription(name); t.setFocusable(true); t.setOnClickListener(v -> { Ui.tick(v); action.run(); }); Ui.pressable(t, true);
        return t;
    }
    private void markTabs() {
        for (int i = 0; i < tabs.getChildCount(); i++) {
            LinearLayout t = (LinearLayout) tabs.getChildAt(i); boolean on = i == openTab;
            t.setBackground(on ? ui.lens(Ui.PILL) : null);
            ((ImageView) t.getChildAt(0)).setImageTintList(ColorStateList.valueOf(on ? Ui.ACCENT : Ui.MUTED));
            ((TextView) t.getChildAt(1)).setTextColor(on ? Ui.ACCENT : Ui.MUTED);
            t.setSelected(on);
        }
    }
    /** Opens the tab's chips above the bar, or closes them when that tab was open. */
    private void toggleTab(int index) {
        if (openTab == index) { closeTray(); return; }
        openTab = index; markTabs();
        tray.removeAllViews();
        switch (index) {
            case 0 -> fill(LiveMotion.EXPRESSIONS, key -> { LiveAvatarDrawable d = need(); if (d != null) d.motion().expression(key, SystemClock.uptimeMillis(), 4000); });
            case 1 -> fill(LiveMotion.GESTURES, key -> { LiveAvatarDrawable d = need(); if (d != null) d.motion().play(key, SystemClock.uptimeMillis()); });
            case 2 -> {
                Map<String, String> states = new LinkedHashMap<>();
                String[] names = {"대기", "듣는 중", "들리는 중", "생각 중", "일하는 중", "말하는 중", "기쁨", "슬픔", "오류"};
                for (int i = 0; i < LiveMotion.STATES.size() && i < names.length; i++) states.put(LiveMotion.STATES.get(i), names[i]);
                fill(states, key -> {
                    LiveAvatarDrawable d = need(); if (d == null) return;
                    long now = SystemClock.uptimeMillis(); d.motion().state(key, now);
                    if ("speaking".equals(key)) d.motion().say("안녕하세요 반가워요 오늘도 같이 해 봐요", now, 0);
                    else d.motion().quiet(now);
                });
            }
            default -> {
                Map<String, String> lines = new LinkedHashMap<>();
                for (String l : lines()) lines.put(l, l.length() > 14 ? l.substring(0, 13) + "…" : l);
                lines.put("\u0000type", "직접 적기");
                fill(lines, key -> { if ("\u0000type".equals(key)) typeLine(); else if (need() != null) say(key, true); });
            }
        }
        trayScroll.scrollTo(0, 0);
        if (trayScroll.getVisibility() != View.VISIBLE) {
            trayScroll.setVisibility(View.VISIBLE);
            if (Ui.motion()) { trayScroll.setAlpha(0); trayScroll.setTranslationY(ui.dp(12)); trayScroll.animate().alpha(1).translationY(0).setDuration(260).setInterpolator(Ui.EASE_OUT).start(); }
        }
    }
    private void closeTray() {
        if (openTab < 0) return;
        openTab = -1; markTabs();
        if (!Ui.motion()) { trayScroll.setVisibility(View.GONE); return; }
        trayScroll.animate().alpha(0).translationY(ui.dp(8)).setDuration(180).withEndAction(() -> { if (openTab < 0) trayScroll.setVisibility(View.GONE); }).start();
    }
    private interface Pick { void pick(String key); }
    private void fill(Map<String, String> items, Pick pick) {
        int i = 0;
        for (Map.Entry<String, String> e : items.entrySet()) {
            String key = e.getKey();
            TextView chip = ui.text(e.getValue(), 13.5f, 600, Ui.TEXT); chip.setGravity(Gravity.CENTER); chip.setSingleLine(true);
            chip.setBackground(ui.shape(Ui.FILL, Ui.PILL)); chip.setPadding(ui.dp(14), 0, ui.dp(14), 0); chip.setMinHeight(ui.dp(36)); chip.setMinimumHeight(ui.dp(36));
            chip.setContentDescription(key.startsWith("\u0000") ? e.getValue() : e.getValue().endsWith("…") ? key : e.getValue());
            chip.setFocusable(true); chip.setOnClickListener(v -> { Ui.tick(v); pick.pick(key); }); Ui.pressable(chip, false);
            LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(-2, ui.dp(36)); if (i++ > 0) p.leftMargin = ui.dp(6);
            tray.addView(chip, p);
        }
    }
    private LiveAvatarDrawable need() {
        LiveAvatarDrawable d = stage.avatar();
        if (d == null) Toast.makeText(this, "먼저 아바타를 만들어 주세요", Toast.LENGTH_SHORT).show();
        return d;
    }
    private void menu(View at) {
        String id = LiveAvatarStore.current(this);
        Ui.Menu m = ui.menu("아바타");
        m.item(R.drawable.ic_layers, "내 아바타", this::openAvatars);
        m.item(R.drawable.ic_add, "새 아바타 만들기", this::openMake);
        m.item(R.drawable.ic_settings, "설정", this::openSettings);
        if (!id.isEmpty()) {
            m.line();
            m.item("이름 바꾸기", () -> rename(id));
            m.item("부위 다시 맞추기", () -> again(id));
            m.danger("이 아바타 지우기", () -> delete(id));
        }
        m.show(at);
    }
    /** 설정: the two switches, in a sheet. */
    private void openSettings() {
        Ui.Sheet sheet = ui.selectionSheet("아바타 설정", null);
        LinearLayout settings = ui.group();
        ui.addRow(settings, ui.switchRow("메인 대화 얼굴로 쓰기", "메인 대화 위의 프로필 자리에 이 아바타가 나와 생각·기쁨·졸림을 표정으로 보여요", LiveAvatarStore.face(this), on -> LiveAvatarStore.face(this, on)), false);
        ui.addRow(settings, ui.switchRow("음성조작 답을 아바타가 말하기", "이 화면이 열려 있을 때 음성조작의 답을 음성조작 목소리로 소리 내 말해요", LiveAvatarStore.aloud(this), on -> { LiveAvatarStore.aloud(this, on); LiveAvatarBus.answersAloud = on && resumed; }), false);
        sheet.body.addView(settings);
        sheet.body.addView(ui.footer("음성조작과 같은 AI가 아바타가 되어 답하고, 음성조작 목소리로 입을 움직여 말해요. 톡 치기·여러 번 치기·머리 쓰다듬기에도 반응하고, 꾹 누르면 말로 대화를 시작해요."));
        sheet.show();
    }

    /** Back closes the open strip of chips first, then the screen. */
    @SuppressWarnings("deprecation")
    @Override public void onBackPressed() { if (openTab >= 0) { closeTray(); return; } super.onBackPressed(); }

    // ── the stage ────────────────────────────────────────────────────────────────────
    private void loadStage() {
        int ticket = ++stageTicket;
        io.execute(() -> {
            LiveAvatarDrawable d = LiveAvatarDrawable.current(this, false, true);
            String cur = LiveAvatarStore.current(this);
            String oldId = d == null && !cur.isEmpty() && LiveAvatarDrawable.old(this, cur) ? cur : "";
            main.post(() -> {
                if (destroyed || ticket != stageTicket) { if (d != null) d.recycle(); return; }
                stage.avatar(d);
                if (talker != null) { talker.close(); talker = null; talking = false; talkLabel(); }
                avatarName = d == null ? "" : d.name;
                nameLine.setText(d == null ? "아바타" : d.name);
                emptyBox.setVisibility(d == null ? View.VISIBLE : View.GONE);
                if (d == null && !oldId.isEmpty()) {
                    empty.setText("이 아바타는 예전 방식으로 나눠서\n움직이지 않아요.");
                    swapEmptyAction("부위 새로 나누기", R.drawable.ic_refresh, () -> again(oldId));
                } else if (d == null) {
                    empty.setText("아직 아바타가 없어요.\n캐릭터를 그려서 만들어 볼까요?");
                    swapEmptyAction("새 아바타 만들기", R.drawable.ic_add, this::openMake);
                }
                if (d != null && Ui.motion()) { stage.setAlpha(0); stage.setScaleX(0.97f); stage.setScaleY(0.97f); stage.animate().alpha(1).scaleX(1).scaleY(1).setDuration(420).setInterpolator(Ui.EASE_OUT).start(); }
                if (d != null) { long now = SystemClock.uptimeMillis(); d.motion().expression("smile", now, 2500); d.motion().play("bow", now); }
                refreshAvatars();
            });
        });
    }
    private void swapEmptyAction(String label, int icon, Runnable action) {
        int at = emptyBox.indexOfChild(emptyAction); if (at < 0) return;
        emptyBox.removeView(emptyAction);
        emptyAction = ui.pill(label, icon, true, action);
        emptyBox.addView(emptyAction, at, new LinearLayout.LayoutParams(-2, -2));
    }
    private void tap(boolean head) {
        LiveAvatarDrawable d = stage.avatar(); if (d == null) return;
        long now = SystemClock.uptimeMillis();
        if (head) { d.motion().play("tilt", now); d.motion().expression("surprised", now, 1200); bubble(pick("응? 불렀어?", "머리 쓰다듬어 줄 거야?", "왜애?")); }
        else { d.motion().play("hop", now); d.motion().expression(pick("smile", "joy", "wink"), now, 2200); bubble(pick("히히, 간지러워!", "뭐 도와줄까?", "오늘도 같이 힘내자!", "여기 있어!")); }
    }
    private String pick(String... lines) { return lines[random.nextInt(lines.length)]; }
    /** The avatar says a line: shown in its bubble, its face picked (the words, then the decision model), said aloud when asked. */
    private void say(String line, boolean aloud) {
        LiveAvatarDrawable d = stage.avatar(); if (d == null) return;
        bubble(line);
        d.react(line, false);
        if (aloud) { if (voice == null) voice = new Voice(); voice.say(line); }
    }
    private final Runnable hideBubble = () -> bubble.animate().alpha(0).translationY(-ui.dp(6)).setDuration(260).start();
    private void bubble(String line) {
        main.removeCallbacks(hideBubble);
        bubble.setText(line); bubble.animate().cancel();
        if (bubble.getAlpha() < 0.5f && Ui.motion()) { bubble.setTranslationY(ui.dp(8)); bubble.setScaleX(0.96f); bubble.setScaleY(0.96f); }
        bubble.animate().alpha(1).translationY(0).scaleX(1).scaleY(1).setDuration(220).setInterpolator(Ui.EASE_OUT).start();
        main.postDelayed(hideBubble, Math.max(2600, Math.min(9000, 1200 + line.length() * 120L)));
    }
    private String[] lines() {
        String name = avatarName.isEmpty() ? "아바타" : avatarName;
        return new String[]{"안녕! 나는 " + name + "이야. 반가워!", "오늘 할 일 정리 다 끝냈어. 잘했지?", "음… 그건 잘 모르겠어. 조금 더 알아볼게.",
            "미안해, 그건 지금 할 수 없었어.", "와, 정말? 대박이다!", "고마워! 너무 좋아.", "졸려… 오늘은 이만 쉴까?", "뭐 도와줄까? 편하게 말해 줘."};
    }
    private void typeLine() {
        if (need() == null) return;
        Ui.Sheet sheet = ui.selectionSheet("말 시키기", "적은 말을 아바타가 음성조작 목소리로 말해요");
        EditText in = ui.input("아바타가 할 말", 2, 300); sheet.body.addView(in);
        sheet.primary.setText("말하기");
        sheet.primary.setOnClickListener(v -> { String t = in.getText().toString().strip(); if (t.isEmpty()) return; sheet.dismiss(); say(t, true); });
        sheet.show();
    }

    // ── talking with it (LiveAvatarTalk: 음성조작's AI as the avatar, 음성조작's voice) ─────────
    private LiveAvatarTalk talker() {
        if (talker != null) return talker;
        LiveAvatarDrawable d0 = stage.avatar();
        talker = new LiveAvatarTalk(this, store, d0 == null ? "아바타" : d0.name, new LiveAvatarTalk.Listener() {
            @Override public void stage(String s) {
                LiveAvatarDrawable d = stage.avatar(); if (d == null) return;
                long now = SystemClock.uptimeMillis();
                d.motion().state(s, now);
                if ("listening".equals(s)) bubble("듣고 있어. 말해 줘!");
            }
            @Override public void heard(String words) { bubble("“" + words + "”"); }
            @Override public void answer(dev.jun.gyeot.core.LiveAvatarChat.Answer a) {
                LiveAvatarDrawable d = stage.avatar();
                bubble(a.say());
                if (d != null) {
                    long now = SystemClock.uptimeMillis();
                    if (!a.face().isEmpty()) d.motion().expression(a.face(), now, 4000); else d.react(a.say(), false);
                    if (!a.move().isEmpty()) d.motion().play(a.move(), now);
                }
                if (voice == null) voice = new Voice();
                voice.say(a.say(), () -> { if (talking && !destroyed && resumed) talker().listen(); });
            }
            @Override public void failed(String why) {
                bubble(why);
                LiveAvatarDrawable d = stage.avatar(); if (d != null) { long now = SystemClock.uptimeMillis(); d.motion().expression("sad", now, 1800); }
                if (talking) { talking = false; talkLabel(); }
            }
        });
        return talker;
    }
    /** The mic: soft when idle, filled with a stop square while the talk runs, and a halo that pulses out from it. */
    private void talkLabel() {
        if (micButton == null) return;
        micButton.setBackground(ui.shape(talking ? Ui.ACCENT : Ui.ACCENT_SOFT, Ui.PILL));
        micButton.setImageResource(talking ? R.drawable.ic_stop : R.drawable.ic_mic);
        micButton.setImageTintList(ColorStateList.valueOf(talking ? Ui.ON_ACCENT : Ui.ACCENT));
        micButton.setContentDescription(talking ? "대화 멈추기" : "말로 대화하기"); micButton.setTooltipText(micButton.getContentDescription());
        if (subLine != null) subLine.setText(talking ? "말로 대화하는 중 · 마이크를 누르면 멈춰요" : "음성조작 AI로 대화해요");
        if (talking) startPulse(); else stopPulse();
    }
    private void startPulse() {
        if (pulse != null || micHalo == null || !Ui.motion()) return;
        pulse = ValueAnimator.ofFloat(0, 1); pulse.setDuration(1400); pulse.setRepeatCount(ValueAnimator.INFINITE); pulse.setInterpolator(new android.view.animation.DecelerateInterpolator());
        pulse.addUpdateListener(a -> { float f = (float) a.getAnimatedValue(); micHalo.setScaleX(1 + 0.6f * f); micHalo.setScaleY(1 + 0.6f * f); micHalo.setAlpha(0.32f * (1 - f)); });
        pulse.start();
    }
    private void stopPulse() { if (pulse != null) { pulse.cancel(); pulse = null; } if (micHalo != null) { micHalo.setAlpha(0); micHalo.setScaleX(1); micHalo.setScaleY(1); } }
    /** 말로 대화하기: it listens, answers aloud, and listens again until stopped. */
    private void toggleTalk() {
        if (talking) { stopTalk(); return; }
        if (stage.avatar() == null) { Toast.makeText(this, "먼저 아바타를 만들어 주세요", Toast.LENGTH_SHORT).show(); return; }
        if (store.voiceControlActive) { bubble("음성조작이 켜져 있으면 마이크를 음성조작이 써. 음성조작을 끄고 다시 눌러 줘. 글로는 지금도 말할 수 있어."); return; }
        if (checkSelfPermission(Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED) { requestPermissions(new String[]{Manifest.permission.RECORD_AUDIO}, MIC); return; }
        talking = true; talkLabel();
        if (voice != null) voice.stop();
        talker().listen();
    }
    private void stopTalk() {
        talking = false; talkLabel();
        if (talker != null) talker.stop();
        if (voice != null) voice.stop();
    }
    private void sendTyped() {
        if (chatIn == null) return;
        String t = chatIn.getText().toString().strip(); if (t.isEmpty()) return;
        if (stage.avatar() == null) { Toast.makeText(this, "먼저 아바타를 만들어 주세요", Toast.LENGTH_SHORT).show(); return; }
        chatIn.setText("");
        if (voice != null) voice.stop();
        talker().say(t);
    }
    private void modelLabel() { if (modelLine != null) ModelLine.show(modelLine, ProjectActivity.modelParts(store, () -> ScopedModels.voiceControl(store)), "음성조작과 같은 AI"); }
    /** The same model menu as every chat input, for 음성조작's AI (the avatar answers with it, so 음성조작 does too). */
    private void chooseModel() {
        ScopedModels selection; try { selection = ScopedModels.voiceControl(store); } catch (Exception e) { Toast.makeText(this, e.getMessage(), Toast.LENGTH_LONG).show(); return; }
        Runnable changed = this::modelLabel;
        Runnable all = () -> FileExplorerModelUi.show(this, store, () -> ScopedModels.voiceControl(store), "음성조작 AI", "음성조작에 적용", () -> !isDestroyed(), dialog -> dialog.show(), changed);
        String engine = selection.engine();
        if (engine == null || engine.isBlank() || !store.ready(engine)) { all.run(); return; }
        TeamRoster roster = new TeamRoster(store, selection);
        new ModelPopover(this, ui, store, selection, new ModelPopover.Catalog() {
            @Override public org.json.JSONArray models(String e) { return roster.catalog(e); }
            @Override public String label(String e, String m) { return roster.label(e, m); }
            @Override public dev.jun.gyeot.core.Reasoning.Profile profile(String e, String m) { return new TeamRoster(store).profile(e, m); }
            @Override public String effortLabel(String e, String effort) { return MyTubeChat.effortWord(e, effort); }
            @Override public String effortHint(String effort, String fallback) { return MainActivity.effortHint(effort, fallback); }
            @Override public String team() { return ""; }
        }, e -> {
            try { selection.chooseEngine(e); } catch (Exception failed) { Toast.makeText(this, failed.getMessage(), Toast.LENGTH_LONG).show(); return; }
            if (!store.ready(e)) Toast.makeText(this, dev.jun.gyeot.core.WorkBook.author(e) + "를 설정에서 먼저 연결해 주세요.", Toast.LENGTH_LONG).show();
            changed.run();
        }, all, null, changed).without(dev.jun.gyeot.core.WorkBook.ANTIGRAVITY).show(modelLine);
    }
    @Override public void onRequestPermissionsResult(int request, String[] permissions, int[] results) {
        super.onRequestPermissionsResult(request, permissions, results);
        if (request == MIC && results.length > 0 && results[0] == PackageManager.PERMISSION_GRANTED) toggleTalk();
        else if (request == MIC) Toast.makeText(this, "말을 걸려면 마이크 권한이 필요해요", Toast.LENGTH_SHORT).show();
    }

    /** 음성조작's lines in the bubble while the stage is open (the stage's own drawable follows its stages and voice). */
    private final LiveAvatarBus.Listener bus = new LiveAvatarBus.Listener() {
        @Override public void line(String line, boolean blocked) { if (!destroyed) bubble(line); }
    };
    private final Runnable refresh = () -> {
        if (destroyed) return;
        LiveAvatarMaker.Job j = LiveAvatarMaker.job;
        String phase = j == null ? "" : j.id + j.phase;
        if (j != null && "done".equals(j.phase) && !phase.equals(lastPhase) && !lastPhase.isEmpty()) {
            loadStage();
            if (makeSheet != null) makeSheet.dismiss();
            main.postDelayed(() -> { if (!destroyed) bubble("짠! ‘" + j.name() + "’ 다 만들었어."); }, 700);
        } else if (j != null && "done".equals(j.phase) && !phase.equals(lastPhase)) loadStage();
        lastPhase = phase;
        refreshJob();
    };
    private final LiveAvatarMaker.Watcher watcher = j -> { if (!destroyed) { main.removeCallbacks(refresh); main.postDelayed(refresh, 200); } };

    @Override protected void onResume() {
        super.onResume(); resumed = true;
        LiveAvatarBus.answersAloud = LiveAvatarStore.aloud(this);
        LiveAvatarBus.listen(bus); LiveAvatarMaker.watch(watcher);
        refresh.run();
    }
    @Override protected void onPause() {
        resumed = false; LiveAvatarBus.answersAloud = false;
        LiveAvatarBus.unlisten(bus); LiveAvatarMaker.unwatch(watcher);
        if (talking || talker != null) stopTalk();
        if (voice != null) voice.stop();
        super.onPause();
    }
    @Override protected void onDestroy() {
        destroyed = true; main.removeCallbacksAndMessages(null); stopPulse();
        if (referencePreview != null) { referencePreview.recycle(); referencePreview = null; }
        if (voice != null) voice.close();
        if (talker != null) talker.close();
        if (stage != null) stage.release();
        io.shutdownNow();
        for (Bitmap b : thumbs.values()) if (!b.isRecycled()) b.recycle();
        thumbs.clear();
        super.onDestroy();
    }


    // ── my avatars: a sheet of rounded tiles ──────────────────────────────────────────
    /** A box as tall as it is wide times ratio (a tile's picture). */
    private final class Box extends FrameLayout {
        private final float ratio;
        Box(float ratio) { super(LiveAvatarActivity.this); this.ratio = ratio; }
        @Override protected void onMeasure(int w, int h) { int width = MeasureSpec.getSize(w); super.onMeasure(MeasureSpec.makeMeasureSpec(width, MeasureSpec.EXACTLY), MeasureSpec.makeMeasureSpec(Math.round(width * ratio), MeasureSpec.EXACTLY)); }
    }
    /** Tiles three to a row; the last row is filled out with empty space so every tile keeps its width. */
    private void grid(LinearLayout into, List<View> tiles, int perRow, int gap) {
        LinearLayout row = null;
        for (int i = 0; i < tiles.size(); i++) {
            if (i % perRow == 0) { row = ui.row(); row.setGravity(Gravity.TOP); LinearLayout.LayoutParams rp = new LinearLayout.LayoutParams(-1, -2); rp.bottomMargin = ui.dp(gap + 4); into.addView(row, rp); }
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0, -2, 1); if (i % perRow != perRow - 1) lp.rightMargin = ui.dp(gap);
            row.addView(tiles.get(i), lp);
        }
        for (int i = tiles.size(); row != null && i % perRow != 0; i++) { LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0, 1, 1); if (i % perRow != perRow - 1) lp.rightMargin = ui.dp(gap); row.addView(new View(this), lp); }
    }
    private void openAvatars() {
        closeTray();
        if (avatarsSheet != null && avatarsSheet.isShowing()) return;
        Ui.Sheet sheet = ui.selectionSheet("내 아바타", "누르면 무대에 세우고, 꾹 누르면 이름·부위·지우기를 골라요");
        avatarsSheet = sheet; avatarsBody = sheet.body;
        sheet.primary.setVisibility(View.GONE); sheet.footer.setPadding(0, 0, 0, ui.dp(6));
        sheet.setOnDismissListener(d -> { if (avatarsSheet == sheet) { avatarsSheet = null; avatarsBody = null; } });
        refreshAvatars();
        sheet.show();
    }
    private void refreshAvatars() {
        LinearLayout into = avatarsBody; if (into == null) return;
        io.execute(() -> {
            List<LiveAvatarStore.Entry> all = LiveAvatarStore.list(this);
            String current = LiveAvatarStore.current(this);
            Map<String, Bitmap> faces = new HashMap<>();
            for (LiveAvatarStore.Entry e : all) {
                if (!e.done()) continue;
                File f = new File(e.dir(), "thumb.png"); if (!f.isFile()) continue;
                String key = f.getPath() + "@" + f.lastModified();
                Bitmap have; synchronized (thumbs) { have = thumbs.get(key); }
                if (have == null) { BitmapFactory.Options o = new BitmapFactory.Options(); o.inSampleSize = 2; have = BitmapFactory.decodeFile(f.getPath(), o); if (have != null) synchronized (thumbs) { thumbs.put(key, have); } }
                if (have != null) faces.put(e.id(), have);
            }
            main.post(() -> {
                if (destroyed || avatarsBody != into) return;
                into.removeAllViews();
                java.util.List<View> tiles = new java.util.ArrayList<>();
                tiles.add(newTile());
                LiveAvatarMaker.Job j = LiveAvatarMaker.job;
                if (j != null && !("done".equals(j.phase) && !j.busy())) tiles.add(makingTile(j));
                for (LiveAvatarStore.Entry e : all) if (e.done()) tiles.add(avatarTile(e, e.id().equals(current), faces.get(e.id())));
                grid(into, tiles, 3, 10);
                if (tiles.size() == 1) into.addView(ui.footer("다 만든 아바타가 여기에 모여요."));
                ui.arrive(into);
            });
        });
    }
    private View tileFrame(Box box, String name, String sub) {
        LinearLayout tile = ui.column();
        tile.addView(box, new LinearLayout.LayoutParams(-1, -2));
        TextView n = ui.text(name, 13, 650, Ui.TEXT); n.setSingleLine(true); n.setEllipsize(TextUtils.TruncateAt.END); n.setPadding(ui.dp(2), ui.dp(7), ui.dp(2), 0); tile.addView(n);
        if (sub != null) { TextView s = ui.text(sub, 11, 500, Ui.MUTED); s.setSingleLine(true); s.setPadding(ui.dp(2), ui.dp(1), ui.dp(2), 0); tile.addView(s); }
        return tile;
    }
    private View newTile() {
        Box box = new Box(1f); box.setBackground(ui.shape(Ui.ACCENT_SOFT, 18));
        ImageView plus = new ImageView(this); plus.setImageResource(R.drawable.ic_add); plus.setImageTintList(ColorStateList.valueOf(Ui.ACCENT)); plus.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
        box.addView(plus, new FrameLayout.LayoutParams(ui.dp(28), ui.dp(28), Gravity.CENTER));
        View tile = tileFrame(box, "새 아바타", "그려서 만들기");
        tile.setContentDescription("새 아바타 만들기"); tile.setFocusable(true);
        tile.setOnClickListener(v -> { if (avatarsSheet != null) avatarsSheet.dismiss(); openMake(); }); Ui.pressable(tile, false);
        return tile;
    }
    private View makingTile(LiveAvatarMaker.Job j) {
        Box box = new Box(1f); box.setBackground(ui.shape(Ui.FILL, 18));
        Ring ring = new Ring(3); box.addView(ring, new FrameLayout.LayoutParams(ui.dp(34), ui.dp(34), Gravity.CENTER));
        ring.share("layering".equals(j.phase) || "paused".equals(j.phase) ? j.done() / (float) Math.max(1, j.steps.size()) : j.drawing.get() > 0 ? -1 : 0);
        View tile = tileFrame(box, j.name(), "만드는 중");
        tile.setContentDescription(j.name() + ", 만드는 중, 열기"); tile.setFocusable(true);
        tile.setOnClickListener(v -> { if (avatarsSheet != null) avatarsSheet.dismiss(); openMake(); }); Ui.pressable(tile, false);
        return tile;
    }
    private View avatarTile(LiveAvatarStore.Entry e, boolean on, Bitmap face) {
        Box box = new Box(1f); box.setBackground(ui.shape(Ui.FILL, 18)); box.setClipToOutline(true);
        if (face != null) { ImageView v = new ImageView(this); v.setScaleType(ImageView.ScaleType.CENTER_CROP); v.setImageBitmap(face); v.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO); box.addView(v, new FrameLayout.LayoutParams(-1, -1)); }
        else { ImageView v = new ImageView(this); v.setImageResource(R.drawable.ic_person); v.setImageTintList(ColorStateList.valueOf(Ui.MUTED)); box.addView(v, new FrameLayout.LayoutParams(ui.dp(28), ui.dp(28), Gravity.CENTER)); }
        if (on) {
            GradientDrawable ring = new GradientDrawable(); ring.setCornerRadius(ui.dp(18)); ring.setStroke(ui.dp(2.5f), Ui.ACCENT); ring.setColor(0);
            box.setForeground(ring);
            TextView badge = ui.text("사용 중", 10.5f, 700, Ui.ON_ACCENT); badge.setBackground(ui.shape(Ui.ACCENT, Ui.PILL)); badge.setPadding(ui.dp(7), ui.dp(2), ui.dp(7), ui.dp(3));
            FrameLayout.LayoutParams bp = new FrameLayout.LayoutParams(-2, -2, Gravity.TOP | Gravity.START); bp.topMargin = bp.leftMargin = ui.dp(7); box.addView(badge, bp);
        }
        String when = android.text.format.DateFormat.format("M월 d일", e.made()).toString();
        View tile = tileFrame(box, e.name(), when);
        tile.setContentDescription(e.name() + (on ? ", 사용 중" : ", 누르면 이 아바타를 써요") + ", " + when); tile.setFocusable(true);
        tile.setOnClickListener(v -> {
            if (!on) { LiveAvatarStore.current(this, e.id()); loadStage(); Ui.done(v); }
            if (avatarsSheet != null) avatarsSheet.dismiss();
        });
        tile.setOnLongClickListener(v -> { Ui.tick(v); entryMenu(e, on); return true; });
        Ui.pressable(tile, false);
        return tile;
    }
    private void entryMenu(LiveAvatarStore.Entry e, boolean on) {
        Ui.Menu m = ui.menu(e.name());
        if (!on) m.item("이 아바타 쓰기", () -> { LiveAvatarStore.current(this, e.id()); refreshAvatars(); loadStage(); });
        m.item("이름 바꾸기", () -> rename(e.id()));
        m.item("부위 다시 맞추기 (처음 고른 그림으로)", () -> again(e.id()));
        m.danger("지우기", () -> delete(e.id()));
        m.show(null);
    }
    private void rename(String id) {
        Ui.Sheet sheet = ui.selectionSheet("이름 바꾸기", null);
        EditText in = ui.input("새 이름", 1, 40); sheet.body.addView(in);
        sheet.primary.setText("바꾸기");
        sheet.primary.setOnClickListener(v -> {
            String t = in.getText().toString().strip(); if (t.isEmpty()) return; sheet.dismiss();
            io.execute(() -> { try { LiveAvatarStore.rename(this, id, t); } catch (Exception unsaved) { main.post(() -> Toast.makeText(this, "이름을 바꾸지 못했어요", Toast.LENGTH_SHORT).show()); return; } main.post(() -> { if (!destroyed) { refreshAvatars(); loadStage(); } }); });
        });
        sheet.show();
    }
    private void delete(String id) {
        ui.confirm("이 아바타와 만들 때 그린 그림을 모두 지울까요?", "지우기", () -> io.execute(() -> {
            LiveAvatarMaker.Job j = LiveAvatarMaker.job;
            if (j != null && j.id.equals(id)) { LiveAvatarMaker.stop(j); LiveAvatarMaker.job = null; }
            LiveAvatarStore.delete(this, id);
            main.post(() -> { if (!destroyed) { refreshAvatars(); refreshJob(); loadStage(); } });
        })).show();
    }
    /** Runs the separation again for a finished avatar (its saved tries kept; the steps redone from its picked picture). */
    private void again(String id) {
        LiveAvatarMaker.Job running = LiveAvatarMaker.job;
        if (running != null && running.busy()) { Toast.makeText(this, "만드는 중인 아바타가 끝난 뒤에 할 수 있어요", Toast.LENGTH_SHORT).show(); return; }
        io.execute(() -> {
            LiveAvatarMaker.Job j = LiveAvatarMaker.open(this, store, id);
            if (j == null) { main.post(() -> Toast.makeText(this, "이 아바타는 만들 때 기록이 없어요", Toast.LENGTH_SHORT).show()); return; }
            File base = new File(j.work, "base.png");
            try { LiveAvatarMaker.choose(j, base.isFile() ? copyOf(base, j.work) : null, j.tries()); }
            catch (Exception e) { main.post(() -> Toast.makeText(this, LiveAvatarMaker.message(e), Toast.LENGTH_LONG).show()); }
        });
    }
    private static File copyOf(File base, File dir) throws Exception {
        File c = new File(dir, "cand-again-" + System.currentTimeMillis() + ".png");
        java.nio.file.Files.copy(base.toPath(), c.toPath(), java.nio.file.StandardCopyOption.REPLACE_EXISTING);
        return c;
    }
    private void reopenUnfinished() {
        for (LiveAvatarStore.Entry e : LiveAvatarStore.list(this)) {
            if (e.done()) continue;
            if (LiveAvatarMaker.job != null) break;
            LiveAvatarMaker.open(this, store, e.id());
            break;
        }
        main.post(() -> { if (!destroyed) refreshJob(); });
    }


    // ── making one: a sheet with the form, or the job (a ring, the candidates as a grid, the steps as small chips) ──
    private String makeMode = "";
    private Bitmap referencePreview;
    private void openMake() {
        closeTray();
        if (makeSheet != null && makeSheet.isShowing()) return;
        Ui.Sheet sheet = ui.selectionSheet("새 아바타", "아바타 만들기");
        sheet.tallest = 0.92f;
        makeSheet = sheet; makeBody = sheet.body; makeMode = "";
        sheet.setOnDismissListener(d -> { if (makeSheet == sheet) { makeSheet = null; makeBody = null; makeMode = ""; nameIn = null; descIn = null; referenceNote = null; referenceThumb = null; } });
        renderMake();
        sheet.show();
    }
    private static boolean active(LiveAvatarMaker.Job j) { return j != null && !("done".equals(j.phase) && !j.busy()); }
    /** Fills the making sheet: the form while nothing is being made (built once, so what was typed stays), else the job. */
    private void renderMake() {
        Ui.Sheet sheet = makeSheet; LinearLayout body = makeBody; if (sheet == null || body == null) return;
        LiveAvatarMaker.Job j = LiveAvatarMaker.job;
        if (!active(j)) {
            if ("form".equals(makeMode)) return;
            makeMode = "form"; body.removeAllViews(); form(sheet, body); ui.arrive(body); return;
        }
        boolean first = !makeMode.equals("job:" + j.id);
        makeMode = "job:" + j.id;
        int scrolled = sheet.scroll.getScrollY();
        body.removeAllViews(); job(sheet, body, j);
        if (first) ui.arrive(body); else sheet.scroll.post(() -> sheet.scroll.scrollTo(0, scrolled));
    }
    private TextView caption(String words) { TextView t = ui.text(words, 12.5f, 600, Ui.MUTED); t.setPadding(ui.dp(4), ui.dp(14), ui.dp(4), ui.dp(6)); return t; }
    private void form(Ui.Sheet sheet, LinearLayout body) {
        sheet.heading.setText("새 아바타");
        if (sheet.subheading != null) sheet.subheading.setText("GPT 이미지로 그리고, 나노바나나가 부위를 나눠요");
        // the reference picture: a small rounded square, its state, and one pill
        LinearLayout ref = ui.row(); ref.setBackground(ui.glass(Ui.R_GROUP, false)); ref.setPadding(ui.dp(10), ui.dp(10), ui.dp(12), ui.dp(10));
        referenceThumb = new ImageView(this); referenceThumb.setScaleType(ImageView.ScaleType.CENTER_CROP); referenceThumb.setBackground(ui.shape(Ui.FILL, 14)); referenceThumb.setClipToOutline(true);
        referenceThumb.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
        ref.addView(referenceThumb, new LinearLayout.LayoutParams(ui.dp(52), ui.dp(52)));
        LinearLayout words = ui.column(); words.setPadding(ui.dp(12), 0, ui.dp(8), 0);
        words.addView(ui.text("참고 사진", 14.5f, 650, Ui.TEXT));
        referenceNote = ui.text("", 12, 480, Ui.MUTED); words.addView(referenceNote);
        ref.addView(words, new LinearLayout.LayoutParams(0, -2, 1));
        TextView choose = ui.pill(reference == null ? "고르기" : "빼기", 0, false, this::pickReference); choose.setTag("refPill");
        ref.addView(choose, new LinearLayout.LayoutParams(-2, -2));
        showReference();
        body.addView(ref);

        body.addView(caption("이름"));
        nameIn = ui.input("예: 루미", 1, 40); nameIn.setContentDescription("아바타 이름"); body.addView(nameIn);
        body.addView(caption("어떤 캐릭터인가요"));
        descIn = ui.input("은발 단발, 큰 보라색 눈, 후드티를 입은 밝은 여자아이", 3, 600); descIn.setContentDescription("캐릭터 설명"); body.addView(descIn);
        body.addView(caption("그림체"));
        String[] styleNames = new String[LiveAvatarPlan.STYLES.length]; int styleAt = 0;
        for (int i = 0; i < styleNames.length; i++) { styleNames[i] = LiveAvatarPlan.STYLES[i][1]; if (LiveAvatarPlan.STYLES[i][0].equals(style)) styleAt = i; }
        body.addView(ui.smallPills(styleNames, styleAt, i -> style = LiveAvatarPlan.STYLES[i][0]));
        LinearLayout countRow = ui.row(); countRow.setPadding(ui.dp(4), ui.dp(14), 0, 0);
        TextView countWords = ui.text("한 번에 그릴 후보", 12.5f, 600, Ui.MUTED); countRow.addView(countWords, new LinearLayout.LayoutParams(0, -2, 1));
        String[] counts = {"2장", "4장", "6장", "8장"}; int[] countValues = {2, 4, 6, 8}; int countAt = 1;
        for (int i = 0; i < countValues.length; i++) if (countValues[i] == count) countAt = i;
        countRow.addView(ui.switcher(counts, countAt, i -> count = countValues[i]));
        body.addView(countRow);
        body.addView(ui.footer("후보가 모자라면 계속 더 그릴 수 있어요. 사진과 그림은 이 휴대폰에만 저장해요."));
        sheet.primary.setVisibility(View.VISIBLE); sheet.primary.setText("캐릭터 그리기"); sheet.primary.setOnClickListener(v -> create());
    }
    private void showReference() {
        if (referenceNote == null || referenceThumb == null) return;
        referenceNote.setText(reference == null ? "선택 · 이 사진의 모습으로 그려요" : "넣었어요 · 이 모습으로 그려요");
        if (reference != null && referencePreview != null) { referenceThumb.setImageBitmap(referencePreview); referenceThumb.setImageTintList(null); referenceThumb.setPadding(0, 0, 0, 0); }
        else { referenceThumb.setImageResource(R.drawable.ic_gallery); referenceThumb.setImageTintList(ColorStateList.valueOf(Ui.MUTED)); referenceThumb.setScaleType(ImageView.ScaleType.CENTER_INSIDE); referenceThumb.setPadding(ui.dp(14), ui.dp(14), ui.dp(14), ui.dp(14)); }
        if (reference != null) referenceThumb.setScaleType(ImageView.ScaleType.CENTER_CROP);
        View parent = (View) referenceThumb.getParent();
        if (parent instanceof LinearLayout row) { View pill = row.findViewWithTag("refPill"); if (pill instanceof TextView t) t.setText(reference == null ? "고르기" : "빼기"); }
    }
    private void job(Ui.Sheet sheet, LinearLayout body, LiveAvatarMaker.Job j) {
        boolean based = new File(j.work, "base.png").isFile();
        boolean layering = "layering".equals(j.phase), paused = "paused".equals(j.phase), quota = "quota".equals(j.phase), failed = "failed".equals(j.phase) || quota;
        int total = Math.max(1, j.steps.size()), done = j.done();
        java.util.List<String> redo = j.failed();
        String headline = layering ? "부위를 나누는 중 · " + done + "/" + total : quota ? "그림 쿼터가 다 찼어요 · " + done + "/" + total
            : failed && !redo.isEmpty() ? "다시 그려야 할 부위 " + redo.size() + "개" : failed ? "멈췄어요" : paused ? "잠시 멈춤 · " + done + "/" + total
            : j.drawing.get() > 0 ? "후보 " + j.drawing.get() + "장 그리는 중" : "마음에 드는 그림을 골라 주세요";
        sheet.heading.setText(j.name());
        if (sheet.subheading != null) sheet.subheading.setText("아바타 만들기");

        // where it is: a ring and one line
        LinearLayout head = ui.row(); head.setBackground(ui.glass(Ui.R_GROUP, true)); head.setPadding(ui.dp(14), ui.dp(14), ui.dp(16), ui.dp(14));
        Ring ring = new Ring(4); head.addView(ring, new LinearLayout.LayoutParams(ui.dp(46), ui.dp(46)));
        ring.share(layering || paused || failed ? done / (float) total : j.drawing.get() > 0 ? -1 : 0);
        LinearLayout words = ui.column(); words.setPadding(ui.dp(14), 0, 0, 0);
        TextView title = ui.text(headline, 15.5f, 680, Ui.TEXT); words.addView(title);
        String sub = !j.error.isEmpty() ? j.error : !j.note.isEmpty() ? j.note
            : layering ? "부위마다 잘 나올 때까지 다시 그려요. 화면을 닫아도 계속해요." : j.candidates.isEmpty() ? "잠시만 기다려 주세요." : "누르면 그 그림으로 부위를 나눠요.";
        TextView subLine = ui.text(sub, 12.5f, 480, j.error.isEmpty() ? Ui.MUTED : Ui.ERROR); subLine.setPadding(0, ui.dp(2), 0, 0); words.addView(subLine);
        if (based && (layering || paused || failed)) {
            // which image model drew the parts, as Antigravity named it: 준 checks it is Nano Banana 3
            String model = j.model();
            TextView modelLine = ui.text("그린 모델 · " + (model.isEmpty() ? (done == 0 ? "그리면 보여요" : "이름을 확인하지 못했어요") : model), 11.5f, 560, Ui.MUTED);
            modelLine.setPadding(0, ui.dp(3), 0, 0); words.addView(modelLine);
        }
        head.addView(words, new LinearLayout.LayoutParams(0, -2, 1));
        body.addView(head);

        if (!layering) {
            if (!j.candidates.isEmpty()) {
                body.addView(caption("후보 " + j.candidates.size() + "장"));
                java.util.List<View> tiles = new java.util.ArrayList<>(); int i = 0;
                for (File f : j.candidates) {
                    Box box = new Box(4f / 3f); box.setBackground(ui.shape(Ui.FILL, 16)); box.setClipToOutline(true);
                    ImageView v = new ImageView(this); v.setScaleType(ImageView.ScaleType.CENTER_CROP); box.addView(v, new FrameLayout.LayoutParams(-1, -1)); thumb(f, v);
                    box.setContentDescription("후보 " + (++i) + " 고르기"); box.setFocusable(true); box.setOnClickListener(x -> chooseCandidate(j, f)); Ui.pressable(box, false);
                    tiles.add(box);
                }
                grid(body, tiles, 3, 8);
            }
            LinearLayout triesRow = ui.row(); triesRow.setPadding(ui.dp(4), ui.dp(8), 0, ui.dp(2));
            triesRow.addView(ui.text("부위마다 최대", 12.5f, 600, Ui.MUTED), new LinearLayout.LayoutParams(-2, -2));
            String[] t = {"1번", "2번", "3번", "4번", "6번", "8번"}; int[] tv = {1, 2, 3, 4, 6, 8};
            int at = 1; for (int k = 0; k < tv.length; k++) if (tv[k] == tries) at = k;
            View triesPills = ui.smallPills(t, at, k -> tries = tv[k]); triesPills.setPadding(ui.dp(10), 0, 0, 0);
            triesRow.addView(triesPills, new LinearLayout.LayoutParams(0, -2, 1));
            body.addView(triesRow);
            View more = ui.pill("후보 2장 더", R.drawable.ic_add, false, () -> { LiveAvatarMaker.more(j, 2); refreshJob(); });
            View second = j.drawing.get() > 0 ? ui.pill("그리기 멈추기", R.drawable.ic_stop, false, () -> LiveAvatarMaker.stop(j))
                : based && quota ? ui.pill("이어서 그리기", R.drawable.ic_play, true, () -> resume(j))
                : based && failed && !redo.isEmpty() ? ui.pill("실패한 부위 다시 그리기", R.drawable.ic_play, true, () -> resume(j))
                : based && !"done".equals(j.phase) ? ui.pill("이어서 나누기", R.drawable.ic_play, true, () -> resume(j)) : null;
            body.addView(ui.pills(more, second));
        }
        if (based && (layering || paused || failed)) {
            body.addView(caption("부위"));
            Ui.Flow chips = new Ui.Flow(this, ui.dp(6), ui.dp(6));
            for (LiveAvatarMaker.StepState s : j.steps.values()) chips.addView(stepChip(s), new ViewGroup.LayoutParams(-2, -2));
            body.addView(chips);
            // each part that could not be drawn, and why, in words (not only a red dot)
            for (LiveAvatarMaker.StepState s : j.steps.values()) if ("failed".equals(s.state)) {
                TextView line = ui.text(s.step.label() + " · " + (s.why.isEmpty() ? "잘 그려지지 않았어요" : s.why), 12.5f, 560, Ui.ERROR);
                line.setPadding(ui.dp(4), ui.dp(8), ui.dp(4), 0); body.addView(line);
            }
            TextView legend = ui.footer("초록은 잘 나온 부위, 노랑은 쓸 만한 부위, 빨강은 나노바나나3로 다시 그려야 하는 부위예요. 그린 그림은 들퍼레 폴더의 아바타 확인에도 저장돼요.");
            legend.setPadding(ui.dp(4), ui.dp(10), ui.dp(4), 0); body.addView(legend);
            if (layering) body.addView(ui.pills(ui.pill("멈추기", R.drawable.ic_stop, false, () -> LiveAvatarMaker.stop(j))));
        }
        sheet.primary.setVisibility(View.GONE);
    }
    /** One step as a small capsule: a dot in its state's color, its name, and a spinner dot while it is drawn. */
    private View stepChip(LiveAvatarMaker.StepState s) {
        int color = switch (s.state) { case "ok" -> Ui.SUCCESS; case "weak" -> Ui.WARNING; case "run" -> Ui.ACCENT; case "failed" -> Ui.ERROR; default -> Ui.SEPARATOR; };
        String word = switch (s.state) {
            case "run" -> s.tries > 1 ? s.tries + "번째 그리는 중" : "그리는 중";
            case "ok" -> "잘 나왔어요";
            case "weak" -> "쓸 만해요";
            case "failed" -> "다시 그려야 해요" + (s.why.isEmpty() ? "" : " · " + s.why);
            default -> "기다리는 중";
        };
        if (!s.note.isEmpty() && !"failed".equals(s.state)) word += " · " + s.note;
        boolean waiting = "wait".equals(s.state);
        TextView chip = ui.text(s.step.label() + ("run".equals(s.state) && s.tries > 1 ? " " + s.tries : ""), 12.5f, 600, waiting ? Ui.MUTED : Ui.TEXT);
        chip.setSingleLine(true); chip.setGravity(Gravity.CENTER_VERTICAL);
        chip.setBackground(ui.shape("run".equals(s.state) ? Ui.ACCENT_SOFT : Ui.FILL, Ui.PILL)); chip.setPadding(ui.dp(10), 0, ui.dp(12), 0);
        chip.setMinHeight(ui.dp(30)); chip.setMinimumHeight(ui.dp(30));
        GradientDrawable dot = new GradientDrawable(); dot.setShape(GradientDrawable.OVAL); dot.setColor(waiting ? Ui.MUTED & 0x66ffffff : color); dot.setBounds(0, 0, ui.dp(8), ui.dp(8));
        chip.setCompoundDrawablesRelative(dot, null, null, null); chip.setCompoundDrawablePadding(ui.dp(6));
        String said = s.step.label() + ": " + word;
        chip.setContentDescription(said); chip.setFocusable(true); chip.setOnClickListener(v -> Toast.makeText(this, said, "failed".equals(s.state) ? Toast.LENGTH_LONG : Toast.LENGTH_SHORT).show());
        return chip;
    }

    private void create() {
        if (descIn == null || nameIn == null) return;
        String description = descIn.getText().toString().strip();
        if (description.isEmpty() && reference == null) { Toast.makeText(this, "어떤 캐릭터인지 적어 주세요", Toast.LENGTH_SHORT).show(); descIn.requestFocus(); return; }
        String name = nameIn.getText().toString().strip();
        byte[] ref = reference; String st = style; int n = count;
        io.execute(() -> {
            try {
                LiveAvatarMaker.start(this, store, name, description, st, ref, n);
                main.post(() -> {
                    if (destroyed) return;
                    reference = null; if (referencePreview != null) { referencePreview.recycle(); referencePreview = null; }
                    refreshJob(); Toast.makeText(this, "후보를 그리기 시작했어요", Toast.LENGTH_SHORT).show();
                });
            }
            catch (Exception e) { main.post(() -> Toast.makeText(this, LiveAvatarMaker.message(e), Toast.LENGTH_LONG).show()); }
        });
    }
    private void pickReference() {
        if (reference != null) { reference = null; if (referencePreview != null) { referencePreview.recycle(); referencePreview = null; } showReference(); return; }
        try { startActivityForResult(new Intent(android.provider.MediaStore.ACTION_PICK_IMAGES).setType("image/*"), PICK); }
        catch (RuntimeException none) {
            try { startActivityForResult(new Intent(Intent.ACTION_GET_CONTENT).setType("image/*").addCategory(Intent.CATEGORY_OPENABLE), PICK); }
            catch (RuntimeException neither) { Toast.makeText(this, "사진을 고를 앱이 없어요", Toast.LENGTH_SHORT).show(); }
        }
    }
    @Override protected void onActivityResult(int request, int result, Intent data) {
        super.onActivityResult(request, result, data);
        if (request != PICK || result != RESULT_OK || data == null || data.getData() == null) return;
        android.net.Uri uri = data.getData();
        io.execute(() -> {
            try {
                Bitmap b = android.graphics.ImageDecoder.decodeBitmap(android.graphics.ImageDecoder.createSource(getContentResolver(), uri), (decoder, info, source) -> {
                    int w = info.getSize().getWidth(), h = info.getSize().getHeight(); float k = Math.min(1f, 1024f / Math.max(w, h));
                    decoder.setTargetSize(Math.max(1, Math.round(w * k)), Math.max(1, Math.round(h * k))); decoder.setAllocator(android.graphics.ImageDecoder.ALLOCATOR_SOFTWARE);
                });
                byte[] png = LiveAvatarMaker.png(b);
                float k = 200f / Math.max(b.getWidth(), b.getHeight());
                Bitmap preview = Bitmap.createScaledBitmap(b, Math.max(1, Math.round(b.getWidth() * k)), Math.max(1, Math.round(b.getHeight() * k)), true);
                b.recycle();
                main.post(() -> {
                    if (destroyed) { preview.recycle(); return; }
                    reference = png; if (referencePreview != null) referencePreview.recycle(); referencePreview = preview; showReference();
                });
            } catch (Exception e) { main.post(() -> Toast.makeText(this, "사진을 읽지 못했어요", Toast.LENGTH_SHORT).show()); }
        });
    }

    /** The job as it stands: the small pill under the bar, and the making sheet when it is open. */
    private void refreshJob() {
        if (jobPill == null) return;
        LiveAvatarMaker.Job j = LiveAvatarMaker.job;
        boolean show = active(j);
        if (show) {
            boolean layering = "layering".equals(j.phase), paused = "paused".equals(j.phase), quota = "quota".equals(j.phase), failed = "failed".equals(j.phase) || quota;
            int total = Math.max(1, j.steps.size()), done = j.done();
            int redo = j.failed().size();
            String where = layering ? "부위 나누는 중 " + done + "/" + total : quota ? "그림 쿼터 참 " + done + "/" + total : failed && redo > 0 ? "다시 그릴 부위 " + redo + "개" : failed ? "멈췄어요" : paused ? "잠시 멈춤 " + done + "/" + total
                : j.drawing.get() > 0 ? "후보 그리는 중" : "후보를 골라 주세요";
            jobPillText.setText(j.name() + " · " + where);
            jobPill.setContentDescription(j.name() + ", " + where + ", 열기");
            jobRing.share(layering || paused || failed ? done / (float) total : j.drawing.get() > 0 ? -1 : 0);
        } else jobRing.share(0);
        if (show != (jobPill.getVisibility() == View.VISIBLE)) {
            jobPill.setVisibility(show ? View.VISIBLE : View.GONE);
            if (show) ui.arrive(jobPill);
            placeBubble();
        }
        renderMake();
        if (avatarsBody != null && !show) refreshAvatars();
    }
    private int insetTop;
    private android.graphics.Insets stageBars = android.graphics.Insets.NONE;
    /** The stage's room: under the top bar and the job pill, above the dock however tall it is now (not the keyboard). */
    private void placeStage() {
        if (stage == null || dock == null) return;
        int dockH = dock.getHeight() > 0 ? dock.getHeight() : ui.dp(160);
        int bottom = stageBars.bottom + ui.dp(10) + dockH + ui.dp(6);
        stage.setPadding(stageBars.left + ui.dp(4), stageBars.top + ui.dp(78), stageBars.right + ui.dp(4), bottom);
    }
    private void placeBubble() {
        if (bubble == null) return;
        FrameLayout.LayoutParams bp = (FrameLayout.LayoutParams) bubble.getLayoutParams();
        bp.topMargin = insetTop + ui.dp(jobPill != null && jobPill.getVisibility() == View.VISIBLE ? 116 : 74); bubble.setLayoutParams(bp);
    }
    private void chooseCandidate(LiveAvatarMaker.Job j, File f) {
        if (j.busy() && j.drawing.get() == 0) return;
        ui.confirm("이 그림으로 부위를 나눌까요? 나노바나나3가 부위마다 따로, 최대 " + tries + "번씩 그려서 제일 잘 나온 걸 써요. 몇 분 걸릴 수 있어요.", "부위 나누기", () -> io.execute(() -> {
            try { LiveAvatarMaker.choose(j, f, tries); }
            catch (Exception e) { main.post(() -> Toast.makeText(this, LiveAvatarMaker.message(e), Toast.LENGTH_LONG).show()); }
        })).show();
    }
    private void resume(LiveAvatarMaker.Job j) {
        io.execute(() -> {
            try { LiveAvatarMaker.choose(j, null, tries); }
            catch (Exception e) { main.post(() -> Toast.makeText(this, LiveAvatarMaker.message(e), Toast.LENGTH_LONG).show()); }
        });
    }
    private void thumb(File f, ImageView into) {
        Bitmap have = thumbs.get(f.getPath());
        if (have != null) { into.setImageBitmap(have); return; }
        io.execute(() -> {
            BitmapFactory.Options o = new BitmapFactory.Options(); o.inSampleSize = 4;
            Bitmap b = BitmapFactory.decodeFile(f.getPath(), o);
            main.post(() -> { if (destroyed || b == null) return; thumbs.put(f.getPath(), b); into.setImageBitmap(b); });
        });
    }

    // ── the stage's own voice (음성조작's, when the mode is off) ───────────────────────
    /**
     * Says a line in 음성조작's voice: through the mode when it runs (its own hooks move the mouth), else 음성조작's Gemini Live
     * reader (VoiceControlVoice) here, and the phone's voice when Live cannot.
     */
    private final class Voice {
        private VoiceControlVoice live;
        private TextToSpeech phone; private boolean phoneReady; private String pending;
        private int ids;
        private Runnable done;
        void say(String line) { say(line, null); }
        /** after: once the line has been said (or could not be). */
        void say(String line, Runnable after) {
            done = after;
            if (VoiceControlService.avatarLine(line)) { done = null; return; }
            if (live == null) live = new VoiceControlVoice(LiveAvatarActivity.this, store, new VoiceControlVoice.Listener() {
                @Override public void started(String words, boolean brief) { mouth(words, 0); }
                @Override public void ended(String words) { quiet(); }
                @Override public void fellBack(String words, boolean brief, boolean question, String why) { phone(words); }
            });
            live.stop();
            if (phone != null) phone.stop();
            if (live.say(line, false, false)) return;
            phone(line);
        }
        private void phone(String line) {
            if (phone != null && phoneReady) { speak(line); return; }
            pending = line;
            if (phone != null) return;
            phone = new TextToSpeech(getApplicationContext(), status -> main.post(() -> {
                phoneReady = status == TextToSpeech.SUCCESS && phone != null;
                if (!phoneReady) { Toast.makeText(LiveAvatarActivity.this, "목소리를 낼 수 없어요", Toast.LENGTH_SHORT).show(); quiet(); return; }
                phone.setLanguage(java.util.Locale.KOREAN);
                phone.setOnUtteranceProgressListener(new UtteranceProgressListener() {
                    @Override public void onStart(String id) { String w = said.get(id); main.post(() -> { if (w != null) mouth(w, VoiceControl.speakingMs(w)); }); }
                    @Override public void onDone(String id) { said.remove(id); main.post(Voice.this::quiet); }
                    @Override public void onError(String id) { said.remove(id); main.post(Voice.this::quiet); }
                });
                String next = pending; pending = null;
                if (next != null && !destroyed) speak(next);
            }));
        }
        private final Map<String, String> said = new java.util.concurrent.ConcurrentHashMap<>();
        private void speak(String line) {
            String id = "live-avatar-" + (++ids); said.put(id, line);
            phone.speak(line, TextToSpeech.QUEUE_FLUSH, null, id);
        }
        private void mouth(String words, long ms) { LiveAvatarDrawable d = stage.avatar(); if (d != null) d.motion().say(words, SystemClock.uptimeMillis(), ms); }
        private void quiet() {
            LiveAvatarDrawable d = stage.avatar(); if (d != null) d.motion().quiet(SystemClock.uptimeMillis());
            Runnable after = done; done = null; if (after != null) main.postDelayed(after, 350);
        }
        void stop() { done = null; if (live != null) live.stop(); if (phone != null) phone.stop(); quiet(); }
        void close() { if (live != null) live.close(); if (phone != null) phone.shutdown(); phone = null; live = null; }
    }
}
