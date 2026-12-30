package com.jc.oa.settle.service;

import static com.jc.oa.common.base.OaTexts.nvl;
import static com.jc.oa.common.base.OaTexts.trim;

import com.jc.oa.settle.SettleConstants;
import com.jc.oa.settle.SettleErrorCode;
import com.jc.oa.settle.entity.SettleBillEntity;
import java.util.Set;
import org.springframework.stereotype.Component;

/**
 * 结算单作废校验 (/bill-void): 状态闸 {待上传, 待财务确认, 待付款, 已驳回, 支付失败} → STL-0002;
 * 净已付为零 → STL-0047; 意见必填 → STL-0003。
 */
@Component
public class SettleBillVoidValidator {

    private static final Set<Integer> VOIDABLE = Set.of(
            SettleConstants.BILL_STATUS_PENDING_UPLOAD,
            SettleConstants.BILL_STATUS_PENDING_FIN,
            SettleConstants.BILL_STATUS_UNPAID,
            SettleConstants.BILL_STATUS_PAY_FAILED,
            SettleConstants.BILL_STATUS_REJECTED);

    public void checkState(SettleBillEntity bill) {
        if (!VOIDABLE.contains(bill.getStatus())) {
            throw SettleErrorCode.BAD_STATE.of();
        }
    }

    public void checkUnpaid(SettleBillEntity bill) {
        if (nvl(bill.getPaidAmount()).signum() != 0) {
            throw SettleErrorCode.VOID_PAID.of();
        }
    }

    public String requireNote(String raw) {
        String note = trim(raw);
        if (note.isEmpty()) {
            throw SettleErrorCode.REJECT_NOTE_REQUIRED.of();
        }
        return note;
    }
}
