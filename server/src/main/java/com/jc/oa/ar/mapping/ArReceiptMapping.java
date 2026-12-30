package com.jc.oa.ar.mapping;

import com.jc.oa.ar.dto.ArReceiptView;
import com.jc.oa.ar.entity.FinReceivableReceiptEntity;
import com.jc.oa.common.base.OaTexts;
import com.jc.oa.common.base.OaTime;
import java.time.LocalDate;

/**
 * 客户回款到账记录 → 读视图映射 (reconcile ticket 05): 金额两位小数十进制字符串,
 * 实际到账月由 received_on 直接取自然月 (不随操作时间漂移)。
 */
public final class ArReceiptMapping {

    private ArReceiptMapping() {
    }

    public static ArReceiptView view(FinReceivableReceiptEntity r, String customer, String customerShort,
            String proj) {
        return new ArReceiptView(r.getId() == null ? "" : String.valueOf(r.getId()),
                OaTexts.text(r.getReceivableCode()), OaTexts.text(customer), OaTexts.text(customerShort),
                OaTexts.text(proj), ArMapping.moneyOut(r.getAmount()),
                ArMapping.date(r.getReceivedOn()), receivedMonth(r.getReceivedOn()),
                r.getBatchId() == null ? "" : String.valueOf(r.getBatchId()),
                OaTexts.text(r.getOperatorName()), ArMapping.dateTime(r.getCreatedAt()));
    }

    private static String receivedMonth(LocalDate receivedOn) {
        return receivedOn == null ? "" : OaTime.MONTH.format(receivedOn);
    }
}
