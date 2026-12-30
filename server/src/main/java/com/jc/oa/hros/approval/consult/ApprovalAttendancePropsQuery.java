package com.jc.oa.hros.approval.consult;

import java.math.BigDecimal;

/**
 * 考勤口径咨询端口 (2026-11-07 域边界从严刀): approval 定义接口, attendance 薄适配实现
 * (照 {@code ApprovalLeaveDurationQuery} 手法, 承接域实现 = 钦定协作形态) ——
 * 日工时 / 补卡月度上限语义是考勤口径, 配置单源在 attendance {@code AttendanceProps}
 * (oa.attendance.*) 与 sys_config 补卡时限两键 (V304, 管理页可改), 全仓只有审批发起链
 * (时长折算工时 / 补卡窗口 APR-1131 / 跨月 APR-1151 / 月限 APR-1123) 消费,
 * 经端口反转消费, approval 不 import attendance 类, 域间无环。
 */
public interface ApprovalAttendancePropsQuery {

    /** 日工时口径 (小时; 与考勤日结/月报同源 attendance 配置) */
    BigDecimal hoursPerDay();

    /** 补卡月度上限: 员工发起按自然月已批+在途计数, ≥ 该值拒 (0 = 不限; 人事补录不受限) */
    int patchCardMonthlyLimit();

    /**
     * 补卡月度上限 (G11 按组口径): 员工所在考勤组 patch_card_monthly_limit 优先,
     * 组未配 (NULL) 回落全局 {@link #patchCardMonthlyLimit()}; 0 = 不限。
     */
    int patchCardMonthlyLimitOf(Long sysUserId);

    /**
     * 可补天数窗口 (G11 按组 + 2026-12-15 全局默认): 员工所在组 patch_card_days 优先,
     * 组未配 (NULL)/未挂组回落全局 sys_config attendance.patch_card_days (缺行/脏值回落 7);
     * 0 = 仅当天。窗口语义 [今天−N, 今天] (e2e B4 钉代码行为)。
     */
    int patchCardDaysOf(Long sysUserId);

    /**
     * 补卡仅限当月开关 (2026-12-15 补卡时限刀): 全局 sys_config
     * attendance.patch_card_current_month_only, 开 = 补卡日期须与今天同自然月 (APR-1151);
     * 缺行/非 false 一律 true (保守回落)。
     */
    boolean patchCardCurrentMonthOnly();
}
