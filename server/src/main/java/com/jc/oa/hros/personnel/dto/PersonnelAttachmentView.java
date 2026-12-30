package com.jc.oa.hros.personnel.dto;

/** 员工附件行 (文件实体在 FileStore, 这里只出元数据与受控下载路径)。 */
public record PersonnelAttachmentView(
        Long id,
        Integer ownerType,
        Long ownerId,
        Integer bizType,
        String bizTypeText,
        String fileName,
        String storedPath,
        String contentType,
        Long fileSize) {
}
