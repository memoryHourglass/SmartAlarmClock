package com.dz.smartalarm;

import android.app.Activity;
import android.content.Intent;
import android.os.Bundle;
import android.view.View;
import android.widget.Button;
import android.widget.TextView;

import java.util.Locale;

/** 首次启动的使用引导：4 步，讲清原理、认领 WiFi、加闹钟/互斥组、权限自检 */
public class GuideActivity extends Activity {

    private static final int[] DOT_IDS = {R.id.dot0, R.id.dot1, R.id.dot2, R.id.dot3};

    // {标题, 正文, 小提示, 操作按钮文字（空串表示没有按钮）}
    private static final String[][] STEPS = {
            {
                    "它怎么决定下一次几点响",
                    "连上 WiFi → 认出地点 → 每个互斥组只生效一个地点 → 生效地点的闹钟按时间响。\n\n"
                            + "休息日不响；平时不用每天手动开关，到点前会自动按当前 WiFi 判断。",
                    "提示：它直接向系统登记闹钟，锁屏、杀后台也能响；建议关掉系统自带的同一时间闹钟，避免重复响。",
                    ""
            },
            {
                    "先让它认识你的 WiFi",
                    "到家、公司、学校等常去的地点连上 WiFi，回主页点橙色卡片里的「记住当前 WiFi 是哪里」，选好地点即可。\n\n"
                            + "同一地点的多个 WiFi（如 HomeWiFi2、HomeWiFi3、HomeWiFi-5G）会自动算作同一个地点；也能在设置里手动增减。",
                    "提示：读取 WiFi 名称需要允许「位置信息」权限。",
                    "去主页认领当前 WiFi"
            },
            {
                    "按你的作息加地点和闹钟",
                    "在设置页可以：\n"
                            + "· 自定义任意地点，每个地点设多个闹钟和提醒文字\n"
                            + "· 把地点放进互斥组（同组只生效一个）或设为常驻（始终生效）\n"
                            + "· 添加闹钟时直接复制已建好的闹钟，不用重复设置",
                    "提示：已备好「地点切换」互斥组和两个示例地点（家 07:00 / 公司 08:00），名字、时间、分组都可以改或删。",
                    "打开设置页"
            },
            {
                    "把权限开齐，响铃才能弹出界面",
                    "到设置页「权限与保活」按顺序开启：\n"
                            + "① 全屏通知　② 显示在其他应用上层\n"
                            + "③ 电池优化设为不限制　④ 允许精确闹钟\n\n"
                            + "开好后回主页点「响铃自检（10 秒后响）」，锁屏也能弹出关闭界面就稳了。",
                    "提示：设置页底部会显示权限状态和上次响铃走的路径。",
                    "去检查权限"
            }
    };

    private int step = 0;
    private boolean fromSettings;
    private TextView tvTag, tvNum, tvTitle, tvBody, tvTip;
    private Button btnPrev, btnNext, btnAction;

    @Override
    protected void onCreate(Bundle b) {
        super.onCreate(b);
        setContentView(R.layout.activity_guide);
        fromSettings = getIntent().getBooleanExtra("from_settings", false);
        Prefs.get(this).setGuideDone(true);

        tvTag = (TextView) findViewById(R.id.tvGuideTag);
        tvNum = (TextView) findViewById(R.id.tvGuideNum);
        tvTitle = (TextView) findViewById(R.id.tvGuideTitle);
        tvBody = (TextView) findViewById(R.id.tvGuideBody);
        tvTip = (TextView) findViewById(R.id.tvGuideTip);
        btnPrev = (Button) findViewById(R.id.btnGuidePrev);
        btnNext = (Button) findViewById(R.id.btnGuideNext);
        btnAction = (Button) findViewById(R.id.btnGuideAction);

        findViewById(R.id.btnGuideSkip).setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) { finish(); }
        });
        btnPrev.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) {
                if (step > 0) {
                    step--;
                    render();
                }
            }
        });
        btnNext.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) {
                if (step < STEPS.length - 1) {
                    step++;
                    render();
                } else {
                    finish();
                }
            }
        });
        btnAction.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) { handleAction(); }
        });

        render();
    }

    private void render() {
        String[] s = STEPS[step];
        tvTag.setText("第 " + (step + 1) + " 步 / 共 " + STEPS.length + " 步");
        tvNum.setText(String.format(Locale.US, "%02d", step + 1));
        tvTitle.setText(s[0]);
        tvBody.setText(s[1]);
        tvTip.setText(s[2]);
        tvTip.setVisibility(s[2].isEmpty() ? View.GONE : View.VISIBLE);

        for (int i = 0; i < DOT_IDS.length; i++) {
            View dot = findViewById(DOT_IDS[i]);
            if (dot != null) {
                dot.setBackgroundColor(i <= step ? 0xFFFF7A45 : 0xFF232A37);
            }
        }

        btnPrev.setVisibility(step == 0 ? View.INVISIBLE : View.VISIBLE);
        btnNext.setText(step == STEPS.length - 1 ? "完成" : "下一步");

        if (s[3] == null || s[3].isEmpty()) {
            btnAction.setVisibility(View.GONE);
        } else {
            btnAction.setVisibility(View.VISIBLE);
            btnAction.setText(s[3]);
        }
    }

    private void handleAction() {
        if (step == 1) {
            // 去主页认领 WiFi
            Intent i = new Intent(this, MainActivity.class);
            i.addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP | Intent.FLAG_ACTIVITY_SINGLE_TOP);
            startActivity(i);
            finish();
        } else if (step == 2 || step == 3) {
            // 去设置页
            if (fromSettings) {
                finish();
            } else {
                startActivity(new Intent(this, SettingsActivity.class));
                finish();
            }
        }
    }
}
