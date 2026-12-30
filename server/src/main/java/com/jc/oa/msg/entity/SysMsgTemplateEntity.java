package com.jc.oa.msg.entity;

import com.baomidou.mybatisplus.annotation.TableField;
import com.baomidou.mybatisplus.annotation.TableName;
import com.jc.oa.common.base.BaseEntity;
import com.jc.oa.common.base.handler.JsonbTypeHandler;
import lombok.Getter;
import lombok.Setter;

/**
 * 消息模板 (V6 sys_msg_template) —— 正文落库、变量契约在代码侧登记。
 * variables = JSON 数组字符串, 仅作存量展示; 保存/发送校验以 NotifyCatalog 为准。
 */
@Getter
@Setter
@TableName(value = "sys_msg_template", autoResultMap = true)
public class SysMsgTemplateEntity extends BaseEntity {

    /** 模板 key (唯一; 与 NotifyCatalog.Template.key 对应) */
    private String msgType;

    private String name;

    private String titleTpl;

    private String contentTpl;

    private String defaultTitle;

    private String defaultContent;

    @TableField(value = "variables", typeHandler = JsonbTypeHandler.class)
    private String variables;

    /** 0 启用 (V6 种子口径) */
    private Integer status;

    private String remark;
}
