package com.jc.oa.common.file;

import org.apache.ibatis.annotations.Insert;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;

/**
 * 受控上传文件归属表读写口 (ADR 0023 sys_file_upload_owner)。
 *
 * <p>rel_path 主键幂等插入 (ON CONFLICT DO NOTHING)，供 {@link FileStore} 落盘后登记上传人，
 * 以及后续审批/工作汇报读闸草稿态回查。</p>
 */
@Mapper
public interface FileUploadOwnerMapper {

    @Insert("""
            INSERT INTO sys_file_upload_owner (rel_path, biz, uploader_id)
            VALUES (#{relPath}, #{biz}, #{uploaderId})
            ON CONFLICT (rel_path) DO NOTHING
            """)
    int insertIgnore(@Param("relPath") String relPath,
            @Param("biz") String biz,
            @Param("uploaderId") Long uploaderId);

    @Select("SELECT uploader_id FROM sys_file_upload_owner WHERE rel_path = #{relPath}")
    Long findUploaderId(@Param("relPath") String relPath);
}
