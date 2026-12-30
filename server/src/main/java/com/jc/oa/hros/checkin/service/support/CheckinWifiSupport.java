package com.jc.oa.hros.checkin.service.support;

import com.jc.oa.common.base.OaTexts;
import com.jc.oa.hros.attendance.service.AttendanceCheckinQuery;
import com.jc.oa.hros.checkin.CheckinConstants;
import com.jc.oa.hros.checkin.dto.CheckinSignalInput;
import java.util.List;
import java.util.Locale;
import org.springframework.util.CollectionUtils;

/**
 * WiFi 打卡匹配纯函数 (V276): BSSID 归一精确匹配台账 mac, 回查所属启用打卡点。
 * 判定权在引擎, 本件只做「所连 WiFi 是否命中某地点」的纯计算, 不碰库不落表。
 */
public final class CheckinWifiSupport {

    private CheckinWifiSupport() {
    }

    /** WiFi 命中点: 归一 BSSID 精确匹配台账 mac, 回查其所属打卡点 (须仍在启用台账内); 未命中 = null */
    public static AttendanceCheckinQuery.CardPointRow matchPoint(CheckinSignalInput signal,
            List<AttendanceCheckinQuery.CardWifiRow> wifis,
            List<AttendanceCheckinQuery.CardPointRow> points) {
        String bssid = normalizeMac(signal.wifiBssid());
        if (bssid == null || CollectionUtils.isEmpty(wifis)) {
            return null;
        }
        for (AttendanceCheckinQuery.CardWifiRow wifi : wifis) {
            if (bssid.equals(normalizeMac(wifi.mac()))) {
                for (AttendanceCheckinQuery.CardPointRow point : points) {
                    if (point.id().equals(wifi.cardPointId())) {
                        return point;
                    }
                }
            }
        }
        return null;
    }

    /** MAC 归一: 小写去分隔符 12 位 hex; 空/占位/长度非法 = null (视为未拿到 WiFi, 不命中) */
    private static String normalizeMac(String raw) {
        String trimmed = OaTexts.trim(raw);
        if (!OaTexts.hasText(trimmed)) {
            return null;
        }
        String hex = trimmed.toLowerCase(Locale.ROOT).replaceAll(CheckinConstants.MAC_NON_HEX_REGEX, CheckinConstants.EMPTY);
        if (hex.length() != CheckinConstants.MAC_HEX_LENGTH || CheckinConstants.MAC_PLACEHOLDER.equals(hex)) {
            return null;
        }
        return hex;
    }
}