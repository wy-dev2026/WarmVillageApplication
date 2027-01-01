package com.xxxy.yy.warmvillageapplication;

import android.Manifest;
import android.app.AlertDialog;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.os.Build;
import android.graphics.drawable.GradientDrawable;
import android.net.Uri;
import android.os.Bundle;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

import org.json.JSONArray;
import org.json.JSONObject;

/** 老人端首页：大字号问候 + 大卡片服务入口 + 一键求助。 */
public class MainActivity extends BaseActivity {

    private TextView tvGreeting;
    private LinearLayout reminderBanner;
    private TextView tvGridContact;
    private JSONObject reminderData;
    private boolean sendingHelp;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(buildUi());
        loadProfile();
    }

    @Override
    protected void onResume() {
        super.onResume();
        if (Session.isLoggedIn() && tvGreeting != null) {
            tvGreeting.setText("您好，" + Session.displayName());
            loadReminders();
            requestNotificationPermission();
            FallGuardService.start(this);
        }
    }

    /** 申请后台守护所需权限：通知权限（Android 13+）与相机权限（失重瞬间静默抓拍取证）。 */
    private void requestNotificationPermission() {
        java.util.List<String> need = new java.util.ArrayList<>();
        if (Build.VERSION.SDK_INT >= 33
                && checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED) {
            need.add(Manifest.permission.POST_NOTIFICATIONS);
        }
        if (checkSelfPermission(Manifest.permission.CAMERA) != PackageManager.PERMISSION_GRANTED) {
            need.add(Manifest.permission.CAMERA);
        }
        if (checkSelfPermission(Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED) {
            need.add(Manifest.permission.RECORD_AUDIO);
        }
        if (!need.isEmpty()) {
            requestPermissions(need.toArray(new String[0]), 9001);
        }
    }

    private View buildUi() {
        LinearLayout root = Ui.root(this);
        ScrollView scroll = Ui.scroll(this, null);
        LinearLayout content = Ui.vbox(this);
        content.setPadding(Ui.dp(this, 16), Ui.dp(this, 16), Ui.dp(this, 16), Ui.dp(this, 24));
        scroll.addView(content);

        // 顶部问候卡片
        LinearLayout hero = Ui.row(this);
        hero.setBackground(Ui.gradient(new int[]{0xFF1F6B57, 0xFF2E8A6D}, 24f,
                GradientDrawable.Orientation.TL_BR));
        hero.setPadding(Ui.dp(this, 20), Ui.dp(this, 20), Ui.dp(this, 16), Ui.dp(this, 20));

        LinearLayout heroText = Ui.vbox(this);
        heroText.setLayoutParams(Ui.weight(1));
        TextView eyebrow = Ui.tv(this, "长辈关怀模式", 15f, 0xCCFFFFFF, true);
        TextView title = Ui.tv(this, "您好，" + Session.displayName(), 30f, 0xFFFFFFFF, true);
        LinearLayout.LayoutParams titleLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        titleLp.topMargin = Ui.dp(this, 6);
        title.setLayoutParams(titleLp);
        tvGreeting = title;
        TextView sub = Ui.tv(this, "点下面的大卡片就能使用服务；有急事请点“一键求助”。", 17f, 0xE6FFFFFF, false);
        LinearLayout.LayoutParams subLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        subLp.topMargin = Ui.dp(this, 8);
        sub.setLayoutParams(subLp);
        heroText.addView(eyebrow);
        heroText.addView(title);
        heroText.addView(sub);
        hero.addView(heroText);

        TextView seal = Ui.tv(this, "平安", 24f, 0xFFFFFFFF, true);
        seal.setGravity(Gravity.CENTER);
        seal.setBackground(Ui.bg(0x33FFFFFF, 20f));
        LinearLayout.LayoutParams sealLp = new LinearLayout.LayoutParams(Ui.dp(this, 76), Ui.dp(this, 76));
        seal.setLayoutParams(sealLp);
        hero.addView(seal);
        content.addView(hero);

        // 社区服务站（邻里互助前置入口）
        content.addView(stationCard());

        // 吃药提醒软提示
        reminderBanner = Ui.vbox(this);
        reminderBanner.setBackground(Ui.bgStroke(this, 0xFFFFF4DE, 16f, 0xFFF0D9A8));
        reminderBanner.setPadding(Ui.dp(this, 16), Ui.dp(this, 14), Ui.dp(this, 16), Ui.dp(this, 14));
        LinearLayout.LayoutParams rbLp = Ui.matchWrap(0);
        rbLp.topMargin = Ui.dp(this, 12);
        reminderBanner.setLayoutParams(rbLp);
        TextView rbTitle = Ui.tv(this, "今天还有吃药提醒未确认", 20f, 0xFF8A5A17, true);
        TextView rbSub = Ui.tv(this, "点这里查看提醒并确认", 16f, 0xFF8A5A17, false);
        reminderBanner.addView(rbTitle);
        reminderBanner.addView(rbSub);
        reminderBanner.setVisibility(View.GONE);
        reminderBanner.setOnClickListener(v -> showRemindersDialog());
        content.addView(reminderBanner);

        // 常用服务标题
        TextView section = Ui.tv(this, "您需要什么帮助？", 24f, Ui.C_TEXT, true);
        LinearLayout.LayoutParams secLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        secLp.topMargin = Ui.dp(this, 20);
        section.setLayoutParams(secLp);
        content.addView(section);

        TextView tip = Ui.tv(this, "常用服务都在这里，点一下就能进入", 16f, Ui.C_MUTED, false);
        LinearLayout.LayoutParams tipLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        tipLp.topMargin = Ui.dp(this, 4);
        tipLp.bottomMargin = Ui.dp(this, 8);
        tip.setLayoutParams(tipLp);
        content.addView(tip);

        // 服务大卡片（2 列 2 行 + 我的）
        addCardRow(content,
                serviceCard("安", "平安守护", "查看问安、报平安、求助", Ui.C_PRIMARY, Ui.C_SOFT_GREEN,
                        () -> startActivity(new Intent(this, GuardianActivity.class))),
                serviceCard("助", "一键求助", "紧急情况，通知社区管理员", Ui.C_RED, Ui.C_SOFT_RED,
                        () -> confirmHelp()));
        addCardRow(content,
                serviceCard("康", "健康中心", "吃药提醒、血压血糖记录", Ui.C_PRIMARY, Ui.C_SOFT_GREEN,
                        () -> startActivity(new Intent(this, HealthCenterActivity.class))),
                serviceCard("餐", "社区食堂", "今日菜单、订餐、我的订餐", Ui.C_ORANGE, Ui.C_SOFT_ORANGE,
                        () -> startActivity(new Intent(this, CanteenActivity.class))));
        View mineCard = serviceCard("我", "我的", "个人资料、家属、退出登录", 0xFF5B6B62, 0xFFEDF2EF,
                () -> startActivity(new Intent(this, ProfileActivity.class)));
        LinearLayout.LayoutParams mineLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        mineLp.setMargins(Ui.dp(this, 5), Ui.dp(this, 5), Ui.dp(this, 5), Ui.dp(this, 5));
        mineCard.setLayoutParams(mineLp);
        content.addView(mineCard);

        // 网格员联系卡片
        LinearLayout contactCard = Ui.card(this);
        LinearLayout.LayoutParams ccLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        ccLp.topMargin = Ui.dp(this, 6);
        contactCard.setLayoutParams(ccLp);
        TextView cTitle = Ui.tv(this, "需要帮助？", 19f, Ui.C_TEXT, true);
        tvGridContact = Ui.tv(this, "正在读取社区网格员信息…", 17f, Ui.C_MUTED, false);
        LinearLayout.LayoutParams gcLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        gcLp.topMargin = Ui.dp(this, 6);
        tvGridContact.setLayoutParams(gcLp);
        contactCard.addView(cTitle);
        contactCard.addView(tvGridContact);
        contactCard.setOnClickListener(v -> {
            String phone = Session.gridPhone();
            if (phone == null || phone.isEmpty()) {
                Ui.toast(this, "网格员电话尚未登记，可使用一键求助");
                return;
            }
            startActivity(new Intent(Intent.ACTION_DIAL, Uri.parse("tel:" + phone)));
        });
        content.addView(contactCard);

        root.addView(scroll, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f));
        return root;
    }

    /** 首页前置的社区服务站入口，承载邻里互助的便民求助与公共报修。 */
    private View stationCard() {
        LinearLayout card = Ui.row(this);
        card.setBackground(Ui.gradient(new int[]{0xFF1D7F78, 0xFF2A9D8F}, 20f,
                GradientDrawable.Orientation.TL_BR));
        card.setElevation(Ui.dp(this, 2));
        card.setPadding(Ui.dp(this, 18), Ui.dp(this, 18), Ui.dp(this, 16), Ui.dp(this, 18));
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.topMargin = Ui.dp(this, 12);
        card.setLayoutParams(lp);

        TextView icon = Ui.tv(this, "站", 26f, 0xFFFFFFFF, true);
        icon.setGravity(Gravity.CENTER);
        icon.setBackground(Ui.bg(0x33FFFFFF, 16f));
        icon.setLayoutParams(new LinearLayout.LayoutParams(Ui.dp(this, 56), Ui.dp(this, 56)));
        card.addView(icon);

        LinearLayout texts = Ui.vbox(this);
        LinearLayout.LayoutParams tlp = new LinearLayout.LayoutParams(
                0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
        tlp.leftMargin = Ui.dp(this, 14);
        texts.setLayoutParams(tlp);
        texts.addView(Ui.tv(this, "社区服务站", 24f, 0xFFFFFFFF, true));
        TextView sub = Ui.tv(this, "邻里互助 · 便民求助 · 公共报修", 16f, 0xE6FFFFFF, false);
        LinearLayout.LayoutParams slp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        slp.topMargin = Ui.dp(this, 4);
        sub.setLayoutParams(slp);
        texts.addView(sub);
        card.addView(texts);

        card.addView(Ui.tv(this, "›", 30f, 0xFFFFFFFF, true));
        card.setClickable(true);
        card.setOnClickListener(v -> startActivity(new Intent(this, NeighborActivity.class)));
        return card;
    }

    private void addCardRow(LinearLayout parent, View left, View right) {
        LinearLayout row = Ui.row(this);
        row.setLayoutParams(new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        row.addView(left);
        row.addView(right);
        parent.addView(row);
    }

    private View serviceCard(String icon, String title, String subtitle,
                             int iconColor, int iconBg, Runnable onClick) {
        LinearLayout card = Ui.vbox(this);
        card.setBackground(Ui.bg(Ui.C_CARD, 20f));
        card.setElevation(Ui.dp(this, 2));
        card.setPadding(Ui.dp(this, 14), Ui.dp(this, 16), Ui.dp(this, 14), Ui.dp(this, 16));
        card.setMinimumHeight(Ui.dp(this, 146));
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
        lp.setMargins(Ui.dp(this, 5), Ui.dp(this, 5), Ui.dp(this, 5), Ui.dp(this, 5));
        card.setLayoutParams(lp);

        TextView iconTv = Ui.tv(this, icon, 24f, iconColor, true);
        iconTv.setGravity(Gravity.CENTER);
        iconTv.setBackground(Ui.bg(iconBg, 16f));
        iconTv.setLayoutParams(new LinearLayout.LayoutParams(Ui.dp(this, 48), Ui.dp(this, 48)));
        card.addView(iconTv);

        TextView titleTv = Ui.tv(this, title, 22f, Ui.C_TEXT, true);
        LinearLayout.LayoutParams tLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        tLp.topMargin = Ui.dp(this, 10);
        titleTv.setLayoutParams(tLp);
        card.addView(titleTv);

        TextView subTv = Ui.tv(this, subtitle, 15f, Ui.C_MUTED, false);
        LinearLayout.LayoutParams sLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        sLp.topMargin = Ui.dp(this, 4);
        subTv.setLayoutParams(sLp);
        card.addView(subTv);

        card.setClickable(true);
        card.setOnClickListener(v -> onClick.run());
        return card;
    }

    private void loadProfile() {
        ApiClient.get("/user/profile", new ApiClient.Cb() {
            @Override
            public void ok(JSONObject res) {
                JSONObject data = res.optJSONObject("data");
                Session.saveProfile(data);
                if (data != null) {
                    Session.saveUser(data);
                }
                tvGreeting.setText("您好，" + Session.displayName());
                String gridName = "";
                String gridPhone = Session.gridPhone();
                JSONObject elderly = data == null ? null : data.optJSONObject("elderly");
                if (elderly != null) {
                    gridName = elderly.optString("gridName", "");
                }
                if (!gridPhone.isEmpty()) {
                    tvGridContact.setText("社区网格员：" + (gridName.isEmpty() ? "" : gridName + " ")
                            + gridPhone + "（点击拨打）");
                } else {
                    tvGridContact.setText("网格员电话尚未登记，有急事请使用一键求助");
                }
            }

            @Override
            public void fail(String msg) {
                tvGridContact.setText("暂未读取到网格员信息，请检查网络");
                handleError(msg);
            }
        });
    }

    private void loadReminders() {
        ApiClient.get("/user/reminders", new ApiClient.Cb() {
            @Override
            public void ok(JSONObject res) {
                reminderData = res.optJSONObject("data");
                boolean unconfirmed = reminderData != null && reminderData.optBoolean("unconfirmedMedicineToday", false);
                reminderBanner.setVisibility(unconfirmed ? View.VISIBLE : View.GONE);
            }

            @Override
            public void fail(String msg) {
                // 首页提醒为软提示，失败不打扰老人
            }
        });
    }

    private void showRemindersDialog() {
        if (reminderData == null) {
            loadReminders();
        }
        if (reminderData == null) {
            Ui.toast(this, "正在读取提醒，请稍后再点");
            return;
        }
        ScrollView sv = new ScrollView(this);
        LinearLayout box = Ui.vbox(this);
        box.setPadding(Ui.dp(this, 18), Ui.dp(this, 8), Ui.dp(this, 18), Ui.dp(this, 8));

        JSONArray rules = reminderData.optJSONArray("reminders");
        if (rules != null && rules.length() > 0) {
            box.addView(Ui.tv(this, "我的健康提醒", 19f, Ui.C_PRIMARY, true));
            for (int i = 0; i < rules.length(); i++) {
                JSONObject r = rules.optJSONObject(i);
                if (r == null) {
                    continue;
                }
                TextView line = Ui.tv(this, "【" + r.optString("type") + "】" + r.optString("content"),
                        17f, Ui.C_TEXT, false);
                LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                        ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
                lp.topMargin = Ui.dp(this, 6);
                line.setLayoutParams(lp);
                box.addView(line);
            }
        }

        JSONArray tasks = reminderData.optJSONArray("tasks");
        if (tasks != null && tasks.length() > 0) {
            TextView th = Ui.tv(this, "最近提醒任务", 19f, Ui.C_PRIMARY, true);
            LinearLayout.LayoutParams thLp = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            thLp.topMargin = Ui.dp(this, 16);
            th.setLayoutParams(thLp);
            box.addView(th);
            int shown = 0;
            for (int i = 0; i < tasks.length() && shown < 10; i++) {
                final JSONObject task = tasks.optJSONObject(i);
                if (task == null) {
                    continue;
                }
                shown++;
                LinearLayout row = Ui.row(this);
                LinearLayout.LayoutParams rLp = new LinearLayout.LayoutParams(
                        ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
                rLp.topMargin = Ui.dp(this, 8);
                row.setLayoutParams(rLp);

                String time = task.optString("planTime", "");
                if (time.length() > 16) {
                    time = time.substring(0, 16);
                }
                String status = task.optString("confirmStatus", "");
                TextView info = Ui.tv(this, time + "  " + task.optString("remark", "提醒")
                        + "\n状态：" + (status.isEmpty() ? "待确认" : status), 16f, Ui.C_TEXT, false);
                info.setLayoutParams(Ui.weight(1));
                row.addView(info);
                if (!"已确认".equals(status)) {
                    TextView btn = Ui.smallButton(this, "我已确认", Ui.C_PRIMARY, 0xFFFFFFFF);
                    btn.setOnClickListener(v -> confirmTask(task.optLong("id", 0)));
                    LinearLayout.LayoutParams bLp = new LinearLayout.LayoutParams(
                            ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
                    bLp.leftMargin = Ui.dp(this, 10);
                    btn.setLayoutParams(bLp);
                    row.addView(btn);
                }
                box.addView(row);
            }
        }

        if ((rules == null || rules.length() == 0) && (tasks == null || tasks.length() == 0)) {
            box.addView(Ui.tv(this, "暂无健康提醒", 18f, Ui.C_MUTED, false));
        }

        sv.addView(box);
        new AlertDialog.Builder(this)
                .setTitle("健康提醒")
                .setView(sv)
                .setPositiveButton("关闭", null)
                .show();
    }

    private void confirmTask(long taskId) {
        if (taskId <= 0) {
            return;
        }
        JSONObject body = new JSONObject();
        try {
            body.put("taskId", taskId);
        } catch (Exception ignored) {
        }
        ApiClient.post("/user/reminders", body, new ApiClient.Cb() {
            @Override
            public void ok(JSONObject res) {
                Ui.toast(MainActivity.this, "已确认，家人和社区可以放心了");
                loadReminders();
            }

            @Override
            public void fail(String msg) {
                handleError(msg);
            }
        });
    }

    private void confirmHelp() {
        if (sendingHelp) {
            return;
        }
        Ui.confirm(this, "确定要紧急求救吗？",
                "点击后立即通知社区管理员和网格员。\n没有紧急情况请点“我再想想”。",
                "确定紧急求救", "我再想想", this::sendHelp);
    }

    private void sendHelp() {
        long elderlyId = Session.elderlyId();
        if (elderlyId <= 0) {
            // 还没拉到档案时先补拉一次
            ApiClient.get("/user/profile", new ApiClient.Cb() {
                @Override
                public void ok(JSONObject res) {
                    Session.saveProfile(res.optJSONObject("data"));
                    if (Session.elderlyId() > 0) {
                        sendHelp();
                    } else {
                        Ui.alert(MainActivity.this, "提示", "未找到您的老人档案，请联系社区网格员。");
                    }
                }

                @Override
                public void fail(String msg) {
                    handleError(msg);
                }
            });
            return;
        }
        sendingHelp = true;
        JSONObject body = new JSONObject();
        try {
            body.put("action", "selfHelp");
            body.put("elderlyId", elderlyId);
        } catch (Exception ignored) {
        }
        ApiClient.post("/guardian/emergency-tickets", body, new ApiClient.Cb() {
            @Override
            public void ok(JSONObject res) {
                sendingHelp = false;
                Ui.alert(MainActivity.this, "求助已发送",
                        "已通知社区管理员和网格员，请保持电话畅通。\n系统不会自动拨打 120，如情况危急请直接拨打 120。");
            }

            @Override
            public void fail(String msg) {
                sendingHelp = false;
                Ui.alert(MainActivity.this, "求助发送失败", msg + "\n如情况危急请直接拨打 120。");
            }
        });
    }
}
