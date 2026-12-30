package com.jc.oa.flow.entity;

import com.baomidou.mybatisplus.annotation.TableField;
import com.baomidou.mybatisplus.annotation.TableName;
import com.jc.oa.common.base.BaseEntity;
import com.jc.oa.common.base.handler.JsonbTypeHandler;
import lombok.Getter;
import lombok.Setter;

/**
 * 审批表单定义 (V14 flow_form)。JSONB 直存前端形状 [{key,label,type,req,opts?}]。
 * status 口径 (契约 §5-B, V14 注释): 0 启用 1 停用, DEFAULT 1 = 新建默认停用;
 * 前端 enabled = (status == 0)。
 */
@Getter
@Setter
@TableName(value = "flow_form", autoResultMap = true)
public class FlowFormEntity extends BaseEntity {

    /** FM-XXX (uk 唯一, FLW-0001 查重) */
    private String code;

    private String name;

    /** 可空, 读侧空落 "" */
    private String description;

    /** 字段数组 JSON 串 */
    @TableField(typeHandler = JsonbTypeHandler.class)
    private String fields;

    /** 表单业务分类 (V50 AB5): 新建必选七值域 (FlowConstants.FORM_CATS); 存量 NULL 读侧归「其他」不回填 */
    private String cat;

    /** 0 启用 1 停用 */
    private Integer status;
}
