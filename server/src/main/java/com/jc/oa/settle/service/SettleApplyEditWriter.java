package com.jc.oa.settle.service;

import static com.jc.oa.common.base.OaTexts.blankToNull;
import static com.jc.oa.common.base.OaTexts.trim;

import com.baomidou.mybatisplus.core.conditions.update.LambdaUpdateWrapper;
import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import com.jc.oa.common.base.OaTime;
import com.jc.oa.settle.dto.SettleResubmitItemRequest;
import com.jc.oa.settle.entity.SettleApplyEntity;
import com.jc.oa.settle.entity.SettleApplyLineEntity;
import com.jc.oa.settle.mapper.SettleApplyLineMapper;
import com.jc.oa.settle.mapper.SettleApplyMapper;
import com.jc.oa.settle.mapping.SettleMapping;
import com.jc.oa.settle.service.support.SettleLineGate;
import java.math.BigDecimal;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

/**
 * 结算申请重提本轮修改落库 (ticket 03): 表头 + 明细整份替换 + 合计重算;
 * 从 SettleBatchWriteService 拆出以守住 service 文件行数上限。
 */
@Component
@RequiredArgsConstructor
public class SettleApplyEditWriter {

    private final SettleApplyMapper applyMapper;
    private final SettleApplyLineMapper lineMapper;
    private final SettleLineStore lineStore;
    private final SettlePayerWriteService payerWriteService;

    /** 重提本轮修改落库: 表头 + 明细整份替换 + 合计重算 (校验已过 {@link SettleResubmitValidator}) */
    @Transactional
    public void applyEdit(SettleApplyEntity row, SettleResubmitItemRequest edit) {
        BigDecimal[] totals = lineStore.totals(edit.lines());
        String payer = trim(edit.payer());
        Long payerId = payerWriteService.payerIdFor(payer);
        String period = trim(edit.month());
        String payMonth = trim(edit.payMonth());
        int payWay = SettleMapping.wayValue(edit.way());
        String remark = blankToNull(edit.note());
        row.setPeriod(period);
        row.setPayMonth(payMonth);
        row.setPayWay(payWay);
        row.setPayerId(payerId);
        row.setPayerName(payer);
        row.setRemark(remark);
        row.setAmountTotal(totals[0]);
        row.setBonusTotal(totals[1]);
        applyMapper.update(null, new LambdaUpdateWrapper<SettleApplyEntity>()
                .eq(SettleApplyEntity::getId, row.getId())
                .set(SettleApplyEntity::getPeriod, period)
                .set(SettleApplyEntity::getPayMonth, payMonth)
                .set(SettleApplyEntity::getPayWay, payWay)
                .set(SettleApplyEntity::getPayerId, payerId)
                .set(SettleApplyEntity::getPayerName, payer)
                .set(SettleApplyEntity::getRemark, remark)
                .set(SettleApplyEntity::getAmountTotal, totals[0])
                .set(SettleApplyEntity::getBonusTotal, totals[1])
                .set(SettleApplyEntity::getUpdatedAt, OaTime.now()));
        lineMapper.hardDeleteByApplyId(row.getId());
        lineStore.insertAll(row.getId(), edit.lines());
    }

    /** 落库明细提交价闸: 正数量行未填价 → STL-0050 */
    public void requireDbLinesPriced(Long applyId) {
        SettleLineGate.requirePositiveLinesPricedEntities(lineMapper.selectList(
                Wrappers.<SettleApplyLineEntity>lambdaQuery()
                        .eq(SettleApplyLineEntity::getApplyId, applyId)));
    }
}
