package com.jc.oa.reim.service;

import com.jc.oa.common.base.OaTime;
import com.jc.oa.common.base.OaConstants;
import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import com.baomidou.mybatisplus.core.conditions.update.LambdaUpdateWrapper;
import com.jc.oa.reim.ReimConstants;
import com.jc.oa.reim.ReimErrorCode;
import com.jc.oa.reim.dto.ReimMarkPaidRequest;
import com.jc.oa.reim.entity.ReimbursementEntity;
import com.jc.oa.reim.dto.ReimPaidView;
import com.jc.oa.reim.mapper.ReimMapper;
import java.util.List;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import com.jc.oa.reim.enums.ReimLogAction;
import com.jc.oa.common.base.OaTexts;
import org.springframework.util.CollectionUtils;

/**
 * 打款执行面 (契约 §2 /mark-paid, 跨域: AP 页接线时由 D-settle 与 settle 端点并行调)。
 * 批量 ids: 按报销单 id 升序加 FOR UPDATE 行锁, 不存在的单号静默跳过 (AP 跨域混传结算单号兼容);
 * 命中的报销单锁内复核仍处于待付款态后条件更新为已付款并落留痕, 非待付款态抛 REIM-0008。
 */
@Service
@RequiredArgsConstructor
public class ReimPayService {

    private final ReimMapper reimMapper;
    private final ReimLogWriter logs;

    /** /mark-paid: 返回 {updated: n} (批量按 id 升序加排他行锁防并发重复打款) */
    @Transactional
    public ReimPaidView markPaid(ReimMarkPaidRequest req) {
        if (CollectionUtils.isEmpty(req.ids())) {
            throw ReimErrorCode.FORM_INVALID.of();
        }
        List<String> codes = req.ids().stream()
                .filter(OaTexts::hasText)
                .map(OaTexts::trim)
                .distinct()
                .toList();
        if (codes.isEmpty()) {
            return new ReimPaidView(0);
        }
        List<ReimbursementEntity> rows = reimMapper.selectList(
                Wrappers.<ReimbursementEntity>lambdaQuery()
                        .in(ReimbursementEntity::getCode, codes)
                        .orderByAsc(ReimbursementEntity::getId)
                        .last(OaConstants.SQL_FOR_UPDATE));
        int updated = 0;
        for (ReimbursementEntity row : rows) {
            markLockedRow(row);
            updated++;
        }
        return new ReimPaidView(updated);
    }

    /** 锁内单笔支付: 复核待付款态后带状态条件更新 (state→3, paid_on=当日), 再落留痕 */
    private void markLockedRow(ReimbursementEntity row) {
        if (!Integer.valueOf(ReimConstants.STATE_CODE_UNPAID).equals(row.getState())) {
            throw ReimErrorCode.STATE_INVALID.of();
        }
        int affected = reimMapper.update(null, new LambdaUpdateWrapper<ReimbursementEntity>()
                .eq(ReimbursementEntity::getId, row.getId())
                .eq(ReimbursementEntity::getState, ReimConstants.STATE_CODE_UNPAID)
                .set(ReimbursementEntity::getState, ReimConstants.STATE_CODE_PAID)
                .set(ReimbursementEntity::getPaidOn, OaTime.today())
                .set(ReimbursementEntity::getUpdatedAt, OaTime.now()));
        if (affected != 1) {
            throw ReimErrorCode.STATE_INVALID.of();
        }
        logs.add(row.getId(), ReimLogAction.PAY);
    }
}
