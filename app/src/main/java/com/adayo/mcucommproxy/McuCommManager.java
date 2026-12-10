package com.adayo.mcucommproxy;

/**
 * Привязка к /system/lib64/libmcucommproxy_jni.so. Пакет и имя класса менять нельзя.
 * Методы отправки команд намеренно не объявлены: только приём.
 */
public final class McuCommManager {
    private McuCommManager() {}

    public static native int connectMcuCommServer();

    public static native int registMcuCommCallback(Object listener, byte group);

    public static native int unregistMcuCommCallback(Object listener, byte group);
}
