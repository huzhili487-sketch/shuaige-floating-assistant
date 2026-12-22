package com.shuaige.floating;

import android.Manifest;
import android.app.Activity;
import android.app.AppOpsManager;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.os.Process;
import android.provider.Settings;
import android.text.InputType;
import android.view.View;
import android.graphics.Color;
import android.graphics.drawable.GradientDrawable;
import android.view.Gravity;
import android.widget.Button;
import android.widget.ImageView;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;

/** Setup screen: permissions checklist, API key, blocklist, start/stop. */
public class MainActivity extends Activity {
    private TextView statusView;
    private EditText keyInput;
    private EditText blockInput;
    private TextView controlStatusView;
    private Button controlToggleBtn;

    @Override protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        ScrollView scroll = new ScrollView(this);
        scroll.setBackgroundColor(0xFF141419);
        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setPadding(dp(16), dp(16), dp(16), dp(24));
        scroll.addView(root);

        LinearLayout header = new LinearLayout(this);
        header.setOrientation(LinearLayout.HORIZONTAL);
        header.setGravity(Gravity.CENTER_VERTICAL);
        ImageView avatar = new ImageView(this);
        avatar.setImageResource(R.drawable.avatar_full); // full-body 3D 帅哥
        avatar.setScaleType(ImageView.ScaleType.FIT_CENTER);
        header.addView(avatar, new LinearLayout.LayoutParams(dp(48), dp(57)));
        TextView ht = title("帅哥悬浮助手 v" + versionName());
        ht.setPadding(dp(12), 0, 0, 0);
        header.addView(ht);
        root.addView(header);
        root.addView(body("看屏 + 语音/打字聊天。代操作（替你点按/打字）默认关闭，\n"
                + "你亲手打开并在确认卡上点「执行」后才会动。\n"
                + "· 画面只在你提问的那一刻发送一张，不持续上传\n"
                + "· 银行、支付、密码类 App 打开时顶部小药丸自动消失、看屏自动停止\n"
                + "· API Key 只加密存在本机，不进聊天、不上传别处\n"
                + "· 每次开始看屏都要你亲手点系统授权"));

        statusView = body("");
        root.addView(statusView);

        root.addView(section("第一步：开权限（逐个点）"));
        root.addView(button("1. 悬浮窗权限", new View.OnClickListener() {
            @Override public void onClick(View v) {
                Intent i = new Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION,
                        Uri.parse("package:" + getPackageName()));
                startActivity(i);
            }
        }));
        root.addView(button("2. 麦克风 + 通知权限", new View.OnClickListener() {
            @Override public void onClick(View v) {
                if (Build.VERSION.SDK_INT >= 23) {
                    String[] perms = Build.VERSION.SDK_INT >= 33
                            ? new String[]{Manifest.permission.RECORD_AUDIO,
                                    Manifest.permission.POST_NOTIFICATIONS}
                            : new String[]{Manifest.permission.RECORD_AUDIO};
                    requestPermissions(perms, 7);
                }
            }
        }));
        root.addView(button("3. 使用情况访问（识别银行/支付 App 用）", new View.OnClickListener() {
            @Override public void onClick(View v) {
                startActivity(new Intent(Settings.ACTION_USAGE_ACCESS_SETTINGS));
                toast("找到「帅哥悬浮助手」，打开允许。");
            }
        }));
        root.addView(body("4. 电池：ColorOS 可能杀后台。去 系统设置 → 应用 → 帅哥悬浮助手 → "
                + "耗电管理，选「允许后台运行 / 不优化」，并允许自启动。"));
        root.addView(button("打开电池优化设置", new View.OnClickListener() {
            @Override public void onClick(View v) {
                try {
                    startActivity(new Intent(
                            Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS));
                } catch (Exception e) {
                    toast("打不开就去系统设置里手动找耗电管理。");
                }
            }
        }));

        root.addView(section("第二步：填 DeepSeek API Key"));
        root.addView(body("单独建一个 Key 只给这个 App 用，设个额度上限。"
                + "只填在这里，不要发到任何聊天里。"));
        keyInput = new EditText(this);
        keyInput.setTextColor(Color.WHITE);
        keyInput.setHintTextColor(0xFF8A8A96);
        keyInput.setHint(Prefs.hasApiKey(this) ? "已保存（重新填可覆盖）" : "粘贴 API Key");
        keyInput.setInputType(InputType.TYPE_CLASS_TEXT
                | InputType.TYPE_TEXT_VARIATION_PASSWORD);
        root.addView(keyInput);
        root.addView(button("加密保存 Key", new View.OnClickListener() {
            @Override public void onClick(View v) {
                String k = keyInput.getText().toString().trim();
                if (k.isEmpty()) {
                    toast("先粘贴 Key。");
                    return;
                }
                try {
                    Prefs.saveApiKey(MainActivity.this, k);
                    keyInput.setText("");
                    keyInput.setTextColor(Color.WHITE);
        keyInput.setHintTextColor(0xFF8A8A96);
        keyInput.setHint("已保存（重新填可覆盖）");
                    toast("已加密保存。");
                    refreshStatus();
                } catch (Exception e) {
                    toast("保存失败：" + e.getMessage());
                }
            }
        }));

        root.addView(section("第三步：启动"));
        root.addView(button("启动顶部药丸", new View.OnClickListener() {
            @Override public void onClick(View v) {
                if (Build.VERSION.SDK_INT >= 23 && !Settings.canDrawOverlays(MainActivity.this)) {
                    toast("先开悬浮窗权限。");
                    return;
                }
                restartOverlay(null);
                toast("帅哥已收缩在屏幕顶部，点小药丸下拉弹出输入条，长按直接语音。");
                moveTaskToBack(true);
            }
        }));
        root.addView(button("测试展开（诊断：模拟点顶部药丸）", new View.OnClickListener() {
            @Override public void onClick(View v) {
                if (Build.VERSION.SDK_INT >= 23 && !Settings.canDrawOverlays(MainActivity.this)) {
                    toast("先开悬浮窗权限。");
                    return;
                }
                restartOverlay(OverlayService.ACTION_EXPAND);
                toast("已触发展开，看顶部药丸有没有掉下输入条。");
                moveTaskToBack(true);
            }
        }));
        root.addView(button("停止全部（悬浮 + 看屏）", new View.OnClickListener() {
            @Override public void onClick(View v) {
                stopService(new Intent(MainActivity.this, CaptureService.class));
                stopService(new Intent(MainActivity.this, OverlayService.class));
                toast("已停止。");
            }
        }));

        root.addView(section("代操作（第二阶段，默认关）"));
        final TextView controlStatus = body("");
        controlStatusView = controlStatus;
        root.addView(controlStatus);
        root.addView(body("风险先说清：开代操作 = 允许帅哥替你点按、滑动、打字。"
                + "保护有三层：①这个开关默认关；②每个任务先出确认卡，你点「执行」才动，"
                + "之后一步步看屏幕做、最多 12 步；③银行、支付、密码类 App 永不操作，密码框永不打字，"
                + "付款永远你亲手确认。不想用就一直关着，和以前完全一样。"
                + "用法：打开后直接说要干什么就行，如「美团呢」「帮我打开淘宝搜…」，不用固定话术，"
                + "左上角会弹出彩虹边小窗让你看着我操作，红色「停止 agent」随时停；"
                + "小窗可拖动，拖到左右边缘收成小边条，点边条展开。"
                + "实话：这是无障碍操作当前前台屏幕，不是后台隔离的虚拟屏"
                + "（那种要 Shizuku，你之前决定不装），小窗是实时预览让你盯着。"));
        final Button controlToggle = button("", new View.OnClickListener() {
            @Override public void onClick(View v) {
                boolean on = !Prefs.controlOn(MainActivity.this);
                Prefs.setControlOn(MainActivity.this, on);
                toast(on ? "代操作开关已开。还要去系统无障碍里启用服务。"
                        : "代操作已关，帅哥不会替你操作。");
                refreshControl(controlStatus, (Button) v);
            }
        });
        controlToggleBtn = controlToggle;
        root.addView(controlToggle);
        root.addView(button("去系统设置启用无障碍服务", new View.OnClickListener() {
            @Override public void onClick(View v) {
                try {
                    startActivity(new Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS));
                    toast("找到「帅哥代操作」，打开它。ColorOS 可能还要在应用管理里"
                            + "允许自启动/后台运行，不然服务会被杀。");
                } catch (Exception e) {
                    toast("打不开就去系统设置 → 无障碍 → 已下载的应用里找。");
                }
            }
        }));
        refreshControl(controlStatus, controlToggle);

        root.addView(section("更新"));
        final TextView updateStatus = body("当前版本 v" + versionName()
                + "。以后新版不用再装安装包，点检查更新就行。");
        root.addView(updateStatus);
        final Updater updater = new Updater(this, updateStatus);
        root.addView(button("检查更新", new View.OnClickListener() {
            @Override public void onClick(View v) { updater.check(); }
        }));
        root.addView(button("下载并安装新版", new View.OnClickListener() {
            @Override public void onClick(View v) { updater.downloadAndInstall(); }
        }));

        root.addView(section("敏感 App 黑名单"));
        root.addView(body("逗号分隔包名。这些 App 在前台时顶部药丸消失、看屏停止，"
                + "离开后顶部药丸回来，但看屏不会自动恢复，要你重新点开始。"
                + "包名含 bank/wallet/password 等字眼的也会自动拦。"));
        blockInput = new EditText(this);
        blockInput.setTextColor(Color.WHITE);
        blockInput.setText(Prefs.blocklistText(this));
        blockInput.setMinLines(4);
        root.addView(blockInput);
        root.addView(button("保存黑名单", new View.OnClickListener() {
            @Override public void onClick(View v) {
                Prefs.saveBlocklist(MainActivity.this, blockInput.getText().toString());
                toast("黑名单已保存。");
            }
        }));

        setContentView(scroll);
        refreshStatus();
    }

    @Override protected void onResume() {
        super.onResume();
        refreshStatus();
        if (controlStatusView != null && controlToggleBtn != null) {
            refreshControl(controlStatusView, controlToggleBtn);
        }
    }

    private String versionName() {
        try {
            return getPackageManager().getPackageInfo(getPackageName(), 0).versionName;
        } catch (Exception e) { return "?"; }
    }

    private boolean accessibilityEnabled() {
        try {
            String enabled = Settings.Secure.getString(getContentResolver(),
                    Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES);
            return enabled != null && enabled.contains(
                    getPackageName() + "/"
                            + getPackageName() + ".ControlService");
        } catch (Exception e) {
            return false;
        }
    }

    private void refreshControl(TextView status, Button toggle) {
        boolean on = Prefs.controlOn(this);
        toggle.setText(on ? "代操作开关：开（点此关闭）"
                : "代操作开关：关（点此打开）");
        status.setText("当前：开关 " + (on ? "开" : "关（默认）")
                + " · 无障碍服务 " + yn(accessibilityEnabled())
                + (on && !accessibilityEnabled()
                        ? "。开关开了但服务没启用，还不能操作。" : ""));
    }

    private void refreshStatus() {
        if (statusView == null) return;
        boolean overlay = Build.VERSION.SDK_INT < 23 || Settings.canDrawOverlays(this);
        boolean mic = Build.VERSION.SDK_INT < 23
                || checkSelfPermission(Manifest.permission.RECORD_AUDIO)
                        == PackageManager.PERMISSION_GRANTED;
        statusView.setText("当前状态：悬浮窗 " + yn(overlay)
                + " · 麦克风 " + yn(mic)
                + " · 使用情况访问 " + yn(hasUsageAccess())
                + " · API Key " + yn(Prefs.hasApiKey(this)));
    }

    private String yn(boolean b) { return b ? "✓" : "✗"; }

    private boolean hasUsageAccess() {
        try {
            AppOpsManager ops = (AppOpsManager) getSystemService(APP_OPS_SERVICE);
            int mode = ops.checkOpNoThrow(AppOpsManager.OPSTR_GET_USAGE_STATS,
                    Process.myUid(), getPackageName());
            return mode == AppOpsManager.MODE_ALLOWED;
        } catch (Exception e) {
            return false;
        }
    }

    /** Always stop the old overlay first so an upgraded/stale window
     *  with dead touch handling can never survive a (re)start. */
    private void restartOverlay(final String action) {
        stopService(new Intent(this, OverlayService.class));
        new Handler(Looper.getMainLooper()).postDelayed(new Runnable() {
            @Override public void run() {
                Intent i = new Intent(MainActivity.this, OverlayService.class);
                if (action != null) i.setAction(action);
                startService(i);
            }
        }, 350);
    }

    private int dp(int v) {
        return Math.round(v * getResources().getDisplayMetrics().density);
    }

    private TextView title(String s) {
        TextView t = new TextView(this);
        t.setText(s);
        t.setTextSize(22);
        t.setTextColor(Color.WHITE);
        t.setPadding(0, 0, 0, dp(8));
        return t;
    }

    private TextView section(String s) {
        TextView t = new TextView(this);
        t.setText(s);
        t.setTextSize(17);
        t.setTextColor(0xFFE8A87C);
        t.setPadding(0, dp(18), 0, dp(6));
        return t;
    }

    private TextView body(String s) {
        TextView t = new TextView(this);
        t.setText(s);
        t.setTextSize(14);
        t.setTextColor(0xFFD8D8E2);
        t.setPadding(0, dp(4), 0, dp(4));
        return t;
    }

    private Button button(String s, View.OnClickListener l) {
        Button b = new Button(this);
        b.setText(s);
        b.setAllCaps(false);
        b.setTextColor(Color.WHITE);
        GradientDrawable bg = new GradientDrawable();
        bg.setColor(0xFF2E2E38);
        bg.setCornerRadius(dp(14));
        b.setBackground(bg);
        b.setOnClickListener(l);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT);
        lp.setMargins(0, dp(4), 0, dp(4));
        b.setLayoutParams(lp);
        return b;
    }

    private void toast(String s) {
        Toast.makeText(this, s, Toast.LENGTH_LONG).show();
    }
}
