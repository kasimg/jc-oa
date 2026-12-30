package com.jc.oa.flow.entity;

import com.baomidou.mybatisplus.annotation.TableField;
import com.baomidou.mybatisplus.annotation.TableName;
import com.jc.oa.common.base.AppendOnlyEntity;
import com.jc.oa.common.base.handler.JsonbTypeHandler;
import lombok.Getter;
import lombok.Setter;

/**
 * 流程定义 (V14 flow_def) — append-only: 保存即插 version=max+1 新行, 在途单走快照,
 * 升版只对新单生效 (uk form_id+version)。nodes JSONB 直存前端形状
 * [{n,who:{kind,val?},mode,act,when?:{field,op,val},sla?,notify}]。
 */
@Getter
@Setter
@TableName(value = "flow_def", autoResultMap = true)
public class FlowDefEntity extends AppendOnlyEntity {

    private Long formId;

    /** 1 起的版本号, 保存即 +1 */
    private Integer version;

    /** 节点数组 JSON 串 */
    @TableField(typeHandler = JsonbTypeHandler.class)
    private String nodes;

    /** 业务钩子配置 JSON 串 (HK1, V49): [{event:'approved'|'rejected', bean:'<springBeanName>'}]; 随版本快照 */
    @TableField(typeHandler = JsonbTypeHandler.class)
    private String hooks;
}
