package com.xxxy.yy.warmvillageapplication;

import android.app.AlertDialog;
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

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/** 社区食堂：今日菜单、选菜下单、模拟支付、评价与订餐记录。 */
public class CanteenActivity extends BaseActivity {

    private static final String[] MEALS = {"午餐", "晚餐"};

    private LinearLayout content;
    private ScrollView scrollView;
    private LinearLayout bottomBar;
    private TextView tvTotal;
    private TextView btnSubmit;
    private TextView tabMenu;
    private TextView tabOrders;

    private JSONArray dishes = new JSONArray();
    private JSONArray categories = new JSONArray();
    private JSONArray linkedElderly = new JSONArray();
    private JSONArray orders = new JSONArray();
    private JSONObject me = new JSONObject();
    private String date = "";
    private String activeMeal = "午餐";
    private long activeCategoryId = 0;
    private int tab = 0;
    private final Map<Long, Integer> cart = new LinkedHashMap<>();

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        LinearLayout root = Ui.root(this);
        root.addView(Ui.header(this, "社区食堂"));
        root.addView(buildTabBar());

        scrollView = Ui.scroll(this, null);
        content = Ui.vbox(this);
        content.setPadding(Ui.dp(this, 16), Ui.dp(this, 14), Ui.dp(this, 16), Ui.dp(this, 24));
        scrollView.addView(content);
        root.addView(scrollView, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f));

        root.addView(buildBottomBar());
        setContentView(root);
        showLoading("正在加载今日菜单…");
        loadMenu();
        loadOrders();
    }

    private View buildTabBar() {
        LinearLayout bar = Ui.row(this);
        bar.setBackgroundColor(Ui.C_CARD);
        bar.setPadding(Ui.dp(this, 12), Ui.dp(this, 8), Ui.dp(this, 12), Ui.dp(this, 10));
        tabMenu = Ui.tv(this, "今日菜单", 20f, Ui.C_PRIMARY, true);
        tabOrders = Ui.tv(this, "我的订餐", 20f, Ui.C_MUTED, true);
        for (TextView t : new TextView[]{tabMenu, tabOrders}) {
            t.setGravity(Gravity.CENTER);
            t.setPadding(0, Ui.dp(this, 12), 0, Ui.dp(this, 12));
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                    0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
            lp.setMargins(Ui.dp(this, 4), 0, Ui.dp(this, 4), 0);
            t.setLayoutParams(lp);
            t.setClickable(true);
            bar.addView(t);
        }
        tabMenu.setOnClickListener(v -> switchTab(0));
        tabOrders.setOnClickListener(v -> switchTab(1));
        styleTabs();
        return bar;
    }

    private void styleTabs() {
        styleTab(tabMenu, tab == 0);
        styleTab(tabOrders, tab == 1);
    }

    private void styleTab(TextView t, boolean on) {
        t.setBackground(Ui.bg(on ? Ui.C_SOFT_GREEN : 0xFFF4F8F6, 12f));
        t.setTextColor(on ? Ui.C_PRIMARY : Ui.C_MUTED);
    }

    private View buildBottomBar() {
        bottomBar = Ui.row(this);
        bottomBar.setBackgroundColor(Ui.C_CARD);
        bottomBar.setPadding(Ui.dp(this, 16), Ui.dp(this, 10), Ui.dp(this, 16), Ui.dp(this, 12));
        bottomBar.setElevation(Ui.dp(this, 8));

        tvTotal = Ui.tv(this, "合计 ¥0.00", 22f, Ui.C_ORANGE, true);
        tvTotal.setLayoutParams(Ui.weight(1));
        bottomBar.addView(tvTotal);

        btnSubmit = Ui.button(this, "去下单", Ui.C_PRIMARY, 0xFFFFFFFF);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                Ui.dp(this, 150), ViewGroup.LayoutParams.WRAP_CONTENT);
        btnSubmit.setLayoutParams(lp);
        btnSubmit.setOnClickListener(v -> {
            if (cart.isEmpty()) {
                Ui.toast(this, "请先选择菜品");
                return;
            }
            openOrderDialog();
        });
        bottomBar.addView(btnSubmit);
        bottomBar.setVisibility(View.GONE);
        return bottomBar;
    }

    private void switchTab(int t) {
        tab = t;
        styleTabs();
        render();
    }

    private void showLoading(String text) {
        content.removeAllViews();
        TextView tv = Ui.tv(this, text, 19f, Ui.C_MUTED, false);
        tv.setGravity(Gravity.CENTER);
        tv.setPadding(0, Ui.dp(this, 40), 0, 0);
        content.addView(tv);
    }

    private void loadMenu() {
        ApiClient.get("/canteen/menu", new ApiClient.Cb() {
            @Override
            public void ok(JSONObject res) {
                JSONObject d = res.optJSONObject("data");
                if (d == null) {
                    d = new JSONObject();
                }
                date = d.optString("date", "");
                categories = d.optJSONArray("categories");
                if (categories == null) {
                    categories = new JSONArray();
                }
                dishes = d.optJSONArray("dishes");
                if (dishes == null) {
                    dishes = new JSONArray();
                }
                linkedElderly = d.optJSONArray("linkedElderly");
                if (linkedElderly == null) {
                    linkedElderly = new JSONArray();
                }
                me = d.optJSONObject("me");
                if (me == null) {
                    me = new JSONObject();
                }
                // 同步餐盘：去掉已下架菜品并校准库存
                Map<Long, Integer> valid = new LinkedHashMap<>();
                for (Map.Entry<Long, Integer> en : cart.entrySet()) {
                    JSONObject dish = findDish(en.getKey());
                    if (dish != null) {
                        int max = dish.optInt("remaining_stock", 0);
                        int q = Math.min(en.getValue(), max);
                        if (q > 0) {
                            valid.put(en.getKey(), q);
                        }
                    }
                }
                cart.clear();
                cart.putAll(valid);
                render();
            }

            @Override
            public void fail(String msg) {
                handleError(msg);
                render();
            }
        });
    }

    private void loadOrders() {
        ApiClient.get("/canteen/orders", new ApiClient.Cb() {
            @Override
            public void ok(JSONObject res) {
                JSONObject d = res.optJSONObject("data");
                orders = d == null ? new JSONArray() : d.optJSONArray("list");
                if (orders == null) {
                    orders = new JSONArray();
                }
                if (tab == 1) {
                    render();
                }
            }

            @Override
            public void fail(String msg) {
                handleError(msg);
            }
        });
    }

    private JSONObject findDish(long id) {
        for (int i = 0; i < dishes.length(); i++) {
            JSONObject d = dishes.optJSONObject(i);
            if (d != null && d.optLong("id", 0) == id) {
                return d;
            }
        }
        return null;
    }

    private void render() {
        if (tab == 0) {
            bottomBar.setVisibility(View.VISIBLE);
            updateBottomBar();
            renderMenu();
        } else {
            bottomBar.setVisibility(View.GONE);
            renderOrders();
        }
    }

    private void updateBottomBar() {
        double total = 0;
        int count = 0;
        for (Map.Entry<Long, Integer> en : cart.entrySet()) {
            JSONObject dish = findDish(en.getKey());
            if (dish != null) {
                total += dish.optDouble("price", 0) * en.getValue();
                count += en.getValue();
            }
        }
        tvTotal.setText("合计 ¥" + String.format(java.util.Locale.CHINA, "%.2f", total)
                + (count > 0 ? "（" + count + " 份）" : ""));
        btnSubmit.setText("去下单");
        btnSubmit.setEnabled(count > 0);
        btnSubmit.setAlpha(count > 0 ? 1f : 0.45f);
    }

    private void renderMenu() {
        int oldScroll = scrollView.getScrollY();
        content.removeAllViews();

        // 顶部说明
        LinearLayout info = Ui.card(this);
        info.setBackground(Ui.gradient(new int[]{0xFF1F6B57, 0xFF2F8A6D}, 18f,
                android.graphics.drawable.GradientDrawable.Orientation.TL_BR));
        info.addView(Ui.tv(this, "每日新鲜备餐 · 软烂少盐", 22f, 0xFFFFFFFF, true));
        info.addView(Ui.tv(this, (date.isEmpty() ? "今日" : date) + " 菜单 · 到店就餐或送餐上门\n高龄老人助餐补贴按政策享受，无需提交材料",
                16f, 0xE6FFFFFF, false));
        content.addView(info);

        // 餐次
        List<String> mealList = new ArrayList<>();
        for (String m : MEALS) {
            mealList.add(m);
        }
        ChipGroup mealGroup = Ui.chipGroup(this, mealList, activeMeal, value -> {
            if (!value.equals(activeMeal)) {
                activeMeal = value;
                activeCategoryId = 0;
                cart.clear();
                renderMenu();
                updateBottomBar();
            }
        });
        content.addView(mealGroup);

        // 分类
        final List<String> catNames = new ArrayList<>();
        final List<Long> catIds = new ArrayList<>();
        catNames.add("全部");
        catIds.add(0L);
        for (int i = 0; i < categories.length(); i++) {
            JSONObject c = categories.optJSONObject(i);
            if (c != null) {
                catNames.add(c.optString("name"));
                catIds.add(c.optLong("id", 0));
            }
        }
        String selectedCat = "全部";
        for (int i = 0; i < catIds.size(); i++) {
            if (catIds.get(i) == activeCategoryId) {
                selectedCat = catNames.get(i);
            }
        }
        ChipGroup catGroup = Ui.chipGroup(this, catNames, selectedCat, value -> {
            int idx = catNames.indexOf(value);
            long id = idx >= 0 ? catIds.get(idx) : 0;
            if (id != activeCategoryId) {
                activeCategoryId = id;
                renderMenu();
            }
        });
        LinearLayout.LayoutParams cLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        cLp.topMargin = Ui.dp(this, 8);
        catGroup.setLayoutParams(cLp);
        content.addView(catGroup);

        // 菜品
        int shown = 0;
        for (int i = 0; i < dishes.length(); i++) {
            JSONObject dish = dishes.optJSONObject(i);
            if (dish == null) {
                continue;
            }
            if (!activeMeal.equals(dish.optString("meal_type"))) {
                continue;
            }
            if (activeCategoryId != 0 && dish.optLong("category_id", 0) != activeCategoryId) {
                continue;
            }
            shown++;
            content.addView(buildDishCard(dish));
        }
        if (shown == 0) {
            LinearLayout empty = Ui.card(this);
            empty.addView(Ui.tv(this, "今日" + activeMeal + "暂未发布菜单，请切换餐次或稍后再来。",
                    18f, Ui.C_MUTED, false));
            content.addView(empty);
        }

        scrollView.post(() -> scrollView.scrollTo(0, oldScroll));
    }

    private View buildDishCard(final JSONObject dish) {
        final long id = dish.optLong("id", 0);
        int remaining = dish.optInt("remaining_stock", 0);
        double price = dish.optDouble("price", 0);
        int qty = cart.containsKey(id) ? cart.get(id) : 0;

        LinearLayout card = Ui.card(this);
        card.setPadding(Ui.dp(this, 12), Ui.dp(this, 12), Ui.dp(this, 12), Ui.dp(this, 14));

        ImageView iv = Ui.imageView(this, 140);
        ImageLoader.load(iv, Session.imageUrl(dish.optString("image")), Ui.C_SOFT_ORANGE);
        card.addView(iv);

        LinearLayout titleRow = Ui.row(this);
        LinearLayout.LayoutParams trLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        trLp.topMargin = Ui.dp(this, 10);
        titleRow.setLayoutParams(trLp);
        TextView name = Ui.tv(this, dish.optString("name", "菜品"), 21f, Ui.C_TEXT, true);
        name.setLayoutParams(Ui.weight(1));
        titleRow.addView(name);
        TextView priceTv = Ui.tv(this, "¥" + String.format(java.util.Locale.CHINA, "%.2f", price)
                + "/" + dish.optString("unit", "份"), 21f, Ui.C_ORANGE, true);
        titleRow.addView(priceTv);
        card.addView(titleRow);

        TextView desc = Ui.tv(this, dish.optString("description", "当日新鲜制作"), 16f, Ui.C_MUTED, false);
        LinearLayout.LayoutParams dLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        dLp.topMargin = Ui.dp(this, 6);
        desc.setLayoutParams(dLp);
        card.addView(desc);

        String tags = dish.optString("tags", "");
        if (!tags.isEmpty()) {
            TextView tagTv = Ui.tv(this, "标签：" + tags.replace(",", " · ").replace("，", " · "),
                    15f, Ui.C_PRIMARY, false);
            LinearLayout.LayoutParams tl = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            tl.topMargin = Ui.dp(this, 4);
            tagTv.setLayoutParams(tl);
            card.addView(tagTv);
        }
        TextView stock = Ui.tv(this, "剩余 " + remaining + " / " + dish.optInt("total_stock", 0) + " 份",
                14f, Ui.C_MUTED, false);
        LinearLayout.LayoutParams sl = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        sl.topMargin = Ui.dp(this, 4);
        stock.setLayoutParams(sl);
        card.addView(stock);

        LinearLayout opRow = Ui.row(this);
        LinearLayout.LayoutParams ol = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        ol.topMargin = Ui.dp(this, 10);
        opRow.setLayoutParams(ol);

        if (remaining <= 0) {
            TextView soldOut = Ui.smallButton(this, "已售罄", 0xFFE3EAE6, Ui.C_MUTED);
            soldOut.setAlpha(0.8f);
            soldOut.setLayoutParams(Ui.weight(1));
            opRow.addView(soldOut);
        } else if (qty <= 0) {
            TextView add = Ui.button(this, "加入餐盘", Ui.C_PRIMARY, 0xFFFFFFFF);
            add.setLayoutParams(Ui.weight(1));
            add.setOnClickListener(v -> {
                cart.put(id, 1);
                updateBottomBar();
                renderMenu();
            });
            opRow.addView(add);
        } else {
            TextView minus = Ui.smallButton(this, "－", Ui.C_SOFT_GREEN, Ui.C_PRIMARY);
            LinearLayout.LayoutParams mlp = new LinearLayout.LayoutParams(
                    Ui.dp(this, 72), ViewGroup.LayoutParams.WRAP_CONTENT);
            minus.setLayoutParams(mlp);
            minus.setTextSize(24f);
            minus.setOnClickListener(v -> {
                int now = cart.containsKey(id) ? cart.get(id) : 0;
                if (now <= 1) {
                    cart.remove(id);
                } else {
                    cart.put(id, now - 1);
                }
                updateBottomBar();
                renderMenu();
            });
            opRow.addView(minus);

            TextView num = Ui.tv(this, String.valueOf(qty), 22f, Ui.C_TEXT, true);
            num.setGravity(Gravity.CENTER);
            num.setLayoutParams(new LinearLayout.LayoutParams(
                    0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
            opRow.addView(num);

            TextView plus = Ui.smallButton(this, "＋", Ui.C_PRIMARY, 0xFFFFFFFF);
            LinearLayout.LayoutParams plp = new LinearLayout.LayoutParams(
                    Ui.dp(this, 72), ViewGroup.LayoutParams.WRAP_CONTENT);
            plus.setLayoutParams(plp);
            plus.setTextSize(24f);
            boolean canAdd = qty < remaining;
            plus.setEnabled(canAdd);
            plus.setAlpha(canAdd ? 1f : 0.45f);
            plus.setOnClickListener(v -> {
                int now = cart.containsKey(id) ? cart.get(id) : 0;
                if (now < remaining) {
                    cart.put(id, now + 1);
                    updateBottomBar();
                    renderMenu();
                }
            });
            opRow.addView(plus);
        }
        card.addView(opRow);
        return card;
    }

    private void openOrderDialog() {
        final List<String> slots = new ArrayList<>();
        if ("午餐".equals(activeMeal)) {
            slots.add("11:00-11:30");
            slots.add("11:30-12:00");
            slots.add("12:00-12:30");
        } else {
            slots.add("17:00-17:30");
            slots.add("17:30-18:00");
            slots.add("18:00-18:30");
        }
        ScrollView sv = new ScrollView(this);
        LinearLayout box = Ui.vbox(this);
        box.setPadding(Ui.dp(this, 18), Ui.dp(this, 8), Ui.dp(this, 18), Ui.dp(this, 12));

        box.addView(Ui.label(this, "就餐时段", 18f, Ui.C_TEXT, true));
        final String[] selectedSlot = {slots.get(0)};
        final ChipGroup slotGroup = Ui.chipGroup(this, slots, selectedSlot[0], null);
        final List<String> slotValues = slots;
        slotGroup.setOnCheckedStateChangeListener((group, checkedIds) -> {
            if (!checkedIds.isEmpty()) {
                View v = group.findViewById(checkedIds.get(0));
                if (v != null && v.getTag() != null) {
                    selectedSlot[0] = String.valueOf(v.getTag());
                }
            }
        });
        box.addView(slotGroup);

        box.addView(Ui.label(this, "用餐方式", 18f, Ui.C_TEXT, true));
        List<String> typeLabels = new ArrayList<>();
        typeLabels.add("到店就餐");
        typeLabels.add("送餐上门");
        final String[] orderType = {"DINE_IN"};
        final ChipGroup typeGroup = Ui.chipGroup(this, typeLabels, "到店就餐", null);
        final TextView addressLabel = Ui.label(this, "送餐地址", 18f, Ui.C_TEXT, true);
        final EditText etAddress = Ui.input(this, "楼栋、单元、门牌号");
        String defaultAddress = "";
        if (linkedElderly.length() > 0) {
            JSONObject el = linkedElderly.optJSONObject(0);
            if (el != null) {
                defaultAddress = el.optString("address", "");
            }
        }
        etAddress.setText(defaultAddress);
        LinearLayout addressBox = Ui.vbox(this);
        addressBox.addView(addressLabel);
        addressBox.addView(etAddress);
        LinearLayout.LayoutParams abLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        abLp.topMargin = Ui.dp(this, 10);
        addressBox.setLayoutParams(abLp);
        addressBox.setVisibility(View.GONE);

        typeGroup.setOnCheckedStateChangeListener((group, checkedIds) -> {
            if (!checkedIds.isEmpty()) {
                View v = group.findViewById(checkedIds.get(0));
                if (v != null && v.getTag() != null) {
                    String val = String.valueOf(v.getTag());
                    boolean delivery = "送餐上门".equals(val);
                    orderType[0] = delivery ? "DELIVERY" : "DINE_IN";
                    addressBox.setVisibility(delivery ? View.VISIBLE : View.GONE);
                }
            }
        });
        box.addView(typeGroup);
        box.addView(addressBox);

        LinearLayout.LayoutParams fLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        fLp.topMargin = Ui.dp(this, 10);

        TextView nameLabel = Ui.label(this, "联系人", 18f, Ui.C_TEXT, true);
        nameLabel.setLayoutParams(fLp);
        box.addView(nameLabel);
        final EditText etName = Ui.input(this, "联系人姓名");
        etName.setText(me.optString("name", Session.displayName()));
        box.addView(etName);

        TextView phoneLabel = Ui.label(this, "联系电话", 18f, Ui.C_TEXT, true);
        phoneLabel.setLayoutParams(new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT) {{
            topMargin = Ui.dp(CanteenActivity.this, 10);
        }});
        box.addView(phoneLabel);
        final EditText etPhone = Ui.input(this, "联系电话");
        etPhone.setInputType(android.text.InputType.TYPE_CLASS_PHONE);
        etPhone.setText(me.optString("phone", Session.phone()));
        box.addView(etPhone);

        TextView remarkLabel = Ui.label(this, "备注（可选）", 18f, Ui.C_TEXT, true);
        remarkLabel.setLayoutParams(new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT) {{
            topMargin = Ui.dp(CanteenActivity.this, 10);
        }});
        box.addView(remarkLabel);
        final EditText etRemark = Ui.input(this, "如：少盐、米饭软一点");
        box.addView(etRemark);

        final TextView submit = Ui.button(this, "提交订单", Ui.C_PRIMARY, 0xFFFFFFFF);
        LinearLayout.LayoutParams sbLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        sbLp.topMargin = Ui.dp(this, 16);
        submit.setLayoutParams(sbLp);
        box.addView(submit);

        sv.addView(box);
        final AlertDialog dialog = new AlertDialog.Builder(this)
                .setTitle("填写" + activeMeal + "订单")
                .setView(sv)
                .setNegativeButton("取消", null)
                .create();
        dialog.show();

        submit.setOnClickListener(v -> {
            if ("DELIVERY".equals(orderType[0]) && etAddress.getText().toString().trim().isEmpty()) {
                Ui.toast(this, "送餐上门请填写送餐地址");
                return;
            }
            if (selectedSlot[0] == null || selectedSlot[0].isEmpty()) {
                selectedSlot[0] = slotValues.get(0);
            }
            submitOrder(dialog, selectedSlot[0], orderType[0],
                    etAddress.getText().toString().trim(),
                    etName.getText().toString().trim(),
                    etPhone.getText().toString().trim(),
                    etRemark.getText().toString().trim());
        });
    }

    private void submitOrder(AlertDialog dialog, String slotTime, String orderType,
                             String address, String contactName, String contactPhone, String remark) {
        try {
            JSONArray items = new JSONArray();
            for (Map.Entry<Long, Integer> en : cart.entrySet()) {
                JSONObject it = new JSONObject();
                it.put("menuId", en.getKey());
                it.put("quantity", en.getValue());
                items.put(it);
            }
            long elderlyId = 0;
            if (linkedElderly.length() > 0) {
                JSONObject el = linkedElderly.optJSONObject(0);
                if (el != null) {
                    elderlyId = el.optLong("id", 0);
                }
            }
            JSONObject body = new JSONObject();
            body.put("items", items);
            body.put("orderType", orderType);
            body.put("mealTime", activeMeal);
            body.put("slotTime", slotTime);
            body.put("deliveryAddress", address);
            body.put("contactName", contactName);
            body.put("contactPhone", contactPhone);
            body.put("remark", remark);
            body.put("elderlyId", elderlyId);

            ApiClient.post("/canteen/order", body, new ApiClient.Cb() {
                @Override
                public void ok(JSONObject res) {
                    if (dialog.isShowing()) {
                        dialog.dismiss();
                    }
                    JSONObject data = res.optJSONObject("data");
                    String orderNo = data == null ? "" : data.optString("orderNo", "");
                    Ui.alert(CanteenActivity.this, "下单成功",
                            "订单号 " + orderNo + "\n请在“我的订餐”中完成模拟支付。");
                    cart.clear();
                    switchTab(1);
                    loadMenu();
                    loadOrders();
                }

                @Override
                public void fail(String msg) {
                    handleError(msg);
                    loadMenu();
                }
            });
        } catch (Exception e) {
            Ui.toast(this, "订单数据有误，请重试");
        }
    }

    private void renderOrders() {
        content.removeAllViews();
        LinearLayout top = Ui.row(this);
        TextView title = Ui.tv(this, "我的订餐", 22f, Ui.C_TEXT, true);
        title.setLayoutParams(Ui.weight(1));
        top.addView(title);
        TextView refresh = Ui.smallButton(this, "刷新", Ui.C_SOFT_GREEN, Ui.C_PRIMARY);
        refresh.setOnClickListener(v -> {
            loadMenu();
            loadOrders();
        });
        top.addView(refresh);
        content.addView(top);

        if (orders.length() == 0) {
            LinearLayout empty = Ui.card(this);
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            lp.topMargin = Ui.dp(this, 12);
            empty.setLayoutParams(lp);
            empty.addView(Ui.tv(this, "还没有订餐记录，先去“今日菜单”选一份营养餐吧。", 18f, Ui.C_MUTED, false));
            content.addView(empty);
            return;
        }

        for (int i = 0; i < orders.length(); i++) {
            final JSONObject o = orders.optJSONObject(i);
            if (o == null) {
                continue;
            }
            LinearLayout card = Ui.card(this);
            LinearLayout.LayoutParams cl = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            cl.topMargin = Ui.dp(this, 12);
            card.setLayoutParams(cl);

            LinearLayout head = Ui.row(this);
            TextView no = Ui.tv(this, o.optString("order_no", ""), 18f, Ui.C_TEXT, true);
            no.setLayoutParams(Ui.weight(1));
            head.addView(no);
            card.addView(head);

            LinearLayout tags = Ui.row(this);
            tags.setPadding(0, Ui.dp(this, 6), 0, 0);
            String status = o.optString("status", "");
            String payStatus = o.optString("pay_status", "");
            tags.addView(Ui.tag(this, status, statusBg(status), statusColor(status)));
            TextView payTag = Ui.tag(this, payStatus, "已支付".equals(payStatus) ? Ui.C_SOFT_GREEN : Ui.C_SOFT_ORANGE,
                    "已支付".equals(payStatus) ? Ui.C_PRIMARY : 0xFF9A641E);
            LinearLayout.LayoutParams ptLp = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            ptLp.leftMargin = Ui.dp(this, 8);
            payTag.setLayoutParams(ptLp);
            tags.addView(payTag);
            card.addView(tags);

            String meta = o.optString("created_at", "") + " · " + o.optString("meal_time", "")
                    + " " + o.optString("slot_time", "");
            TextView metaTv = Ui.tv(this, meta, 15f, Ui.C_MUTED, false);
            LinearLayout.LayoutParams mlp = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            mlp.topMargin = Ui.dp(this, 6);
            metaTv.setLayoutParams(mlp);
            card.addView(metaTv);

            // 菜品明细
            StringBuilder itemsText = new StringBuilder();
            JSONArray items = o.optJSONArray("items");
            if (items != null) {
                for (int k = 0; k < items.length(); k++) {
                    JSONObject it = items.optJSONObject(k);
                    if (it == null) {
                        continue;
                    }
                    if (itemsText.length() > 0) {
                        itemsText.append("、");
                    }
                    itemsText.append(it.optString("dish_name", "菜品")).append(" ×").append(it.optInt("quantity", 1));
                }
            }
            if (itemsText.length() > 0) {
                TextView itv = Ui.tv(this, itemsText.toString(), 18f, Ui.C_TEXT, true);
                LinearLayout.LayoutParams ilp = new LinearLayout.LayoutParams(
                        ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
                ilp.topMargin = Ui.dp(this, 8);
                itv.setLayoutParams(ilp);
                card.addView(itv);
            }

            StringBuilder info = new StringBuilder();
            info.append("就餐人：").append(o.optString("eater_name", ""));
            info.append("\n").append("DELIVERY".equals(o.optString("order_type")) ? "送餐上门 · " + o.optString("delivery_address", "") : "到店就餐");
            if (!o.optString("remark", "").isEmpty()) {
                info.append("\n备注：").append(o.optString("remark", ""));
            }
            TextView infoTv = Ui.tv(this, info.toString(), 16f, Ui.C_MUTED, false);
            LinearLayout.LayoutParams ilp = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            ilp.topMargin = Ui.dp(this, 6);
            infoTv.setLayoutParams(ilp);
            card.addView(infoTv);

            LinearLayout foot = Ui.row(this);
            LinearLayout.LayoutParams flp = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            flp.topMargin = Ui.dp(this, 10);
            foot.setLayoutParams(flp);
            TextView total = Ui.tv(this, "合计 ¥" + String.format(java.util.Locale.CHINA, "%.2f",
                    o.optDouble("total_amount", 0)), 20f, Ui.C_ORANGE, true);
            total.setLayoutParams(Ui.weight(1));
            foot.addView(total);
            card.addView(foot);

            final long orderId = o.optLong("id", 0);
            LinearLayout actions = Ui.row(this);
            actions.setPadding(0, Ui.dp(this, 8), 0, 0);
            if ("未支付".equals(payStatus)) {
                TextView pay = Ui.smallButton(this, "模拟支付", Ui.C_ORANGE, 0xFFFFFFFF);
                pay.setOnClickListener(v -> payOrder(orderId));
                actions.addView(pay);
            }
            if ("已送达".equals(status)) {
                TextView evalBtn = Ui.smallButton(this, "评价订单", Ui.C_PRIMARY, 0xFFFFFFFF);
                LinearLayout.LayoutParams elp = new LinearLayout.LayoutParams(
                        ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
                if (actions.getChildCount() > 0) {
                    elp.leftMargin = Ui.dp(this, 10);
                }
                evalBtn.setLayoutParams(elp);
                evalBtn.setOnClickListener(v -> openEvaluateDialog(orderId));
                actions.addView(evalBtn);
            }
            if ("已评价".equals(status)) {
                String evalText = "★ " + o.optInt("rating", 5) + " 分 · " + o.optString("evaluate", "");
                actions.addView(Ui.tv(this, evalText, 16f, 0xFFB7791F, true));
            }
            if (actions.getChildCount() > 0) {
                card.addView(actions);
            }
            content.addView(card);
        }
    }

    private int statusBg(String s) {
        if ("已评价".equals(s)) {
            return Ui.C_SOFT_GREEN;
        }
        if ("已送达".equals(s)) {
            return Ui.C_SOFT_BLUE;
        }
        if ("配送中".equals(s) || "备餐中".equals(s)) {
            return Ui.C_SOFT_ORANGE;
        }
        return Ui.C_SOFT_GREEN;
    }

    private int statusColor(String s) {
        if ("已评价".equals(s)) {
            return Ui.C_PRIMARY;
        }
        if ("已送达".equals(s)) {
            return Ui.C_BLUE;
        }
        return 0xFF9A641E;
    }

    private void payOrder(long orderId) {
        JSONObject body = new JSONObject();
        try {
            body.put("action", "pay");
            body.put("id", orderId);
        } catch (Exception ignored) {
        }
        ApiClient.post("/canteen/action", body, new ApiClient.Cb() {
            @Override
            public void ok(JSONObject res) {
                Ui.toast(CanteenActivity.this, res.optString("msg", "支付成功"));
                loadOrders();
            }

            @Override
            public void fail(String msg) {
                handleError(msg);
            }
        });
    }

    private void openEvaluateDialog(long orderId) {
        LinearLayout box = Ui.vbox(this);
        box.setPadding(Ui.dp(this, 20), Ui.dp(this, 14), Ui.dp(this, 20), Ui.dp(this, 6));
        box.addView(Ui.label(this, "满意度", 18f, Ui.C_TEXT, true));
        final RatingBar bar = new RatingBar(this);
        bar.setNumStars(5);
        bar.setStepSize(1f);
        bar.setRating(5f);
        bar.setLayoutParams(new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        box.addView(bar);
        final EditText et = Ui.input(this, "说说这顿饭怎么样（口味、配送等）");
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.topMargin = Ui.dp(this, 12);
        et.setLayoutParams(lp);
        box.addView(et);

        new AlertDialog.Builder(this)
                .setTitle("评价订单")
                .setView(box)
                .setPositiveButton("提交评价", (d, w) -> {
                    int rating = Math.max(1, (int) bar.getRating());
                    String evaluate = et.getText().toString().trim();
                    JSONObject body = new JSONObject();
                    try {
                        body.put("action", "evaluate");
                        body.put("id", orderId);
                        body.put("rating", rating);
                        body.put("evaluate", evaluate.isEmpty() ? "满意" : evaluate);
                    } catch (Exception ignored) {
                    }
                    ApiClient.post("/canteen/action", body, new ApiClient.Cb() {
                        @Override
                        public void ok(JSONObject res) {
                            Ui.toast(CanteenActivity.this, res.optString("msg", "评价成功"));
                            loadOrders();
                        }

                        @Override
                        public void fail(String msg) {
                            handleError(msg);
                        }
                    });
                })
                .setNegativeButton("取消", null)
                .show();
    }
}
