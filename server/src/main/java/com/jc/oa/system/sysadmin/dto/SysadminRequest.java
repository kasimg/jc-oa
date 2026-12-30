package com.jc.oa.system.sysadmin.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import java.util.List;
import java.util.Map;

/**
 * 系统管理写请求体 (契约 §2, 动作式端点)。
 *
 * <p>校验只做「类型 + id/enabled 在场」这一层 (失败 → COMMON-0001);
 * 必填空值 (姓名/登录账号/角色/初始密码) 与格式类规则 (账号/角色编码/手机号/密码长度)
 * 的权威都在 service —— 空值要回本域人话码 SYS-0108~0110、与前端
 * {@code SysAccountDrawer}/{@code SysRoleModal} 逐字同文案, 不落 COMMON-0001。</p>
 */
public final class SysadminRequest {

    private SysadminRequest() {
    }

    /** 建号: password 为初始口令 (≥6 位, 建号口径宽松于本人改密 §11.5);
     * mustChangePwd 缺省 = 强制首登改密 (现行契约), 显式 false 才免 (oa-src d216db5 同型) */
    public record UserCreate(
            String user, String name, String role,
            String phone, String email, String password, Boolean mustChangePwd) {
    }

    /** 改号: id 为 JSON number (§5-B2); enabled 必传 (表单状态开关) */
    public record UserUpdate(
            @NotNull Integer id, String name, String role,
            String phone, String email, @NotNull Boolean enabled) {
    }

    /** 启停: enabled 缺省 = 取反当前 */
    public record UserToggle(@NotNull Integer id, Boolean enabled) {
    }

    /** 管理员重置口令: mustChangePwd 仅为契约形状, 服务端恒置位强制首登改密 (翻案, 严于 oa-src) */
    public record UserResetPassword(@NotNull Integer id, String newPassword, Boolean mustChangePwd) {
    }

    /** 建角色 / 改角色共用 (改走 code 定位; 建时 code 可缺省由服务端现算 —— R2 自动发号, 预置角色禁改 code/base → 前端输入框 disabled) */
    public record RoleUpsert(
            String code, @NotBlank String name, @NotBlank String base,
            String parent, String desc) {
    }

    /** 角色启停: enabled 缺省 = 取反当前 */
    public record RoleToggle(@NotBlank String code, Boolean enabled) {
    }

    /** 删角色 (逻辑删): 预置与已挂账号者拒 */
    public record RoleDelete(@NotBlank String code) {
    }

    /** 存权限点: 树序自选点集, 不含父角色点 (前端面板只提交勾选叶);
     *  reportDeptIds = 工作汇报部门范围自选节点 id (null = 不改保留现值, 数组 = 整组替换) */
    public record RolePoints(@NotBlank String code, @NotNull List<String> points,
            List<String> reportDeptIds) {
    }

    /** 存字段 ACL 覆盖行 (FA4): fields 整行提交 (键 = {@code <readKey>.<field>}, 值 = 三态名),
     *  空表 = 删覆盖行 (回落基线默认); 未登记字段/非法态值服务端拒写 (SYS-0112/SYS-0113) */
    public record FieldAclSave(@NotBlank String code, @NotNull Map<String, String> fields) {
    }

    /** 存账号数据域 (V166): scope 1..6; scope=2 时 nodeIds 必填, 其余档清空清单 (SYS-0116/0117) */
    public record UserDataScopeSave(@NotNull Long userId, @NotNull Integer scope,
            List<Long> nodeIds) {
    }
}
