package com.github.rayjeah.extradim;

import android.content.Context;
import android.content.SharedPreferences;
import android.content.pm.PackageManager;
import android.database.Cursor;
import android.provider.Settings;
import android.util.Log;

import java.io.BufferedReader;
import java.io.InputStreamReader;

/**
 * 控制 Android 原生“极暗模式”（Extra dim / Reduce bright colors）。
 *
 * 系统真实设置项（Settings.Secure）：
 *   reduce_bright_colors_activated               0/1     开关
 *   reduce_bright_colors_level                   0-100   强度（数值越大越暗）
 *   reduce_bright_colors_persist_across_reboots  0/1     重启后保持
 *
 * 平台限制与对策：
 *  1. 写入需要 WRITE_SECURE_SETTINGS（signature|privileged|development），普通应用
 *     无法自行申请，只能用 root / adb 授予（拿到后 putInt 可用）。
 *  2. Android 12+ 起 @hide 的 Secure 键禁止普通应用读取，连直查 SettingsProvider
 *     都会抛 SecurityException，因此无法直接读回系统值。
 *     对策：每次写入时同步写一份自有镜像键，并额外落盘到 SharedPreferences；
 *     读取时按 真实键 → 镜像键 → 本地记录 依次降级。
 *  3. 仍然提供 root 精确读取，用于和系统真实状态对齐。
 */
public final class ExtraDim {

    private static final String TAG = "ExtraDim";
    private static final String PREFS = "extradim";

    public static final String KEY_ACTIVATED = "reduce_bright_colors_activated";
    public static final String KEY_LEVEL = "reduce_bright_colors_level";
    public static final String KEY_PERSIST = "reduce_bright_colors_persist_across_reboots";

    private static final String MIRROR_ACTIVATED = "extradim_activated";
    private static final String MIRROR_LEVEL = "extradim_level";

    private static final String PREF_ACTIVATED = "activated";
    private static final String PREF_LEVEL = "level";
    private static final String PREF_PERSIST = "persist";

    public static final int DEFAULT_LEVEL = 50;

    private ExtraDim() {
    }

    // ---------- 读取 ----------

    public static boolean isOn(Context context) {
        Integer value = readInt(context, KEY_ACTIVATED, MIRROR_ACTIVATED);
        if (value != null) {
            return value == 1;
        }
        return prefs(context).getBoolean(PREF_ACTIVATED, false);
    }

    public static int getLevel(Context context) {
        Integer value = readInt(context, KEY_LEVEL, MIRROR_LEVEL);
        if (value != null) {
            return clamp(value);
        }
        return clamp(prefs(context).getInt(PREF_LEVEL, DEFAULT_LEVEL));
    }

    public static boolean isPersist(Context context) {
        Integer value = readInt(context, KEY_PERSIST, null);
        if (value != null) {
            return value == 1;
        }
        return prefs(context).getBoolean(PREF_PERSIST, true);
    }

    // ---------- 写入 ----------

    public static void setOn(Context context, boolean on) {
        int value = on ? 1 : 0;
        writeInt(context, KEY_ACTIVATED, value);
        writeInt(context, MIRROR_ACTIVATED, value);
        prefs(context).edit().putBoolean(PREF_ACTIVATED, on).apply();
    }

    public static void setLevel(Context context, int level) {
        int value = clamp(level);
        writeInt(context, KEY_LEVEL, value);
        writeInt(context, MIRROR_LEVEL, value);
        prefs(context).edit().putInt(PREF_LEVEL, value).apply();
    }

    public static void setPersist(Context context, boolean persist) {
        int value = persist ? 1 : 0;
        writeInt(context, KEY_PERSIST, value);
        prefs(context).edit().putBoolean(PREF_PERSIST, persist).apply();
    }

    /** 开启极暗时若从未设置过强度，先补一个默认值，否则系统会用很暗的默认档。 */
    public static void ensureLevel(Context context) {
        Integer existing = readInt(context, KEY_LEVEL, MIRROR_LEVEL);
        if (existing == null) {
            setLevel(context, DEFAULT_LEVEL);
        }
    }

    // ---------- 权限 ----------

    public static boolean hasSecurePermission(Context context) {
        return context.checkSelfPermission("android.permission.WRITE_SECURE_SETTINGS")
                == PackageManager.PERMISSION_GRANTED;
    }

    /** 尝试用 root 给自己补上 WRITE_SECURE_SETTINGS，返回是否已拿到。 */
    public static boolean grantViaRoot(Context context) {
        runSu("pm grant " + context.getPackageName()
                + " android.permission.WRITE_SECURE_SETTINGS");
        return hasSecurePermission(context);
    }

    /** 用 root 读取系统真实状态并对齐本地记录，成功返回 true。 */
    public static boolean syncFromSystem(Context context) {
        String activated = runSu("settings get secure " + KEY_ACTIVATED);
        if (activated == null) {
            return false;
        }
        String level = runSu("settings get secure " + KEY_LEVEL);
        String persist = runSu("settings get secure " + KEY_PERSIST);

        boolean on = "1".equals(trim(activated));
        int lv = level == null ? DEFAULT_LEVEL : parseInt(trim(level), DEFAULT_LEVEL);
        boolean ps = persist == null || !"0".equals(trim(persist));

        prefs(context).edit()
                .putBoolean(PREF_ACTIVATED, on)
                .putInt(PREF_LEVEL, clamp(lv))
                .putBoolean(PREF_PERSIST, ps)
                .apply();
        Log.i(TAG, "syncFromSystem: activated=" + activated + " level=" + level);
        return true;
    }

    // ---------- 内部实现 ----------

    private static int clamp(int value) {
        return Math.max(0, Math.min(100, value));
    }

    private static String trim(String value) {
        return value == null ? null : value.trim();
    }

    private static int parseInt(String value, int fallback) {
        try {
            return Integer.parseInt(value);
        } catch (Throwable t) {
            return fallback;
        }
    }

    private static SharedPreferences prefs(Context context) {
        return context.getSharedPreferences(PREFS, Context.MODE_PRIVATE);
    }

    private static Integer readInt(Context context, String systemKey, String mirrorKey) {
        Integer fromSystem = parseIntOrNull(readValue(context, systemKey));
        if (fromSystem != null) {
            return fromSystem;
        }
        return mirrorKey == null ? null : parseIntOrNull(readValue(context, mirrorKey));
    }

    private static Integer parseIntOrNull(String raw) {
        if (raw == null) {
            return null;
        }
        String value = raw.trim();
        if (value.isEmpty() || "null".equals(value)) {
            return null;
        }
        try {
            return Integer.parseInt(value);
        } catch (NumberFormatException e) {
            return null;
        }
    }

    /**
     * 读取一个 Secure 键：先走 Settings API，再直查 SettingsProvider。
     * Android 12+ 对 @hide 键会抛 SecurityException，此时返回 null 由调用方降级。
     */
    private static String readValue(Context context, String key) {
        try {
            String value = Settings.Secure.getString(context.getContentResolver(), key);
            if (value != null) {
                Log.i(TAG, "Settings API 读到 " + key + "=" + value);
                return value;
            }
        } catch (Throwable t) {
            Log.i(TAG, "Settings API 读 " + key + " 受限：" + t.getMessage());
        }

        Cursor cursor = null;
        try {
            cursor = context.getContentResolver().query(
                    Settings.Secure.getUriFor(key), new String[]{"value"}, null, null, null);
            if (cursor != null && cursor.moveToFirst()) {
                String value = cursor.getString(0);
                Log.i(TAG, "Provider 读到 " + key + "=" + value);
                return value;
            }
        } catch (Throwable t) {
            Log.i(TAG, "Provider 读 " + key + " 失败：" + t.getMessage());
        } finally {
            if (cursor != null) {
                cursor.close();
            }
        }
        return null;
    }

    private static void writeInt(Context context, String key, int value) {
        try {
            Settings.Secure.putInt(context.getContentResolver(), key, value);
            Log.i(TAG, "putInt " + key + "=" + value + " 成功");
            return;
        } catch (Throwable t) {
            Log.w(TAG, "putInt " + key + "=" + value + " 失败：" + t);
        }
        runSu("settings put secure " + key + " " + value);
    }

    /** 执行 su -c 命令并返回 stdout；失败或无输出返回 null。 */
    private static String runSu(String command) {
        Process process = null;
        try {
            process = new ProcessBuilder("/system/bin/su", "-c", command)
                    .redirectErrorStream(true)
                    .start();
            BufferedReader reader = new BufferedReader(
                    new InputStreamReader(process.getInputStream()));
            StringBuilder out = new StringBuilder();
            String line;
            while ((line = reader.readLine()) != null) {
                out.append(line).append('\n');
            }
            process.waitFor();
            String text = out.toString().trim();
            return text.isEmpty() ? null : text;
        } catch (Throwable t) {
            Log.i(TAG, "su 不可用（" + command + "）：" + t.getMessage());
            return null;
        } finally {
            if (process != null) {
                process.destroy();
            }
        }
    }
}
