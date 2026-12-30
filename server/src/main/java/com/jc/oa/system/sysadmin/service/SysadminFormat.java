package com.jc.oa.system.sysadmin.service;

import static com.jc.oa.common.base.OaConstants.EMPTY;

import java.time.LocalDateTime;
import java.time.ZoneOffset;
import com.jc.oa.common.base.OaTime;
import com.jc.oa.system.SystemConstants;

/**
 * 抓包时间形状格式化 (契约 §1-B)。
 *
 * <p>全局 {@code JacksonConfig} 把 LocalDateTime 统一序列化为 {@code yyyy-MM-dd HH:mm:ss},
 * 但抓包要的是两种不同形状: {@code lastLoginAt} = ISO-8601 UTC 毫秒 ({@code 2026-09-20T10:05:21.479Z}),
 * {@code logs[].at} = 分钟精度文本 ({@code 2026-09-21 14:48})。
 * 分钟文本没有时区信息, 无法由全局格式反推, 故本域一律在 service 侧预格式化成 String 出参。</p>
 */
public final class SysadminFormat {

    private SysadminFormat() {
    }

    /** 库内本地时间 → 抓包 ISO-8601 UTC; null 透传 null (抓包「从未登录」即 null) */
    public static String isoUtc(LocalDateTime local) {
        if (local == null) {
            return null;
        }
        // 先换 UTC ZonedDateTime 再格式化: Instant 无年月日字段, 直接 format 会抛
        // UnsupportedTemporalTypeException (YearOfEra); 库内墙钟口径挂业务时区单源, 不看机器默认
        return OaTime.ISO_MILLI.format(local.atZone(OaTime.ZONE)
                .withZoneSameInstant(ZoneOffset.UTC));
    }

    /** 库内时间 → 分钟精度文本 (createdAt / 留痕 at) */
    public static String minute(LocalDateTime local) {
        return local == null ? null : OaTime.MINUTE.format(local);
    }

    /** 当前时刻的分钟精度文本 (留痕写入用, 与前端 sysNowText 同形状) */
    public static String nowMinute() {
        return minute(OaTime.now());
    }


    /** sys_oper_log.oper_param 摘要 (本域不引第二套 JSON 配置, 手工转义即可) */
    public static String operParam(String field, String from, String to) {
        return String.format(SystemConstants.FMT_OPER_PARAM, esc(field), esc(from), esc(to));
    }

    private static String esc(String value) {
        if (value == null) {
            return EMPTY;
        }
        return value.replace(SystemConstants.CH_BACKSLASH, SystemConstants.ESC_BACKSLASH)
                .replace(SystemConstants.CH_QUOTE, SystemConstants.ESC_QUOTE);
    }
}
