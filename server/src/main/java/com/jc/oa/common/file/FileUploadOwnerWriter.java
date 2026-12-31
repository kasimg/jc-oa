package com.jc.oa.common.file;

import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

/**
 * 受控上传文件归属表写协作者 (ADR 0023 / 红线 19c):
 * 独立于 {@link FileStore} 磁盘 IO，确保单行幂等入库落在短写事务内而不包裹文件落盘操作。
 */
@Component
public class FileUploadOwnerWriter {

    private final FileUploadOwnerMapper ownerMapper;

    public FileUploadOwnerWriter(FileUploadOwnerMapper ownerMapper) {
        this.ownerMapper = ownerMapper;
    }

    @Transactional
    public void record(String relPath, String biz, Long uploaderId) {
        ownerMapper.insertIgnore(relPath, biz, uploaderId);
    }
}
