package com.jc.oa.hros.approval.dto;

import java.util.List;
import java.util.Map;

/**
 * 审批流程模板行视图 (V170 建, V172 扩 controls/meta, 控件化刀1 扩 component/preset/fields,
 * 刀3 扩 sort): formType 即对外审批类型码 (预设行 = 内置 19 码, 用户行 = 2000+)。controls =
 * 通用控件清单按设计器排序 (预设行恒空 —— 组件字段组走 fields); meta = 控件设置 (缺省键折
 * 默认值)。component = 业务组件键 (NULL = 纯自定义); preset = 系统预设行; fields = 组件字段
 * 能力表 (仅 preset 行注入, ApprovalComponentEnum 单源动态折出, DB 不存); sort = 列表手工
 * 排序 (NULL = 未排过, 前端折尾部)。controlsFirst = 控件区排在业务字段组之前 (ext 缺键/
 * false = 字段组在上, 存量口径)。launchable = 发起清单判据 (自建型 2000+ 看 enabled, 预设型
 * 看 apply_hidden 取反, 退役恒 false; 单源折在 Mapping, 前端只认此字段)。retired = 流程
 * 退役 (V279: 只影响流程设计清单与发起下拉可见性, 提交口不读)。endRequired = 结束日期必填
 * (ApprovalTypeEnum 单源, 纯自定义型恒 false)。
 */
public record ApprovalCustomTypeView(
        Long id,
        Integer formType,
        String name,
        String remark,
        Boolean enabled,
        List<String> controls,
        Map<String, ApprovalCtrlProps> meta,
        String component,
        Boolean preset,
        Integer sort,
        List<ComponentFieldView> fields,
        boolean controlsFirst,
        boolean launchable,
        boolean retired,
        boolean endRequired) {

    /**
     * 组件字段能力条目 (ApprovalComponentEnum.ComponentField 的视图镜像; web 刀2 设计器
     * 画组件卡片与字段改名白名单消费)。
     */
    public record ComponentFieldView(
            String key,
            String name,
            Boolean renameable,
            Boolean requiredLocked,
            Boolean input) {
    }
}
