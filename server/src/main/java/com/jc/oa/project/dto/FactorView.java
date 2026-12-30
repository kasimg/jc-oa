package com.jc.oa.project.dto;

/** 因子池行出参 ({id,code,label,dictType,semantic,sortNo,active,locked})。id = 行 id (写端点 factorDel/factorSave 定位键); locked = 种子因子锁改删。 */
public record FactorView(String id, String code, String label, String dictType, String semantic,
        int sortNo, boolean active, boolean locked) {
}
