package com.jc.oa.common.base;

import static com.jc.oa.common.base.OaConstants.EMPTY;

import java.time.Clock;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.time.format.DateTimeParseException;
import com.jc.oa.common.base.OaTexts;

/**
 * 全仓时间格式单点 : 各域 Mapping/Factory 的 formatter 收拢于此,
 * 禁再散建 {@code DateTimeFormatter.ofPattern}(ArchUnit 拦散建, JacksonConfig 豁免)。
 * DateTimeFormatter 不可变线程安全, 静态常量即共享单例。
 *
 * <p>兼业务时区/取时单点(oa-src M9 同型) : 「今天」「现在」只许走 {@link #now()}/{@link #today()},
 * 机器默认时区不进业务代码 —— 机器时区被改(容器常为 UTC)时跨零点日期与创建时间整体偏移且无一处报错;
 * timestamptz 读写({@code TimestamptzTypeHandler})与 ISO-UTC 换算({@code SysadminFormat})同挂本 ZONE。</p>
 */
public final class OaTime {

    /** 业务时区唯一口径 (东八区; 字面量单源 {@link OaConstants#ZONE_BUSINESS}) */
    public static final ZoneId ZONE = ZoneId.of(OaConstants.ZONE_BUSINESS);

    /** 取时钟: 缺省系统时钟@东八区; 只有集成测试经 {@link #pinForTest} 拨动 */
    private static volatile Clock clock = Clock.system(ZONE);

    /** 当前业务时刻 (替代无参 {@code LocalDateTime.now()}, Clock 静态单点) */
    public static LocalDateTime now() {
        return LocalDateTime.now(clock);
    }

    /** 当前业务日期 (替代无参 {@code LocalDate.now()}; 跨零点归属只认东八区) */
    public static LocalDate today() {
        return LocalDate.now(clock);
    }

    /**
     * 仅供集成测试: 把「现在」钉在给定业务时刻, 传 null 复位系统时钟。
     * 测试与被测服务同 JVM (RANDOM_PORT), 钉住后服务端取时同步生效; 用完必须复位。
     * 主代码禁调 (DomainBoundaryTest 守)。
     */
    public static void pinForTest(LocalDateTime at) {
        clock = at == null ? Clock.system(ZONE) : Clock.fixed(at.atZone(ZONE).toInstant(), ZONE);
    }

    /** 全局 JSON 序列化口径 (字面量单源 {@link OaConstants#PATTERN_DATE_TIME}; JacksonConfig 同源; 前端 stamp 同形) */
    public static final DateTimeFormatter DATE_TIME = DateTimeFormatter.ofPattern(OaConstants.PATTERN_DATE_TIME);
    /** 到分钟 (日志/留痕列展示) */
    public static final DateTimeFormatter MINUTE = DateTimeFormatter.ofPattern(OaConstants.PATTERN_MINUTE);
    public static final DateTimeFormatter DATE = DateTimeFormatter.ofPattern(OaConstants.PATTERN_DATE);
    /** 账期月 (起提月/付款月/周期月) */
    public static final DateTimeFormatter MONTH = DateTimeFormatter.ofPattern(OaConstants.PATTERN_MONTH);
    /** 目录月分段 (附件落盘路径) */
    public static final DateTimeFormatter YYYYMM = DateTimeFormatter.ofPattern(OaConstants.PATTERN_YYYYMM);
    /** 单号月段 (AR-yymm-NN / IB-yymm / SA-YYMM-NNN) */
    public static final DateTimeFormatter YYMM = DateTimeFormatter.ofPattern(OaConstants.PATTERN_YYMM);
    /** 资产编号日期段 (录入当天, 跨天不清零只是当天戳; AS3) */
    public static final DateTimeFormatter YYMMDD = DateTimeFormatter.ofPattern(OaConstants.PATTERN_YYMMDD);
    /** 需求单号日期段 (XQ-yyyyMMdd-NNN; 需求管理刀 2026-11-19) */
    public static final DateTimeFormatter YYYYMMDD = DateTimeFormatter.ofPattern(OaConstants.PATTERN_YYYYMMDD);
    /** 秒级 ISO (消息 notify serverTime 同族) */
    public static final DateTimeFormatter ISO = DateTimeFormatter.ofPattern(OaConstants.PATTERN_ISO);
    /** 毫秒 ISO-UTC (sysadmin 抓包 lastLoginAt 形状; 原 SysadminFormat.ISO_MILLI 散建收编, 21a 豁免随之退役) */
    public static final DateTimeFormatter ISO_MILLI = DateTimeFormatter.ofPattern(OaConstants.PATTERN_ISO_MILLI);

    private OaTime() {
    }

    /** 宽容解析 yyyy-MM-dd (容忍 'YYYY-MM-DD HH:mm:ss' 尾巴); 空/非法 → null */
    public static LocalDate parseDate(String value) {
        String trimmed = value == null ? EMPTY : OaTexts.trim(value);
        if (trimmed.isEmpty()) {
            return null;
        }
        try {
            return LocalDate.parse(trimmed.length() > 10 ? trimmed.substring(0, 10) : trimmed);
        } catch (DateTimeParseException e) {
            return null;
        }
    }

    /** 宽容解析 ISO LocalDateTime ('yyyy-MM-ddTHH:mm(:ss)'); 空/非法 → null (散落 parse-catch 收敛出口, 异常卫生刀) */
    public static LocalDateTime parseDateTime(String value) {
        String trimmed = value == null ? EMPTY : OaTexts.trim(value);
        if (trimmed.isEmpty()) {
            return null;
        }
        try {
            return LocalDateTime.parse(trimmed);
        } catch (DateTimeParseException e) {
            return null;
        }
    }
}
