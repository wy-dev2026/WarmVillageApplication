package com.xxxy.yy.warmvillageapplication;

import android.content.Intent;

import androidx.appcompat.app.AppCompatActivity;

/** 公共基类：统一处理登录过期跳转与错误提示。 */
public abstract class BaseActivity extends AppCompatActivity {

    /** 处理网络/业务错误；登录过期时跳回登录页。 */
    protected void handleError(String msg) {
        if (isFinishing()) {
            return;
        }
        if (msg != null && msg.contains("登录已过期")) {
            Session.clear();
            Ui.toast(this, "登录已过期，请重新登录");
            startActivity(new Intent(this, LoginActivity.class));
            finish();
            return;
        }
        Ui.toast(this, msg == null || msg.isEmpty() ? "操作失败，请稍后重试" : msg);
    }
}
