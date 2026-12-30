package com.jc.oa.hros.approval.enums;

/**
 * 字符串键枚举公共形状 (nodes JSONB 的 kind/mode/source 词面键): ofKey 查找循环单源。
 * 键枚举无 DB 码值, 不参与 ApprovalCodedEnum 码文案族。
 */
public interface ApprovalKeyedEnum {

    String key();

    /** 键 → 枚举 (可空语义: null / 未登记键 → null, 调用方闸) */
    static <E extends Enum<E> & ApprovalKeyedEnum> E ofKey(Class<E> type, String key) {
        for (E value : type.getEnumConstants()) {
            if (value.key().equals(key)) {
                return value;
            }
        }
        return null;
    }
}
