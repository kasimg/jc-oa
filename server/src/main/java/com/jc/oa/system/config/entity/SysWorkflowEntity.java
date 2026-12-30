package com.jc.oa.system.config.entity;

import com.baomidou.mybatisplus.annotation.TableField;
import com.baomidou.mybatisplus.annotation.TableName;
import com.jc.oa.common.base.BaseEntity;
import com.jc.oa.common.base.handler.JsonbTypeHandler;
import lombok.Getter;
import lombok.Setter;

/**
 * 自定义工作流 (V31 sys_workflow, 系统配置-自定义工作流页签; 区别于通用引擎 flow_def)。
 * code = 抓包 id (WF-STL…), nodes = 有序节点 JSONB。
 */
@Getter
@Setter
@TableName(value = "sys_workflow", autoResultMap = true)
public class SysWorkflowEntity extends BaseEntity {

    private String code;

    private String name;

    /** 绑定业务 (结算申请/报销…) */
    private String biz;

    @TableField(value = "nodes", typeHandler = JsonbTypeHandler.class)
    private String nodes;

    /** 抓包 state「启用/停用」 */
    private Boolean enabled;
}
