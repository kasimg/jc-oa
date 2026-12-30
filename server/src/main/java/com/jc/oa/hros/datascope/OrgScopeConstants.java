package com.jc.oa.hros.datascope;

/** 组织数据域档位常量 (sys_user.data_scope, permission-governance §12.1; 枚举对齐若依原语义) */
public final class OrgScopeConstants {

    /** 全部 (默认, 零行为变化) */
    public static final int SCOPE_ALL = 1;
    /** 手动清单 (sys_user_scope_node 勾选节点子树并集) */
    public static final int SCOPE_MANUAL = 2;
    /** 本部门 */
    public static final int SCOPE_DEPT = 3;
    /** 本部门及以下 */
    public static final int SCOPE_DEPT_SUBTREE = 4;
    /** 仅个人 (行归属员工 = 自己) */
    public static final int SCOPE_OWN = 5;
    /** 所在分公司子树 (挂点向上最近边界节点子树; 无边界祖先 = 全部) */
    public static final int SCOPE_BRANCH = 6;

    /** admin 角色键 (单源 SysadminConstants.ADMIN_ROLE; common/hros 不可引 system, 双处字面量由金矩阵 11 基线钉) */
    public static final String ADMIN_ROLE_KEY = "admin";

    /** mapper @Param 名 (OrgScopeRefMapper #{} 引用) */
    public static final String PARAM_USER_ID = "userId";

    private OrgScopeConstants() {
    }
}
