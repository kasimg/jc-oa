package com.jc.oa.hros.payroll.dto;

import java.math.BigDecimal;

/**
 * 月度计薪单行视图 (分页列表; 第二刀)。
 * employeeName/groupName 由调用方从维表带入 (缺失折空串, 同组行口径);
 * statusText 出「待计算/已计算/已确认锁定」词面 (PayrollMonthlyStatusEnum 单源);
 * attUnconfirmed = 该员工当月考勤月报未确认 (confirm_status=0) 或无月报时的现值口径标注
 * (决策基线3: 未确认月报按现值算并标注; true = 扣款数值可能被考勤侧后续重算翻动)。
 */
public record PayrollMonthlyRowView(
        Long id,
        Long employeeId,
        String employeeName,
        Integer statYear,
        Integer statMonth,
        Long groupId,
        String groupName,
        Integer status,
        String statusText,
        BigDecimal grossAmount,
        BigDecimal taxAmount,
        BigDecimal netAmount,
        Boolean attUnconfirmed) {
}
