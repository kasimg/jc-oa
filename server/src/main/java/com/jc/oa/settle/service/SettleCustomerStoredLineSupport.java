package com.jc.oa.settle.service;

import com.jc.oa.settle.entity.SettleCustomerLineEntity;
import com.jc.oa.settle.mapping.SettleCustomerMapping;
import java.util.Map;

/**
 * 客户结算旧明细行归属定位 (自 SettleCustomerValidator 拆出守文件行数上限):
 * 行归属定位键、模板规范键。
 */
final class SettleCustomerStoredLineSupport {

    private SettleCustomerStoredLineSupport() {
    }

    /** 行归属定位键 (客户计价行 id 优先, 存量回退 pricingKey/5 元组) */
    static String lineOriginKey(SettleCustomerLineEntity line) {
        if (line.getCustomerPricingId() != null) {
            return String.valueOf(line.getCustomerPricingId());
        }
        return SettleCustomerMapping.pricingKeyOf(line);
    }

    /** 原行在当前模板中的规范键 (定位键命中模板用模板规范键, 否则用原定位键) */
    static String canonicalOf(SettleCustomerLineEntity line,
            Map<String, SettleCustomerTemplateQuery.Row> rows) {
        String origin = lineOriginKey(line);
        SettleCustomerTemplateQuery.Row row = rows.get(origin);
        return row == null ? origin : SettleCustomerTemplateQuery.keyOf(row);
    }
}
