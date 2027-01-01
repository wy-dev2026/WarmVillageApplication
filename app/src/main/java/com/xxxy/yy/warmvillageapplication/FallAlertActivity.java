package com.xxxy.yy.warmvillageapplication;

import android.content.Intent;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.view.Gravity;
import android.view.ViewGroup;
import android.view.WindowManager;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

import androidx.appcompat.app.AppCompatActivity;

/** 疑似摔倒锁屏提醒页：10 秒倒计时，可取消或立即求助，超时自动通知社区。 */
public class FallAlertActivity extends AppCompatActivity {

    private static final int ALERT_SECONDS = 10;
    private int remaining = ALERT_SECONDS;
    private boolean finished = false;
    private TextView tvCountdown;
    private final Handler handler = new Handler(Looper.getMainLooper());
    private final Runnable tick = new Runnable() {
        @Override
        public void run() {
            if (finished) {
                return;
            }
            remaining--;
            if (remaining <= 0) {
                confirmNow();
                return;
            }
            if (tvCountdown != null) {
                tvCountdown.setText(String.valueOf(remaining));
            }
            handler.postDelayed(this, 1000);
        }
    };

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O_MR1) {
            setShowWhenLocked(true);
            setTurnScreenOn(true);
        }
        getWindow().addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON
                | WindowManager.LayoutParams.FLAG_TURN_SCREEN_ON
                | WindowManager.LayoutParams.FLAG_SHOW_WHEN_LOCKED);
        setContentView(buildUi());
        handler.postDelayed(tick, 1000);
    }

    @Override
    protected void onDestroy() {
        finished = true;
        handler.removeCallbacksAndMessages(null);
        super.onDestroy();
    }

    @Override
    public void onBackPressed() {
        // 必须明确选择“我没事，取消”或“立即求助”，避免误触返回取消报警
    }

    private ScrollView buildUi() {
        ScrollView scroll = new ScrollView(this);
        scroll.setBackgroundColor(0xFFFFF5F4);
        scroll.setFillViewport(true);

        LinearLayout root = Ui.vbox(this);
        root.setFitsSystemWindows(true);
        root.setPadding(Ui.dp(this, 22), Ui.dp(this, 36), Ui.dp(this, 22), Ui.dp(this, 28));
        root.setGravity(Gravity.CENTER_HORIZONTAL);

        TextView warn = Ui.tv(this, "⚠", 56f, 0xFFC22A22, true);
        warn.setGravity(Gravity.CENTER);
        root.addView(warn);

        TextView title = Ui.tv(this, "检测到疑似摔倒", 32f, 0xFFC22A22, true);
        title.setGravity(Gravity.CENTER);
        LinearLayout.LayoutParams tl = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        tl.topMargin = Ui.dp(this, 8);
        title.setLayoutParams(tl);
        root.addView(title);

        TextView sub = Ui.tv(this, "如果您现在安全，请马上点下面的绿色按钮取消", 20f, 0xFF7A4A45, true);
        sub.setGravity(Gravity.CENTER);
        LinearLayout.LayoutParams sl = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        sl.topMargin = Ui.dp(this, 12);
        sub.setLayoutParams(sl);
        root.addView(sub);

        tvCountdown = Ui.tv(this, String.valueOf(remaining), 96f, 0xFFC22A22, true);
        tvCountdown.setGravity(Gravity.CENTER);
        LinearLayout.LayoutParams cl = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        cl.topMargin = Ui.dp(this, 10);
        tvCountdown.setLayoutParams(cl);
        root.addView(tvCountdown);

        TextView cdText = Ui.tv(this, "秒后自动通知社区管理员和网格员", 20f, 0xFF7A4A45, true);
        cdText.setGravity(Gravity.CENTER);
        root.addView(cdText);

        LinearLayout info = Ui.vbox(this);
        info.setBackground(Ui.bg(0xFFFFFFFF, 16f));
        info.setPadding(Ui.dp(this, 16), Ui.dp(this, 14), Ui.dp(this, 16), Ui.dp(this, 14));
        LinearLayout.LayoutParams il = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        il.topMargin = Ui.dp(this, 18);
        info.setLayoutParams(il);
        info.addView(Ui.tv(this, "本次提醒来自手机加速度传感器（后台守护，锁屏也在检测）。\n超时后系统会自动发送摔倒求助，通知社区管理员和网格员；系统不会自动拨打 120，情况危急请直接拨打 120。",
                15f, Ui.C_MUTED, false));
        root.addView(info);

        TextView cancel = Ui.button(this, "我没事，取消", 0xFF2F7D4F, 0xFFFFFFFF);
        cancel.setTextSize(26f);
        cancel.setMinHeight(Ui.dp(this, 74));
        LinearLayout.LayoutParams cal = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        cal.topMargin = Ui.dp(this, 20);
        cancel.setLayoutParams(cal);
        cancel.setOnClickListener(v -> cancelAlert());
        root.addView(cancel);

        TextView help = Ui.button(this, "立即求助", Ui.C_RED, 0xFFFFFFFF);
        help.setTextSize(23f);
        help.setMinHeight(Ui.dp(this, 64));
        LinearLayout.LayoutParams hl = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        hl.topMargin = Ui.dp(this, 12);
        help.setLayoutParams(hl);
        help.setOnClickListener(v -> confirmNow());
        root.addView(help);

        TextView dial = Ui.outlineButton(this, "直接拨打 120", Ui.C_RED, Ui.C_RED);
        LinearLayout.LayoutParams dl = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        dl.topMargin = Ui.dp(this, 10);
        dial.setLayoutParams(dl);
        dial.setOnClickListener(v -> startActivity(new Intent(Intent.ACTION_DIAL, Uri.parse("tel:120"))));
        root.addView(dial);

        scroll.addView(root);
        return scroll;
    }

    private void cancelAlert() {
        if (finished) {
            return;
        }
        finished = true;
        handler.removeCallbacksAndMessages(null);
        startService(new Intent(this, FallGuardService.class)
                .setAction(FallGuardService.ACTION_CANCEL_ALERT));
        Ui.toast(this, "已取消，本次不报警");
        finish();
    }

    private void confirmNow() {
        if (finished) {
            return;
        }
        finished = true;
        handler.removeCallbacksAndMessages(null);
        startService(new Intent(this, FallGuardService.class)
                .setAction(FallGuardService.ACTION_CONFIRM_ALERT));
        Ui.toast(this, "正在通知社区管理员和网格员…");
        finish();
    }
}
