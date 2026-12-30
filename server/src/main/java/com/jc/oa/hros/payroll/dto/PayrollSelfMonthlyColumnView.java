package com.jc.oa.hros.payroll.dto;

import java.math.BigDecimal;

/**
 * 门户自助工资条列视图 (V121 收尾刀, 加项/扣项分组展示用)。
 * 列名/金额取生成时点快照 (不受后续改名影响); itemCategory 取项目主档现值 ——
 * 仅服务展示分组、不参与任何金额语义, 项目已删折 null (词面折空串, 同 textOf 口径)。
 */
public record PayrollSelfMonthlyColumnView(
        Long itemId,
        String itemName,
        Integer itemCategory,
        String itemCategoryText,
        BigDecimal amount) {
}
