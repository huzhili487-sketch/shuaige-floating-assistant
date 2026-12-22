package com.shuaige.floating;

import android.animation.Animator;
import android.animation.AnimatorListenerAdapter;
import android.animation.ObjectAnimator;
import android.animation.ValueAnimator;
import android.app.Service;
import android.app.usage.UsageEvents;
import android.app.usage.UsageStatsManager;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Outline;
import android.graphics.Paint;
import android.graphics.PixelFormat;
import android.graphics.Rect;
import android.graphics.RectF;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.GradientDrawable;
import android.os.Build;
import android.os.Bundle;
import android.os.Handler;
import android.os.IBinder;
import android.os.Looper;
import android.speech.RecognitionListener;
import android.speech.RecognizerIntent;
import android.speech.SpeechRecognizer;
import android.speech.tts.TextToSpeech;
import android.speech.tts.UtteranceProgressListener;
import android.view.Gravity;
import android.view.KeyEvent;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewOutlineProvider;
import android.view.WindowManager;
import android.view.animation.AccelerateDecelerateInterpolator;
import android.view.animation.Interpolator;
import android.view.inputmethod.InputMethodManager;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * v2.4: full-body 3D plush 帅哥 (complete立体形象, not cropped face)
 * integrated INSIDE the pill silhouette, lively whole-body animation. v2.1: lively avatar (
 * transform-only). v2.0 UI (user design 2026-12-21, photos): pill stays CONTRACTED at the
 * phone top while typing and while replying. Tap pill -> keyboard pops up
 * with a slim input bar attached just above it (no big top card occluding
 * the screen). Reply: one/two small cloud bubbles （小云朵） pop under the
 * pill, connecting into a reply card that grows fluidly from them, then
 * auto/manual shrink reverse back through the bubbles into the pill.
 * Full context （📌全部） is the only big card, opened explicitly.
 * View-and-talk only. Blocked (banking/payment/password) app: everything
 * hides instantly, capture stops. Pill NOT_FOCUSABLE (BACK untouched);
 * typing BACK dismisses keyboard + input bar, pill remains.
 */
public class OverlayService extends Service {
    private static OverlayService instance;

    private enum State { IDLE, WATCHING, LISTENING, THINKING, SPEAKING, ERROR }
    private enum Mode { PILL, HISTORY } // container only; bar/card are own windows

    // Design C 流体云同款: deep charcoal shared by pill/oval/reply card.
    private static final int GLASS = 0xF2262830;
    private static final int SEND_BLUE = 0xFF5AAAFF;
    private static final int ACCENT = 0xFFB5533C;
    private static final int TEXT_MAIN = 0xFFFFFFFF;
    private static final int TEXT_SUB = 0xFFB9B9C9;

    private WindowManager wm;
    private RootLayout container;       // the single morphing shape
    private FluidBg containerBg;
    private LinearLayout inner;         // header + content
    private LinearLayout header;
    private FrameLayout avatarWrap;
    private SpriteAvatar avatar;
    private View contactShadow;
    private TextView pillLabel;
    private LinearLayout texts;
    private TextView stateText;
    private WaveView wave;
    private TextView dots;
    private View statusDot;
    private LinearLayout content;       // transient sections
    private TextView questionView;
    private TextView replyView;
    private ScrollView replyScroll;
    private LinearLayout answerActions;
    private ScrollView historyScroll;
    private LinearLayout historyList;
    private View countdownBar;
    private ValueAnimator revealAnim;
    private ValueAnimator countdownAnim;
    private long countdownRemainingMs = 8000;
    private boolean revealDone = true;
    private EditText input;               // history-card input
    private LinearLayout inputRow;
    private LinearLayout toolbar;
    private TextView captureChip;
    private TextView ttsChip;
    private TextView clearChip;      // v2.7 clear chat history (panel top-right)
    private boolean clearArmed;      // two-step confirm: armed for 3s
    private WindowManager.LayoutParams params;
    // v2.0 separate windows: slim input bar above keyboard, cloud reply
    // card, tiny question bubble. Pill container stays contracted.
    private LinearLayout barRoot;
    private EditText barInput;
    // v3.0 slim oval input (user: big bar 遮眼, wants one long slim
    // oval tight against keyboard, higher aesthetic): 44dp tall,
    // 12dp side margins. v3.1: oval ONLY (text + mic + send); no
    // menu/chips above or inside it.
    // v3.3 INVARIANT: IME insets are NEVER trusted for position.
    // User screenshots 2026-12-22 15:24: oval at screen bottom over
    // the dock, then completely behind the raised keyboard, pill
    // 打字中. On ColorOS the overlay gets no usable IME insets (or
    // animated intermediate values that drag the oval to y~0), so
    // every insets-based scheme strands it behind the keyboard.
    // The oval is anchored FIXED: bottom margin = 41% of screen
    // height. Keyboard top sits ~39% from the bottom (61% from
    // top in the screenshot), so the 44dp oval rests just above
    // the keyboard and can never sink behind it.
    static final int BAR_H_DP = 44;
    static final float BAR_BOTTOM_FRACTION = 0.41f;
    private WindowManager.LayoutParams barParams;
    private boolean barShown;
    private FrameLayout cardRoot;
    private LinearLayout cardInner;
    private CloudBg cardBg;
    private TextView cardStateText;
    private WindowManager.LayoutParams cardParams;
    private boolean cardShown;
    private ValueAnimator cardAnim;
    private float cardShowP;              // 0=bubbles only, 1=card full
    private int cardFullH;
    private WindowManager.LayoutParams qParams;
    private boolean qShown;
    static final int BUBBLE_ZONE_DP = 46; // cloud-bubble connector height
    // Phase-2 代操作 confirm card (own window under pill, design C).
    // Plan executes ONLY after user taps 执行; default switch OFF.
    private LinearLayout confirmRoot;
    private TextView confirmText;
    private WindowManager.LayoutParams confirmParams;
    private boolean confirmShown;
    private List<ControlService.Step> pendingPlan;
    private boolean pendingPlanMore;
    private boolean executingPlan;
    private boolean pendingAsk;
    private Runnable pendingAskRunnable;
    // Mini preview window (user form 2026-12-22, like Agent-VScreen
    // screenshot): top-left mini phone, rainbow border for easy
    // distinction, live frame thumbnail ~1fps + step status + red
    // 停止 agent. Draggable; drag to either edge collapses to a slim
    // edge tab; tap tab expands again. Honest: accessibility acts on
    // the FOREGROUND screen, this is a preview/log, not an isolated
    // background virtual display (that needs Shizuku, declined).
    private LinearLayout miniRoot;
    private LinearLayout miniBody;
    private MiniPreviewView miniThumb;
    private TextView miniStatus;
    private TextView miniTab;
    private WindowManager.LayoutParams miniParams;
    private boolean miniShown;
    private boolean miniCollapsed;
    private boolean miniLeftEdge = true;
    private float miniDragX, miniDragY;
    private int miniStartX, miniStartY;
    private boolean miniMoved;
    private final Runnable miniRefresh = new Runnable() {
        @Override public void run() {
            if (!miniShown) return;
            refreshMiniThumb();
            handler.postDelayed(this, 1000); // ~1fps preview
        }
    };

    private Mode mode = Mode.PILL;          // settled mode
    private Mode targetMode = Mode.PILL;    // where a morph is heading
    private boolean windowShown;
    private boolean blockedNow;
    private boolean asking;
    private State state = State.IDLE;

    // Current animated bounds (px) + shape metrics.
    private float curX, curY, curW, curH, curRadius;
    private float curPadL, curPadR, curPadT, curPadB, curHeaderH;
    private float curAvatarWrapW, curAvatarWrapH, curAvatarW, curAvatarH;
    private float curShadowW, curShadowH, curVisualTop, curVisualH;
    // INVARIANT (v2.8, user device screenshot: v2.7 168x48dp pill flush
    // with the top edge was "好大啊 好不适配"; wants his 2nd photo, the
    // system 流体云 mini pill nested in the status-bar row, ~28% of
    // screen width, one status row tall, small gap from the top edge).
    // Visual pill is now 112x32dp at top gap 4dp (bottom y=36dp, same
    // row as time/battery); 26dp character wholly inside (3dp clear
    // top+bottom), 13sp label. Touch (v1.8/v1.9 lesson: SystemUI
    // intercepts taps inside the status-bar zone, ~top 32dp): touch
    // window stays 64dp tall, so below the visual pill there is a 28dp
    // transparent extension and y=32..64dp is below the interception
    // zone and receives taps/long-presses. Plain click listeners kept.
    static final int PILL_Y_DP = 0;          // window at screen top edge
    static final int PILL_WINDOW_W_DP = 112; // touch target = visual width
    static final int PILL_WINDOW_H_DP = 64;  // 32 visual + 28 touch extension
    static final int PILL_VISUAL_W_DP = 112; // drawn pill width (~28-31% screen)
    static final int PILL_VISUAL_TOP_DP = 4; // small gap, status-bar row
    static final int PILL_VISUAL_H_DP = 32;  // drawn pill height, one row
    static final int PILL_AVATAR_H_DP = 26;  // character inside mini pill
    static final int AVATAR_H_DP = 40;       // character in expanded panel
    static final int CARD_Y_DP = 76;         // dropdown card top
    public static final String ACTION_EXPAND = "com.shuaige.floating.EXPAND";
    private ValueAnimator morphAnim;
    private int animGen;
    private boolean morphing;

    private final Handler handler = new Handler(Looper.getMainLooper());
    private final List<String> history = new ArrayList<>();
    private SpeechRecognizer recognizer;
    private TextToSpeech tts;
    private boolean ttsReady;
    private ValueAnimator avatarAnim;   // v2.1 lively avatar frame loop
    private ObjectAnimator shadowPulse;
    private long avatarPopAt;           // one-shot squash/jump start (ms)
    private SpriteAvatar cardAvatar;
    private long spriteOneShotUntil; // waking/milestone overlay end
    private int spriteOneShot = -1;  // sheet index of one-shot
    private BroadcastReceiver screenReceiver;
    private int dotsPhase;
    private String pendingAnswer;
    private boolean pendingIsError;
    private long questionShownAt;
    private boolean cardTouched;
    private final Runnable autoDismiss = new Runnable() {
        @Override public void run() {
            if (cardShown && !cardTouched
                    && state != State.SPEAKING) dismissAnswer();
        }
    };
    private final Runnable questionToPill = new Runnable() {
        @Override public void run() {
            hideQuestionBubble();
            if (pendingAnswer != null) showAnswerCard(pendingAnswer, pendingIsError);
            // else: pill keeps thinking dots until the answer arrives
        }
    };

    public static void notifyCaptureStateChanged() {
        OverlayService s = instance;
        if (s != null) s.handler.post(new Runnable() {
            @Override public void run() { s.refreshBaseState(); }
        });
    }

    @Override public IBinder onBind(Intent intent) { return null; }

    @Override public int onStartCommand(Intent intent, int flags, int startId) {
        boolean first = container == null;
        instance = this;
        if (wm == null) wm = (WindowManager) getSystemService(WINDOW_SERVICE);
        if (first) {
            loadHistory();
            createContainer();
            initTts();
            registerScreenReceiver();
            handler.post(blocklistPoll);
        } else if (!blockedNow) {
            // v3.2 INVARIANT: restart NEVER tears down a live pill.
            // Old code removed + re-added the container on every start;
            // a failed/racing re-add = pill flashes then vanishes (user
            // 2026-12-22: 闪了一下就没了). Keep window, just refresh
            // and re-attach only if it is actually detached.
            ensurePillAttached();
            refreshBaseState();
            startAnimations();
        }
        if (intent != null && ACTION_EXPAND.equals(intent.getAction())) {
            handler.post(new Runnable() {
                @Override public void run() { expandFromPill(); }
            });
        }
        return START_STICKY;
    }

    // ---------- helpers ----------

    private int dp(int v) {
        return Math.round(v * getResources().getDisplayMetrics().density);
    }

    private int screenW() {
        return getResources().getDisplayMetrics().widthPixels;
    }

    /** Full physical screen metrics matching CaptureService screenshot space. */
    private android.util.DisplayMetrics realMetrics() {
        android.util.DisplayMetrics dm = new android.util.DisplayMetrics();
        wm.getDefaultDisplay().getRealMetrics(dm);
        return dm;
    }

    private static float clamp01(float v) {
        return Math.max(0f, Math.min(1f, v));
    }

    private GradientDrawable rounded(int color, float radius) {
        GradientDrawable d = new GradientDrawable();
        d.setColor(color);
        d.setCornerRadius(radius);
        return d;
    }

    private GradientDrawable oval(int color, int strokeColor, int strokeDp) {
        GradientDrawable d = new GradientDrawable();
        d.setShape(GradientDrawable.OVAL);
        d.setColor(color);
        if (strokeDp > 0) d.setStroke(dp(strokeDp), strokeColor);
        return d;
    }

    /** iOS-like spring: easeOutBack with slight overshoot then settle. */
    private static Interpolator spring(final float c1) {
        return new Interpolator() {
            @Override public float getInterpolation(float t) {
                float u = t - 1f;
                return 1f + (c1 + 1f) * u * u * u + c1 * u * u;
            }
        };
    }

    private void pressEffect(final View v) {
        v.setOnTouchListener(new View.OnTouchListener() {
            @Override public boolean onTouch(View view, MotionEvent e) {
                if (e.getAction() == MotionEvent.ACTION_DOWN) {
                    view.animate().scaleX(0.94f).scaleY(0.94f).setDuration(90).start();
                } else if (e.getAction() == MotionEvent.ACTION_UP
                        || e.getAction() == MotionEvent.ACTION_CANCEL) {
                    view.animate().scaleX(1f).scaleY(1f).setDuration(220)
                            .setInterpolator(spring(1.4f)).start();
                }
                return false;
            }
        });
    }

    /** Static full-body character for history bubbles/settings. */
    private ImageView fullAvatar() {
        ImageView img = new ImageView(this);
        img.setImageResource(R.drawable.avatar_full);
        img.setScaleType(ImageView.ScaleType.FIT_CENTER);
        img.setAdjustViewBounds(false);
        return img;
    }

    /** v2.5: REAL animated character (sprite frames from 帅哥's own
     *  avatar videos), not a static PNG wiggled by transforms. */
    private SpriteAvatar spriteAvatar() {
        SpriteAvatar v = new SpriteAvatar(this);
        v.setClickable(false);
        return v;
    }

    /** INVARIANT: pill tap ALWAYS works. v2.0: tap pops keyboard + slim
     *  input bar above it; pill stays contracted. Settings diagnostic
     *  button uses the same path. */
    void expandFromPill() {
        if (blockedNow || !windowShown) return;
        if (morphing) { cancelAllAnims(); setBoundsInstant(Mode.PILL); }
        if (targetMode == Mode.HISTORY) morphTo(Mode.PILL, null);
        showInputBar();
    }

    /** Pill tap: dismiss reply card if showing, else open typing. */
    private void onPillTap() {
        avatarPop(); // squash-and-stretch bounce on tap
        if (cardShown) { dismissAnswer(); return; }
        if (barShown) { hideInputBar(true); return; } // tap toggles
        expandFromPill();
    }

    // ---------- single container construction ----------

    private void createContainer() {
        container = new RootLayout(this);
        container.setClickable(true);
        containerBg = new FluidBg(GLASS, dp(16));
        container.setBackground(containerBg);
        container.setElevation(dp(10)); // one soft shadow, no excess
        // Shadow follows the VISUAL shape, not the taller touch window.
        container.setOutlineProvider(new ViewOutlineProvider() {
            @Override public void getOutline(View v, Outline o) {
                float top = targetMode == Mode.PILL ? curVisualTop : 0;
                float h = curVisualH > 0 ? Math.min(curVisualH, v.getHeight())
                        : v.getHeight();
                o.setRoundRect(0, Math.round(top), v.getWidth(),
                        Math.round(top + h), curRadius);
            }
        });

        inner = new LinearLayout(this);
        inner.setOrientation(LinearLayout.VERTICAL);
        container.addView(inner, new FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.MATCH_PARENT,
                FrameLayout.LayoutParams.MATCH_PARENT));

        // Header: avatar + name/status + waveform/dots (always inside shape)
        header = new LinearLayout(this);
        header.setOrientation(LinearLayout.HORIZONTAL);
        header.setGravity(Gravity.CENTER_VERTICAL);

        avatarWrap = new FrameLayout(this);
        contactShadow = new View(this); // soft contact shadow under feet
        contactShadow.setBackground(oval(0x66000000, 0, 0));
        FrameLayout.LayoutParams shLp = new FrameLayout.LayoutParams(
                dp(28), dp(6), Gravity.BOTTOM | Gravity.CENTER_HORIZONTAL);
        shLp.setMargins(0, 0, 0, dp(3));
        avatarWrap.addView(contactShadow, shLp);
        avatar = spriteAvatar();
        FrameLayout.LayoutParams avLp = new FrameLayout.LayoutParams(
                dp(34), dp(AVATAR_H_DP), Gravity.BOTTOM | Gravity.CENTER_HORIZONTAL);
        avLp.setMargins(0, 0, 0, dp(4)); // applyBounds re-centers per mode
        avatarWrap.addView(avatar, avLp);
        header.addView(avatarWrap, new LinearLayout.LayoutParams(dp(38), dp(48)));
        avatarWrap.setCameraDistance(dpF(220)); // pseudo-3D depth

        pillLabel = new TextView(this);
        pillLabel.setText("帅哥");
        pillLabel.setTextSize(13);
        pillLabel.setLetterSpacing(0.02f);
        pillLabel.setTextColor(TEXT_MAIN);
        pillLabel.setTypeface(pillLabel.getTypeface(), android.graphics.Typeface.BOLD);
        pillLabel.setSingleLine(true);
        pillLabel.setPadding(dp(4), 0, dp(2), 0);
        header.addView(pillLabel, new LinearLayout.LayoutParams(
                0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f));

        texts = new LinearLayout(this);
        texts.setOrientation(LinearLayout.VERTICAL);
        texts.setPadding(dp(6), 0, dp(4), 0);
        TextView name = new TextView(this);
        name.setText("帅哥");
        name.setTextSize(14);
        name.setTextColor(TEXT_MAIN);
        name.setTypeface(name.getTypeface(), android.graphics.Typeface.BOLD);
        stateText = new TextView(this);
        stateText.setTextSize(12);
        stateText.setTextColor(TEXT_SUB);
        texts.addView(name);
        texts.addView(stateText);
        header.addView(texts, new LinearLayout.LayoutParams(
                0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f));

        wave = new WaveView(this);
        wave.setVisibility(View.GONE);
        header.addView(wave, new LinearLayout.LayoutParams(dp(24), dp(16)));
        dots = new TextView(this);
        dots.setTextSize(12);
        dots.setTextColor(0xFFE8A87C);
        dots.setVisibility(View.GONE);
        header.addView(dots);
        // v2.7 clear chat history, panel top-right (expanded panel only;
        // GONE in pill mode so the contracted pill is unchanged).
        // Two-step confirm in place, no dialog: tap -> 确认清空？ for 3s,
        // tap again clears, timeout restores.
        clearChip = chip("🧹 清理");
        clearChip.setVisibility(View.GONE);
        header.addView(clearChip, new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.WRAP_CONTENT,
                LinearLayout.LayoutParams.WRAP_CONTENT));
        pressEffect(clearChip);
        clearChip.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) {
                if (targetMode != Mode.HISTORY) return;
                if (!clearArmed) {
                    clearArmed = true;
                    clearChip.setText("确认清空？");
                    clearChip.setBackground(rounded(ACCENT, dp(14)));
                    handler.removeCallbacks(disarmClear);
                    handler.postDelayed(disarmClear, 3000);
                } else {
                    clearChatHistory();
                }
            }
        });
        inner.addView(header, new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, dp(30)));

        header.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) {
                if (targetMode == Mode.HISTORY) morphTo(Mode.PILL, null);
                else onPillTap();
            }
        });
        header.setOnLongClickListener(new View.OnLongClickListener() {
            @Override public boolean onLongClick(View v) {
                if (targetMode != Mode.PILL) return false;
                startVoiceInput();
                return true;
            }
        });

        // Content: reply + input row + toolbar (inside same shape)
        content = new LinearLayout(this);
        content.setOrientation(LinearLayout.VERTICAL);

        // question/reply views live in their own windows (v2.0), not here.
        historyScroll = new ScrollView(this);
        historyList = new LinearLayout(this);
        historyList.setOrientation(LinearLayout.VERTICAL);
        historyList.setPadding(dp(2), dp(4), dp(2), dp(4));
        historyScroll.addView(historyList);
        content.addView(historyScroll, new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, 0, 1f));

        inputRow = new LinearLayout(this);
        inputRow.setOrientation(LinearLayout.HORIZONTAL);
        inputRow.setGravity(Gravity.CENTER_VERTICAL);
        inputRow.setPadding(0, dp(8), 0, dp(2));
        input = new EditText(this);
        input.setHint("问帅哥，比如：这页该点哪？");
        input.setHintTextColor(0xFFA8A8B8);
        input.setTextColor(TEXT_MAIN);
        input.setTextSize(16);
        input.setMinHeight(dp(48));
        input.setSingleLine(true);
        input.setPadding(dp(14), dp(9), dp(14), dp(9));
        input.setBackground(rounded(0xFF2E2E38, dp(20)));
        input.setOnTouchListener(new View.OnTouchListener() {
            @Override public boolean onTouch(View v, MotionEvent e) {
                if (e.getAction() == MotionEvent.ACTION_UP) enableHistoryTyping();
                return false;
            }
        });
        inputRow.addView(input, new LinearLayout.LayoutParams(
                0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f));
        TextView micBtn = roundBtn("🎤", 0xFF2E2E38);
        TextView sendBtn = roundBtn("➤", ACCENT);
        LinearLayout.LayoutParams b1 = new LinearLayout.LayoutParams(dp(42), dp(42));
        b1.setMargins(dp(8), 0, 0, 0);
        inputRow.addView(micBtn, b1);
        LinearLayout.LayoutParams b2 = new LinearLayout.LayoutParams(dp(42), dp(42));
        b2.setMargins(dp(8), 0, 0, 0);
        inputRow.addView(sendBtn, b2);
        content.addView(inputRow, new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, dp(56)));
        pressEffect(micBtn); pressEffect(sendBtn);
        micBtn.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { startVoiceInput(); }
        });
        sendBtn.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) {
                String q = input.getText().toString().trim();
                if (!q.isEmpty()) { input.setText(""); submitQuestion(q); }
            }
        });

        // Toolbar: 5 weighted chips, always fully visible (no clipping)
        toolbar = new LinearLayout(this);
        toolbar.setOrientation(LinearLayout.HORIZONTAL);
        toolbar.setGravity(Gravity.CENTER_VERTICAL);
        toolbar.setPadding(0, dp(6), 0, 0);
        captureChip = chip("👁 看屏");
        ttsChip = chip(Prefs.ttsOn(this) ? "🔊 播报" : "🔇 播报");
        TextView historyChip = chip("📌 上下文");
        TextView settingsChip = chip("⚙ 设置");
        TextView closeChip = chip("关闭");
        for (TextView c : new TextView[]{captureChip, ttsChip, historyChip,
                settingsChip, closeChip}) {
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                    0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f);
            lp.setMargins(dp(2), 0, dp(2), 0);
            toolbar.addView(c, lp);
            pressEffect(c);
        }
        content.addView(toolbar, new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, dp(38)));

        captureChip.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { toggleCapture(); }
        });
        ttsChip.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { toggleTts(); }
        });
        settingsChip.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) { openSettings(); }
        });
        historyChip.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { openHistory(); }
        });
        closeChip.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { stopEverything(); }
        });

        for (View v : new View[]{inner, content, avatarWrap, avatar, contactShadow,
                pillLabel, texts, wave, dots}) {
            v.setClickable(false);
            v.setFocusable(false);
        }
        content.setVisibility(View.GONE);
        inner.addView(content, new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, 0, 1f));

        // Status dot (contracted pill: watching / error)
        statusDot = new View(this);
        statusDot.setClickable(false);
        statusDot.setBackground(oval(0xFF8A8A96, 0xFF141418, 2));
        FrameLayout.LayoutParams dotLp = new FrameLayout.LayoutParams(
                dp(8), dp(8), Gravity.TOP | Gravity.END);
        dotLp.setMargins(0, dp(PILL_VISUAL_TOP_DP + 12), dp(10), 0);
        container.addView(statusDot, dotLp);

        // Simple, bulletproof pill tap: plain click/long-click listeners.
        // Children are non-clickable in pill mode, so taps land here or on
        // header (same handlers). Touch listener only adds press feedback
        // and answer-card swipe; it returns false so clicks still fire.
        container.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) {
                if (targetMode == Mode.PILL) onPillTap();
            }
        });
        container.setOnLongClickListener(new View.OnLongClickListener() {
            @Override public boolean onLongClick(View v) {
                if (targetMode != Mode.PILL) return false;
                startVoiceInput();
                return true;
            }
        });
        container.setOnTouchListener(new CardTouch());

        int type = Build.VERSION.SDK_INT >= 26
                ? WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY
                : WindowManager.LayoutParams.TYPE_PHONE;
        // NOT_FOCUSABLE unless expanded: the pill must never steal key
        // focus, otherwise BACK is delivered to overlay and swallowed.
        // LAYOUT_IN_SCREEN + NO_LIMITS + cutout SHORT_EDGES: the window
        // truly reaches the screen top edge (y=0, over the status bar /
        // cutout area) instead of being inset below it; the lower half
        // of the 64dp window stays tappable below that zone.
        params = new WindowManager.LayoutParams(dp(PILL_WINDOW_W_DP),
                dp(PILL_WINDOW_H_DP), type,
                WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL
                        | WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE
                        | WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN
                        | WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS,
                PixelFormat.TRANSLUCENT);
        params.layoutInDisplayCutoutMode = WindowManager.LayoutParams
                .LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES;
        params.gravity = Gravity.TOP | Gravity.START;
        params.softInputMode = WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE
                | WindowManager.LayoutParams.SOFT_INPUT_STATE_HIDDEN;
        // Start contracted: mini pill in the status-bar row.
        setBoundsInstant(Mode.PILL);
        windowShown = safeAdd(container, params);
        applyGestureExclusion();
        createCardWindow();
        createBarWindow();
        createQuestionWindow();
        createConfirmWindow();
        createMiniWindow();
        refreshBaseState();
        startAnimations();
    }

    private void toggleCapture() {
        if (CaptureService.isRunning()) {
            stopCapture();
        } else {
            Intent i = new Intent(this, CaptureConsentActivity.class);
            i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
            startActivity(i);
        }
    }

    private void toggleTts() {
        boolean on = !Prefs.ttsOn(this);
        Prefs.setTtsOn(this, on);
        String label = on ? "🔊 播报" : "🔇 播报";
        if (ttsChip != null) ttsChip.setText(label);
        if (!on && tts != null) tts.stop();
    }

    private void openSettings() {
        hideInputBar(true);
        hideCardInstant();
        hideQuestionBubble();
        morphTo(Mode.PILL, new Runnable() {
            @Override public void run() {
                Intent i = new Intent(OverlayService.this, MainActivity.class);
                i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
                startActivity(i);
            }
        });
    }

    private TextView roundBtn(String glyph, int bg) {
        TextView b = new TextView(this);
        b.setText(glyph);
        b.setTextSize(17);
        b.setTextColor(Color.WHITE);
        b.setGravity(Gravity.CENTER);
        b.setBackground(oval(bg, 0, 0));
        return b;
    }

    private TextView chip(String text) {
        TextView c = new TextView(this);
        c.setText(text);
        c.setTextSize(12);
        c.setTextColor(0xFFE8E8F0);
        c.setGravity(Gravity.CENTER);
        c.setSingleLine(true);
        c.setPadding(dp(2), dp(7), dp(2), dp(7));
        c.setBackground(rounded(0xFF2E2E38, dp(14)));
        return c;
    }

    // ---------- morph engine: one shape, animated bounds + radius ----------

    /** Target metrics: {x,y,w,h,radius,padL,padR,padT,padB,headerH,
     *  wrapW,avatarW,shadowW,visualH,visualTop,wrapH,avatarH,shadowH} px. */
    private float[] targetMetrics(Mode m) {
        int sw = screenW();
        int sh = getResources().getDisplayMetrics().heightPixels;
        if (m == Mode.PILL) {
            int w = dp(PILL_WINDOW_W_DP);
            // 112x64dp touch window at y=0; visual mini pill 112x32dp
            // at top gap 4dp (status-bar row, v2.8) + 28dp transparent
            // touch extension below, 26dp character wholly inside.
            // Morph interpolates every metric, so expanding grows the
            // panel out of the mini pill and shrinking returns into it.
            return new float[]{(sw - w) / 2f, dp(PILL_Y_DP), w,
                    dp(PILL_WINDOW_H_DP), dp(16), dp(9), dp(9),
                    dp(PILL_VISUAL_TOP_DP), dp(PILL_VISUAL_TOP_DP),
                    dp(PILL_VISUAL_H_DP),
                    dp(24), dp(22), dp(18),
                    dp(PILL_VISUAL_H_DP), dp(PILL_VISUAL_TOP_DP),
                    dp(PILL_VISUAL_H_DP),
                    dp(PILL_AVATAR_H_DP), dp(4)};
        }
        int cardW = sw - dp(28); // 14dp floating margin each side
        int h = Math.min(dp(560), (int) (sh * 0.74f));
        return new float[]{dp(14), dp(CARD_Y_DP), cardW, h, dp(28),
                dp(16), dp(16), dp(10), dp(12), dp(48), dp(38), dp(34),
                dp(28), h, 0, dp(48), dp(AVATAR_H_DP), dp(6)};
    }

    private void applyBounds() {
        params.x = Math.round(curX);
        params.y = Math.round(curY);
        params.width = Math.round(curW);
        params.height = Math.round(curH);
        containerBg.setRadius(curRadius);
        containerBg.setVisualHeight(curVisualH);
        containerBg.setVisualTop(curVisualTop);
        container.invalidateOutline();
        inner.setPadding(Math.round(curPadL), Math.round(curPadT),
                Math.round(curPadR), Math.round(curPadB));
        LinearLayout.LayoutParams hlp =
                (LinearLayout.LayoutParams) header.getLayoutParams();
        hlp.height = Math.round(curHeaderH);
        header.setLayoutParams(hlp);
        LinearLayout.LayoutParams awlp =
                (LinearLayout.LayoutParams) avatarWrap.getLayoutParams();
        awlp.width = Math.round(curAvatarWrapW);
        awlp.height = Math.round(curAvatarWrapH);
        avatarWrap.setLayoutParams(awlp);
        FrameLayout.LayoutParams alp =
                (FrameLayout.LayoutParams) avatar.getLayoutParams();
        alp.width = Math.round(curAvatarW);
        alp.height = Math.round(curAvatarH);
        alp.setMargins(0, 0, 0,
                Math.round((curAvatarWrapH - curAvatarH) / 2f));
        avatar.setLayoutParams(alp);
        FrameLayout.LayoutParams shlp =
                (FrameLayout.LayoutParams) contactShadow.getLayoutParams();
        shlp.width = Math.round(curShadowW);
        shlp.height = Math.round(curShadowH);
        contactShadow.setLayoutParams(shlp);
        if (windowShown) {
            try { wm.updateViewLayout(container, params); } catch (Exception ignored) {}
        }
    }

    private void setBoundsInstant(Mode m) {
        float[] t = targetMetrics(m);
        curX = t[0]; curY = t[1]; curW = t[2]; curH = t[3]; curRadius = t[4];
        curPadL = t[5]; curPadR = t[6]; curPadT = t[7]; curPadB = t[8];
        curHeaderH = t[9];
        curAvatarWrapW = t[10]; curAvatarW = t[11]; curShadowW = t[12];
        curVisualH = t[13]; curVisualTop = t[14]; curAvatarWrapH = t[15];
        curAvatarH = t[16]; curShadowH = t[17];
        mode = m;
        targetMode = m;
        header.setClickable(true);
        applyModeVisibility(m);
        applyBounds();
        setFocusable(m == Mode.HISTORY);
    }

    private void applyModeVisibility(Mode m) {
        boolean pill = m == Mode.PILL;
        pillLabel.setVisibility(pill ? View.VISIBLE : View.GONE);
        pillLabel.setAlpha(pill ? 1f : 0f);
        texts.setVisibility(pill ? View.GONE : View.VISIBLE);
        texts.setAlpha(pill ? 0f : 1f);
        texts.setTranslationX(0);
        clearChip.setVisibility(pill ? View.GONE : View.VISIBLE);
        clearChip.setAlpha(pill ? 0f : 1f);
        if (pill) { handler.removeCallbacks(disarmClear); resetClearChip(); }
        content.setVisibility(pill ? View.GONE : View.VISIBLE);
        content.setAlpha(pill ? 0f : 1f);
        historyScroll.setVisibility(pill ? View.GONE : View.VISIBLE);
        inputRow.setVisibility(pill ? View.GONE : View.VISIBLE);
        toolbar.setVisibility(pill ? View.GONE : View.VISIBLE);
        for (View v : new View[]{historyScroll, inputRow, toolbar}) {
            v.setAlpha(1f); v.setTranslationY(0);
        }
        updateDotAndChip();
        wave.setAlpha(1f); dots.setAlpha(1f);
    }

    private void setFocusable(boolean focusable) {
        if (focusable) {
            params.flags &= ~WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE;
        } else {
            params.flags |= WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE;
        }
        if (windowShown) {
            try { wm.updateViewLayout(container, params); } catch (Exception ignored) {}
        }
    }

    private void applyGestureExclusion() {
        if (Build.VERSION.SDK_INT < 29) return;
        container.post(new Runnable() {
            @Override public void run() {
                try {
                    // Top pill never sits on the side edges: no exclusion,
                    // edge back-gesture stays fully with the underlying app.
                    container.setSystemGestureExclusionRects(new ArrayList<Rect>());
                } catch (Exception ignored) {}
            }
        });
    }

    /**
     * Morph the single container to a mode. Interruptible: starts from
     * current bounds, so tapping mid-flight reverses smoothly.
     */
    private void morphTo(Mode to, Runnable after) {
        morphTo(to, after, to == Mode.PILL ? 420 : 520);
    }

    private void morphTo(final Mode to, final Runnable after, long durMs) {
        if (blockedNow || !windowShown) {
            if (after != null) after.run();
            return;
        }
        if (to == Mode.PILL) hideKeyboard(input);
        final Mode from = targetMode;
        targetMode = to;
        header.setClickable(true);
        final int gen = ++animGen;
        if (morphAnim != null) morphAnim.cancel();
        morphing = true;
        setFocusable(to == Mode.HISTORY);

        // Content/header visible during flight, alphas driven by progress.
        if (to != Mode.PILL || from != Mode.PILL) {
            content.setVisibility(View.VISIBLE);
            historyScroll.setVisibility(View.VISIBLE);
            inputRow.setVisibility(View.VISIBLE);
            toolbar.setVisibility(View.VISIBLE);
        }
        texts.setVisibility(View.VISIBLE);
        pillLabel.setVisibility(View.VISIBLE);
        // Clickable: never present (even alpha 0) in contracted pill.
        clearChip.setVisibility(to == Mode.HISTORY || from == Mode.HISTORY
                ? View.VISIBLE : View.GONE);
        statusDot.setVisibility(View.VISIBLE);
        startAnimations();

        final float[] s = {curX, curY, curW, curH, curRadius,
                curPadL, curPadR, curPadT, curPadB, curHeaderH,
                curAvatarWrapW, curAvatarW, curShadowW, curVisualH,
                curVisualTop, curAvatarWrapH, curAvatarH, curShadowH};
        final float[] t = targetMetrics(to);
        long dur = durMs;
        if (from == to) dur = 300; // pill widen/narrow by state
        morphAnim = ValueAnimator.ofFloat(0f, 1f);
        morphAnim.setDuration(dur);
        morphAnim.setInterpolator(spring(1.05f));
        morphAnim.addUpdateListener(new ValueAnimator.AnimatorUpdateListener() {
            @Override public void onAnimationUpdate(ValueAnimator a) {
                if (gen != animGen || !windowShown) return;
                float p = (Float) a.getAnimatedValue();      // spring, may overshoot
                float pc = clamp01(p);
                curX = s[0] + (t[0] - s[0]) * p;
                curY = s[1] + (t[1] - s[1]) * p;
                curW = s[2] + (t[2] - s[2]) * p;
                curH = s[3] + (t[3] - s[3]) * p;
                curRadius = Math.max(dp(16), s[4] + (t[4] - s[4]) * pc);
                curPadL = s[5] + (t[5] - s[5]) * pc;
                curPadR = s[6] + (t[6] - s[6]) * pc;
                curPadT = s[7] + (t[7] - s[7]) * pc;
                curPadB = s[8] + (t[8] - s[8]) * pc;
                curHeaderH = s[9] + (t[9] - s[9]) * pc;
                curAvatarWrapW = s[10] + (t[10] - s[10]) * pc;
                curAvatarW = s[11] + (t[11] - s[11]) * pc;
                curShadowW = s[12] + (t[12] - s[12]) * pc;
                curVisualH = s[13] + (t[13] - s[13]) * pc;
                curVisualTop = s[14] + (t[14] - s[14]) * pc;
                curAvatarWrapH = s[15] + (t[15] - s[15]) * pc;
                curAvatarH = s[16] + (t[16] - s[16]) * pc;
                curShadowH = s[17] + (t[17] - s[17]) * pc;
                applyBounds();

                float expandedA;
                if (to != Mode.PILL) expandedA = clamp01((pc - 0.25f) / 0.40f);
                else if (from != Mode.PILL) expandedA = 1f - clamp01(pc / 0.35f);
                else expandedA = 0f;
                texts.setAlpha(expandedA);
                texts.setTranslationX(dp(10) * (1f - expandedA));
                clearChip.setAlpha(expandedA);
                pillLabel.setAlpha(1f - expandedA);
                wave.setAlpha(1f);
                dots.setAlpha(1f);
                statusDot.setAlpha(dotShouldShow() ? (1f - expandedA) : 0f);
                float cA;
                if (to != Mode.PILL) cA = clamp01((pc - 0.35f) / 0.40f);
                else if (from != Mode.PILL) cA = 1f - clamp01(pc / 0.30f);
                else cA = 0f;
                content.setAlpha(cA);
                stagger(historyScroll, clamp01((pc - 0.40f) / 0.35f),
                        1f - clamp01(pc / 0.25f), to, from);
                stagger(inputRow, clamp01((pc - 0.45f) / 0.35f),
                        1f - clamp01((pc - 0.05f) / 0.25f), to, from);
                stagger(toolbar, clamp01((pc - 0.60f) / 0.35f),
                        1f - clamp01((pc - 0.10f) / 0.25f), to, from);
            }
        });
        morphAnim.addListener(new AnimatorListenerAdapter() {
            @Override public void onAnimationEnd(Animator a) {
                if (gen != animGen) return;
                morphAnim = null;
                morphing = false;
                mode = to;
                float[] t2 = targetMetrics(to);
                curX = t2[0]; curY = t2[1]; curW = t2[2]; curH = t2[3];
                curRadius = t2[4];
                curPadL = t2[5]; curPadR = t2[6]; curPadT = t2[7]; curPadB = t2[8];
                curHeaderH = t2[9];
                curAvatarWrapW = t2[10]; curAvatarW = t2[11]; curShadowW = t2[12];
                curVisualH = t2[13]; curVisualTop = t2[14]; curAvatarWrapH = t2[15];
                curAvatarH = t2[16]; curShadowH = t2[17];
                applyModeVisibility(to);
                applyBounds();
                applyGestureExclusion();
                if (to == Mode.PILL) {
                    // tiny squash/settle as it lands back in the status bar
                    container.setScaleX(0.92f);
                    container.setScaleY(0.92f);
                    container.animate().scaleX(1f).scaleY(1f).setDuration(260)
                            .setInterpolator(spring(1.6f)).start();
                }
                refreshBaseState();
                if (after != null) after.run();
            }
            @Override public void onAnimationCancel(Animator a) {
                if (gen == animGen) morphing = false;
            }
        });
        morphAnim.start();
    }

    private void stagger(View v, float inA, float outA, Mode to, Mode from) {
        float a;
        if (to != Mode.PILL) a = inA;
        else if (from != Mode.PILL) a = outA;
        else a = 0f;
        v.setAlpha(a);
        v.setTranslationY(dp(12) * (1f - a));
    }

    /** Instant consistent state; blocked-app hide / destroy. Safety first. */
    private void cancelAllAnims() {
        animGen++;
        if (morphAnim != null) { morphAnim.cancel(); morphAnim = null; }
        if (revealAnim != null) { revealAnim.cancel(); revealAnim = null; }
        if (countdownAnim != null) { countdownAnim.cancel(); countdownAnim = null; }
        if (cardAnim != null) { cardAnim.cancel(); cardAnim = null; }
        morphing = false;
        if (container != null) {
            container.animate().cancel();
            container.setScaleX(1f);
            container.setScaleY(1f);
            container.setTranslationX(0);
            container.setAlpha(1f);
        }
        if (barRoot != null) {
            barRoot.animate().cancel();
            barRoot.setAlpha(1f);
            barRoot.setTranslationY(0);
        }
    }

    // ---------- v2.0 windows: input bar / cloud card / question bubble ----------

    // ---------- v3.2 window stability (闪了一下就没了) ----------
    // Every window op is exception-safe and self-healing: a failed
    // add/update/remove must never crash the service or strand a
    // window detached while its *Shown flag says visible.

    private boolean safeAdd(View v, WindowManager.LayoutParams lp) {
        if (v == null || wm == null) return false;
        if (v.getParent() != null) return true; // already attached
        try { wm.addView(v, lp); return v.getParent() != null; }
        catch (Exception e) {
            try { wm.removeView(v); } catch (Exception ignored) {}
            try { wm.addView(v, lp); return v.getParent() != null; }
            catch (Exception ignored) { return false; }
        }
    }

    private void safeRemove(View v) {
        if (v == null || wm == null) return;
        try { wm.removeView(v); } catch (Exception ignored) {}
    }

    private void safeUpdate(View v, WindowManager.LayoutParams lp) {
        if (v == null || wm == null) return;
        if (v.getParent() == null) { safeAdd(v, lp); return; }
        try { wm.updateViewLayout(v, lp); }
        catch (Exception e) { safeRemove(v); safeAdd(v, lp); }
    }

    /** Pill persists until user/blocklist dismisses it: if the window
     *  got detached behind our back, put it back. Called on restart
     *  and every blocklist poll tick (800ms watchdog). */
    private void ensurePillAttached() {
        if (blockedNow || container == null) return;
        if (container.getParent() == null) {
            setBoundsInstant(targetMode);
            windowShown = safeAdd(container, params);
            if (windowShown) applyGestureExclusion();
        } else windowShown = true;
        container.setAlpha(1f);
    }

    private final Runnable barWatchdog = new Runnable() {
        @Override public void run() {
            if (!barShown || blockedNow || barRoot == null) return;
            barParams.y = barAnchorY(); // fixed anchor, never drifts
            if (barRoot.getParent() == null) safeAdd(barRoot, barParams);
            else safeUpdate(barRoot, barParams);
            barRoot.setAlpha(1f);
            barRoot.setTranslationY(0);
        }
    };

    private int overlayType() {
        return Build.VERSION.SDK_INT >= 26
                ? WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY
                : WindowManager.LayoutParams.TYPE_PHONE;
    }

    private void hideKeyboard(View v) {
        InputMethodManager imm =
                (InputMethodManager) getSystemService(INPUT_METHOD_SERVICE);
        if (imm != null && v != null) imm.hideSoftInputFromWindow(v.getWindowToken(), 0);
        if (v != null) v.clearFocus();
    }

    private void showKeyboard(final View v) {
        v.requestFocus();
        final InputMethodManager imm =
                (InputMethodManager) getSystemService(INPUT_METHOD_SERVICE);
        if (imm != null) {
            handler.postDelayed(new Runnable() {
                @Override public void run() {
                    v.requestFocus();
                    imm.showSoftInput(v, InputMethodManager.SHOW_IMPLICIT);
                }
            }, 120);
            handler.postDelayed(new Runnable() {
                @Override public void run() {
                    if (barShown && v == barInput) {
                        v.requestFocus();
                        imm.showSoftInput(v,
                                InputMethodManager.SHOW_IMPLICIT);
                    }
                }
            }, 500);
        }
    }

    private void enableHistoryTyping() {
        if (targetMode != Mode.HISTORY) return;
        setFocusable(true);
        showKeyboard(input);
    }

    /** v3.1: ONLY one long slim oval chat box tight above the
     *  keyboard; pill contracted, everything else unchanged.
     *  No menu/chips above or inside the oval (user: 只加一个聊天框). */
    private void createBarWindow() {
        barRoot = new LinearLayout(this);
        barRoot.setOrientation(LinearLayout.VERTICAL);

        // The oval itself: dark glass, full radius, hairline border,
        // single soft shadow, no border. Input + plain mic + blue send.
        LinearLayout oval = new LinearLayout(this);
        oval.setOrientation(LinearLayout.HORIZONTAL);
        oval.setGravity(Gravity.CENTER_VERTICAL);
        oval.setPadding(dp(4), 0, dp(5), 0);
        GradientDrawable ovalBg = rounded(GLASS, dp(19)); // C: ~19dp radius, no border
        oval.setBackground(ovalBg);
        oval.setElevation(dp(6)); // single soft shadow
        barInput = new EditText(this);
        barInput.setHint("问帅哥…");
        barInput.setHintTextColor(0xFF8FA3B8); // soft blue-gray
        barInput.setTextColor(TEXT_MAIN); // white on dark: typed text visible
        barInput.setTextSize(16);
        barInput.setMinHeight(dp(BAR_H_DP));
        barInput.setHighlightColor(0x66B5533C);
        barInput.setSingleLine(true);
        barInput.setPadding(dp(14), 0, dp(6), 0);
        barInput.setBackground(null);
        barInput.setImeOptions(android.view.inputmethod.EditorInfo.IME_ACTION_SEND);
        barInput.setOnKeyListener(new View.OnKeyListener() {
            @Override public boolean onKey(View v, int code, KeyEvent e) {
                if (code == KeyEvent.KEYCODE_BACK
                        && e.getAction() == KeyEvent.ACTION_UP) {
                    hideInputBar(true);
                    return true;
                }
                return false;
            }
        });
        barInput.setOnTouchListener(new View.OnTouchListener() {
            @Override public boolean onTouch(View v, MotionEvent e) {
                // Keyboard swiped down: oval stays anchored, tapping
                // it brings the keyboard back below it.
                if (e.getAction() == MotionEvent.ACTION_UP) showKeyboard(barInput);
                return false;
            }
        });
        barInput.setOnEditorActionListener(new TextView.OnEditorActionListener() {
            @Override public boolean onEditorAction(TextView v, int actionId,
                    KeyEvent event) {
                sendFromBar();
                return true;
            }
        });
        oval.addView(barInput, new LinearLayout.LayoutParams(
                0, LinearLayout.LayoutParams.MATCH_PARENT, 1f));
        TextView mic = roundBtn("🎤", 0x00000000); // C: plain icon, no circle bg
        mic.setTextColor(0xFFC7D2DE);
        mic.setTextSize(14);
        TextView send = roundBtn("➤", SEND_BLUE); // C: blue send circle
        send.setTextSize(14);
        LinearLayout.LayoutParams b1 = new LinearLayout.LayoutParams(dp(34), dp(34));
        b1.setMargins(dp(2), 0, 0, 0);
        oval.addView(mic, b1);
        LinearLayout.LayoutParams b2 = new LinearLayout.LayoutParams(dp(34), dp(34));
        b2.setMargins(dp(4), 0, 0, 0);
        oval.addView(send, b2);
        pressEffect(mic); pressEffect(send);
        mic.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) {
                hideInputBar(true);
                startVoiceInput();
            }
        });
        send.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { sendFromBar(); }
        });
        barRoot.addView(oval, new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, dp(BAR_H_DP)));

        barParams = new WindowManager.LayoutParams(screenW() - dp(24),
                WindowManager.LayoutParams.WRAP_CONTENT, overlayType(),
                WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL
                        | WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN,
                PixelFormat.TRANSLUCENT);
        barParams.gravity = Gravity.BOTTOM | Gravity.START;
        barParams.x = dp(12);
        barParams.y = barAnchorY(); // fixed above keyboard, see I19
        // ADJUST_NOTHING: the system must not resize/pan this window
        // for the IME; position is the fixed 41% anchor only.
        barParams.softInputMode = WindowManager.LayoutParams.SOFT_INPUT_ADJUST_NOTHING
                | WindowManager.LayoutParams.SOFT_INPUT_STATE_VISIBLE;
    }

    private void sendFromBar() {
        String q = barInput.getText().toString().trim();
        if (q.isEmpty()) return;
        barInput.setText("");
        submitQuestion(q);
    }

    /** Fixed oval anchor: bottom margin = 41% of screen height,
     *  just above the keyboard top (~39% from bottom). No IME
     *  insets involved, so nothing can drag it behind the keys. */
    private int barAnchorY() {
        return Math.round(getResources().getDisplayMetrics().heightPixels
                * BAR_BOTTOM_FRACTION);
    }

    void showInputBar() {
        if (blockedNow || !windowShown || barRoot == null) return;
        barParams.y = barAnchorY();
        if (barShown) { safeUpdate(barRoot, barParams); showKeyboard(barInput); return; }
        barShown = safeAdd(barRoot, barParams);
        if (!barShown) return;
        barRoot.setAlpha(0f);
        barRoot.setTranslationY(dp(24));
        barRoot.animate().alpha(1f).translationY(0).setDuration(320)
                .setInterpolator(spring(0.9f))
                .withEndAction(new Runnable() {
                    @Override public void run() {
                        if (barShown) {
                            barRoot.setAlpha(1f);
                            barRoot.setTranslationY(0);
                        }
                    }
                }).start();
        handler.removeCallbacks(barWatchdog);
        handler.postDelayed(barWatchdog, 700);
        updatePillLabel();
        showKeyboard(barInput);
    }

    void hideInputBar(boolean hideKb) {
        handler.removeCallbacks(barWatchdog);
        if (!barShown && (barRoot == null || barRoot.getParent() == null)) return;
        barShown = false;
        if (hideKb) hideKeyboard(barInput);
        safeRemove(barRoot);
        updatePillLabel();
    }

    /** Cloud reply card: bubbles connector + card, own window under pill. */
    private void createCardWindow() {
        cardRoot = new RootLayout(this); // BACK dismisses card
        cardBg = new CloudBg();
        cardRoot.setBackground(cardBg);
        cardRoot.setElevation(dp(12));
        cardRoot.setOutlineProvider(new ViewOutlineProvider() {
            @Override public void getOutline(View v, Outline o) {
                o.setRoundRect(0, dp(BUBBLE_ZONE_DP), v.getWidth(),
                        v.getHeight(), dp(28));
            }
        });
        cardInner = new LinearLayout(this);
        cardInner.setOrientation(LinearLayout.VERTICAL);
        cardInner.setPadding(dp(16), dp(BUBBLE_ZONE_DP + 12), dp(16), dp(14));
        cardRoot.addView(cardInner, new FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.MATCH_PARENT,
                FrameLayout.LayoutParams.MATCH_PARENT));

        LinearLayout head = new LinearLayout(this);
        head.setOrientation(LinearLayout.HORIZONTAL);
        head.setGravity(Gravity.CENTER_VERTICAL);
        cardAvatar = spriteAvatar();
        head.addView(cardAvatar, new LinearLayout.LayoutParams(dp(34), dp(AVATAR_H_DP)));
        LinearLayout tt = new LinearLayout(this);
        tt.setOrientation(LinearLayout.VERTICAL);
        tt.setPadding(dp(10), 0, 0, 0);
        TextView nm = new TextView(this);
        nm.setText("帅哥");
        nm.setTextSize(15);
        nm.setTextColor(TEXT_MAIN);
        nm.setTypeface(nm.getTypeface(), android.graphics.Typeface.BOLD);
        cardStateText = new TextView(this);
        cardStateText.setText("刚刚");
        cardStateText.setTextSize(12);
        cardStateText.setTextColor(TEXT_SUB);
        tt.addView(nm);
        tt.addView(cardStateText);
        head.addView(tt, new LinearLayout.LayoutParams(
                0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f));
        head.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { openHistory(); }
        });
        cardInner.addView(head, new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, dp(48)));

        replyScroll = new ScrollView(this);
        replyView = new TextView(this);
        replyView.setTextSize(15);
        replyView.setTextColor(TEXT_MAIN);
        replyView.setLineSpacing(0, 1.15f);
        replyScroll.addView(replyView);
        cardInner.addView(replyScroll, new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, 0, 1f));

        answerActions = new LinearLayout(this);
        answerActions.setOrientation(LinearLayout.HORIZONTAL);
        answerActions.setPadding(0, dp(8), 0, 0);
        TextView followChip = chip("追问");
        TextView contextChip = chip("📌 全部");
        TextView dismissChip = chip("收起");
        for (TextView c : new TextView[]{followChip, contextChip, dismissChip}) {
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                    0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f);
            lp.setMargins(dp(3), 0, dp(3), 0);
            answerActions.addView(c, lp);
            pressEffect(c);
        }
        followChip.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) {
                handler.removeCallbacks(autoDismiss);
                stopCountdown();
                if (revealAnim != null) { revealAnim.cancel(); revealAnim = null; }
                if (tts != null) tts.stop();
                dismissAnswer();
                handler.postDelayed(new Runnable() {
                    @Override public void run() { showInputBar(); }
                }, 460);
            }
        });
        contextChip.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { openHistory(); }
        });
        dismissChip.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { dismissAnswer(); }
        });
        cardInner.addView(answerActions, new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, dp(42)));

        countdownBar = new View(this);
        countdownBar.setBackground(rounded(0xFFE8A87C, dp(2)));
        countdownBar.setVisibility(View.GONE);
        LinearLayout.LayoutParams cdLp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, dp(3));
        cdLp.setMargins(dp(6), dp(8), dp(6), 0);
        cardInner.addView(countdownBar, cdLp);

        cardRoot.setOnTouchListener(new CardTouch());
        cardParams = new WindowManager.LayoutParams(screenW() - dp(28), dp(120),
                overlayType(),
                WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL
                        | WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN,
                PixelFormat.TRANSLUCENT);
        cardParams.gravity = Gravity.TOP | Gravity.START;
        cardParams.y = dp(PILL_Y_DP + PILL_VISUAL_TOP_DP + PILL_VISUAL_H_DP - 2);
        cardParams.softInputMode =
                WindowManager.LayoutParams.SOFT_INPUT_STATE_HIDDEN;
    }

    /** p: 0 bubbles only -> 1 full card. Bubbles pop first, card grows
     *  fluidly from the second bubble, origin top-center. */
    private void applyCardP(float p) {
        cardShowP = p;
        float b1 = popScale(clamp01(p / 0.30f));
        float b2 = popScale(clamp01((p - 0.16f) / 0.30f));
        float cp = clamp01((p - 0.32f) / 0.68f);
        float g = spring(0.85f).getInterpolation(cp); // may overshoot
        int fullW = screenW() - dp(28);
        int w = Math.round(fullW * (0.42f + 0.58f * g));
        int h = Math.round(dp(BUBBLE_ZONE_DP + 64)
                + (cardFullH - dp(BUBBLE_ZONE_DP + 64)) * g);
        cardParams.width = w;
        cardParams.height = h;
        cardParams.x = (screenW() - w) / 2;
        cardBg.setScales(b1, b2, clamp01(cp * 1.6f));
        cardInner.setAlpha(clamp01((cp - 0.15f) / 0.55f));
        cardInner.setTranslationY(dp(14) * (1f - clamp01(cp)));
        if (cardShown) {
            try { wm.updateViewLayout(cardRoot, cardParams); }
            catch (Exception ignored) {}
        }
        cardRoot.invalidateOutline();
    }

    private float popScale(float t) {
        if (t <= 0f) return 0f;
        return spring(1.8f).getInterpolation(t);
    }

    private void animateCard(final float from, final float to, long dur,
            final Runnable done) {
        if (cardAnim != null) cardAnim.cancel();
        cardAnim = ValueAnimator.ofFloat(from, to);
        cardAnim.setDuration(dur);
        cardAnim.setInterpolator(new AccelerateDecelerateInterpolator());
        cardAnim.addUpdateListener(new ValueAnimator.AnimatorUpdateListener() {
            @Override public void onAnimationUpdate(ValueAnimator a) {
                applyCardP((Float) a.getAnimatedValue());
            }
        });
        cardAnim.addListener(new AnimatorListenerAdapter() {
            @Override public void onAnimationEnd(Animator a) {
                cardAnim = null;
                if (done != null) done.run();
            }
            @Override public void onAnimationCancel(Animator a) { cardAnim = null; }
        });
        cardAnim.start();
    }

    void hideCardInstant() {
        handler.removeCallbacks(autoDismiss);
        stopCountdown();
        if (revealAnim != null) { revealAnim.cancel(); revealAnim = null; }
        if (cardAnim != null) { cardAnim.cancel(); cardAnim = null; }
        if (cardShown) {
            try { wm.removeView(cardRoot); } catch (Exception ignored) {}
            cardShown = false;
        }
        cardShowP = 0f;
    }

    /** Tiny question bubble under the pill, brief. */
    private void createQuestionWindow() {
        questionView = new TextView(this);
        questionView.setTextSize(14);
        questionView.setTextColor(Color.WHITE);
        questionView.setMaxLines(2);
        questionView.setPadding(dp(14), dp(9), dp(14), dp(9));
        questionView.setBackground(rounded(ACCENT, dp(20)));
        questionView.setElevation(dp(12));
        qParams = new WindowManager.LayoutParams(
                WindowManager.LayoutParams.WRAP_CONTENT,
                WindowManager.LayoutParams.WRAP_CONTENT, overlayType(),
                WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL
                        | WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE
                        | WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN,
                PixelFormat.TRANSLUCENT);
        qParams.gravity = Gravity.TOP | Gravity.CENTER_HORIZONTAL;
        qParams.y = dp(PILL_Y_DP + PILL_VISUAL_TOP_DP + PILL_VISUAL_H_DP + 10);
    }

    private void showQuestionBubble(String q) {
        if (blockedNow || questionView == null) return;
        hideQuestionBubble();
        questionView.setText("你：" + q);
        questionView.setMaxWidth((int) (screenW() * 0.82f));
        safeAdd(questionView, qParams);
        qShown = true;
        questionView.setAlpha(0f);
        questionView.setScaleX(0.7f);
        questionView.setScaleY(0.7f);
        questionView.animate().alpha(1f).scaleX(1f).scaleY(1f)
                .setDuration(300).setInterpolator(spring(1.5f)).start();
    }

    void hideQuestionBubble() {
        if (!qShown) return;
        qShown = false;
        questionView.animate().cancel();
        try { wm.removeView(questionView); } catch (Exception ignored) {}
    }


    // ---------- Phase-2 代操作: confirm card + execution ----------
    // User approved building it 2026-12-22 ("先别着急操作"): switch
    // default OFF, plan shown in plain Chinese, NOTHING moves until
    // 执行 is tapped. Blocklist re-checked before every step.


    private void createMiniWindow() {
        miniRoot = new LinearLayout(this);
        miniRoot.setOrientation(LinearLayout.VERTICAL);
        // Rainbow border (explicitly requested here for distinction):
        // gradient frame + dark inner body.
        GradientDrawable rainbow = new GradientDrawable(
                GradientDrawable.Orientation.LEFT_RIGHT,
                new int[]{0xFFFF4D4D, 0xFFFF9F2E, 0xFFFFE14D,
                        0xFF4DDB6B, 0xFF4DA3FF, 0xFFB44DFF});
        rainbow.setCornerRadius(dp(16));
        miniRoot.setBackground(rainbow);
        miniRoot.setPadding(dp(3), dp(3), dp(3), dp(3));
        miniRoot.setElevation(dp(12));

        miniBody = new LinearLayout(this);
        miniBody.setOrientation(LinearLayout.VERTICAL);
        miniBody.setBackground(rounded(GLASS, dp(13)));
        miniBody.setPadding(dp(6), dp(6), dp(6), dp(6));
        miniThumb = new MiniPreviewView(this);
        miniThumb.setScaleType(ImageView.ScaleType.FIT_CENTER);
        miniThumb.setBackground(rounded(0xFF101014, dp(8)));
        miniBody.addView(miniThumb, new LinearLayout.LayoutParams(
                dp(108), dp(192)));
        miniStatus = new TextView(this);
        miniStatus.setTextSize(11);
        miniStatus.setTextColor(TEXT_MAIN);
        miniStatus.setMaxLines(3);
        miniStatus.setPadding(0, dp(5), 0, dp(5));
        miniStatus.setText("准备操作…");
        miniBody.addView(miniStatus, new LinearLayout.LayoutParams(
                dp(108), LinearLayout.LayoutParams.WRAP_CONTENT));
        TextView stop = chip("停止 agent");
        stop.setTextColor(0xFFFFFFFF);
        stop.setTextSize(12);
        stop.setBackground(rounded(0xFFE53935, dp(12)));
        pressEffect(stop);
        stop.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) {
                abortPlan();
                deliverAnswer("已停止操作。", false);
            }
        });
        miniBody.addView(stop, new LinearLayout.LayoutParams(
                dp(108), LinearLayout.LayoutParams.WRAP_CONTENT));
        miniRoot.addView(miniBody);

        // Collapsed edge tab: slim rainbow sliver, tap to expand.
        miniTab = new TextView(this);
        miniTab.setText("帅");
        miniTab.setTextSize(12);
        miniTab.setTextColor(0xFFFFFFFF);
        miniTab.setGravity(Gravity.CENTER);
        miniTab.setVisibility(View.GONE);
        miniRoot.addView(miniTab, new LinearLayout.LayoutParams(
                dp(22), dp(64)));

        miniRoot.setOnTouchListener(new View.OnTouchListener() {
            @Override public boolean onTouch(View v, MotionEvent e) {
                switch (e.getAction()) {
                    case MotionEvent.ACTION_DOWN:
                        miniDragX = e.getRawX();
                        miniDragY = e.getRawY();
                        miniStartX = miniParams.x;
                        miniStartY = miniParams.y;
                        miniMoved = false;
                        return true;
                    case MotionEvent.ACTION_MOVE: {
                        int dx = Math.round(e.getRawX() - miniDragX);
                        int dy = Math.round(e.getRawY() - miniDragY);
                        if (Math.abs(dx) + Math.abs(dy) > dp(8)) {
                            miniMoved = true;
                        }
                        if (miniMoved && !miniCollapsed) {
                            miniParams.x = clampMiniX(miniStartX + dx);
                            miniParams.y = clampMiniY(miniStartY + dy);
                            safeUpdate(miniRoot, miniParams);
                        }
                        return true;
                    }
                    case MotionEvent.ACTION_UP:
                        if (!miniMoved) {
                            if (miniCollapsed) expandMini();
                            return true;
                        }
                        if (!miniCollapsed) snapMiniToEdge();
                        return true;
                    default:
                        return false;
                }
            }
        });

        miniParams = new WindowManager.LayoutParams(
                WindowManager.LayoutParams.WRAP_CONTENT,
                WindowManager.LayoutParams.WRAP_CONTENT, overlayType(),
                WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL
                        | WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE
                        | WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN,
                PixelFormat.TRANSLUCENT);
        miniParams.gravity = Gravity.TOP | Gravity.START;
        miniParams.x = dp(12);
        miniParams.y = dp(76);
    }

    private int clampMiniX(int x) {
        return Math.max(0, Math.min(screenW() - dp(60), x));
    }

    private int clampMiniY(int y) {
        int h = getResources().getDisplayMetrics().heightPixels;
        return Math.max(dp(40), Math.min(h - dp(120), y));
    }

    /** Dragged near either side edge -> collapse to slim edge tab. */
    private void snapMiniToEdge() {
        int w = miniRoot.getWidth();
        if (miniParams.x <= dp(24)) {
            collapseMini(true);
        } else if (miniParams.x + w >= screenW() - dp(24)) {
            collapseMini(false);
        }
    }

    private void collapseMini(boolean left) {
        miniCollapsed = true;
        miniLeftEdge = left;
        miniBody.setVisibility(View.GONE);
        miniTab.setVisibility(View.VISIBLE);
        miniParams.x = left ? 0 : screenW() - dp(28);
        safeUpdate(miniRoot, miniParams);
    }

    private void expandMini() {
        miniCollapsed = false;
        miniTab.setVisibility(View.GONE);
        miniBody.setVisibility(View.VISIBLE);
        miniParams.x = miniLeftEdge ? dp(12) : screenW() - dp(138);
        miniParams.y = clampMiniY(miniParams.y);
        safeUpdate(miniRoot, miniParams);
        refreshMiniThumb();
    }

    private void showMini(String status) {
        if (blockedNow || miniRoot == null) return;
        if (status != null) miniStatus.setText(status);
        if (!miniShown) {
            miniShown = safeAdd(miniRoot, miniParams);
            handler.removeCallbacks(miniRefresh);
            handler.post(miniRefresh);
        }
        refreshMiniThumb();
    }

    void hideMini() {
        handler.removeCallbacks(miniRefresh);
        if (!miniShown) return;
        miniShown = false;
        safeRemove(miniRoot);
    }

    private void refreshMiniThumb() {
        if (miniThumb == null) return;
        byte[] jpeg = CaptureService.latestJpeg();
        if (jpeg == null || jpeg.length == 0) {
            miniThumb.setImageBitmap(null);
            if (miniStatus != null && !executingPlan && pendingPlan == null) {
                miniStatus.setText("未开看屏，预览无画面（操作仍需确认）");
            }
            return;
        }
        try {
            android.graphics.Bitmap bmp = BitmapFactory.decodeByteArray(
                    jpeg, 0, jpeg.length);
            if (bmp != null) miniThumb.setImageBitmap(bmp);
        } catch (Exception ignored) {}
    }

    /** Voice/text trigger phrases, both input paths equal. */
    static boolean isControlTrigger(String q) {
        if (q == null) return false;
        String[] keys = {"操控后台", "后台操作", "帮我完成", "替我操作", "帮我操作",
                "你来操作", "操控手机", "替我点", "帮我点", "直接操作",
                "帮我打开", "帮我搜", "帮我关", "替我按", "帮我按",
                "帮我滑", "帮我输", "替我完成", "给我操作"};
        for (String k : keys) if (q.contains(k)) return true;
        return false;
    }

    private void createConfirmWindow() {
        confirmRoot = new LinearLayout(this);
        confirmRoot.setOrientation(LinearLayout.VERTICAL);
        confirmRoot.setPadding(dp(16), dp(14), dp(16), dp(14));
        confirmRoot.setBackground(rounded(GLASS, dp(24)));
        confirmRoot.setElevation(dp(12));
        TextView title = new TextView(this);
        title.setText("帅哥想这样操作，你确认吗？");
        title.setTextSize(15);
        title.setTextColor(TEXT_MAIN);
        title.setTypeface(title.getTypeface(), android.graphics.Typeface.BOLD);
        confirmRoot.addView(title);
        confirmText = new TextView(this);
        confirmText.setTextSize(14);
        confirmText.setTextColor(TEXT_SUB);
        confirmText.setLineSpacing(0, 1.25f);
        confirmText.setPadding(0, dp(8), 0, dp(10));
        confirmRoot.addView(confirmText);
        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.HORIZONTAL);
        TextView cancel = chip("取消");
        TextView go = chip("执行");
        go.setTextColor(0xFFFFFFFF);
        go.setBackground(rounded(SEND_BLUE, dp(14)));
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f);
        lp.setMargins(dp(3), 0, dp(3), 0);
        row.addView(cancel, lp);
        LinearLayout.LayoutParams lp2 = new LinearLayout.LayoutParams(
                0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f);
        lp2.setMargins(dp(3), 0, dp(3), 0);
        row.addView(go, lp2);
        pressEffect(cancel);
        pressEffect(go);
        cancel.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) {
                pendingPlan = null;
                pendingPlanMore = false;
                if (miniThumb != null) miniThumb.setPreview(null, -1);
                hideConfirmCard();
                hideMini();
                deliverAnswer("好，不操作了。", false);
            }
        });
        go.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) {
                List<ControlService.Step> plan = pendingPlan;
                pendingPlan = null;
                hideConfirmCard();
                if (plan != null) executePlan(plan, 0);
            }
        });
        confirmRoot.addView(row);
        confirmParams = new WindowManager.LayoutParams(screenW() - dp(28),
                WindowManager.LayoutParams.WRAP_CONTENT, overlayType(),
                WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL
                        | WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE
                        | WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN,
                PixelFormat.TRANSLUCENT);
        confirmParams.gravity = Gravity.TOP | Gravity.CENTER_HORIZONTAL;
        confirmParams.y = dp(PILL_Y_DP + PILL_VISUAL_TOP_DP
                + PILL_VISUAL_H_DP + 12);
    }

    private void showConfirmCard(List<ControlService.Step> plan, String say,
                                 boolean more) {
        if (blockedNow || !windowShown || confirmRoot == null) return;
        hideCardInstant();
        hideQuestionBubble();
        pendingPlan = plan;
        pendingPlanMore = more;
        StringBuilder sb = new StringBuilder();
        if (say != null && !say.isEmpty()) sb.append(say).append("\n");
        for (int i = 0; i < plan.size(); i++) {
            sb.append(i + 1).append(". ")
                    .append(plan.get(i).describe()).append("\n");
        }
        if (more) {
            sb.append("（页面切换后可继续下一步）\n");
        }
        if (!CaptureService.isRunning()) {
            sb.append("提示：当前未开看屏，预览窗看不到点击落点。\n");
        }
        sb.append("点「执行」才开始，敏感 App 里会自动停。");
        confirmText.setText(sb.toString());
        if (!confirmShown) {
            confirmShown = safeAdd(confirmRoot, confirmParams);
        }
        if (miniThumb != null) miniThumb.setPreview(plan, -1);
        showMini("等你确认（看预览标点），点「执行」才开始");
        if (Prefs.ttsOn(this)) speak("我准备这样操作，你看确认卡和预览标点，点执行才开始。");
    }

    void hideConfirmCard() {
        if (!confirmShown) return;
        confirmShown = false;
        safeRemove(confirmRoot);
    }

    /** Abort any pending/executing plan (blocked app, destroy). */
    private void abortPlan() {
        pendingPlan = null;
        pendingPlanMore = false;
        executingPlan = false;
        if (miniThumb != null) miniThumb.setPreview(null, -1);
        hideConfirmCard();
        hideMini();
    }

    private void dodgeMiniIfBlocking(int tapX, int tapY, int rw) {
        if (!miniShown || miniCollapsed || miniRoot == null) return;
        int w = Math.max(dp(120), miniRoot.getWidth());
        int h = Math.max(dp(200), miniRoot.getHeight());
        if (tapX >= miniParams.x - dp(8) && tapX <= miniParams.x + w + dp(8)
                && tapY >= miniParams.y - dp(8) && tapY <= miniParams.y + h + dp(8)) {
            miniParams.x = (tapX < rw / 2)
                    ? Math.max(dp(12), rw - w - dp(12))
                    : dp(12);
            safeUpdate(miniRoot, miniParams);
        }
    }

    private static long stepDelayMs(String type) {
        if ("tap".equals(type)) return 900;
        if ("swipe".equals(type)) return 750;
        if ("back".equals(type) || "home".equals(type)) return 850;
        if ("type".equals(type)) return 500;
        return 150;
    }

    private String formatDoneSummary(List<ControlService.Step> plan) {
        StringBuilder sb = new StringBuilder();
        sb.append("已完成 ").append(plan.size()).append(" 步：");
        for (int i = 0; i < plan.size(); i++) {
            if (i > 0) sb.append("；");
            sb.append(i + 1).append(". ").append(plan.get(i).describe());
        }
        sb.append("。");
        if (pendingPlanMore) {
            sb.append("页面切换后如还要继续，点「追问」或再叫我操作。");
        }
        return sb.toString();
    }

    private void executePlan(final List<ControlService.Step> plan,
                             final int idx) {
        // Re-check EVERY step: switch on, not blocked, fg not sensitive.
        String fg = foregroundPackage();
        boolean fgBlocked = fg != null && !Prefs.isIgnored(fg)
                && !isImePackage(fg) && Prefs.isBlocked(this, fg);
        if (!Prefs.controlOn(this) || blockedNow || fgBlocked) {
            executingPlan = false;
            pendingPlanMore = false;
            if (miniThumb != null) miniThumb.setPreview(null, -1);
            hideMini();
            deliverAnswer("已停止操作："
                    + (fgBlocked || blockedNow
                            ? "现在是敏感 App，我不操作。"
                            : "代操作开关关着。"), true);
            return;
        }
        if (idx >= plan.size()) {
            executingPlan = false;
            final String summary = formatDoneSummary(plan);
            pendingPlanMore = false;
            if (miniThumb != null) miniThumb.setPreview(plan, plan.size());
            showMini("操作完成，刷新画面…");
            CaptureService.requestFreshFrame();
            handler.postDelayed(new Runnable() {
                @Override public void run() {
                    refreshMiniThumb();
                }
            }, 420);
            handler.postDelayed(new Runnable() {
                @Override public void run() {
                    if (miniThumb != null) miniThumb.setPreview(null, -1);
                    hideMini();
                    deliverAnswer(summary, false);
                }
            }, 900);
            return;
        }
        executingPlan = true;
        final ControlService.Step step = plan.get(idx);
        if (miniThumb != null) miniThumb.setPreview(plan, idx);
        showMini("第 " + (idx + 1) + "/" + plan.size() + " 步："
                + step.describe());
        // Never tap our own centered top pill zone (x 320..680, y < 32).
        if (("tap".equals(step.type) || "swipe".equals(step.type))
                && step.y < 32 && step.x >= 320 && step.x <= 680) {
            executingPlan = false;
            pendingPlanMore = false;
            if (miniThumb != null) miniThumb.setPreview(null, -1);
            hideMini();
            deliverAnswer("已停止：目标落在顶部药丸位置，怕误触自己，不执行。", true);
            return;
        }
        android.util.DisplayMetrics rm = realMetrics();
        int rw = rm.widthPixels, rh = rm.heightPixels;
        if (("tap".equals(step.type) || "swipe".equals(step.type)
                || ("type".equals(step.type) && step.x >= 0 && step.y >= 0))) {
            dodgeMiniIfBlocking(Math.round(step.x * rw / 1000f),
                    Math.round(step.y * rh / 1000f), rw);
        }
        ControlService.execute(this, step, rw, rh,
                new ControlService.StepCallback() {
                    @Override public void onDone(final boolean ok,
                                                 final String message) {
                        long delay = ok ? stepDelayMs(step.type) : 250;
                        handler.postDelayed(new Runnable() {
                            @Override public void run() {
                                if (!executingPlan) return; // aborted
                                if (!ok) {
                                    executingPlan = false;
                                    pendingPlanMore = false;
                                    if (miniThumb != null) miniThumb.setPreview(null, -1);
                                    hideMini();
                                    deliverAnswer("第 " + (idx + 1)
                                            + " 步没成，停下了。"
                                            + (message == null ? "" : message),
                                            true);
                                    return;
                                }
                                CaptureService.requestFreshFrame();
                                executePlan(plan, idx + 1);
                            }
                        }, delay);
                    }
                });
    }

    private void updatePillLabel() {
        if (pillLabel == null) return;
        pillLabel.setText(barShown ? "打字中"
                : state == State.LISTENING ? "在听"
                : state == State.THINKING ? "想想"
                : state == State.SPEAKING ? "说话中"
                : state == State.ERROR ? "出错了" : "帅哥");
    }

    // ---------- state + avatar animation ----------

    private void setStateText(String text) {
        if (stateText.getText().toString().equals(text)) return;
        stateText.animate().cancel();
        stateText.setAlpha(0f);
        stateText.setTranslationY(dp(4));
        stateText.setText(text);
        stateText.animate().alpha(1f).translationY(0).setDuration(200)
                .setInterpolator(spring(0.5f)).start();
    }

    private void setState(State s) {
        state = s;
        if (stateText == null) return;
        updatePillLabel();
        switch (s) {
            case IDLE:
                setStateText("帅哥在这呢");
                wave.setVisibility(View.GONE); dots.setVisibility(View.GONE);
                break;
            case WATCHING:
                setStateText("正在看屏");
                wave.setVisibility(View.GONE); dots.setVisibility(View.GONE);
                break;
            case LISTENING:
                setStateText("在听你说…");
                wave.setVisibility(View.VISIBLE); dots.setVisibility(View.GONE);
                wave.start();
                break;
            case THINKING:
                setStateText("让我看看…");
                wave.setVisibility(View.GONE); dots.setVisibility(View.VISIBLE);
                handler.removeCallbacks(dotsTick);
                handler.post(dotsTick);
                break;
            case SPEAKING:
                setStateText("帅哥说话中");
                wave.setVisibility(View.VISIBLE); dots.setVisibility(View.GONE);
                wave.start();
                break;
            case ERROR:
                setStateText("哎呀，出错了");
                wave.setVisibility(View.GONE); dots.setVisibility(View.GONE);
                container.animate().translationX(dp(6)).setDuration(50)
                        .withEndAction(new Runnable() {
                            @Override public void run() {
                                container.animate().translationX(-dp(6)).setDuration(50)
                                        .withEndAction(new Runnable() {
                                            @Override public void run() {
                                                container.animate().translationX(0)
                                                        .setDuration(50).start();
                                            }
                                        }).start();
                            }
                        }).start();
                break;
        }
        if (s != State.LISTENING && s != State.SPEAKING) wave.stop();
        if (s != State.THINKING) handler.removeCallbacks(dotsTick);
        // Contracted pill widens for waveform/dots, shrinks back when idle.
        if (mode == Mode.PILL && targetMode == Mode.PILL && !morphing) {
            float[] t = targetMetrics(Mode.PILL);
            if (Math.abs(t[2] - curW) > 1) morphTo(Mode.PILL, null);
        }
        updateDotAndChip();
    }

    private final Runnable dotsTick = new Runnable() {
        @Override public void run() {
            dotsPhase++;
            dots.setText("●●●");
            double ph = dotsPhase * 0.35;
            dots.setAlpha(0.45f + 0.55f * (float) Math.abs(Math.sin(ph)));
            dots.setTranslationY(dp(4) - dp(2) * (float) Math.abs(Math.sin(ph)));
            if (state == State.THINKING && windowShown && !blockedNow) {
                handler.postDelayed(this, 50);
            }
        }
    };

    private boolean dotShouldShow() {
        return targetMode == Mode.PILL
                && (state == State.ERROR || CaptureService.isRunning())
                && state != State.LISTENING && state != State.SPEAKING
                && state != State.THINKING;
    }

    private void updateDotAndChip() {
        boolean watching = CaptureService.isRunning();
        if (statusDot != null) {
            statusDot.setVisibility(dotShouldShow() ? View.VISIBLE : View.GONE);
            if (!morphing) statusDot.setAlpha(dotShouldShow() ? 1f : 0f);
            statusDot.setBackground(oval(
                    state == State.ERROR ? 0xFFE05555
                            : watching ? 0xFF4CD964 : 0xFF8A8A96,
                    0xFF141418, 2));
        }
        String cap = watching ? "👁 停看屏" : "👁 看屏";
        if (captureChip != null) captureChip.setText(cap);
    }

    private void refreshBaseState() {
        updateDotAndChip();
        if (state == State.LISTENING || state == State.THINKING
                || state == State.SPEAKING || asking) return;
        setState(CaptureService.isRunning() ? State.WATCHING : State.IDLE);
    }

    // ---------- v2.1 lively avatar (transform-only, state-driven) ----------
    // One frame loop computes bob/tilt/scale from current state; one-shot
    // pop (tap / answer appears) overlays squash-and-stretch. No layout
    // changes, pill size/tap target untouched. Paused when blocked/hidden
    // (stopAnimations) and on screen-off (receiver below).

    private void avatarPop() {
        avatarPopAt = System.currentTimeMillis();
        spriteOneShot = SpriteAvatar.WAKING;
        spriteOneShotUntil = avatarPopAt + 1600;
        if (avatarAnim == null && windowShown && !blockedNow) startAnimations();
    }

    private void avatarCelebrate() {
        spriteOneShot = SpriteAvatar.MILESTONE;
        spriteOneShotUntil = System.currentTimeMillis() + 2200;
        if (avatarAnim == null && windowShown && !blockedNow) startAnimations();
    }

    private void registerScreenReceiver() {
        screenReceiver = new BroadcastReceiver() {
            @Override public void onReceive(Context c, Intent i) {
                if (Intent.ACTION_SCREEN_OFF.equals(i.getAction())) {
                    stopAnimations();
                } else if (Intent.ACTION_SCREEN_ON.equals(i.getAction())
                        && !blockedNow && windowShown) {
                    startAnimations();
                }
            }
        };
        IntentFilter f = new IntentFilter();
        f.addAction(Intent.ACTION_SCREEN_OFF);
        f.addAction(Intent.ACTION_SCREEN_ON);
        registerReceiver(screenReceiver, f);
    }

    private float dpF(float v) {
        return v * getResources().getDisplayMetrics().density;
    }

    private static double sinT(long t, double periodMs) {
        return Math.sin(2 * Math.PI * t / periodMs);
    }

    /** v2.6 sprite playback: pick sheet by state, 24fps + blend.
     *  Real frames carry the life; only a whisper of bob remains. */
    private void applyAvatarFrame(long now) {
        if (avatar == null || blockedNow || !windowShown) return;
        int sheet;
        if (now < spriteOneShotUntil && spriteOneShot >= 0) {
            sheet = spriteOneShot;
        } else if (state == State.THINKING || state == State.LISTENING) {
            sheet = SpriteAvatar.WORKING; // headphones + laptop
        } else if (state == State.SPEAKING || (cardShown && !revealDone)) {
            sheet = SpriteAvatar.MAKING; // holding the glowing bubble
        } else {
            sheet = SpriteAvatar.IDLE; // breathing / blink / sway
        }
        avatar.show(sheet, now);
        if (cardAvatar != null && cardShown)
            cardAvatar.show(cardShown && !revealDone
                    ? SpriteAvatar.MILESTONE : SpriteAvatar.MAKING, now);
        float bob = dpF(0.6f) * (float) sinT(now, 2400);
        avatarWrap.setTranslationY(bob);
        contactShadow.setAlpha(0.75f - 0.2f * (float) sinT(now, 2400));
    }

    private void startAnimations() {
        if (avatarAnim != null) return;
        avatarAnim = ValueAnimator.ofFloat(0f, 1f);
        avatarAnim.setDuration(1000);
        avatarAnim.setRepeatCount(ValueAnimator.INFINITE);
        avatarAnim.addUpdateListener(new ValueAnimator.AnimatorUpdateListener() {
            @Override public void onAnimationUpdate(ValueAnimator a) {
                applyAvatarFrame(System.currentTimeMillis());
            }
        });
        avatarAnim.start();
        if (shadowPulse == null) {
            shadowPulse = ObjectAnimator.ofFloat(contactShadow, "alpha", 0.85f, 0.45f);
            shadowPulse.setDuration(1100);
            shadowPulse.setRepeatMode(ValueAnimator.REVERSE);
            shadowPulse.setRepeatCount(ValueAnimator.INFINITE);
            shadowPulse.start();
        }
    }

    private void stopAnimations() {
        if (avatarAnim != null) { avatarAnim.cancel(); avatarAnim = null; }
        if (shadowPulse != null) { shadowPulse.cancel(); shadowPulse = null; }
        if (avatarWrap != null) {
            avatarWrap.setScaleX(1f);
            avatarWrap.setScaleY(1f);
            avatarWrap.setTranslationX(0);
            avatarWrap.setTranslationY(0);
            avatarWrap.setRotation(0);
            avatarWrap.setRotationX(0);
            avatarWrap.setRotationY(0);
        }
        if (avatarWrap != null) avatarWrap.setTranslationY(0);
        if (wave != null) wave.stop();
        handler.removeCallbacks(dotsTick);
    }

    private void showError(String message) {
        setState(State.ERROR);
        deliverAnswer(message, true);
        handler.postDelayed(new Runnable() {
            @Override public void run() {
                if (state == State.ERROR) {
                    state = State.IDLE;
                    refreshBaseState();
                }
            }
        }, 2600);
    }

    // ---------- ask / voice / tts ----------

    private void ask(final String question) {
        if (asking) { toast("上一句还在想，等一下。"); return; }
        boolean wantControl = isControlTrigger(question);
        if (wantControl && !Prefs.controlOn(this)) {
            showError("代操作开关还关着（默认关）。去设置页「代操作」区打开开关，"
                    + "再启用无障碍服务，然后打字或语音说「帮我完成…」我才会拟计划，"
                    + "确认后才操作。");
            return;
        }
        if (wantControl && !ControlService.isConnected()) {
            showError("代操作开关开了，但无障碍服务还没开启。去设置页「代操作」区"
                    + "按引导打开「帅哥代操作」，再让我操作。");
            return;
        }
        String apiKey = Prefs.loadApiKey(this);
        if (apiKey == null || apiKey.isEmpty()) {
            showError("还没填 DeepSeek API Key。打开「帅哥悬浮助手」设置页，填一个单独的 Key 保存，再回来问我。");
            return;
        }
        asking = true;
        setState(State.THINKING);
        byte[] jpeg = CaptureService.latestJpeg();
        final String q;
        if (jpeg == null) {
            q = Prefs.controlOn(this)
                    ? question + "（当前未看屏，没有截图；如只需返回或回桌面可规划back/home，需要点击界面位置请不要猜坐标，用正常文字提醒先点看屏）"
                    : question + "（当前未看屏，没有截图）";
        } else {
            q = question;
        }
        DeepSeekClient.ask(apiKey, q, jpeg, new ArrayList<>(history),
                Prefs.controlOn(this),
                new DeepSeekClient.Callback() {
                    @Override public void onReply(final String text) {
                        handler.post(new Runnable() {
                            @Override public void run() {
                                asking = false;
                                if (blockedNow) return;
                                // Phase-2: a plan reply becomes a
                                // confirm card, never direct action.
                                List<ControlService.Step> plan =
                                        Prefs.controlOn(OverlayService.this)
                                                ? ControlService.parsePlan(text)
                                                : null;
                                if (plan != null) {
                                    String say = ControlService.planSay(text);
                                    boolean more = ControlService.planHasMore(text);
                                    history.add(question);
                                    history.add(say.isEmpty()
                                            ? "（拟了操作计划，等你确认）" : say);
                                    while (history.size() > 40) history.remove(0);
                                    saveHistory();
                                    if (!ControlService.isConnected()) {
                                        deliverAnswer("代操作开关开了，但无障碍服务"
                                                + "还没开启。去设置页「代操作」区按引导"
                                                + "打开，再让我操作。", true);
                                    } else {
                                        showConfirmCard(plan, say, more);
                                    }
                                    return;
                                }
                                String clean = ControlService.extractSayIfJson(text);
                                String reply = clean != null ? clean : text;
                                history.add(question);
                                history.add(reply);
                                while (history.size() > 40) history.remove(0);
                                saveHistory();
                                deliverAnswer(reply, false);
                                speak(reply);
                            }
                        });
                    }

                    @Override public void onError(final String message) {
                        handler.post(new Runnable() {
                            @Override public void run() {
                                asking = false;
                                showError(message);
                            }
                        });
                    }
                });
    }

    private void startVoiceInput() {
        if (!SpeechRecognizer.isRecognitionAvailable(this)) {
            showError("这台手机没有可用的语音识别，先打字问我。");
            return;
        }
        if (tts != null) tts.stop();
        hideInputBar(true);
        hideCardInstant();
        hideQuestionBubble();
        if (targetMode != Mode.PILL) morphTo(Mode.PILL, null);
        if (recognizer != null) {
            try { recognizer.destroy(); } catch (Exception ignored) {}
        }
        recognizer = SpeechRecognizer.createSpeechRecognizer(this);
        recognizer.setRecognitionListener(new RecognitionListener() {
            @Override public void onReadyForSpeech(Bundle p) { setState(State.LISTENING); }
            @Override public void onResults(Bundle results) {
                ArrayList<String> list = results.getStringArrayList(
                        SpeechRecognizer.RESULTS_RECOGNITION);
                if (list != null && !list.isEmpty() && !list.get(0).trim().isEmpty()) {
                    submitQuestion(list.get(0).trim());
                } else {
                    showError("没听清，再说一次。");
                }
            }
            @Override public void onError(int error) {
                showError(error == SpeechRecognizer.ERROR_INSUFFICIENT_PERMISSIONS
                        ? "麦克风权限没开，去设置页开一下。"
                        : "语音没听清（" + error + "），再试或打字。");
            }
            @Override public void onBeginningOfSpeech() {}
            @Override public void onRmsChanged(float rms) {
                if (wave != null) wave.setLevel(rms);
            }
            @Override public void onBufferReceived(byte[] b) {}
            @Override public void onEndOfSpeech() {}
            @Override public void onPartialResults(Bundle p) {}
            @Override public void onEvent(int t, Bundle p) {}
        });
        Intent i = new Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH);
        i.putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL,
                RecognizerIntent.LANGUAGE_MODEL_FREE_FORM);
        i.putExtra(RecognizerIntent.EXTRA_LANGUAGE, "zh-CN");
        i.putExtra(RecognizerIntent.EXTRA_PARTIAL_RESULTS, false);
        try {
            setState(State.LISTENING);
            recognizer.startListening(i);
        } catch (Exception e) {
            showError("语音启动失败，先打字。");
        }
    }

    private void initTts() {
        try {
            tts = new TextToSpeech(this, new TextToSpeech.OnInitListener() {
                @Override public void onInit(int status) {
                    if (status == TextToSpeech.SUCCESS) {
                        int r = tts.setLanguage(Locale.CHINA);
                        ttsReady = r != TextToSpeech.LANG_MISSING_DATA
                                && r != TextToSpeech.LANG_NOT_SUPPORTED;
                        tts.setOnUtteranceProgressListener(new UtteranceProgressListener() {
                            @Override public void onStart(String id) {
                                handler.post(new Runnable() {
                                    @Override public void run() { setState(State.SPEAKING); }
                                });
                            }
                            @Override public void onDone(String id) {
                                handler.post(new Runnable() {
                                    @Override public void run() {
                                        if (state == State.SPEAKING) {
                                            state = State.IDLE;
                                            refreshBaseState();
                                            scheduleAutoDismiss();
                                        }
                                    }
                                });
                            }
                            @Override public void onError(String id) { onDone(id); }
                        });
                    }
                }
            });
        } catch (Exception ignored) {
            ttsReady = false;
        }
    }

    private boolean speak(String text) {
        if (!Prefs.ttsOn(this) || tts == null || !ttsReady) return false;
        try {
            setState(State.SPEAKING);
            tts.speak(text, TextToSpeech.QUEUE_FLUSH, null, "shuaige-reply");
            return true;
        } catch (Exception ignored) {
            return false;
        }
    }

    // ---------- transient 流体云 flow ----------

    private void submitQuestion(final String q) {
        if (asking || pendingAsk) { toast("上一句还在想，等一下。"); return; }
        handler.removeCallbacks(autoDismiss);
        pendingAnswer = null;
        boolean hadUiOverlay = barShown || cardShown || targetMode == Mode.HISTORY;
        hideInputBar(true);          // keyboard + bar gone, pill contracted
        hideCardInstant();
        if (targetMode != Mode.PILL) morphTo(Mode.PILL, null);
        // If our own input bar / keyboard was covering the screen while
        // capturing, wait briefly for IME dismissal + a clean frame first.
        if (CaptureService.isRunning() && hadUiOverlay) {
            pendingAsk = true;
            setState(State.THINKING);
            CaptureService.requestFreshFrame();
            if (pendingAskRunnable != null) handler.removeCallbacks(pendingAskRunnable);
            pendingAskRunnable = new Runnable() {
                @Override public void run() {
                    pendingAsk = false;
                    pendingAskRunnable = null;
                    if (blockedNow) return;
                    questionShownAt = System.currentTimeMillis();
                    showQuestionBubble(q);
                    handler.removeCallbacks(questionToPill);
                    handler.postDelayed(questionToPill, 1250);
                    ask(q);
                }
            };
            handler.postDelayed(pendingAskRunnable, 380);
            return;
        }
        questionShownAt = System.currentTimeMillis();
        showQuestionBubble(q);       // tiny bubble under pill, brief
        handler.removeCallbacks(questionToPill);
        handler.postDelayed(questionToPill, 1250);
        ask(q);
    }

    /** Answer/error ready: respect minimum question-bubble time, then card. */
    private void deliverAnswer(String text, boolean isError) {
        if (blockedNow || !windowShown) return;
        long elapsed = System.currentTimeMillis() - questionShownAt;
        if (qShown && elapsed < 950) {
            pendingAnswer = text;
            pendingIsError = isError;
            return;
        }
        showAnswerCard(text, isError);
    }

    private void showAnswerCard(final String text, boolean isError) {
        pendingAnswer = null;
        hideQuestionBubble();
        hideInputBar(true);
        if (!isError && state == State.THINKING) {
            state = CaptureService.isRunning() ? State.WATCHING : State.IDLE;
            wave.setVisibility(View.GONE);
            dots.setVisibility(View.GONE);
            handler.removeCallbacks(dotsTick);
            updatePillLabel();
        }
        cardStateText.setText(isError ? "出错了" : "刚刚");
        handler.removeCallbacks(questionToPill);
        handler.removeCallbacks(autoDismiss);
        stopCountdown();
        replyView.setText(text); // full length first: card height target
        int sh = getResources().getDisplayMetrics().heightPixels;
        cardFullH = Math.min((int) (sh * 0.58f),
                dp(BUBBLE_ZONE_DP + 170) + Math.min(dp(160), text.length() * dp(1) / 2));
        if (!cardShown) {
            safeAdd(cardRoot, cardParams);
            cardShown = true;
        }
        applyCardP(0f);
        avatarCelebrate(); // star-holding pop as the answer appears
        // 小云朵 pop, then card grows fluidly from second bubble.
        animateCard(0f, 1f, 780, new Runnable() {
            @Override public void run() {
                if (cardShown) startFluidReveal(text);
            }
        });
        replyScroll.post(new Runnable() {
            @Override public void run() { replyScroll.scrollTo(0, 0); }
        });
    }

    /** Fluid reply reveal: text chunks fade in over ~700ms while the
     *  card morphs open; auto-shrink countdown starts only after reveal. */
    private void startFluidReveal(final String full) {
        if (revealAnim != null) revealAnim.cancel();
        revealDone = false;
        final int len = full.length();
        long dur = Math.max(350, Math.min(900, 300 + len * 6L));
        revealAnim = ValueAnimator.ofFloat(0f, 1f);
        revealAnim.setDuration(dur);
        revealAnim.setInterpolator(new AccelerateDecelerateInterpolator());
        revealAnim.addUpdateListener(new ValueAnimator.AnimatorUpdateListener() {
            @Override public void onAnimationUpdate(ValueAnimator a) {
                float p = (Float) a.getAnimatedValue();
                int n = Math.max(0, Math.min(len, Math.round(len * p)));
                if (replyView.getText().length() != n)
                    replyView.setText(full.substring(0, n));
                replyView.setAlpha(0.35f + 0.65f * p);
                replyView.setTranslationY(dp(6) * (1f - p));
            }
        });
        revealAnim.addListener(new AnimatorListenerAdapter() {
            @Override public void onAnimationEnd(Animator a) {
                replyView.setText(full);
                replyView.setAlpha(1f);
                replyView.setTranslationY(0);
                revealDone = true;
                countdownRemainingMs = 8000;
                scheduleAutoDismiss();
            }
            @Override public void onAnimationCancel(Animator a) {
                revealDone = true;
            }
        });
        revealAnim.start();
    }

    private void stopCountdown() {
        if (countdownAnim != null) { countdownAnim.cancel(); countdownAnim = null; }
        if (countdownBar != null) countdownBar.setVisibility(View.GONE);
    }

    private void pauseCountdown() {
        handler.removeCallbacks(autoDismiss);
        if (countdownAnim != null) {
            float p = (Float) countdownAnim.getAnimatedValue();
            countdownRemainingMs = Math.max(600,
                    Math.round(countdownRemainingMs * (1f - p)));
            countdownAnim.cancel();
            countdownAnim = null;
        }
    }

    private void scheduleAutoDismiss() {
        handler.removeCallbacks(autoDismiss);
        stopCountdown();
        if (cardShown && state != State.SPEAKING
                && !cardTouched && revealDone) {
            final long ms = countdownRemainingMs;
            countdownBar.setVisibility(View.VISIBLE);
            countdownBar.setPivotX(0);
            countdownBar.setScaleX(1f);
            countdownAnim = ValueAnimator.ofFloat(0f, 1f);
            countdownAnim.setDuration(ms);
            countdownAnim.addUpdateListener(new ValueAnimator.AnimatorUpdateListener() {
                @Override public void onAnimationUpdate(ValueAnimator a) {
                    float p = (Float) a.getAnimatedValue();
                    countdownBar.setScaleX(Math.max(0f, 1f - p));
                    countdownBar.setAlpha(0.35f + 0.65f * (1f - p));
                }
            });
            countdownAnim.start();
            handler.postDelayed(autoDismiss, ms);
        }
    }

    /** Manual/auto shrink: reverse fluid card -> bubbles -> pill,
     *  immediate, interrupts reveal/countdown/show animation. */
    private void dismissAnswer() {
        if (!cardShown) return;
        handler.removeCallbacks(autoDismiss);
        stopCountdown();
        if (revealAnim != null) { revealAnim.cancel(); revealAnim = null; }
        if (tts != null) tts.stop();
        float from = Math.max(0.35f, cardShowP);
        animateCard(from, 0f, Math.round(460 * from), new Runnable() {
            @Override public void run() {
                if (cardShown) {
                    try { wm.removeView(cardRoot); } catch (Exception ignored) {}
                    cardShown = false;
                }
                cardShowP = 0f;
                container.setScaleX(0.94f);
                container.setScaleY(0.94f);
                container.animate().scaleX(1f).scaleY(1f).setDuration(260)
                        .setInterpolator(spring(1.6f)).start();
                refreshBaseState();
            }
        });
    }

    private final Runnable disarmClear = new Runnable() {
        @Override public void run() { resetClearChip(); }
    };

    private void resetClearChip() {
        clearArmed = false;
        if (clearChip != null) {
            clearChip.setText("🧹 清理");
            clearChip.setBackground(rounded(0xFF2E2E38, dp(14)));
        }
    }

    /** v2.7 clear THIS window's chat: displayed bubbles + model context
     *  history (in-memory list and its saved copy). Settings, API key,
     *  blocklist and TTS prefs are not touched. */
    private void clearChatHistory() {
        handler.removeCallbacks(disarmClear);
        resetClearChip();
        history.clear();
        saveHistory();
        historyList.removeAllViews();
        historyList.addView(emptyHistoryView());
    }

    private TextView emptyHistoryView() {
        TextView empty = new TextView(this);
        empty.setText("还没有对话记录。问我一句，这里就会记下来。");
        empty.setTextColor(TEXT_SUB);
        empty.setTextSize(14);
        return empty;
    }

    /** 📌 Full chat context: all turns as bubbles, input to continue. */
    private void openHistory() {
        hideInputBar(true);
        hideCardInstant();
        hideQuestionBubble();
        historyList.removeAllViews();
        if (history.isEmpty()) {
            historyList.addView(emptyHistoryView());
        } else {
            for (int i = 0; i + 1 < history.size(); i += 2) {
                historyList.addView(userBubble(history.get(i)));
                historyList.addView(assistantBubble(history.get(i + 1)));
            }
        }
        morphTo(Mode.HISTORY, null, 520);
        handler.postDelayed(new Runnable() {
            @Override public void run() {
                historyScroll.fullScroll(View.FOCUS_DOWN);
            }
        }, 560);
    }

    private View userBubble(String text) {
        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.END);
        row.setPadding(dp(48), dp(3), 0, dp(3));
        TextView b = new TextView(this);
        b.setText(text);
        b.setTextSize(14);
        b.setTextColor(Color.WHITE);
        b.setLineSpacing(0, 1.15f);
        b.setPadding(dp(12), dp(8), dp(12), dp(8));
        b.setBackground(rounded(ACCENT, dp(18)));
        row.addView(b, new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.WRAP_CONTENT,
                LinearLayout.LayoutParams.WRAP_CONTENT));
        return row;
    }

    private View assistantBubble(String text) {
        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.START | Gravity.TOP);
        row.setPadding(0, dp(3), dp(40), dp(3));
        ImageView av = fullAvatar();
        LinearLayout.LayoutParams avLp = new LinearLayout.LayoutParams(dp(24), dp(29));
        avLp.setMargins(0, dp(2), dp(6), 0);
        row.addView(av, avLp);
        TextView b = new TextView(this);
        b.setText(text);
        b.setTextSize(14);
        b.setTextColor(TEXT_MAIN);
        b.setLineSpacing(0, 1.15f);
        b.setPadding(dp(12), dp(8), dp(12), dp(8));
        b.setBackground(rounded(0xFF2E2E38, dp(18)));
        row.addView(b, new LinearLayout.LayoutParams(
                0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f));
        return row;
    }

    private void loadHistory() {
        try {
            String raw = getSharedPreferences("floating", MODE_PRIVATE)
                    .getString("history", "");
            if (raw == null || raw.isEmpty()) return;
            for (String part : raw.split("\u0001", -1)) {
                if (!part.isEmpty()) history.add(part);
            }
            while (history.size() > 40) history.remove(0);
            if (history.size() % 2 == 1) history.remove(history.size() - 1);
        } catch (Exception ignored) {}
    }

    private void saveHistory() {
        try {
            StringBuilder sb = new StringBuilder();
            for (String h : history) {
                if (sb.length() > 0) sb.append('\u0001');
                sb.append(h.replace('\u0001', ' '));
            }
            getSharedPreferences("floating", MODE_PRIVATE).edit()
                    .putString("history", sb.toString()).apply();
        } catch (Exception ignored) {}
    }

    // ---------- safety blocklist ----------

    private final Runnable blocklistPoll = new Runnable() {
        @Override public void run() {
            try {
                String fg = foregroundPackage();
                // v3.2: fg==null (nothing in foreground / events aged
                // out) means NOT blocked: always restore the pill.
                // Old code skipped fg==null and ignored packages, so
                // one stale bank event hid the pill forever.
                boolean blocked = fg != null && !Prefs.isIgnored(fg)
                        && !isImePackage(fg)
                        && Prefs.isBlocked(OverlayService.this, fg);
                if (blocked && !blockedNow) enterBlocked();
                else if (!blocked && blockedNow) exitBlocked();
                else if (!blockedNow) ensurePillAttached(); // watchdog
            } catch (Exception ignored) {}
            handler.postDelayed(this, 800);
        }
    };

    private static boolean isImePackage(String pkg) {
        if (pkg == null) return false;
        String p = pkg.toLowerCase();
        return p.contains("inputmethod") || p.contains(".input")
                || p.contains("keyboard") || p.contains("qqpinyin");
    }

    /** TRUE current foreground: replay FG/BG events; a package that
     *  moved to background no longer counts. Old code took the last
     *  MOVE_TO_FOREGROUND in 10s, so leaving a bank app still hid
     *  the pill, then events aged out and it never came back. */
    private String foregroundPackage() {
        UsageStatsManager usm =
                (UsageStatsManager) getSystemService(USAGE_STATS_SERVICE);
        if (usm == null) return null;
        long now = System.currentTimeMillis();
        UsageEvents events = usm.queryEvents(now - 60000, now);
        UsageEvents.Event event = new UsageEvents.Event();
        String fg = null;
        while (events.hasNextEvent()) {
            events.getNextEvent(event);
            int t = event.getEventType();
            if (t == UsageEvents.Event.MOVE_TO_FOREGROUND) {
                fg = event.getPackageName();
            } else if (t == UsageEvents.Event.MOVE_TO_BACKGROUND
                    && event.getPackageName() != null
                    && event.getPackageName().equals(fg)) {
                fg = null;
            }
        }
        return fg;
    }

    private void enterBlocked() {
        blockedNow = true;
        pendingAsk = false;
        if (pendingAskRunnable != null) {
            handler.removeCallbacks(pendingAskRunnable);
            pendingAskRunnable = null;
        }
        handler.removeCallbacks(autoDismiss);
        handler.removeCallbacks(questionToPill);
        pendingAnswer = null;
        cancelAllAnims();               // instant hide, no animation
        stopAnimations();
        hideInputBar(true);
        hideCardInstant();
        hideQuestionBubble();
        abortPlan(); // sensitive app: plan dies instantly, never operates
        hideKeyboard(input);
        safeRemove(container);
        windowShown = false;
        mode = Mode.PILL;
        targetMode = Mode.PILL;
        stopCapture();
        CaptureService.discardFrame();
        if (tts != null) tts.stop();
        if (recognizer != null) {
            try { recognizer.cancel(); } catch (Exception ignored) {}
        }
        state = State.IDLE;
    }

    private void exitBlocked() {
        blockedNow = false;
        // Top pill returns; capture does NOT auto-restart.
        setBoundsInstant(Mode.PILL);
        windowShown = safeAdd(container, params);
        applyGestureExclusion();
        refreshBaseState();
        startAnimations();
    }

    private void stopCapture() {
        Intent i = new Intent(this, CaptureService.class)
                .setAction(CaptureService.ACTION_STOP);
        startService(i);
        handler.postDelayed(new Runnable() {
            @Override public void run() { refreshBaseState(); }
        }, 400);
    }

    private void stopEverything() {
        stopCapture();
        stopSelf();
    }

    private void toast(String msg) {
        Toast.makeText(this, msg, Toast.LENGTH_SHORT).show();
    }

    @Override public void onDestroy() {
        if (screenReceiver != null) {
            try { unregisterReceiver(screenReceiver); } catch (Exception ignored) {}
            screenReceiver = null;
        }
        pendingAsk = false;
        if (pendingAskRunnable != null) {
            handler.removeCallbacks(pendingAskRunnable);
            pendingAskRunnable = null;
        }
        handler.removeCallbacks(blocklistPoll);
        handler.removeCallbacks(autoDismiss);
        handler.removeCallbacks(questionToPill);
        cancelAllAnims();
        stopAnimations();
        hideInputBar(true);
        hideCardInstant();
        hideQuestionBubble();
        abortPlan();
        try { if (windowShown) wm.removeView(container); } catch (Exception ignored) {}
        windowShown = false;
        try { if (recognizer != null) recognizer.destroy(); } catch (Exception ignored) {}
        try {
            if (tts != null) { tts.stop(); tts.shutdown(); }
        } catch (Exception ignored) {}
        instance = null;
        super.onDestroy();
    }

    /** BACK: history card collapses to pill; pill NOT_FOCUSABLE so BACK
     *  goes to underlying app. Card/bar windows handle their own BACK. */
    /** Container background: rounded rect only as tall as visualH, so the
     *  pill window can be taller (touch extension) than the drawn pill. */

    /** Frame-sequence player for sprite sheets (10 cols x 128x160 cells,
     *  120 frames at 24fps v2.6, generated by make_sprites.py from the
     *  real animated avatar videos). Inter-frame blend + 160ms sheet
     *  crossfade; driven by vsync ValueAnimator. */
    private static class SpriteAvatar extends View {
        static final int IDLE = 0, WORKING = 1, WAKING = 2, MAKING = 3,
                MILESTONE = 4;
        private static final int[] RES = {R.drawable.sprite_idle,
                R.drawable.sprite_working, R.drawable.sprite_waking,
                R.drawable.sprite_making, R.drawable.sprite_milestone};
        private static Bitmap[] sheets; // decoded once, shared
        private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG
                | Paint.FILTER_BITMAP_FLAG);
        private final Rect src = new Rect();
        private final RectF dst = new RectF();
        private int sheet = IDLE, prevSheet = -1, frame = -1;
        private long sheetSince, prevFrameAt;

        SpriteAvatar(Context c) {
            super(c);
            if (sheets == null) {
                sheets = new Bitmap[RES.length];
                BitmapFactory.Options o = new BitmapFactory.Options();
                o.inScaled = false;
                for (int i = 0; i < RES.length; i++)
                    sheets[i] = BitmapFactory.decodeResource(
                            c.getResources(), RES[i], o);
            }
        }

        void show(int s, long now) {
            if (s != sheet) {
                prevSheet = sheet; prevFrameAt = frameTime(now);
                sheet = s; sheetSince = now; frame = -1;
            }
            int f = (int) (((now - sheetSince) * 24 / 1000) % 120);
            frame = f;
            invalidate(); // every vsync: inter-frame blend needs it
        }

        private long frameTime(long now) { return now; }

        private void drawFrame(Canvas c, int sh, int f, int alpha) {
            Bitmap b = sheets[sh];
            if (b == null) return;
            int cw = b.getWidth() / 10, ch = b.getHeight() / 12;
            src.set((f % 10) * cw, (f / 10) * ch,
                    (f % 10 + 1) * cw, (f / 10 + 1) * ch);
            float scale = Math.min((float) getWidth() / cw,
                    (float) getHeight() / ch);
            float w = cw * scale, h = ch * scale;
            dst.set((getWidth() - w) / 2f, getHeight() - h,
                    (getWidth() + w) / 2f, getHeight());
            paint.setAlpha(alpha);
            c.drawBitmap(b, src, dst, paint);
        }

        @Override protected void onDraw(Canvas c) {
            long now = System.currentTimeMillis();
            long age = now - sheetSince;
            if (prevSheet >= 0 && age < 160) {
                int pf = (int) ((prevFrameAt * 24 / 1000) % 120);
                drawFrame(c, prevSheet, pf, 255);
                drawFrame(c, sheet, Math.max(0, frame),
                        (int) (255 * age / 160));
            } else {
                prevSheet = -1;
                // inter-frame blend: fade toward next frame by sub-frame
                // progress so 24fps reads silky on 60/120Hz screens
                float pos = (age * 24f / 1000f) % 120f;
                int f0 = (int) pos, f1 = (f0 + 1) % 120;
                int blend = (int) (255 * (pos - f0));
                drawFrame(c, sheet, f0, 255);
                if (blend > 8) drawFrame(c, sheet, f1, blend);
            }
        }
    }

    private static class FluidBg extends Drawable {
        private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private float radius;
        private float visualH = -1;
        private float visualTop = 0;
        FluidBg(int color, float radius) { paint.setColor(color); this.radius = radius; }
        void setRadius(float r) { radius = r; invalidateSelf(); }
        void setVisualHeight(float h) { visualH = h; invalidateSelf(); }
        void setVisualTop(float t) { visualTop = t; invalidateSelf(); }
        @Override public void draw(Canvas c) {
            Rect b = getBounds();
            float h = visualH > 0 ? Math.min(visualH, b.height()) : b.height();
            c.drawRoundRect(new RectF(b.left, b.top + visualTop, b.right,
                    b.top + visualTop + h),
                    radius, radius, paint);
        }
        @Override public void setAlpha(int a) { paint.setAlpha(a); }
        @Override public void setColorFilter(android.graphics.ColorFilter f) {
            paint.setColorFilter(f);
        }
        @Override public int getOpacity() { return PixelFormat.TRANSLUCENT; }
    }

    /** Cloud connector: two small bubbles under pill + reply card below,
     *  one glass shape. Scales driven by applyCardP. */
    private class CloudBg extends Drawable {
        private final Paint bubblePaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint cardPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private float b1, b2, cardAlpha;
        CloudBg() {
            bubblePaint.setColor(GLASS);
            cardPaint.setColor(GLASS);
        }
        void setScales(float s1, float s2, float a) {
            b1 = s1; b2 = s2; cardAlpha = a; invalidateSelf();
        }
        @Override public void draw(Canvas c) {
            Rect b = getBounds();
            float cx = b.exactCenterX();
            if (b1 > 0.01f) c.drawCircle(cx - dp(17), dp(13), dp(7) * b1, bubblePaint);
            if (b2 > 0.01f) c.drawCircle(cx - dp(2), dp(33), dp(11) * b2, bubblePaint);
            if (cardAlpha > 0.01f) {
                cardPaint.setAlpha(Math.round(242 * cardAlpha));
                c.drawRoundRect(new RectF(b.left, dp(BUBBLE_ZONE_DP),
                        b.right, b.bottom), dp(28), dp(28), cardPaint);
            }
        }
        @Override public void setAlpha(int a) {
            bubblePaint.setAlpha(a);
        }
        @Override public void setColorFilter(android.graphics.ColorFilter f) {
            bubblePaint.setColorFilter(f);
            cardPaint.setColorFilter(f);
        }
        @Override public int getOpacity() { return PixelFormat.TRANSLUCENT; }
    }

    private class RootLayout extends FrameLayout {
        RootLayout(android.content.Context c) { super(c); }

        @Override public boolean dispatchKeyEvent(KeyEvent event) {
            if (event.getKeyCode() == KeyEvent.KEYCODE_BACK) {
                if (event.getAction() == KeyEvent.ACTION_UP) {
                    if (this == cardRoot) dismissAnswer();
                    else if (targetMode == Mode.HISTORY) morphTo(Mode.PILL, null);
                }
                return true;
            }
            return super.dispatchKeyEvent(event);
        }
    }

    /** Animated waveform bars for listening/speaking. */
    private class WaveView extends View {
        private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private boolean running;
        private float level = 0.5f;
        private float targetLevel = 0.5f;
        private long t0;
        private final Runnable tick = new Runnable() {
            public void run() {
                level += (targetLevel - level) * 0.18f;
                invalidate();
                if (running) handler.postDelayed(this, 16);
            }
        };

        WaveView(android.content.Context c) {
            super(c);
            paint.setColor(0xFFE8A87C);
            paint.setStyle(Paint.Style.FILL);
        }

        void start() {
            if (running) return;
            running = true;
            t0 = System.currentTimeMillis();
            handler.post(tick);
        }

        void stop() {
            running = false;
            handler.removeCallbacks(tick);
        }

        void setLevel(float rms) {
            targetLevel = Math.max(0.15f, Math.min(1f, (rms + 2f) / 12f));
        }

        @Override protected void onDraw(Canvas canvas) {
            super.onDraw(canvas);
            int bars = 5;
            float w = getWidth(), h = getHeight();
            float bw = w / (bars * 2f);
            long t = System.currentTimeMillis() - t0;
            for (int i = 0; i < bars; i++) {
                double phase = t / 220.0 + i * 0.9;
                float amp = (float) (0.35 + 0.65 * Math.abs(Math.sin(phase))) * level;
                float bh = Math.max(dp(3), h * amp);
                float x = bw * (i * 2 + 0.5f);
                RectF r = new RectF(x, (h - bh) / 2, x + bw, (h + bh) / 2);
                canvas.drawRoundRect(r, bw / 2, bw / 2, paint);
            }
        }
    }

    /** Thumbnail view for rainbow mini window with step target overlays. */
    private class MiniPreviewView extends ImageView {
        private List<ControlService.Step> steps;
        private int activeIdx = -1;
        private final Paint dotFill = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint dotRing = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint textPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint linePaint = new Paint(Paint.ANTI_ALIAS_FLAG);

        MiniPreviewView(Context c) {
            super(c);
            dotFill.setStyle(Paint.Style.FILL);
            dotRing.setStyle(Paint.Style.STROKE);
            dotRing.setStrokeWidth(dp(2));
            dotRing.setColor(0xFFFFFFFF);
            textPaint.setColor(0xFFFFFFFF);
            textPaint.setTextAlign(Paint.Align.CENTER);
            textPaint.setTextSize(dp(9));
            textPaint.setTypeface(android.graphics.Typeface.DEFAULT_BOLD);
            linePaint.setStyle(Paint.Style.STROKE);
            linePaint.setStrokeWidth(dp(2));
        }

        void setPreview(List<ControlService.Step> s, int idx) {
            this.steps = s;
            this.activeIdx = idx;
            invalidate();
        }

        @Override protected void onDraw(Canvas canvas) {
            super.onDraw(canvas);
            if (steps == null || steps.isEmpty()) return;
            float vw = getWidth(), vh = getHeight();
            if (vw <= 0 || vh <= 0) return;
            float left = 0, top = 0, drawW = vw, drawH = vh;
            Drawable d = getDrawable();
            if (d != null && d.getIntrinsicWidth() > 0 && d.getIntrinsicHeight() > 0) {
                float bw = d.getIntrinsicWidth(), bh = d.getIntrinsicHeight();
                float s = Math.min(vw / bw, vh / bh);
                drawW = bw * s;
                drawH = bh * s;
                left = (vw - drawW) / 2f;
                top = (vh - drawH) / 2f;
            }
            for (int i = 0; i < steps.size(); i++) {
                ControlService.Step st = steps.get(i);
                if (st.x < 0 || st.y < 0) continue;
                float cx = left + drawW * (st.x / 1000f);
                float cy = top + drawH * (st.y / 1000f);
                boolean isCurrent = (activeIdx == i);
                boolean isDone = (activeIdx > i);
                if ("swipe".equals(st.type) && st.x2 >= 0 && st.y2 >= 0) {
                    float ex = left + drawW * (st.x2 / 1000f);
                    float ey = top + drawH * (st.y2 / 1000f);
                    linePaint.setColor(isCurrent ? 0xFFFFEB3B
                            : isDone ? 0x664DDB6B : 0xCC5AAAFF);
                    canvas.drawLine(cx, cy, ex, ey, linePaint);
                    dotFill.setColor(linePaint.getColor());
                    canvas.drawCircle(ex, ey, dp(3), dotFill);
                }
                if (isCurrent) {
                    dotFill.setColor(0xFFE53935);
                    canvas.drawCircle(cx, cy, dp(9), dotFill);
                    canvas.drawCircle(cx, cy, dp(9), dotRing);
                } else if (activeIdx < 0) {
                    dotFill.setColor(0xEE5AAAFF);
                    canvas.drawCircle(cx, cy, dp(7), dotFill);
                    canvas.drawCircle(cx, cy, dp(7), dotRing);
                    canvas.drawText(String.valueOf(i + 1), cx, cy + dp(3), textPaint);
                } else {
                    dotFill.setColor(isDone ? 0x884DDB6B : 0x8899AABB);
                    canvas.drawCircle(cx, cy, dp(4), dotFill);
                }
            }
        }
    }

    /** Press feedback + answer-card swipe only. Pill tap/long-press are
     *  plain click listeners (v1.9 simplification); this returns false so
     *  clicks always fire. */
    private class CardTouch implements View.OnTouchListener {
        private float downY;
        @Override public boolean onTouch(View v, MotionEvent e) {
            if (cardShown && v == cardRoot) {
                if (e.getAction() == MotionEvent.ACTION_DOWN) {
                    cardTouched = true;
                    pauseCountdown();
                    downY = e.getRawY();
                } else if (e.getAction() == MotionEvent.ACTION_UP
                        || e.getAction() == MotionEvent.ACTION_CANCEL) {
                    cardTouched = false;
                    if (downY - e.getRawY() > dp(56)) dismissAnswer();
                    else scheduleAutoDismiss();
                }
                return false; // let scroll/buttons work
            }
            if (targetMode == Mode.PILL && v == container) {
                if (e.getAction() == MotionEvent.ACTION_DOWN) {
                    container.animate().scaleX(0.96f).scaleY(0.96f).alpha(0.88f)
                            .setDuration(90).start();
                } else if (e.getAction() == MotionEvent.ACTION_UP
                        || e.getAction() == MotionEvent.ACTION_CANCEL) {
                    container.animate().scaleX(1f).scaleY(1f).alpha(1f)
                            .setDuration(220).setInterpolator(spring(1.4f)).start();
                }
            }
            return false;
        }
    }
}
