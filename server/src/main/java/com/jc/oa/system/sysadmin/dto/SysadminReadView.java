package com.jc.oa.system.sysadmin.dto;

import com.fasterxml.jackson.annotation.JsonInclude;
import com.fasterxml.jackson.annotation.JsonProperty;
import java.util.List;
import java.util.Map;
import com.jc.oa.system.SystemConstants;

/**
 * 系统管理读形状 (契约 §1-B ~ §1-F) — 逐键照 {@code docs/api-samples} 抓包, 键序 = record 组件序。
 *
 * <p>两个刻意的形状选择:
 * ① 账号/用户 id 用 {@code Integer} 而非 Long —— 全局 {@code JacksonConfig} 把 Long 序列化成字符串,
 * 而抓包该字段是 JSON number、前端拿它作 {@code :key} 与定位用 (§5-B2);
 * ② 时间戳一律在 service 侧预格式化成 String (抓包 {@code lastLoginAt} 是 ISO-8601 UTC、
 * {@code logs[].at} 是 {@code yyyy-MM-dd HH:mm}), 绕开全局 LocalDateTime 格式 (§1-B 注)。</p>
 */
public final class SysadminReadView {

    private SysadminReadView() {
    }

    /** §1-B users 行 (15 键; supplierName 为 2026-10-20 新增, 供应商账号标注所属供应商) */
    public record UserRow(Integer id, String username, String displayName, String role, String type,
            String supplierId, String supplierName, String phone, String email, boolean enabled,
            boolean locked, String lastLoginAt, String createdAt, String createdBy,
            List<UserLog> logs) {
    }

    /** 账号字段级留痕 (新→旧) */
    public record UserLog(String at, String who, String field, String from, String to) {
    }

    /** 账号组织数据域 (V166; scope 语义 = hros OrgScopeConstants / governance §12.1) */
    public record UserDataScope(Long userId, String username, String nickname, Integer scope,
            List<Long> nodeIds) {
    }

    /** §1-B 响应体 */
    public record UsersResponse(List<UserRow> users, List<RoleOption> roles) {
    }

    /** 账号表单的角色下拉项 */
    public record RoleOption(String code, String name, boolean enabled) {
    }

    /** §1-C tree 节点: group 仅目录节点出, children 仅非叶子出 (抓包叶子无该键); enabled = sys_menu 停用态 (UI10 停用菜单汇总) */
    @JsonInclude(JsonInclude.Include.NON_NULL)
    public record PermNode(String k, String t, Boolean group, boolean enabled, List<PermNode> children) {
    }

    /** §1-C roles 行: parent 键仅自定义角色出 (预置角色键缺席, 抓包一致) */
    @JsonInclude(JsonInclude.Include.NON_NULL)
    public record RoleRow(String base, String code, String desc, String name, String parent,
            List<String> points, List<String> reportDeptIds, boolean preset, boolean enabled,
            @JsonProperty(SystemConstants.VERSION_SUFFIX) Integer v, int users, List<String> inherited,
            List<String> children, Resolved resolved) {
    }

    /** 有效权限 (父 points ∪ 自选), 前端 rolePoints 同语义 */
    public record Resolved(String code, String base, String name, boolean money, String scope,
            List<String> can, List<String> menus, String parent, boolean enabled, boolean preset) {
    }

    /** §1-C bases 目录行 */
    public record BaseRow(String code, String name, String scope, boolean money) {
    }

    /** §1-C 响应体 */
    public record RolesResponse(List<PermNode> tree, List<RoleRow> roles, List<BaseRow> bases) {
    }

    /** §1-D user 子对象 (8 键; 键名是抓包的 mustChangePwd, 与 /api/auth/me 不同名, §5-B1) */
    public record MeUser(Integer id, String username, String displayName, String role, String type,
            String supplierId, String lastLoginAt, boolean mustChangePwd) {
    }

    /** §1-D role 子对象 */
    public record MeRole(String code, String base, String name, boolean money, String scope,
            List<String> can, List<String> menus) {
    }

    /** §1-D 响应体 */
    public record SysadminMeView(MeUser user, MeRole role, Map<String, List<String>> menuMatrix,
            Map<String, String> roleNames, List<String> writable, boolean custVisible) {
    }

    /** §1-E 响应体 */
    public record EntryResponse(boolean portal, int mainPort, int port) {
    }

    /** §1-F bootstrap menuTree 行 (55 行: 6 分组 + 49 菜单) */
    public record MenuTreeRow(String id, String pid, String name, String path, String ico,
            Integer ord, boolean enabled, @JsonProperty(SystemConstants.VERSION_SUFFIX) Integer v) {
    }

    /** FA4 字段 ACL 配置视图 (角色覆盖行 + 全登记字段生效态/来源层, FA5 界面直吃) */
    public record FieldAclView(String role, String base, boolean money,
            List<FieldEntry> override, List<FieldStateRow> fields) {
    }

    /** 覆盖行原文条目 (key = {@code <readKey>.<field>}, 值 = 显式三态; 保存回灌的直写形状) */
    public record FieldEntry(String key, String state) {
    }

    /** 登记字段生效行: state = resolve 结果, source = 来源层 (override/baseline/registered),
     *  category = 二级分类 (FieldAclCategoryConstants 值域, 空 null = 未分类; B1b §七 Q-3 配置面分组/筛选) */
    public record FieldStateRow(String readKey, String field, String state, String source, String category) {
    }
}
