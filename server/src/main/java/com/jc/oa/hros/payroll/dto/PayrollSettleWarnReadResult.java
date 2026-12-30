package com.jc.oa.hros.payroll.dto;

import com.fasterxml.jackson.annotation.JsonFilter;
import com.jc.oa.common.permission.PermissionConstants;
import com.jc.oa.common.permission.annotation.PolicyKey;
import com.jc.oa.hros.payroll.PayrollConstants;
import java.util.List;
import java.util.Map;

/**
 * GET /api/payroll/settle-warnings 响应壳 (键 payrollSettleWarn; 月结事前预警):
 * rows = 未点结任务清单 (SAL-1120 同款, {@link TaskWarnRow}), attWarns = 考勤未封账名单
 * (V292 SAL-1133 事前版: 封账态取 hros_att_group_month, 未封账列在册名单; 原三态 archive_status
 * 词面退役), settleWarn = 日报结算未确认固定文案 (V287 SAL-1128 事前版, null = 无预警) 随壳带出。
 * 行 record 住 dto 层 (service 装配引用, ArchUnit 分层: dto 不依 service)。
 */
@JsonFilter(PermissionConstants.FILTER_ID)
@PolicyKey(keys = {PayrollConstants.KEY_SETTLE_WARN})
public record PayrollSettleWarnReadResult(Object rows, Map<String, List<String>> hiddenColumns,
        List<AttWarnRow> attWarns, String settleWarn) {

    /** 未点结任务行 (taskId 供前端跳填报总览预选; title = 任务展示名回落「项目名·基地名」) */
    public record TaskWarnRow(long taskId, String title, String projectName, String baseName) {
    }

    /** 考勤未封账名单行 (V292: 未封账即列在册名单, reason 带人名) */
    public record AttWarnRow(long empId, String empName, String reason) {
    }
}
