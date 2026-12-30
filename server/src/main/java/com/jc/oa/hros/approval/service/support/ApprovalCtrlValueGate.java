package com.jc.oa.hros.approval.service.support;

import com.jc.oa.common.base.OaConstants;
import com.jc.oa.common.base.OaTexts;
import com.jc.oa.common.base.OaTime;
import com.jc.oa.common.base.handler.OaJsonb;
import com.jc.oa.hros.approval.ApprovalConstants;
import com.jc.oa.hros.approval.ApprovalCtrlConstants;
import com.jc.oa.hros.approval.ApprovalErrorCode;
import com.jc.oa.hros.approval.dto.ApprovalCtrlProps;
import com.jc.oa.hros.approval.mapping.ApprovalCustomTypeMapping;
import java.math.BigDecimal;
import java.util.LinkedHashMap;
import java.util.Map;

/**
 * 值控件格式/存在性闸 (段 B 从 ApprovalCustomCtrlSupport 拆件, 300 行闸): 长度/数字/日期
 * 分派 + 绑定件值闸 (旧三件 exists 原样 / dictPick 选项 ∈ 启用项 / 实体件 JSON {id,name}
 * 权威化 —— name 换库行当前名)。BindingChecker 接口随迁, 实现方 ApprovalCtrlBindingGate。
 */
public final class ApprovalCtrlValueGate {

    private ApprovalCtrlValueGate() {
    }

    /**
     * 绑定控件闸: 旧三件 (member/dept/leaveType) 走 exists 值原样; 段 B 新绑定件
     * (dictPick/project/coAccount) 走 resolve —— 值在绑定的源表内存在时返回服务端权威
     * 显示名 (dictPick 回选项文本 / project 回项目名 / coAccount 回「主体·银行·账号」),
     * 不存在回 null。静态工具类不沾 bean, 由调用方 (ApprovalFactory) 注入 RefMapper 投影。
     */
    public interface BindingChecker {
        boolean exists(String control, String value);

        /** dictPick 传绑定类型编码 (props.dictType), project/coAccount 传 null */
        String resolve(String control, String value, String dictType);
    }

    /** 值格式闸 (按实例 id 取类型分派; 未知类型兜 text 口径 —— 池值域闸在类型保存口) */
    public static void validateValue(String k, String name, String value, ApprovalCtrlProps m,
            BindingChecker binding) {
        String type = ApprovalCustomTypeMapping.typeOf(k);
        int max = switch (type) {
            case ApprovalConstants.CUSTOM_CONTROL_TEXT -> ApprovalConstants.CTRL_TEXT_MAX;
            case ApprovalConstants.CUSTOM_CONTROL_TEXTAREA -> ApprovalConstants.CTRL_TEXTAREA_MAX;
            case ApprovalConstants.CUSTOM_CONTROL_NUMBER -> ApprovalConstants.CTRL_NUMBER_MAX;
            case ApprovalCtrlConstants.CUSTOM_CONTROL_PROJECT,
                    ApprovalCtrlConstants.CUSTOM_CONTROL_CO_ACCOUNT,
                    ApprovalCtrlConstants.CUSTOM_CONTROL_BASE ->
                    ApprovalCtrlConstants.CTRL_ENTITY_VALUE_MAX;
            default -> ApprovalConstants.CTRL_TEXT_MAX;
        };
        if (value.length() > max) {
            throw ApprovalErrorCode.CTRL_INVALID.of(String.format(
                    ApprovalConstants.TEXT_CTRL_OVER, name, max));
        }
        if (ApprovalConstants.CUSTOM_CONTROL_NUMBER.equals(type)) {
            try {
                new BigDecimal(value);
            } catch (NumberFormatException e) {
                throw ApprovalErrorCode.CTRL_INVALID.of(String.format(
                        ApprovalConstants.TEXT_CTRL_NOT_NUMBER, name));
            }
        }
        if (ApprovalConstants.CUSTOM_CONTROL_DATE.equals(type)
                && OaTime.parseDate(value) == null) {
            throw ApprovalErrorCode.CTRL_INVALID.of(String.format(
                    ApprovalConstants.TEXT_CTRL_DATE_INVALID, name));
        }
        // 绑定三控件 (控件化刀1): 值须可解析且在绑定的源表内存在; 同型多实例同源
        if (binding != null && isBoundControl(type) && !binding.exists(type, value)) {
            throw ApprovalErrorCode.CTRL_INVALID.of(String.format(boundInvalidText(type), name));
        }
        // 段 B 绑定件: dictPick 值 ∈ 绑定类型启用项 (存在性闸, 文本快照不改写)
        if (binding != null && ApprovalCtrlConstants.CUSTOM_CONTROL_DICT_PICK.equals(type)
                && binding.resolve(type, value, m == null ? null : m.dictType()) == null) {
            throw ApprovalErrorCode.CTRL_INVALID.of(String.format(
                    ApprovalCtrlConstants.TEXT_CTRL_DICT_VALUE_INVALID, name));
        }
    }

    /** 实体控件判 (project/coAccount/base) */
    public static boolean isEntityControl(String type) {
        return ApprovalCtrlConstants.CUSTOM_CONTROL_PROJECT.equals(type)
                || ApprovalCtrlConstants.CUSTOM_CONTROL_CO_ACCOUNT.equals(type)
                || ApprovalCtrlConstants.CUSTOM_CONTROL_BASE.equals(type);
    }

    /**
     * 实体控件值权威化 (project/coAccount/base): 请求值 = JSON {id,name}; 解析坏 = 形状拒;
     * id 经绑定闸复核在库 (不存在 = 拒人话), 返回服务端权威 JSON —— name 换库行当前名
     * (删行/改名后旧单快照仍可读, 重提新单带新名)。binding null = 测试口径原值放行。
     */
    public static String resolveEntity(String type, String value, String name,
            BindingChecker binding) {
        Map<String, Object> row;
        try {
            row = OaJsonb.readMap(value);
        } catch (RuntimeException e) {
            throw ApprovalErrorCode.CTRL_INVALID.of(String.format(
                    ApprovalCtrlConstants.TEXT_CTRL_ENTITY_SHAPE_INVALID, name));
        }
        if (!(row.get(ApprovalCtrlConstants.ENTITY_ID_KEY) instanceof String id)
                || !OaTexts.hasText(id)) {
            throw ApprovalErrorCode.CTRL_INVALID.of(String.format(
                    ApprovalCtrlConstants.TEXT_CTRL_ENTITY_SHAPE_INVALID, name));
        }
        if (binding == null) {
            return value;
        }
        String authoritativeName = binding.resolve(type, id, null);
        if (authoritativeName == null) {
            throw ApprovalErrorCode.CTRL_INVALID.of(String.format(entityInvalidText(type), name));
        }
        Map<String, Object> out = new LinkedHashMap<>();
        out.put(ApprovalCtrlConstants.ENTITY_ID_KEY, id);
        out.put(ApprovalCtrlConstants.ENTITY_NAME_KEY, authoritativeName);
        return OaJsonb.write(out);
    }

    /** resolve 型闸拒因 (project/coAccount/base 各自人话) */
    private static String entityInvalidText(String type) {
        return switch (type) {
            case ApprovalCtrlConstants.CUSTOM_CONTROL_PROJECT -> ApprovalCtrlConstants.TEXT_CTRL_PROJECT_INVALID;
            case ApprovalCtrlConstants.CUSTOM_CONTROL_CO_ACCOUNT ->
                    ApprovalCtrlConstants.TEXT_CTRL_CO_ACCOUNT_INVALID;
            default -> ApprovalCtrlConstants.TEXT_CTRL_BASE_INVALID;
        };
    }

    /** 绑定三控件判 */
    private static boolean isBoundControl(String type) {
        return ApprovalConstants.CUSTOM_CONTROL_MEMBER.equals(type)
                || ApprovalConstants.CUSTOM_CONTROL_DEPT.equals(type)
                || ApprovalConstants.CUSTOM_CONTROL_LEAVE_TYPE.equals(type);
    }

    /** 绑定值闸拒因 (带控件名) */
    private static String boundInvalidText(String type) {
        return switch (type) {
            case ApprovalConstants.CUSTOM_CONTROL_MEMBER -> ApprovalConstants.TEXT_CTRL_MEMBER_INVALID;
            case ApprovalConstants.CUSTOM_CONTROL_DEPT -> ApprovalConstants.TEXT_CTRL_DEPT_INVALID;
            default -> ApprovalConstants.TEXT_CTRL_LEAVE_TYPE_INVALID;
        };
    }

    /** 值收敛: 字符串修剪; 数字载荷 (防御性) 折串; 其余形状 = 未填 */
    public static String valueOf(Object v) {
        if (v instanceof String s) {
            return OaTexts.text(OaTexts.trim(s));
        }
        if (v instanceof Number n) {
            return String.valueOf(n);
        }
        return OaConstants.EMPTY;
    }
}
