package com.adayo.hvacproxy;

interface IHvacClientCallBack {
    void onUpdataHvacBooleanValue(String key, boolean value);
    void onUpdataHvacIntValue(String key, int value);
    void onUpdataHvacStringValue(String key, String value);
    void onUpdataHvacfloatValue(String key, float value);
}
