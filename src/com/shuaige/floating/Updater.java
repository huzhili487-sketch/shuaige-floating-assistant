package com.shuaige.floating;

import android.app.Activity;
import android.content.Intent;
import android.content.pm.PackageInfo;
import android.content.pm.PackageManager;
import android.content.pm.Signature;
import android.net.Uri;
import android.os.Build;
import android.os.Handler;
import android.os.Looper;
import android.provider.Settings;
import android.widget.TextView;
import android.widget.Toast;

import org.json.JSONObject;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.security.MessageDigest;
import java.util.Base64;

/** In-app update via public GitHub repo (user agreed 2026-12-22).
 *  Fetches version.json, compares versionCode, downloads the APK
 *  only after the user taps, then hands it to the system installer.
 *  Same signing key -> upgrade keeps API key + permissions. */
public class Updater {
    static final String VERSION_URL =
            "https://raw.githubusercontent.com/huzhili487-sketch/shuaige-floating-assistant/main/version.json";

    private final Activity act;
    private final TextView status;
    private final Handler ui = new Handler(Looper.getMainLooper());
    private String pendingApkUrl;
    private String pendingName;
    private String pendingSha256;

    public Updater(Activity act, TextView status) {
        this.act = act;
        this.status = status;
    }

    public boolean hasPending() { return pendingApkUrl != null; }
    public String pendingName() { return pendingName; }

    public void check() {
        setStatus("正在检查更新…");
        new Thread(new Runnable() {
            @Override public void run() {
                try {
                    JSONObject j = new JSONObject(fetchText(VERSION_URL));
                    final int code = j.getInt("versionCode");
                    final String name = j.optString("versionName", "");
                    final String apk = j.getString("apkUrl");
                    final String sha = j.optString("sha256", "");
                    final int cur = currentCode();
                    ui.post(new Runnable() {
                        @Override public void run() {
                            if (code > cur) {
                                pendingApkUrl = apk;
                                pendingName = name;
                                pendingSha256 = sha;
                                setStatus("有新版 v" + name + "，点下面按钮更新。");
                                toast("有新版 v" + name);
                            } else {
                                pendingApkUrl = null;
                                setStatus("已是最新版 v" + currentName() + "。");
                            }
                        }
                    });
                } catch (final Exception e) {
                    ui.post(new Runnable() {
                        @Override public void run() {
                            setStatus("检查更新失败：" + e.getMessage()
                                    + "（更新仓库还没建好时也会这样）");
                        }
                    });
                }
            }
        }).start();
    }

    public void downloadAndInstall() {
        if (pendingApkUrl == null) { check(); return; }
        if (Build.VERSION.SDK_INT >= 26
                && !act.getPackageManager().canRequestPackageInstalls()) {
            toast("先允许「安装未知应用」，回来再点更新。");
            try {
                act.startActivity(new Intent(
                        Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES,
                        Uri.parse("package:" + act.getPackageName())));
            } catch (Exception e) {
                setStatus("打不开安装权限设置：" + e.getMessage());
            }
            return;
        }
        setStatus("正在下载 v" + pendingName + "…");
        final String url = pendingApkUrl;
        new Thread(new Runnable() {
            @Override public void run() {
                try {
                    File dir = new File(act.getCacheDir(), "updates");
                    if (!dir.exists()) dir.mkdirs();
                    final File out = new File(dir, "update.apk");
                    download(url, out);
                    verifyApk(out);
                    ui.post(new Runnable() {
                        @Override public void run() { install(out); }
                    });
                } catch (final Exception e) {
                    ui.post(new Runnable() {
                        @Override public void run() {
                            setStatus("下载失败：" + e.getMessage());
                        }
                    });
                }
            }
        }).start();
    }

    private void install(File apk) {
        Uri uri = Uri.parse("content://" + act.getPackageName()
                + ".apkprovider/" + apk.getName());
        Intent i = new Intent(Intent.ACTION_VIEW);
        i.setDataAndType(uri, "application/vnd.android.package-archive");
        i.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION
                | Intent.FLAG_ACTIVITY_NEW_TASK);
        try {
            act.startActivity(i);
            setStatus("下载好了，点系统弹窗的「安装」完成更新。");
        } catch (Exception e) {
            setStatus("打开安装失败：" + e.getMessage());
        }
    }

    /** Downloads the update package. The repo publishes the APK as
     *  base64 text (.apk.b64) because the GitHub push channel only
     *  carries UTF-8; decode streaming while downloading. Plain .apk
     *  URLs still work. Progress is on bytes received. */
    private void download(String url, File out) throws Exception {
        HttpURLConnection c = (HttpURLConnection) new URL(url).openConnection();
        c.setConnectTimeout(15000);
        c.setReadTimeout(60000);
        c.setRequestProperty("Cache-Control", "no-cache");
        c.setInstanceFollowRedirects(true);
        int total = c.getContentLength();
        InputStream raw = c.getInputStream();
        CountingInputStream counting = new CountingInputStream(raw);
        InputStream in = url.endsWith(".b64")
                ? Base64.getMimeDecoder().wrap(counting) : counting;
        FileOutputStream fos = new FileOutputStream(out);
        byte[] buf = new byte[16384];
        int n;
        while ((n = in.read(buf)) > 0) {
            fos.write(buf, 0, n);
            if (total > 0) {
                final int pct = (int) Math.min(100,
                        counting.count * 100 / total);
                ui.post(new Runnable() {
                    @Override public void run() {
                        setStatus("正在下载… " + pct + "%");
                    }
                });
            }
        }
        fos.close();
        in.close();
        if (out.length() == 0) throw new Exception("下载文件为空");
    }

    private static class CountingInputStream extends InputStream {
        private final InputStream in;
        long count;
        CountingInputStream(InputStream in) { this.in = in; }
        @Override public int read() throws java.io.IOException {
            int b = in.read();
            if (b >= 0) count++;
            return b;
        }
        @Override public int read(byte[] b, int off, int len)
                throws java.io.IOException {
            int n = in.read(b, off, len);
            if (n > 0) count += n;
            return n;
        }
        @Override public void close() throws java.io.IOException {
            in.close();
        }
    }

    /** Refuse to install anything that is not this app signed with
     *  the same certificate (and matching sha256 when published). */
    private void verifyApk(File apk) throws Exception {
        PackageManager pm = act.getPackageManager();
        PackageInfo archive = pm.getPackageArchiveInfo(
                apk.getAbsolutePath(),
                PackageManager.GET_SIGNING_CERTIFICATES);
        if (archive == null) throw new Exception("安装包损坏，已取消更新");
        if (!act.getPackageName().equals(archive.packageName))
            throw new Exception("安装包不是帅哥悬浮助手，已取消更新");
        PackageInfo installed = pm.getPackageInfo(act.getPackageName(),
                PackageManager.GET_SIGNING_CERTIFICATES);
        String a = certDigest(archive), b = certDigest(installed);
        if (a == null || !a.equals(b))
            throw new Exception("安装包签名不一致，已取消更新");
        if (pendingSha256 != null && pendingSha256.length() == 64) {
            String got = fileSha256(apk);
            if (!pendingSha256.equalsIgnoreCase(got))
                throw new Exception("安装包校验失败，已取消更新");
        }
    }

    private String certDigest(PackageInfo info) {
        try {
            Signature[] sigs = info.signingInfo.getApkContentsSigners();
            if (sigs == null || sigs.length == 0) return null;
            MessageDigest md = MessageDigest.getInstance("SHA-256");
            return hex(md.digest(sigs[0].toByteArray()));
        } catch (Exception e) { return null; }
    }

    private String fileSha256(File f) throws Exception {
        MessageDigest md = MessageDigest.getInstance("SHA-256");
        InputStream in = new java.io.FileInputStream(f);
        byte[] buf = new byte[16384];
        int n;
        while ((n = in.read(buf)) > 0) md.update(buf, 0, n);
        in.close();
        return hex(md.digest());
    }

    private String hex(byte[] bytes) {
        StringBuilder sb = new StringBuilder();
        for (byte x : bytes) sb.append(String.format("%02x", x));
        return sb.toString();
    }

    private String fetchText(String url) throws Exception {
        HttpURLConnection c = (HttpURLConnection) new URL(url).openConnection();
        c.setConnectTimeout(15000);
        c.setReadTimeout(20000);
        c.setRequestProperty("Cache-Control", "no-cache");
        InputStream in = c.getInputStream();
        ByteArrayOutputStream bos = new ByteArrayOutputStream();
        byte[] buf = new byte[4096];
        int n;
        while ((n = in.read(buf)) > 0) bos.write(buf, 0, n);
        in.close();
        return bos.toString("UTF-8");
    }

    private int currentCode() {
        try {
            return act.getPackageManager()
                    .getPackageInfo(act.getPackageName(), 0).versionCode;
        } catch (Exception e) { return 0; }
    }

    private String currentName() {
        try {
            return act.getPackageManager()
                    .getPackageInfo(act.getPackageName(), 0).versionName;
        } catch (Exception e) { return "?"; }
    }

    private void setStatus(String s) { if (status != null) status.setText(s); }

    private void toast(String s) {
        Toast.makeText(act, s, Toast.LENGTH_LONG).show();
    }
}
