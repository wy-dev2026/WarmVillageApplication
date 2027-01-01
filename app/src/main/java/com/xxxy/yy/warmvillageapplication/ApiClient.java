package com.xxxy.yy.warmvillageapplication;

import android.os.Handler;
import android.os.Looper;

import org.json.JSONObject;

import java.io.ByteArrayOutputStream;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * 轻量网络层：HttpURLConnection + org.json + 手动维持 JSESSIONID。
 * 后端业务失败也返回 HTTP 200（code 非 0），这里统一按 code 判定成功与否。
 */
public final class ApiClient {

    public interface Cb {
        void ok(JSONObject res);

        void fail(String msg);
    }

    private static final ExecutorService POOL = Executors.newFixedThreadPool(4);
    private static final Handler MAIN = new Handler(Looper.getMainLooper());
    private static final Pattern SID_PATTERN = Pattern.compile("JSESSIONID=([^;]+)");

    private ApiClient() {
    }

    public static void get(String path, Cb cb) {
        request("GET", path, null, cb);
    }

    public static void post(String path, JSONObject body, Cb cb) {
        request("POST", path, body == null ? new JSONObject() : body, cb);
    }

    public static void post(String path, Cb cb) {
        request("POST", path, new JSONObject(), cb);
    }

    public static void put(String path, JSONObject body, Cb cb) {
        request("PUT", path, body == null ? new JSONObject() : body, cb);
    }

    /** PATCH 请求，参数拼在查询串上（与后端 doPatch 读取 query 的方式一致）。 */
    public static void patch(String path, JSONObject params, Cb cb) {
        request("PATCH", withQuery(path, params), null, cb);
    }

    /** DELETE 请求，参数拼在查询串上（与后端 doDelete 读取 query 的方式一致）。 */
    public static void delete(String path, JSONObject params, Cb cb) {
        request("DELETE", withQuery(path, params), null, cb);
    }

    private static String withQuery(String path, JSONObject params) {
        if (params == null || params.length() == 0) {
            return path;
        }
        StringBuilder sb = new StringBuilder(path);
        sb.append(path.contains("?") ? "&" : "?");
        try {
            boolean first = true;
            java.util.Iterator<String> keys = params.keys();
            while (keys.hasNext()) {
                String k = keys.next();
                if (!first) {
                    sb.append("&");
                }
                first = false;
                sb.append(java.net.URLEncoder.encode(k, "UTF-8"))
                        .append("=")
                        .append(java.net.URLEncoder.encode(params.optString(k, ""), "UTF-8"));
            }
        } catch (Exception ignored) {
        }
        return sb.toString();
    }

    private static void request(final String method, final String path, final JSONObject body, final Cb cb) {
        POOL.execute(() -> {
            HttpURLConnection conn = null;
            try {
                URL url = new URL(Session.baseUrl() + path);
                conn = (HttpURLConnection) url.openConnection();
                conn.setConnectTimeout(8000);
                conn.setReadTimeout(20000);
                conn.setRequestMethod(method);
                conn.setRequestProperty("Accept", "application/json");
                conn.setRequestProperty("Accept-Charset", "UTF-8");
                String sid = Session.getSessionId();
                if (sid != null && !sid.isEmpty()) {
                    conn.setRequestProperty("Cookie", "JSESSIONID=" + sid);
                }
                if (body != null && !"GET".equals(method)) {
                    conn.setDoOutput(true);
                    conn.setRequestProperty("Content-Type", "application/json; charset=UTF-8");
                    try (OutputStream os = conn.getOutputStream()) {
                        os.write(body.toString().getBytes(StandardCharsets.UTF_8));
                        os.flush();
                    }
                }
                int status = conn.getResponseCode();
                captureSession(conn);
                InputStream is = status >= 400 ? conn.getErrorStream() : conn.getInputStream();
                String text = readAll(is);
                if (status == 401) {
                    deliverFail(cb, "登录已过期，请重新登录");
                    return;
                }
                parseAndDeliver(text, cb);
            } catch (Exception e) {
                deliverFail(cb, friendlyError(e));
            } finally {
                if (conn != null) {
                    conn.disconnect();
                }
            }
        });
    }

    /** 上传图片：multipart/form-data，字段名 file（与后端 FileUploadServlet 一致）。 */
    public static void upload(final String path, final byte[] data, final String fileName,
                              final String mime, final Cb cb) {
        POOL.execute(() -> {
            HttpURLConnection conn = null;
            try {
                String boundary = "----WarmVillage" + System.currentTimeMillis();
                URL url = new URL(Session.baseUrl() + path);
                conn = (HttpURLConnection) url.openConnection();
                conn.setConnectTimeout(10000);
                conn.setReadTimeout(30000);
                conn.setRequestMethod("POST");
                conn.setDoOutput(true);
                conn.setRequestProperty("Accept", "application/json");
                conn.setRequestProperty("Content-Type", "multipart/form-data; boundary=" + boundary);
                String sid = Session.getSessionId();
                if (sid != null && !sid.isEmpty()) {
                    conn.setRequestProperty("Cookie", "JSESSIONID=" + sid);
                }
                try (OutputStream os = conn.getOutputStream()) {
                    String head = "--" + boundary + "\r\n"
                            + "Content-Disposition: form-data; name=\"file\"; filename=\"" + fileName + "\"\r\n"
                            + "Content-Type: " + mime + "\r\n\r\n";
                    os.write(head.getBytes(StandardCharsets.UTF_8));
                    os.write(data);
                    os.write(("\r\n--" + boundary + "--\r\n").getBytes(StandardCharsets.UTF_8));
                    os.flush();
                }
                int status = conn.getResponseCode();
                captureSession(conn);
                InputStream is = status >= 400 ? conn.getErrorStream() : conn.getInputStream();
                String text = readAll(is);
                if (status == 401) {
                    deliverFail(cb, "登录已过期，请重新登录");
                    return;
                }
                parseAndDeliver(text, cb);
            } catch (Exception e) {
                deliverFail(cb, friendlyError(e));
            } finally {
                if (conn != null) {
                    conn.disconnect();
                }
            }
        });
    }

    /** 测试任意服务器地址是否可达且确为温暖社区后端（调用公开 /ping 接口，不依赖登录态）。 */
    public static void ping(final String rawBaseUrl, final Cb cb) {
        final String base = Session.normalizeBaseUrl(rawBaseUrl);
        if (base == null) {
            deliverFail(cb, "请填写服务器地址");
            return;
        }
        POOL.execute(() -> {
            HttpURLConnection conn = null;
            try {
                URL url = new URL(base + "/ping");
                conn = (HttpURLConnection) url.openConnection();
                conn.setConnectTimeout(5000);
                conn.setReadTimeout(5000);
                conn.setRequestMethod("GET");
                conn.setRequestProperty("Accept", "application/json");
                int status = conn.getResponseCode();
                InputStream is = status >= 400 ? conn.getErrorStream() : conn.getInputStream();
                String text = readAll(is);
                if (status != 200) {
                    deliverFail(cb, "服务器返回 HTTP " + status + "，请确认地址以 /WarmVillage/api 结尾");
                    return;
                }
                JSONObject json;
                try {
                    json = new JSONObject(text);
                } catch (Exception e) {
                    deliverFail(cb, "返回内容不是温暖社区后端，请检查地址是否正确");
                    return;
                }
                if (json.optInt("code", -1) != 0) {
                    deliverFail(cb, json.optString("msg", "连接测试失败"));
                    return;
                }
                deliverOk(cb, json);
            } catch (Exception e) {
                deliverFail(cb, friendlyError(e));
            } finally {
                if (conn != null) {
                    conn.disconnect();
                }
            }
        });
    }

    private static void parseAndDeliver(String text, Cb cb) {
        try {
            JSONObject json = new JSONObject(text == null ? "" : text);
            int code = json.optInt("code", 0);
            if (code != 0) {
                String msg = json.optString("msg", "操作失败");
                if (code == 401) {
                    msg = "登录已过期，请重新登录";
                }
                deliverFail(cb, msg);
                return;
            }
            deliverOk(cb, json);
        } catch (Exception e) {
            deliverFail(cb, "服务器返回异常，请稍后重试");
        }
    }

    private static void captureSession(HttpURLConnection conn) {
        Map<String, List<String>> headers = conn.getHeaderFields();
        if (headers == null) {
            return;
        }
        for (Map.Entry<String, List<String>> entry : headers.entrySet()) {
            if (entry.getKey() != null && "Set-Cookie".equalsIgnoreCase(entry.getKey()) && entry.getValue() != null) {
                for (String value : entry.getValue()) {
                    Matcher m = SID_PATTERN.matcher(value);
                    if (m.find()) {
                        Session.saveSessionId(m.group(1));
                    }
                }
            }
        }
    }

    private static String readAll(InputStream is) throws Exception {
        if (is == null) {
            return "";
        }
        ByteArrayOutputStream bos = new ByteArrayOutputStream();
        byte[] buf = new byte[4096];
        int n;
        while ((n = is.read(buf)) != -1) {
            bos.write(buf, 0, n);
        }
        is.close();
        return new String(bos.toByteArray(), StandardCharsets.UTF_8);
    }

    private static String friendlyError(Exception e) {
        String name = e.getClass().getSimpleName();
        if (name.contains("Timeout") || name.contains("Connect") || name.contains("UnknownHost")
                || name.contains("NoRoute") || name.contains("Socket")) {
            return "网络连接失败，请检查网络或服务器地址";
        }
        if (e instanceof java.net.MalformedURLException) {
            return "服务器地址格式不正确";
        }
        String msg = e.getMessage();
        return msg == null || msg.isEmpty() ? "网络异常，请稍后重试" : msg;
    }

    private static void deliverOk(final Cb cb, final JSONObject res) {
        if (cb == null) {
            return;
        }
        MAIN.post(() -> cb.ok(res));
    }

    private static void deliverFail(final Cb cb, final String msg) {
        if (cb == null) {
            return;
        }
        MAIN.post(() -> cb.fail(msg));
    }
}
