package com.jc.oa.hros.approval.dto;

import com.fasterxml.jackson.annotation.JsonInclude;
import java.util.List;

/**
 * 通用控件设置 (刀3 表单设计器; 入参/出参单记录两用): name 控件名 (缺折默认名),
 * required 必填, hint 填写提示 (发起侧 placeholder), content 说明文字内容 (仅 note 控件消费)。
 * 长度闸 name≤30 / hint≤100 / content≤500 (ApprovalConstants), 归一在类型保存口。
 * 段 B 扩三 props: dictType (dictPick 绑 sys_dict 类型编码) / maxFiles (attach 数量上限,
 * 缺省折 ApprovalCtrlConstants.ATTACH_CTRL_MAX_DEFAULT) / children (lines 子控件配置)。
 * 其余类型恒 null, JSON 序列化跳过 (存量形状零影响)。
 */
@JsonInclude(JsonInclude.Include.NON_NULL)
public record ApprovalCtrlProps(
        String name,
        Boolean required,
        String hint,
        String content,
        String dictType,
        Integer maxFiles,
        List<Child> children) {

    /** lines 子控件条目 (t = 子控件实例 key: 首例裸类型键 / 续例 <type>#n, 类型分派走
     *  ApprovalCustomTypeMapping.typeOf; 白名单 ApprovalCtrlConstants.LINES_CHILD_POOL;
     *  实例 key 唯一由保存口闸保证 —— 行对象子键即 t) */
    @JsonInclude(JsonInclude.Include.NON_NULL)
    public record Child(
            String t,
            String name,
            Boolean required,
            String dictType,
            Integer maxFiles) {
    }
}
