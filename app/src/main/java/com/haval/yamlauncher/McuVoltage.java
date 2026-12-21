package com.haval.yamlauncher;

import android.os.SystemClock;

/**
 * Напряжение АКБ из MCU (группа 3, кадр 83 05 XX, XX/10 В).
 * Слушатель держится в static-поле: иначе его может собрать GC.
 */
public final class McuVoltage {
    private static final byte GROUP_DEV_STATUS = 3;
    private static volatile double voltage = Double.NaN;
    public static volatile Runnable onPush;
    private static volatile long at;
    private static volatile int lastLoggedRaw = Integer.MIN_VALUE;
    private static boolean started;

    public static final class Listener {
        public void mcuCommCallback(byte[] data, char length) {
            try {
                int n = data == null ? 0 : Math.min(data.length, (int) length);
                if (n >= 3 && (data[0] & 0xff) == 0x83 && (data[1] & 0xff) == 0x05) {
                    int raw = data[2] & 0xff;
                    double v = raw / 10.0;
                    if (v >= 6 && v <= 20) {
                        voltage = v;
                        Runnable push = onPush;
                        if (push != null) push.run();
                        at = SystemClock.elapsedRealtime();
                        if (raw != lastLoggedRaw) {
                            lastLoggedRaw = raw;
                            CanLog.INSTANCE.d("mcu push 83 05 " + Integer.toHexString(raw) + " -> " + String.format(java.util.Locale.US, "%.1f", v) + "V");
                        }
                    } else if (raw != lastLoggedRaw) {
                        lastLoggedRaw = raw;
                        CanLog.INSTANCE.d("mcu skip 83 05 " + Integer.toHexString(raw) + " (out of 6..20V)");
                    }
                }
            } catch (Throwable ignored) {
            }
        }
    }

    private static final Listener LISTENER = new Listener();

    public static void setOnPush(Runnable listener) {
        onPush = listener;
    }

    public static synchronized void start() {
        if (started) return;
        started = true;
        try {
            System.loadLibrary("mcucommproxy_jni");
            com.adayo.mcucommproxy.McuCommManager.connectMcuCommServer();
            com.adayo.mcucommproxy.McuCommManager.registMcuCommCallback(LISTENER, GROUP_DEV_STATUS);
            CanLog.INSTANCE.d("mcu: lib ok, listening group " + GROUP_DEV_STATUS);
        } catch (Throwable t) {
            started = false;
            CanLog.INSTANCE.d("mcu: lib unavailable " + t.getClass().getSimpleName() + " " + t.getMessage());
        }
    }

    /** Вольты или NaN, если свежего кадра (за 15 с) нет. */
    public static double volts() {
        long age = SystemClock.elapsedRealtime() - at;
        return at != 0 && age < 15000 ? voltage : Double.NaN;
    }
}
