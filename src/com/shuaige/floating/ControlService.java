package com.shuaige.floating;

import android.accessibilityservice.AccessibilityService;
import android.accessibilityservice.GestureDescription;
import android.graphics.Path;
import android.os.Build;
import android.os.Bundle;
import android.view.accessibility.AccessibilityEvent;
import android.view.accessibility.AccessibilityNodeInfo;

import org.json.JSONArray;
import org.json.JSONObject;

import java.util.ArrayList;
import java.util.List;

/**
 * Phase-2 代操作 (user approved 2026-12-22, "先别着急操作").
 *
 * Safety model, in code:
 * - Master switch Prefs.controlOn() DEFAULT OFF; this service may be
 *   enabled in system settings yet still refuses every action while
 *   the switch is off.
 * - It only executes an explicit plan the user confirmed on the
 *   floating confirm card (OverlayService). No autonomous loop:
 *   max MAX_STEPS steps, then it stops and waits for a new request.
 * - Sensitive apps (Prefs blocklist) are checked by OverlayService
 *   before EVERY step; entering one aborts the plan instantly.
 * - Typing into a password field is refused here, always.
 * - No screen-content scraping: window content is read only to find
 *   the focused input field for a confirmed "type" step.
 */
public class ControlService extends AccessibilityService {
    static final int MAX_STEPS = 5;

    private static ControlService instance;

    public static boolean isConnected() {
        return instance != null;
    }

    @Override protected void onServiceConnected() {
        instance = this;
    }

    @Override public void onAccessibilityEvent(AccessibilityEvent event) {
        // Deliberately empty: no event watching, no content scraping.
    }

    @Override public void onInterrupt() {
    }

    @Override public boolean onUnbind(android.content.Intent intent) {
        if (instance == this) instance = null;
        return super.onUnbind(intent);
    }

    @Override public void onDestroy() {
        if (instance == this) instance = null;
        super.onDestroy();
    }

    public interface StepCallback {
        void onDone(boolean ok, String message);
    }

    /** One confirmed step. Coordinates normalized 0..1000 of screen. */
    public static final class Step {
        public String type;      // tap / swipe / type / wait / back / home
        public int x, y, x2, y2; // normalized 0..1000
        public String text;      // for type
        public int ms;           // for wait

        public String describe() {
            if ("tap".equals(type)) return "点按屏幕位置（" + x + "，" + y + "）";
            if ("swipe".equals(type))
                return "从（" + x + "，" + y + "）滑到（" + x2 + "，" + y2 + "）";
            if ("type".equals(type)) return "在输入框里打字：「" + text + "」";
            if ("wait".equals(type)) return "等 " + Math.max(1, ms / 1000) + " 秒";
            if ("back".equals(type)) return "按返回键";
            if ("home".equals(type)) return "回到桌面";
            return "未知动作";
        }
    }

    /**
     * Parse a model action plan. Returns null when the reply is not a
     * valid plan (normal chat answer). Hard caps: MAX_STEPS steps,
     * coordinates clamped 0..1000, wait clamped 300..5000ms, type
     * text capped and never containing password-like requests.
     */
    public static List<Step> parsePlan(String reply) {
        if (reply == null) return null;
        String s = reply.trim();
        int a = s.indexOf('{');
        int b = s.lastIndexOf('}');
        if (a < 0 || b <= a) return null;
        try {
            JSONObject root = new JSONObject(s.substring(a, b + 1));
            JSONArray arr = root.optJSONArray("plan");
            if (arr == null || arr.length() == 0) return null;
            List<Step> out = new ArrayList<>();
            for (int i = 0; i < arr.length() && out.size() < MAX_STEPS; i++) {
                JSONObject o = arr.optJSONObject(i);
                if (o == null) continue;
                Step st = new Step();
                st.type = o.optString("type", "").trim().toLowerCase();
                st.x = clamp1000(o.optInt("x", -1));
                st.y = clamp1000(o.optInt("y", -1));
                st.x2 = clamp1000(o.optInt("x2", -1));
                st.y2 = clamp1000(o.optInt("y2", -1));
                st.text = o.optString("text", "");
                st.ms = Math.max(300, Math.min(5000, o.optInt("ms", 800)));
                if ("tap".equals(st.type)) {
                    if (st.x < 0 || st.y < 0) continue;
                } else if ("swipe".equals(st.type)) {
                    if (st.x < 0 || st.y < 0 || st.x2 < 0 || st.y2 < 0) continue;
                } else if ("type".equals(st.type)) {
                    if (st.text.isEmpty() || st.text.length() > 200) continue;
                    String t = st.text.toLowerCase();
                    if (t.contains("密码") || t.contains("验证码")
                            || t.contains("password")) continue;
                } else if (!"wait".equals(st.type) && !"back".equals(st.type)
                        && !"home".equals(st.type)) {
                    continue;
                }
                out.add(st);
            }
            return out.isEmpty() ? null : out;
        } catch (Exception e) {
            return null;
        }
    }

    public static String planSay(String reply) {
        if (reply == null) return "";
        int a = reply.indexOf('{');
        int b = reply.lastIndexOf('}');
        if (a < 0 || b <= a) return "";
        try {
            return new JSONObject(reply.substring(a, b + 1))
                    .optString("say", "").trim();
        } catch (Exception e) {
            return "";
        }
    }

    private static int clamp1000(int v) {
        if (v < 0) return -1;
        return Math.min(1000, v);
    }

    /**
     * Execute ONE confirmed step. Caller (OverlayService) re-checks
     * switch + blocklist before every step; this method re-checks
     * the master switch itself so no other path can act.
     */
    public static void execute(final android.content.Context ctx,
                               final Step step, final int screenW,
                               final int screenH, final StepCallback cb) {
        final ControlService svc = instance;
        if (svc == null) {
            cb.onDone(false, "无障碍服务还没开启，去设置页按引导打开。");
            return;
        }
        if (!Prefs.controlOn(ctx)) {
            cb.onDone(false, "代操作开关是关的，不执行。");
            return;
        }
        try {
            if ("wait".equals(step.type)) {
                new android.os.Handler(android.os.Looper.getMainLooper())
                        .postDelayed(new Runnable() {
                            @Override public void run() { cb.onDone(true, ""); }
                        }, step.ms);
            } else if ("back".equals(step.type)) {
                cb.onDone(svc.performGlobalAction(GLOBAL_ACTION_BACK), "");
            } else if ("home".equals(step.type)) {
                cb.onDone(svc.performGlobalAction(GLOBAL_ACTION_HOME), "");
            } else if ("type".equals(step.type)) {
                cb.onDone(svc.typeIntoFocused(step.text),
                        "没找到可输入的框，或那是密码框，我不打。");
            } else if ("tap".equals(step.type) || "swipe".equals(step.type)) {
                Path path = new Path();
                path.moveTo(step.x * screenW / 1000f, step.y * screenH / 1000f);
                long dur = 60;
                if ("swipe".equals(step.type)) {
                    path.lineTo(step.x2 * screenW / 1000f,
                            step.y2 * screenH / 1000f);
                    dur = 350;
                }
                GestureDescription gesture = new GestureDescription.Builder()
                        .addStroke(new GestureDescription.StrokeDescription(
                                path, 0, dur))
                        .build();
                boolean sent = svc.dispatchGesture(gesture,
                        new GestureResultCallback() {
                            @Override public void onCompleted(
                                    GestureDescription g) {
                                cb.onDone(true, "");
                            }
                            @Override public void onCancelled(
                                    GestureDescription g) {
                                cb.onDone(false, "动作被系统取消了。");
                            }
                        }, null);
                if (!sent) cb.onDone(false, "动作没发出去。");
            } else {
                cb.onDone(false, "未知动作，不执行。");
            }
        } catch (Exception e) {
            cb.onDone(false, "执行出错：" + e.getMessage());
        }
    }

    /** Type into the focused editable field. Password fields refused. */
    private boolean typeIntoFocused(String text) {
        if (Build.VERSION.SDK_INT < 21) return false;
        AccessibilityNodeInfo root = getRootInActiveWindow();
        if (root == null) return false;
        AccessibilityNodeInfo focus =
                root.findFocus(AccessibilityNodeInfo.FOCUS_INPUT);
        if (focus == null) return false;
        try {
            if (focus.isPassword()) return false; // never type passwords
            if (!focus.isEditable()) return false;
            CharSequence cur = focus.getText();
            String base = cur == null ? "" : cur.toString();
            // Hint text shows as getText() on some OEMs when empty;
            // if it equals the hint, treat field as empty.
            if (Build.VERSION.SDK_INT >= 26 && base.equals(
                    String.valueOf(focus.getHintText()))) base = "";
            Bundle args = new Bundle();
            args.putCharSequence(
                    AccessibilityNodeInfo.ACTION_ARGUMENT_SET_TEXT_CHARSEQUENCE,
                    base + text);
            return focus.performAction(
                    AccessibilityNodeInfo.ACTION_SET_TEXT, args);
        } finally {
            focus.recycle();
            root.recycle();
        }
    }
}
