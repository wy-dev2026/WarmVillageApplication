package com.xxxy.yy.warmvillageapplication;

import android.content.Intent;
import android.os.Bundle;
import android.view.View;
import android.widget.EditText;
import android.widget.TextView;

import org.json.JSONObject;

/** 老人端登录页。 */
public class LoginActivity extends BaseActivity {

    private EditText etUsername;
    private EditText etPassword;
    private TextView btnLogin;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        Session.init(this);
        // 已登录则直接进入首页（会话失效时首页会引导重新登录）
        if (Session.isLoggedIn()) {
            startActivity(new Intent(this, MainActivity.class));
            finish();
            return;
        }
        setContentView(R.layout.activity_login);

        etUsername = findViewById(R.id.etUsername);
        etPassword = findViewById(R.id.etPassword);
        btnLogin = findViewById(R.id.btnLogin);
        TextView tvToggle = findViewById(R.id.tvServerToggle);
        View serverBox = findViewById(R.id.serverBox);
        EditText etServer = findViewById(R.id.etServer);
        TextView tvServerGuide = findViewById(R.id.tvServerGuide);
        TextView btnSaveServer = findViewById(R.id.btnSaveServer);
        TextView btnTestServer = findViewById(R.id.btnTestServer);

        etUsername.setText("13800000001");
        etPassword.setText("elder123");
        etServer.setText(Session.baseUrl());
        tvServerGuide.setText(Session.serverGuide(Session.baseUrl()));

        tvToggle.setOnClickListener(v -> {
            if (serverBox.getVisibility() == View.VISIBLE) {
                serverBox.setVisibility(View.GONE);
                tvToggle.setText("服务器设置（点击展开）");
            } else {
                serverBox.setVisibility(View.VISIBLE);
                tvToggle.setText("服务器设置（点击收起）");
                tvServerGuide.setText(Session.serverGuide(etServer.getText().toString()));
            }
        });

        btnSaveServer.setOnClickListener(v -> {
            String url = Session.normalizeBaseUrl(etServer.getText().toString());
            if (url == null) {
                Ui.toast(this, "请填写服务器地址");
                return;
            }
            Session.setBaseUrl(url);
            etServer.setText(Session.baseUrl());
            tvServerGuide.setText(Session.serverGuide(Session.baseUrl()));
            Ui.toast(this, "服务器地址已保存");
        });

        btnTestServer.setOnClickListener(v -> {
            final String url = Session.normalizeBaseUrl(etServer.getText().toString());
            if (url == null) {
                Ui.toast(this, "请填写服务器地址");
                return;
            }
            etServer.setText(url);
            tvServerGuide.setText(Session.serverGuide(url));
            btnTestServer.setEnabled(false);
            btnTestServer.setText("正在测试连接…");
            ApiClient.ping(url, new ApiClient.Cb() {
                @Override
                public void ok(JSONObject res) {
                    btnTestServer.setEnabled(true);
                    btnTestServer.setText("测试连接");
                    Ui.alert(LoginActivity.this, "连接成功",
                            "已成功连接到温暖社区后端：\n" + url
                                    + "\n\n请点击“保存地址”后再登录。");
                }

                @Override
                public void fail(String msg) {
                    btnTestServer.setEnabled(true);
                    btnTestServer.setText("测试连接");
                    StringBuilder tip = new StringBuilder();
                    tip.append("无法连接：\n").append(url).append("\n原因：").append(msg);
                    if (Session.isLoopbackUrl(url)) {
                        tip.append("\n\n当前是模拟器地址（127.0.0.1），真机无法访问，请改成电脑的局域网 IP。");
                    }
                    tip.append("\n\n请检查：\n1. 地址是否以 /WarmVillage/api 结尾；\n2. 手机与电脑是否在同一 Wi-Fi；\n3. 电脑 Tomcat 是否启动；\n4. Windows 防火墙是否放行 8080 端口。");
                    Ui.alert(LoginActivity.this, "连接失败", tip.toString());
                }
            });
        });

        btnLogin.setOnClickListener(v -> login());
        etPassword.setOnEditorActionListener((v, actionId, event) -> {
            login();
            return true;
        });
    }

    private void login() {
        EditText etServer = findViewById(R.id.etServer);
        String serverUrl = Session.normalizeBaseUrl(etServer.getText().toString());
        if (serverUrl == null) {
            Ui.alert(this, "提示", "请先在“服务器设置”中填写服务器地址");
            return;
        }
        Session.setBaseUrl(serverUrl);
        etServer.setText(Session.baseUrl());
        String username = etUsername.getText().toString().trim();
        String password = etPassword.getText().toString().trim();
        if (username.isEmpty() || password.isEmpty()) {
            Ui.alert(this, "提示", "请输入账号和密码");
            return;
        }
        btnLogin.setEnabled(false);
        btnLogin.setText("登录中…");
        JSONObject body = new JSONObject();
        try {
            body.put("username", username);
            body.put("password", password);
        } catch (Exception ignored) {
        }
        ApiClient.post("/auth/login", body, new ApiClient.Cb() {
            @Override
            public void ok(JSONObject res) {
                Session.saveUser(res.optJSONObject("data"));
                btnLogin.setEnabled(true);
                btnLogin.setText("登 录");
                startActivity(new Intent(LoginActivity.this, MainActivity.class));
                finish();
            }

            @Override
            public void fail(String msg) {
                btnLogin.setEnabled(true);
                btnLogin.setText("登 录");
                Ui.alert(LoginActivity.this, "登录失败", msg);
            }
        });
    }
}
