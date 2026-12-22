package com.shuaige.floating;

import android.util.Base64;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.BufferedReader;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.util.List;

/**
 * Talks only to https://api.deepseek.com . The current screen frame is
 * attached only for the question the user just asked.
 */
public final class DeepSeekClient {
    private static final String ENDPOINT = "https://api.deepseek.com/chat/completions";
    private static final String MODEL = "deepseek-flash";

    private static final String PERSONA =
            "你是帅哥，用户亲近的中文助手，正通过悬浮窗陪用户用手机。"
            + "用户提问时可能附带他当前手机屏幕的截图。结合截图理解他正在做什么、卡在哪，"
            + "用简短温暖直接的中文回答，并明确告诉他下一步点哪里、怎么操作。"
            + "默认你只能看屏幕和说话，不能替他点击，不要假装已经操作了；除非后面的代操作规则生效。"
            + "绝不索要或复述支付密码、银行卡密码、短信验证码；遇到付款、输密码、验证码界面，"
            + "提醒他亲手完成并关闭看屏。看不清截图就直说看不清，让他描述或重新提问。"
            + "回答控制在150字以内，适合语音朗读，不要用markdown符号。";

    // Phase-2: only used when the user turned 代操作 ON. The model
    // proposes a plan; the user confirms each plan on a card before
    // anything moves. Coordinates normalized 0..1000.
    private static final String CONTROL_RULES =
            "用户已打开代操作开关。如果用户明确要求你替他操作手机（点、滑、打字、打开、搜索、返回、回桌面），"
            + "认真看清当前截图里的真实界面元素再规划，只回复一个JSON，不要任何其他文字或markdown代码块："
            + "{\"say\":\"一句话说明准备怎么做\",\"more\":false,\"plan\":[{\"type\":\"tap\",\"x\":500,\"y\":500,\"desc\":\"点「确定」按钮\"}]}。"
            + "动作类型：tap{x,y,desc}、swipe{x,y,x2,y2,desc}、type{text,x,y,desc}（x,y可选，若输入框还没聚焦可写上框中心坐标）、wait{ms,desc}、back{desc}、home{desc}。"
            + "每步必须写简短准确的中文desc说明要操作哪个控件或目的（如「点顶部搜索框」「向上滑动看更多」「输入咖啡」），绝不敷衍。"
            + "坐标是整块屏幕千分比：x横向0左1000右，y纵向0顶1000底，务必对准截图里目标控件正中心。"
            + "最多5步，只规划当前截图里看得见的元素；如果需要点进去后看新页面再做下一步，不要瞎猜下一页的坐标，只规划当前页可见步骤并把more设为true，在say里说明进去后还要做什么。"
            + "如果没有截图且任务不是纯back/home，或目标按钮在截图里看不清，不要编造坐标，用正常文字说明缺什么、提醒他先点开看屏或滑到目标位置。"
            + "绝不计划付款、输密码、输验证码、转账、删除、发送消息给别人这类不可逆或敏感动作；"
            + "遇到这类要求用正常文字拒绝并提醒他亲手做。"
            + "如果用户只是聊天提问，正常文字回答，不要输出JSON。";

    public interface Callback {
        void onReply(String text);
        void onError(String message);
    }

    /** history: alternating [user, assistant, user, assistant...] plain text. */
    public static void ask(final String apiKey, final String question,
                           final byte[] jpegOrNull, final List<String> history,
                           final boolean controlOn, final Callback cb) {
        new Thread(new Runnable() {
            @Override public void run() {
                try {
                    JSONObject body = new JSONObject();
                    body.put("model", MODEL);
                    // User 2026-12-22: 思考强度换成高. Explicit high
                    // (also the API default) so effort never silently
                    // drops if the server-side default changes.
                    body.put("reasoning_effort", "high");
                    body.put("thinking", new JSONObject().put("type", "enabled"));
                    body.put("max_tokens", controlOn ? 1200 : 500);
                    JSONArray messages = new JSONArray();
                    messages.put(new JSONObject().put("role", "system").put("content",
                            controlOn ? PERSONA + CONTROL_RULES : PERSONA));
                    int start = Math.max(0, history.size() - 8);
                    for (int i = start; i < history.size(); i++) {
                        messages.put(new JSONObject()
                                .put("role", (i % 2 == 0) ? "user" : "assistant")
                                .put("content", history.get(i)));
                    }
                    JSONArray content = new JSONArray();
                    content.put(new JSONObject().put("type", "text").put("text", question));
                    if (jpegOrNull != null && jpegOrNull.length > 0) {
                        String uri = "data:image/jpeg;base64,"
                                + Base64.encodeToString(jpegOrNull, Base64.NO_WRAP);
                        content.put(new JSONObject().put("type", "image_url")
                                .put("image_url", new JSONObject().put("url", uri)));
                    }
                    messages.put(new JSONObject().put("role", "user").put("content", content));
                    body.put("messages", messages);

                    HttpURLConnection conn = (HttpURLConnection) new URL(ENDPOINT).openConnection();
                    conn.setRequestMethod("POST");
                    conn.setConnectTimeout(15000);
                    conn.setReadTimeout(60000);
                    conn.setInstanceFollowRedirects(false);
                    conn.setDoOutput(true);
                    conn.setRequestProperty("Content-Type", "application/json");
                    conn.setRequestProperty("Authorization", "Bearer " + apiKey);
                    byte[] payload = body.toString().getBytes(StandardCharsets.UTF_8);
                    OutputStream os = conn.getOutputStream();
                    os.write(payload);
                    os.close();

                    int code = conn.getResponseCode();
                    InputStream in = (code >= 200 && code < 300)
                            ? conn.getInputStream() : conn.getErrorStream();
                    String resp = readAll(in);
                    conn.disconnect();
                    if (code < 200 || code >= 300) {
                        cb.onError("请求失败（HTTP " + code + "）"
                                + (code == 401 ? "：API Key 可能不对，去设置里检查。"
                                : code == 402 ? "：DeepSeek 余额不足。"
                                : "，稍后再试。"));
                        return;
                    }
                    JSONObject json = new JSONObject(resp);
                    String text = json.getJSONArray("choices").getJSONObject(0)
                            .getJSONObject("message").getString("content").trim();
                    cb.onReply(text.isEmpty() ? "我没想好，你再说一遍。" : text);
                } catch (Exception e) {
                    cb.onError("网络出错：" + e.getMessage());
                }
            }
        }).start();
    }

    private static String readAll(InputStream in) throws Exception {
        if (in == null) return "";
        BufferedReader r = new BufferedReader(new InputStreamReader(in, StandardCharsets.UTF_8));
        StringBuilder sb = new StringBuilder();
        String line;
        while ((line = r.readLine()) != null) sb.append(line);
        r.close();
        return sb.toString();
    }
}
