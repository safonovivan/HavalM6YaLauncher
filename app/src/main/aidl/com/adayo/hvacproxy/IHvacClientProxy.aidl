package com.adayo.hvacproxy;

import com.adayo.hvacproxy.IHvacClientCallBack;

interface IHvacClientProxy {
    boolean setHvacBooleanValue(String key, boolean value);
    boolean setHvacIntValue(String key, int value);
    boolean setHvacfloatValue(String key, float value);
    boolean setHvacStringValue(String key, String value);
    boolean getHvacBooleanValue(String key);
    int getHvacIntValue(String key);
    float getHvacfloatValue(String key);
    String getHvacStringValue(String key);
    boolean registeHvacCallback(IHvacClientCallBack callback, String pkg);
    boolean unRegisteHvacCallBack(String pkg);
}
