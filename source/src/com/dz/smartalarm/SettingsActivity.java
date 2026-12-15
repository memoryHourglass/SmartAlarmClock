package com.dz.smartalarm;

import android.app.Activity;
import android.app.AlarmManager;
import android.app.Dialog;
import android.app.NotificationManager;
import android.content.Intent;
import android.graphics.Color;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.os.PowerManager;
import android.provider.Settings;
import android.view.Gravity;
import android.view.View;
import android.widget.Button;
import android.widget.CheckBox;
import android.widget.CompoundButton;
import android.widget.LinearLayout;
import android.widget.Switch;
import android.widget.TextView;
import android.widget.Toast;

import java.util.ArrayList;
import java.util.List;

public class SettingsActivity extends Activity {

    private LinearLayout llPlaces, llGroups, llAlwaysPlaces;
    private CheckBox cbAuto;
    private PullRefreshView svSettings;
    private Prefs prefs;

    @Override
    protected void onCreate(Bundle b) {
        super.onCreate(b);
        setContentView(R.layout.activity_settings);

        prefs = Prefs.get(this);
        llPlaces = (LinearLayout) findViewById(R.id.llPlaces);
        llGroups = (LinearLayout) findViewById(R.id.llGroups);
        llAlwaysPlaces = (LinearLayout) findViewById(R.id.llAlwaysPlaces);
        cbAuto = (CheckBox) findViewById(R.id.cbAuto);
        svSettings = (PullRefreshView) findViewById(R.id.svSettings);
        svSettings.setOnRefreshListener(new PullRefreshView.OnRefreshListener() {
            public void onRefresh() {
                try { Scheduler.refresh(SettingsActivity.this); } catch (Throwable ignored) { }
                bindPerms();
                bindAll();
                svSettings.postDelayed(new Runnable() {
                    public void run() { svSettings.finishRefresh(); }
                }, 450);
            }
        });

        cbAuto.setChecked(prefs.auto());
        cbAuto.setOnCheckedChangeListener(new CompoundButton.OnCheckedChangeListener() {
            public void onCheckedChanged(CompoundButton btn, boolean checked) {
                prefs.setAuto(checked);
                Scheduler.refresh(SettingsActivity.this);
                bindAll();
                Toast.makeText(SettingsActivity.this,
                        checked ? "已开启：按 WiFi 自动判断地点" : "已关闭：只认手动选的地点",
                        Toast.LENGTH_SHORT).show();
            }
        });

        findViewById(R.id.btnAddGroup).setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) { promptAddGroup(); }
        });
        findViewById(R.id.btnAddAlways).setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) { promptNewPlaceFlow(new String[]{""}); }
        });
        findViewById(R.id.btnAddPlace).setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) { promptNewPlaceFlow(null); }
        });

        findViewById(R.id.btnExact).setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) {
                try {
                    Intent i = new Intent(Settings.ACTION_REQUEST_SCHEDULE_EXACT_ALARM);
                    i.setData(Uri.parse("package:" + getPackageName()));
                    startActivity(i);
                } catch (Throwable t) {
                    Toast.makeText(SettingsActivity.this, "这个系统不需要单独授权",
                            Toast.LENGTH_SHORT).show();
                }
            }
        });

        findViewById(R.id.btnBattery).setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) {
                try {
                    Intent i = new Intent(Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS);
                    i.setData(Uri.parse("package:" + getPackageName()));
                    startActivity(i);
                } catch (Throwable t) {
                    try {
                        startActivity(new Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS));
                    } catch (Throwable t2) {
                        Toast.makeText(SettingsActivity.this, "请手动在系统设置里允许后台运行",
                                Toast.LENGTH_SHORT).show();
                    }
                }
            }
        });

        findViewById(R.id.btnFsi).setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) { openFsi(); }
        });
        findViewById(R.id.btnOverlay).setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) { openOverlay(); }
        });
        findViewById(R.id.btnSave).setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) { finish(); }
        });
        findViewById(R.id.btnGuide).setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) {
                Intent i = new Intent(SettingsActivity.this, GuideActivity.class);
                i.putExtra("from_settings", true);
                startActivity(i);
            }
        });

        bindAll();
    }

    @Override
    protected void onResume() {
        super.onResume();
        bindPerms();
        bindAll();
    }

    private void bindAll() {
        if (llGroups == null) return;
        bindGroups();
        bindAlways();
        bindPlaces();
    }

    // ==================== 互斥组 ====================

    private void bindGroups() {
        llGroups.removeAllViews();
        final List<Prefs.Group> list = prefs.groups();
        for (final Prefs.Group g : list) {
            View card = getLayoutInflater().inflate(R.layout.item_group_card, llGroups, false);
            TextView tvName = (TextView) card.findViewById(R.id.tvGroupName);
            TextView tvBadge = (TextView) card.findViewById(R.id.tvGroupBadge);
            TextView tvHint = (TextView) card.findViewById(R.id.tvGroupHint);
            LinearLayout llChips = (LinearLayout) card.findViewById(R.id.llGroupPlaces);
            Button btnAdd = (Button) card.findViewById(R.id.btnGroupAddPlace);
            Button btnRename = (Button) card.findViewById(R.id.btnGroupRename);
            Button btnDelete = (Button) card.findViewById(R.id.btnGroupDelete);

            tvName.setText(g.name);
            tvBadge.setText("互斥组 · 只生效一个");

            List<Prefs.Place> members = prefs.placesInGroup(g.id);
            if (members.isEmpty()) {
                tvHint.setText("组里还没有地点，点「加入地点」把地点或闹钟拉进来");
            } else {
                tvHint.setText("同一组里只会生效一个；和其它组、常驻地点同时生效");
                LinearLayout row = null;
                for (int i = 0; i < members.size(); i++) {
                    final Prefs.Place pl = members.get(i);
                    if (i % 2 == 0) {
                        row = new LinearLayout(this);
                        row.setOrientation(LinearLayout.HORIZONTAL);
                        LinearLayout.LayoutParams rp = new LinearLayout.LayoutParams(
                                LinearLayout.LayoutParams.MATCH_PARENT,
                                LinearLayout.LayoutParams.WRAP_CONTENT);
                        rp.topMargin = dp(10);
                        llChips.addView(row, rp);
                    }
                    Button chip = (Button) getLayoutInflater().inflate(R.layout.item_place_chip, row, false);
                    String txt = pl.name + " " + Util.fmt(pl.min);
                    if (pl.alarms.size() > 1) txt = txt + " +" + (pl.alarms.size() - 1);
                    chip.setText(txt);
                    chip.setOnClickListener(new View.OnClickListener() {
                        public void onClick(View v) { chooseGroupForPlace(pl); }
                    });
                    LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0,
                            LinearLayout.LayoutParams.WRAP_CONTENT, 1f);
                    if (i % 2 == 1) lp.leftMargin = dp(8);
                    row.addView(chip, lp);
                    if (i % 2 == 0 && i == members.size() - 1) {
                        View pad = new View(this);
                        LinearLayout.LayoutParams sp = new LinearLayout.LayoutParams(0, 1, 1f);
                        sp.leftMargin = dp(8);
                        row.addView(pad, sp);
                    }
                }
            }

            btnAdd.setOnClickListener(new View.OnClickListener() {
                public void onClick(View v) { addPlaceToGroup(g); }
            });
            btnRename.setOnClickListener(new View.OnClickListener() {
                public void onClick(View v) { renameGroup(g); }
            });
            btnDelete.setOnClickListener(new View.OnClickListener() {
                public void onClick(View v) { deleteGroup(g); }
            });
            llGroups.addView(card);
        }
    }

    private void promptAddGroup() {
        Util.promptText(this, "新建互斥组", "比如 家里还是公司 / 工作日与周末 / 值班日；同组地点只生效一个", "", false,
                new Util.OnText() {
                    public void on(String name) {
                        if (name == null || name.trim().isEmpty()) return;
                        if (prefs.groupNameTaken(name, null)) {
                            Toast.makeText(SettingsActivity.this, "已经有叫「" + name + "」的互斥组了",
                                    Toast.LENGTH_SHORT).show();
                            return;
                        }
                        Prefs.Group g = prefs.addGroup(name);
                        bindAll();
                        Toast.makeText(SettingsActivity.this,
                                "已新建互斥组「" + g.name + "」，现在加入地点", Toast.LENGTH_SHORT).show();
                        addPlaceToGroup(g);
                    }
                });
    }

    private void renameGroup(final Prefs.Group g) {
        Util.promptText(this, "给互斥组改名", "", g.name, false, new Util.OnText() {
            public void on(String n) {
                if (n == null || n.trim().isEmpty()) return;
                if (!n.equals(g.name) && prefs.groupNameTaken(n, g.id)) {
                    Toast.makeText(SettingsActivity.this, "已经有叫「" + n + "」的互斥组了",
                            Toast.LENGTH_SHORT).show();
                    return;
                }
                prefs.renameGroup(g.id, n);
                bindAll();
            }
        });
    }

    private void deleteGroup(final Prefs.Group g) {
        Util.confirm(this, "删除互斥组「" + g.name + "」？",
                "组里的地点不会删，会全部转为「常驻」（始终生效、可以并存）。如果它们不该同时响，先到地点卡片里改组。",
                "删除组", new Runnable() {
                    public void run() {
                        prefs.removeGroup(g.id);
                        Scheduler.refresh(SettingsActivity.this);
                        bindAll();
                    }
                });
    }

    /** 往互斥组里加地点：可选已有地点，也可以新建地点并选已有闹钟 / 新建闹钟 */
    private void addPlaceToGroup(final Prefs.Group g) {
        final List<Prefs.Place> all = prefs.places();
        final List<Prefs.Place> candidates = new ArrayList<>();
        final List<String> items = new ArrayList<>();
        for (Prefs.Place pl : all) {
            if (g.id.equals(pl.groupId)) continue;
            candidates.add(pl);
            String where = pl.groupId == null || pl.groupId.isEmpty()
                    ? "常驻" : "在「" + prefs.groupName(pl.groupId) + "」";
            items.add(pl.name + "  ·  " + Util.fmt(pl.min) + "  ·  " + where);
        }
        items.add("＋ 新建地点 / 闹钟…");
        Util.chooseList(this, "加入「" + g.name + "」", "选已有地点直接加入，或新建一个地点并选已有闹钟 / 新建闹钟",
                items, "", new Util.OnItem() {
                    public void on(int which) {
                        if (which == candidates.size()) {
                            promptNewPlaceFlow(new String[]{g.id});
                            return;
                        }
                        Prefs.Place pl = candidates.get(which);
                        prefs.setPlaceGroup(pl.id, g.id);
                        Scheduler.refresh(SettingsActivity.this);
                        bindAll();
                        Toast.makeText(SettingsActivity.this,
                                "「" + pl.name + "」已加入互斥组「" + g.name + "」", Toast.LENGTH_SHORT).show();
                    }
                });
    }

    // ==================== 常驻地点 ====================

    private void bindAlways() {
        llAlwaysPlaces.removeAllViews();
        final List<Prefs.Place> always = prefs.alwaysPlaces();
        if (always.isEmpty()) {
            TextView empty = new TextView(this);
            empty.setText("还没有常驻地点。常驻 = 不属于任何互斥组，始终生效、可与其它地点并存。");
            empty.setTextColor(0xFFA6B0C3);
            empty.setTextSize(12);
            empty.setLineSpacing(dp(3), 1f);
            empty.setPadding(dp(4), dp(8), dp(4), dp(8));
            llAlwaysPlaces.addView(empty);
            return;
        }
        View card = getLayoutInflater().inflate(R.layout.item_group_card, llAlwaysPlaces, false);
        TextView tvName = (TextView) card.findViewById(R.id.tvGroupName);
        TextView tvBadge = (TextView) card.findViewById(R.id.tvGroupBadge);
        TextView tvHint = (TextView) card.findViewById(R.id.tvGroupHint);
        LinearLayout llRows = (LinearLayout) card.findViewById(R.id.llGroupPlaces);
        card.findViewById(R.id.btnGroupAddPlace).setVisibility(View.GONE);
        card.findViewById(R.id.btnGroupRename).setVisibility(View.GONE);
        card.findViewById(R.id.btnGroupDelete).setVisibility(View.GONE);
        tvName.setText("常驻地点");
        tvBadge.setText("可并存 · 始终生效");
        tvHint.setText("用下面的开关单独开关；关闭后不再响");

        for (final Prefs.Place pl : always) {
            View row = getLayoutInflater().inflate(R.layout.item_always_row, llRows, false);
            TextView av = (TextView) row.findViewById(R.id.tvAlwaysAvatar);
            TextView name = (TextView) row.findViewById(R.id.tvAlwaysName);
            TextView badge = (TextView) row.findViewById(R.id.tvAlwaysBadge);
            TextView sub = (TextView) row.findViewById(R.id.tvAlwaysSub);
            Switch sw = (Switch) row.findViewById(R.id.swAlways);
            av.setText(pl.name.isEmpty() ? "常" : pl.name.substring(0, 1));
            name.setText(pl.name);
            badge.setText("常驻");
            Prefs.Alarm first = pl.alarms.get(0);
            String s = Util.fmt(first.min);
            if (first.label != null && !first.label.isEmpty()) s += " · " + first.label;
            if (pl.alarms.size() > 1) s += " · 共 " + pl.alarms.size() + " 个";
            sub.setText(s);
            sw.setOnCheckedChangeListener(null);
            sw.setChecked(pl.enabled);
            sw.setOnCheckedChangeListener(new CompoundButton.OnCheckedChangeListener() {
                public void onCheckedChanged(CompoundButton btn, boolean checked) {
                    prefs.setPlaceEnabled(pl.id, checked);
                    Scheduler.refresh(SettingsActivity.this);
                    bindAll();
                }
            });
            llRows.addView(row);
        }
        llAlwaysPlaces.addView(card);
    }

    // ==================== 地点卡片 ====================

    private void bindPlaces() {
        llPlaces.removeAllViews();
        final List<Prefs.Place> list = prefs.places();
        final String curSsid = WifiHelper.ssid(this);
        final List<Prefs.Place> active = Scheduler.activePlaces(this);

        for (final Prefs.Place pl : list) {
            final View card = getLayoutInflater().inflate(R.layout.item_place_card, llPlaces, false);
            final boolean isActive = inList(active, pl.id);
            final boolean isDefault = pl.id.equals(prefs.defaultPlaceId());
            card.setBackgroundResource(isActive ? R.drawable.bg_card_selected : R.drawable.bg_card);

            TextView tvAvatar = (TextView) card.findViewById(R.id.tvPlaceAvatar);
            TextView tvName = (TextView) card.findViewById(R.id.tvPlaceName);
            TextView tvBadge = (TextView) card.findViewById(R.id.tvDefaultBadge);
            TextView tvGroup = (TextView) card.findViewById(R.id.tvPlaceGroup);
            LinearLayout llAlarms = (LinearLayout) card.findViewById(R.id.llPlaceAlarms);
            Button btnAddAlarm = (Button) card.findViewById(R.id.btnAddAlarm);
            View rowWifi = card.findViewById(R.id.rowWifi);
            TextView tvSsid = (TextView) card.findViewById(R.id.tvPlaceSsid);
            Button btnDefault = (Button) card.findViewById(R.id.btnPlaceDefault);
            Button btnDelete = (Button) card.findViewById(R.id.btnPlaceDelete);

            tvAvatar.setText(pl.name.isEmpty() ? "地" : pl.name.substring(0, 1));
            tvName.setText(pl.name);

            boolean inGroup = pl.groupId != null && !pl.groupId.isEmpty();
            tvGroup.setText((inGroup ? prefs.groupName(pl.groupId) : "常驻") + " ›");
            if (!inGroup) tvGroup.setTextColor(0xFFA6B0C3);

            if (!isDefault && !isActive) {
                tvBadge.setVisibility(View.GONE);
            } else {
                tvBadge.setVisibility(View.VISIBLE);
                if (isDefault && isActive) tvBadge.setText("默认 · 当前");
                else if (isActive) tvBadge.setText("当前生效");
                else tvBadge.setText("默认");
            }

            // 多个闹钟
            llAlarms.removeAllViews();
            for (int i = 0; i < pl.alarms.size(); i++) {
                final Prefs.Alarm a = pl.alarms.get(i);
                View row = getLayoutInflater().inflate(R.layout.item_alarm_row, llAlarms, false);
                TextView tvTime = (TextView) row.findViewById(R.id.tvAlarmTime);
                TextView tvLabel = (TextView) row.findViewById(R.id.tvAlarmLabel);
                TextView btnDel = (TextView) row.findViewById(R.id.btnAlarmDel);

                tvTime.setText(Util.fmt(a.min));
                boolean hasLabel = a.label != null && !a.label.trim().isEmpty();
                if (hasLabel) {
                    tvLabel.setText(a.label.trim());
                    tvLabel.setTextColor(0xFFA6B0C3);
                } else {
                    tvLabel.setText("无提醒文字 · 点这里编辑");
                    tvLabel.setTextColor(0xFF7C8699);
                }

                row.setOnClickListener(new View.OnClickListener() {
                    public void onClick(View v) { editAlarm(pl, a); }
                });
                if (pl.alarms.size() <= 1) {
                    btnDel.setVisibility(View.GONE);
                } else {
                    btnDel.setVisibility(View.VISIBLE);
                    btnDel.setOnClickListener(new View.OnClickListener() {
                        public void onClick(View v) {
                            if (prefs.removeAlarm(pl.id, a.id)) {
                                Scheduler.refresh(SettingsActivity.this);
                                bindAll();
                                Toast.makeText(SettingsActivity.this,
                                        "已删除 " + Util.fmt(a.min) + " 的闹钟", Toast.LENGTH_SHORT).show();
                            }
                        }
                    });
                }
                llAlarms.addView(row);
            }

            btnAddAlarm.setOnClickListener(new View.OnClickListener() {
                public void onClick(View v) { chooseAlarmSource(pl, false); }
            });

            // WiFi 名单摘要
            StringBuilder sb = new StringBuilder();
            if (pl.ssids.isEmpty()) {
                sb.append("未设置");
            } else {
                List<String> arr = new ArrayList<>(pl.ssids);
                if (arr.size() == 1) sb.append(arr.get(0));
                else sb.append(arr.get(0)).append(" 等 ").append(arr.size()).append(" 个");
            }
            if (curSsid != null) {
                for (String s : pl.ssids) {
                    if (WifiHelper.match(curSsid, s)) {
                        sb.append(" · 当前命中");
                        break;
                    }
                }
            }
            tvSsid.setText(sb.toString());

            tvName.setOnClickListener(new View.OnClickListener() {
                public void onClick(View v) { rename(pl); }
            });
            tvGroup.setOnClickListener(new View.OnClickListener() {
                public void onClick(View v) { chooseGroupForPlace(pl); }
            });
            rowWifi.setOnClickListener(new View.OnClickListener() {
                public void onClick(View v) { showWifiManager(pl); }
            });
            btnDefault.setText(isDefault ? "默认地点 ✓" : "设为默认");
            btnDefault.setOnClickListener(new View.OnClickListener() {
                public void onClick(View v) {
                    prefs.setDefaultPlaceId(pl.id);
                    Scheduler.refresh(SettingsActivity.this);
                    bindAll();
                    Toast.makeText(SettingsActivity.this,
                            "没认出 WiFi 时按「" + pl.name + "」算", Toast.LENGTH_SHORT).show();
                }
            });

            if (list.size() <= 1) {
                btnDelete.setVisibility(View.GONE);
            } else {
                btnDelete.setOnClickListener(new View.OnClickListener() {
                    public void onClick(View v) { confirmDelete(pl); }
                });
            }

            llPlaces.addView(card);
        }
    }

    private boolean inList(List<Prefs.Place> list, String id) {
        for (Prefs.Place pl : list) {
            if (pl.id.equals(id)) return true;
        }
        return false;
    }

    /** 给某个地点换互斥组 / 改为常驻 / 新建互斥组 */
    private void chooseGroupForPlace(final Prefs.Place pl) {
        final List<Prefs.Group> gs = prefs.groups();
        final List<String> items = new ArrayList<>();
        items.add("常驻（始终生效，不参与互斥）");
        for (Prefs.Group g : gs) items.add("互斥组：" + g.name);
        items.add("＋ 新建互斥组…");
        final int idxAlways = 0;
        final int idxGroupStart = 1;
        final int idxNew = 1 + gs.size();

        Util.chooseList(this, "「" + pl.name + "」属于哪里？",
                "互斥组内只生效一个；常驻地点始终生效，可与其它地点并存",
                items, "", new Util.OnItem() {
                    public void on(int which) {
                        if (which == idxAlways) {
                            prefs.setPlaceGroup(pl.id, "");
                            Scheduler.refresh(SettingsActivity.this);
                            bindAll();
                            Toast.makeText(SettingsActivity.this,
                                    "「" + pl.name + "」已改为常驻，始终生效", Toast.LENGTH_SHORT).show();
                        } else if (which == idxNew) {
                            Util.promptText(SettingsActivity.this, "新建互斥组",
                                    "输入组名，创建后「" + pl.name + "」会自动加入", "", false,
                                    new Util.OnText() {
                                        public void on(String name) {
                                            if (name == null || name.trim().isEmpty()) return;
                                            if (prefs.groupNameTaken(name, null)) {
                                                Toast.makeText(SettingsActivity.this,
                                                        "已经有叫「" + name + "」的互斥组了", Toast.LENGTH_SHORT).show();
                                                return;
                                            }
                                            Prefs.Group g = prefs.addGroup(name);
                                            prefs.setPlaceGroup(pl.id, g.id);
                                            Scheduler.refresh(SettingsActivity.this);
                                            bindAll();
                                        }
                                    });
                        } else {
                            Prefs.Group g = gs.get(which - idxGroupStart);
                            prefs.setPlaceGroup(pl.id, g.id);
                            Scheduler.refresh(SettingsActivity.this);
                            bindAll();
                            Toast.makeText(SettingsActivity.this,
                                    "「" + pl.name + "」已加入互斥组「" + g.name + "」", Toast.LENGTH_SHORT).show();
                        }
                    }
                });
    }

    // ==================== 给地点选闹钟：新建 / 复制已有 ====================

    /**
     * 选闹钟来源：新建（滚轮 + 提醒文字），或直接复制已建好的闹钟。
     * replaceFirst=true 用于刚新建的地点：它自带一个默认闹钟，选中的来源会替换它而不是多出一条。
     */
    private void chooseAlarmSource(final Prefs.Place pl, final boolean replaceFirst) {
        final List<Prefs.Place> ps = prefs.places();
        final List<String> items = new ArrayList<>();
        final List<Object[]> refs = new ArrayList<>();
        items.add("＋ 新建闹钟（滚动选时间）");
        refs.add(null);
        for (Prefs.Place src : ps) {
            for (Prefs.Alarm a : src.alarms) {
                String t = Util.fmt(a.min);
                if (a.label != null && !a.label.trim().isEmpty()) t += "  " + a.label.trim();
                t += "  ·  " + src.name;
                items.add(t);
                refs.add(new Object[]{src.id, a.id, a.min, a.label});
            }
        }
        Util.chooseList(this, "给「" + pl.name + "」加闹钟",
                "可以新建一个，也可以直接复制一个已建好的闹钟（复制后仍能单独修改）",
                items, "", new Util.OnItem() {
                    public void on(int which) {
                        if (which == 0) {
                            int def = replaceFirst ? pl.min
                                    : (pl.alarms.isEmpty() ? 7 * 60 : pl.alarms.get(pl.alarms.size() - 1).min);
                            Util.pickTime(SettingsActivity.this, pl.name + " · 闹钟时间", def,
                                    new Util.OnTime() {
                                        public void on(final int min) {
                                            Util.promptText(SettingsActivity.this, "提醒文字（可留空）",
                                                    "响铃时显示，比如 起床 / 开会 / 吃药 / 带伞", "", true,
                                                    new Util.OnText() {
                                                        public void on(String text) {
                                                            applyAlarmChoice(pl, replaceFirst, min, text, "新建");
                                                        }
                                                    });
                                        }
                                    });
                        } else {
                            Object[] r = refs.get(which);
                            int min = (Integer) r[2];
                            String label = r[3] == null ? "" : (String) r[3];
                            applyAlarmChoice(pl, replaceFirst, min, label, "复制");
                        }
                    }
                });
    }

    private void applyAlarmChoice(Prefs.Place pl, boolean replaceFirst, int min, String label, String verb) {
        if (replaceFirst) {
            // 刚创建的地点自带一个默认闹钟，用选中的内容替换它
            Prefs.Place fresh = prefs.place(pl.id);
            String aid = fresh.alarms.get(0).id;
            prefs.updateAlarm(pl.id, aid, min, label);
        } else {
            prefs.addAlarm(pl.id, min, label);
        }
        Scheduler.refresh(this);
        bindAll();
        Toast.makeText(this, "已" + verb + " " + Util.fmt(min)
                + (label == null || label.isEmpty() ? "" : " · " + label), Toast.LENGTH_SHORT).show();
    }

    private void editAlarm(final Prefs.Place pl, final Prefs.Alarm a) {
        Util.pickTime(this, "修改闹钟 · " + pl.name, a.min, new Util.OnTime() {
            public void on(final int min) {
                Util.promptText(SettingsActivity.this, "提醒文字（可留空）",
                        "响铃时显示，比如 起床 / 开会 / 吃药 / 带伞", a.label, true, new Util.OnText() {
                            public void on(String text) {
                                prefs.updateAlarm(pl.id, a.id, min, text);
                                Scheduler.refresh(SettingsActivity.this);
                                bindAll();
                                Toast.makeText(SettingsActivity.this,
                                        "已改为 " + Util.fmt(min) + (text.isEmpty() ? "" : " · " + text),
                                        Toast.LENGTH_SHORT).show();
                            }
                        });
            }
        });
    }

    // ==================== 新建地点流程 ====================

    /** groupHolder 非空时直接指定互斥组（"" 表示常驻）；null 时让用户选组 */
    private void promptNewPlaceFlow(final String[] groupHolder) {
        Util.promptText(this, "新增地点", "给这个地点起个标签名，如 家 / 公司 / 学校 / 父母家 / 出差酒店",
                "", false, new Util.OnText() {
                    public void on(String name) {
                        if (name == null || name.trim().isEmpty()) return;
                        if (prefs.nameTaken(name, null)) {
                            Toast.makeText(SettingsActivity.this, "已经有叫「" + name + "」的地点了",
                                    Toast.LENGTH_SHORT).show();
                            return;
                        }
                        if (groupHolder != null) {
                            afterNameCreate(name, groupHolder[0]);
                        } else {
                            chooseZoneForNewPlace(name);
                        }
                    }
                });
    }

    private void chooseZoneForNewPlace(final String name) {
        final List<Prefs.Group> gs = prefs.groups();
        final List<String> items = new ArrayList<>();
        for (Prefs.Group g : gs) items.add("互斥组：" + g.name + "（同组只生效一个）");
        items.add("常驻（始终生效，可与其它并存）");
        items.add("＋ 新建互斥组…");
        final int newIdx = gs.size() + 1;
        Util.chooseList(this, "「" + name + "」放到哪里？",
                "互斥组内只生效一个；常驻始终生效，可以和别的闹钟并存",
                items, "", new Util.OnItem() {
                    public void on(int which) {
                        if (which == newIdx) {
                            Util.promptText(SettingsActivity.this, "新建互斥组（可选）",
                                    "留空就直接建成常驻；填组名就把「" + name + "」放进这个新组", "", true,
                                    new Util.OnText() {
                                        public void on(String gname) {
                                            String gid = "";
                                            if (gname != null && !gname.trim().isEmpty()) {
                                                if (prefs.groupNameTaken(gname, null)) {
                                                    Toast.makeText(SettingsActivity.this,
                                                            "已经有叫「" + gname + "」的互斥组了", Toast.LENGTH_SHORT).show();
                                                    return;
                                                }
                                                gid = prefs.addGroup(gname).id;
                                            }
                                            afterNameCreate(name, gid);
                                        }
                                    });
                        } else if (which < gs.size()) {
                            afterNameCreate(name, gs.get(which).id);
                        } else {
                            afterNameCreate(name, "");
                        }
                    }
                });
    }

    private void afterNameCreate(final String name, String groupId) {
        final Prefs.Place pl = prefs.addPlace(name, 7 * 60, groupId == null ? "" : groupId);
        Scheduler.refresh(this);
        bindAll();
        // 新建地点后立刻选闹钟：新建或复制已有
        chooseAlarmSource(pl, true);
    }

    // ==================== WiFi 名单管理 ====================

    private void showWifiManager(final Prefs.Place pl) {
        final Dialog d = new Dialog(this, R.style.AppDialog);
        d.setContentView(R.layout.dialog_list);
        TextView tvTitle = (TextView) d.findViewById(R.id.tvListTitle);
        final TextView tvHint = (TextView) d.findViewById(R.id.tvListHint);
        final LinearLayout rows = (LinearLayout) d.findViewById(R.id.llListRows);
        final LinearLayout extra = (LinearLayout) d.findViewById(R.id.llListExtra);
        Button close = (Button) d.findViewById(R.id.btnListClose);

        tvTitle.setText("WiFi 名单 · " + pl.name);
        renderWifiRows(d, rows, extra, tvHint, pl.id);
        close.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) { d.dismiss(); }
        });
        Util.showDialog(this, d, false);
    }

    private void renderWifiRows(final Dialog d, final LinearLayout rows, final LinearLayout extra,
                                final TextView tvHint, final String placeId) {
        rows.removeAllViews();
        extra.removeAllViews();
        final Prefs.Place cur = prefs.place(placeId);
        List<String> names = new ArrayList<>(cur.ssids);
        tvHint.setText("连上名单里的任意一个 WiFi 都算「" + cur.name
                + "」。带 2 / 3 / -5G 这类后缀的会自动归成同一组；名字完全不同的就逐个加进来。");

        if (names.isEmpty()) {
            TextView empty = new TextView(this);
            empty.setText("还没有 WiFi 名单，点下面按钮加一个");
            empty.setTextColor(0xFFA6B0C3);
            empty.setTextSize(13);
            empty.setGravity(Gravity.CENTER);
            empty.setPadding(0, dp(16), 0, dp(16));
            rows.addView(empty);
        } else {
            for (int i = 0; i < names.size(); i++) {
                final String ssid = names.get(i);
                LinearLayout row = new LinearLayout(this);
                row.setOrientation(LinearLayout.HORIZONTAL);
                row.setGravity(Gravity.CENTER_VERTICAL);
                row.setBackgroundResource(R.drawable.bg_chip);
                row.setPadding(dp(14), 0, dp(4), 0);
                LinearLayout.LayoutParams rp = new LinearLayout.LayoutParams(
                        LinearLayout.LayoutParams.MATCH_PARENT, dp(46));
                rp.topMargin = i == 0 ? 0 : dp(8);
                row.setLayoutParams(rp);

                TextView tv = new TextView(this);
                tv.setText(ssid);
                tv.setTextColor(0xFFF6F7FA);
                tv.setTextSize(14);
                tv.setSingleLine(true);
                tv.setEllipsize(android.text.TextUtils.TruncateAt.END);
                LinearLayout.LayoutParams tp = new LinearLayout.LayoutParams(0,
                        LinearLayout.LayoutParams.WRAP_CONTENT, 1f);
                row.addView(tv, tp);

                TextView del = new TextView(this);
                del.setText("✕");
                del.setTextColor(0xFFFF8A8A);
                del.setTextSize(14);
                del.setGravity(Gravity.CENTER);
                del.setClickable(true);
                del.setFocusable(true);
                LinearLayout.LayoutParams dlp = new LinearLayout.LayoutParams(dp(40), dp(40));
                row.addView(del, dlp);
                del.setOnClickListener(new View.OnClickListener() {
                    public void onClick(View v) {
                        prefs.removeSsidFromPlace(placeId, ssid);
                        Scheduler.refresh(SettingsActivity.this);
                        bindAll();
                        renderWifiRows(d, rows, extra, tvHint, placeId);
                    }
                });
                rows.addView(row);
            }

            TextView clear = new TextView(this);
            clear.setText("清空全部 WiFi 名单");
            clear.setTextColor(0xFFFF9A9A);
            clear.setTextSize(12);
            clear.setGravity(Gravity.CENTER);
            clear.setClickable(true);
            clear.setFocusable(true);
            clear.setPadding(0, dp(12), 0, dp(4));
            rows.addView(clear);
            clear.setOnClickListener(new View.OnClickListener() {
                public void onClick(View v) {
                    Util.confirm(SettingsActivity.this, "清空「" + cur.name + "」的 WiFi 名单？",
                            "清空后 App 不再靠 WiFi 认出这个地点（其它地点不受影响）。",
                            "清空", new Runnable() {
                                public void run() {
                                    prefs.clearPlaceSsids(placeId);
                                    Scheduler.refresh(SettingsActivity.this);
                                    bindAll();
                                    renderWifiRows(d, rows, extra, tvHint, placeId);
                                }
                            });
                }
            });
        }

        // 底部两个添加按钮
        Button addCur = mkSmallBtn("＋ 加当前 WiFi");
        Button addManual = mkSmallBtn("＋ 手动添加");
        extra.addView(addCur, smallLp(0));
        extra.addView(addManual, smallLp(dp(8)));
        addCur.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) {
                String s = WifiHelper.ssid(SettingsActivity.this);
                if (s == null) {
                    Toast.makeText(SettingsActivity.this, "现在没连上 WiFi，或缺少定位权限",
                            Toast.LENGTH_SHORT).show();
                    return;
                }
                prefs.addSsidToPlace(placeId, s);
                Scheduler.refresh(SettingsActivity.this);
                bindAll();
                renderWifiRows(d, rows, extra, tvHint, placeId);
            }
        });
        addManual.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) {
                Util.promptText(SettingsActivity.this, "手动添加 WiFi 名称 · " + cur.name,
                        "照着手机 WiFi 列表里的名字填，一个地点可以加多个不同名字的 WiFi",
                        "", false, new Util.OnText() {
                            public void on(String text) {
                                prefs.addSsidToPlace(placeId, text);
                                Scheduler.refresh(SettingsActivity.this);
                                bindAll();
                                renderWifiRows(d, rows, extra, tvHint, placeId);
                            }
                        });
            }
        });
    }

    private Button mkSmallBtn(String text) {
        Button b = new Button(this);
        b.setText(text);
        b.setTextSize(12);
        b.setTextColor(0xFFF6F7FA);
        b.setAllCaps(false);
        b.setBackgroundResource(R.drawable.bg_btn);
        b.setMinHeight(0);
        b.setPadding(dp(4), 0, dp(4), 0);
        return b;
    }

    private LinearLayout.LayoutParams smallLp(int leftMargin) {
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0, dp(42), 1f);
        lp.leftMargin = leftMargin;
        return lp;
    }

    private void rename(final Prefs.Place pl) {
        Util.promptText(this, "给这个地点改个名", "", pl.name, false, new Util.OnText() {
            public void on(String n) {
                if (n == null || n.trim().isEmpty()) return;
                if (!n.equals(pl.name) && prefs.nameTaken(n, pl.id)) {
                    Toast.makeText(SettingsActivity.this, "已经有叫「" + n + "」的地点了",
                            Toast.LENGTH_SHORT).show();
                    return;
                }
                prefs.renamePlace(pl.id, n);
                Scheduler.refresh(SettingsActivity.this);
                bindAll();
            }
        });
    }

    private void confirmDelete(final Prefs.Place pl) {
        Util.confirm(this, "删除地点「" + pl.name + "」？",
                "它的全部闹钟、提醒文字和 WiFi 名单会一起删掉，不可恢复。",
                "删除", new Runnable() {
                    public void run() {
                        prefs.removePlace(pl.id);
                        Scheduler.refresh(SettingsActivity.this);
                        bindAll();
                        Toast.makeText(SettingsActivity.this, "已删除「" + pl.name + "」",
                                Toast.LENGTH_SHORT).show();
                    }
                });
    }

    private int dp(int v) {
        return (int) (v * getResources().getDisplayMetrics().density + 0.5f);
    }

    // ==================== 权限区 ====================

    private void bindPerms() {
        boolean exact = true;
        if (Build.VERSION.SDK_INT >= 31) {
            try {
                AlarmManager am = (AlarmManager) getSystemService(ALARM_SERVICE);
                exact = am == null || am.canScheduleExactAlarms();
            } catch (Throwable ignored) { }
        }
        boolean battery = true;
        if (Build.VERSION.SDK_INT >= 23) {
            try {
                PowerManager pm = (PowerManager) getSystemService(POWER_SERVICE);
                battery = pm != null && pm.isIgnoringBatteryOptimizations(getPackageName());
            } catch (Throwable ignored) { }
        }
        boolean fsi = true;
        if (Build.VERSION.SDK_INT >= 34) {
            try {
                NotificationManager nm = (NotificationManager) getSystemService(NOTIFICATION_SERVICE);
                fsi = nm != null && nm.canUseFullScreenIntent();
            } catch (Throwable ignored) { }
        }
        boolean ov = true;
        try {
            if (Build.VERSION.SDK_INT >= 23) ov = Settings.canDrawOverlays(this);
        } catch (Throwable ignored) { }

        Button btnExact = (Button) findViewById(R.id.btnExact);
        Button btnBattery = (Button) findViewById(R.id.btnBattery);
        Button btnFsi = (Button) findViewById(R.id.btnFsi);
        Button btnOverlay = (Button) findViewById(R.id.btnOverlay);
        btnExact.setText("精确闹钟：" + (exact ? "已开启 ✓" : "未开启 · 点此允许"));
        btnBattery.setText("后台运行：" + (battery ? "已开启 ✓" : "未开启 · 点此允许"));
        btnFsi.setText("① 全屏通知：" + (fsi ? "已开启 ✓" : "未开启 · 点此允许"));
        btnOverlay.setText("② 悬浮窗 / 显示在上层：" + (ov ? "已开启 ✓" : "未开启 · 点此允许"));

        String last;
        String rp = Prefs.get(this).ringPath();
        if ("activity".equals(rp)) last = "上次响铃：直接弹出了界面 ✓";
        else if ("overlay".equals(rp)) last = "上次响铃：用悬浮窗兜底显示了 ✓";
        else if ("none".equals(rp)) last = "上次响铃：只弹了通知 ✗ 上面两项都要开";
        else last = "上次响铃：还没响过，点主页「响铃自检」试一次";

        TextView tv = (TextView) findViewById(R.id.tvPerm);
        tv.setText("全屏通知：" + (fsi ? "已允许" : "未允许")
                + "　悬浮窗：" + (ov ? "已允许" : "未允许")
                + "\n" + last
                + "\n精确闹钟：" + (exact ? "已允许" : "未允许")
                + "　后台运行：" + (battery ? "已允许" : "未允许"));
    }

    private void openFsi() {
        try {
            if (Build.VERSION.SDK_INT >= 34) {
                Intent i = new Intent(Settings.ACTION_MANAGE_APP_USE_FULL_SCREEN_INTENT,
                        Uri.parse("package:" + getPackageName()));
                startActivity(i);
            } else {
                Intent i = new Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS);
                i.putExtra(Settings.EXTRA_APP_PACKAGE, getPackageName());
                startActivity(i);
            }
        } catch (Throwable t) {
            Toast.makeText(this, "这台手机没有这个开关，跳过即可", Toast.LENGTH_SHORT).show();
        }
    }

    private void openOverlay() {
        try {
            Intent i = new Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION,
                    Uri.parse("package:" + getPackageName()));
            startActivity(i);
        } catch (Throwable t) {
            Toast.makeText(this, "请在系统设置里搜索「悬浮窗」或「显示在其他应用上层」", Toast.LENGTH_LONG).show();
        }
    }
}
