package com.xxxy.yy.warmvillageapplication;

import android.app.AlertDialog;
import android.net.Uri;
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

import androidx.activity.result.ActivityResultLauncher;
import androidx.activity.result.contract.ActivityResultContracts;

import com.google.android.material.chip.ChipGroup;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.ByteArrayOutputStream;
import java.io.InputStream;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

/** 邻里互助：我的求助、发起求助（含公共报修随手拍上传）、确认评价。 */
public class NeighborActivity extends BaseActivity {

    private static final String[] TABS = {"我的求助", "发起求助"};
    private static final List<String> CATEGORIES = Arrays.asList(
            "维修", "陪诊", "理发", "代买", "陪伴", "物品借用", "其他", "公共报修");
    private static final List<String> QUICK_TIMES = Arrays.asList(
            "尽快上门", "今天上午", "今天下午", "明天上午", "明天下午");

    private LinearLayout content;
    private ScrollView scrollView;
    private final TextView[] tabViews = new TextView[2];
    private int tab = 0;

    private JSONArray list = new JSONArray();
    private JSONObject stats = new JSONObject();
    private JSONObject me = new JSONObject();
    private JSONArray linkedElderly = new JSONArray();
    private boolean formInitialized = false;

    // 发起求助表单
    private LinearLayout createView;
    private String category = "维修";
    private String beforePhoto = "";
    private String preferredTime = "尽快上门";
    private boolean uploading = false;
    private boolean saving = false;
    private EditText etTitle;
    private EditText etContent;
    private EditText etAddress;
    private EditText etPhone;
    private LinearLayout photoSection;
    private ImageView ivPhoto;
    private TextView tvPhotoCaption;
    private TextView tvFormHint;
    private TextView btnSubmit;
    private ActivityResultLauncher<String> photoLauncher;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        photoLauncher = registerForActivityResult(new ActivityResultContracts.GetContent(), uri -> {
            if (uri != null) {
                uploadPhoto(uri);
            }
        });

        LinearLayout root = Ui.root(this);
        root.addView(Ui.header(this, "社区服务站"));
        root.addView(buildTabBar());
        scrollView = Ui.scroll(this, null);
        content = Ui.vbox(this);
        content.setPadding(Ui.dp(this, 16), Ui.dp(this, 14), Ui.dp(this, 16), Ui.dp(this, 24));
        scrollView.addView(content);
        root.addView(scrollView, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f));
        setContentView(root);
        showLoading("正在加载社区服务站信息…");
        load();
    }

    private LinearLayout buildTabBar() {
        LinearLayout bar = Ui.row(this);
        bar.setBackgroundColor(Ui.C_CARD);
        bar.setPadding(Ui.dp(this, 12), Ui.dp(this, 8), Ui.dp(this, 12), Ui.dp(this, 10));
        for (int i = 0; i < TABS.length; i++) {
            final int idx = i;
            TextView t = Ui.tv(this, TABS[i], 20f, Ui.C_MUTED, true);
            t.setGravity(Gravity.CENTER);
            t.setPadding(0, Ui.dp(this, 12), 0, Ui.dp(this, 12));
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                    0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
            lp.setMargins(Ui.dp(this, 4), 0, Ui.dp(this, 4), 0);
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

    private void load() {
        ApiClient.get("/neighbor/requests", new ApiClient.Cb() {
            @Override
            public void ok(JSONObject res) {
                JSONObject d = res.optJSONObject("data");
                if (d == null) {
                    d = new JSONObject();
                }
                list = d.optJSONArray("list");
                if (list == null) {
                    list = new JSONArray();
                }
                stats = d.optJSONObject("stats");
                if (stats == null) {
                    stats = new JSONObject();
                }
                linkedElderly = d.optJSONArray("linkedElderly");
                if (linkedElderly == null) {
                    linkedElderly = new JSONArray();
                }
                me = d.optJSONObject("me");
                if (me == null) {
                    me = new JSONObject();
                }
                initFormDefaults();
                render();
            }

            @Override
            public void fail(String msg) {
                handleError(msg);
                render();
            }
        });
    }

    private void initFormDefaults() {
        if (formInitialized) {
            return;
        }
        formInitialized = true;
        if (etPhone != null && etPhone.getText().toString().trim().isEmpty()) {
            String phone = me.optString("phone", "");
            if (phone.isEmpty() && linkedElderly.length() > 0) {
                JSONObject el = linkedElderly.optJSONObject(0);
                if (el != null) {
                    phone = el.optString("phone", "");
                }
            }
            etPhone.setText(phone.isEmpty() ? Session.phone() : phone);
        }
        if (etAddress != null && etAddress.getText().toString().trim().isEmpty() && linkedElderly.length() > 0) {
            JSONObject el = linkedElderly.optJSONObject(0);
            if (el != null) {
                etAddress.setText(el.optString("address", ""));
            }
        }
    }

    private void render() {
        if (tab == 0) {
            renderList();
        } else {
            content.removeAllViews();
            if (createView == null) {
                createView = buildCreateForm();
            }
            content.addView(createView);
        }
    }

    // ===================== 我的求助 =====================

    private void renderList() {
        content.removeAllViews();

        LinearLayout hero = Ui.vbox(this);
        hero.setBackground(Ui.gradient(new int[]{0xFF1D5F75, 0xFF2F8A8C}, 20f,
                android.graphics.drawable.GradientDrawable.Orientation.TL_BR));
        hero.setPadding(Ui.dp(this, 18), Ui.dp(this, 18), Ui.dp(this, 18), Ui.dp(this, 18));
        hero.addView(Ui.tv(this, "居民点单 · 社区派单 · 能人接单", 22f, 0xFFFFFFFF, true));
        hero.addView(Ui.tv(this, "家里有维修、陪诊、理发等难事，点“发起求助”；\n楼道灯不亮、路面破损等公共问题，请选“公共报修”并拍照上传。",
                15f, 0xE6FFFFFF, false));
        content.addView(hero);

        // 统计卡
        LinearLayout statsCard = Ui.row(this);
        statsCard.setBackground(Ui.bg(Ui.C_CARD, 18f));
        statsCard.setPadding(Ui.dp(this, 12), Ui.dp(this, 14), Ui.dp(this, 12), Ui.dp(this, 14));
        LinearLayout.LayoutParams scl = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        scl.topMargin = Ui.dp(this, 12);
        scl.bottomMargin = Ui.dp(this, 4);
        statsCard.setLayoutParams(scl);
        statsCard.addView(statCell("我的求助", stats.optInt("total", 0)));
        statsCard.addView(statCell("进行中", stats.optInt("doing", 0)));
        statsCard.addView(statCell("已完成", stats.optInt("done", 0)));
        statsCard.addView(statCell("已驳回", stats.optInt("rejected", 0)));
        content.addView(statsCard);

        LinearLayout top = Ui.row(this);
        TextView title = Ui.tv(this, "我的求助记录", 21f, Ui.C_TEXT, true);
        title.setLayoutParams(Ui.weight(1));
        top.addView(title);
        TextView refresh = Ui.smallButton(this, "刷新", Ui.C_SOFT_GREEN, Ui.C_PRIMARY);
        refresh.setOnClickListener(v -> load());
        top.addView(refresh);
        content.addView(top);

        if (list.length() == 0) {
            LinearLayout empty = Ui.card(this);
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            lp.topMargin = Ui.dp(this, 12);
            empty.setLayoutParams(lp);
            empty.addView(Ui.tv(this, "还没有求助记录。家里遇到难事，可以在“发起求助”中提交。",
                    17f, Ui.C_MUTED, false));
            content.addView(empty);
            return;
        }

        for (int i = 0; i < list.length(); i++) {
            final JSONObject r = list.optJSONObject(i);
            if (r == null) {
                continue;
            }
            content.addView(buildRequestCard(r));
        }
    }

    private View statCell(String label, int value) {
        LinearLayout v = Ui.vbox(this);
        v.setLayoutParams(Ui.weight(1));
        TextView num = Ui.tv(this, String.valueOf(value), 24f, Ui.C_PRIMARY, true);
        num.setGravity(Gravity.CENTER);
        v.addView(num);
        TextView lab = Ui.tv(this, label, 14f, Ui.C_MUTED, false);
        lab.setGravity(Gravity.CENTER);
        v.addView(lab);
        return v;
    }

    private View buildRequestCard(final JSONObject r) {
        boolean isPublicRepair = r.optInt("is_public_repair", 0) == 1
                || "公共报修".equals(r.optString("category"));
        String status = r.optString("status", "");
        boolean rejected = "已驳回".equals(status);
        boolean done = "已完成".equals(status);
        boolean waitConfirm = "待确认".equals(status);

        LinearLayout card = Ui.card(this);
        LinearLayout.LayoutParams cl = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        cl.topMargin = Ui.dp(this, 12);
        card.setLayoutParams(cl);

        LinearLayout head = Ui.row(this);
        TextView cat = Ui.tag(this, r.optString("category", "求助"), Ui.C_SOFT_GREEN, Ui.C_PRIMARY);
        head.addView(cat);
        TextView title = Ui.tv(this, r.optString("title", ""), 19f, Ui.C_TEXT, true);
        LinearLayout.LayoutParams tlp = Ui.weight(1);
        tlp.leftMargin = Ui.dp(this, 8);
        title.setLayoutParams(tlp);
        head.addView(title);
        String statusLabel = status;
        if (isPublicRepair && "服务中".equals(status)) {
            statusLabel = "处理中 · 网格员";
        }
        int sbg = Ui.C_SOFT_ORANGE;
        int scolor = 0xFF9A641E;
        if (done) {
            sbg = Ui.C_SOFT_GREEN;
            scolor = Ui.C_PRIMARY;
        } else if (rejected) {
            sbg = Ui.C_SOFT_RED;
            scolor = Ui.C_RED;
        } else if ("服务中".equals(status) || "待确认".equals(status)) {
            sbg = Ui.C_SOFT_BLUE;
            scolor = Ui.C_BLUE;
        }
        head.addView(Ui.tag(this, statusLabel, sbg, scolor));
        card.addView(head);

        if (!r.optString("content", "").isEmpty()) {
            TextView c = Ui.tv(this, r.optString("content"), 16f, Ui.C_TEXT, false);
            LinearLayout.LayoutParams clp = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            clp.topMargin = Ui.dp(this, 8);
            c.setLayoutParams(clp);
            card.addView(c);
        }

        StringBuilder meta = new StringBuilder();
        meta.append("单号 ").append(r.optString("request_no")).append(" · 提交于 ").append(r.optString("created_at"));
        if (!r.optString("requester_name", "").isEmpty()) {
            meta.append("\n上报人：").append(r.optString("requester_name"));
        }
        if (!r.optString("address", "").isEmpty()) {
            meta.append("\n地点：").append(r.optString("address"));
        }
        if (!r.optString("preferred_time", "").isEmpty()) {
            meta.append("\n期望时间：").append(r.optString("preferred_time"));
        }
        TextView metaTv = Ui.tv(this, meta.toString(), 15f, Ui.C_MUTED, false);
        LinearLayout.LayoutParams mlp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        mlp.topMargin = Ui.dp(this, 6);
        metaTv.setLayoutParams(mlp);
        card.addView(metaTv);

        // 现场/回传照片
        String beforePhoto = r.optString("before_photo", "");
        if (!beforePhoto.isEmpty()) {
            card.addView(Ui.tv(this, "现场照片（随手拍）", 14f, Ui.C_MUTED, true));
            ImageView iv = Ui.imageView(this, 150);
            iv.setLayoutParams(new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, Ui.dp(this, 150)));
            ImageLoader.load(iv, Session.imageUrl(beforePhoto), Ui.C_SOFT_GREEN);
            card.addView(iv);
        }
        String afterPhoto = r.optString("after_photo", "");
        if (!afterPhoto.isEmpty()) {
            TextView cap = Ui.tv(this, "处理完成回传照片", 14f, Ui.C_MUTED, true);
            LinearLayout.LayoutParams capLp = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            capLp.topMargin = Ui.dp(this, 8);
            cap.setLayoutParams(capLp);
            card.addView(cap);
            ImageView iv = Ui.imageView(this, 150);
            iv.setLayoutParams(new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, Ui.dp(this, 150)));
            ImageLoader.load(iv, Session.imageUrl(afterPhoto), Ui.C_SOFT_GREEN);
            card.addView(iv);
        }

        // 接单信息
        if (!r.optString("expert_name", "").isEmpty()) {
            String info = "社区能人：" + r.optString("expert_name")
                    + (r.optString("expert_phone", "").isEmpty() ? "" : " " + r.optString("expert_phone"))
                    + "\n" + r.optString("dispatch_type", "");
            if (!r.optString("accepted_at", "").isEmpty()) {
                info += "\n接单时间：" + r.optString("accepted_at");
            }
            card.addView(Ui.tv(this, info, 16f, Ui.C_PRIMARY, true));
        }
        if (!r.optString("grid_name", "").isEmpty()) {
            String info = "受理网格员：" + r.optString("grid_name")
                    + (r.optString("grid_phone", "").isEmpty() ? "" : " " + r.optString("grid_phone"));
            if (!r.optString("accepted_at", "").isEmpty()) {
                info += "\n派单时间：" + r.optString("accepted_at");
            }
            card.addView(Ui.tv(this, info, 16f, Ui.C_BLUE, true));
        }

        // 处理回传/服务记录
        String resultText = "";
        if (isPublicRepair && !r.optString("handle_note", "").isEmpty()) {
            resultText = "网格员处理回传：" + r.optString("handle_note");
        } else if (!r.optString("service_record", "").isEmpty()) {
            resultText = "上门服务记录：" + r.optString("service_record");
        }
        if (!resultText.isEmpty()) {
            LinearLayout box = Ui.vbox(this);
            box.setBackground(Ui.bg(Ui.C_SOFT_GREEN, 12f));
            box.setPadding(Ui.dp(this, 12), Ui.dp(this, 10), Ui.dp(this, 12), Ui.dp(this, 10));
            LinearLayout.LayoutParams blp = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            blp.topMargin = Ui.dp(this, 8);
            box.setLayoutParams(blp);
            box.addView(Ui.tv(this, resultText, 16f, Ui.C_PRIMARY, false));
            if (!r.optString("service_summary", "").isEmpty()) {
                box.addView(Ui.tv(this, "处理结果：" + r.optString("service_summary"), 15f, Ui.C_MUTED, false));
            }
            if (!r.optString("handled_at", "").isEmpty()) {
                box.addView(Ui.tv(this, "处理完成时间：" + r.optString("handled_at"), 14f, Ui.C_MUTED, false));
            }
            card.addView(box);
        }

        if (rejected) {
            card.addView(Ui.tv(this, "驳回原因：" + (r.optString("reject_reason", "").isEmpty()
                    ? "不符合社区互助服务范围" : r.optString("reject_reason")), 16f, Ui.C_RED, true));
        }

        if (waitConfirm) {
            TextView tip = Ui.tv(this, isPublicRepair
                    ? "网格员已回传处理照片，请确认问题是否解决并评价。"
                    : "社区能人已提交服务记录，请确认服务是否完成并评价。", 16f, Ui.C_PRIMARY, true);
            LinearLayout.LayoutParams tl = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            tl.topMargin = Ui.dp(this, 10);
            tip.setLayoutParams(tl);
            card.addView(tip);
            TextView confirm = Ui.button(this, "确认完成并评价", Ui.C_PRIMARY, 0xFFFFFFFF);
            LinearLayout.LayoutParams cfl = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            cfl.topMargin = Ui.dp(this, 8);
            confirm.setLayoutParams(cfl);
            confirm.setOnClickListener(v -> openConfirmDialog(r.optLong("id", 0)));
            card.addView(confirm);
        }

        if (done && r.optInt("rating", 0) > 0) {
            String eval = "★ " + r.optInt("rating") + " 分 · " + r.optString("evaluate", "");
            TextView ev = Ui.tv(this, eval, 16f, 0xFFB7791F, true);
            LinearLayout.LayoutParams el = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            el.topMargin = Ui.dp(this, 8);
            ev.setLayoutParams(el);
            card.addView(ev);
        }
        return card;
    }

    private void openConfirmDialog(final long requestId) {
        LinearLayout box = Ui.vbox(this);
        box.setPadding(Ui.dp(this, 20), Ui.dp(this, 14), Ui.dp(this, 20), Ui.dp(this, 6));
        box.addView(Ui.label(this, "服务满意度", 18f, Ui.C_TEXT, true));
        final RatingBar bar = new RatingBar(this);
        bar.setNumStars(5);
        bar.setStepSize(1f);
        bar.setRating(5f);
        box.addView(bar);
        final EditText et = Ui.input(this, "说说这次互助服务怎么样");
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.topMargin = Ui.dp(this, 12);
        et.setLayoutParams(lp);
        box.addView(et);

        new AlertDialog.Builder(this)
                .setTitle("确认完成并评价")
                .setView(box)
                .setPositiveButton("提交确认与评价", (d, w) -> {
                    int rating = Math.max(1, (int) bar.getRating());
                    String evaluate = et.getText().toString().trim();
                    try {
                        JSONObject body = new JSONObject();
                        body.put("action", "confirm");
                        body.put("id", requestId);
                        body.put("rating", rating);
                        body.put("evaluate", evaluate.isEmpty() ? "满意" : evaluate);
                        ApiClient.post("/neighbor/action", body, new ApiClient.Cb() {
                            @Override
                            public void ok(JSONObject res) {
                                Ui.toast(NeighborActivity.this, res.optString("msg", "已确认完成并评价"));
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

    // ===================== 发起求助 =====================

    private LinearLayout buildCreateForm() {
        LinearLayout box = Ui.vbox(this);

        LinearLayout tip = Ui.card(this);
        tip.addView(Ui.tv(this, "发起求助", 21f, Ui.C_TEXT, true));
        tip.addView(Ui.tv(this, "便民求助由社区能人接单上门；楼道灯坏了、路面破损等公共问题请选「公共报修」，拍照上传后由管理员派给网格员处理。",
                15f, Ui.C_MUTED, false));
        box.addView(tip);

        // 类型
        box.addView(Ui.label(this, "求助类型", 18f, Ui.C_TEXT, true));
        final ChipGroup catGroup = Ui.chipGroup(this, new ArrayList<>(CATEGORIES), category, value -> {
            category = value;
            boolean pub = "公共报修".equals(value);
            photoSection.setVisibility(pub ? View.VISIBLE : View.GONE);
            etTitle.setHint(pub ? "例如：3 号楼 2 单元楼道灯不亮" : "例如：厨房水龙头滴水需要维修");
            etContent.setHint(pub ? "说明具体位置、损坏情况和安全隐患" : "说明具体情况和需要注意的事项");
            etAddress.setHint(pub ? "公共区域位置，如：3 号楼 2 单元楼道" : "楼栋、单元、门牌号");
            btnSubmit.setText(pub ? "提交报修（随手拍）" : "提交求助（点单）");
            tvFormHint.setText(pub ? "公共报修：待审核 → 网格员处理中 → 待确认 → 已完成"
                    : "便民求助：待审核 → 待接单 → 服务中 → 待确认 → 已完成");
        });
        box.addView(catGroup);

        // 现场照片（公共报修）
        photoSection = Ui.vbox(this);
        photoSection.setVisibility(View.GONE);
        LinearLayout.LayoutParams psl = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        psl.topMargin = Ui.dp(this, 14);
        photoSection.setLayoutParams(psl);
        photoSection.addView(Ui.label(this, "现场照片（随手拍，必传）", 18f, Ui.C_TEXT, true));
        ivPhoto = new ImageView(this);
        ivPhoto.setLayoutParams(new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, Ui.dp(this, 150)));
        ivPhoto.setScaleType(ImageView.ScaleType.CENTER_CROP);
        ivPhoto.setBackgroundColor(Ui.C_SOFT_GREEN);
        ivPhoto.setVisibility(View.GONE);
        ivPhoto.setOnClickListener(v -> photoLauncher.launch("image/*"));
        photoSection.addView(ivPhoto);
        TextView pick = Ui.outlineButton(this, "拍照 / 选择现场照片", Ui.C_PRIMARY, Ui.C_PRIMARY);
        LinearLayout.LayoutParams plp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        plp.topMargin = Ui.dp(this, 8);
        pick.setLayoutParams(plp);
        pick.setOnClickListener(v -> photoLauncher.launch("image/*"));
        photoSection.addView(pick);
        tvPhotoCaption = Ui.tv(this, "请上传清晰的现场照片，方便管理员受理派单", 14f, Ui.C_MUTED, false);
        LinearLayout.LayoutParams pcl = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        pcl.topMargin = Ui.dp(this, 6);
        tvPhotoCaption.setLayoutParams(pcl);
        photoSection.addView(tvPhotoCaption);
        box.addView(photoSection);

        // 标题
        TextView titleLabel = Ui.label(this, "求助标题", 18f, Ui.C_TEXT, true);
        LinearLayout.LayoutParams lblLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lblLp.topMargin = Ui.dp(this, 14);
        titleLabel.setLayoutParams(lblLp);
        box.addView(titleLabel);
        etTitle = Ui.input(this, "例如：厨房水龙头滴水需要维修");
        box.addView(etTitle);

        box.addView(Ui.label(this, "详细说明", 18f, Ui.C_TEXT, true));
        etContent = Ui.multiInput(this, "说明具体情况和需要注意的事项", 3);
        box.addView(etContent);

        box.addView(Ui.label(this, "地点 / 住址", 18f, Ui.C_TEXT, true));
        etAddress = Ui.input(this, "楼栋、单元、门牌号");
        box.addView(etAddress);

        box.addView(Ui.label(this, "方便的时间", 18f, Ui.C_TEXT, true));
        final ChipGroup timeGroup = Ui.chipGroup(this, new ArrayList<>(QUICK_TIMES), preferredTime,
                value -> preferredTime = value);
        box.addView(timeGroup);

        box.addView(Ui.label(this, "联系电话", 18f, Ui.C_TEXT, true));
        etPhone = Ui.input(this, "方便管理员或能人联系您");
        etPhone.setInputType(android.text.InputType.TYPE_CLASS_PHONE);
        etPhone.setText(me.optString("phone", Session.phone()));
        box.addView(etPhone);

        btnSubmit = Ui.button(this, "提交求助（点单）", Ui.C_PRIMARY, 0xFFFFFFFF);
        LinearLayout.LayoutParams sbl = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        sbl.topMargin = Ui.dp(this, 18);
        btnSubmit.setLayoutParams(sbl);
        btnSubmit.setOnClickListener(v -> submitRequest());
        box.addView(btnSubmit);

        tvFormHint = Ui.tv(this, "便民求助：待审核 → 待接单 → 服务中 → 待确认 → 已完成", 14f, Ui.C_MUTED, false);
        LinearLayout.LayoutParams fl = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        fl.topMargin = Ui.dp(this, 10);
        tvFormHint.setLayoutParams(fl);
        box.addView(tvFormHint);

        initFormDefaults();
        return box;
    }

    private void uploadPhoto(Uri uri) {
        if (uploading) {
            return;
        }
        try {
            InputStream is = getContentResolver().openInputStream(uri);
            if (is == null) {
                Ui.toast(this, "无法读取照片，请重试");
                return;
            }
            ByteArrayOutputStream bos = new ByteArrayOutputStream();
            byte[] buf = new byte[4096];
            int n;
            while ((n = is.read(buf)) != -1) {
                bos.write(buf, 0, n);
                if (bos.size() > 5 * 1024 * 1024) {
                    is.close();
                    Ui.toast(this, "图片不能超过 5MB");
                    return;
                }
            }
            is.close();
            byte[] data = bos.toByteArray();
            uploading = true;
            tvPhotoCaption.setText("照片上传中，请稍候…");
            btnSubmit.setEnabled(false);
            final String fileName = "photo_" + System.currentTimeMillis() + ".jpg";
            ApiClient.upload("/upload", data, fileName, "image/jpeg", new ApiClient.Cb() {
                @Override
                public void ok(JSONObject res) {
                    uploading = false;
                    btnSubmit.setEnabled(true);
                    JSONObject d = res.optJSONObject("data");
                    String url = d == null ? "" : d.optString("url", "");
                    if (url.isEmpty()) {
                        tvPhotoCaption.setText("照片上传失败，请重试");
                        Ui.toast(NeighborActivity.this, "照片上传失败，请重试");
                        return;
                    }
                    beforePhoto = url;
                    ivPhoto.setVisibility(View.VISIBLE);
                    ImageLoader.load(ivPhoto, Session.imageUrl(url), Ui.C_SOFT_GREEN);
                    tvPhotoCaption.setText("现场照片已上传，可点击照片或按钮重新选择");
                    Ui.toast(NeighborActivity.this, "现场照片已上传");
                }

                @Override
                public void fail(String msg) {
                    uploading = false;
                    btnSubmit.setEnabled(true);
                    tvPhotoCaption.setText("照片上传失败，请重试");
                    handleError(msg);
                }
            });
        } catch (Exception e) {
            uploading = false;
            Ui.toast(this, "读取照片失败，请重试");
        }
    }

    private void submitRequest() {
        if (saving || uploading) {
            if (uploading) {
                Ui.toast(this, "照片正在上传，请稍候");
            }
            return;
        }
        String title = etTitle.getText().toString().trim();
        String content = etContent.getText().toString().trim();
        String address = etAddress.getText().toString().trim();
        String phone = etPhone.getText().toString().trim();
        if (title.isEmpty()) {
            Ui.toast(this, "公共报修".equals(category) ? "请填写报修标题" : "请填写求助标题");
            return;
        }
        if (phone.isEmpty()) {
            Ui.toast(this, "请填写联系电话");
            return;
        }
        if ("公共报修".equals(category) && beforePhoto.isEmpty()) {
            Ui.toast(this, "公共报修请先上传现场照片（随手拍）");
            return;
        }
        saving = true;
        btnSubmit.setEnabled(false);
        try {
            JSONObject body = new JSONObject();
            body.put("action", "create");
            body.put("category", category);
            body.put("title", title);
            body.put("content", content);
            body.put("address", address);
            body.put("preferredTime", preferredTime == null ? "" : preferredTime);
            body.put("contactPhone", phone);
            body.put("elderlyId", 0);
            body.put("beforePhoto", beforePhoto == null ? "" : beforePhoto);
            ApiClient.post("/neighbor/action", body, new ApiClient.Cb() {
                @Override
                public void ok(JSONObject res) {
                    saving = false;
                    btnSubmit.setEnabled(true);
                    boolean pub = "公共报修".equals(category);
                    Ui.alert(NeighborActivity.this, "提交成功",
                            pub ? "报修已提交，等待社区管理员受理派单，可在“我的求助”查看进度。"
                                    : "求助已提交，等待社区管理员审核，可在“我的求助”查看进度。");
                    etTitle.setText("");
                    etContent.setText("");
                    beforePhoto = "";
                    ivPhoto.setImageDrawable(null);
                    ivPhoto.setVisibility(View.GONE);
                    tvPhotoCaption.setText("请上传清晰的现场照片，方便管理员受理派单");
                    switchTab(0);
                    load();
                }

                @Override
                public void fail(String msg) {
                    saving = false;
                    btnSubmit.setEnabled(true);
                    handleError(msg);
                }
            });
        } catch (Exception e) {
            saving = false;
            btnSubmit.setEnabled(true);
            Ui.toast(this, "提交失败，请重试");
        }
    }
}
