package com.xxxy.yy.warmvillageapplication;

import android.app.AlertDialog;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.net.Uri;
import android.os.Bundle;
import android.text.InputType;
import android.util.Base64;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

import androidx.activity.result.ActivityResultLauncher;
import androidx.activity.result.contract.ActivityResultContracts;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.ByteArrayOutputStream;
import java.io.InputStream;
import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.Locale;

/** 健康中心：左侧吃药提醒（今日任务、定点闹钟、长期规则），右侧健康档案（血压血糖录入与记录）。 */
public class HealthCenterActivity extends BaseActivity {

    private LinearLayout content;
    private ScrollView scrollView;
    private TextView tabMedicine;
    private TextView tabMetrics;
    private int tab = 0;

    // 吃药提醒数据
    private final JSONArray reminders = new JSONArray();
    private final JSONArray tasks = new JSONArray();
    private final JSONArray alarms = new JSONArray();
    private boolean unconfirmedToday = false;
    private int confirmedToday = 0;
    private String reminderError = "";
    private String alarmError = "";

    // 健康档案数据
    private final JSONArray records = new JSONArray();
    private JSONObject summary = new JSONObject();
    private int days = 30;
    private String metricError = "";
    private String metricType = "血压";
    private boolean savingMetric = false;

    // 表单草稿，切换指标类型/刷新时保留已输入内容
    private String draftSys = "";
    private String draftDia = "";
    private String draftPulse = "";
    private String draftGlucose = "";
    private String draftRemark = "";
    private EditText etSystolic;
    private EditText etDiastolic;
    private EditText etPulse;
    private EditText etGlucose;
    private EditText etRemark;
    private LinearLayout formFields;
    private TextView btnBp;
    private TextView btnGlucose;
    private TextView tvFormMsg;

    // 测量单照片 AI 识别
    private ActivityResultLauncher<String> reportLauncher;
    private boolean reportBusy = false;
    private boolean reportError = false;
    private String reportStatus = "";
    private String reportText = "";
    private JSONArray reportItems = new JSONArray();
    private TextView reportStatusTv;
    private LinearLayout reportResultBox;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        reportLauncher = registerForActivityResult(new ActivityResultContracts.GetContent(), uri -> {
            if (uri != null) {
                recognizeReport(uri);
            }
        });
        LinearLayout root = Ui.root(this);
        root.addView(Ui.header(this, "健康中心"));
        root.addView(buildTabBar());

        scrollView = Ui.scroll(this, null);
        content = Ui.vbox(this);
        content.setPadding(Ui.dp(this, 16), Ui.dp(this, 14), Ui.dp(this, 16), Ui.dp(this, 24));
        scrollView.addView(content);
        root.addView(scrollView, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f));
        setContentView(root);
        switchTab(0);
    }

    private View buildTabBar() {
        LinearLayout bar = Ui.row(this);
        bar.setBackgroundColor(Ui.C_CARD);
        bar.setPadding(Ui.dp(this, 12), Ui.dp(this, 8), Ui.dp(this, 12), Ui.dp(this, 10));
        tabMedicine = Ui.tv(this, "吃药提醒", 20f, Ui.C_PRIMARY, true);
        tabMetrics = Ui.tv(this, "健康档案", 20f, Ui.C_MUTED, true);
        for (TextView t : new TextView[]{tabMedicine, tabMetrics}) {
            t.setGravity(Gravity.CENTER);
            t.setPadding(0, Ui.dp(this, 12), 0, Ui.dp(this, 12));
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                    0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
            lp.setMargins(Ui.dp(this, 4), 0, Ui.dp(this, 4), 0);
            t.setLayoutParams(lp);
            t.setClickable(true);
            bar.addView(t);
        }
        tabMedicine.setOnClickListener(v -> switchTab(0));
        tabMetrics.setOnClickListener(v -> switchTab(1));
        styleTabs();
        return bar;
    }

    private void styleTabs() {
        styleTab(tabMedicine, tab == 0);
        styleTab(tabMetrics, tab == 1);
    }

    private void styleTab(TextView t, boolean on) {
        t.setBackground(Ui.bg(on ? Ui.C_SOFT_GREEN : 0xFFF4F8F6, 12f));
        t.setTextColor(on ? Ui.C_PRIMARY : Ui.C_MUTED);
    }

    private void switchTab(int t) {
        tab = t;
        styleTabs();
        reloadAll();
    }

    private void showLoading(String text) {
        content.removeAllViews();
        TextView tv = Ui.tv(this, text, 19f, Ui.C_MUTED, false);
        tv.setGravity(Gravity.CENTER);
        tv.setPadding(0, Ui.dp(this, 40), 0, 0);
        content.addView(tv);
    }

    private String elderlyQuery() {
        long id = Session.elderlyId();
        return id > 0 ? "elderlyId=" + id : "";
    }

    private void reloadAll() {
        showLoading("正在读取健康信息…");
        reminderError = "";
        alarmError = "";
        metricError = "";
        final int[] pending = {3};
        Runnable done = () -> {
            pending[0]--;
            if (pending[0] == 0) {
                render();
            }
        };

        String q = elderlyQuery();
        ApiClient.get("/user/reminders" + (q.isEmpty() ? "" : "?" + q), new ApiClient.Cb() {
            @Override
            public void ok(JSONObject res) {
                JSONObject d = res.optJSONObject("data");
                for (int i = reminders.length() - 1; i >= 0; i--) {
                    reminders.remove(i);
                }
                for (int i = tasks.length() - 1; i >= 0; i--) {
                    tasks.remove(i);
                }
                if (d != null) {
                    JSONArray r = d.optJSONArray("reminders");
                    if (r != null) {
                        for (int i = 0; i < r.length(); i++) {
                            reminders.put(r.opt(i));
                        }
                    }
                    JSONArray t = d.optJSONArray("tasks");
                    if (t != null) {
                        for (int i = 0; i < t.length(); i++) {
                            tasks.put(t.opt(i));
                        }
                    }
                    unconfirmedToday = d.optBoolean("unconfirmedMedicineToday", false);
                }
                done.run();
            }

            @Override
            public void fail(String msg) {
                reminderError = msg == null ? "读取失败" : msg;
                done.run();
            }
        });

        ApiClient.get("/user/medicine-alarms" + (q.isEmpty() ? "" : "?" + q), new ApiClient.Cb() {
            @Override
            public void ok(JSONObject res) {
                JSONObject d = res.optJSONObject("data");
                for (int i = alarms.length() - 1; i >= 0; i--) {
                    alarms.remove(i);
                }
                confirmedToday = 0;
                if (d != null) {
                    JSONArray a = d.optJSONArray("alarms");
                    if (a != null) {
                        for (int i = 0; i < a.length(); i++) {
                            alarms.put(a.opt(i));
                        }
                    }
                    confirmedToday = d.optInt("confirmedToday", 0);
                }
                done.run();
            }

            @Override
            public void fail(String msg) {
                alarmError = msg == null ? "读取失败" : msg;
                done.run();
            }
        });

        String metricUrl = "/user/health-metrics?days=" + days + (q.isEmpty() ? "" : "&" + q);
        ApiClient.get(metricUrl, new ApiClient.Cb() {
            @Override
            public void ok(JSONObject res) {
                JSONObject d = res.optJSONObject("data");
                for (int i = records.length() - 1; i >= 0; i--) {
                    records.remove(i);
                }
                summary = new JSONObject();
                if (d != null) {
                    JSONArray r = d.optJSONArray("records");
                    if (r != null) {
                        for (int i = 0; i < r.length(); i++) {
                            records.put(r.opt(i));
                        }
                    }
                    JSONObject s = d.optJSONObject("summary");
                    if (s != null) {
                        summary = s;
                    }
                }
                done.run();
            }

            @Override
            public void fail(String msg) {
                metricError = msg == null ? "读取失败" : msg;
                done.run();
            }
        });
    }

    private void render() {
        content.removeAllViews();
        if (tab == 0) {
            renderMedicine();
        } else {
            renderMetrics();
        }
    }

    // ---------------- 吃药提醒 ----------------

    private void renderMedicine() {
        LinearLayout todayCard = Ui.card(this);
        LinearLayout todayHead = Ui.row(this);
        TextView todayTitle = Ui.tv(this, "今日吃药提醒", 20f, Ui.C_TEXT, true);
        todayTitle.setLayoutParams(Ui.weight(1));
        todayHead.addView(todayTitle);
        todayHead.addView(Ui.tag(this, tasks.length() + " 条", Ui.C_SOFT_GREEN, Ui.C_PRIMARY));
        todayCard.addView(todayHead, Ui.matchWrap(Ui.dp(this, 8)));

        if (!reminderError.isEmpty()) {
            todayCard.addView(Ui.tv(this, "加载失败：" + reminderError, 17f, Ui.C_RED, false));
            TextView retry = Ui.smallButton(this, "重新加载", Ui.C_PRIMARY, 0xFFFFFFFF);
            retry.setOnClickListener(v -> reloadAll());
            LinearLayout.LayoutParams rlp = Ui.matchWrap(0);
            rlp.topMargin = Ui.dp(this, 10);
            todayCard.addView(retry, rlp);
        } else {
            if (unconfirmedToday) {
                TextView notice = Ui.tv(this, "今天还有吃药提醒未确认，请按医嘱服药后点“我已确认”。",
                        16f, 0xFF8A5A17, false);
                notice.setBackground(Ui.bg(0xFFFFF4DE, 12f));
                notice.setPadding(Ui.dp(this, 12), Ui.dp(this, 10), Ui.dp(this, 12), Ui.dp(this, 10));
                todayCard.addView(notice, Ui.matchWrap(Ui.dp(this, 10)));
            }
            if (tasks.length() == 0) {
                todayCard.addView(Ui.tv(this, "今日暂无吃药提醒任务。", 17f, Ui.C_MUTED, false));
            } else {
                int shown = Math.min(tasks.length(), 10);
                for (int i = 0; i < shown; i++) {
                    JSONObject t = tasks.optJSONObject(i);
                    if (t != null) {
                        addTaskItem(todayCard, t);
                    }
                }
            }
        }
        content.addView(todayCard);

        // 吃药定点闹钟
        LinearLayout alarmCard = Ui.card(this);
        LinearLayout alarmHead = Ui.row(this);
        TextView alarmTitle = Ui.tv(this, "吃药定点闹钟", 20f, Ui.C_TEXT, true);
        alarmTitle.setLayoutParams(Ui.weight(1));
        alarmHead.addView(alarmTitle);
        alarmHead.addView(Ui.tag(this, alarms.length() + " 个时间点", Ui.C_SOFT_BLUE, Ui.C_BLUE));
        alarmCard.addView(alarmHead, Ui.matchWrap(Ui.dp(this, 8)));
        alarmCard.addView(Ui.tv(this, "把吃药时间设成具体钟点（如 08:00、12:30），到点提醒。",
                16f, Ui.C_MUTED, false));

        if (!alarmError.isEmpty()) {
            TextView err = Ui.tv(this, "闹钟读取失败：" + alarmError, 16f, Ui.C_RED, false);
            LinearLayout.LayoutParams elp = Ui.matchWrap(0);
            elp.topMargin = Ui.dp(this, 8);
            alarmCard.addView(err, elp);
        } else if (alarms.length() == 0) {
            TextView empty = Ui.tv(this, "还没有吃药闹钟，在下面添加一个时间点吧。", 17f, Ui.C_MUTED, false);
            LinearLayout.LayoutParams lp = Ui.matchWrap(0);
            lp.topMargin = Ui.dp(this, 10);
            alarmCard.addView(empty, lp);
        } else {
            for (int i = 0; i < alarms.length(); i++) {
                JSONObject a = alarms.optJSONObject(i);
                if (a != null) {
                    addAlarmItem(alarmCard, a);
                }
            }
        }

        // 添加闹钟
        LinearLayout addRow = Ui.row(this);
        LinearLayout.LayoutParams addLp = Ui.matchWrap(0);
        addLp.topMargin = Ui.dp(this, 12);
        addRow.setLayoutParams(addLp);

        final EditText timeEt = Ui.input(this, "时间 如 08:00");
        timeEt.setText("08:00");
        addRow.addView(timeEt, lpWeight(1, 0, 0, 8, 0));
        final EditText nameEt = Ui.input(this, "药品名称（可选）");
        addRow.addView(nameEt, lpWeight(1.3f, 0, 0, 0, 0));
        alarmCard.addView(addRow);

        TextView addBtn = Ui.button(this, "添加闹钟", Ui.C_BLUE, 0xFFFFFFFF);
        LinearLayout.LayoutParams addBtnLp = Ui.matchWrap(0);
        addBtnLp.topMargin = Ui.dp(this, 10);
        addBtn.setOnClickListener(v -> addAlarm(timeEt, nameEt));
        alarmCard.addView(addBtn, addBtnLp);

        TextView foot = Ui.tv(this, "今日已确认 " + confirmedToday + " 次", 15f, Ui.C_MUTED, false);
        LinearLayout.LayoutParams footLp = Ui.matchWrap(0);
        footLp.topMargin = Ui.dp(this, 8);
        alarmCard.addView(foot, footLp);
        content.addView(alarmCard);

        // 长期提醒规则
        LinearLayout ruleCard = Ui.card(this);
        LinearLayout ruleHead = Ui.row(this);
        TextView ruleTitle = Ui.tv(this, "长期提醒规则", 20f, Ui.C_TEXT, true);
        ruleTitle.setLayoutParams(Ui.weight(1));
        ruleHead.addView(ruleTitle);
        ruleHead.addView(Ui.tag(this, reminders.length() + " 条", Ui.C_SOFT_GREEN, Ui.C_PRIMARY));
        ruleCard.addView(ruleHead, Ui.matchWrap(Ui.dp(this, 8)));
        if (reminders.length() == 0) {
            ruleCard.addView(Ui.tv(this, "暂无长期提醒规则。", 17f, Ui.C_MUTED, false));
        } else {
            for (int i = 0; i < reminders.length(); i++) {
                JSONObject r = reminders.optJSONObject(i);
                if (r != null) {
                    addRuleItem(ruleCard, r);
                }
            }
        }
        content.addView(ruleCard);
    }

    private LinearLayout.LayoutParams lpWeight(float weight, int left, int top, int right, int bottom) {
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                0, ViewGroup.LayoutParams.WRAP_CONTENT, weight);
        lp.setMargins(Ui.dp(this, left), Ui.dp(this, top), Ui.dp(this, right), Ui.dp(this, bottom));
        return lp;
    }

    private void addTaskItem(LinearLayout parent, JSONObject t) {
        LinearLayout box = Ui.vbox(this);
        box.setBackground(Ui.bg(0xFFF8FBF9, 12f));
        box.setPadding(Ui.dp(this, 12), Ui.dp(this, 12), Ui.dp(this, 12), Ui.dp(this, 12));
        LinearLayout.LayoutParams blp = Ui.matchWrap(0);
        blp.topMargin = Ui.dp(this, 10);
        box.setLayoutParams(blp);

        box.addView(Ui.tv(this, taskText(t), 18f, Ui.C_TEXT, true));
        box.addView(Ui.tv(this, "计划时间 " + planText(t.optString("planTime", "")), 15f, Ui.C_MUTED, false));

        boolean done = "已确认".equals(t.optString("confirmStatus", ""));
        LinearLayout actions = Ui.row(this);
        LinearLayout.LayoutParams alp = Ui.matchWrap(0);
        alp.topMargin = Ui.dp(this, 8);
        actions.setLayoutParams(alp);
        actions.addView(Ui.tag(this, done ? "已确认" : "未确认",
                done ? 0xFFE3F3EC : 0xFFFFF1DC, done ? Ui.C_PRIMARY : 0xFF9A6210));
        View spacer = new View(this);
        actions.addView(spacer, new LinearLayout.LayoutParams(0, 1, 1f));
        if (!done) {
            TextView ok = Ui.smallButton(this, "我已确认", Ui.C_PRIMARY, 0xFFFFFFFF);
            LinearLayout.LayoutParams olp = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            olp.rightMargin = Ui.dp(this, 8);
            ok.setLayoutParams(olp);
            ok.setOnClickListener(v -> confirmTask(t.optLong("id", 0)));
            actions.addView(ok);
        }
        TextView edit = Ui.smallButton(this, "编辑", 0xFFEDF2EF, Ui.C_PRIMARY);
        edit.setOnClickListener(v -> showEditTaskDialog(t));
        actions.addView(edit);
        box.addView(actions);
        parent.addView(box);
    }

    private void addAlarmItem(LinearLayout parent, JSONObject a) {
        LinearLayout box = Ui.row(this);
        box.setBackground(Ui.bg(0xFFF8FBF9, 12f));
        box.setPadding(Ui.dp(this, 12), Ui.dp(this, 10), Ui.dp(this, 12), Ui.dp(this, 10));
        LinearLayout.LayoutParams blp = Ui.matchWrap(0);
        blp.topMargin = Ui.dp(this, 10);
        box.setLayoutParams(blp);

        LinearLayout left = Ui.vbox(this);
        left.setLayoutParams(new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        LinearLayout timeRow = Ui.row(this);
        timeRow.addView(Ui.tv(this, a.optString("alarmTime", "--:--"), 22f, Ui.C_TEXT, true));
        boolean enabled = a.optInt("enabled", 1) == 1;
        boolean fired = a.optBoolean("firedToday", false);
        TextView tag = Ui.tag(this, fired ? "今日已吃" : (enabled ? "已开启" : "已关闭"),
                fired ? 0xFFE3F3EC : (enabled ? Ui.C_SOFT_BLUE : 0xFFEDF2EF),
                fired ? Ui.C_PRIMARY : (enabled ? Ui.C_BLUE : Ui.C_MUTED));
        LinearLayout.LayoutParams tagLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        tagLp.leftMargin = Ui.dp(this, 8);
        tag.setLayoutParams(tagLp);
        timeRow.addView(tag);
        left.addView(timeRow);
        String name = a.optString("medicineName", "");
        left.addView(Ui.tv(this, name.isEmpty() ? "吃药" : name, 16f, Ui.C_MUTED, false));
        box.addView(left);

        LinearLayout actions = Ui.vbox(this);
        TextView toggle = Ui.smallButton(this, enabled ? "关闭" : "开启", 0xFFEDF2EF, Ui.C_PRIMARY);
        toggle.setOnClickListener(v -> toggleAlarm(a.optLong("id", 0)));
        actions.addView(toggle);
        TextView del = Ui.smallButton(this, "删除", Ui.C_SOFT_RED, Ui.C_RED);
        LinearLayout.LayoutParams dlp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        dlp.topMargin = Ui.dp(this, 6);
        del.setLayoutParams(dlp);
        del.setOnClickListener(v -> deleteAlarm(a));
        actions.addView(del);
        box.addView(actions);
        parent.addView(box);
    }

    private void addRuleItem(LinearLayout parent, JSONObject r) {
        LinearLayout box = Ui.vbox(this);
        box.setBackground(Ui.bg(0xFFF8FBF9, 12f));
        box.setPadding(Ui.dp(this, 12), Ui.dp(this, 12), Ui.dp(this, 12), Ui.dp(this, 12));
        LinearLayout.LayoutParams blp = Ui.matchWrap(0);
        blp.topMargin = Ui.dp(this, 10);
        box.setLayoutParams(blp);

        LinearLayout head = Ui.row(this);
        head.addView(Ui.tag(this, r.optString("type", "提醒"), Ui.C_SOFT_ORANGE, Ui.C_ORANGE));
        View spacer = new View(this);
        head.addView(spacer, new LinearLayout.LayoutParams(0, 1, 1f));
        boolean enabled = r.optInt("enabled", 1) == 1;
        head.addView(Ui.tag(this, enabled ? "已启用" : "已停用",
                enabled ? 0xFFE3F3EC : 0xFFEDF2EF, enabled ? Ui.C_PRIMARY : Ui.C_MUTED));
        box.addView(head, Ui.matchWrap(Ui.dp(this, 8)));
        box.addView(Ui.tv(this, r.optString("content", ""), 17f, Ui.C_TEXT, false));
        box.addView(Ui.tv(this, "周期：" + cronToText(r.optString("repeatRule", "")), 15f, Ui.C_MUTED, false));

        TextView edit = Ui.smallButton(this, "编辑规则", 0xFFEDF2EF, Ui.C_PRIMARY);
        LinearLayout.LayoutParams elp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        elp.topMargin = Ui.dp(this, 8);
        edit.setLayoutParams(elp);
        edit.setOnClickListener(v -> showEditRuleDialog(r));
        box.addView(edit);
        parent.addView(box);
    }

    private JSONObject findReminder(long id) {
        for (int i = 0; i < reminders.length(); i++) {
            JSONObject r = reminders.optJSONObject(i);
            if (r != null && r.optLong("id", 0) == id) {
                return r;
            }
        }
        return null;
    }

    private String taskMedicineName(JSONObject t) {
        JSONObject r = findReminder(t.optLong("reminderId", 0));
        String remark = t.optString("remark", "");
        if (!remark.isEmpty() && (r == null || !remark.equals(r.optString("type", "")))) {
            return remark;
        }
        return r != null ? r.optString("content", "") : remark;
    }

    private String taskText(JSONObject t) {
        JSONObject r = findReminder(t.optLong("reminderId", 0));
        String remark = t.optString("remark", "");
        if (!remark.isEmpty() && (r == null || !remark.equals(r.optString("type", "")))) {
            return r != null ? (r.optString("type", "") + "：" + remark) : remark;
        }
        return r != null ? (r.optString("type", "") + "：" + r.optString("content", ""))
                : ("提醒任务 #" + t.optLong("id", 0));
    }

    private String planText(String raw) {
        String v = raw == null ? "" : raw.replace('T', ' ').trim();
        return v.length() > 16 ? v.substring(0, 16) : v;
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
                Ui.toast(HealthCenterActivity.this, "已确认，家人和社区可以放心了");
                reloadAll();
            }

            @Override
            public void fail(String msg) {
                handleError(msg);
            }
        });
    }

    private void addAlarm(EditText timeEt, EditText nameEt) {
        String time = timeEt.getText().toString().trim().replace('：', ':');
        if (!isTime(time)) {
            Ui.toast(this, "请填写正确的时间，例如 08:00");
            return;
        }
        JSONObject body = new JSONObject();
        try {
            body.put("alarmTime", time);
            body.put("medicineName", nameEt.getText().toString().trim());
            if (Session.elderlyId() > 0) {
                body.put("elderlyId", Session.elderlyId());
            }
        } catch (Exception ignored) {
        }
        ApiClient.post("/user/medicine-alarms", body, new ApiClient.Cb() {
            @Override
            public void ok(JSONObject res) {
                Ui.toast(HealthCenterActivity.this, "已添加 " + time + " 吃药闹钟");
                reloadAll();
            }

            @Override
            public void fail(String msg) {
                handleError(msg);
            }
        });
    }

    private void toggleAlarm(long id) {
        if (id <= 0) {
            return;
        }
        JSONObject params = new JSONObject();
        try {
            params.put("id", id);
            params.put("action", "toggle");
        } catch (Exception ignored) {
        }
        ApiClient.patch("/user/medicine-alarms", params, new ApiClient.Cb() {
            @Override
            public void ok(JSONObject res) {
                reloadAll();
            }

            @Override
            public void fail(String msg) {
                handleError(msg);
            }
        });
    }

    private void deleteAlarm(JSONObject a) {
        long id = a.optLong("id", 0);
        if (id <= 0) {
            return;
        }
        Ui.confirm(this, "删除吃药闹钟", "确定删除 " + a.optString("alarmTime", "") + " 的吃药闹钟吗？",
                "删除", "取消", () -> {
                    JSONObject params = new JSONObject();
                    try {
                        params.put("id", id);
                    } catch (Exception ignored) {
                    }
                    ApiClient.delete("/user/medicine-alarms", params, new ApiClient.Cb() {
                        @Override
                        public void ok(JSONObject res) {
                            Ui.toast(HealthCenterActivity.this, "已删除该闹钟");
                            reloadAll();
                        }

                        @Override
                        public void fail(String msg) {
                            handleError(msg);
                        }
                    });
                });
    }

    private void showEditTaskDialog(JSONObject t) {
        final long taskId = t.optLong("id", 0);
        String raw = planText(t.optString("planTime", ""));
        String planDate = today();
        String time = "08:00";
        if (raw.length() >= 16) {
            planDate = raw.substring(0, 10);
            time = raw.substring(11, 16);
        }
        final String fixedDate = planDate;
        final String[] status = {"已确认".equals(t.optString("confirmStatus", "")) ? "已确认" : "未确认"};

        LinearLayout box = Ui.vbox(this);
        box.addView(Ui.label(this, "药品名称", 16f, Ui.C_MUTED, true));
        final EditText nameEt = Ui.input(this, "例如：降压药");
        nameEt.setText(taskMedicineName(t));
        box.addView(nameEt, Ui.matchWrap(Ui.dp(this, 12)));
        box.addView(Ui.label(this, "今天的时间（HH:mm）", 16f, Ui.C_MUTED, true));
        final EditText timeEt = Ui.input(this, "08:00");
        timeEt.setText(time);
        box.addView(timeEt, Ui.matchWrap(Ui.dp(this, 12)));
        final TextView statusBtn = Ui.smallButton(this, "确认状态：" + status[0], 0xFFEDF2EF, Ui.C_PRIMARY);
        statusBtn.setOnClickListener(v -> {
            status[0] = "已确认".equals(status[0]) ? "未确认" : "已确认";
            statusBtn.setText("确认状态：" + status[0]);
        });
        box.addView(statusBtn, Ui.matchWrap(Ui.dp(this, 12)));

        final TextView save = Ui.button(this, "保存修改", Ui.C_PRIMARY, 0xFFFFFFFF);
        box.addView(save, Ui.matchWrap(Ui.dp(this, 10)));
        final TextView del = Ui.outlineButton(this, "删除这条", Ui.C_RED, Ui.C_RED);
        box.addView(del, Ui.matchWrap(Ui.dp(this, 10)));
        final TextView cancel = Ui.outlineButton(this, "取消", Ui.C_LINE, Ui.C_MUTED);
        box.addView(cancel);

        final AlertDialog dlg = buildDialog("修改今日提醒", box);
        save.setOnClickListener(v -> {
            String name = nameEt.getText().toString().trim();
            String tm = timeEt.getText().toString().trim().replace('：', ':');
            if (name.isEmpty()) {
                Ui.toast(this, "请填写药品名称");
                return;
            }
            if (!isTime(tm)) {
                Ui.toast(this, "请填写正确的时间，例如 08:00");
                return;
            }
            JSONObject body = new JSONObject();
            try {
                body.put("taskId", taskId);
                body.put("planTime", fixedDate + " " + tm + ":00");
                body.put("confirmStatus", status[0]);
                body.put("medicineName", name);
            } catch (Exception ignored) {
            }
            ApiClient.put("/user/reminders", body, new ApiClient.Cb() {
                @Override
                public void ok(JSONObject res) {
                    dlg.dismiss();
                    Ui.toast(HealthCenterActivity.this, "今日提醒已保存");
                    reloadAll();
                }

                @Override
                public void fail(String msg) {
                    handleError(msg);
                }
            });
        });
        del.setOnClickListener(v -> Ui.confirm(this, "删除今日提醒",
                "确定删除这条今日提醒吗？只会删除今天这一条。", "删除", "取消", () -> {
                    JSONObject params = new JSONObject();
                    try {
                        params.put("taskId", taskId);
                    } catch (Exception ignored) {
                    }
                    ApiClient.delete("/user/reminders", params, new ApiClient.Cb() {
                        @Override
                        public void ok(JSONObject res) {
                            dlg.dismiss();
                            Ui.toast(HealthCenterActivity.this, "今日提醒已删除");
                            reloadAll();
                        }

                        @Override
                        public void fail(String msg) {
                            handleError(msg);
                        }
                    });
                }));
        cancel.setOnClickListener(v -> dlg.dismiss());
        dlg.show();
    }

    private void showEditRuleDialog(JSONObject r) {
        final long id = r.optLong("id", 0);
        String[] parts = r.optString("repeatRule", "").trim().split("\\s+");
        final String[] frequency = {"DAILY"};
        final String[] weekday = {"MON"};
        int monthDay = 1;
        String time = "08:00";
        if (parts.length >= 6) {
            int hh = parseInt(parts[2], -1);
            int mm = parseInt(parts[1], -1);
            if (hh >= 0 && mm >= 0) {
                time = pad(hh) + ":" + pad(mm);
            }
            String w = parts[5].toUpperCase(Locale.ROOT);
            if (w.matches("MON|TUE|WED|THU|FRI|SAT|SUN")) {
                frequency[0] = "WEEKLY";
                weekday[0] = w;
            } else if (w.matches("[1-7]")) {
                frequency[0] = "WEEKLY";
                weekday[0] = weekdayFromNumber(w);
            } else if (parts[3].matches("\\d+") && (parts[4].equals("*") || parts[4].equals("?"))) {
                frequency[0] = "MONTHLY";
                monthDay = parseInt(parts[3], 1);
            }
        }

        final int[] dayValue = {monthDay};
        final boolean[] enabledValue = {r.optInt("enabled", 1) == 1};

        LinearLayout box = Ui.vbox(this);
        box.addView(Ui.label(this, "提醒类型", 16f, Ui.C_MUTED, true));
        final EditText typeEt = Ui.input(this, "例如：吃药");
        typeEt.setText(r.optString("type", "吃药"));
        box.addView(typeEt, Ui.matchWrap(Ui.dp(this, 12)));
        box.addView(Ui.label(this, "提醒内容", 16f, Ui.C_MUTED, true));
        final EditText contentEt = Ui.input(this, "例如：降压药，每日一次，饭后服用");
        contentEt.setText(r.optString("content", ""));
        box.addView(contentEt, Ui.matchWrap(Ui.dp(this, 12)));
        box.addView(Ui.label(this, "提醒时间（HH:mm）", 16f, Ui.C_MUTED, true));
        final EditText timeEt = Ui.input(this, "08:00");
        timeEt.setText(time);
        box.addView(timeEt, Ui.matchWrap(Ui.dp(this, 12)));

        final TextView freqBtn = Ui.smallButton(this, "重复周期：" + freqText(frequency[0]), 0xFFEDF2EF, Ui.C_PRIMARY);
        final EditText dayEt = Ui.input(this, "星期（1-7，1 表示周一）");
        final Runnable refreshDay = () -> {
            if ("WEEKLY".equals(frequency[0])) {
                dayEt.setVisibility(View.VISIBLE);
                dayEt.setHint("星期（1-7，1 表示周一）");
                dayEt.setText(String.valueOf(weekdayNumber(weekday[0])));
            } else if ("MONTHLY".equals(frequency[0])) {
                dayEt.setVisibility(View.VISIBLE);
                dayEt.setHint("每月几号（1-31）");
                dayEt.setText(String.valueOf(dayValue[0]));
            } else {
                dayEt.setVisibility(View.GONE);
            }
        };
        refreshDay.run();
        freqBtn.setOnClickListener(v -> {
            if ("DAILY".equals(frequency[0])) {
                frequency[0] = "WEEKLY";
            } else if ("WEEKLY".equals(frequency[0])) {
                frequency[0] = "MONTHLY";
            } else {
                frequency[0] = "DAILY";
            }
            freqBtn.setText("重复周期：" + freqText(frequency[0]));
            refreshDay.run();
        });
        box.addView(freqBtn, Ui.matchWrap(Ui.dp(this, 10)));
        box.addView(dayEt, Ui.matchWrap(Ui.dp(this, 12)));

        final TextView enabledBtn = Ui.smallButton(this,
                "状态：" + (enabledValue[0] ? "启用" : "停用"), 0xFFEDF2EF, Ui.C_PRIMARY);
        enabledBtn.setOnClickListener(v -> {
            enabledValue[0] = !enabledValue[0];
            enabledBtn.setText("状态：" + (enabledValue[0] ? "启用" : "停用"));
        });
        box.addView(enabledBtn, Ui.matchWrap(Ui.dp(this, 12)));

        final TextView save = Ui.button(this, "保存修改", Ui.C_PRIMARY, 0xFFFFFFFF);
        box.addView(save, Ui.matchWrap(Ui.dp(this, 10)));
        final TextView del = Ui.outlineButton(this, "删除这条", Ui.C_RED, Ui.C_RED);
        box.addView(del, Ui.matchWrap(Ui.dp(this, 10)));
        final TextView cancel = Ui.outlineButton(this, "取消", Ui.C_LINE, Ui.C_MUTED);
        box.addView(cancel);

        final AlertDialog dlg = buildDialog("修改长期提醒", box);
        save.setOnClickListener(v -> {
            String type = typeEt.getText().toString().trim();
            String text = contentEt.getText().toString().trim();
            String tm = timeEt.getText().toString().trim().replace('：', ':');
            if (type.isEmpty() || text.isEmpty()) {
                Ui.toast(this, "请填写提醒类型和内容");
                return;
            }
            if (!isTime(tm)) {
                Ui.toast(this, "请填写正确的时间，例如 08:00");
                return;
            }
            String[] tp = tm.split(":");
            int hh = parseInt(tp[0], 0);
            int mm = parseInt(tp[1], 0);
            String repeatRule;
            if ("WEEKLY".equals(frequency[0])) {
                int wd = parseInt(dayEt.getText().toString().trim(), 0);
                if (wd < 1 || wd > 7) {
                    Ui.toast(this, "星期请输入 1 到 7");
                    return;
                }
                repeatRule = "0 " + mm + " " + hh + " ? * " + weekdayFromNumber(String.valueOf(wd));
            } else if ("MONTHLY".equals(frequency[0])) {
                int md = parseInt(dayEt.getText().toString().trim(), 0);
                if (md < 1 || md > 31) {
                    Ui.toast(this, "每月日期请输入 1 到 31");
                    return;
                }
                repeatRule = "0 " + mm + " " + hh + " " + md + " * ?";
            } else {
                repeatRule = "0 " + mm + " " + hh + " * * ?";
            }
            JSONObject body = new JSONObject();
            try {
                body.put("id", id);
                body.put("type", type);
                body.put("content", text);
                body.put("repeatRule", repeatRule);
                body.put("enabled", enabledValue[0] ? 1 : 0);
            } catch (Exception ignored) {
            }
            ApiClient.put("/user/reminders", body, new ApiClient.Cb() {
                @Override
                public void ok(JSONObject res) {
                    dlg.dismiss();
                    Ui.toast(HealthCenterActivity.this, "提醒规则已保存");
                    reloadAll();
                }

                @Override
                public void fail(String msg) {
                    handleError(msg);
                }
            });
        });
        del.setOnClickListener(v -> Ui.confirm(this, "删除长期提醒",
                "确定删除这条长期提醒吗？删除后不会再生成新的提醒。", "删除", "取消", () -> {
                    JSONObject params = new JSONObject();
                    try {
                        params.put("id", id);
                    } catch (Exception ignored) {
                    }
                    ApiClient.delete("/user/reminders", params, new ApiClient.Cb() {
                        @Override
                        public void ok(JSONObject res) {
                            dlg.dismiss();
                            Ui.toast(HealthCenterActivity.this, "长期提醒规则已删除");
                            reloadAll();
                        }

                        @Override
                        public void fail(String msg) {
                            handleError(msg);
                        }
                    });
                }));
        cancel.setOnClickListener(v -> dlg.dismiss());
        dlg.show();
    }

    private AlertDialog buildDialog(String title, LinearLayout box) {
        box.setPadding(Ui.dp(this, 18), Ui.dp(this, 8), Ui.dp(this, 18), Ui.dp(this, 8));
        ScrollView sv = new ScrollView(this);
        sv.addView(box);
        return new AlertDialog.Builder(this).setTitle(title).setView(sv).create();
    }

    // ---------------- 健康档案 ----------------

    private void renderMetrics() {
        // 录入卡片
        LinearLayout formCard = Ui.card(this);
        formCard.addView(Ui.tv(this, "记录健康数据", 20f, Ui.C_TEXT, true));

        TextView reportTip = Ui.tv(this, "拍张照片，AI 自动读出数值（可选）", 16f, Ui.C_MUTED, false);
        LinearLayout.LayoutParams rtipLp = Ui.matchWrap(0);
        rtipLp.topMargin = Ui.dp(this, 8);
        formCard.addView(reportTip, rtipLp);

        TextView pickReport = Ui.smallButton(this, "上传测量单照片，AI 识别", Ui.C_SOFT_BLUE, Ui.C_BLUE);
        pickReport.setLayoutParams(Ui.matchWrap(0));
        pickReport.setOnClickListener(v -> pickReportImage());
        formCard.addView(pickReport);

        reportStatusTv = Ui.tv(this, "", 16f, Ui.C_MUTED, false);
        LinearLayout.LayoutParams rsLp = Ui.matchWrap(0);
        rsLp.topMargin = Ui.dp(this, 8);
        formCard.addView(reportStatusTv, rsLp);

        reportResultBox = Ui.vbox(this);
        formCard.addView(reportResultBox);
        renderReportResults();

        LinearLayout typeRow = Ui.row(this);
        LinearLayout.LayoutParams typeLp = Ui.matchWrap(0);
        typeLp.topMargin = Ui.dp(this, 10);
        typeRow.setLayoutParams(typeLp);
        btnBp = Ui.smallButton(this, "血压", 0xFFEDF2EF, Ui.C_MUTED);
        btnGlucose = Ui.smallButton(this, "血糖", 0xFFEDF2EF, Ui.C_MUTED);
        btnBp.setLayoutParams(lpWeight(1, 0, 0, 6, 0));
        btnGlucose.setLayoutParams(lpWeight(1, 6, 0, 0, 0));
        btnBp.setOnClickListener(v -> switchMetricType("血压"));
        btnGlucose.setOnClickListener(v -> switchMetricType("血糖"));
        typeRow.addView(btnBp);
        typeRow.addView(btnGlucose);
        formCard.addView(typeRow);

        formFields = Ui.vbox(this);
        LinearLayout.LayoutParams ffLp = Ui.matchWrap(0);
        ffLp.topMargin = Ui.dp(this, 12);
        formFields.setLayoutParams(ffLp);
        formCard.addView(formFields);

        etRemark = Ui.input(this, "备注（可不填，例如 早饭后）");
        etRemark.setText(draftRemark);
        LinearLayout.LayoutParams rlp = Ui.matchWrap(0);
        rlp.topMargin = Ui.dp(this, 10);
        formCard.addView(etRemark, rlp);

        TextView saveBtn = Ui.button(this, "保存测量记录", Ui.C_BLUE, 0xFFFFFFFF);
        LinearLayout.LayoutParams slp = Ui.matchWrap(0);
        slp.topMargin = Ui.dp(this, 12);
        saveBtn.setOnClickListener(v -> saveMetric());
        formCard.addView(saveBtn, slp);

        tvFormMsg = Ui.tv(this, "", 17f, Ui.C_MUTED, false);
        LinearLayout.LayoutParams mlp = Ui.matchWrap(0);
        mlp.topMargin = Ui.dp(this, 8);
        formCard.addView(tvFormMsg, mlp);

        styleTypeButtons();
        rebuildFormFields();
        content.addView(formCard);

        if (!metricError.isEmpty() && records.length() == 0) {
            LinearLayout errCard = Ui.card(this);
            errCard.addView(Ui.tv(this, "加载失败：" + metricError, 17f, Ui.C_RED, false));
            TextView retry = Ui.smallButton(this, "重新加载", Ui.C_PRIMARY, 0xFFFFFFFF);
            LinearLayout.LayoutParams lp = Ui.matchWrap(0);
            lp.topMargin = Ui.dp(this, 10);
            retry.setOnClickListener(v -> reloadAll());
            errCard.addView(retry, lp);
            content.addView(errCard);
            return;
        }

        // 概览卡片
        LinearLayout overview = Ui.card(this);
        LinearLayout ovHead = Ui.row(this);
        TextView ovTitle = Ui.tv(this, "近 " + days + " 天概览", 20f, Ui.C_TEXT, true);
        ovTitle.setLayoutParams(Ui.weight(1));
        ovHead.addView(ovTitle);
        overview.addView(ovHead, Ui.matchWrap(0));

        LinearLayout dayRow = Ui.row(this);
        int[] dayOptions = {7, 30, 90};
        for (int d : dayOptions) {
            TextView b = Ui.smallButton(this, d + "天", d == days ? Ui.C_PRIMARY : 0xFFEDF2EF,
                    d == days ? 0xFFFFFFFF : Ui.C_PRIMARY);
            LinearLayout.LayoutParams blp = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            blp.rightMargin = Ui.dp(this, 8);
            b.setLayoutParams(blp);
            final int target = d;
            b.setOnClickListener(v -> {
                if (days == target) {
                    return;
                }
                captureDraft();
                days = target;
                reloadAll();
            });
            dayRow.addView(b);
        }
        LinearLayout.LayoutParams dayLp = Ui.matchWrap(0);
        dayLp.topMargin = Ui.dp(this, 8);
        dayLp.bottomMargin = Ui.dp(this, 10);
        overview.addView(dayRow, dayLp);

        JSONObject latestBp = summary.optJSONObject("latestBp");
        JSONObject latestG = summary.optJSONObject("latestGlucose");
        String latestBpText = latestBp == null ? "—"
                : latestBp.optInt("systolic", 0) + "/" + latestBp.optInt("diastolic", 0);
        String latestBpTime = latestBp == null ? "暂无记录" : shortTime(latestBp.optString("measureTime", ""));
        String latestGText = latestG == null ? "—" : glucoseText(latestG);
        String latestGTime = latestG == null ? "暂无记录" : shortTime(latestG.optString("measureTime", ""));
        String avgBp = summary.isNull("avgSystolic") ? "—"
                : Math.round(summary.optDouble("avgSystolic", 0)) + "/"
                + Math.round(summary.optDouble("avgDiastolic", 0));
        int abnormalCount = summary.optInt("abnormalCount", 0);

        LinearLayout grid1 = Ui.row(this);
        grid1.addView(metricBox("最新血压", latestBpText, latestBpTime, false),
                lpWeight(1, 0, 0, 5, 0));
        grid1.addView(metricBox("最新血糖", latestGText, latestGTime, false),
                lpWeight(1, 5, 0, 0, 0));
        overview.addView(grid1);
        LinearLayout grid2 = Ui.row(this);
        LinearLayout.LayoutParams g2Lp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        g2Lp.topMargin = Ui.dp(this, 10);
        grid2.setLayoutParams(g2Lp);
        grid2.addView(metricBox("平均血压", avgBp, "共 " + summary.optInt("bpCount", 0) + " 次", false),
                lpWeight(1, 0, 0, 5, 0));
        grid2.addView(metricBox("异常次数", abnormalCount + " 次",
                abnormalCount > 0 ? "需要重点关注" : "指标平稳", abnormalCount > 0),
                lpWeight(1, 5, 0, 0, 0));
        overview.addView(grid2);

        // 异常提醒
        TextView abTitle = Ui.tv(this, "异常提醒", 18f, Ui.C_TEXT, true);
        LinearLayout.LayoutParams abLp = Ui.matchWrap(0);
        abLp.topMargin = Ui.dp(this, 14);
        overview.addView(abTitle, abLp);
        int abnormalShown = 0;
        for (int i = 0; i < records.length() && abnormalShown < 4; i++) {
            JSONObject r = records.optJSONObject(i);
            if (r == null || r.optInt("abnormal", 0) < 2) {
                continue;
            }
            abnormalShown++;
            String desc = r.optString("abnormalDesc", "");
            TextView line = Ui.tv(this, "● " + r.optString("metricType", "") + " " + valueText(r)
                    + "（" + shortTime(r.optString("measureTime", "")) + "）"
                    + (desc.isEmpty() ? "" : "\n" + desc), 16f, Ui.C_RED, false);
            LinearLayout.LayoutParams llp = Ui.matchWrap(0);
            llp.topMargin = Ui.dp(this, 6);
            overview.addView(line, llp);
        }
        if (abnormalShown == 0) {
            TextView none = Ui.tv(this, "近 " + days + " 天没有异常记录，继续保持。", 16f, Ui.C_PRIMARY, false);
            LinearLayout.LayoutParams nlp = Ui.matchWrap(0);
            nlp.topMargin = Ui.dp(this, 6);
            overview.addView(none, nlp);
        }
        content.addView(overview);

        // 最近记录
        LinearLayout recCard = Ui.card(this);
        LinearLayout recHead = Ui.row(this);
        TextView recTitle = Ui.tv(this, "最近记录", 20f, Ui.C_TEXT, true);
        recTitle.setLayoutParams(Ui.weight(1));
        recHead.addView(recTitle);
        recHead.addView(Ui.tv(this, "共 " + records.length() + " 条", 15f, Ui.C_MUTED, false));
        recCard.addView(recHead, Ui.matchWrap(Ui.dp(this, 8)));

        if (records.length() == 0) {
            recCard.addView(Ui.tv(this, "暂无记录", 17f, Ui.C_MUTED, false));
        } else {
            int shown = Math.min(records.length(), 12);
            for (int i = 0; i < shown; i++) {
                JSONObject r = records.optJSONObject(i);
                if (r != null) {
                    addRecordItem(recCard, r);
                }
            }
        }
        content.addView(recCard);
    }

    private LinearLayout metricBox(String label, String value, String sub, boolean alert) {
        LinearLayout box = Ui.vbox(this);
        box.setBackground(Ui.bg(alert ? 0xFFFCEAE8 : 0xFFF8FBF9, 12f));
        box.setPadding(Ui.dp(this, 12), Ui.dp(this, 10), Ui.dp(this, 12), Ui.dp(this, 10));
        box.addView(Ui.tv(this, label, 14f, Ui.C_MUTED, false));
        box.addView(Ui.tv(this, value, 21f, alert ? Ui.C_RED : Ui.C_TEXT, true));
        box.addView(Ui.tv(this, sub, 13f, Ui.C_MUTED, false));
        return box;
    }

    private void addRecordItem(LinearLayout parent, JSONObject r) {
        LinearLayout box = Ui.vbox(this);
        box.setBackground(Ui.bg(r.optInt("abnormal", 0) >= 2 ? 0xFFFCEAE8 : 0xFFF8FBF9, 12f));
        box.setPadding(Ui.dp(this, 12), Ui.dp(this, 10), Ui.dp(this, 12), Ui.dp(this, 10));
        LinearLayout.LayoutParams blp = Ui.matchWrap(0);
        blp.topMargin = Ui.dp(this, 8);
        box.setLayoutParams(blp);

        LinearLayout head = Ui.row(this);
        head.addView(Ui.tv(this, shortTime(r.optString("measureTime", "")), 14f, Ui.C_MUTED, false));
        TextView typeTv = Ui.tv(this, r.optString("metricType", ""), 16f, Ui.C_TEXT, true);
        LinearLayout.LayoutParams tlp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        tlp.leftMargin = Ui.dp(this, 8);
        typeTv.setLayoutParams(tlp);
        head.addView(typeTv);
        TextView valueTv = Ui.tv(this, valueText(r), 18f, Ui.C_TEXT, true);
        LinearLayout.LayoutParams vlp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        vlp.leftMargin = Ui.dp(this, 8);
        valueTv.setLayoutParams(vlp);
        head.addView(valueTv);
        View spacer = new View(this);
        head.addView(spacer, new LinearLayout.LayoutParams(0, 1, 1f));
        head.addView(levelTag(r));
        box.addView(head);

        String desc = r.optString("abnormalDesc", "");
        if (!desc.isEmpty()) {
            TextView descTv = Ui.tv(this, desc, 15f, Ui.C_RED, false);
            LinearLayout.LayoutParams dlp = Ui.matchWrap(0);
            dlp.topMargin = Ui.dp(this, 4);
            box.addView(descTv, dlp);
        }

        LinearLayout foot = Ui.row(this);
        LinearLayout.LayoutParams flp = Ui.matchWrap(0);
        flp.topMargin = Ui.dp(this, 6);
        foot.setLayoutParams(flp);
        String role = r.optString("recorderRole", "");
        String roleText = "FAMILY".equals(role) ? "家属录入" : ("ELDER".equals(role) ? "本人录入" : "网格员录入");
        TextView by = Ui.tv(this, roleText, 14f, Ui.C_MUTED, false);
        by.setLayoutParams(Ui.weight(1));
        foot.addView(by);
        TextView del = Ui.smallButton(this, "删除", Ui.C_SOFT_RED, Ui.C_RED);
        del.setOnClickListener(v -> deleteRecord(r));
        foot.addView(del);
        box.addView(foot);
        parent.addView(box);
    }

    private TextView levelTag(JSONObject r) {
        int lv = r.optInt("abnormal", 0);
        if (lv >= 2) {
            return Ui.tag(this, "异常", Ui.C_SOFT_RED, Ui.C_RED);
        }
        if (lv == 1) {
            return Ui.tag(this, "偏高", 0xFFFFF1DC, 0xFF9A6210);
        }
        return Ui.tag(this, "正常", 0xFFE3F3EC, Ui.C_PRIMARY);
    }

    private void switchMetricType(String type) {
        if (type.equals(metricType)) {
            return;
        }
        captureDraft();
        metricType = type;
        styleTypeButtons();
        rebuildFormFields();
    }

    private void styleTypeButtons() {
        if (btnBp == null || btnGlucose == null) {
            return;
        }
        boolean bp = "血压".equals(metricType);
        btnBp.setBackground(Ui.bg(bp ? Ui.C_PRIMARY : 0xFFEDF2EF, 12f));
        btnBp.setTextColor(bp ? 0xFFFFFFFF : Ui.C_MUTED);
        btnGlucose.setBackground(Ui.bg(!bp ? 0xFF6B4FA0 : 0xFFEDF2EF, 12f));
        btnGlucose.setTextColor(!bp ? 0xFFFFFFFF : Ui.C_MUTED);
    }

    private void captureDraft() {
        if (etSystolic != null) {
            draftSys = etSystolic.getText().toString().trim();
        }
        if (etDiastolic != null) {
            draftDia = etDiastolic.getText().toString().trim();
        }
        if (etPulse != null) {
            draftPulse = etPulse.getText().toString().trim();
        }
        if (etGlucose != null) {
            draftGlucose = etGlucose.getText().toString().trim();
        }
        if (etRemark != null) {
            draftRemark = etRemark.getText().toString().trim();
        }
    }

    private void clearDraft() {
        draftSys = "";
        draftDia = "";
        draftPulse = "";
        draftGlucose = "";
        draftRemark = "";
    }

    private void rebuildFormFields() {
        if (formFields == null) {
            return;
        }
        formFields.removeAllViews();
        etSystolic = null;
        etDiastolic = null;
        etPulse = null;
        etGlucose = null;
        if ("血压".equals(metricType)) {
            LinearLayout row = Ui.row(this);
            etSystolic = Ui.numberInput(this, "收缩压(高压)");
            etSystolic.setText(draftSys);
            etDiastolic = Ui.numberInput(this, "舒张压(低压)");
            etDiastolic.setText(draftDia);
            row.addView(etSystolic, lpWeight(1, 0, 0, 8, 0));
            row.addView(etDiastolic, lpWeight(1, 0, 0, 0, 0));
            formFields.addView(row);
            etPulse = Ui.numberInput(this, "脉搏（可选）");
            etPulse.setText(draftPulse);
            LinearLayout.LayoutParams plp = Ui.matchWrap(0);
            plp.topMargin = Ui.dp(this, 10);
            formFields.addView(etPulse, plp);
        } else {
            etGlucose = Ui.input(this, "血糖（mmol/L），例如 6.4");
            etGlucose.setInputType(InputType.TYPE_CLASS_NUMBER | InputType.TYPE_NUMBER_FLAG_DECIMAL);
            etGlucose.setText(draftGlucose);
            formFields.addView(etGlucose);
        }
    }

    private void setFormMsg(String msg, boolean danger) {
        if (tvFormMsg != null) {
            tvFormMsg.setText(msg == null ? "" : msg);
            tvFormMsg.setTextColor(danger ? Ui.C_RED : Ui.C_MUTED);
        }
    }

    private void saveMetric() {
        if (savingMetric) {
            return;
        }
        captureDraft();
        JSONObject body = new JSONObject();
        try {
            body.put("metricType", metricType);
            if ("血压".equals(metricType)) {
                int sys = parseInt(draftSys, 0);
                int dia = parseInt(draftDia, 0);
                if (sys <= 0 || dia <= 0) {
                    setFormMsg("请填写收缩压和舒张压", true);
                    return;
                }
                body.put("systolic", sys);
                body.put("diastolic", dia);
                int pulse = parseInt(draftPulse, 0);
                if (pulse > 0) {
                    body.put("pulse", pulse);
                }
            } else {
                double g = parseDouble(draftGlucose);
                if (g <= 0) {
                    setFormMsg("请填写血糖数值", true);
                    return;
                }
                body.put("glucose", g);
            }
            if (!draftRemark.isEmpty()) {
                body.put("remark", draftRemark);
            }
            if (Session.elderlyId() > 0) {
                body.put("elderlyId", Session.elderlyId());
            }
        } catch (Exception ignored) {
        }
        savingMetric = true;
        setFormMsg("正在保存…", false);
        ApiClient.post("/user/health-metrics", body, new ApiClient.Cb() {
            @Override
            public void ok(JSONObject res) {
                savingMetric = false;
                JSONObject d = res.optJSONObject("data");
                int abnormal = d == null ? 0 : d.optInt("abnormal", 0);
                String desc = d == null ? "" : d.optString("abnormalDesc", "");
                clearDraft();
                if (abnormal >= 2) {
                    Ui.alert(HealthCenterActivity.this, "记录已保存，请留意",
                            desc.isEmpty() ? "数值异常，请关注身体状况。" : desc);
                } else {
                    Ui.toast(HealthCenterActivity.this, "记录已保存");
                }
                reloadAll();
            }

            @Override
            public void fail(String msg) {
                savingMetric = false;
                setFormMsg("保存失败：" + (msg == null ? "网络异常" : msg), true);
            }
        });
    }

    private void deleteRecord(JSONObject r) {
        long id = r.optLong("id", 0);
        if (id <= 0) {
            return;
        }
        Ui.confirm(this, "删除记录",
                "确定删除 " + shortTime(r.optString("measureTime", "")) + " 的这条记录吗？",
                "删除", "取消", () -> {
                    JSONObject params = new JSONObject();
                    try {
                        params.put("id", id);
                    } catch (Exception ignored) {
                    }
                    ApiClient.delete("/user/health-metrics", params, new ApiClient.Cb() {
                        @Override
                        public void ok(JSONObject res) {
                            Ui.toast(HealthCenterActivity.this, "已删除该条记录");
                            reloadAll();
                        }

                        @Override
                        public void fail(String msg) {
                            handleError(msg);
                        }
                    });
                });
    }

    // ---------------- 测量单照片 AI 识别 ----------------

    private void pickReportImage() {
        if (reportBusy) {
            Ui.toast(this, "正在识别照片，请稍候");
            return;
        }
        captureDraft();
        try {
            reportLauncher.launch("image/*");
        } catch (Exception e) {
            Ui.toast(this, "无法打开图片选择，请检查系统相册");
        }
    }

    private void recognizeReport(Uri uri) {
        if (reportBusy) {
            return;
        }
        reportBusy = true;
        reportError = false;
        reportItems = new JSONArray();
        reportText = "";
        reportStatus = "正在读取照片…";
        renderReportResults();

        String base64;
        try {
            Bitmap bmp = decodeScaled(uri, 1600);
            if (bmp == null) {
                throw new Exception("decode");
            }
            ByteArrayOutputStream bos = new ByteArrayOutputStream();
            bmp.compress(Bitmap.CompressFormat.JPEG, 85, bos);
            bmp.recycle();
            byte[] bytes = bos.toByteArray();
            if (bytes.length == 0 || bytes.length > 5 * 1024 * 1024) {
                throw new Exception("size");
            }
            base64 = Base64.encodeToString(bytes, Base64.NO_WRAP);
        } catch (Exception e) {
            reportBusy = false;
            reportError = true;
            reportStatus = "照片读取失败，请换一张 JPG/PNG 图片";
            renderReportResults();
            return;
        }

        reportStatus = "正在识别测量单上的数值，请稍候…";
        renderReportResults();
        JSONObject body = new JSONObject();
        try {
            body.put("imageBase64", "data:image/jpeg;base64," + base64);
        } catch (Exception ignored) {
        }
        ApiClient.post("/user/health-metrics/recognize", body, new ApiClient.Cb() {
            @Override
            public void ok(JSONObject res) {
                reportBusy = false;
                reportError = false;
                JSONObject d = res.optJSONObject("data");
                JSONArray items = d == null ? null : d.optJSONArray("items");
                reportItems = items == null ? new JSONArray() : items;
                reportText = d == null ? "" : d.optString("text", "");
                reportStatus = d == null ? "" : d.optString("message", "");
                if (reportStatus.isEmpty()) {
                    reportStatus = reportItems.length() > 0 ? "识别完成，请核对后填入表单" : "未识别到血压或血糖数值，请手动填写";
                }
                renderReportResults();
            }

            @Override
            public void fail(String msg) {
                reportBusy = false;
                reportError = true;
                reportStatus = "识别失败：" + (msg == null ? "网络异常" : msg);
                renderReportResults();
                if (msg != null && msg.contains("登录已过期")) {
                    handleError(msg);
                }
            }
        });
    }

    private Bitmap decodeScaled(Uri uri, int maxSide) throws Exception {
        InputStream in = getContentResolver().openInputStream(uri);
        if (in == null) {
            return null;
        }
        BitmapFactory.Options bounds = new BitmapFactory.Options();
        bounds.inJustDecodeBounds = true;
        BitmapFactory.decodeStream(in, null, bounds);
        in.close();
        int w = bounds.outWidth;
        int h = bounds.outHeight;
        if (w <= 0 || h <= 0) {
            return null;
        }
        int sample = 1;
        while (Math.max(w / sample, h / sample) > maxSide) {
            sample *= 2;
        }
        InputStream in2 = getContentResolver().openInputStream(uri);
        if (in2 == null) {
            return null;
        }
        BitmapFactory.Options opts = new BitmapFactory.Options();
        opts.inSampleSize = sample;
        Bitmap bmp = BitmapFactory.decodeStream(in2, null, opts);
        in2.close();
        return bmp;
    }

    private void renderReportResults() {
        if (reportResultBox == null || reportStatusTv == null) {
            return;
        }
        reportResultBox.removeAllViews();
        boolean hasStatus = reportStatus != null && !reportStatus.isEmpty();
        boolean hasItems = reportItems.length() > 0;
        if (!hasStatus && !hasItems) {
            reportStatusTv.setVisibility(View.GONE);
            reportResultBox.setVisibility(View.GONE);
            return;
        }
        reportStatusTv.setVisibility(View.VISIBLE);
        reportStatusTv.setText(reportStatus);
        reportStatusTv.setTextColor(reportError ? Ui.C_RED : (reportBusy ? Ui.C_MUTED : Ui.C_PRIMARY));
        reportResultBox.setVisibility(hasItems ? View.VISIBLE : View.GONE);
        if (!hasItems) {
            if (!reportError && reportText != null && !reportText.isEmpty()) {
                String preview = reportText.length() > 160 ? reportText.substring(0, 160) + "…" : reportText;
                TextView raw = Ui.tv(this, "照片文字：" + preview, 14f, Ui.C_MUTED, false);
                LinearLayout.LayoutParams lp = Ui.matchWrap(0);
                lp.topMargin = Ui.dp(this, 6);
                reportResultBox.setVisibility(View.VISIBLE);
                reportResultBox.addView(raw, lp);
            }
            return;
        }
        TextView tip = Ui.tv(this, "识别到以下指标，请核对后点“填入表单”再保存：", 15f, Ui.C_MUTED, false);
        LinearLayout.LayoutParams tlp = Ui.matchWrap(0);
        tlp.topMargin = Ui.dp(this, 6);
        reportResultBox.addView(tip, tlp);
        for (int i = 0; i < reportItems.length(); i++) {
            final JSONObject item = reportItems.optJSONObject(i);
            if (item == null) {
                continue;
            }
            LinearLayout row = Ui.row(this);
            row.setBackground(Ui.bg(0xFFF8FBF9, 12f));
            row.setPadding(Ui.dp(this, 12), Ui.dp(this, 8), Ui.dp(this, 12), Ui.dp(this, 8));
            LinearLayout.LayoutParams rlp = Ui.matchWrap(0);
            rlp.topMargin = Ui.dp(this, 8);
            row.setLayoutParams(rlp);
            TextView value = Ui.tv(this, item.optString("metricType", "") + "  "
                    + item.optString("valueText", ""), 18f, Ui.C_TEXT, true);
            value.setLayoutParams(Ui.weight(1));
            row.addView(value);
            TextView fill = Ui.smallButton(this, "填入表单", Ui.C_PRIMARY, 0xFFFFFFFF);
            fill.setOnClickListener(v -> fillReportItem(item));
            row.addView(fill);
            reportResultBox.addView(row);
        }
    }

    private void fillReportItem(JSONObject item) {
        captureDraft();
        String type = item.optString("metricType", "血压");
        metricType = "血糖".equals(type) ? "血糖" : "血压";
        if ("血压".equals(metricType)) {
            draftSys = String.valueOf(item.optInt("systolic", 0));
            draftDia = String.valueOf(item.optInt("diastolic", 0));
            int pulse = item.optInt("pulse", 0);
            draftPulse = pulse > 0 ? String.valueOf(pulse) : "";
        } else {
            draftGlucose = String.valueOf(item.optDouble("glucose", 0));
        }
        if (draftRemark.isEmpty()) {
            draftRemark = "检查单 AI 识别";
        }
        styleTypeButtons();
        rebuildFormFields();
        if (etRemark != null) {
            etRemark.setText(draftRemark);
        }
        setFormMsg("已填入识别结果，请核对数值后点击“保存测量记录”", false);
        Ui.toast(this, "已填入表单，请核对后保存");
    }

    // ---------------- 工具 ----------------

    private String valueText(JSONObject r) {
        if ("血压".equals(r.optString("metricType", ""))) {
            String v = r.optInt("systolic", 0) + "/" + r.optInt("diastolic", 0) + " mmHg";
            int pulse = r.optInt("pulse", 0);
            return pulse > 0 ? v + " · " + pulse + " 次/分" : v;
        }
        return glucoseText(r) + " mmol/L";
    }

    private String glucoseText(JSONObject r) {
        double g = r.optDouble("glucose", Double.NaN);
        if (Double.isNaN(g)) {
            return "-";
        }
        return String.format(Locale.CHINA, "%.1f", g);
    }

    private String shortTime(String raw) {
        String v = raw == null ? "" : raw.replace('T', ' ').trim();
        return v.length() >= 16 ? v.substring(5, 16) : (v.isEmpty() ? "—" : v);
    }

    private String today() {
        return new SimpleDateFormat("yyyy-MM-dd", Locale.CHINA).format(new Date());
    }

    private boolean isTime(String v) {
        return v != null && v.matches("^([01]\\d|2[0-3]):[0-5]\\d$");
    }

    private int parseInt(String v, int fallback) {
        try {
            return Integer.parseInt(v == null ? "" : v.trim());
        } catch (Exception e) {
            return fallback;
        }
    }

    private double parseDouble(String v) {
        try {
            return Double.parseDouble(v == null ? "" : v.trim());
        } catch (Exception e) {
            return 0;
        }
    }

    private String pad(int n) {
        return n < 10 ? "0" + n : String.valueOf(n);
    }

    private String freqText(String f) {
        if ("WEEKLY".equals(f)) {
            return "每周";
        }
        if ("MONTHLY".equals(f)) {
            return "每月";
        }
        return "每天";
    }

    private String weekdayFromNumber(String n) {
        String[] arr = {"MON", "TUE", "WED", "THU", "FRI", "SAT", "SUN"};
        int i = parseInt(n, 1) - 1;
        if (i < 0 || i > 6) {
            i = 0;
        }
        return arr[i];
    }

    private int weekdayNumber(String w) {
        String[] arr = {"MON", "TUE", "WED", "THU", "FRI", "SAT", "SUN"};
        for (int i = 0; i < arr.length; i++) {
            if (arr[i].equals(w)) {
                return i + 1;
            }
        }
        return 1;
    }

    private String weekdayText(String w) {
        String[] arr = {"MON", "TUE", "WED", "THU", "FRI", "SAT", "SUN"};
        String[] cn = {"周一", "周二", "周三", "周四", "周五", "周六", "周日"};
        for (int i = 0; i < arr.length; i++) {
            if (arr[i].equals(w)) {
                return cn[i];
            }
        }
        return "周一";
    }

    private String cronToText(String cron) {
        String[] p = cron == null ? new String[0] : cron.trim().split("\\s+");
        if (p.length < 6) {
            return "每天";
        }
        int hh = parseInt(p[2], -1);
        int mm = parseInt(p[1], -1);
        String time = (hh >= 0 && mm >= 0) ? (pad(hh) + ":" + pad(mm)) : "";
        String w = p[5].toUpperCase(Locale.ROOT);
        if (w.matches("MON|TUE|WED|THU|FRI|SAT|SUN")) {
            return "每周" + weekdayText(w) + " " + time;
        }
        if (w.matches("[1-7]")) {
            return "每周" + weekdayText(weekdayFromNumber(w)) + " " + time;
        }
        if (p[3].matches("\\d+") && (p[4].equals("*") || p[4].equals("?"))) {
            return "每月" + p[3] + "号 " + time;
        }
        return ("每天 " + time).trim();
    }
}
