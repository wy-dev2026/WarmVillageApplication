package com.xxxy.yy.warmvillageapplication;

import android.Manifest;
import android.app.AlertDialog;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.graphics.drawable.GradientDrawable;
import android.net.Uri;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.util.Base64;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewGroup;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.RadioButton;
import android.widget.RadioGroup;
import android.widget.ScrollView;
import android.widget.TextView;

import androidx.activity.result.ActivityResultLauncher;
import androidx.activity.result.contract.ActivityResultContracts;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.ByteArrayOutputStream;
import java.io.InputStream;
import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Date;
import java.util.List;
import java.util.Locale;

/** 平安守护：今日状态、报平安、一键求助、问安与事件/工单记录、摔倒检测。 */
public class GuardianActivity extends BaseActivity {

    private LinearLayout content;
    private ScrollView scrollView;
    private JSONObject elderly;
    private JSONArray events = new JSONArray();
    private JSONArray tickets = new JSONArray();
    private JSONArray calls = new JSONArray();
    private boolean reporting;
    private SafeVoiceRecorder safeRecorder;
    private boolean safeRecording;
    private boolean safeRecognizing;
    private TextView safeButtonView;
    private TextView safeHintView;

    // 告警事件折叠状态（默认收起，避免列表过长）
    private boolean eventsExpanded = false;
    private boolean ticketsExpanded = false;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        safeRecorder = new SafeVoiceRecorder(() -> runOnUiThread(() -> {
            if (safeRecording) {
                finishSafeVoice();
            }
        }));
        LinearLayout root = Ui.root(this);
        root.addView(Ui.header(this, "平安守护"));
        scrollView = Ui.scroll(this, null);
        content = Ui.vbox(this);
        content.setPadding(Ui.dp(this, 16), Ui.dp(this, 16), Ui.dp(this, 16), Ui.dp(this, 24));
        scrollView.addView(content);
        root.addView(scrollView, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f));
        setContentView(root);
        load();
    }


    private void showLoading(String text) {
        content.removeAllViews();
        TextView tv = Ui.tv(this, text, 19f, Ui.C_MUTED, false);
        tv.setGravity(android.view.Gravity.CENTER);
        tv.setPadding(0, Ui.dp(this, 40), 0, 0);
        content.addView(tv);
    }

    private boolean hasRendered = false;

    @Override
    protected void onResume() {
        super.onResume();
        if (hasRendered && elderly != null) {
            renderKeepingScroll();
        }
    }

    @Override
    protected void onDestroy() {
        if (safeRecorder != null) {
            safeRecorder.cancel();
        }
        super.onDestroy();
    }

    @Override
    public void onRequestPermissionsResult(int requestCode, String[] permissions, int[] grantResults) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults);
        if (requestCode == 9002 && grantResults.length > 0
                && grantResults[0] == PackageManager.PERMISSION_GRANTED) {
            Ui.alert(this, "麦克风已开启", "请按住“按住说话报平安”按钮，说出今天的身体状况，松开后自动提交。");
        }
    }

    private void load() {
        showLoading("正在读取平安守护信息…");
        ApiClient.get("/user/profile", new ApiClient.Cb() {
            @Override
            public void ok(JSONObject res) {
                JSONObject data = res.optJSONObject("data");
                Session.saveProfile(data);
                elderly = data == null ? null : data.optJSONObject("elderly");
                if (elderly == null && data != null) {
                    JSONArray linked = data.optJSONArray("linkedElderly");
                    if (linked != null && linked.length() > 0) {
                        elderly = linked.optJSONObject(0);
                    }
                }
                if (elderly == null) {
                    renderNoElder();
                    return;
                }
                loadDetails(elderly.optLong("id", 0));
            }

            @Override
            public void fail(String msg) {
                handleError(msg);
                renderError(msg);
            }
        });
    }

    private void loadDetails(long elderlyId) {
        events = new JSONArray();
        tickets = new JSONArray();
        calls = new JSONArray();
        final int[] pending = {3};
        Runnable finish = () -> {
            pending[0]--;
            if (pending[0] == 0) {
                render();
            }
        };

        ApiClient.get("/guardian/events?elderlyId=" + elderlyId, new ApiClient.Cb() {
            @Override
            public void ok(JSONObject res) {
                events = res.optJSONArray("data");
                if (events == null) {
                    events = new JSONArray();
                }
                finish.run();
            }

            @Override
            public void fail(String msg) {
                if (msg != null && msg.contains("登录已过期")) {
                    handleError(msg);
                    return;
                }
                finish.run();
            }
        });
        ApiClient.get("/guardian/emergency-tickets?elderlyId=" + elderlyId, new ApiClient.Cb() {
            @Override
            public void ok(JSONObject res) {
                tickets = res.optJSONArray("data");
                if (tickets == null) {
                    tickets = new JSONArray();
                }
                finish.run();
            }

            @Override
            public void fail(String msg) {
                if (msg != null && msg.contains("登录已过期")) {
                    handleError(msg);
                    return;
                }
                finish.run();
            }
        });
        ApiClient.get("/guardian/calls?elderlyId=" + elderlyId, new ApiClient.Cb() {
            @Override
            public void ok(JSONObject res) {
                calls = res.optJSONArray("data");
                if (calls == null) {
                    calls = new JSONArray();
                }
                finish.run();
            }

            @Override
            public void fail(String msg) {
                if (msg != null && msg.contains("登录已过期")) {
                    handleError(msg);
                    return;
                }
                finish.run();
            }
        });
    }

    private String today() {
        return new SimpleDateFormat("yyyy-MM-dd", Locale.CHINA).format(new Date());
    }

    private boolean isTodayCall(JSONObject c) {
        String time = c.optString("startTime", "");
        if (time.isEmpty()) {
            time = c.optString("createdAt", "");
        }
        return time.startsWith(today());
    }

    private boolean answered(JSONObject c) {
        String t = c.optString("answerType", "");
        return "语音".equals(t) || "按键".equals(t);
    }

    private boolean isSafeReportCall(JSONObject c) {
        if (c == null) {
            return false;
        }
        String callNo = c.optString("callNo", "");
        String asr = c.optString("asrText", "");
        return callNo.startsWith("SAFE-") || asr.contains("主动报平安");
    }

    private JSONObject safeReportCall() {
        for (int i = 0; i < calls.length(); i++) {
            JSONObject c = calls.optJSONObject(i);
            if (c != null && isTodayCall(c) && isSafeReportCall(c)) {
                return c;
            }
        }
        return null;
    }

    private boolean reportedToday() {
        return safeReportCall() != null;
    }

    private String safeReportStatus() {
        JSONObject c = safeReportCall();
        return c == null ? "" : c.optString("judgedStatus", "正常");
    }

    private int pendingEvents() {
        int n = 0;
        for (int i = 0; i < events.length(); i++) {
            JSONObject e = events.optJSONObject(i);
            if (e == null) {
                continue;
            }
            String s = e.optString("status", "");
            if (!"已关闭".equals(s) && !"已升级".equals(s)) {
                n++;
            }
        }
        return n;
    }

    private boolean ticketClosed(JSONObject t) {
        String s = t.optString("status", "");
        return "已闭环".equals(s) || "已关闭".equals(s) || "已撤销".equals(s);
    }

    private int openTickets() {
        int n = 0;
        for (int i = 0; i < tickets.length(); i++) {
            JSONObject t = tickets.optJSONObject(i);
            if (t != null && !ticketClosed(t)) {
                n++;
            }
        }
        return n;
    }

    private int todayAbnormal() {
        int n = 0;
        for (int i = 0; i < calls.length(); i++) {
            JSONObject c = calls.optJSONObject(i);
            if (c == null || !isTodayCall(c)) {
                continue;
            }
            String s = c.optString("judgedStatus", "");
            if ("关注".equals(s) || "无回应".equals(s) || "紧急".equals(s)) {
                n++;
            }
        }
        return n;
    }

    private void renderNoElder() {
        content.removeAllViews();
        LinearLayout card = Ui.card(this);
        card.addView(Ui.tv(this, "暂未找到与您手机号关联的老人档案。\n请联系社区网格员核对手机号。", 19f, Ui.C_TEXT, false));
        content.addView(card);
    }

    private void renderError(String msg) {
        content.removeAllViews();
        LinearLayout card = Ui.card(this);
        card.addView(Ui.tv(this, "加载失败：" + msg, 18f, Ui.C_RED, false));
        TextView retry = Ui.button(this, "重新加载", Ui.C_PRIMARY, 0xFFFFFFFF);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.topMargin = Ui.dp(this, 12);
        retry.setLayoutParams(lp);
        retry.setOnClickListener(v -> load());
        card.addView(retry);
        content.addView(card);
    }

    private void render() {
        content.removeAllViews();
        int pendingTotal = pendingEvents() + openTickets();
        int abnormal = todayAbnormal();
        boolean reported = reportedToday();
        String safeStatus = safeReportStatus();
        boolean safeAttention = reported && "关注".equals(safeStatus);
        boolean safeEmergency = reported && "紧急".equals(safeStatus);
        String name = elderly == null ? "" : elderly.optString("name", "");
        String address = elderly == null ? "" : elderly.optString("address", "");
        long elderlyId = elderly == null ? 0 : elderly.optLong("id", 0);

        // 顶部状态卡
        LinearLayout hero = Ui.vbox(this);
        hero.setBackground(Ui.gradient(new int[]{0xFF1E6352, 0xFF2D8068}, 22f,
                GradientDrawable.Orientation.TL_BR));
        hero.setPadding(Ui.dp(this, 18), Ui.dp(this, 18), Ui.dp(this, 18), Ui.dp(this, 18));
        hero.addView(Ui.tv(this, "今日平安状态 · 社区管理员跟进", 15f, 0xCCFFFFFF, true));

        String title;
        String desc;
        if (safeEmergency) {
            title = "已通知网格员";
            desc = "AI 判定紧急，已生成急救工单并转播给家属和网格员；系统不会自动拨打 120，是否送医由管理员核实决定。";
        } else if (safeAttention) {
            title = "已通知家属";
            desc = "AI 判定关注，已通知家属并进入异常核实链，社区管理员会尽快跟进。";
        } else if (pendingTotal > 0) {
            title = "有 " + pendingTotal + " 项守护事项待处理";
            desc = "社区管理员正在跟进相关事项，请在下方查看处理进度。";
        } else if (abnormal > 0) {
            title = "今日有异常记录，请关注";
            desc = "社区管理员会及时核实处理，请保持电话畅通。";
        } else if (reported) {
            title = "今天已报平安";
            desc = "社区管理员已经能看到您的平安状态。";
        } else {
            title = "今天一切正常";
            desc = "今日暂无异常记录。每日电话问安会持续守护您的安全。";
        }
        TextView tvTitle = Ui.tv(this, title, 27f, 0xFFFFFFFF, true);
        LinearLayout.LayoutParams tLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        tLp.topMargin = Ui.dp(this, 8);
        tvTitle.setLayoutParams(tLp);
        hero.addView(tvTitle);
        TextView tvDesc = Ui.tv(this, desc, 16f, 0xE6FFFFFF, false);
        LinearLayout.LayoutParams dLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        dLp.topMargin = Ui.dp(this, 6);
        tvDesc.setLayoutParams(dLp);
        hero.addView(tvDesc);

        if (elderly != null) {
            TextView person = Ui.tv(this, name + " · " + (address.isEmpty() ? "地址未登记" : address),
                    16f, 0xD9FFFFFF, false);
            LinearLayout.LayoutParams pLp = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            pLp.topMargin = Ui.dp(this, 6);
            person.setLayoutParams(pLp);
            hero.addView(person);
        }

        // 按住说话报平安（AI 三档判读：正常 / 关注 / 紧急）
        safeButtonView = Ui.button(this, "按住说话报平安", 0xFF2F8F68, 0xFFFFFFFF);
        LinearLayout.LayoutParams sbLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        sbLp.topMargin = Ui.dp(this, 16);
        safeButtonView.setLayoutParams(sbLp);
        safeButtonView.setOnTouchListener((v, event) -> onSafeButtonTouch(event, elderlyId));
        hero.addView(safeButtonView);
        safeHintView = Ui.tv(this, "", 14f, 0xD9FFFFFF, false);
        LinearLayout.LayoutParams shLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        shLp.topMargin = Ui.dp(this, 8);
        safeHintView.setLayoutParams(shLp);
        hero.addView(safeHintView);
        updateSafeButtonUi();

        // 一键求助
        TextView helpBtn = Ui.button(this, "一键求助（紧急情况）", Ui.C_RED, 0xFFFFFFFF);
        LinearLayout.LayoutParams hbLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        hbLp.topMargin = Ui.dp(this, 10);
        helpBtn.setLayoutParams(hbLp);
        helpBtn.setOnClickListener(v -> Ui.confirm(this, "确定要紧急求救吗？",
                "点击后立即通知社区管理员和网格员。\n没有紧急情况请点“我再想想”。",
                "确定紧急求救", "我再想想", () -> sendHelp(elderlyId)));
        hero.addView(helpBtn);

        // 联系网格员
        final String gridPhone = elderly == null ? "" : elderly.optString("gridPhone", "");
        String gridName = elderly == null ? "" : elderly.optString("gridName", "");
        TextView gridBtn = Ui.outlineButton(this,
                "联系网格员" + (gridPhone.isEmpty() ? "" : " " + gridPhone), Ui.C_PRIMARY, Ui.C_PRIMARY);
        gridBtn.setBackground(Ui.bg(0xFFFFFFFF, 14f));
        LinearLayout.LayoutParams gbLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        gbLp.topMargin = Ui.dp(this, 10);
        gridBtn.setLayoutParams(gbLp);
        gridBtn.setOnClickListener(v -> {
            if (gridPhone.isEmpty()) {
                Ui.alert(this, "提示", "网格员电话尚未登记，您可以使用一键求助通知社区管理员。");
            } else {
                startActivity(new Intent(Intent.ACTION_DIAL, Uri.parse("tel:" + gridPhone)));
            }
        });
        hero.addView(gridBtn);
        if (!gridName.isEmpty() && !gridPhone.isEmpty()) {
            TextView gHint = Ui.tv(this, "网格员：" + gridName, 14f, 0xCCFFFFFF, false);
            LinearLayout.LayoutParams gl = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            gl.topMargin = Ui.dp(this, 6);
            gHint.setLayoutParams(gl);
            hero.addView(gHint);
        }
        content.addView(hero);

        // 说明
        LinearLayout note = Ui.card(this);
        note.addView(Ui.tv(this, "每日问安：按 1 表示平安，按 2 表示需要求助。\n异常会通知社区管理员与网格员；系统不会自动拨打 120，情况危急请直接拨打 120。",
                15f, Ui.C_MUTED, false));
        content.addView(note);

        // 今日问安
        LinearLayout todayCard = Ui.card(this);
        todayCard.addView(Ui.tv(this, "今日问安", 21f, Ui.C_TEXT, true));
        int todayCount = 0;
        for (int i = 0; i < calls.length(); i++) {
            JSONObject c = calls.optJSONObject(i);
            if (c == null || !isTodayCall(c)) {
                continue;
            }
            todayCount++;
            String time = c.optString("startTime", c.optString("createdAt", ""));
            if (time.length() > 16) {
                time = time.substring(11, 16);
            }
            boolean safeCall = isSafeReportCall(c);
            String key = c.optString("dtmfKey", "");
            String keyLabel = "1".equals(key) ? "我没事" : ("2".equals(key) ? "求助" : "");
            String line = time + "  " + (answered(c) ? "已接通" : "未接通")
                    + (safeCall ? " · 语音报平安"
                    : (keyLabel.isEmpty() ? "" : " · 按键 " + key + "（" + keyLabel + "）"))
                    + " · " + c.optString("judgedStatus", "待判定");
            TextView tv = Ui.tv(this, line, 17f, Ui.C_TEXT, false);
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            lp.topMargin = Ui.dp(this, 8);
            tv.setLayoutParams(lp);
            todayCard.addView(tv);
            if (!c.optString("asrText", "").isEmpty()) {
                todayCard.addView(Ui.tv(this, "语音记录：" + c.optString("asrText"), 15f, Ui.C_MUTED, false));
            }
        }
        if (todayCount == 0) {
            todayCard.addView(Ui.tv(this, "等待今日问安，接通后记录会显示在这里。", 17f, Ui.C_MUTED, false));
        }
        content.addView(todayCard);

        // 后台摔倒守护（老人本人及已绑定家属可用）
        String role = Session.role();
        if ("ELDER".equals(role) || "FAMILY".equals(role)) {
            content.addView(buildGuardCard());
        }

        // 告警事件（可收起/展开）
        LinearLayout eventCard = Ui.card(this);
        LinearLayout eventHead = Ui.row(this);
        TextView evTitle = Ui.tv(this, "告警事件（" + events.length() + "）", 21f, Ui.C_TEXT, true);
        evTitle.setLayoutParams(Ui.weight(1));
        eventHead.addView(evTitle);
        if (events.length() > 0) {
            TextView evToggle = Ui.tv(this, eventsExpanded ? "收起 ▴" : "展开 ▾", 16f, Ui.C_PRIMARY, true);
            evToggle.setPadding(Ui.dp(this, 14), Ui.dp(this, 8), Ui.dp(this, 14), Ui.dp(this, 8));
            evToggle.setBackground(Ui.bg(Ui.C_SOFT_GREEN, 999f));
            evToggle.setClickable(true);
            evToggle.setOnClickListener(v -> {
                eventsExpanded = !eventsExpanded;
                renderKeepingScroll();
            });
            eventHead.addView(evToggle);
        }
        eventCard.addView(eventHead);

        if (events.length() == 0) {
            eventCard.addView(Ui.tv(this, "暂无告警事件", 17f, Ui.C_MUTED, false));
        } else if (!eventsExpanded) {
            TextView hint = Ui.tv(this, "共 " + events.length() + " 条记录，已收起，点这里或右上角“展开”查看",
                    16f, Ui.C_MUTED, false);
            LinearLayout.LayoutParams hl = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            hl.topMargin = Ui.dp(this, 8);
            hint.setLayoutParams(hl);
            hint.setPadding(0, Ui.dp(this, 6), 0, Ui.dp(this, 6));
            eventCard.addView(hint);
            eventCard.setClickable(true);
            eventCard.setOnClickListener(v -> {
                eventsExpanded = true;
                renderKeepingScroll();
            });
        } else {
            for (int i = 0; i < events.length(); i++) {
                final JSONObject ev = events.optJSONObject(i);
                if (ev == null) {
                    continue;
                }
                LinearLayout item = Ui.vbox(this);
                LinearLayout.LayoutParams ilp = new LinearLayout.LayoutParams(
                        ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
                ilp.topMargin = Ui.dp(this, 12);
                item.setLayoutParams(ilp);
                item.setPadding(0, Ui.dp(this, 4), 0, 0);

                String status = ev.optString("status", "");
                LinearLayout head = Ui.row(this);
                TextView t = Ui.tv(this, "L" + ev.optInt("level") + " · " + ev.optString("triggerCondition"),
                        18f, Ui.C_TEXT, true);
                t.setLayoutParams(Ui.weight(1));
                head.addView(t);
                head.addView(statusTag(status));
                item.addView(head);

                String deadline = ev.optString("deadline", "");
                if (deadline.length() > 16) {
                    deadline = deadline.substring(0, 16);
                }
                item.addView(Ui.tv(this, "链路 " + ev.optString("chainId") + " · " + ev.optString("path")
                        + " 链 · 回执期限 " + (deadline.isEmpty() ? "—" : deadline), 15f, Ui.C_MUTED, false));

                if (canConfirm(status)) {
                    TextView btn = Ui.smallButton(this, "确认安全", Ui.C_PRIMARY, 0xFFFFFFFF);
                    LinearLayout.LayoutParams blp = new LinearLayout.LayoutParams(
                            ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
                    blp.topMargin = Ui.dp(this, 8);
                    btn.setLayoutParams(blp);
                    btn.setOnClickListener(v -> confirmEvent(ev.optLong("id", 0)));
                    item.addView(btn);
                }
                eventCard.addView(item);
            }
        }
        content.addView(eventCard);

        // 急救工单（可收起/展开）
        LinearLayout ticketCard = Ui.card(this);
        LinearLayout ticketHead = Ui.row(this);
        TextView tkTitle = Ui.tv(this, "急救工单（" + tickets.length() + "）", 21f, Ui.C_TEXT, true);
        tkTitle.setLayoutParams(Ui.weight(1));
        ticketHead.addView(tkTitle);
        if (tickets.length() > 0) {
            TextView tkToggle = Ui.tv(this, ticketsExpanded ? "收起 ▴" : "展开 ▾", 16f, Ui.C_PRIMARY, true);
            tkToggle.setPadding(Ui.dp(this, 14), Ui.dp(this, 8), Ui.dp(this, 14), Ui.dp(this, 8));
            tkToggle.setBackground(Ui.bg(Ui.C_SOFT_GREEN, 999f));
            tkToggle.setClickable(true);
            tkToggle.setOnClickListener(v -> {
                ticketsExpanded = !ticketsExpanded;
                renderKeepingScroll();
            });
            ticketHead.addView(tkToggle);
        }
        ticketCard.addView(ticketHead);

        if (tickets.length() == 0) {
            ticketCard.addView(Ui.tv(this, "暂无急救工单", 17f, Ui.C_MUTED, false));
        } else if (!ticketsExpanded) {
            TextView tkHint = Ui.tv(this, "共 " + tickets.length() + " 条急救工单记录，已收起，点这里或右上角“展开”查看",
                    16f, Ui.C_MUTED, false);
            LinearLayout.LayoutParams thl = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            thl.topMargin = Ui.dp(this, 8);
            tkHint.setLayoutParams(thl);
            tkHint.setPadding(0, Ui.dp(this, 6), 0, Ui.dp(this, 6));
            ticketCard.addView(tkHint);
            ticketCard.setClickable(true);
            ticketCard.setOnClickListener(v -> {
                ticketsExpanded = true;
                renderKeepingScroll();
            });
        } else {
            for (int i = 0; i < tickets.length(); i++) {
                JSONObject tk = tickets.optJSONObject(i);
                if (tk == null) {
                    continue;
                }
                LinearLayout item = Ui.vbox(this);
                LinearLayout.LayoutParams ilp = new LinearLayout.LayoutParams(
                        ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
                ilp.topMargin = Ui.dp(this, 12);
                item.setLayoutParams(ilp);

                String status = tk.optString("status", "");
                LinearLayout head = Ui.row(this);
                TextView t = Ui.tv(this, tk.optString("triggerDesc", "紧急求助"), 18f, Ui.C_TEXT, true);
                t.setLayoutParams(Ui.weight(1));
                head.addView(t);
                boolean closed = ticketClosed(tk);
                head.addView(Ui.tag(this, status, closed ? Ui.C_SOFT_GREEN : Ui.C_SOFT_RED,
                        closed ? Ui.C_PRIMARY : Ui.C_RED));
                item.addView(head);

                String created = tk.optString("createdAt", "");
                if (created.length() > 16) {
                    created = created.substring(0, 16);
                }
                boolean revoked = "已撤销".equals(status) || tk.optInt("revoked", 0) == 1;
                String stateText = revoked ? "误报已撤销，撤销原因已留痕"
                        : (closed ? "管理员已处理完成，工单已闭环" : "等待社区管理员核实处理");
                item.addView(Ui.tv(this, "求救时间 " + created + " · " + stateText, 15f, Ui.C_MUTED, false));
                StringBuilder detail = new StringBuilder();
                detail.append("决策结果：").append(tk.optString("decision", "未决策").isEmpty()
                        ? "未决策" : tk.optString("decision", "未决策"));
                String verify = tk.optString("gridVerify", "");
                if (!verify.isEmpty()) {
                    detail.append("\n管理员核实：").append(verify);
                }
                String decisionBy = tk.optString("decisionBy", "");
                if (!decisionBy.isEmpty()) {
                    detail.append("（").append(decisionBy).append("）");
                }
                String closedAt = tk.optString("closedAt", "");
                if (!closedAt.isEmpty() && closedAt.length() > 16) {
                    detail.append("\n闭环时间：").append(closedAt.substring(0, 16));
                }
                TextView dv = Ui.tv(this, detail.toString(), 15f, Ui.C_TEXT, false);
                LinearLayout.LayoutParams dlp = new LinearLayout.LayoutParams(
                        ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
                dlp.topMargin = Ui.dp(this, 4);
                dv.setLayoutParams(dlp);
                item.addView(dv);
                ticketCard.addView(item);
            }
        }
        content.addView(ticketCard);

        // 刷新
        TextView refresh = Ui.outlineButton(this, "刷新数据", Ui.C_PRIMARY, Ui.C_PRIMARY);
        refresh.setOnClickListener(v -> load());
        content.addView(refresh);
        hasRendered = true;
    }

    private void renderKeepingScroll() {
        int y = scrollView.getScrollY();
        render();
        scrollView.post(() -> scrollView.scrollTo(0, y));
    }

    // ===================== 后台摔倒守护（前台服务 + 传感器） =====================

    private LinearLayout buildGuardCard() {
        LinearLayout card = Ui.card(this);
        boolean on = FallGuardService.isGuarding();

        LinearLayout head = Ui.row(this);
        TextView title = Ui.tv(this, "后台摔倒守护", 21f, Ui.C_TEXT, true);
        title.setLayoutParams(Ui.weight(1));
        head.addView(title);
        head.addView(Ui.tag(this, on ? "守护中" : "未开启",
                on ? Ui.C_SOFT_GREEN : Ui.C_SOFT_ORANGE,
                on ? Ui.C_PRIMARY : 0xFF9A641E));
        card.addView(head);

        TextView desc = Ui.tv(this, "前台服务常驻通知栏「守护中」，锁屏、切到其他应用也会持续读取加速度传感器；失重瞬间（g<2.5）会自动静默抓拍照片，由后端做 AI 双校验（加速度判断动没动，视觉判断躺没躺）。检测到疑似摔倒后 10 秒内可取消，未取消将按核验结果通知社区管理员和网格员。",
                15f, Ui.C_MUTED, false);
        LinearLayout.LayoutParams dl = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        dl.topMargin = Ui.dp(this, 8);
        desc.setLayoutParams(dl);
        card.addView(desc);

        boolean camGranted = checkSelfPermission(android.Manifest.permission.CAMERA)
                == android.content.pm.PackageManager.PERMISSION_GRANTED;
        TextView camHint = Ui.tv(this, camGranted
                        ? "相机权限已开启：失重瞬间会自动静默抓拍取证。"
                        : "未授予相机权限，暂无法抓拍照片，只能按加速度判定；点此前往系统设置允许相机权限，启用 AI 双校验。",
                14f, camGranted ? Ui.C_MUTED : 0xFF9A641E, false);
        LinearLayout.LayoutParams chl = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        chl.topMargin = Ui.dp(this, 6);
        camHint.setLayoutParams(chl);
        if (!camGranted) {
            camHint.setOnClickListener(v -> {
                Intent it = new Intent(android.provider.Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
                        android.net.Uri.parse("package:" + getPackageName()));
                startActivity(it);
            });
        }
        card.addView(camHint);

        // 灵敏度调节 / 测试入口
        int sensLevel = Session.guardSensitivity();
        TextView sensBtn = Ui.outlineButton(this,
                "灵敏度：" + FallGuardService.sensitivityName(sensLevel) + " · 调节 / 测试",
                Ui.C_PRIMARY, Ui.C_PRIMARY);
        LinearLayout.LayoutParams sbl = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        sbl.topMargin = Ui.dp(this, 10);
        sensBtn.setLayoutParams(sbl);
        sensBtn.setOnClickListener(v -> showSensitivityDialog());
        card.addView(sensBtn);

        TextView sensHint = Ui.tv(this, "当前阈值：" + FallGuardService.sensitivityThresholdText(sensLevel),
                14f, Ui.C_MUTED, false);
        LinearLayout.LayoutParams shl = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        shl.topMargin = Ui.dp(this, 6);
        sensHint.setLayoutParams(shl);
        card.addView(sensHint);

        if (on) {
            TextView test = Ui.button(this, "模拟传感器跌倒（测试）", Ui.C_RED, 0xFFFFFFFF);
            test.setTextSize(19f);
            LinearLayout.LayoutParams tl = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            tl.topMargin = Ui.dp(this, 12);
            test.setLayoutParams(tl);
            test.setOnClickListener(v -> triggerSimulatedFall());
            card.addView(test);

            TextView stop = Ui.outlineButton(this, "停止后台守护", Ui.C_RED, Ui.C_RED);
            LinearLayout.LayoutParams sl = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            sl.topMargin = Ui.dp(this, 10);
            stop.setLayoutParams(sl);
            stop.setOnClickListener(v -> Ui.confirm(this, "停止后台守护",
                    "停止后将不再后台检测摔倒，通知栏“守护中”也会消失。确定停止吗？",
                    "停止守护", "继续守护", () -> {
                        FallGuardService.stop(this);
                        renderKeepingScroll();
                        Ui.toast(this, "已停止后台守护");
                    }));
            card.addView(stop);
        } else {
            TextView start = Ui.button(this, "开启后台守护", Ui.C_PRIMARY, 0xFFFFFFFF);
            LinearLayout.LayoutParams sl = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            sl.topMargin = Ui.dp(this, 12);
            start.setLayoutParams(sl);
            start.setOnClickListener(v -> {
                Session.setGuardEnabled(true);
                FallGuardService.start(this);
                // 给服务一点启动时间后刷新状态
                card.postDelayed(() -> {
                    if (!isFinishing()) {
                        renderKeepingScroll();
                    }
                }, 500);
                Ui.toast(this, "已开启后台守护，通知栏会常驻「守护中」");
            });
            card.addView(start);
        }
        return card;
    }

    /** 用当前灵敏度触发一次传感器序列模拟跌倒。 */
    private void triggerSimulatedFall() {
        if (!FallGuardService.isGuarding()) {
            Session.setGuardEnabled(true);
            FallGuardService.start(this);
        }
        startService(new Intent(this, FallGuardService.class)
                .setAction(FallGuardService.ACTION_SIMULATE_FALL));
        Ui.toast(this, "正在用「" + FallGuardService.sensitivityName() + "」灵敏度测试，约 3-4 秒后弹出 10 秒取消倒计时");
    }

    /** 灵敏度调节弹窗：低 / 中 / 高，选中即生效，支持一键测试当前阈值。 */
    private void showSensitivityDialog() {
        final int current = Session.guardSensitivity();
        String[] titles = {"低灵敏度（不易误报）", "中灵敏度（推荐默认）", "高灵敏度（更易触发）"};
        LinearLayout box = Ui.vbox(this);
        int pad = Ui.dp(this, 18);
        box.setPadding(pad, Ui.dp(this, 8), pad, 0);
        RadioGroup group = new RadioGroup(this);
        group.setOrientation(RadioGroup.VERTICAL);
        for (int i = 0; i < titles.length; i++) {
            RadioButton rb = new RadioButton(this);
            rb.setId(i);
            rb.setText(titles[i] + "\n" + FallGuardService.sensitivityThresholdText(i));
            rb.setTextSize(15f);
            rb.setTextColor(Ui.C_TEXT);
            rb.setChecked(i == current);
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            lp.bottomMargin = Ui.dp(this, 6);
            rb.setLayoutParams(lp);
            group.addView(rb);
        }
        group.setOnCheckedChangeListener((g, checkedId) -> {
            Session.setGuardSensitivity(checkedId);
            Ui.toast(this, "已切换为「" + FallGuardService.sensitivityName(checkedId) + "」灵敏度："
                    + FallGuardService.sensitivityThresholdText(checkedId));
            renderKeepingScroll();
        });
        box.addView(group);
        new AlertDialog.Builder(this)
                .setTitle("摔倒检测灵敏度（当前：" + FallGuardService.sensitivityName(current) + "）")
                .setView(box)
                .setPositiveButton("完成", null)
                .setNeutralButton("测试跌倒", (d, w) -> triggerSimulatedFall())
                .setOnDismissListener(d -> renderKeepingScroll())
                .show();
    }


    private TextView statusTag(String status) {
        int bg;
        int color;
        if ("已关闭".equals(status)) {
            bg = Ui.C_SOFT_GREEN;
            color = Ui.C_PRIMARY;
        } else if ("已升级".equals(status)) {
            bg = Ui.C_SOFT_BLUE;
            color = Ui.C_BLUE;
        } else if ("已过期".equals(status)) {
            bg = Ui.C_SOFT_RED;
            color = Ui.C_RED;
        } else {
            bg = Ui.C_SOFT_ORANGE;
            color = 0xFF9A641E;
        }
        return Ui.tag(this, status, bg, color);
    }

    private boolean canConfirm(String status) {
        return "待通知".equals(status) || "已通知".equals(status) || "待回执".equals(status);
    }

    private boolean onSafeButtonTouch(MotionEvent event, long elderlyId) {
        switch (event.getActionMasked()) {
            case MotionEvent.ACTION_DOWN:
                if (FallGuardService.isAlerting()) {
                    Ui.alert(GuardianActivity.this, "跌倒确认优先",
                            "正在疑似跌倒的 10 秒确认倒计时中，请先处理跌倒提醒（点“我没事”取消或“立即求助”）；确认期间报平安不生效。");
                    return true;
                }
                if (reportedToday() || reporting || safeRecognizing || safeRecording) {
                    return true;
                }
                if (checkSelfPermission(Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED) {
                    requestPermissions(new String[]{Manifest.permission.RECORD_AUDIO}, 9002);
                    Ui.alert(GuardianActivity.this, "需要麦克风权限",
                            "语音报平安需要按住说话，请在弹出提示中点击“允许”，然后再按住按钮。");
                    return true;
                }
                safeRecording = true;
                updateSafeButtonUi();
                if (!safeRecorder.start()) {
                    safeRecording = false;
                    updateSafeButtonUi();
                    Ui.alert(GuardianActivity.this, "麦克风不可用", "请检查麦克风权限后重试，或直接点击“一键求助”。");
                }
                return true;
            case MotionEvent.ACTION_UP:
                finishSafeVoice();
                return true;
            case MotionEvent.ACTION_CANCEL:
                if (safeRecording) {
                    safeRecording = false;
                    safeRecorder.cancel();
                    updateSafeButtonUi();
                }
                return true;
            default:
                return true;
        }
    }

    private void updateSafeButtonUi() {
        if (safeButtonView == null) {
            return;
        }
        JSONObject safeCall = safeReportCall();
        boolean reported = safeCall != null;
        String status = safeCall == null ? "" : safeCall.optString("judgedStatus", "正常");
        String text;
        int color;
        if (safeRecording) {
            text = "● 正在聆听…松开提交";
            color = 0xFFC9473B;
        } else if (safeRecognizing) {
            text = "正在识别语音…";
            color = 0xFF6F8D82;
        } else if (reporting) {
            text = "正在提交…";
            color = 0xFF6F8D82;
        } else if (FallGuardService.isAlerting()) {
            text = "跌倒确认中，报平安不生效";
            color = 0xFFB45309;
        } else if (reported) {
            if ("紧急".equals(status)) {
                text = "!  已通知网格员";
                color = 0xFFC9473B;
            } else if ("关注".equals(status)) {
                text = "✓  已通知家属";
                color = 0xFFC07A1F;
            } else {
                text = "✓  今日已报平安";
                color = 0xFF5E9B84;
            }
        } else {
            text = "按住说话报平安";
            color = 0xFF2F8F68;
        }
        safeButtonView.setText(text);
        safeButtonView.setBackground(Ui.bg(color, 14f));
        safeButtonView.setEnabled(!reported && !reporting && !safeRecognizing);

        if (safeHintView != null) {
            String hint;
            if (safeRecording) {
                hint = "请说出今天的身体状况，松开后自动提交（最长 15 秒）。";
            } else if (safeRecognizing) {
                hint = "正在把您说的话转成文字，请稍候…";
            } else if (reporting) {
                hint = "AI 正在判断正常 / 关注 / 紧急，请稍候…";
            } else if (FallGuardService.isAlerting()) {
                hint = "疑似跌倒 10 秒确认中：请先点“我没事”取消或“立即求助”；确认期间报平安操作不生效。";
            } else if (reported && "紧急".equals(status)) {
                hint = "AI 判定紧急，已生成急救工单并通知家属和网格员；系统不会自动拨打 120。";
            } else if (reported && "关注".equals(status)) {
                hint = "AI 判定关注，已通知家属并进入异常核实链，社区管理员会尽快跟进。";
            } else if (reported) {
                hint = "社区管理员已经能看到您的平安状态，今天不会再重复外呼。";
            } else {
                hint = "按住按钮说出身体状况，松开后自动提交；AI 会判断正常 / 关注 / 紧急。";
            }
            safeHintView.setText(hint);
        }
    }

    private void finishSafeVoice() {
        if (!safeRecording) {
            return;
        }
        safeRecording = false;
        safeRecognizing = true;
        updateSafeButtonUi();
        byte[] wav;
        try {
            wav = safeRecorder.stop();
        } catch (Exception e) {
            safeRecognizing = false;
            updateSafeButtonUi();
            Ui.alert(GuardianActivity.this, "语音报平安",
                    e.getMessage() == null ? "录音失败，请再试一次" : e.getMessage());
            return;
        }
        if (wav == null || wav.length == 0) {
            safeRecognizing = false;
            updateSafeButtonUi();
            return;
        }
        JSONObject body = new JSONObject();
        try {
            body.put("audio", Base64.encodeToString(wav, Base64.NO_WRAP));
        } catch (Exception ignored) {
        }
        ApiClient.post("/asr", body, new ApiClient.Cb() {
            @Override
            public void ok(JSONObject res) {
                JSONObject data = res.optJSONObject("data");
                String text = data == null ? "" : data.optString("text", "").trim();
                if (text.isEmpty()) {
                    safeRecognizing = false;
                    updateSafeButtonUi();
                    Ui.alert(GuardianActivity.this, "语音报平安", "没有听清您说的话，请靠近手机再试一次。");
                    return;
                }
                submitSafeReport(text);
            }

            @Override
            public void fail(String msg) {
                safeRecognizing = false;
                updateSafeButtonUi();
                Ui.alert(GuardianActivity.this, "语音识别失败",
                        (msg == null || msg.isEmpty() ? "网络异常" : msg) + "\n请重试，情况紧急请直接点击“一键求助”。");
            }
        });
    }

    private void submitSafeReport(String text) {
        if (FallGuardService.isAlerting()) {
            safeRecognizing = false;
            updateSafeButtonUi();
            Ui.alert(GuardianActivity.this, "跌倒确认优先", "疑似跌倒确认期间报平安不生效，请先处理跌倒提醒。");
            return;
        }
        long elderlyId = elderly == null ? 0 : elderly.optLong("id", 0);
        safeRecognizing = false;
        reporting = true;
        updateSafeButtonUi();
        JSONObject body = new JSONObject();
        try {
            body.put("action", "reportSafe");
            body.put("elderlyId", elderlyId);
            body.put("text", text);
        } catch (Exception ignored) {
        }
        ApiClient.post("/guardian/calls", body, new ApiClient.Cb() {
            @Override
            public void ok(JSONObject res) {
                reporting = false;
                JSONObject data = res.optJSONObject("data");
                String message = data == null ? "" : data.optString("message", "");
                if (message.isEmpty()) {
                    message = res.optString("msg", "已向社区报平安");
                }
                Ui.alert(GuardianActivity.this, "语音报平安", message);
                load();
            }

            @Override
            public void fail(String msg) {
                reporting = false;
                updateSafeButtonUi();
                handleError(msg);
            }
        });
    }

    private void sendHelp(long elderlyId) {
        JSONObject body = new JSONObject();
        try {
            body.put("action", "selfHelp");
            body.put("elderlyId", elderlyId);
        } catch (Exception ignored) {
        }
        ApiClient.post("/guardian/emergency-tickets", body, new ApiClient.Cb() {
            @Override
            public void ok(JSONObject res) {
                Ui.alert(GuardianActivity.this, "求助已发送",
                        "已通知社区管理员和网格员，请保持电话畅通。\n系统不会自动拨打 120，如情况危急请直接拨打 120。");
                load();
            }

            @Override
            public void fail(String msg) {
                Ui.alert(GuardianActivity.this, "求助发送失败", msg + "\n如情况危急请直接拨打 120。");
            }
        });
    }

    private void confirmEvent(long eventId) {
        JSONObject body = new JSONObject();
        try {
            body.put("eventId", eventId);
            body.put("result", "确认安全（居民端）");
        } catch (Exception ignored) {
        }
        ApiClient.post("/guardian/response/confirm", body, new ApiClient.Cb() {
            @Override
            public void ok(JSONObject res) {
                Ui.alert(GuardianActivity.this, "已确认", res.optString("msg", "已确认安全"));
                load();
            }

            @Override
            public void fail(String msg) {
                handleError(msg);
            }
        });
    }
}
