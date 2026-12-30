package com.jc.oa.settle.service;

import com.jc.oa.settle.entity.SettleBillLogEntity;
import com.jc.oa.settle.mapper.SettleBillLogMapper;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;
import com.jc.oa.settle.enums.SettleBillLogActionEnum;

/**
 * 结算单留痕统一出口 (V15 settle_bill_log, append-only)。
 * action 直存前端 act 文案 (生成结算单/发起结算单申请/上传材料并确认/财务确认/付款结果);
 * who 由调用方给 (门户动作 = main 联系人, 其余 = 会话昵称); 无会话由 SettleSession 兜底。
 */
@Component
@Transactional
@RequiredArgsConstructor
public class SettleBillLogWriter {

    private final SettleBillLogMapper logMapper;

    /** 留痕一行: action = 前端 act 逐字 (值域单点 {@link SettleBillLogActionEnum}), detail = 前端 detail 逐字 */
    public void add(long billId, SettleBillLogActionEnum action, String who, String detail) {
        SettleBillLogEntity row = new SettleBillLogEntity();
        row.setBillId(billId);
        row.setAction(action.code());
        row.setDetail(detail);
        row.setOperatorName(who);
        logMapper.insert(row);
    }
}
