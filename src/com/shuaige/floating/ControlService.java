package com.shuaige.floating;

import android.accessibilityservice.AccessibilityService;
import android.accessibilityservice.GestureDescription;
import android.graphics.Path;
import android.os.Build;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.text.InputType;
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
        public String desc;      // human-readable target label
        public int ms;           // for wait

        public String describe() {
            String d = desc == null ? "" : desc.trim();
            if ("tap".equals(type)) {
                return d.isEmpty() ? "点按屏幕位置（" + x + "，" + y + "）"
                        : d + "（" + x + "，" + y + "）";
            }
            if ("swipe".equals(type)) {
                return d.isEmpty()
                        ? "从（" + x + "，" + y + "）滑到（" + x2 + "，" + y2 + "）"
                        : d + "（" + x + "," + y + " → " + x2 + "," + y2 + "）";
            }
            if ("type".equals(type)) {
                return d.isEmpty() ? "在输入框里打字：「" + text + "」"
                        : d + "：「" + text + "」";
            }
            if ("wait".equals(type)) {
                String sec = (ms % 1000 == 0) ? String.valueOf(ms / 1000)
                        : String.format(java.util.Locale.US, "%.1f", ms / 1000f);
                return d.isEmpty() ? "等 " + sec + " 秒" : "等 " + sec + " 秒（" + d + "）";
            }
            if ("back".equals(type)) return d.isEmpty() ? "按返回键" : d;
            if ("home".equals(type)) return d.isEmpty() ? "回到桌面" : d;
            return "未知动作";
        }
    }

    private static String extractJsonObject(String reply) {
        if (reply == null) return null;
        String s = reply.trim();
        int a = s.indexOf('{');
        int b = s.lastIndexOf('}');
        if (a < 0 || b <= a) return null;
        return s.substring(a, b + 1);
    }

    /**
     * Parse a model action plan. Returns null when the reply is not a
     * valid plan (normal chat answer). Hard caps: MAX_STEPS steps,
     * coordinates clamped 0..1000, wait clamped 300..5000ms, type
     * text capped and never containing password-like requests.
     */
    public static List<Step> parsePlan(String reply) {
        String raw = extractJsonObject(reply);
        if (raw == null) return null;
        try {
            JSONObject root = new JSONObject(raw);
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
                st.desc = o.optString("desc", "").trim();
                if (st.desc.length() > 40) st.desc = st.desc.substring(0, 40);
                st.ms = Math.max(300, Math.min(5000, o.optInt("ms", 800)));
                if ("tap".equals(st.type)) {
                    if (st.x < 0 || st.y < 0) continue;
                } else if ("swipe".equals(st.type)) {
                    if (st.x < 0 || st.y < 0 || st.x2 < 0 || st.y2 < 0) continue;
                    if (st.x == st.x2 && st.y == st.y2) continue;
                } else if ("type".equals(st.type)) {
                    if (st.text.isEmpty() || st.text.length() > 200) continue;
                    String t = (st.text + " " + st.desc).toLowerCase();
                    if (t.contains("密码") || t.contains("验证码")
                            || t.contains("password") || t.contains("口令")) continue;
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
        String raw = extractJsonObject(reply);
        if (raw == null) return "";
        try {
            return new JSONObject(raw).optString("say", "").trim();
        } catch (Exception e) {
            return "";
        }
    }

    public static boolean planHasMore(String reply) {
        String raw = extractJsonObject(reply);
        if (raw == null) return false;
        try {
            return new JSONObject(raw).optBoolean("more", false);
        } catch (Exception e) {
            return false;
        }
    }

    /** If model returned a JSON envelope with empty/invalid plan, recover say text instead of leaking raw JSON. */
    public static String extractSayIfJson(String reply) {
        if (reply == null) return null;
        String t = reply.trim();
        if (!t.startsWith("{") && !t.startsWith("```")) return null;
        String raw = extractJsonObject(t);
        if (raw == null) return null;
        try {
            JSONObject root = new JSONObject(raw);
            if (!root.has("plan") && !root.has("say")) return null;
            String say = root.optString("say", "").trim();
            return say.isEmpty() ? "当前画面信息不够，没法直接操作，请补充说明或让我看清页面再试。" : say;
        } catch (Exception e) {
            return null;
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
        if (screenW <= 0 || screenH <= 0) {
            cb.onDone(false, "屏幕尺寸无效，没法定位。");
            return;
        }
        try {
            if ("wait".equals(step.type)) {
                new Handler(Looper.getMainLooper())
                        .postDelayed(new Runnable() {
                            @Override public void run() { cb.onDone(true, ""); }
                        }, step.ms);
            } else if ("back".equals(step.type)) {
                boolean ok = svc.performGlobalAction(GLOBAL_ACTION_BACK);
                cb.onDone(ok, ok ? "" : "系统拒绝了返回操作。");
            } else if ("home".equals(step.type)) {
                boolean ok = svc.performGlobalAction(GLOBAL_ACTION_HOME);
                cb.onDone(ok, ok ? "" : "系统拒绝了回桌面操作。");
            } else if ("type".equals(step.type)) {
                if (step.x >= 0 && step.y >= 0 && !svc.hasEditableFocus()) {
                    Path tapPath = new Path();
                    tapPath.moveTo(step.x * screenW / 1000f, step.y * screenH / 1000f);
                    GestureDescription tapGesture = new GestureDescription.Builder()
                            .addStroke(new GestureDescription.StrokeDescription(tapPath, 0, 80))
                            .build();
                    boolean tapped = svc.dispatchGesture(tapGesture, new GestureResultCallback() {
                        @Override public void onCompleted(GestureDescription g) {
                            new Handler(Looper.getMainLooper()).postDelayed(new Runnable() {
                                @Override public void run() {
                                    svc.typeWithRetry(ctx, step.text, 3, cb);
                                }
                            }, 450);
                        }
                        @Override public void onCancelled(GestureDescription g) {
                            cb.onDone(false, "聚焦输入框被系统取消了。");
                        }
                    }, null);
                    if (!tapped) cb.onDone(false, "没法点击输入框。");
                } else {
                    svc.typeWithRetry(ctx, step.text, 3, cb);
                }
            } else if ("tap".equals(step.type) || "swipe".equals(step.type)) {
                Path path = new Path();
                path.moveTo(step.x * screenW / 1000f, step.y * screenH / 1000f);
                long dur = 80;
                if ("swipe".equals(step.type)) {
                    path.lineTo(step.x2 * screenW / 1000f,
                            step.y2 * screenH / 1000f);
                    dur = 380;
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

    private void typeWithRetry(final android.content.Context ctx,
                               final String text, final int leftTries,
                               final StepCallback cb) {
        if (!Prefs.controlOn(ctx)) {
            cb.onDone(false, "代操作开关是关的，不执行。");
            return;
        }
        int status = typeIntoFocused(text);
        if (status == 1) {
            cb.onDone(true, "");
            return;
        }
        if (status == -1) {
            cb.onDone(false, "检测到密码框，绝不代为输入。");
            return;
        }
        if (leftTries > 1) {
            new Handler(Looper.getMainLooper()).postDelayed(new Runnable() {
                @Override public void run() {
                    typeWithRetry(ctx, text, leftTries - 1, cb);
                }
            }, 200);
            return;
        }
        cb.onDone(false, "没找到可输入的框，或输入动作未生效。");
    }

    private boolean hasEditableFocus() {
        if (Build.VERSION.SDK_INT < 21) return false;
        AccessibilityNodeInfo root = getRootInActiveWindow();
        if (root == null) return false;
        AccessibilityNodeInfo focus = null;
        try {
            focus = root.findFocus(AccessibilityNodeInfo.FOCUS_INPUT);
            return focus != null && focus.isEditable() && !isPasswordNode(focus);
        } finally {
            if (focus != null) focus.recycle();
            root.recycle();
        }
    }

    private static boolean isPasswordNode(AccessibilityNodeInfo node) {
        if (node == null) return false;
        if (node.isPassword()) return true; // never type passwords
        int it = node.getInputType();
        int cls = it & InputType.TYPE_MASK_CLASS;
        int var = it & InputType.TYPE_MASK_VARIATION;
        if (cls == InputType.TYPE_CLASS_TEXT) {
            return var == InputType.TYPE_TEXT_VARIATION_PASSWORD
                    || var == InputType.TYPE_TEXT_VARIATION_VISIBLE_PASSWORD
                    || var == InputType.TYPE_TEXT_VARIATION_WEB_PASSWORD;
        }
        if (cls == InputType.TYPE_CLASS_NUMBER) {
            return var == InputType.TYPE_NUMBER_VARIATION_PASSWORD;
        }
        return false;
    }

    private AccessibilityNodeInfo findEditableTarget(AccessibilityNodeInfo root) {
        AccessibilityNodeInfo focus = root.findFocus(AccessibilityNodeInfo.FOCUS_INPUT);
        if (focus != null) {
            if (isPasswordNode(focus) || focus.isEditable()) return focus;
            AccessibilityNodeInfo child = findFirstEditableDescendant(focus, 0);
            focus.recycle();
            if (child != null) return child;
        }
        return findFirstEditableDescendant(root, 0);
    }

    private AccessibilityNodeInfo findFirstEditableDescendant(AccessibilityNodeInfo node, int depth) {
        if (node == null || depth > 12) return null;
        if (node.isEditable() && node.isVisibleToUser()) {
            return AccessibilityNodeInfo.obtain(node);
        }
        int count = node.getChildCount();
        for (int i = 0; i < count; i++) {
            AccessibilityNodeInfo c = node.getChild(i);
            if (c == null) continue;
            AccessibilityNodeInfo hit = findFirstEditableDescendant(c, depth + 1);
            c.recycle();
            if (hit != null) return hit;
        }
        return null;
    }

    /** Type into the focused editable field. Password fields refused.
     *  Returns 1 = ok, -1 = password refused, 0 = not found/failed. */
    private int typeIntoFocused(String text) {
        if (Build.VERSION.SDK_INT < 21) return 0;
        AccessibilityNodeInfo root = getRootInActiveWindow();
        if (root == null) return 0;
        AccessibilityNodeInfo target = null;
        try {
            target = findEditableTarget(root);
            if (target == null) return 0;
            if (isPasswordNode(target)) return -1; // never type passwords
            if (!target.isEditable()) return 0;
            CharSequence cur = target.getText();
            String base = cur == null ? "" : cur.toString();
            // Hint text shows as getText() on some OEMs when empty;
            // if it equals the hint, treat field as empty.
            if (Build.VERSION.SDK_INT >= 26 && target.getHintText() != null
                    && base.equals(target.getHintText().toString())) {
                base = "";
            }
            Bundle args = new Bundle();
            args.putCharSequence(
                    AccessibilityNodeInfo.ACTION_ARGUMENT_SET_TEXT_CHARSEQUENCE,
                    base + text);
            if (target.performAction(AccessibilityNodeInfo.ACTION_SET_TEXT, args)) {
                return 1;
            }
            target.performAction(AccessibilityNodeInfo.ACTION_FOCUS);
            return target.performAction(AccessibilityNodeInfo.ACTION_SET_TEXT, args) ? 1 : 0;
        } finally {
            if (target != null) target.recycle();
            root.recycle();
        }
    }
}
