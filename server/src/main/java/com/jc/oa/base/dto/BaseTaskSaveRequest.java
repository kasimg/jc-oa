package com.jc.oa.base.dto;

import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.math.BigDecimal;

/**
 * 基地任务新建/编辑请求 (POST /api/base/task/save; id 空 = 新建)。
 * projectCode = 项目编号 (项目对外 id, prj_project.code; 后端反查内部序号写 base_task.project_id)。
 * 一任务一计价配置 (V233): 新建带 dataType/unit/stage 组合 (⊆ 项目计价配置 self 行);
 * 编辑只改标题/备注/预估量 (estQty 传空 = 不改), 计价组合不随编辑变更。
 * V238 定案 20①: 下发四要素 = 项目×基地×计价组合×预估量 —— est_qty 可空仅参考
 * (不设总量上限、不参与计算与闸); 保底量不随下发 (floorQty 字段退役, 负责人经
 * floor-qty 端点后设)。web 联动: 下发表单去保底量加预估量 (A-2 棒)。
 */
public record BaseTaskSaveRequest(Long id,
        @NotBlank @Size(max = 50) String projectCode,
        @NotNull Long baseId,
        @Size(max = 100) String title,
        @Size(max = 100) String dataType,
        @Size(max = 50) String unit,
        @Size(max = 100) String stage,
        @DecimalMin("0") BigDecimal estQty,
        Long leaderEmpId,
        @Size(max = 500) String remark) {
}
