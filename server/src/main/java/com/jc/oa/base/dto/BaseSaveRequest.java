package com.jc.oa.base.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

/**
 * 基地档案新建/编辑请求 (POST /api/base/save; id 空 = 新建)。
 *
 * <p>V221 建档简化: name 必填自有列; 基地优化 A 起 deptId 写入侧必填 (空 = BASE-1041,
 * 传值走边界/一对一/挂靠链闸); 列仍可空只兼容存量未挂接行。编辑省略 deptId = 沿用现挂接。
 * code 可空 = 服务端自动生成 (BASE-NNN), 显式传码保留 API 兼容。</p>
 */
public record BaseSaveRequest(Long id,
        @NotBlank @Size(max = 100) String name,
        Long deptId,
        String code,
        @NotNull Integer status,
        @Size(max = 500) String remark,
        Boolean operatingEnabled,
        Boolean confirmRebind) {
}
