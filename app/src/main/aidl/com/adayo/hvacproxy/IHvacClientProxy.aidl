package com.adayo.hvacproxy;

import com.adayo.hvacproxy.IHvacClientCallBack;

interface IHvacClientProxy {
    boolean getHvacBooleanValue(String key);
    int getHvacIntValue(String key);
    String getHvacStringValue(String key);
    float getHvacfloatValue(String key);
    boolean registeHvacCallback(IHvacClientCallBack callback, String pkg);
    boolean setHvacBooleanValue(String key, boolean value);
    boolean setHvacIntValue(String key, int value);
    boolean setHvacStringValue(String key, String value);
    boolean setHvacfloatValue(String key, float value);
    boolean unRegisteHvacCallBack(String pkg);
}
