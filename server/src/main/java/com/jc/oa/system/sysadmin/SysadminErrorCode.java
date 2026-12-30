package com.jc.oa.system.sysadmin;

import com.jc.oa.common.web.ErrorCode;
import java.util.Map;

/**
 * 系统管理 (D-auth) 写接口错误码 — SYS-01xx 段 (SYS-00xx 已被底座 SysManageErrorCode 占用)。
 * 校验语义以前端既有规则为权威 (SRC SysAdmin.vue:250-259 单源在 SysAccountDrawer/data 层),
 * 服务端同规则同序复核; 必填空值四条 (姓名/登录账号/初始密码/角色) 与前端逐字同文案,
 * 不落 COMMON-0001 (: 两轨同动作报错文案一致);
 * 账号唯一/角色唯一/预置不可删等复用底座 SYS-0010~0017, 不改底座枚举 (契约 §2 校验表)。
 */
public enum SysadminErrorCode implements ErrorCode {

    /** SYS-0101 登录账号格式 (^[a-z][a-z0-9._-]{2,31}$) */
    USERNAME_FORMAT("SYS-0101", "登录账号需字母开头、3~32 位，仅小写字母 / 数字 / . _ -"),

    /** SYS-0102 手机号格式 (若填须 11 位数字) */
    PHONE_FORMAT("SYS-0102", "手机号需为 11 位数字"),

    /** SYS-0103 初始/新密码长度 (建号与重置口径宽松于本人改密 §11.5, 照前端);
     */
    WEAK_INIT_PASSWORD("SYS-0103", "初始密码至少 6 位"),

    /** SYS-0104 角色编码格式 (^[a-z][a-z0-9_]*$) */
    ROLE_CODE_FORMAT("SYS-0104", "角色编码需小写字母开头，仅含小写字母 / 数字 / _"),

    /** SYS-0105 提交的权限点不在 sys_menu 功能点目录内 ({}=全部未知键列表, 权限目录根治 2026-10-22 起逐键列出) */
    POINT_UNKNOWN("SYS-0105", "存在不在权限目录内的功能点：{}"),

    /** SYS-0106 账号不存在 (逻辑删/未建) */
    USER_NOT_FOUND("SYS-0106", "账号不存在"),

    /** SYS-0107 角色不存在 (逻辑删/未建) */
    ROLE_NOT_FOUND("SYS-0107", "角色不存在"),

    /** SYS-0108 姓名必填 (建号/改号同拦, SRC saveUser 首行) */
    NAME_REQUIRED("SYS-0108", "姓名必填"),

    /** SYS-0109 登录账号必填 (仅建号) */
    USERNAME_REQUIRED("SYS-0109", "登录账号必填"),

    /** SYS-0110 角色必选 (仅建号) */
    ROLE_REQUIRED("SYS-0110", "角色必选"),

    /** SYS-0111 重置密码弱口令 2026-10-11: 从 SYS-0103 双参覆写拆出, 文案照前端重置弹窗) */
    WEAK_RESET_PASSWORD("SYS-0111", "新密码至少 6 位"),

    /** SYS-0112 字段 ACL 覆盖行: 提交了登记簿之外的字段键 (readKey 或 field 未登记, FA4) */
    FIELD_ACL_FIELD_UNKNOWN("SYS-0112", "存在未登记的字段配置项"),

    /** SYS-0113 字段 ACL 覆盖行: 态值不在 HIDE/MASK/VISIBLE 值域 (FA4) */
    FIELD_ACL_STATE_BAD("SYS-0113", "字段配置态值非法"),

    /** SYS-0114 字段 ACL 覆盖行并发首写撞 uk_sys_field_data (DupKeyGuard 翻译, FX4 先例; FA4) */
    FIELD_ACL_CONCURRENT("SYS-0114", "配置已被他人保存，请刷新后重试"),

    /** SYS-0115 字段 ACL 覆盖行: SYSTEM 类字段锁定不可建/改覆盖 (B1b §七-5: 主键是渲染骨架不是业务信息,
     *  Q-1 能力不强制唯一例外; 登记默认已折算 VISIBLE, 见 FieldAclRules) */
    FIELD_ACL_SYSTEM_LOCKED("SYS-0115", "系统键字段锁定，不可配置"),

    /** SYS-0116 账号数据域档位不在 1..6 词表 (governance §12.1) */
    DATA_SCOPE_INVALID("SYS-0116", "数据域档位不合法"),

    /** SYS-0117 档位=手动清单时勾选节点为空 */
    DATA_SCOPE_NODES_REQUIRED("SYS-0117", "手动清单模式下请至少勾选一个组织节点"),

    /** SYS-0118 显示名已被占用 —— 项目/合同行按显示名判「本人涉及」(ScopeRules.People.mine),
     *  同名账号会互相看到对方的数据, 故显示名在建号/改号时全局唯一 (2026-10-31 权限验收 P0) */
    NICKNAME_EXISTS("SYS-0118", "姓名已被其他账号使用（项目范围按姓名认定，重名会互相看到数据）"),

    /** SYS-0119 系统预置角色不可映射为岗位角色 (刀2 红线: 管理员/供应商等 is_preset 行,
     *  映射会随岗位变更批量换绑, 预置角色必须走显式授权面) */
    POST_ROLE_PRESET("SYS-0119", "系统预置角色不可设为岗位对应角色"),

    /** SYS-0120 已停用角色不可映射为岗位角色 (刀2 红线: 联动按映射换绑, 停用角色
     *  挂上岗位会让新到岗者拿到死角色) */
    POST_ROLE_DISABLED("SYS-0120", "已停用角色不可设为岗位对应角色"),

    /** SYS-0121 sys_field_data 载体写门面: bizObject 占 sysadmin. 权威命名空间 (2026-11-06 期②簇D;
     *  权限权威数据只走本域 SysadminStore, 消费域传入即程序性误用, 正常业务流不可达) */
    CARRIER_OBJ_LOCKED("SYS-0121", "载体 bizObject 不开放 sysadmin. 前缀 —— 权限权威数据只走 SysadminStore"),

    /** SYS-0122 角色权限配置工作汇报部门范围含不存在/已停用部门节点 */
    REPORT_DEPT_UNKNOWN("SYS-0122", "工作汇报部门范围包含不存在或已停用的部门：{}");

    /** uk 约束名 → 业务码 (DupKeyGuard 撞号翻译; FA4 覆盖行借 sys_field_data, 并发首写兜底) */
    public static final Map<String, ErrorCode> DUP_UKS = Map.of("uk_sys_field_data", FIELD_ACL_CONCURRENT);

    private final String code;
    private final String message;

    SysadminErrorCode(String code, String message) {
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
