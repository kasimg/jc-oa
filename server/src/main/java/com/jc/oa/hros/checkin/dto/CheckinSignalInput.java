package com.jc.oa.hros.checkin.dto;

import java.math.BigDecimal;

/**
 * App 上报的打卡信号 (POST /api/checkin/preview、/punch 的 signals JSON 体)。
 * 判定权在服务端: 本记录只表达「客户端看到了什么」, 不做任何结论。
 * 字段全部可空 —— 缺失由判定引擎折「定位缺失」或对应可疑项, 不在参数层直接 4xx。
 */
public record CheckinSignalInput(
        Integer punchType,
        BigDecimal lat,
        BigDecimal lng,
        BigDecimal accuracy,
        String coordType,
        String locSource,
        String locTime,
        String clientTime,
        Boolean mock,
        Boolean devOptions,
        Boolean rootHint,
        Boolean emulator,
        String deviceId,
        String wifiSsid,
        String wifiBssid) {
}
