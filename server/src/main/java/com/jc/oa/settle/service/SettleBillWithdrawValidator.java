package com.jc.oa.settle.service;

import com.jc.oa.settle.SettleConstants;
import com.jc.oa.settle.SettleErrorCode;
import com.jc.oa.settle.entity.SettleBillEntity;
import org.springframework.stereotype.Component;

/**
 * 结算单撤回状态闸 (红线 I-24 外置): 撤回窗口只到财务审批通过前 —— 仅待财务审批 (6) 可撤;
 * 已进入供应商上传/财务确认/付款链的单子一律 STL-0002。归属闸先于本闸
 * ({@link SettleBillUploadValidator#checkOwnBill}), 跨供应商与状态不符对外同形。
 */
@Component
public class SettleBillWithdrawValidator {

    /** 仅待财务审批可撤: 财务批过再撤 = 作废他人已做工作; 传错材料已有「财务驳回 → 重传」 */
    public void checkWithdrawable(SettleBillEntity bill) {
        if (!Integer.valueOf(SettleConstants.BILL_STATUS_PENDING_APPROVAL).equals(bill.getStatus())) {
            throw SettleErrorCode.BAD_STATE.of();
        }
    }
}
