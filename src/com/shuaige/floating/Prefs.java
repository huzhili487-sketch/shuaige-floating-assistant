package com.shuaige.floating;

import android.content.Context;
import android.content.SharedPreferences;
import android.security.keystore.KeyGenParameterSpec;
import android.security.keystore.KeyProperties;
import android.util.Base64;

import java.nio.charset.StandardCharsets;
import java.security.KeyStore;
import java.util.Arrays;
import java.util.HashSet;
import java.util.Set;

import javax.crypto.Cipher;
import javax.crypto.KeyGenerator;
import javax.crypto.SecretKey;
import javax.crypto.spec.GCMParameterSpec;

/** Local-only preferences. API key encrypted with AndroidKeyStore AES-GCM. */
public final class Prefs {
    private static final String FILE = "shuaige_prefs";
    private static final String KEY_ENC = "api_key_enc";
    private static final String KEY_BLOCK = "blocklist";
    private static final String KEY_TTS = "tts_on";
    private static final String KEY_CONTROL = "control_on";
    private static final String ALIAS = "shuaige_api_key";

    public static final String DEFAULT_BLOCKLIST =
            "com.eg.android.AlipayGphone,com.unionpay,com.icbc,com.chinamworld.main,"
            + "com.android.bankabc,com.ccb.longjiLife,cmb.pb,com.bankcomm.Bankcomm,"
            + "com.psbc.mobilebank,com.cib.cibmb,com.spdb.mobilebank,com.cmbc.cc.mbank,"
            + "com.pingan.bank,com.citicbank.mobile,com.hxb.mobilebank,"
            + "com.cebbank.mobile.cemb,com.gdb.mobilebank,com.boc.bocsoft,"
            + "com.onepassword.android,com.x8bit.bitwarden,com.lastpass.lpandroid,"
            + "org.keepassdroid,keepass2android.keepass2android";

    private Prefs() {}

    private static SharedPreferences sp(Context c) {
        return c.getSharedPreferences(FILE, Context.MODE_PRIVATE);
    }

    public static void saveApiKey(Context c, String plain) throws Exception {
        SecretKey key = getOrCreateKey();
        Cipher cipher = Cipher.getInstance("AES/GCM/NoPadding");
        cipher.init(Cipher.ENCRYPT_MODE, key);
        byte[] iv = cipher.getIV();
        byte[] ct = cipher.doFinal(plain.trim().getBytes(StandardCharsets.UTF_8));
        String stored = Base64.encodeToString(iv, Base64.NO_WRAP) + ":"
                + Base64.encodeToString(ct, Base64.NO_WRAP);
        sp(c).edit().putString(KEY_ENC, stored).apply();
    }

    public static String loadApiKey(Context c) {
        String stored = sp(c).getString(KEY_ENC, null);
        if (stored == null) return null;
        try {
            String[] parts = stored.split(":");
            byte[] iv = Base64.decode(parts[0], Base64.NO_WRAP);
            byte[] ct = Base64.decode(parts[1], Base64.NO_WRAP);
            KeyStore ks = KeyStore.getInstance("AndroidKeyStore");
            ks.load(null);
            SecretKey key = (SecretKey) ks.getKey(ALIAS, null);
            if (key == null) return null;
            Cipher cipher = Cipher.getInstance("AES/GCM/NoPadding");
            cipher.init(Cipher.DECRYPT_MODE, key, new GCMParameterSpec(128, iv));
            return new String(cipher.doFinal(ct), StandardCharsets.UTF_8);
        } catch (Exception e) {
            return null;
        }
    }

    public static boolean hasApiKey(Context c) {
        return sp(c).getString(KEY_ENC, null) != null;
    }

    private static SecretKey getOrCreateKey() throws Exception {
        KeyStore ks = KeyStore.getInstance("AndroidKeyStore");
        ks.load(null);
        if (ks.containsAlias(ALIAS)) {
            return (SecretKey) ks.getKey(ALIAS, null);
        }
        KeyGenerator gen = KeyGenerator.getInstance(
                KeyProperties.KEY_ALGORITHM_AES, "AndroidKeyStore");
        gen.init(new KeyGenParameterSpec.Builder(ALIAS,
                KeyProperties.PURPOSE_ENCRYPT | KeyProperties.PURPOSE_DECRYPT)
                .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
                .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
                .setKeySize(256)
                .build());
        return gen.generateKey();
    }

    public static String blocklistText(Context c) {
        return sp(c).getString(KEY_BLOCK, DEFAULT_BLOCKLIST);
    }

    public static void saveBlocklist(Context c, String text) {
        sp(c).edit().putString(KEY_BLOCK, text).apply();
    }

    public static Set<String> blocklist(Context c) {
        Set<String> out = new HashSet<>();
        for (String s : blocklistText(c).split("[,\\s]+")) {
            String t = s.trim().toLowerCase();
            if (!t.isEmpty()) out.add(t);
        }
        return out;
    }

    /** Blocked if listed, or package name clearly indicates bank/pay/wallet/password. */
    public static boolean isBlocked(Context c, String pkg) {
        if (pkg == null) return false;
        String p = pkg.toLowerCase();
        if (blocklist(c).contains(p)) return true;
        String[] keywords = {"bank", "wallet", "password", "passwd", "unionpay",
                "alipay", "keepass", "bitwarden", "lastpass", "onepassword"};
        for (String k : keywords) {
            if (p.contains(k)) return true;
        }
        return false;
    }

    public static boolean ttsOn(Context c) {
        return sp(c).getBoolean(KEY_TTS, true);
    }

    public static void setTtsOn(Context c, boolean on) {
        sp(c).edit().putBoolean(KEY_TTS, on).apply();
    }

    /** Phase-2 代操作 master switch. DEFAULT OFF (user 2026-12-22:
     *  approved building it, "先别着急操作"): nothing may act until
     *  the user turns this on AND enables the accessibility service. */
    public static boolean controlOn(Context c) {
        return sp(c).getBoolean(KEY_CONTROL, false);
    }

    public static void setControlOn(Context c, boolean on) {
        sp(c).edit().putBoolean(KEY_CONTROL, on).apply();
    }

    static final String[] IGNORED_PACKAGES = {
            "com.shuaige.floating", "com.android.systemui", "android"};

    public static boolean isIgnored(String pkg) {
        return pkg != null && Arrays.asList(IGNORED_PACKAGES).contains(pkg);
    }
}
