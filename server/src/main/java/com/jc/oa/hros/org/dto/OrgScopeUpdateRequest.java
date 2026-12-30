package com.jc.oa.hros.org.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import java.util.List;

/**
 * POST /api/org/scope/update 请求体 (原站写口不可观测, 沙箱自定)。
 * 语义 = 整类覆盖: 先物理清该类旧明细再按 objectIds 重插; selectAll=true 时明细清空。
 * objectIds 允许重复 (服务端去重) 与缺省 (等同空列表); 元素须为数字串且对象存在。
 */
public record OrgScopeUpdateRequest(
        @NotBlank String scopeType,
        @NotNull Boolean selectAll,
        List<String> objectIds) {
}
