package com.adayo.mcucommproxy;

public final class McuCommManager {
    private McuCommManager() {}

    public static native int connectMcuCommServer();

    public static native int registMcuCommCallback(Object listener, byte group);

    public static native int unregistMcuCommCallback(Object listener, byte group);
}
