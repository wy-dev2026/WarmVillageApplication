package com.xxxy.yy.warmvillageapplication;

import android.content.Context;
import android.content.SharedPreferences;

import org.json.JSONObject;

/** 本地会话与服务器地址配置。 */
public final class Session {

    /**
     * 默认服务器 API 地址：在 gradle.properties 的 warmvillage.apiBaseUrl 或构建参数
     * -Pwarmvillage.apiBaseUrl=... 中配置；未配置时为模拟器地址（配 adb reverse 使用）。
     */
    public static final String DEFAULT_BASE_URL = BuildConfig.DEFAULT_API_BASE_URL;

    private static SharedPreferences prefs;

    private Session() {
    }

    public static void init(Context context) {
        if (prefs == null) {
            prefs = context.getApplicationContext().getSharedPreferences("warm_village", Context.MODE_PRIVATE);
        }
    }

    private static SharedPreferences p() {
        return prefs;
    }

    public static String baseUrl() {
        String url = p().getString("base_url", defaultBaseUrl());
        if (url == null || url.trim().isEmpty()) {
            url = defaultBaseUrl();
        }
        return trimSlash(url.trim());
    }

    /** 构建时配置的默认地址（已去掉末尾斜杠）。 */
    public static String defaultBaseUrl() {
        return trimSlash(DEFAULT_BASE_URL == null ? "" : DEFAULT_BASE_URL.trim());
    }

    /**
     * 规范化用户输入的服务器地址：缺少协议自动补 http://，去掉末尾斜杠；
     * 只填了 IP:端口 时自动补全 /WarmVillage/api。
     */
    public static String normalizeBaseUrl(String raw) {
        if (raw == null) {
            return null;
        }
        String u = raw.trim();
        if (u.isEmpty()) {
            return null;
        }
        if (!u.startsWith("http://") && !u.startsWith("https://")) {
            u = "http://" + u;
        }
        u = trimSlash(u);
        int scheme = u.indexOf("://");
        String rest = scheme >= 0 ? u.substring(scheme + 3) : u;
        if (!rest.contains("/")) {
            u = u + "/WarmVillage/api";
        }
        return u;
    }

    private static String trimSlash(String u) {
        while (u.endsWith("/")) {
            u = u.substring(0, u.length() - 1);
        }
        return u;
    }

    public static void setBaseUrl(String url) {
        String v = normalizeBaseUrl(url);
        if (v == null) {
            return;
        }
        p().edit().putString("base_url", v).apply();
    }

    /** 是否是仅模拟器可用的回环/宿主机别名地址（真机无法访问）。 */
    public static boolean isLoopbackUrl(String url) {
        if (url == null) {
            return false;
        }
        String u = url.trim().toLowerCase(java.util.Locale.ROOT);
        int scheme = u.indexOf("://");
        String hostport = scheme >= 0 ? u.substring(scheme + 3) : u;
        int slash = hostport.indexOf('/');
        if (slash >= 0) {
            hostport = hostport.substring(0, slash);
        }
        int colon = hostport.indexOf(':');
        String host = colon >= 0 ? hostport.substring(0, colon) : hostport;
        return "127.0.0.1".equals(host) || "localhost".equals(host)
                || "0.0.0.0".equals(host) || "10.0.2.2".equals(host);
    }

    /** 服务器地址配置引导文案（登录页与“我的”页共用）。 */
    public static String serverGuide(String url) {
        String cur = trimSlash(url == null ? "" : url.trim());
        StringBuilder sb = new StringBuilder();
        if (isLoopbackUrl(cur)) {
            sb.append("当前地址：").append(cur).append("（仅模拟器可用，真机无法访问）\n");
            sb.append("真机配置步骤：\n");
            sb.append("1. 手机与电脑连接同一个 Wi-Fi；\n");
            sb.append("2. 电脑运行 ipconfig，查看“IPv4 地址”（如 192.168.1.100）；\n");
            sb.append("3. 把地址改成：http://192.168.1.100:8080/WarmVillage/api；\n");
            sb.append("4. 保持电脑 Tomcat 运行，并在 Windows 防火墙放行 8080 端口；\n");
            sb.append("5. 点“测试连接”，成功后保存并登录。\n");
            sb.append("雷电模拟器可继续用当前地址，电脑需执行：adb reverse tcp:8080 tcp:8080");
        } else {
            sb.append("当前地址：").append(cur).append("（真机 / 局域网地址）\n");
            sb.append("真机使用前请确认：\n");
            sb.append("1. 手机与电脑连接同一个 Wi-Fi；\n");
            sb.append("2. 电脑 Tomcat 已启动，Windows 防火墙已放行 8080 端口；\n");
            sb.append("3. 地址格式为 http://电脑IPv4:8080/WarmVillage/api；\n");
            sb.append("4. 点“测试连接”，连接成功后保存并登录。");
        }
        sb.append("\n默认地址：").append(defaultBaseUrl());
        return sb.toString();
    }

    /** 服务器根地址，如 http://127.0.0.1:8080/WarmVillage */
    public static String hostRoot() {
        String url = baseUrl();
        if (url.endsWith("/api")) {
            return url.substring(0, url.length() - 4);
        }
        return url;
    }

    /** 把后端返回的相对图片路径转换为可访问的完整地址。 */
    public static String imageUrl(String path) {
        if (path == null || path.trim().isEmpty()) {
            return null;
        }
        String p = path.trim();
        if (p.startsWith("http://") || p.startsWith("https://")) {
            return p;
        }
        if (p.startsWith("/")) {
            String root = hostRoot();
            int schemeIdx = root.indexOf("://");
            int ctxStart = root.indexOf('/', schemeIdx + 3);
            if (ctxStart > 0) {
                String origin = root.substring(0, ctxStart);
                String ctx = root.substring(ctxStart);
                // 后端返回的绝对路径已带应用上下文（如 /WarmVillage/uploads/...）
                if (p.startsWith(ctx + "/")) {
                    return origin + p;
                }
            }
            return root + p;
        }
        return hostRoot() + "/ruser/" + p;
    }

    public static String getSessionId() {
        return p().getString("sid", null);
    }

    public static void saveSessionId(String sid) {
        if (sid != null && !sid.isEmpty()) {
            p().edit().putString("sid", sid).apply();
        }
    }

    /** 用户是否开启了后台摔倒守护（默认开启，手动停止后记住状态）。 */
    public static boolean isGuardEnabled() {
        return p().getBoolean("guard_enabled", true);
    }

    public static void setGuardEnabled(boolean enabled) {
        p().edit().putBoolean("guard_enabled", enabled).apply();
    }

    /** 摔倒检测灵敏度：0 低（不易误报） / 1 中（默认） / 2 高（更易触发）。 */
    public static final int SENSITIVITY_LOW = 0;
    public static final int SENSITIVITY_MEDIUM = 1;
    public static final int SENSITIVITY_HIGH = 2;

    public static int guardSensitivity() {
        int v = p().getInt("guard_sensitivity", SENSITIVITY_MEDIUM);
        return (v == SENSITIVITY_LOW || v == SENSITIVITY_HIGH) ? v : SENSITIVITY_MEDIUM;
    }

    public static void setGuardSensitivity(int level) {
        if (level < SENSITIVITY_LOW || level > SENSITIVITY_HIGH) {
            level = SENSITIVITY_MEDIUM;
        }
        p().edit().putInt("guard_sensitivity", level).apply();
    }

    public static void saveUser(JSONObject data) {
        if (data == null) {
            return;
        }
        p().edit()
                .putLong("user_id", data.optLong("id", 0))
                .putString("username", data.optString("username", ""))
                .putString("real_name", data.optString("realName", ""))
                .putString("phone", data.optString("phone", ""))
                .putString("role", data.optString("role", ""))
                .apply();
    }

    public static boolean isLoggedIn() {
        return p().getLong("user_id", 0) > 0;
    }

    public static long userId() {
        return p().getLong("user_id", 0);
    }

    public static String realName() {
        return p().getString("real_name", "");
    }

    public static String phone() {
        return p().getString("phone", "");
    }

    public static String role() {
        return p().getString("role", "");
    }

    public static String displayName() {
        String n = realName();
        if (n == null || n.isEmpty()) {
            n = p().getString("username", "");
        }
        return n == null || n.isEmpty() ? "居民" : n;
    }

    /** 缓存个人资料（含老人档案），用于首页问候与一键求助。 */
    public static void saveProfile(JSONObject data) {
        if (data == null) {
            return;
        }
        JSONObject elderly = data.optJSONObject("elderly");
        if (elderly == null) {
            // 家属账号没有 elderly 对象，取关联老人列表第一位，供一键求助/后台守护使用
            org.json.JSONArray linked = data.optJSONArray("linkedElderly");
            if (linked != null && linked.length() > 0) {
                elderly = linked.optJSONObject(0);
            }
        }
        SharedPreferences.Editor ed = p().edit();
        ed.putString("profile_json", data.toString());
        if (elderly != null) {
            ed.putLong("elderly_id", elderly.optLong("id", 0));
            ed.putString("elderly_name", elderly.optString("name", ""));
            ed.putString("elderly_address", elderly.optString("address", ""));
            ed.putString("elderly_phone", elderly.optString("phone", ""));
            ed.putString("grid_name", elderly.optString("gridName", ""));
            ed.putString("grid_phone", elderly.optString("gridPhone", ""));
        }
        ed.apply();
    }

    public static JSONObject profile() {
        try {
            String json = p().getString("profile_json", "");
            if (json != null && !json.isEmpty()) {
                return new JSONObject(json);
            }
        } catch (Exception ignored) {
        }
        return new JSONObject();
    }

    public static long elderlyId() {
        return p().getLong("elderly_id", 0);
    }

    public static String gridPhone() {
        return p().getString("grid_phone", "");
    }

    /** 退出登录：清除登录态与资料，保留服务器地址。 */
    public static void clear() {
        p().edit()
                .remove("sid")
                .remove("user_id")
                .remove("username")
                .remove("real_name")
                .remove("phone")
                .remove("role")
                .remove("profile_json")
                .remove("elderly_id")
                .remove("elderly_name")
                .remove("elderly_address")
                .remove("elderly_phone")
                .remove("grid_name")
                .remove("grid_phone")
                .remove("guard_enabled")
                .apply();
    }
}
