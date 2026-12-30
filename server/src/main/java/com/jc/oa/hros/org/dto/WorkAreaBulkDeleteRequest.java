package com.jc.oa.hros.org.dto;

import jakarta.validation.constraints.NotEmpty;
import java.util.List;

/**
 * POST /api/org/work-area/bulk-delete 请求体 (原站 work_area/bulk_delete {ids})。
 * 连带子树一次清空 (§7.7 实测回 unknown_group 基线)。
 */
public record WorkAreaBulkDeleteRequest(
        @NotEmpty(message = "待删除工作区域为必填") List<String> ids) {
}
