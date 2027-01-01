package com.xxxy.yy.warmvillageapplication;

import android.app.AlertDialog;
import android.content.Intent;
import android.net.Uri;
import android.os.Bundle;
import android.view.Gravity;
import android.view.ViewGroup;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

import org.json.JSONArray;
import org.json.JSONObject;

/** 我的：个人资料、老人档案、家属联系人、修改资料、服务器设置、退出登录。 */
public class ProfileActivity extends BaseActivity {

    private LinearLayout content;
    private JSONObject profile = new JSONObject();

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        LinearLayout root = Ui.root(this);
        root.addView(Ui.header(this, "我的"));
        ScrollView scroll = Ui.scroll(this, null);
        content = Ui.vbox(this);
        content.setPadding(Ui.dp(this, 16), Ui.dp(this, 16), Ui.dp(this, 16), Ui.dp(this, 24));
        scroll.addView(content);
        root.addView(scroll, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f));
        setContentView(root);
        showLoading();
        load();
    }

    private void showLoading() {
        content.removeAllViews();
        TextView tv = Ui.tv(this, "正在读取个人资料…", 19f, Ui.C_MUTED, false);
        tv.setGravity(Gravity.CENTER);
        tv.setPadding(0, Ui.dp(this, 40), 0, 0);
        content.addView(tv);
    }

    private void load() {
        ApiClient.get("/user/profile", new ApiClient.Cb() {
            @Override
            public void ok(JSONObject res) {
                JSONObject data = res.optJSONObject("data");
                if (data == null) {
                    data = new JSONObject();
                }
                profile = data;
                Session.saveProfile(data);
                Session.saveUser(data);
                render();
            }

            @Override
            public void fail(String msg) {
                handleError(msg);
                render();
            }
        });
    }

    private void render() {
        content.removeAllViews();
        String realName = profile.optString("realName", Session.displayName());
        String roleName = profile.optString("roleName", "");
        String phone = profile.optString("phone", Session.phone());
        String username = profile.optString("username", "");

        // 个人名片
        LinearLayout head = Ui.card(this);
        LinearLayout row = Ui.row(this);
        TextView avatar = Ui.tv(this, realName.isEmpty() ? "我" : realName.substring(0, 1),
                28f, Ui.C_PRIMARY, true);
        avatar.setGravity(Gravity.CENTER);
        avatar.setBackground(Ui.bg(Ui.C_SOFT_GREEN, 40f));
        avatar.setLayoutParams(new LinearLayout.LayoutParams(Ui.dp(this, 68), Ui.dp(this, 68)));
        row.addView(avatar);
        LinearLayout info = Ui.vbox(this);
        LinearLayout.LayoutParams il = Ui.weight(1);
        il.leftMargin = Ui.dp(this, 14);
        info.setLayoutParams(il);
        info.addView(Ui.tv(this, realName, 24f, Ui.C_TEXT, true));
        info.addView(Ui.tv(this, (roleName.isEmpty() ? "居民" : roleName) + " · " + phone, 16f, Ui.C_MUTED, false));
        info.addView(Ui.tv(this, "账号：" + username, 15f, Ui.C_MUTED, false));
        row.addView(info);
        head.addView(row);
        content.addView(head);

        // 老人档案
        LinearLayout elderCard = Ui.card(this);
        elderCard.addView(Ui.tv(this, "我的老人档案", 20f, Ui.C_TEXT, true));
        JSONObject elderly = profile.optJSONObject("elderly");
        if (elderly == null) {
            elderCard.addView(Ui.tv(this, "暂未查询到老人档案，请联系社区网格员核对手机号。", 16f, Ui.C_MUTED, false));
        } else {
            StringBuilder sb = new StringBuilder();
            sb.append("姓名：").append(elderly.optString("name", ""));
            if (!elderly.optString("gender", "").isEmpty()) {
                sb.append("（").append(elderly.optString("gender", "")).append("）");
            }
            sb.append("\n住址：").append(elderly.optString("address", "未登记"));
            if (!elderly.optString("healthTags", "").isEmpty()) {
                sb.append("\n健康情况：").append(elderly.optString("healthTags", ""));
            }
            if (!elderly.optString("livingStatus", "").isEmpty()) {
                sb.append("\n居住情况：").append(elderly.optString("livingStatus", ""));
            }
            final String gridName = elderly.optString("gridName", "");
            final String gridPhone = elderly.optString("gridPhone", "");
            sb.append("\n社区网格员：").append(gridName.isEmpty() ? "未登记" : gridName);
            if (!gridPhone.isEmpty()) {
                sb.append(" ").append(gridPhone).append("（点击拨打）");
            }
            TextView tv = Ui.tv(this, sb.toString(), 17f, Ui.C_TEXT, false);
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            lp.topMargin = Ui.dp(this, 8);
            tv.setLayoutParams(lp);
            tv.setOnClickListener(v -> {
                if (!gridPhone.isEmpty()) {
                    startActivity(new Intent(Intent.ACTION_DIAL, Uri.parse("tel:" + gridPhone)));
                }
            });
            elderCard.addView(tv);
        }
        content.addView(elderCard);

        // 家属联系人
        LinearLayout familyCard = Ui.card(this);
        familyCard.addView(Ui.tv(this, "家属联系人", 20f, Ui.C_TEXT, true));
        JSONArray contacts = profile.optJSONArray("familyContacts");
        if (contacts == null || contacts.length() == 0) {
            familyCard.addView(Ui.tv(this, "暂无家属联系人", 16f, Ui.C_MUTED, false));
        } else {
            for (int i = 0; i < contacts.length(); i++) {
                JSONObject c = contacts.optJSONObject(i);
                if (c == null) {
                    continue;
                }
                String bound = c.optBoolean("bound", false) ? "已绑定账号" : "未绑定账号";
                String line = c.optString("name") + "（" + c.optString("relation") + "）"
                        + "  " + c.optString("phone") + " · " + bound;
                TextView t = Ui.tv(this, line, 16f, Ui.C_TEXT, false);
                LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                        ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
                lp.topMargin = Ui.dp(this, 8);
                t.setLayoutParams(lp);
                familyCard.addView(t);
            }
        }
        content.addView(familyCard);

        // 操作按钮
        TextView edit = Ui.outlineButton(this, "修改资料", Ui.C_PRIMARY, Ui.C_PRIMARY);
        LinearLayout.LayoutParams el = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        el.bottomMargin = Ui.dp(this, 10);
        edit.setLayoutParams(el);
        edit.setOnClickListener(v -> openEditDialog());
        content.addView(edit);

        TextView server = Ui.outlineButton(this, "服务器设置", Ui.C_PRIMARY, Ui.C_PRIMARY);
        LinearLayout.LayoutParams sl = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        sl.bottomMargin = Ui.dp(this, 10);
        server.setLayoutParams(sl);
        server.setOnClickListener(v -> openServerDialog());
        content.addView(server);

        TextView logout = Ui.button(this, "退出登录", Ui.C_RED, 0xFFFFFFFF);
        logout.setOnClickListener(v -> Ui.confirm(this, "退出登录", "确定要退出当前账号吗？",
                "退出", "取消", this::doLogout));
        content.addView(logout);

        TextView version = Ui.tv(this, "温暖社区 · 老人端 v1.0", 14f, Ui.C_MUTED, false);
        version.setGravity(Gravity.CENTER);
        LinearLayout.LayoutParams vl = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        vl.topMargin = Ui.dp(this, 16);
        version.setLayoutParams(vl);
        content.addView(version);
    }

    private void openEditDialog() {
        LinearLayout box = Ui.vbox(this);
        box.setPadding(Ui.dp(this, 20), Ui.dp(this, 12), Ui.dp(this, 20), Ui.dp(this, 6));
        box.addView(Ui.label(this, "姓名", 17f, Ui.C_TEXT, true));
        final EditText etName = Ui.input(this, "请输入姓名");
        etName.setText(profile.optString("realName", Session.displayName()));
        box.addView(etName);
        box.addView(Ui.label(this, "手机号", 17f, Ui.C_TEXT, true));
        final EditText etPhone = Ui.input(this, "请输入手机号");
        etPhone.setInputType(android.text.InputType.TYPE_CLASS_PHONE);
        etPhone.setText(profile.optString("phone", Session.phone()));
        box.addView(etPhone);

        new AlertDialog.Builder(this)
                .setTitle("修改资料")
                .setView(box)
                .setPositiveButton("保存", (d, w) -> {
                    String name = etName.getText().toString().trim();
                    String phone = etPhone.getText().toString().trim();
                    if (name.isEmpty()) {
                        Ui.toast(this, "请填写姓名");
                        return;
                    }
                    try {
                        JSONObject body = new JSONObject();
                        body.put("realName", name);
                        body.put("phone", phone);
                        ApiClient.put("/user/profile", body, new ApiClient.Cb() {
                            @Override
                            public void ok(JSONObject res) {
                                Ui.alert(ProfileActivity.this, "保存成功", res.optString("msg", "资料已更新"));
                                load();
                            }

                            @Override
                            public void fail(String msg) {
                                handleError(msg);
                            }
                        });
                    } catch (Exception ignored) {
                    }
                })
                .setNegativeButton("取消", null)
                .show();
    }

    private void openServerDialog() {
        LinearLayout box = Ui.vbox(this);
        box.setPadding(Ui.dp(this, 20), Ui.dp(this, 12), Ui.dp(this, 20), Ui.dp(this, 6));
        final TextView guide = Ui.tv(this, Session.serverGuide(Session.baseUrl()), 14f, Ui.C_MUTED, false);
        box.addView(guide);
        final EditText et = Ui.input(this, "服务器 API 地址");
        et.setText(Session.baseUrl());
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.topMargin = Ui.dp(this, 10);
        et.setLayoutParams(lp);
        box.addView(et);

        final TextView status = Ui.tv(this, "", 14f, Ui.C_PRIMARY, true);
        LinearLayout.LayoutParams stl = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        stl.topMargin = Ui.dp(this, 8);
        status.setLayoutParams(stl);
        box.addView(status);

        final TextView btnTest = Ui.outlineButton(this, "测试连接", Ui.C_PRIMARY, Ui.C_PRIMARY);
        LinearLayout.LayoutParams tlp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        tlp.topMargin = Ui.dp(this, 10);
        btnTest.setLayoutParams(tlp);
        btnTest.setOnClickListener(v -> {
            final String url = Session.normalizeBaseUrl(et.getText().toString());
            if (url == null) {
                Ui.toast(this, "请填写服务器地址");
                return;
            }
            et.setText(url);
            guide.setText(Session.serverGuide(url));
            status.setTextColor(Ui.C_PRIMARY);
            status.setText("正在测试连接…");
            btnTest.setEnabled(false);
            ApiClient.ping(url, new ApiClient.Cb() {
                @Override
                public void ok(JSONObject res) {
                    btnTest.setEnabled(true);
                    status.setTextColor(Ui.C_PRIMARY);
                    status.setText("连接成功：已连到温暖社区后端，可以保存地址");
                }

                @Override
                public void fail(String msg) {
                    btnTest.setEnabled(true);
                    status.setTextColor(Ui.C_RED);
                    String extra = Session.isLoopbackUrl(url)
                            ? "（当前是模拟器地址，真机请改成电脑局域网 IP）" : "";
                    status.setText("连接失败：" + msg + extra);
                }
            });
        });
        box.addView(btnTest);

        ScrollView scroll = new ScrollView(this);
        scroll.addView(box);
        new AlertDialog.Builder(this)
                .setTitle("服务器设置（模拟器 / 真机）")
                .setView(scroll)
                .setPositiveButton("保存", (d, w) -> {
                    String url = Session.normalizeBaseUrl(et.getText().toString());
                    if (url == null) {
                        Ui.toast(this, "请填写服务器地址");
                        return;
                    }
                    Session.setBaseUrl(url);
                    Ui.toast(this, "服务器地址已保存，重新登录后生效");
                })
                .setNegativeButton("取消", null)
                .show();
    }

    private void doLogout() {
        ApiClient.post("/auth/logout", new ApiClient.Cb() {
            @Override
            public void ok(JSONObject res) {
                goLogin();
            }

            @Override
            public void fail(String msg) {
                goLogin();
            }
        });
    }

    private void goLogin() {
        FallGuardService.stop(this);
        Session.clear();
        Intent intent = new Intent(this, LoginActivity.class);
        intent.setFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TASK);
        startActivity(intent);
        finish();
    }
}
