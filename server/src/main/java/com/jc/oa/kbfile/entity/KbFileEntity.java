package com.jc.oa.kbfile.entity;

import com.baomidou.mybatisplus.annotation.TableField;
import com.baomidou.mybatisplus.annotation.TableName;
import com.jc.oa.common.base.BaseEntity;
import com.jc.oa.common.base.handler.JsonbTypeHandler;
import lombok.Getter;
import lombok.Setter;

/**
 * 公司资料 (V64 kb_file, 任务计划 2026-10-19 刀③)。
 * 附件数组单列 JSONB 载体 (照 cus_contract.terms 先例, 不建附件子表); cat 存字典名称。
 */
@Getter
@Setter
@TableName(value = "kb_file", autoResultMap = true)
public class KbFileEntity extends BaseEntity {

    /** 标题 */
    private String title;

    /** 类目 (kbfileCat 字典名称) */
    private String cat;

    /** 说明 */
    private String note;

    /** 附件数组 [{path,name,size,type}] */
    @TableField(typeHandler = JsonbTypeHandler.class)
    private String files;

    /** 下载分配 {"deptIds":[Long],"userIds":[Long]} (V305; null/双空=全员, 闸在 KbFileAssignGate) */
    @TableField(typeHandler = JsonbTypeHandler.class)
    private String assign;
}
