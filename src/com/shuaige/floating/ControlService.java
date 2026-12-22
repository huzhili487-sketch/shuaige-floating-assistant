package com.shuaige.floating;

import android.accessibilityservice.AccessibilityService;
import android.accessibilityservice.GestureDescription;
import android.graphics.Path;
import android.os.Build;
import android.os.Bundle;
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
 * - v3.9 agent loop: user confirms the TASK once on the card, then
 *   OverlayService loops screenshot->one action->execute, capped at
 *   MAX_STEPS, red stop / blocklist abort instantly.
 * - Sensitive apps (Prefs blocklist) are checked by OverlayService
 *   before EVERY step; entering one aborts the plan instantly.
 * - Typing into a password field is refused here, always.
 * - No screen-content scraping: window content is read only to find
 *   the focused input field for a confirmed "type" step.
 */
public class ControlService extends AccessibilityService {
    static final int MAX_STEPS = 12; // v3.9 agent loop cap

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
        public String desc;      // v3.8: model Chinese target description
        public String app;       // v3.9: open_app target name/package
        public int ms;           // for wait

        /** Confirm-card wording: readable target first, coords after. */
        public String describe() {
            String d = desc == null ? "" : desc.trim();
            if ("tap".equals(type))
                return (d.isEmpty() ? "点按" : d) + "（" + x + "，" + y + "）";
            if ("swipe".equals(type))
                return (d.isEmpty() ? "滑动" : d) + "（" + x + "，" + y
                        + " → " + x2 + "，" + y2 + "）";
            if ("type".equals(type))
                return (d.isEmpty() ? "在输入框里打字" : d) + "：「" + text + "」";
            if ("wait".equals(type))
                return (d.isEmpty() ? "等待" : d) + " "
                        + Math.max(1, Math.round(ms / 1000f)) + " 秒";
            if ("open_app".equals(type))
                return d.isEmpty() ? "打开" + app : d;
            if ("done".equals(type)) return d.isEmpty() ? "完成" : d;
            if ("back".equals(type)) return d.isEmpty() ? "按返回键" : d;
            if ("home".equals(type)) return d.isEmpty() ? "回到桌面" : d;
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
                st.desc = o.optString("desc", "").trim();
                st.app = o.optString("app", "").trim();
                if (st.desc.length() > 60) st.desc = st.desc.substring(0, 60);
                st.ms = Math.max(300, Math.min(5000, o.optInt("ms", 800)));
                if ("tap".equals(st.type)) {
                    if (st.x < 0 || st.y < 0) continue;
                } else if ("swipe".equals(st.type)) {
                    if (st.x < 0 || st.y < 0 || st.x2 < 0 || st.y2 < 0) continue;
                    // v3.8: zero-distance swipe is a model error, drop it.
                    if (Math.abs(st.x2 - st.x) + Math.abs(st.y2 - st.y) < 10)
                        continue;
                } else if ("type".equals(st.type)) {
                    if (st.text.isEmpty() || st.text.length() > 200) continue;
                    String t = (st.text + " " + st.desc).toLowerCase();
                    if (t.contains("密码") || t.contains("验证码")
                            || t.contains("口令") || t.contains("password"))
                        continue;
                } else if ("open_app".equals(st.type)) {
                    if (st.app.isEmpty() || st.app.length() > 60) continue;
                } else if (!"wait".equals(st.type) && !"back".equals(st.type)
                        && !"home".equals(st.type)
                        && !"done".equals(st.type)) {
                    continue;
                }
                out.add(st);
            }
            return out.isEmpty() ? null : out;
        } catch (Exception e) {
            return null;
        }
    }

    /** v3.9: parse ONE agent-loop action:
     *  {"say":"...","done":false,"action":{...}} or legacy plan[0].
     *  done=true (or action type done) -> Step type "done". */
    public static Step parseAction(String reply) {
        if (reply == null) return null;
        String s = reply.trim();
        int a = s.indexOf('{'); int b = s.lastIndexOf('}');
        if (a < 0 || b <= a) return null;
        try {
            JSONObject root = new JSONObject(s.substring(a, b + 1));
            if (root.optBoolean("done", false)) {
                Step d = new Step(); d.type = "done";
                d.desc = root.optString("say", "").trim();
                return d;
            }
            JSONObject act = root.optJSONObject("action");
            if (act == null) {
                java.util.List<Step> plan = parsePlan(reply);
                return (plan == null || plan.isEmpty()) ? null : plan.get(0);
            }
            JSONObject wrap = new JSONObject();
            wrap.put("plan", new JSONArray().put(act));
            java.util.List<Step> one = parsePlan(wrap.toString());
            return (one == null || one.isEmpty()) ? null : one.get(0);
        } catch (Exception e) { return null; }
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

    /** v3.8: model flagged more pages after this visible plan. */
    public static boolean planHasMore(String reply) {
        if (reply == null) return false;
        int a = reply.indexOf('{');
        int b = reply.lastIndexOf('}');
        if (a < 0 || b <= a) return false;
        try {
            return new JSONObject(reply.substring(a, b + 1))
                    .optBoolean("more", false);
        } catch (Exception e) {
            return false;
        }
    }

    /**
     * v3.8: if a reply is (or wraps) plan JSON but yielded no usable
     * plan, return only its human "say" so raw JSON never reaches the
     * reply card / TTS. Returns null for normal chat text.
     */
    public static String extractSayIfJson(String reply) {
        if (reply == null) return null;
        String s = reply.trim();
        boolean looksJson = s.startsWith("{") || s.startsWith("```")
                || s.contains("\"plan\"");
        if (!looksJson) return null;
        String say = planSay(s);
        return say.isEmpty() ? "我没看清该点哪里，你再说具体一点。" : say;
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
                boolean ok = svc.performGlobalAction(GLOBAL_ACTION_BACK);
                cb.onDone(ok, ok ? "" : "返回键没生效，可能已在桌面。");
            } else if ("home".equals(step.type)) {
                boolean ok = svc.performGlobalAction(GLOBAL_ACTION_HOME);
                cb.onDone(ok, ok ? "" : "回桌面没生效。");
            } else if ("open_app".equals(step.type)) {
                openApp(ctx, step.app, cb);
            } else if ("type".equals(step.type)) {
                svc.typeStep(ctx, step, screenW, screenH, cb);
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

    // v3.9 open_app: known Chinese names -> package, else launcher
    // label lookup. Finding 美团 opens it; no page-swiping guessing.
    private static final String[][] KNOWN_APPS = {
        {"美团外卖", "com.sankuai.meituan.takeoutnew"},
        {"美团", "com.sankuai.meituan"}, {"大众点评", "com.dianping.v1"},
        {"饿了么", "me.ele"}, {"淘宝", "com.taobao.taobao"},
        {"天猫", "com.tmall.wireless"}, {"京东", "com.jingdong.app.mall"},
        {"拼多多", "com.xunmeng.pinduoduo"}, {"闲鱼", "com.taobao.idlefish"},
        {"抖音", "com.ss.android.ugc.aweme"}, {"快手", "com.smile.gifmaker"},
        {"微信", "com.tencent.mm"}, {"QQ音乐", "com.tencent.qqmusic"},
        {"QQ", "com.tencent.mobileqq"}, {"哔哩哔哩", "tv.danmaku.bili"},
        {"B站", "tv.danmaku.bili"}, {"小红书", "com.xingin.xhs"},
        {"微博", "com.sina.weibo"}, {"知乎", "com.zhihu.android"},
        {"今日头条", "com.ss.android.article.news"},
        {"高德地图", "com.autonavi.minimap"}, {"高德", "com.autonavi.minimap"},
        {"百度地图", "com.baidu.BaiduMap"}, {"百度", "com.baidu.searchbox"},
        {"网易云音乐", "com.netease.cloudmusic"},
        {"腾讯视频", "com.tencent.qqlive"}, {"爱奇艺", "com.qiyi.video"},
        {"优酷", "com.youku.phone"}, {"芒果TV", "com.hunantv.imgo.activity"},
        {"12306", "com.MobileTicket"}, {"携程", "ctrip.android.view"},
        {"滴滴", "com.sdu.didi.psnger"}, {"得物", "com.shizhuang.duapp"},
        {"支付宝", "com.eg.android.AlipayGphone"},
    };

    static String resolvePackage(android.content.Context ctx, String name) {
        if (name == null) return null;
        String n = name.trim();
        android.content.pm.PackageManager pm = ctx.getPackageManager();
        if (n.contains(".") && pm.getLaunchIntentForPackage(n) != null)
            return n;
        for (String[] kv : KNOWN_APPS) {
            if (n.contains(kv[0])
                    && pm.getLaunchIntentForPackage(kv[1]) != null)
                return kv[1];
        }
        // Launcher label lookup (manifest <queries> MAIN/LAUNCHER).
        android.content.Intent q = new android.content.Intent(
                android.content.Intent.ACTION_MAIN)
                .addCategory(android.content.Intent.CATEGORY_LAUNCHER);
        java.util.List<android.content.pm.ResolveInfo> apps =
                pm.queryIntentActivities(q, 0);
        String fuzzy = null;
        for (android.content.pm.ResolveInfo ri : apps) {
            CharSequence label = ri.loadLabel(pm);
            if (label == null) continue;
            String l = label.toString().trim();
            if (l.equals(n)) return ri.activityInfo.packageName;
            if (fuzzy == null && (l.contains(n) || n.contains(l))
                    && l.length() > 1)
                fuzzy = ri.activityInfo.packageName;
        }
        return fuzzy;
    }

    private static void openApp(android.content.Context ctx, String name,
                                StepCallback cb) {
        String pkg = resolvePackage(ctx, name);
        if (pkg == null) {
            cb.onDone(false, "没找到「" + name + "」这个应用，可能没装。");
            return;
        }
        if (Prefs.isBlocked(ctx, pkg)) {
            cb.onDone(false, "那是敏感 App，我不打开不操作，你亲手开。");
            return;
        }
        android.content.Intent launch =
                ctx.getPackageManager().getLaunchIntentForPackage(pkg);
        if (launch == null) {
            cb.onDone(false, "「" + name + "」打不开。");
            return;
        }
        launch.addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK);
        try {
            ctx.startActivity(launch);
            cb.onDone(true, "");
        } catch (Exception e) {
            cb.onDone(false, "打开失败：" + e.getMessage());
        }
    }

    /**
     * v3.8 type step: optional (x,y) tap-focus first, then up to 3
     * focus retries (keyboard/focus lag on ColorOS). Password fields
     * refused by isPassword AND InputType password variations.
     */
    private void typeStep(final android.content.Context ctx, final Step step,
                          int screenW, int screenH, final StepCallback cb) {
        Runnable attempt = new Runnable() {
            @Override public void run() { typeWithRetry(step.text, 3, cb); }
        };
        if (step.x >= 0 && step.y >= 0) {
            Path path = new Path();
            path.moveTo(step.x * screenW / 1000f, step.y * screenH / 1000f);
            GestureDescription g = new GestureDescription.Builder()
                    .addStroke(new GestureDescription.StrokeDescription(path, 0, 60))
                    .build();
            boolean sent = dispatchGesture(g, new GestureResultCallback() {
                @Override public void onCompleted(GestureDescription gd) {
                    new android.os.Handler(android.os.Looper.getMainLooper())
                            .postDelayed(new Runnable() {
                                @Override public void run() {
                                    typeWithRetry(step.text, 3, cb);
                                }
                            }, 350);
                }
                @Override public void onCancelled(GestureDescription gd) {
                    typeWithRetry(step.text, 3, cb);
                }
            }, null);
            if (!sent) attempt.run();
        } else {
            attempt.run();
        }
    }

    private void typeWithRetry(final String text, final int triesLeft,
                               final StepCallback cb) {
        String err = typeOnce(text);
        if (err == null) { cb.onDone(true, ""); return; }
        if (triesLeft <= 1 || err.contains("密码")) {
            cb.onDone(false, err);
            return;
        }
        new android.os.Handler(android.os.Looper.getMainLooper())
                .postDelayed(new Runnable() {
                    @Override public void run() {
                        typeWithRetry(text, triesLeft - 1, cb);
                    }
                }, 400);
    }

    /** Returns null on success, else a plain-Chinese reason. */
    private String typeOnce(String text) {
        if (Build.VERSION.SDK_INT < 21) return "系统太旧，打不了字。";
        AccessibilityNodeInfo root = getRootInActiveWindow();
        if (root == null) return "没找到可输入的框。";
        AccessibilityNodeInfo focus = null;
        try {
            focus = root.findFocus(AccessibilityNodeInfo.FOCUS_INPUT);
            if (focus == null) focus = findEditable(root, 0);
            if (focus == null) return "没找到可输入的框，先点一下输入框再让我打。";
            if (isPasswordField(focus)) return "那是密码框，我不打。";
            if (!focus.isEditable()) return "那个框不能输入。";
            CharSequence cur = focus.getText();
            String base = cur == null ? "" : cur.toString();
            if (Build.VERSION.SDK_INT >= 26 && base.equals(
                    String.valueOf(focus.getHintText()))) base = "";
            Bundle args = new Bundle();
            args.putCharSequence(
                    AccessibilityNodeInfo.ACTION_ARGUMENT_SET_TEXT_CHARSEQUENCE,
                    base + text);
            boolean ok = focus.performAction(
                    AccessibilityNodeInfo.ACTION_SET_TEXT, args);
            return ok ? null : "打字没成功，框可能不支持。";
        } finally {
            if (focus != null) focus.recycle();
            root.recycle();
        }
    }

    private static boolean isPasswordField(AccessibilityNodeInfo n) {
        if (n.isPassword()) return true; // never type passwords
        int it = n.getInputType();
        int variation = it & InputType.TYPE_MASK_VARIATION;
        int cls = it & InputType.TYPE_MASK_CLASS;
        return (cls == InputType.TYPE_CLASS_TEXT
                && (variation == InputType.TYPE_TEXT_VARIATION_PASSWORD
                || variation == InputType.TYPE_TEXT_VARIATION_VISIBLE_PASSWORD
                || variation == InputType.TYPE_TEXT_VARIATION_WEB_PASSWORD))
                || (cls == InputType.TYPE_CLASS_NUMBER
                && variation == InputType.TYPE_NUMBER_VARIATION_PASSWORD);
    }

    /** Breadth-limited search for a visible editable node. */
    private AccessibilityNodeInfo findEditable(AccessibilityNodeInfo node,
                                               int depth) {
        if (node == null || depth > 6) return null;
        if (node.isEditable() && node.isVisibleToUser()) {
            return AccessibilityNodeInfo.obtain(node);
        }
        for (int i = 0; i < node.getChildCount(); i++) {
            AccessibilityNodeInfo child = node.getChild(i);
            if (child == null) continue;
            AccessibilityNodeInfo found = findEditable(child, depth + 1);
            child.recycle();
            if (found != null) return found;
        }
        return null;
    }
}
