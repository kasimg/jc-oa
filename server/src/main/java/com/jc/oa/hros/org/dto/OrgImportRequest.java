package com.jc.oa.hros.org.dto;

import com.fasterxml.jackson.annotation.JsonAlias;
import jakarta.validation.constraints.NotBlank;

/**
 * 导入第二步请求体 (部门/岗位四个 import-{add|update} 共用)。
 * 兼容原站 snake_case 键名 file_name/file_path (前端二期按新驼峰接线)。
 */
public record OrgImportRequest(
        @JsonAlias("file_name") String fileName,
        @JsonAlias("file_path") @NotBlank(message = "导入文件路径为必填") String filePath) {
}
