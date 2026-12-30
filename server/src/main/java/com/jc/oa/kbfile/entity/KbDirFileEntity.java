package com.jc.oa.kbfile.entity;

import com.baomidou.mybatisplus.annotation.TableName;
import com.jc.oa.common.base.BaseEntity;
import lombok.Getter;
import lombok.Setter;

/**
 * 公司资料树目录文件 (V322 kb_dir_file, 任务计划 2026-12-16): 一文件一行 (name = 原文件名),
 * path = FileStore 落盘相对路径 (biz=kbfile 通道复用)。BaseEntity 六列含 deleted;
 * 物理删 (S2 删文件 = 行 + 盘双删) 走 mapper 手写 SQL 绕 @TableLogic (kb_file.deletePhysically 先例)。
 */
@Getter
@Setter
@TableName("kb_dir_file")
public class KbDirFileEntity extends BaseEntity {

    /** 所属目录 (kb_dir.id) */
    private Long dirId;

    /** 原文件名 */
    private String name;

    /** 落盘相对路径 kbfile/&lt;yyyyMM&gt;/&lt;hex&gt;_&lt;name&gt; */
    private String path;

    /** 字节数 */
    private Long size;

    /** MIME */
    private String type;
}