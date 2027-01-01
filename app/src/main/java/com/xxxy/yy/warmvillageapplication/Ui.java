package com.xxxy.yy.warmvillageapplication;

import android.app.AlertDialog;
import android.content.Context;
import android.content.res.ColorStateList;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.text.InputType;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.EditText;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;

import com.google.android.material.chip.Chip;
import com.google.android.material.chip.ChipGroup;

import java.util.List;

/** 统一的大字号、高对比度 UI 构建工具（长辈关怀风格）。 */
public final class Ui {

    public static final int C_PRIMARY = 0xFF1F6B57;
    public static final int C_PRIMARY_LIGHT = 0xFF2F8F68;
    public static final int C_PRIMARY_DARK = 0xFF16503F;
    public static final int C_ORANGE = 0xFFD9772F;
    public static final int C_RED = 0xFFC9473B;
    public static final int C_BLUE = 0xFF3D6BA0;
    public static final int C_BG = 0xFFF2F7F4;
    public static final int C_CARD = 0xFFFFFFFF;
    public static final int C_TEXT = 0xFF1E342C;
    public static final int C_MUTED = 0xFF65776F;
    public static final int C_LINE = 0xFFD6E4DD;
    public static final int C_SOFT_GREEN = 0xFFEAF4EF;
    public static final int C_SOFT_ORANGE = 0xFFFDF1E4;
    public static final int C_SOFT_RED = 0xFFFCEAE8;
    public static final int C_SOFT_BLUE = 0xFFEAF2FA;

    private Ui() {
    }

    public static int dp(Context c, float v) {
        return (int) (v * c.getResources().getDisplayMetrics().density + 0.5f);
    }

    public static GradientDrawable bg(int color, float radiusDp) {
        GradientDrawable d = new GradientDrawable();
        d.setColor(color);
        d.setCornerRadius(radiusDp * 3f);
        return d;
    }

    public static GradientDrawable bgStroke(Context c, int fill, float radiusDp, int strokeColor) {
        GradientDrawable d = new GradientDrawable();
        d.setColor(fill);
        d.setCornerRadius(radiusDp * 3f);
        d.setStroke(dp(c, 1.5f), strokeColor);
        return d;
    }

    public static GradientDrawable gradient(int[] colors, float radiusDp, GradientDrawable.Orientation orientation) {
        GradientDrawable d = new GradientDrawable(orientation, colors);
        d.setCornerRadius(radiusDp * 3f);
        return d;
    }

    public static TextView tv(Context c, CharSequence text, float sp, int color, boolean bold) {
        TextView t = new TextView(c);
        t.setText(text);
        t.setTextSize(sp);
        t.setTextColor(color);
        t.setLineSpacing(dp(c, 3), 1f);
        if (bold) {
            t.setTypeface(Typeface.DEFAULT_BOLD);
        }
        return t;
    }

    public static TextView label(Context c, CharSequence text, float sp, int color, boolean bold) {
        TextView t = tv(c, text, sp, color, bold);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.bottomMargin = dp(c, 6);
        t.setLayoutParams(lp);
        return t;
    }

    public static TextView button(Context c, String text, int bgColor, int textColor) {
        TextView t = tv(c, text, 20f, textColor, true);
        t.setGravity(Gravity.CENTER);
        t.setMinHeight(dp(c, 56));
        t.setPadding(dp(c, 16), dp(c, 12), dp(c, 16), dp(c, 12));
        t.setBackground(bg(bgColor, 14f));
        t.setClickable(true);
        t.setFocusable(true);
        return t;
    }

    public static TextView smallButton(Context c, String text, int bgColor, int textColor) {
        TextView t = tv(c, text, 17f, textColor, true);
        t.setGravity(Gravity.CENTER);
        t.setMinHeight(dp(c, 48));
        t.setPadding(dp(c, 14), dp(c, 10), dp(c, 14), dp(c, 10));
        t.setBackground(bg(bgColor, 12f));
        t.setClickable(true);
        t.setFocusable(true);
        return t;
    }

    public static TextView outlineButton(Context c, String text, int strokeColor, int textColor) {
        TextView t = button(c, text, C_CARD, textColor);
        t.setBackground(bgStroke(c, C_CARD, 14f, strokeColor));
        return t;
    }

    public static TextView tag(Context c, String text, int bgColor, int textColor) {
        TextView t = tv(c, text, 14f, textColor, true);
        t.setPadding(dp(c, 10), dp(c, 4), dp(c, 10), dp(c, 4));
        t.setBackground(bg(bgColor, 8f));
        return t;
    }

    public static EditText input(Context c, String hint) {
        EditText e = new EditText(c);
        e.setHint(hint);
        e.setTextSize(18f);
        e.setTextColor(C_TEXT);
        e.setHintTextColor(0xFF93A39B);
        e.setBackground(bgStroke(c, 0xFFF8FBF9, 12f, C_LINE));
        e.setPadding(dp(c, 14), dp(c, 12), dp(c, 14), dp(c, 12));
        e.setMinHeight(dp(c, 54));
        e.setSingleLine(true);
        return e;
    }

    public static EditText numberInput(Context c, String hint) {
        EditText e = input(c, hint);
        e.setInputType(InputType.TYPE_CLASS_NUMBER);
        return e;
    }

    public static EditText multiInput(Context c, String hint, int lines) {
        EditText e = input(c, hint);
        e.setSingleLine(false);
        e.setMinLines(lines);
        e.setGravity(Gravity.TOP | Gravity.START);
        return e;
    }

    public static LinearLayout row(Context c) {
        LinearLayout r = new LinearLayout(c);
        r.setOrientation(LinearLayout.HORIZONTAL);
        r.setGravity(Gravity.CENTER_VERTICAL);
        return r;
    }

    public static LinearLayout vbox(Context c) {
        LinearLayout v = new LinearLayout(c);
        v.setOrientation(LinearLayout.VERTICAL);
        return v;
    }

    public static LinearLayout root(Context c) {
        LinearLayout v = vbox(c);
        v.setBackgroundColor(C_BG);
        v.setFitsSystemWindows(true);
        v.setLayoutParams(new ViewGroup.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
        return v;
    }

    public static ScrollView scroll(Context c, View child) {
        ScrollView sv = new ScrollView(c);
        sv.setBackgroundColor(C_BG);
        sv.setFillViewport(true);
        sv.setClipToPadding(false);
        if (child != null) {
            sv.addView(child);
        }
        return sv;
    }

    public static LinearLayout card(Context c) {
        LinearLayout card = vbox(c);
        card.setBackground(bg(C_CARD, 18f));
        card.setPadding(dp(c, 16), dp(c, 16), dp(c, 16), dp(c, 16));
        card.setElevation(dp(c, 2));
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.bottomMargin = dp(c, 12);
        card.setLayoutParams(lp);
        return card;
    }

    public static LinearLayout header(Context c, String title) {
        LinearLayout bar = row(c);
        bar.setBackgroundColor(C_CARD);
        bar.setPadding(dp(c, 12), dp(c, 10), dp(c, 16), dp(c, 10));
        bar.setElevation(dp(c, 3));

        TextView back = tv(c, "‹ 返回", 19f, C_PRIMARY, true);
        back.setPadding(dp(c, 8), dp(c, 10), dp(c, 14), dp(c, 10));
        back.setOnClickListener(v -> {
            if (c instanceof android.app.Activity) {
                ((android.app.Activity) c).finish();
            }
        });
        bar.addView(back);

        TextView t = tv(c, title, 24f, C_TEXT, true);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
        lp.leftMargin = dp(c, 6);
        t.setLayoutParams(lp);
        bar.addView(t);
        return bar;
    }

    public static void spacer(LinearLayout parent, Context c, int heightDp) {
        View v = new View(c);
        v.setLayoutParams(new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, dp(c, heightDp)));
        parent.addView(v);
    }

    public static void marginBottom(Context c, View v, int dpValue) {
        ViewGroup.LayoutParams lp = v.getLayoutParams();
        if (lp instanceof LinearLayout.LayoutParams) {
            ((LinearLayout.LayoutParams) lp).bottomMargin = dp(c, dpValue);
            v.setLayoutParams(lp);
        }
    }

    public static LinearLayout.LayoutParams matchWrap(int bottomMarginPx) {
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.bottomMargin = bottomMarginPx;
        return lp;
    }

    public static LinearLayout.LayoutParams weight(int weight) {
        return new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, weight);
    }

    public static void toast(Context c, String msg) {
        if (c == null || msg == null) {
            return;
        }
        Toast.makeText(c, msg, Toast.LENGTH_LONG).show();
    }

    public static void alert(Context c, String title, String msg) {
        if (c instanceof android.app.Activity && ((android.app.Activity) c).isFinishing()) {
            return;
        }
        new AlertDialog.Builder(c)
                .setTitle(title)
                .setMessage(msg)
                .setPositiveButton("知道了", null)
                .show();
    }

    public static void confirm(Context c, String title, String msg, String okText, String cancelText, Runnable onOk) {
        new AlertDialog.Builder(c)
                .setTitle(title)
                .setMessage(msg)
                .setPositiveButton(okText, (d, w) -> {
                    if (onOk != null) {
                        onOk.run();
                    }
                })
                .setNegativeButton(cancelText, null)
                .show();
    }

    public interface OnPick {
        void onPick(String value);
    }

    /** 单选胶囊组（大尺寸、高对比，选中为深绿色）。 */
    public static ChipGroup chipGroup(Context c, List<String> options, String selected, final OnPick onPick) {
        ChipGroup group = new ChipGroup(c);
        group.setSingleSelection(true);
        group.setSelectionRequired(true);
        group.setChipSpacingHorizontal(dp(c, 8));
        group.setChipSpacingVertical(dp(c, 8));
        int[][] states = new int[][]{{android.R.attr.state_checked}, {}};
        ColorStateList bgColors = new ColorStateList(states, new int[]{C_PRIMARY, 0xFFFFFFFF});
        ColorStateList textColors = new ColorStateList(states, new int[]{0xFFFFFFFF, C_TEXT});
        for (final String s : options) {
            Chip chip = new Chip(c);
            chip.setText(s);
            chip.setTextSize(16f);
            chip.setCheckable(true);
            chip.setCheckedIconVisible(false);
            chip.setChipMinHeight(dp(c, 46));
            chip.setChipBackgroundColor(bgColors);
            chip.setTextColor(textColors);
            chip.setChipStrokeColor(ColorStateList.valueOf(C_LINE));
            chip.setChipStrokeWidth(dp(c, 1));
            chip.setEnsureMinTouchTargetSize(true);
            chip.setTag(s);
            chip.setOnClickListener(v -> {
                if (onPick != null) {
                    onPick.onPick(s);
                }
            });
            group.addView(chip);
            if (s.equals(selected)) {
                chip.setChecked(true);
            }
        }
        return group;
    }

    /** 取当前选中的 Chip 值。 */
    public static String selectedChip(ChipGroup group) {
        if (group == null) {
            return null;
        }
        int id = group.getCheckedChipId();
        if (id == View.NO_ID) {
            return null;
        }
        View v = group.findViewById(id);
        if (v == null || v.getTag() == null) {
            return null;
        }
        return String.valueOf(v.getTag());
    }

    public static ImageView imageView(Context c, int heightDp) {
        ImageView iv = new ImageView(c);
        iv.setLayoutParams(new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, dp(c, heightDp)));
        iv.setScaleType(ImageView.ScaleType.CENTER_CROP);
        iv.setBackgroundColor(C_SOFT_ORANGE);
        return iv;
    }
}
