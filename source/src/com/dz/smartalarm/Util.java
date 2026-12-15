package com.dz.smartalarm;

import android.app.Activity;
import android.app.Dialog;
import android.graphics.Color;
import android.graphics.drawable.ColorDrawable;
import android.text.InputType;
import android.view.Gravity;
import android.view.View;
import android.view.Window;
import android.view.WindowManager;
import android.widget.Button;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.NumberPicker;
import android.widget.TextView;
import android.widget.Toast;

import java.text.SimpleDateFormat;
import java.util.Calendar;
import java.util.Date;
import java.util.List;
import java.util.Locale;

public class Util {

    /** 时间滚轮选完的回调（分钟数，0~1439） */
    public interface OnTime {
        void on(int min);
    }

    public interface OnText {
        void on(String text);
    }

    public interface OnItem {
        void on(int index);
    }

    // ==================== 弹窗统一样式 ====================

    /** 让自定义 Dialog 居中、宽度铺满（内容自身带 22dp 外边距），背景透明 */
    public static void showDialog(Activity a, Dialog d, boolean showKeyboard) {
        d.setCanceledOnTouchOutside(true);
        d.show();
        try {
            Window w = d.getWindow();
            if (w != null) {
                w.setBackgroundDrawable(new ColorDrawable(Color.TRANSPARENT));
                w.setLayout(WindowManager.LayoutParams.MATCH_PARENT,
                        WindowManager.LayoutParams.WRAP_CONTENT);
                WindowManager.LayoutParams lp = w.getAttributes();
                lp.width = WindowManager.LayoutParams.MATCH_PARENT;
                lp.height = WindowManager.LayoutParams.WRAP_CONTENT;
                lp.gravity = Gravity.CENTER;
                lp.dimAmount = 0.62f;
                w.setAttributes(lp);
                w.addFlags(WindowManager.LayoutParams.FLAG_DIM_BEHIND);
                if (showKeyboard) {
                    w.setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_STATE_VISIBLE);
                }
            }
        } catch (Throwable ignored) { }
        if (!showKeyboard) {
            try { d.getWindow().setSoftInputMode(
                    WindowManager.LayoutParams.SOFT_INPUT_STATE_ALWAYS_HIDDEN); } catch (Throwable ignored) { }
        }
    }

    // ==================== 好看的时间选择器 ====================

    /** 深色圆角卡片 + 大号预览 + 两个滚轮，替代系统那个突兀的 TimePickerDialog */
    public static void pickTime(final Activity a, String title, int cur, final OnTime cb) {
        if (a == null || a.isFinishing()) return;
        if (cur < 0) cur = 0;
        if (cur > 1439) cur = 1439;
        final Dialog d = new Dialog(a, R.style.AppDialog);
        d.setContentView(R.layout.dialog_time_picker);

        TextView tvTitle = (TextView) d.findViewById(R.id.tvTimeTitle);
        final TextView tvPreview = (TextView) d.findViewById(R.id.tvTimePreview);
        NumberPicker npH = (NumberPicker) d.findViewById(R.id.npHour);
        NumberPicker npM = (NumberPicker) d.findViewById(R.id.npMinute);
        Button btnCancel = (Button) d.findViewById(R.id.btnTimeCancel);
        Button btnOk = (Button) d.findViewById(R.id.btnTimeOk);

        tvTitle.setText(title == null ? "选择时间" : title);

        NumberPicker.Formatter fmt = new NumberPicker.Formatter() {
            public String format(int value) {
                return String.format(Locale.US, "%02d", value);
            }
        };
        npH.setMinValue(0);
        npH.setMaxValue(23);
        npH.setFormatter(fmt);
        npH.setWrapSelectorWheel(true);
        npH.setDescendantFocusability(NumberPicker.FOCUS_BLOCK_DESCENDANTS);
        npH.setValue(cur / 60);

        npM.setMinValue(0);
        npM.setMaxValue(59);
        npM.setFormatter(fmt);
        npM.setWrapSelectorWheel(true);
        npM.setDescendantFocusability(NumberPicker.FOCUS_BLOCK_DESCENDANTS);
        npM.setValue(cur % 60);

        // 用 final 数组捕获 NumberPicker 以便刷新预览
        final NumberPicker[] holders = new NumberPicker[]{npH, npM};
        npH.setOnValueChangedListener(new NumberPicker.OnValueChangeListener() {
            public void onValueChange(NumberPicker picker, int oldVal, int newVal) {
                tvPreview.setText(String.format(Locale.US, "%02d:%02d",
                        holders[0].getValue(), holders[1].getValue()));
            }
        });
        npM.setOnValueChangedListener(new NumberPicker.OnValueChangeListener() {
            public void onValueChange(NumberPicker picker, int oldVal, int newVal) {
                tvPreview.setText(String.format(Locale.US, "%02d:%02d",
                        holders[0].getValue(), holders[1].getValue()));
            }
        });
        tvPreview.setText(String.format(Locale.US, "%02d:%02d", cur / 60, cur % 60));

        btnCancel.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) { d.dismiss(); }
        });
        btnOk.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) {
                int min = holders[0].getValue() * 60 + holders[1].getValue();
                d.dismiss();
                cb.on(min);
            }
        });

        showDialog(a, d, false);
    }

    // ==================== 输入文字 ====================

    public static void promptText(final Activity a, String title, String hint, String initial,
                                  final boolean allowEmpty, final OnText cb) {
        if (a == null || a.isFinishing()) return;
        final Dialog d = new Dialog(a, R.style.AppDialog);
        d.setContentView(R.layout.dialog_prompt);

        TextView tvTitle = (TextView) d.findViewById(R.id.tvPromptTitle);
        TextView tvHint = (TextView) d.findViewById(R.id.tvPromptHint);
        final EditText et = (EditText) d.findViewById(R.id.etPrompt);
        Button btnCancel = (Button) d.findViewById(R.id.btnPromptCancel);
        Button btnOk = (Button) d.findViewById(R.id.btnPromptOk);

        tvTitle.setText(title == null ? "" : title);
        if (hint == null || hint.isEmpty()) {
            tvHint.setVisibility(View.GONE);
        } else {
            tvHint.setText(hint);
            tvHint.setVisibility(View.VISIBLE);
        }
        et.setInputType(InputType.TYPE_CLASS_TEXT);
        et.setHint(allowEmpty ? "可留空" : "请输入");
        if (initial != null) {
            et.setText(initial);
            et.setSelection(initial.length());
        }

        btnCancel.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) { d.dismiss(); }
        });
        btnOk.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) {
                String s = et.getText().toString().trim();
                if (!allowEmpty && s.isEmpty()) {
                    Toast.makeText(a, "这里不能为空", Toast.LENGTH_SHORT).show();
                    return;
                }
                d.dismiss();
                cb.on(s);
            }
        });

        showDialog(a, d, true);
        et.requestFocus();
    }

    // ==================== 确认框 ====================

    public static void confirm(final Activity a, String title, String msg,
                               String okText, final Runnable onOk) {
        if (a == null || a.isFinishing()) return;
        final Dialog d = new Dialog(a, R.style.AppDialog);
        d.setContentView(R.layout.dialog_confirm);

        TextView tvTitle = (TextView) d.findViewById(R.id.tvConfirmTitle);
        TextView tvMsg = (TextView) d.findViewById(R.id.tvConfirmMsg);
        Button btnCancel = (Button) d.findViewById(R.id.btnConfirmCancel);
        Button btnOk = (Button) d.findViewById(R.id.btnConfirmOk);

        tvTitle.setText(title == null ? "" : title);
        tvMsg.setText(msg == null ? "" : msg);
        btnOk.setText(okText == null ? "确定" : okText);

        btnCancel.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) { d.dismiss(); }
        });
        btnOk.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) {
                d.dismiss();
                if (onOk != null) onOk.run();
            }
        });

        showDialog(a, d, false);
    }

    // ==================== 列表选择 ====================

    public static void chooseList(final Activity a, String title, String hint,
                                  List<String> items, String emptyText, final OnItem cb) {
        if (a == null || a.isFinishing()) return;
        final Dialog d = new Dialog(a, R.style.AppDialog);
        d.setContentView(R.layout.dialog_list);

        TextView tvTitle = (TextView) d.findViewById(R.id.tvListTitle);
        TextView tvHint = (TextView) d.findViewById(R.id.tvListHint);
        LinearLayout rows = (LinearLayout) d.findViewById(R.id.llListRows);
        Button close = (Button) d.findViewById(R.id.btnListClose);

        tvTitle.setText(title == null ? "" : title);
        if (hint == null || hint.isEmpty()) {
            tvHint.setVisibility(View.GONE);
        } else {
            tvHint.setText(hint);
            tvHint.setVisibility(View.VISIBLE);
        }

        rows.removeAllViews();
        if (items == null || items.isEmpty()) {
            TextView empty = new TextView(a);
            empty.setText(emptyText == null || emptyText.isEmpty() ? "空" : emptyText);
            empty.setTextColor(0xFF8B94A8);
            empty.setTextSize(13);
            empty.setGravity(Gravity.CENTER);
            empty.setPadding(0, dp(a, 18), 0, dp(a, 18));
            rows.addView(empty);
        } else {
            for (int i = 0; i < items.size(); i++) {
                final int idx = i;
                TextView row = new TextView(a);
                row.setText(items.get(i));
                row.setTextColor(0xFFF6F7FA);
                row.setTextSize(15);
                row.setGravity(Gravity.CENTER_VERTICAL);
                row.setPadding(dp(a, 16), 0, dp(a, 16), 0);
                row.setBackgroundResource(R.drawable.bg_btn);
                row.setClickable(true);
                row.setFocusable(true);
                LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                        LinearLayout.LayoutParams.MATCH_PARENT, dp(a, 48));
                lp.topMargin = i == 0 ? 0 : dp(a, 8);
                row.setLayoutParams(lp);
                row.setOnClickListener(new View.OnClickListener() {
                    public void onClick(View v) {
                        d.dismiss();
                        cb.on(idx);
                    }
                });
                rows.addView(row);
            }
        }

        close.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) { d.dismiss(); }
        });
        showDialog(a, d, false);
    }

    // ==================== 时间/文本工具 ====================

    public static String fmt(int min) {
        if (min < 0) min = 0;
        return String.format(Locale.US, "%02d:%02d", min / 60, min % 60);
    }

    public static String join(java.util.Collection<String> set) {
        StringBuilder sb = new StringBuilder();
        if (set != null) {
            for (String s : set) {
                if (s == null || s.isEmpty()) continue;
                if (sb.length() > 0) sb.append("、");
                sb.append(s);
            }
        }
        return sb.toString();
    }

    public static String dayKey(Calendar c) {
        return new SimpleDateFormat("yyyy-MM-dd", Locale.US).format(c.getTime());
    }

    public static String dayLabel(Calendar c) {
        Calendar now = Calendar.getInstance();
        if (dayKey(c).equals(dayKey(now))) return "今天";
        Calendar t = (Calendar) now.clone();
        t.add(Calendar.DAY_OF_YEAR, 1);
        if (dayKey(c).equals(dayKey(t))) return "明天";
        String[] w = {"周日", "周一", "周二", "周三", "周四", "周五", "周六"};
        return w[c.get(Calendar.DAY_OF_WEEK) - 1] + " "
                + (c.get(Calendar.MONTH) + 1) + "月" + c.get(Calendar.DAY_OF_MONTH) + "日";
    }

    public static String hhmm(long ts) {
        return new SimpleDateFormat("HH:mm", Locale.US).format(new Date(ts));
    }

    public static String dayShort(Calendar c) {
        return (c.get(Calendar.MONTH) + 1) + "/" + c.get(Calendar.DAY_OF_MONTH);
    }

    public static int parseTime(String s, int def) {
        if (s == null) return def;
        try {
            s = s.trim().replace("：", ":").replace(".", ":");
            String[] p = s.split(":");
            if (p.length < 2) return def;
            int h = Integer.parseInt(p[0].trim());
            int m = Integer.parseInt(p[1].trim());
            if (h < 0 || h > 23 || m < 0 || m > 59) return def;
            return h * 60 + m;
        } catch (Throwable t) {
            return def;
        }
    }

    private static int dp(Activity a, int v) {
        return (int) (v * a.getResources().getDisplayMetrics().density + 0.5f);
    }
}
