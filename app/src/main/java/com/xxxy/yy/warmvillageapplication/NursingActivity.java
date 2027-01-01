package com.xxxy.yy.warmvillageapplication;

import android.app.AlertDialog;
import android.graphics.drawable.GradientDrawable;
import android.os.Bundle;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.EditText;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.RatingBar;
import android.widget.ScrollView;
import android.widget.TextView;

import com.google.android.material.chip.ChipGroup;

import org.json.JSONArray;
import org.json.JSONObject;

import java.net.URLEncoder;
import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Calendar;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/** 社区养老院：机构展示、ADL 照护评估与智能推荐、政策速查、预约参观。 */
public class NursingActivity extends BaseActivity {

    private static final String[] TAB_NAMES = {"机构展示", "照护评估", "政策速查", "我的预约"};

    private static class AdlQ {
        String key;
        String title;
        String question;
        boolean optional;
        boolean rehab;
        String[] labels;
        String[] texts;
        int[] scores;

        AdlQ(String key, String title, String question, boolean optional, boolean rehab,
             String[] labels, String[] texts, int[] scores) {
            this.key = key;
            this.title = title;
            this.question = question;
            this.optional = optional;
            this.rehab = rehab;
            this.labels = labels;
            this.texts = texts;
            this.scores = scores;
        }
    }

    private LinearLayout content;
    private ScrollView scrollView;
    private final TextView[] tabViews = new TextView[4];
    private int tab = 0;

    private JSONArray homes = new JSONArray();
    private JSONArray visits = new JSONArray();
    private JSONArray linkedElderly = new JSONArray();
    private JSONObject me = new JSONObject();
    private final List<String> conditions = new ArrayList<>();
    private final List<String> roomTypes = new ArrayList<>();
    private final List<String> timeSlots = new ArrayList<>();

    // 评估/推荐状态
    private final List<AdlQ> questions = buildQuestions();
    private final List<String[]> chat = new ArrayList<>();
    private int assessIndex = 0;
    private final Map<String, Integer> assessScores = new LinkedHashMap<>();
    private boolean assessRehab = false;
    private boolean assessLoading = false;
    private boolean assessResultShown = false;
    private JSONObject assessResult = null;
    private String recBudget = "";
    private String recRoomType = "不限";
    private boolean recLoading = false;
    private boolean recDone = false;
    private JSONArray recHomes = new JSONArray();

    // 政策速查状态
    private String policyAge = "";
    private String policyCondition = "自理";
    private boolean policyDone = false;
    private JSONArray policies = new JSONArray();
    private boolean policyLoading = false;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        conditions.add("自理");
        conditions.add("半失能");
        conditions.add("失能");
        conditions.add("术后康复");
        roomTypes.add("不限");
        roomTypes.add("单人间");
        roomTypes.add("双人间");
        roomTypes.add("多人护理间");
        roomTypes.add("日间照料床位");
        timeSlots.add("上午 09:30-11:00");
        timeSlots.add("下午 14:30-16:00");
        timeSlots.add("傍晚 16:00-17:30");
        resetAssessState();

        LinearLayout root = Ui.root(this);
        root.addView(Ui.header(this, "社区养老院"));
        root.addView(buildTabBar());
        scrollView = Ui.scroll(this, null);
        content = Ui.vbox(this);
        content.setPadding(Ui.dp(this, 16), Ui.dp(this, 14), Ui.dp(this, 16), Ui.dp(this, 24));
        scrollView.addView(content);
        root.addView(scrollView, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f));
        setContentView(root);

        showLoading("正在加载社区养老服务机构信息…");
        loadHome();
    }

    private LinearLayout buildTabBar() {
        LinearLayout bar = Ui.row(this);
        bar.setBackgroundColor(Ui.C_CARD);
        bar.setPadding(Ui.dp(this, 8), Ui.dp(this, 8), Ui.dp(this, 8), Ui.dp(this, 10));
        for (int i = 0; i < TAB_NAMES.length; i++) {
            final int idx = i;
            TextView t = Ui.tv(this, TAB_NAMES[i], 17f, Ui.C_MUTED, true);
            t.setGravity(Gravity.CENTER);
            t.setPadding(0, Ui.dp(this, 12), 0, Ui.dp(this, 12));
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
            lp.setMargins(Ui.dp(this, 3), 0, Ui.dp(this, 3), 0);
            t.setLayoutParams(lp);
            t.setClickable(true);
            t.setOnClickListener(v -> switchTab(idx));
            tabViews[i] = t;
            bar.addView(t);
        }
        styleTabs();
        return bar;
    }

    private void styleTabs() {
        for (int i = 0; i < tabViews.length; i++) {
            boolean on = i == tab;
            tabViews[i].setBackground(Ui.bg(on ? Ui.C_SOFT_GREEN : 0xFFF4F8F6, 12f));
            tabViews[i].setTextColor(on ? Ui.C_PRIMARY : Ui.C_MUTED);
        }
    }

    private void switchTab(int t) {
        tab = t;
        styleTabs();
        scrollView.post(() -> scrollView.scrollTo(0, 0));
        render();
    }

    private void showLoading(String text) {
        content.removeAllViews();
        TextView tv = Ui.tv(this, text, 19f, Ui.C_MUTED, false);
        tv.setGravity(Gravity.CENTER);
        tv.setPadding(0, Ui.dp(this, 40), 0, 0);
        content.addView(tv);
    }

    private void loadHome() {
        ApiClient.get("/nursing/home", new ApiClient.Cb() {
            @Override
            public void ok(JSONObject res) {
                JSONObject d = res.optJSONObject("data");
                if (d == null) {
                    d = new JSONObject();
                }
                homes = d.optJSONArray("homes");
                if (homes == null) {
                    homes = new JSONArray();
                }
                visits = d.optJSONArray("visits");
                if (visits == null) {
                    visits = new JSONArray();
                }
                linkedElderly = d.optJSONArray("linkedElderly");
                if (linkedElderly == null) {
                    linkedElderly = new JSONArray();
                }
                me = d.optJSONObject("me");
                if (me == null) {
                    me = new JSONObject();
                }
                List<String> c = parseList(d.optJSONArray("conditions"));
                if (!c.isEmpty()) {
                    conditions.clear();
                    conditions.addAll(c);
                }
                List<String> rt = parseList(d.optJSONArray("roomTypes"));
                if (!rt.isEmpty()) {
                    roomTypes.clear();
                    roomTypes.addAll(rt);
                }
                List<String> ts = parseList(d.optJSONArray("timeSlots"));
                if (!ts.isEmpty()) {
                    timeSlots.clear();
                    timeSlots.addAll(ts);
                }
                render();
            }

            @Override
            public void fail(String msg) {
                handleError(msg);
                content.removeAllViews();
                LinearLayout card = Ui.card(NursingActivity.this);
                card.addView(Ui.tv(NursingActivity.this, "加载失败：" + msg, 18f, Ui.C_RED, false));
                TextView retry = Ui.button(NursingActivity.this, "重新加载", Ui.C_PRIMARY, 0xFFFFFFFF);
                LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                        ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
                lp.topMargin = Ui.dp(NursingActivity.this, 12);
                retry.setLayoutParams(lp);
                retry.setOnClickListener(v -> loadHome());
                card.addView(retry);
                content.addView(card);
            }
        });
    }

    private List<String> parseList(JSONArray arr) {
        List<String> list = new ArrayList<>();
        if (arr != null) {
            for (int i = 0; i < arr.length(); i++) {
                String s = arr.optString(i, "");
                if (!s.isEmpty()) {
                    list.add(s);
                }
            }
        }
        return list;
    }

    private void render() {
        if (tab == 0) {
            renderHomes();
        } else if (tab == 1) {
            renderAssess();
        } else if (tab == 2) {
            renderPolicy();
        } else {
            renderVisits();
        }
    }

    private String money(double v) {
        if (Math.abs(v - Math.round(v)) < 0.001) {
            return String.valueOf(Math.round(v));
        }
        return String.format(Locale.CHINA, "%.2f", v);
    }

    private String dateStr(int offsetDays) {
        Calendar c = Calendar.getInstance();
        c.add(Calendar.DAY_OF_MONTH, offsetDays);
        return new SimpleDateFormat("yyyy-MM-dd", Locale.CHINA).format(c.getTime());
    }

    // ===================== 机构展示 =====================

    private void renderHomes() {
        content.removeAllViews();

        LinearLayout hero = Ui.vbox(this);
        hero.setBackground(Ui.gradient(new int[]{0xFF1D5F75, 0xFF2F8A8C}, 20f,
                GradientDrawable.Orientation.TL_BR));
        hero.setPadding(Ui.dp(this, 18), Ui.dp(this, 18), Ui.dp(this, 18), Ui.dp(this, 18));
        hero.addView(Ui.tv(this, "家门口的嵌入式养老服务中心", 23f, 0xFFFFFFFF, true));
        hero.addView(Ui.tv(this, "步行 15 分钟养老服务圈 · 看机构、查服务、预约参观\n收费仅作展示参考，平台不提供在线支付与结算",
                15f, 0xE6FFFFFF, false));
        content.addView(hero);

        if (homes.length() == 0) {
            LinearLayout empty = Ui.card(this);
            empty.addView(Ui.tv(this, "暂未发布养老服务机构信息", 18f, Ui.C_MUTED, false));
            content.addView(empty);
            return;
        }

        for (int i = 0; i < homes.length(); i++) {
            final JSONObject h = homes.optJSONObject(i);
            if (h == null) {
                continue;
            }
            LinearLayout card = Ui.card(this);
            card.setPadding(Ui.dp(this, 12), Ui.dp(this, 12), Ui.dp(this, 12), Ui.dp(this, 14));

            String cover = "";
            JSONArray photos = h.optJSONArray("photos");
            if (photos != null && photos.length() > 0) {
                JSONObject p0 = photos.optJSONObject(0);
                if (p0 != null) {
                    cover = p0.optString("url", "");
                }
            }
            if (!cover.isEmpty()) {
                ImageView iv = Ui.imageView(this, 150);
                ImageLoader.load(iv, Session.imageUrl(cover), 0xFFE4EFEA);
                card.addView(iv);
            }

            LinearLayout nameRow = Ui.row(this);
            LinearLayout.LayoutParams nrLp = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            nrLp.topMargin = Ui.dp(this, 10);
            nameRow.setLayoutParams(nrLp);
            TextView name = Ui.tv(this, h.optString("name"), 22f, Ui.C_TEXT, true);
            name.setLayoutParams(Ui.weight(1));
            nameRow.addView(name);
            nameRow.addView(Ui.tv(this, "★ " + h.optString("star"), 18f, Ui.C_ORANGE, true));
            card.addView(nameRow);

            TextView tagline = Ui.tv(this, h.optString("tagline"), 17f, Ui.C_PRIMARY, false);
            LinearLayout.LayoutParams tl = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            tl.topMargin = Ui.dp(this, 4);
            tagline.setLayoutParams(tl);
            card.addView(tagline);

            TextView addr = Ui.tv(this, "地址：" + h.optString("address"), 15f, Ui.C_MUTED, false);
            card.addView(addr);

            String stats = "参考收费 ¥" + money(h.optDouble("ref_fee", 0)) + "/月起 · 空余 "
                    + h.optInt("beds_free", 0) + "/" + h.optInt("beds_total", 0) + " 床 · 面积 "
                    + money(h.optDouble("area", 0)) + "㎡";
            TextView statsTv = Ui.tv(this, stats, 16f, Ui.C_TEXT, true);
            LinearLayout.LayoutParams sl = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            sl.topMargin = Ui.dp(this, 6);
            statsTv.setLayoutParams(sl);
            card.addView(statsTv);

            // 服务分类
            List<String> cats = new ArrayList<>();
            JSONArray services = h.optJSONArray("services");
            if (services != null) {
                for (int k = 0; k < services.length(); k++) {
                    JSONObject s = services.optJSONObject(k);
                    if (s != null) {
                        String cat = s.optString("category", "");
                        if (!cat.isEmpty() && !cats.contains(cat)) {
                            cats.add(cat);
                        }
                    }
                }
            }
            if (!cats.isEmpty()) {
                TextView catTv = Ui.tv(this, "服务：" + join(cats, " · "), 15f, Ui.C_MUTED, false);
                LinearLayout.LayoutParams cl = new LinearLayout.LayoutParams(
                        ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
                cl.topMargin = Ui.dp(this, 4);
                catTv.setLayoutParams(cl);
                card.addView(catTv);
            }

            LinearLayout btnRow = Ui.row(this);
            LinearLayout.LayoutParams bl = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            bl.topMargin = Ui.dp(this, 12);
            btnRow.setLayoutParams(bl);

            TextView detail = Ui.outlineButton(this, "查看详情", Ui.C_PRIMARY, Ui.C_PRIMARY);
            detail.setLayoutParams(Ui.weight(1));
            detail.setOnClickListener(v -> openHomeDetail(h));
            btnRow.addView(detail);

            TextView book = Ui.button(this, "预约参观", Ui.C_PRIMARY, 0xFFFFFFFF);
            LinearLayout.LayoutParams blp = Ui.weight(1);
            blp.leftMargin = Ui.dp(this, 10);
            book.setLayoutParams(blp);
            book.setOnClickListener(v -> openBooking(h.optLong("id", 0)));
            btnRow.addView(book);
            card.addView(btnRow);

            content.addView(card);
        }

        TextView refresh = Ui.outlineButton(this, "刷新机构信息", Ui.C_PRIMARY, Ui.C_PRIMARY);
        refresh.setOnClickListener(v -> loadHome());
        content.addView(refresh);
    }

    private String join(List<String> list, String sep) {
        StringBuilder sb = new StringBuilder();
        for (String s : list) {
            if (sb.length() > 0) {
                sb.append(sep);
            }
            sb.append(s);
        }
        return sb.toString();
    }

    private void openHomeDetail(final JSONObject h) {
        ScrollView sv = new ScrollView(this);
        LinearLayout box = Ui.vbox(this);
        box.setPadding(Ui.dp(this, 18), Ui.dp(this, 8), Ui.dp(this, 18), Ui.dp(this, 12));

        box.addView(Ui.tv(this, h.optString("name"), 23f, Ui.C_TEXT, true));
        TextView tag = Ui.tv(this, h.optString("tagline"), 17f, Ui.C_PRIMARY, false);
        LinearLayout.LayoutParams tl = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        tl.topMargin = Ui.dp(this, 4);
        tag.setLayoutParams(tl);
        box.addView(tag);

        String metrics = "★ " + h.optString("star") + " · 面积 " + money(h.optDouble("area", 0))
                + "㎡ · 床位 " + h.optInt("beds_free", 0) + "/" + h.optInt("beds_total", 0)
                + "\n参考收费 ¥" + money(h.optDouble("ref_fee", 0)) + "/月起";
        TextView mTv = Ui.tv(this, metrics, 17f, Ui.C_TEXT, true);
        LinearLayout.LayoutParams ml = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        ml.topMargin = Ui.dp(this, 10);
        mTv.setLayoutParams(ml);
        box.addView(mTv);

        box.addView(Ui.tv(this, "地址：" + h.optString("address") + "\n咨询电话：" + h.optString("phone"),
                16f, Ui.C_MUTED, false));
        TextView intro = Ui.tv(this, h.optString("intro"), 16f, Ui.C_TEXT, false);
        LinearLayout.LayoutParams il = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        il.topMargin = Ui.dp(this, 10);
        intro.setLayoutParams(il);
        box.addView(intro);

        // 环境照片
        JSONArray photos = h.optJSONArray("photos");
        if (photos != null && photos.length() > 0) {
            box.addView(sectionTitle("环境照片"));
            for (int i = 0; i < photos.length(); i++) {
                JSONObject p = photos.optJSONObject(i);
                if (p == null) {
                    continue;
                }
                String url = p.optString("url", "");
                if (!url.isEmpty()) {
                    ImageView iv = Ui.imageView(this, 138);
                    LinearLayout.LayoutParams pl = new LinearLayout.LayoutParams(
                            ViewGroup.LayoutParams.MATCH_PARENT, Ui.dp(this, 138));
                    pl.topMargin = Ui.dp(this, 8);
                    iv.setLayoutParams(pl);
                    ImageLoader.load(iv, Session.imageUrl(url), 0xFFE4EFEA);
                    box.addView(iv);
                }
                TextView t = Ui.tv(this, p.optString("title"), 17f, Ui.C_TEXT, true);
                LinearLayout.LayoutParams tlp = new LinearLayout.LayoutParams(
                        ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
                tlp.topMargin = Ui.dp(this, 6);
                t.setLayoutParams(tlp);
                box.addView(t);
                box.addView(Ui.tv(this, p.optString("desc"), 14f, Ui.C_MUTED, false));
            }
        }

        // 服务清单
        JSONArray services = h.optJSONArray("services");
        if (services != null && services.length() > 0) {
            box.addView(sectionTitle("服务清单"));
            for (int i = 0; i < services.length(); i++) {
                JSONObject s = services.optJSONObject(i);
                if (s == null) {
                    continue;
                }
                LinearLayout sc = Ui.vbox(this);
                sc.setBackground(Ui.bg(0xFFF7FAF8, 12f));
                sc.setPadding(Ui.dp(this, 12), Ui.dp(this, 10), Ui.dp(this, 12), Ui.dp(this, 10));
                LinearLayout.LayoutParams scl = new LinearLayout.LayoutParams(
                        ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
                scl.topMargin = Ui.dp(this, 8);
                sc.setLayoutParams(scl);
                sc.addView(Ui.tv(this, s.optString("name") + " · " + s.optString("category"), 18f, Ui.C_TEXT, true));
                sc.addView(Ui.tv(this, "服务内容：" + s.optString("content")
                        + "\n服务时长：" + s.optString("duration")
                        + "\n适合人群：" + s.optString("suitable")
                        + "\n注意事项：" + s.optString("notice"), 15f, Ui.C_MUTED, false));
                box.addView(sc);
            }
        }

        // 房型收费
        JSONArray rooms = h.optJSONArray("rooms");
        if (rooms != null && rooms.length() > 0) {
            box.addView(sectionTitle("床位房型与收费（仅展示）"));
            for (int i = 0; i < rooms.length(); i++) {
                JSONObject r = rooms.optJSONObject(i);
                if (r == null) {
                    continue;
                }
                TextView rv = Ui.tv(this, r.optString("type") + " · " + r.optInt("beds", 1) + " 床\n"
                        + r.optString("price") + " · " + r.optString("status") + "\n" + r.optString("desc"),
                        15f, Ui.C_TEXT, false);
                LinearLayout.LayoutParams rl = new LinearLayout.LayoutParams(
                        ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
                rl.topMargin = Ui.dp(this, 8);
                rv.setLayoutParams(rl);
                box.addView(rv);
            }
        }
        String feeNote = h.optString("fee_note", "");
        if (!feeNote.isEmpty()) {
            TextView fn = Ui.tv(this, feeNote, 14f, Ui.C_MUTED, false);
            LinearLayout.LayoutParams fl = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            fl.topMargin = Ui.dp(this, 12);
            fn.setLayoutParams(fl);
            box.addView(fn);
        }

        sv.addView(box);
        new AlertDialog.Builder(this)
                .setTitle("机构详情")
                .setView(sv)
                .setPositiveButton("预约参观", (d, w) -> openBooking(h.optLong("id", 0)))
                .setNegativeButton("关闭", null)
                .show();
    }

    private TextView sectionTitle(String text) {
        TextView t = Ui.tv(this, text, 20f, Ui.C_PRIMARY, true);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.topMargin = Ui.dp(this, 16);
        lp.bottomMargin = Ui.dp(this, 2);
        t.setLayoutParams(lp);
        return t;
    }

    private void openBooking(final long homeId) {
        if (homes.length() == 0) {
            Ui.toast(this, "暂无可预约的机构");
            return;
        }
        JSONObject home = null;
        for (int i = 0; i < homes.length(); i++) {
            JSONObject h = homes.optJSONObject(i);
            if (h != null && h.optLong("id", 0) == homeId) {
                home = h;
                break;
            }
        }
        if (home == null) {
            Ui.toast(this, "请选择养老机构");
            return;
        }

        ScrollView sv = new ScrollView(this);
        LinearLayout box = Ui.vbox(this);
        box.setPadding(Ui.dp(this, 18), Ui.dp(this, 8), Ui.dp(this, 18), Ui.dp(this, 12));

        box.addView(Ui.tv(this, "预约机构：" + home.optString("name"), 18f, Ui.C_TEXT, true));

        TextView dateLabel = Ui.label(this, "参观日期（如 2026-12-20）", 17f, Ui.C_TEXT, true);
        LinearLayout.LayoutParams dl = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        dl.topMargin = Ui.dp(this, 12);
        dateLabel.setLayoutParams(dl);
        box.addView(dateLabel);
        final String today = dateStr(0);
        final EditText etDate = Ui.input(this, "yyyy-MM-dd");
        etDate.setText(dateStr(1));
        box.addView(etDate);

        box.addView(Ui.label(this, "参观时段", 17f, Ui.C_TEXT, true));
        final ChipGroup slotGroup = Ui.chipGroup(this, timeSlots, timeSlots.get(0), null);
        box.addView(slotGroup);

        box.addView(Ui.label(this, "参观人数", 17f, Ui.C_TEXT, true));
        final EditText etVisitors = Ui.numberInput(this, "人数");
        etVisitors.setText("1");
        box.addView(etVisitors);

        String elderlyText = "暂不指定";
        long defaultElderlyId = 0;
        if (linkedElderly.length() > 0) {
            JSONObject el = linkedElderly.optJSONObject(0);
            if (el != null) {
                defaultElderlyId = el.optLong("id", 0);
                elderlyText = el.optString("name") + "（" + el.optString("relation", "本人") + "）";
            }
        }
        final long elderlyId = defaultElderlyId;
        TextView eTv = Ui.tv(this, "为哪位老人预约：" + elderlyText, 16f, Ui.C_MUTED, false);
        LinearLayout.LayoutParams el = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        el.topMargin = Ui.dp(this, 12);
        eTv.setLayoutParams(el);
        box.addView(eTv);

        box.addView(Ui.label(this, "联系人", 17f, Ui.C_TEXT, true));
        final EditText etName = Ui.input(this, "联系人姓名");
        etName.setText(me.optString("name", Session.displayName()));
        box.addView(etName);

        box.addView(Ui.label(this, "联系电话", 17f, Ui.C_TEXT, true));
        final EditText etPhone = Ui.input(this, "联系电话");
        etPhone.setInputType(android.text.InputType.TYPE_CLASS_PHONE);
        etPhone.setText(me.optString("phone", Session.phone()));
        box.addView(etPhone);

        box.addView(Ui.label(this, "备注（可选）", 17f, Ui.C_TEXT, true));
        final EditText etNote = Ui.input(this, "想重点了解什么，如康复训练、房间环境");
        box.addView(etNote);

        final TextView submit = Ui.button(this, "提交预约", Ui.C_PRIMARY, 0xFFFFFFFF);
        LinearLayout.LayoutParams sb = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        sb.topMargin = Ui.dp(this, 16);
        submit.setLayoutParams(sb);
        box.addView(submit);

        sv.addView(box);
        final AlertDialog dialog = new AlertDialog.Builder(this)
                .setTitle("预约参观")
                .setView(sv)
                .setNegativeButton("取消", null)
                .create();
        dialog.show();

        submit.setOnClickListener(v -> {
            String visitDate = etDate.getText().toString().trim();
            if (!visitDate.matches("\\d{4}-\\d{2}-\\d{2}")) {
                Ui.toast(this, "请按 yyyy-MM-dd 填写参观日期");
                return;
            }
            if (visitDate.compareTo(today) < 0) {
                Ui.toast(this, "参观日期不能早于今天");
                return;
            }
            String slot = Ui.selectedChip(slotGroup);
            if (slot == null || slot.isEmpty()) {
                Ui.toast(this, "请选择参观时段");
                return;
            }
            String contactName = etName.getText().toString().trim();
            String contactPhone = etPhone.getText().toString().trim();
            if (contactName.isEmpty()) {
                Ui.toast(this, "请填写联系人");
                return;
            }
            if (!contactPhone.matches("\\d{6,20}")) {
                Ui.toast(this, "请填写正确的联系电话");
                return;
            }
            int visitors = 1;
            try {
                visitors = Math.max(1, Integer.parseInt(etVisitors.getText().toString().trim()));
            } catch (Exception ignored) {
            }
            try {
                JSONObject body = new JSONObject();
                body.put("action", "visit/create");
                body.put("homeId", homeId);
                body.put("elderlyId", elderlyId);
                body.put("visitDate", visitDate);
                body.put("timeSlot", slot);
                body.put("visitors", visitors);
                body.put("contactName", contactName);
                body.put("contactPhone", contactPhone);
                body.put("note", etNote.getText().toString().trim());
                ApiClient.post("/nursing/action", body, new ApiClient.Cb() {
                    @Override
                    public void ok(JSONObject res) {
                        if (dialog.isShowing()) {
                            dialog.dismiss();
                        }
                        Ui.alert(NursingActivity.this, "预约已提交",
                                "预约已提交，等待社区管理员审核。\n可在“我的预约”中查看进度。");
                        loadHome();
                        switchTab(3);
                    }

                    @Override
                    public void fail(String msg) {
                        handleError(msg);
                    }
                });
            } catch (Exception ignored) {
            }
        });
    }

    // ===================== 照护评估与智能推荐 =====================

    private List<AdlQ> buildQuestions() {
        List<AdlQ> list = new ArrayList<>();
        list.add(new AdlQ("eating", "进食", "老人能自己吃饭吗？", false, false,
                new String[]{"能独立进食", "需要部分帮助", "完全依赖"},
                new String[]{"不需要帮助，能自己用筷子或勺子吃完一餐", "需要人夹菜、切碎食物或协助进食", "需要人喂食，自己无法进食"},
                new int[]{10, 5, 0}));
        list.add(new AdlQ("bathing", "洗澡", "老人能自己洗澡吗？", false, false,
                new String[]{"能独立完成", "需要帮助"},
                new String[]{"不需要帮助，能自己完成洗浴", "需要人协助洗浴、擦身或使用助浴服务"},
                new int[]{5, 0}));
        list.add(new AdlQ("dressing", "穿衣", "老人能自己穿脱衣服吗？", false, false,
                new String[]{"能独立完成", "需要部分帮助", "完全依赖"},
                new String[]{"能自己穿脱衣物、系扣子和鞋袜", "需要人协助扣纽扣、穿鞋袜或整理衣物", "自己无法穿脱衣物，需要人全程帮忙"},
                new int[]{10, 5, 0}));
        list.add(new AdlQ("toilet", "如厕", "老人能自己如厕吗？", false, false,
                new String[]{"能独立如厕", "需要部分帮助", "完全依赖"},
                new String[]{"能自己上厕所、清洁，不需要帮助", "需要人协助保持平衡、整理衣裤或使用便器", "需要人协助如厕或使用便器，自己无法完成"},
                new int[]{10, 5, 0}));
        list.add(new AdlQ("transfer", "上下床", "老人能自己上下床、在床和椅子之间移动吗？", false, false,
                new String[]{"独立完成", "需少量帮助", "需大量帮助", "完全依赖"},
                new String[]{"能自己上下床和移位，不需要帮助", "需要人轻微搀扶或提醒就能完成", "需要人协助才能坐起、下床或移位", "卧床不起，需要人搬动"},
                new int[]{15, 10, 5, 0}));
        list.add(new AdlQ("mobility", "行走", "老人能在室内外平地行走吗？", false, false,
                new String[]{"独立行走", "需少量帮助", "需轮椅或大量帮助", "不能行走"},
                new String[]{"能独立行走 45 米以上，可使用拐杖或助行器", "需要人搀扶或陪同才能行走", "能坐轮椅移动或需要人大量协助", "卧床或完全不能行走"},
                new int[]{15, 10, 5, 0}));
        list.add(new AdlQ("rehab", "术后康复情况", "老人近期是否处于术后康复期（如刚出院、手术恢复中）？",
                true, true,
                new String[]{"是，处于术后康复期", "否，不需要术后康复"},
                new String[]{"近期有手术或住院，需要康复护理与训练", "按普通日常照护需求评估"},
                new int[]{0, 0}));
        return list;
    }

    private void resetAssessState() {
        assessIndex = 0;
        assessScores.clear();
        assessRehab = false;
        assessLoading = false;
        assessResultShown = false;
        assessResult = null;
        recDone = false;
        recLoading = false;
        recHomes = new JSONArray();
        recBudget = "";
        recRoomType = "不限";
        chat.clear();
        chat.add(new String[]{"agent", "您好，我是照护需求评估智能体。接下来我会按 ADL 日常生活能力量表（巴氏量表）询问 6 个关于老人日常起居的问题，并补充 1 个术后康复情况。评估完成后会自动算出照护等级，并为您匹配家门口合适的养老机构和服务。"});
    }

    private void answerQuestion(AdlQ q, int optIndex) {
        if (assessLoading) {
            return;
        }
        chat.add(new String[]{"agent", q.question});
        chat.add(new String[]{"user", q.labels[optIndex] + "（" + q.texts[optIndex] + "）"});
        if (q.rehab) {
            assessRehab = optIndex == 0;
        } else {
            assessScores.put(q.key, q.scores[optIndex]);
        }
        assessIndex++;
        if (assessIndex >= questions.size()) {
            finishAssess();
        } else {
            renderAssess();
        }
    }

    private void finishAssess() {
        assessLoading = true;
        renderAssess();
        try {
            JSONObject body = new JSONObject();
            body.put("rehab", assessRehab);
            for (AdlQ q : questions) {
                if (!q.rehab) {
                    Integer s = assessScores.get(q.key);
                    body.put(q.key, s == null ? 0 : s);
                }
            }
            ApiClient.post("/nursing/assess", body, new ApiClient.Cb() {
                @Override
                public void ok(JSONObject res) {
                    assessLoading = false;
                    JSONObject d = res.optJSONObject("data");
                    assessResult = d == null ? new JSONObject() : d;
                    chat.add(new String[]{"agent", assessResult.optString("summary") + " "
                            + assessResult.optString("advice") + " 已按「"
                            + assessResult.optString("condition") + "」条件为您自动匹配机构。"});
                    recBudget = "";
                    recRoomType = "不限";
                    runRecommend();
                }

                @Override
                public void fail(String msg) {
                    assessLoading = false;
                    Ui.toast(NursingActivity.this, msg);
                    if (chat.size() >= 2) {
                        chat.remove(chat.size() - 1);
                        chat.remove(chat.size() - 1);
                    }
                    assessIndex = Math.max(0, questions.size() - 1);
                    renderAssess();
                }
            });
        } catch (Exception e) {
            assessLoading = false;
            renderAssess();
        }
    }

    private void runRecommend() {
        if (assessResult == null) {
            return;
        }
        recLoading = true;
        recDone = false;
        renderAssess();
        try {
            String condition = assessResult.optString("condition", "自理");
            String path = "/nursing/recommend?budget=" + URLEncoder.encode(recBudget, "UTF-8")
                    + "&condition=" + URLEncoder.encode(condition, "UTF-8")
                    + "&roomType=" + URLEncoder.encode(recRoomType, "UTF-8");
            ApiClient.get(path, new ApiClient.Cb() {
                @Override
                public void ok(JSONObject res) {
                    recLoading = false;
                    recDone = true;
                    JSONObject d = res.optJSONObject("data");
                    recHomes = d == null ? new JSONArray() : d.optJSONArray("homes");
                    if (recHomes == null) {
                        recHomes = new JSONArray();
                    }
                    renderAssess();
                }

                @Override
                public void fail(String msg) {
                    recLoading = false;
                    handleError(msg);
                    renderAssess();
                }
            });
        } catch (Exception e) {
            recLoading = false;
            renderAssess();
        }
    }

    private void renderAssess() {
        content.removeAllViews();
        final boolean wasResultShown = assessResultShown;

        if (assessResult == null) {
            assessResultShown = false;
            LinearLayout card = Ui.card(this);
            card.addView(Ui.tv(this, "照护需求评估智能体 · ADL 巴氏量表", 21f, Ui.C_TEXT, true));
            card.addView(Ui.tv(this, "不做主观判断，按进食、洗澡、穿衣、如厕、上下床、行走 6 个日常问题逐题评估，算出照护等级后自动推荐机构。",
                    16f, Ui.C_MUTED, false));
            if (assessIndex > 0 || assessLoading) {
                TextView reset = Ui.smallButton(this, "重新评估", Ui.C_SOFT_GREEN, Ui.C_PRIMARY);
                LinearLayout.LayoutParams rl = new LinearLayout.LayoutParams(
                        ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
                rl.topMargin = Ui.dp(this, 10);
                reset.setLayoutParams(rl);
                reset.setOnClickListener(v -> {
                    resetAssessState();
                    renderAssess();
                });
                card.addView(reset);
            }
            content.addView(card);

            // 对话记录
            for (String[] m : chat) {
                boolean agent = "agent".equals(m[0]);
                TextView bubble = Ui.tv(this, (agent ? "评估助手：" : "我：") + m[1], 17f,
                        agent ? Ui.C_TEXT : 0xFFFFFFFF, false);
                bubble.setBackground(Ui.bg(agent ? Ui.C_SOFT_GREEN : Ui.C_PRIMARY, 14f));
                bubble.setPadding(Ui.dp(this, 14), Ui.dp(this, 10), Ui.dp(this, 14), Ui.dp(this, 10));
                LinearLayout.LayoutParams bl = new LinearLayout.LayoutParams(
                        ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
                bl.bottomMargin = Ui.dp(this, 8);
                bubble.setLayoutParams(bl);
                content.addView(bubble);
            }

            if (assessLoading) {
                LinearLayout lc = Ui.card(this);
                lc.addView(Ui.tv(this, "正在按巴氏量表（ADL）计算照护等级…", 18f, Ui.C_PRIMARY, true));
                content.addView(lc);
                scrollView.post(() -> scrollView.fullScroll(View.FOCUS_DOWN));
                return;
            }

            if (assessIndex < questions.size()) {
                final AdlQ q = questions.get(assessIndex);
                LinearLayout qCard = Ui.card(this);
                qCard.addView(Ui.tv(this, "第 " + (assessIndex + 1) + " / " + questions.size()
                        + " 题 · " + q.title, 16f, Ui.C_PRIMARY, true));
                TextView qt = Ui.tv(this, q.question, 21f, Ui.C_TEXT, true);
                LinearLayout.LayoutParams ql = new LinearLayout.LayoutParams(
                        ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
                ql.topMargin = Ui.dp(this, 6);
                ql.bottomMargin = Ui.dp(this, 8);
                qt.setLayoutParams(ql);
                qCard.addView(qt);

                for (int i = 0; i < q.labels.length; i++) {
                    final int optIndex = i;
                    LinearLayout opt = Ui.vbox(this);
                    opt.setBackground(Ui.bgStroke(this, 0xFFF8FBF9, 14f, Ui.C_LINE));
                    opt.setPadding(Ui.dp(this, 14), Ui.dp(this, 12), Ui.dp(this, 14), Ui.dp(this, 12));
                    LinearLayout.LayoutParams ol = new LinearLayout.LayoutParams(
                            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
                    ol.bottomMargin = Ui.dp(this, 10);
                    opt.setLayoutParams(ol);
                    opt.addView(Ui.tv(this, q.labels[i], 19f, Ui.C_TEXT, true));
                    TextView st = Ui.tv(this, q.texts[i], 15f, Ui.C_MUTED, false);
                    LinearLayout.LayoutParams stl = new LinearLayout.LayoutParams(
                            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
                    stl.topMargin = Ui.dp(this, 2);
                    st.setLayoutParams(stl);
                    opt.addView(st);
                    opt.setClickable(true);
                    opt.setOnClickListener(v -> answerQuestion(q, optIndex));
                    qCard.addView(opt);
                }
                if (q.optional) {
                    TextView skip = Ui.tv(this, "跳过，按普通日常照护需求评估", 16f, Ui.C_PRIMARY, true);
                    skip.setGravity(Gravity.CENTER);
                    skip.setPadding(0, Ui.dp(this, 10), 0, Ui.dp(this, 10));
                    skip.setOnClickListener(v -> {
                        chat.add(new String[]{"agent", q.question});
                        chat.add(new String[]{"user", "否，不需要术后康复（按普通日常照护需求评估）"});
                        assessRehab = false;
                        assessIndex++;
                        finishAssess();
                    });
                    qCard.addView(skip);
                }
                content.addView(qCard);
            }
            // 自动滚到当前题目，老人不用自己找选项
            scrollView.post(() -> scrollView.fullScroll(View.FOCUS_DOWN));
            return;
        }

        assessResultShown = true;
        // 评估结果
        LinearLayout rc = Ui.card(this);
        rc.addView(Ui.tv(this, "评估结果 · 巴氏量表（ADL）", 16f, Ui.C_PRIMARY, true));
        TextView score = Ui.tv(this, assessResult.optInt("score", 0) + " / "
                + assessResult.optInt("maxScore", 100) + " 分", 32f, Ui.C_PRIMARY, true);
        LinearLayout.LayoutParams sl = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        sl.topMargin = Ui.dp(this, 4);
        score.setLayoutParams(sl);
        rc.addView(score);
        String level = "照护等级：" + assessResult.optString("level");
        if ("术后康复".equals(assessResult.optString("condition"))) {
            level += "（术后康复期）";
        }
        TextView lv = Ui.tv(this, level, 23f, Ui.C_TEXT, true);
        LinearLayout.LayoutParams ll = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        ll.topMargin = Ui.dp(this, 6);
        lv.setLayoutParams(ll);
        rc.addView(lv);
        rc.addView(Ui.tv(this, assessResult.optString("summary"), 17f, Ui.C_TEXT, false));
        TextView advice = Ui.tv(this, assessResult.optString("advice"), 16f, Ui.C_MUTED, false);
        LinearLayout.LayoutParams al = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        al.topMargin = Ui.dp(this, 6);
        advice.setLayoutParams(al);
        rc.addView(advice);

        JSONArray breakdown = assessResult.optJSONArray("breakdown");
        if (breakdown != null) {
            for (int i = 0; i < breakdown.length(); i++) {
                JSONObject b = breakdown.optJSONObject(i);
                if (b == null) {
                    continue;
                }
                LinearLayout row = Ui.row(this);
                LinearLayout.LayoutParams rl = new LinearLayout.LayoutParams(
                        ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
                rl.topMargin = Ui.dp(this, 10);
                row.setLayoutParams(rl);
                LinearLayout left = Ui.vbox(this);
                left.setLayoutParams(Ui.weight(1));
                left.addView(Ui.tv(this, b.optString("label"), 17f, Ui.C_TEXT, true));
                left.addView(Ui.tv(this, b.optString("text"), 14f, Ui.C_MUTED, false));
                row.addView(left);
                row.addView(Ui.tv(this, b.optInt("score") + " / " + b.optInt("max"), 17f, Ui.C_PRIMARY, true));
                rc.addView(row);
            }
        }
        content.addView(rc);

        // 匹配偏好
        LinearLayout pref = Ui.card(this);
        pref.addView(Ui.tv(this, "按评估结果匹配家门口的机构", 20f, Ui.C_TEXT, true));
        pref.addView(Ui.tv(this, "评估条件：" + assessResult.optString("condition")
                + "（已自动匹配一次，可调整预算或房型后重新匹配）", 15f, Ui.C_MUTED, false));
        pref.addView(Ui.label(this, "每月预算（元/月，留空表示不限）", 16f, Ui.C_TEXT, true));
        final EditText etBudget = Ui.numberInput(this, "如 3000，留空不限");
        etBudget.setText(recBudget);
        pref.addView(etBudget);
        pref.addView(Ui.label(this, "期望房间类型", 16f, Ui.C_TEXT, true));
        final ChipGroup roomGroup = Ui.chipGroup(this, roomTypes, recRoomType, null);
        pref.addView(roomGroup);
        TextView rematch = Ui.button(this, recLoading ? "正在匹配…" : "重新匹配", Ui.C_PRIMARY, 0xFFFFFFFF);
        LinearLayout.LayoutParams rml = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        rml.topMargin = Ui.dp(this, 12);
        rematch.setLayoutParams(rml);
        rematch.setEnabled(!recLoading);
        rematch.setOnClickListener(v -> {
            recBudget = etBudget.getText().toString().trim();
            String picked = Ui.selectedChip(roomGroup);
            recRoomType = picked == null ? "不限" : picked;
            runRecommend();
        });
        pref.addView(rematch);
        content.addView(pref);

        if (recLoading) {
            LinearLayout lc = Ui.card(this);
            lc.addView(Ui.tv(this, "正在为您匹配养老机构…", 18f, Ui.C_PRIMARY, true));
            content.addView(lc);
        } else if (recDone) {
            TextView sum = Ui.tv(this, "为您筛选出 " + recHomes.length() + " 家匹配机构（预算："
                    + (recBudget.isEmpty() ? "不限" : "¥" + recBudget + " 以内") + " · 房型："
                    + recRoomType + "）", 17f, Ui.C_TEXT, true);
            LinearLayout.LayoutParams sml = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            sml.topMargin = Ui.dp(this, 4);
            sml.bottomMargin = Ui.dp(this, 10);
            sum.setLayoutParams(sml);
            content.addView(sum);
            if (recHomes.length() == 0) {
                LinearLayout empty = Ui.card(this);
                empty.addView(Ui.tv(this, "暂无符合条件的机构，可以放宽预算或把房型改为“不限”后重新匹配。",
                        17f, Ui.C_MUTED, false));
                content.addView(empty);
            } else {
                for (int i = 0; i < recHomes.length(); i++) {
                    final JSONObject h = recHomes.optJSONObject(i);
                    if (h == null) {
                        continue;
                    }
                    LinearLayout card = Ui.card(this);
                    LinearLayout head = Ui.row(this);
                    TextView match = Ui.tv(this, "匹配度 " + h.optDouble("matchScore", 0), 16f,
                            0xFFFFFFFF, true);
                    match.setBackground(Ui.bg(Ui.C_PRIMARY, 8f));
                    match.setPadding(Ui.dp(this, 10), Ui.dp(this, 4), Ui.dp(this, 10), Ui.dp(this, 4));
                    head.addView(match);
                    if (i == 0) {
                        TextView first = Ui.tag(this, "首选推荐", Ui.C_SOFT_ORANGE, 0xFF9A641E);
                        LinearLayout.LayoutParams fl = new LinearLayout.LayoutParams(
                                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
                        fl.leftMargin = Ui.dp(this, 8);
                        first.setLayoutParams(fl);
                        head.addView(first);
                    }
                    card.addView(head);

                    LinearLayout nameRow = Ui.row(this);
                    LinearLayout.LayoutParams nrl = new LinearLayout.LayoutParams(
                            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
                    nrl.topMargin = Ui.dp(this, 8);
                    nameRow.setLayoutParams(nrl);
                    TextView name = Ui.tv(this, h.optString("name"), 20f, Ui.C_TEXT, true);
                    name.setLayoutParams(Ui.weight(1));
                    nameRow.addView(name);
                    nameRow.addView(Ui.tv(this, "¥" + money(h.optDouble("ref_fee", 0)) + "/月起",
                            18f, Ui.C_ORANGE, true));
                    card.addView(nameRow);
                    card.addView(Ui.tv(this, h.optString("tagline"), 16f, Ui.C_MUTED, false));

                    JSONArray reasons = h.optJSONArray("matchReasons");
                    if (reasons != null) {
                        for (int k = 0; k < reasons.length(); k++) {
                            String r = reasons.optString(k, "");
                            if (!r.isEmpty()) {
                                TextView rv = Ui.tv(this, "· " + r, 15f, Ui.C_PRIMARY, false);
                                LinearLayout.LayoutParams rlp = new LinearLayout.LayoutParams(
                                        ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
                                rlp.topMargin = Ui.dp(this, 4);
                                rv.setLayoutParams(rlp);
                                card.addView(rv);
                            }
                        }
                    }
                    List<String> ms = parseList(h.optJSONArray("matchedServices"));
                    if (!ms.isEmpty()) {
                        card.addView(Ui.tv(this, "匹配服务：" + join(ms, "、"), 15f, Ui.C_TEXT, false));
                    }
                    card.addView(Ui.tv(this, "空余床位 " + h.optInt("beds_free", 0) + "/"
                            + h.optInt("beds_total", 0) + " · " + h.optString("address"),
                            14f, Ui.C_MUTED, false));

                    LinearLayout btns = Ui.row(this);
                    LinearLayout.LayoutParams bl = new LinearLayout.LayoutParams(
                            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
                    bl.topMargin = Ui.dp(this, 10);
                    btns.setLayoutParams(bl);
                    TextView detail = Ui.outlineButton(this, "查看详情", Ui.C_PRIMARY, Ui.C_PRIMARY);
                    detail.setLayoutParams(Ui.weight(1));
                    detail.setOnClickListener(v -> openHomeDetail(h));
                    btns.addView(detail);
                    TextView book = Ui.button(this, "预约参观", Ui.C_PRIMARY, 0xFFFFFFFF);
                    LinearLayout.LayoutParams blp = Ui.weight(1);
                    blp.leftMargin = Ui.dp(this, 10);
                    book.setLayoutParams(blp);
                    book.setOnClickListener(v -> openBooking(h.optLong("id", 0)));
                    btns.addView(book);
                    card.addView(btns);
                    content.addView(card);
                }
            }
        }

        TextView reset = Ui.outlineButton(this, "重新评估", Ui.C_PRIMARY, Ui.C_PRIMARY);
        reset.setOnClickListener(v -> {
            resetAssessState();
            renderAssess();
        });
        content.addView(reset);
        if (!wasResultShown) {
            scrollView.post(() -> scrollView.scrollTo(0, 0));
        }
    }

    // ===================== 政策速查 =====================

    private void renderPolicy() {
        content.removeAllViews();

        LinearLayout form = Ui.card(this);
        form.addView(Ui.tv(this, "政策速查", 21f, Ui.C_TEXT, true));
        form.addView(Ui.tv(this, "按老人年龄和身体状态，查能享受哪些养老政策（纯查询，不申请、不交钱）",
                15f, Ui.C_MUTED, false));
        form.addView(Ui.label(this, "老人年龄（周岁）", 17f, Ui.C_TEXT, true));
        final EditText etAge = Ui.numberInput(this, "如 81");
        etAge.setText(policyAge);
        form.addView(etAge);
        form.addView(Ui.label(this, "老人身体状态", 17f, Ui.C_TEXT, true));
        final ChipGroup condGroup = Ui.chipGroup(this, conditions, policyCondition, null);
        form.addView(condGroup);
        TextView query = Ui.button(this, policyLoading ? "正在查询…" : "查一下", Ui.C_PRIMARY, 0xFFFFFFFF);
        LinearLayout.LayoutParams qlp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        qlp.topMargin = Ui.dp(this, 12);
        query.setLayoutParams(qlp);
        query.setEnabled(!policyLoading);
        query.setOnClickListener(v -> {
            String age = etAge.getText().toString().trim();
            if (!age.matches("\\d+")) {
                Ui.toast(this, "请填写老人年龄（周岁）");
                return;
            }
            int ageNum = Integer.parseInt(age);
            if (ageNum < 0 || ageNum > 120) {
                Ui.toast(this, "老人年龄需在 0-120 周岁之间");
                return;
            }
            String cond = Ui.selectedChip(condGroup);
            if (cond == null) {
                cond = "自理";
            }
            policyAge = age;
            policyCondition = cond;
            queryPolicy(ageNum, cond);
        });
        form.addView(query);
        content.addView(form);

        if (!policyDone) {
            return;
        }
        TextView sum = Ui.tv(this, "按「" + policyAge + " 岁 · " + policyCondition + "」为您匹配到 "
                + policies.length() + " 项可能可享受的政策", 17f, Ui.C_TEXT, true);
        LinearLayout.LayoutParams sl = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        sl.topMargin = Ui.dp(this, 4);
        sl.bottomMargin = Ui.dp(this, 10);
        sum.setLayoutParams(sl);
        content.addView(sum);

        if (policies.length() == 0) {
            LinearLayout empty = Ui.card(this);
            empty.addView(Ui.tv(this, "暂无匹配政策，可以调整年龄或身体状态后重新查询。", 17f, Ui.C_MUTED, false));
            content.addView(empty);
            return;
        }
        for (int i = 0; i < policies.length(); i++) {
            JSONObject p = policies.optJSONObject(i);
            if (p == null) {
                continue;
            }
            LinearLayout card = Ui.card(this);
            LinearLayout head = Ui.row(this);
            TextView icon = Ui.tv(this, p.optString("icon", "政"), 21f, Ui.C_PRIMARY, true);
            icon.setGravity(Gravity.CENTER);
            icon.setBackground(Ui.bg(Ui.C_SOFT_GREEN, 12f));
            icon.setLayoutParams(new LinearLayout.LayoutParams(Ui.dp(this, 44), Ui.dp(this, 44)));
            head.addView(icon);
            LinearLayout titleBox = Ui.vbox(this);
            LinearLayout.LayoutParams tbl = Ui.weight(1);
            tbl.leftMargin = Ui.dp(this, 12);
            titleBox.setLayoutParams(tbl);
            titleBox.addView(Ui.tv(this, p.optString("title"), 20f, Ui.C_TEXT, true));
            titleBox.addView(Ui.tv(this, p.optString("category"), 14f, Ui.C_MUTED, false));
            head.addView(titleBox);
            card.addView(head);

            TextView summary = Ui.tv(this, p.optString("summary"), 16f, Ui.C_TEXT, false);
            LinearLayout.LayoutParams sml = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            sml.topMargin = Ui.dp(this, 10);
            summary.setLayoutParams(sml);
            card.addView(summary);

            TextView benefit = Ui.tv(this, "待遇标准：" + p.optString("benefit"), 17f, Ui.C_ORANGE, true);
            LinearLayout.LayoutParams bl = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            bl.topMargin = Ui.dp(this, 8);
            benefit.setLayoutParams(bl);
            card.addView(benefit);

            String condText = "年满 " + p.optInt("age_min", 0) + " 周岁";
            if (p.optInt("age_max", 120) > 0 && p.optInt("age_max", 120) < 120) {
                condText += "，且不超过 " + p.optInt("age_max", 120) + " 周岁";
            }
            String st = p.optString("suitable_statuses", "不限");
            condText += "；" + ("不限".equals(st) ? "身体状态不限"
                    : "适合" + st.replace(",", "、") + "老人") + "。";
            String detail = "申请条件：" + condText
                    + "\n所需材料：" + p.optString("materials")
                    + "\n办理渠道：" + p.optString("channel");
            if (!p.optString("notice", "").isEmpty()) {
                detail += "\n温馨提示：" + p.optString("notice");
            }
            TextView dv = Ui.tv(this, detail, 15f, Ui.C_MUTED, false);
            LinearLayout.LayoutParams dl = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            dl.topMargin = Ui.dp(this, 8);
            dv.setLayoutParams(dl);
            card.addView(dv);
            content.addView(card);
        }
    }

    private void queryPolicy(int age, String condition) {
        policyLoading = true;
        renderPolicy();
        try {
            String path = "/policy/query?age=" + age + "&condition=" + URLEncoder.encode(condition, "UTF-8");
            ApiClient.get(path, new ApiClient.Cb() {
                @Override
                public void ok(JSONObject res) {
                    policyLoading = false;
                    JSONObject d = res.optJSONObject("data");
                    policies = d == null ? new JSONArray() : d.optJSONArray("policies");
                    if (policies == null) {
                        policies = new JSONArray();
                    }
                    policyDone = true;
                    renderPolicy();
                }

                @Override
                public void fail(String msg) {
                    policyLoading = false;
                    handleError(msg);
                    renderPolicy();
                }
            });
        } catch (Exception e) {
            policyLoading = false;
            renderPolicy();
        }
    }

    // ===================== 我的预约 =====================

    private void renderVisits() {
        content.removeAllViews();
        LinearLayout top = Ui.row(this);
        TextView title = Ui.tv(this, "我的预约参观", 21f, Ui.C_TEXT, true);
        title.setLayoutParams(Ui.weight(1));
        top.addView(title);
        TextView refresh = Ui.smallButton(this, "刷新", Ui.C_SOFT_GREEN, Ui.C_PRIMARY);
        refresh.setOnClickListener(v -> loadHome());
        top.addView(refresh);
        content.addView(top);

        if (visits.length() == 0) {
            LinearLayout empty = Ui.card(this);
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            lp.topMargin = Ui.dp(this, 12);
            empty.setLayoutParams(lp);
            empty.addView(Ui.tv(this, "还没有预约参观记录，可以在“机构展示”中选择机构预约参观。",
                    17f, Ui.C_MUTED, false));
            content.addView(empty);
            return;
        }

        for (int i = 0; i < visits.length(); i++) {
            final JSONObject v = visits.optJSONObject(i);
            if (v == null) {
                continue;
            }
            LinearLayout card = Ui.card(this);
            LinearLayout.LayoutParams cl = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            cl.topMargin = Ui.dp(this, 12);
            card.setLayoutParams(cl);

            LinearLayout head = Ui.row(this);
            TextView name = Ui.tv(this, v.optString("home_name"), 20f, Ui.C_TEXT, true);
            name.setLayoutParams(Ui.weight(1));
            head.addView(name);
            String status = v.optString("status", "");
            head.addView(Ui.tag(this, status, statusBg(status), statusColor(status)));
            card.addView(head);

            String info = "参观时间：" + v.optString("visit_date") + " " + v.optString("time_slot")
                    + "\n联系人：" + v.optString("contact_name") + " " + v.optString("contact_phone")
                    + " · 人数 " + v.optInt("visitors", 1);
            if (!v.optString("note", "").isEmpty()) {
                info += "\n想了解：" + v.optString("note");
            }
            if (!v.optString("review_note", "").isEmpty()) {
                info += "\n社区回复：" + v.optString("review_note");
            }
            TextView infoTv = Ui.tv(this, info, 16f, Ui.C_MUTED, false);
            LinearLayout.LayoutParams il = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            il.topMargin = Ui.dp(this, 8);
            infoTv.setLayoutParams(il);
            card.addView(infoTv);

            if ("已参观".equals(status)) {
                final long visitId = v.optLong("id", 0);
                TextView evalTip = Ui.tv(this, "已参观完成，请为这次参观评价：", 17f, Ui.C_TEXT, true);
                LinearLayout.LayoutParams etl = new LinearLayout.LayoutParams(
                        ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
                etl.topMargin = Ui.dp(this, 10);
                evalTip.setLayoutParams(etl);
                card.addView(evalTip);
                final RatingBar bar = new RatingBar(this);
                bar.setNumStars(5);
                bar.setStepSize(1f);
                bar.setRating(5f);
                card.addView(bar);
                final EditText etEval = Ui.input(this, "填写参观评价（必填）");
                LinearLayout.LayoutParams eel = new LinearLayout.LayoutParams(
                        ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
                eel.topMargin = Ui.dp(this, 6);
                etEval.setLayoutParams(eel);
                card.addView(etEval);
                TextView submit = Ui.smallButton(this, "提交参观评价", Ui.C_PRIMARY, 0xFFFFFFFF);
                LinearLayout.LayoutParams sl = new LinearLayout.LayoutParams(
                        ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
                sl.topMargin = Ui.dp(this, 10);
                submit.setLayoutParams(sl);
                submit.setOnClickListener(v1 -> {
                    String evaluate = etEval.getText().toString().trim();
                    if (evaluate.isEmpty()) {
                        Ui.toast(this, "请填写参观评价");
                        return;
                    }
                    submitVisitEvaluate(visitId, Math.max(1, (int) bar.getRating()), evaluate);
                });
                card.addView(submit);
            } else if ("已回访".equals(status) && v.optInt("rating", 0) > 0) {
                card.addView(Ui.tv(this, "我的评价：★ " + v.optInt("rating") + " 分 · "
                        + v.optString("evaluate"), 16f, 0xFFB7791F, true));
            }
            content.addView(card);
        }
    }

    private int statusBg(String s) {
        if ("已回访".equals(s)) {
            return Ui.C_SOFT_GREEN;
        }
        if ("已参观".equals(s) || "已完成".equals(s)) {
            return Ui.C_SOFT_BLUE;
        }
        if ("已确认".equals(s) || "已安排".equals(s)) {
            return Ui.C_SOFT_ORANGE;
        }
        if ("已取消".equals(s)) {
            return Ui.C_SOFT_RED;
        }
        return 0xFFEDF2EF;
    }

    private int statusColor(String s) {
        if ("已回访".equals(s)) {
            return Ui.C_PRIMARY;
        }
        if ("已参观".equals(s) || "已完成".equals(s)) {
            return Ui.C_BLUE;
        }
        if ("已确认".equals(s) || "已安排".equals(s)) {
            return 0xFF9A641E;
        }
        if ("已取消".equals(s)) {
            return Ui.C_RED;
        }
        return Ui.C_MUTED;
    }

    private void submitVisitEvaluate(long visitId, int rating, String evaluate) {
        try {
            JSONObject body = new JSONObject();
            body.put("action", "visit/evaluate");
            body.put("id", visitId);
            body.put("rating", rating);
            body.put("evaluate", evaluate);
            ApiClient.post("/nursing/action", body, new ApiClient.Cb() {
                @Override
                public void ok(JSONObject res) {
                    Ui.alert(NursingActivity.this, "评价已提交", "感谢您的评价，预约参观已回访。");
                    loadHome();
                }

                @Override
                public void fail(String msg) {
                    handleError(msg);
                }
            });
        } catch (Exception ignored) {
        }
    }
}
