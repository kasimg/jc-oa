package com.jc.oa.hros.payroll.dto;

import java.util.List;

/** 薪资配置详情 = 配置行视图 + 绑定考勤组成员 (姓名经 PayrollEmployeeRefMapper 维表拼列, 缺失折空串)。 */
public record PayrollGroupDetailView(
        PayrollGroupView group,
        List<PayrollMemberView> members) {
}
