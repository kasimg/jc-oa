package com.jc.oa.hros.personnel.dto;

import jakarta.validation.constraints.NotBlank;
import java.util.List;

/**
 * 保存列头请求 (原站三种失败形态均不可观测, 沙箱自拟: action + fields 完整对象数组 +
 * hideFields 额外隐藏键; fields 的顺序即列顺序, 固定列由服务端补在最前)。
 */
public record PersonnelListHeaderSaveRequest(
        @NotBlank(message = "action 不能为空") String action,
        List<PersonnelListHeaderFieldView> fields,
        List<String> hideFields) {
}
