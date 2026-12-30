package com.jc.oa.hros.approval.enums;

import com.jc.oa.common.base.OaConstants;

/**
 * 值域枚举公共形状 (int 码 + 中文文案配对): ofCode/textOf 查找循环单源。
 * 各枚举实现后保留一行静态委托 —— Java 静态方法不随继承走, 调用点词面不变
 * (域内 ErrorCode/Mapping/Service 等消费方零改动); Action 的 textOf 因「null = 未处理」
 * 专属词面不收编, 仍走自有实现。
 */
public interface ApprovalCodedEnum {

    int code();

    String text();

    /** 码 → 枚举 (可空语义: null / 未登记码 → null, 调用方闸) */
    static <E extends Enum<E> & ApprovalCodedEnum> E ofCode(Class<E> type, Integer code) {
        if (code == null) {
            return null;
        }
        for (E value : type.getEnumConstants()) {
            if (value.code() == code) {
                return value;
            }
        }
        return null;
    }

    /** 码 → 文案 (DB CHECK 已限定值域, 未登记码兜空串不炸展示) */
    static <E extends Enum<E> & ApprovalCodedEnum> String textOf(Class<E> type, Integer code) {
        E found = ofCode(type, code);
        return found == null ? OaConstants.EMPTY : found.text();
    }
}
