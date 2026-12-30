package com.jc.oa.hros.payroll.dto;

import java.util.List;

/**
 * 组×年月批操作回显视图 (generate/calculate/confirm/cancel-confirm 四写端点共用, 第二刀)。
 * affectedCount = 本次整批流转的单据张数 (generate = 新建张数, 其余 = 批内全量);
 * status/statusText = 批操作后的统一状态 (批语义保证同批同态, 混态在写侧整批拒);
 * warnings = 计算结果缺数据警告清单 (2026-11-09 组件化刀共识 11, 只 calculate 有值, 其余恒空表)。
 */
public record PayrollMonthlyBatchView(
        Long groupId,
        String groupName,
        Integer statYear,
        Integer statMonth,
        int affectedCount,
        Integer status,
        String statusText,
        List<String> warnings) {
}
