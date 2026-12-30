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
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import com.jc.oa.reim.enums.ReimLogAction;
import com.jc.oa.common.base.OaTexts;
import org.springframework.util.CollectionUtils;

/**
 * 打款执行面 (契约 §2 /mark-paid, 跨域: AP 页接线时由 D-settle 与 settle 端点并行调)。
 * 批量 ids: 仅待付款 → 已付款、payAt=当日; 不存在/非待付款一律静默跳过
 * (结算单优先匹配语义, 本端点只写报销行, 不跨域写 settle 表)。
 */
@Service
@RequiredArgsConstructor
public class ReimPayService {

    private final ReimMapper reimMapper;
    private final ReimLogWriter logs;

    /** /mark-paid: 返回 {updated: n} (批量无单行语义; D-settle 接线时按各自响应重注) */
    @Transactional
    public ReimPaidView markPaid(ReimMarkPaidRequest req) {
        if (CollectionUtils.isEmpty(req.ids())) {
            throw ReimErrorCode.FORM_INVALID.of();
        }
        int updated = 0;
        for (String id : req.ids()) {
            if (markOne(id)) {
                updated++;
            }
        }
        return new ReimPaidView(updated);
    }

    /** 单笔支付: 待付款才动 (state→3, paid_on=当日), 其余静默; 落留痕 */
    private boolean markOne(String id) {
        if (!OaTexts.hasText(id)) {
            return false;
        }
        ReimbursementEntity row = reimMapper.selectOne(Wrappers.<ReimbursementEntity>lambdaQuery()
                .eq(ReimbursementEntity::getCode, OaTexts.trim(id)).last(OaConstants.SQL_LIMIT_ONE));
        if (row == null || !Integer.valueOf(ReimConstants.STATE_CODE_UNPAID).equals(row.getState())) {
            return false;
        }
        reimMapper.update(null, new LambdaUpdateWrapper<ReimbursementEntity>()
                .eq(ReimbursementEntity::getId, row.getId())
                .set(ReimbursementEntity::getState, ReimConstants.STATE_CODE_PAID)
                .set(ReimbursementEntity::getPaidOn, OaTime.today())
                .set(ReimbursementEntity::getUpdatedAt, OaTime.now()));
        logs.add(row.getId(), ReimLogAction.PAY);
        return true;
    }
}
