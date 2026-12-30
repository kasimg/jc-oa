package com.jc.oa.hros.personnel.dto;

import jakarta.validation.constraints.NotEmpty;
import java.util.List;

/** 批量 id 请求 (批量删除异动单等; 空数组 = PER-1091)。 */
public record BatchIdsRequest(
        @NotEmpty(message = "请选择至少一条记录") List<String> ids) {
}
