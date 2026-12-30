package com.jc.oa.common.permission;

import com.fasterxml.jackson.annotation.JsonFilter;
import java.util.List;

/**
 * 脱敏链 fail-fast 消息单点。
 * 调用点 {@code throw new IllegalStateException(PermissionTexts.xxx(...))};
 * MaskParityTest 探针钉 "JsonFilter"/"PolicyKey"/"未登记" 关键词, 改模板别丢。
 * 模板本体在本文件 = 定义文件本体, 照硬规定豁免②免罚。
 */
public final class PermissionTexts {

    /** @PolicyKey 多键 (filter 无法从多键确定判定规则) */
    public static String policyKeyMustBeSingle(String className) {
        return String.format("%s 是脱敏 DTO, @PolicyKey 必须单键 (filter 无法从多键确定判定规则)", className);
    }

    /** 带 @Masked 却没 @PolicyKey (filter 无法确定读键) */
    public static String policyKeyMissing(String className) {
        return String.format("%s 带 @Masked 字段却没 @PolicyKey —— filter 无法确定读键, 拒绝序列化", className);
    }

    /** 带 @Masked 却没 @JsonFilter (HIDE 静默失效, 首次序列化拒发) */
    public static String filterMissing(String className) {
        return String.format("%s 带 @Masked 字段却没 @%s(\"%s\") —— HIDE 字段会静默失效, 拒绝序列化",
                className, JsonFilter.class.getSimpleName(), PermissionConstants.FILTER_ID);
    }

    /** 读键未登记进 policy (filter 侧与 modifier 侧共用) */
    public static String readKeyUnregistered(String className, String readKey) {
        return String.format("%s 的 @PolicyKey 读键未登记: %s", className, readKey);
    }

    /** 字段 ACL 基线行 data 不是合法 JSON (RoleView.baselineStatesOf 装载闸, 损坏不许静默放行) */
    public static String fieldAclDataCorrupt() {
        return "字段 ACL 基线行 data 不是合法 JSON";
    }

    /** 字段 ACL 基线行含非法三态值 (RoleView.baselineStatesOf 装载闸, 词表非法不许静默放行) */
    public static String fieldAclModeBad(String value) {
        return String.format("字段 ACL 基线行含非法三态值: %s", value);
    }

    /** policy 要求了尚未落地的行谓词 scope (BootstrapNarrower 构造期闸) */
    public static String scopePredicateMissing(List<String> gaps) {
        return String.format("权限矩阵要求了尚未落地的行谓词 scope, 拒绝启动:%n  %s",
                String.join("\n  ", gaps));
    }

    // ---------- 权限矩阵装载/自检文案 (PermissionPolicy 单点) ----------

    /** 装载失败 (classpath 读不出) */
    public static String policyLoadFail(String resource) {
        return String.format("权限矩阵 %s 装载失败, 拒绝启动", resource);
    }

    /** JSON 解析失败 (测试入参路径) */
    public static String policyParseFail() {
        return "权限矩阵 JSON 解析失败, 拒绝启动";
    }

    /** 装载完成摘要 (log.info {} 占位走 SLF4J 原生) */
    public static final String LOG_LOADED = "权限矩阵装载完成: {} 个读键 / {} 个写端点 / {} 个功能点 / {} 条 WARN";
    /** 未挂功能点 WARN 清单 */
    public static final String LOG_PENDING_POINTS = "[权限 WARN 清单] {} 个写端点未挂功能点 (批 3 清零): {}";

    /** 自检汇总失败 (problems 逐行拼接) */
    public static String auditFail(List<String> problems) {
        return String.format("权限矩阵自检失败:%n  %s", String.join("\n  ", problems));
    }

    /** mine 键缺谓词 gap 行 (非 mine 键的 scope 展示行) */
    public static String scopeLine(String key, String scope) {
        return String.format("%s → scope=%s", key, scope);
    }

    public static String auditProjectScopeKey(String key) {
        return String.format("projectScopeKeys 引用了未登记的读键: %s", key);
    }

    public static String auditMoneyExemptKey(String key) {
        return String.format("moneyExempt 引用了未登记的读键: %s", key);
    }

    public static String auditFieldAclKey(String key) {
        return String.format("fieldAcl 引用了未登记的读键: %s", key);
    }

    public static String auditFieldAclEmpty(String key) {
        return String.format("fieldAcl[%s] 三栏全空 (无登记字段就不该登记)", key);
    }

    public static String auditScopeBad(String key, String scope) {
        return String.format("读键 %s 的 scope 非法: %s", key, scope);
    }

    public static String auditRolesEmpty(String key) {
        return String.format("读键 %s 的 readRoles 为空 (不可读键应整键不登记, 而不是登记成空名单)", key);
    }

    public static String auditWritePath(String path) {
        return String.format("写端点键必须是 /api/ 开头的路径: %s", path);
    }

    public static String auditWriteDead(String path) {
        return String.format("写端点 %s 既无基线也无功能点, 等于谁都写不了", path);
    }

    /** mine 键缺行谓词登记 (装载期 gap 清单行) */
    public static String scopeMineNoPredicate(String key) {
        return String.format("%s → scope=mine 但 ScopeRules 无谓词登记", key);
    }

    private PermissionTexts() {
    }
}
