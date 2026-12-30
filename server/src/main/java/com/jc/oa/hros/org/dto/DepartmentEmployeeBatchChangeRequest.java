package com.jc.oa.hros.org.dto;

import jakarta.validation.constraints.NotBlank;
import java.util.List;

/**
 * POST /api/org/department/employee-batch-change 请求体 (原站
 * v1/department/employee_batch_change 的 {dest_id, emp_ids, task_date} 载体)。
 * destId/empIds 用字符串接 id (与全仓 id 入参口径一致); taskDate 可空,
 * 一期只随领域事件载荷下传, 不落库 (人事域后续消费)。
 */
public record DepartmentEmployeeBatchChangeRequest(
        @NotBlank(message = "目标部门为必填") String destId,
        List<String> empIds,
        String taskDate) {
}
