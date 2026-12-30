package com.jc.oa.system.auth;

import com.jc.oa.common.web.ErrorCode;
import java.util.Map;

/**
 * 系统管理模块错误码 (scaffold-rbac) — 与 openspec/specs/_errors.md 同步登记。
 */
public enum SysManageErrorCode implements ErrorCode {

    /** SYS-0010 登录账号已存在 (BR-SYS-1 唯一) */
    USERNAME_EXISTS("SYS-0010", "登录账号已存在 —— 全局唯一"),

    /** SYS-0011 角色名称重复 (BR-SYS-3 唯一) */
    ROLE_NAME_EXISTS("SYS-0011", "角色名称已存在 —— 全局唯一"),

    /** SYS-0053 角色编码已存在 (role_key 冲突; 原先误挂 ROLE_NAME_EXISTS 配调用点覆盖文案, 纠正) */
    ROLE_CODE_EXISTS("SYS-0053", "角色编码已存在 —— 全局唯一"),

    /** SYS-0012 预置角色禁止删除 (BR-SYS-3) */
    PRESET_ROLE_UNDELETABLE("SYS-0012", "预置角色不可删除"),

    /** SYS-0013 角色已关联账号禁止删除 (BR-SYS-3) */
    ROLE_IN_USE("SYS-0013", "角色已关联账号, 不可删除 (可停用)"),

    /** SYS-0014 含子节点的菜单禁止删除 (BR-MENU-4) */
    MENU_HAS_CHILDREN("SYS-0014", "含子节点的菜单不可删除"),

    /** SYS-0015 菜单已被角色引用禁止删除 (BR-MENU-4) */
    MENU_REFERENCED("SYS-0015", "菜单已被角色权限引用, 不可删除 (可停用)"),

    /** SYS-0016 按钮级功能点预置, 不开放增删改 (BR-MENU-1) */
    MENU_PRESET_IMMUTABLE("SYS-0016", "按钮级功能点由系统预置, 不开放增删改"),

    /** SYS-0017 父角色校验失败 (BR-SYS-8: 预置不可声明父/父不可再有父) */
    INVALID_PARENT_ROLE("SYS-0017", "父角色不合法 (单级继承, 且预置角色不参与继承)"),

    /** SYS-0018 部门已关联账号禁止删除 */
    DEPT_IN_USE("SYS-0018", "部门已关联账号, 不可删除"),

    /** SYS-0019 含子部门禁止删除 */
    DEPT_HAS_CHILDREN("SYS-0019", "含子部门, 不可删除"),

    /** SYS-0020 同字典类型下键值重复 (BR-DICT-2) */
    DICT_VALUE_EXISTS("SYS-0020", "该字典下键值已存在"),

    /** SYS-0021 字典类型标识重复 */
    DICT_TYPE_EXISTS("SYS-0021", "字典类型标识已存在"),

    /** SYS-0022 模板变量不在白名单 (BR-MSG-10-2) */
    TEMPLATE_VAR_NOT_ALLOWED("SYS-0022", "存在不在白名单内的模板变量"),

    /** SYS-0023 字段标识在同业务对象下重复 (BR-FIELD-1) */
    FIELD_KEY_EXISTS("SYS-0023", "字段标识已存在"),

    /** SYS-0024 自定义字段值未定义/类型不符 (BR-FIELD-1) */
    FIELD_VALUE_INVALID("SYS-0024", "字段值未定义或类型不符");

    /** uk 约束名 → 业务码 (DupKeyGuard 撞号翻译; FX4; 两枚均为 partial index WHERE NOT deleted) */
    public static final Map<String, ErrorCode> DUP_UKS = Map.of(
            "uk_sys_role_key", ROLE_CODE_EXISTS,
            "uk_sys_role_name", ROLE_NAME_EXISTS);

    private final String code;
    private final String message;

    SysManageErrorCode(String code, String message) {
        this.code = code;
        this.message = message;
    }

    @Override
    public String code() {
        return code;
    }

    @Override
    public String message() {
        return message;
    }
}
