package com.jc.oa.flow.dto;

import com.fasterxml.jackson.annotation.JsonProperty;

/**
 * 流程节点定义 (前端 FlowNodeDef 同形, JSONB 快照直存)。
 * who/when 为可选嵌套对象 (缺 when = 无条件恒真; 缺 who.val = leader 类);
 * notifyOpt 是 JSON 键 notify (Object.notify 占名, record 组件须避让)。
 */
public record FlowNodeView(String n, Who who, String mode, String act, When when, Integer sla,
        @JsonProperty("notify") String notifyOpt) {

    /** 审批人 {kind: role|user|leader, val?} */
    public record Who(String kind, String val) {
    }

    /** 跳转条件 {field, op, val} */
    public record When(String field, String op, String val) {
    }
}
