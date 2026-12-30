package com.jc.oa.kbfile.factory;

import com.jc.oa.kbfile.dto.KbFileItemView;
import com.jc.oa.kbfile.entity.KbDirEntity;
import com.jc.oa.kbfile.entity.KbDirFileEntity;
import org.springframework.stereotype.Component;

/**
 * 公司资料树实体初始化出口 (照 ExpFactory 先例): 目录「造行」单点 (含改名 patch 载体)
 * + 目录文件造行 (S2, 上传元数据 → kb_dir_file 行)。
 * 纯 setter 填充, 无依赖; 审计列由 OaMetaObjectHandler 自动填充, 不在这里手设。
 */
@Component
public class KbDirFactory {

    /** 目录新行 (parentId null = 根) */
    public KbDirEntity dir(Long parentId, String name) {
        KbDirEntity row = new KbDirEntity();
        row.setParentId(parentId);
        row.setName(name);
        return row;
    }

    /** 目录改名 patch (parentId 不变, 无移动语义) */
    public KbDirEntity dirPatch(long id, String name) {
        KbDirEntity patch = new KbDirEntity();
        patch.setId(id);
        patch.setName(name);
        return patch;
    }

    /** 目录文件新行 (S2): name = 原文件名, path/size/type 取上传元数据 (已过 Validator 规整校验);
     *  size 上传元数据是 Integer (KbFileItemView), 列宽 BIGINT 折 Long, null 容忍 (历史孤儿件) */
    public KbDirFileEntity dirFile(long dirId, KbFileItemView item) {
        KbDirFileEntity row = new KbDirFileEntity();
        row.setDirId(dirId);
        row.setName(item.name());
        row.setPath(item.path());
        row.setSize(item.size() == null ? null : item.size().longValue());
        row.setType(item.type());
        return row;
    }
}