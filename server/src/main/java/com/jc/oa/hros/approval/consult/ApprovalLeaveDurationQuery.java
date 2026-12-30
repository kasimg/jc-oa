package com.jc.oa.hros.approval.consult;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalTime;

/**
 * 请假时长考勤精算端口 (刀B「请假时长与额度统一」2026-11-06): 发起折算 (resolveDuration)、
 * 额度预检、小时容量闸、事假提示所需的「考勤日历逐出勤日 × 当日班次实际段」折算, 单源在
 * attendance 域考勤日历 (与批准回写扣减同一算法), 本域经端口消费 —— 消费域定义接口 +
 * Spring 注入反转, 照 {@code ApprovalWritebackHandler} 手法 (approval 不 import attendance 类,
 * 域间无环; 单实现是域边界端口非 service 接口, 防时长口径第二实现漂移)。
 */
public interface ApprovalLeaveDurationQuery {

    /**
     * 区间精算结果: hours = 分钟÷60 一位小数; days 整天 1/半天档 0.5 (休息日不计);
     * minutes = 半天档按当日班次实际上/下午段; capacityMinutes = 出勤日全天分钟 (不折半档, 小时容量闸用);
     * restDays = 区间内非出勤日数; naturalDays = 自然日跨度;
     * hasGroup = 申请人已挂考勤组 (未挂组无日历可算, 全零, 发起口 APR-1127 拦)。
     */
    record LeaveSpan(BigDecimal hours, BigDecimal days, int minutes, int capacityMinutes,
            int restDays, int naturalDays, boolean hasGroup) {
    }

    /** 申请人 (sys_user) 区间精算: 账号未桥接员工或未挂组 = 全零 + hasGroup=false */
    LeaveSpan spanOf(Long sysUserId, LocalDate start, LocalDate end, Integer startSlot,
            Integer endSlot);

    /**
     * 请假单扣减分钟 (批准回写同口径): 单日带 ext.hours → hours×60, 否则日历逐出勤日班次派生
     * (未挂组折 0) —— 发起预检与在途合计同口径消费。
     */
    int formMinutesOf(Long sysUserId, LocalDate start, LocalDate end, Integer startSlot,
            Integer endSlot, BigDecimal extHours);

    /**
     * 小时制假种窗口工时精算 (事假工时精算刀 2026-12-07 合 main 后补全, 全部小时制假种):
     * 起止日期+时刻窗口逐出勤日裁剪 ∩ 班次工时 (扣午休/班外), 休息日/节假日整天跳 ——
     * D40 自算比对与 ext.durationMinutes 写侧同用此值 (整天假 = 班次全天工时, 跨天逐日累加)。
     * 账号未桥接员工/未挂组/时刻缺 = null, 调用方回落完整直减 (未挂组锚点 D / 无时刻旧单)。
     */
    Integer windowMinutesOf(Long sysUserId, LocalDate start, LocalTime startTime, LocalDate end,
            LocalTime endTime);
}
