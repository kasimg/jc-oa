package com.jc.oa.hros.approval.enums;

/**
 * 路由节点选人来源 (V145/V158 nodes[].source), 对齐企微选人方式的裁剪集:
 * members=指定成员 (userIds) / dept_leader=部门负责人派生 (申请人部门 leader_emp_id)
 * / applicant_choice=申请人自选 (apply 请求 approverUserIds 按序消耗);
 * V158 扩: dept_leader_chain=连续多级负责人 (level 级, 自申请人部门逐级向上) /
 * tag=指定标签 (labelIds 命中绑定表的员工) / applicant_self=申请人本人 (cc 常用);
 * V163 扩 (F3 第 7 种): dept_tag=指定部门中带指定标签 (deptIds × tagIds 交集, 仅直属);
 * 本刀扩 (第 8 种): dept_subtree=指定部门含下级 (勾选部门子树展开后全员, 载荷复用 deptIds);
 * 主数据删除刀扩 (第 9 种): role=指定角色 (roleKeys CSV, 提交时按角色当前启用账号展开)。
 */
public enum ApprovalNodeSourceEnum implements ApprovalKeyedEnum {

    MEMBERS("members", "指定成员"),
    DEPT_LEADER("dept_leader", "部门负责人"),
    APPLICANT_CHOICE("applicant_choice", "申请人自选"),
    DEPT_LEADER_CHAIN("dept_leader_chain", "连续多级负责人"),
    TAG("tag", "指定标签"),
    APPLICANT_SELF("applicant_self", "申请人本人"),
    DEPT_TAG("dept_tag", "指定部门中带指定标签"),
    DEPT_SUBTREE("dept_subtree", "指定部门（含下级）"),
    ROLE("role", "指定角色");

    private final String key;
    private final String text;

    ApprovalNodeSourceEnum(String key, String text) {
        this.key = key;
        this.text = text;
    }

    @Override
    public String key() {
        return key;
    }

    public String text() {
        return text;
    }

    /** 键值解析 (越界 null, 调用方闸) */
    public static ApprovalNodeSourceEnum ofKey(String key) {
        return ApprovalKeyedEnum.ofKey(ApprovalNodeSourceEnum.class, key);
    }
}
