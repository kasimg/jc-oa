package com.jc.oa.hros.adminass.dto;

/**
 * 资产台账行视图 (分页/写端点回显共用)。
 * holderName 由调用方从员工维表带入 (缺失折空串, 同薪酬口径; 闲置/报废 = 空);
 * 类别/状态词面走枚举 textOf 单源 (脏码折空串不炸列表)。
 */
public record AdminAssetView(
        Long id,
        String assetNo,
        String assetName,
        Integer category,
        String categoryText,
        Integer status,
        String statusText,
        Long holderEmployeeId,
        String holderName,
        String remark) {
}
