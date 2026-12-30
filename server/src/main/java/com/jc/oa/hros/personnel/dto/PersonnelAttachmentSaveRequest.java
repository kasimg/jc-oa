package com.jc.oa.hros.personnel.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

/**
 * 员工附件登记: 文件已由 POST /api/file/upload (biz=personnel) 落盘,
 * 本请求只登记元数据; storedPath 必须是 personnel/ 前缀的受控相对路径。
 */
public record PersonnelAttachmentSaveRequest(
        String employeeId,
        Integer bizType,
        @NotBlank(message = "文件名为必填") @Size(max = 200, message = "文件名过长") String fileName,
        @NotBlank(message = "文件路径为必填") @Size(max = 300, message = "文件路径过长") String storedPath,
        @Size(max = 100, message = "文件类型过长") String contentType,
        Long fileSize) {
}
