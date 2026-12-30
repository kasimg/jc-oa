package com.jc.oa.flow.service;

import static com.jc.oa.common.base.OaConstants.DASH;
import static com.jc.oa.common.base.OaConstants.EMPTY;

import com.jc.oa.flow.FlowConstants;
import com.jc.oa.flow.dto.FlowNodeView;
import java.util.List;
import java.util.Map;

/**
 * flow 域显示名映射 — 角色显示名活源 sys_role (R1: 死表 ROLE_LABELS 退役, 改查 roleNames,
 * 角色管理页改名即跟随); 状态中文与前端 flows.ts 同源。
 * 种子八类的 ico 图标名也在此硬映射 (V14 无 ico 列, 读侧组装, 兜底 'file')。
 */
public final class FlowTexts {

    /** 自动跳过留痕固定文案 (skip 现算依据, 契约 §1/§2) */
    public static final String SKIP_COMMENT = "条件不满足，自动跳过";

    /** 驳回重提留痕固定文案 (ver 现算依据, 契约 §1) */
    public static final String RESUBMIT_NOTE = "修改后重新提交";

    /** 催办留痕固定文案 (action=4,; 只催不动状态, 不进 steps 时间线) */
    public static final String URGE_COMMENT = "已催办";

    /** 实例状态中文 (0 审批中 1 已通过 2 已驳回 3 已撤回) */
    public static final String[] STATES = {"审批中", "已通过", "已驳回", "已撤回"};

    private static final Map<String, String> ICONS = Map.of(
            "FM-SEAL", "tag", "FM-BUY", "truck", "FM-TRIP", "send",
            "FM-BIZ-SUPPLY", "box", "FM-BIZ-RES", "truck", "FM-BIZ-SEAL", "tag",
            "FM-BIZ-HC", "users", "FM-BIZ-FIX", "clock");

    private FlowTexts() {
    }

    /** 节点审批人显示名 (flows.ts nodeRole): 角色码查 roleNames 活源 / 发起人部门负责人 / 指定人 */
    public static String nodeRole(FlowNodeView node, Map<String, String> roleNames) {
        if (node.who() == null) {
            return DASH;
        }
        if (FlowConstants.TARGET_ROLE.equals(node.who().kind())) {
            return roleNames.getOrDefault(node.who().val() == null ? EMPTY : node.who().val(), DASH);
        }
        return FlowConstants.TARGET_LEADER.equals(node.who().kind())
                ? FlowConstants.ROLE_LEADER_LABEL : FlowConstants.ROLE_ASSIGNEE_LABEL;
    }

    /** 快照留痕 role 反查: 按节点名在 nodes 里找, 查不到落「—」 (契约 §1 steps.role) */
    public static String roleOf(List<FlowNodeView> nodes, String nodeName, Map<String, String> roleNames) {
        return nodes.stream().filter(n -> nodeName.equals(n.n())).findFirst()
                .map(n -> nodeRole(n, roleNames)).orElse(DASH);
    }

    /** 类型图标 (读侧组装; 新建类型兜底 'file') */
    public static String icoOf(String code) {
        return ICONS.getOrDefault(code, "file");
    }
}
