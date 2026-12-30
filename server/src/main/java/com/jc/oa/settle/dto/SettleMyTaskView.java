package com.jc.oa.settle.dto;

import java.math.BigDecimal;
import java.util.List;

/**
 * 移动端待办行 (GET /api/settle/my-tasks): 轻字段直出, 金额为申请合计 (amountTotal)。
 * actions 由服务端按 状态×资格 下发原生动作串 (app 直发按钮, 照 oa-src 移动端约定),
 * 值域 = {@link com.jc.oa.settle.SettleConstants} ACTION_*。
 * taskType/typeText 标注待办业务域, 为后续多类型待办 (报销/自定义审批) 铺契约;
 * 现阶段待办桶只装结算审批, 值恒 = {@link com.jc.oa.settle.SettleConstants} TASK_TYPE_SETTLE。
 */
public record SettleMyTaskView(String code, String at, Long projectId, String projectName, String supplierName,
        String period, BigDecimal amount, Integer status, String statusText, Integer version,
        List<String> actions, String taskType, String typeText) {
}
