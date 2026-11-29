package com.github.rayjeah.extradim;

import android.app.Activity;
import android.os.Bundle;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.Button;
import android.widget.CompoundButton;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.SeekBar;
import android.widget.Switch;
import android.widget.TextView;
import android.widget.Toast;

/** 手动开关 / 强度调节界面，磁贴之外也可以从这里操作。 */
public class MainActivity extends Activity {

    private Switch powerSwitch;
    private Switch persistSwitch;
    private SeekBar levelBar;
    private TextView levelText;
    private TextView statusText;
    private Button grantButton;
    private Button syncButton;

    private boolean syncing;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(buildUi());
    }

    @Override
    protected void onResume() {
        super.onResume();
        syncFromSettings();
    }

    private int dp(float value) {
        return Math.round(value * getResources().getDisplayMetrics().density);
    }

    private View buildUi() {
        ScrollView scroll = new ScrollView(this);
        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        int pad = dp(24);
        root.setPadding(pad, pad, pad, pad);
        scroll.addView(root, new ViewGroup.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));

        TextView title = new TextView(this);
        title.setText("极暗模式");
        title.setTextSize(24f);
        root.addView(title);

        TextView desc = new TextView(this);
        desc.setText("调用系统原生的极暗模式（Extra dim / Reduce bright colors）。"
                + "下拉控制中心，把“极暗模式”磁贴拖进快捷面板即可一键切换。");
        desc.setTextSize(14f);
        desc.setPadding(0, dp(12), 0, dp(20));
        root.addView(desc);

        powerSwitch = new Switch(this);
        powerSwitch.setText("开启极暗模式");
        powerSwitch.setTextSize(16f);
        powerSwitch.setPadding(0, dp(8), 0, dp(8));
        powerSwitch.setOnCheckedChangeListener(new CompoundButton.OnCheckedChangeListener() {
            @Override
            public void onCheckedChanged(CompoundButton buttonView, boolean isChecked) {
                if (syncing) {
                    return;
                }
                apply(new Runnable() {
                    @Override
                    public void run() {
                        if (isChecked) {
                            ExtraDim.ensureLevel(MainActivity.this);
                        }
                        ExtraDim.setOn(MainActivity.this, isChecked);
                    }
                });
            }
        });
        root.addView(powerSwitch);

        levelText = new TextView(this);
        levelText.setTextSize(16f);
        levelText.setPadding(0, dp(20), 0, dp(4));
        root.addView(levelText);

        levelBar = new SeekBar(this);
        levelBar.setMax(100);
        levelBar.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
            @Override
            public void onProgressChanged(SeekBar seekBar, int progress, boolean fromUser) {
                levelText.setText("强度：" + progress + "%");
                if (!fromUser || syncing) {
                    return;
                }
                final int value = progress;
                apply(new Runnable() {
                    @Override
                    public void run() {
                        ExtraDim.setLevel(MainActivity.this, value);
                    }
                });
            }

            @Override
            public void onStartTrackingTouch(SeekBar seekBar) {
            }

            @Override
            public void onStopTrackingTouch(SeekBar seekBar) {
            }
        });
        root.addView(levelBar);

        persistSwitch = new Switch(this);
        persistSwitch.setText("重启后保持");
        persistSwitch.setTextSize(16f);
        persistSwitch.setPadding(0, dp(20), 0, dp(8));
        persistSwitch.setOnCheckedChangeListener(new CompoundButton.OnCheckedChangeListener() {
            @Override
            public void onCheckedChanged(CompoundButton buttonView, final boolean isChecked) {
                if (syncing) {
                    return;
                }
                apply(new Runnable() {
                    @Override
                    public void run() {
                        ExtraDim.setPersist(MainActivity.this, isChecked);
                    }
                });
            }
        });
        root.addView(persistSwitch);

        statusText = new TextView(this);
        statusText.setTextSize(13f);
        statusText.setPadding(0, dp(24), 0, dp(8));
        root.addView(statusText);

        grantButton = new Button(this);
        grantButton.setText("用 Root 授予权限");
        grantButton.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                boolean ok = ExtraDim.grantViaRoot(MainActivity.this);
                Toast.makeText(MainActivity.this,
                        ok ? "已获得权限" : "授权失败，请在 Root 管理器中允许本应用",
                        Toast.LENGTH_LONG).show();
                syncFromSettings();
            }
        });
        LinearLayout.LayoutParams grantParams = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        grantParams.gravity = Gravity.START;
        root.addView(grantButton, grantParams);

        syncButton = new Button(this);
        syncButton.setText("从系统同步真实状态（需 Root）");
        syncButton.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                boolean ok = ExtraDim.syncFromSystem(MainActivity.this);
                Toast.makeText(MainActivity.this,
                        ok ? "已与系统状态同步" : "同步失败：未授予 Root 或 su 不可用",
                        Toast.LENGTH_LONG).show();
                syncFromSettings();
            }
        });
        LinearLayout.LayoutParams syncParams = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        syncParams.gravity = Gravity.START;
        syncParams.topMargin = dp(8);
        root.addView(syncButton, syncParams);

        return scroll;
    }

    private void apply(Runnable action) {
        try {
            action.run();
        } catch (Throwable t) {
            Toast.makeText(this, "操作失败：" + t.getClass().getSimpleName(), Toast.LENGTH_LONG).show();
        }
        syncFromSettings();
    }

    private void syncFromSettings() {
        syncing = true;
        powerSwitch.setChecked(ExtraDim.isOn(this));
        levelBar.setProgress(ExtraDim.getLevel(this));
        levelText.setText("强度：" + ExtraDim.getLevel(this) + "%");
        persistSwitch.setChecked(ExtraDim.isPersist(this));
        boolean granted = ExtraDim.hasSecurePermission(this);
        statusText.setText(granted
                ? "权限状态：已获得 WRITE_SECURE_SETTINGS"
                : "权限状态：未获得 WRITE_SECURE_SETTINGS（当前会尝试通过 su 写入）");
        grantButton.setVisibility(granted ? View.GONE : View.VISIBLE);
        syncing = false;
    }
}
