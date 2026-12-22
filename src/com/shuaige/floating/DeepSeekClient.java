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

    // v3.9 agent loop: user confirmed the TASK once; each call sees
    // a fresh screenshot + action history and returns ONE next
    // action. No magic phrase, no multi-step guessing ahead.
    private static final String CONTROL_RULES =
            "你是手机操作员，正在替用户完成任务。每轮给你当前屏幕截图、任务和已做动作，"
            + "只决定下一步一个动作，只回复JSON不要其他文字："
            + "{\"say\":\"一句话\",\"done\":false,\"action\":{\"type\":\"tap\",\"x\":500,\"y\":500,\"desc\":\"点搜索框\"}}。"
            + "任务已完成时回复{\"say\":\"完成说明\",\"done\":true}。"
            + "动作：open_app{app,desc}直接打开应用（找/打开某App必须用它，不要在桌面翻页猜图标）；"
            + "tap{x,y,desc}；swipe{x,y,x2,y2,desc}；type{text,x,y,desc}；wait{ms,desc}；back；home。"
            + "坐标屏幕千分比x0左1000右y0顶1000底，按截图估目标中心；desc中文写清目标。"
            + "先看截图判断上一步是否生效，没生效就换方法，不要重复同一个失败动作。"
            + "看不清就swipe或back换个画面，不要瞎点。没有截图时只能open_app/back/home。"
            + "绝不付款、输密码验证码、转账、删除、给别人发消息；到付款/密码界面就done=true并在say里提醒用户亲手完成。";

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


    /** v3.9 one agent-loop decision: task + action history + fresh
     *  screenshot -> single-action JSON reply. */
    public static void agentStep(final String apiKey, final String task,
                                 final List<String> actionHistory,
                                 final byte[] jpegOrNull, final Callback cb) {
        new Thread(new Runnable() {
            @Override public void run() {
                try {
                    JSONObject body = new JSONObject();
                    body.put("model", MODEL);
                    body.put("reasoning_effort", "high");
                    body.put("thinking", new JSONObject().put("type", "enabled"));
                    body.put("max_tokens", 1200);
                    JSONArray messages = new JSONArray();
                    messages.put(new JSONObject().put("role", "system")
                            .put("content", CONTROL_RULES));
                    StringBuilder prompt = new StringBuilder();
                    prompt.append("任务：").append(task).append("\n已做动作：");
                    if (actionHistory.isEmpty()) prompt.append("（还没开始）");
                    for (String h : actionHistory) prompt.append("\n- ").append(h);
                    prompt.append("\n看当前截图，决定下一步一个动作。");
                    if (jpegOrNull == null) prompt.append("（当前无截图）");
                    JSONArray content = new JSONArray();
                    content.put(new JSONObject().put("type", "text")
                            .put("text", prompt.toString()));
                    if (jpegOrNull != null && jpegOrNull.length > 0) {
                        String uri = "data:image/jpeg;base64,"
                                + Base64.encodeToString(jpegOrNull, Base64.NO_WRAP);
                        content.put(new JSONObject().put("type", "image_url")
                                .put("image_url", new JSONObject().put("url", uri)));
                    }
                    messages.put(new JSONObject().put("role", "user")
                            .put("content", content));
                    body.put("messages", messages);
                    HttpURLConnection conn = (HttpURLConnection)
                            new URL(ENDPOINT).openConnection();
                    conn.setRequestMethod("POST");
                    conn.setConnectTimeout(15000);
                    conn.setReadTimeout(60000);
                    conn.setInstanceFollowRedirects(false);
                    conn.setDoOutput(true);
                    conn.setRequestProperty("Content-Type", "application/json");
                    conn.setRequestProperty("Authorization", "Bearer " + apiKey);
                    OutputStream os = conn.getOutputStream();
                    os.write(body.toString().getBytes(StandardCharsets.UTF_8));
                    os.close();
                    int code = conn.getResponseCode();
                    InputStream in = (code >= 200 && code < 300)
                            ? conn.getInputStream() : conn.getErrorStream();
                    String resp = readAll(in);
                    conn.disconnect();
                    if (code < 200 || code >= 300) {
                        cb.onError("请求失败（HTTP " + code + "）");
                        return;
                    }
                    String text = new JSONObject(resp).getJSONArray("choices")
                            .getJSONObject(0).getJSONObject("message")
                            .getString("content").trim();
                    cb.onReply(text);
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
