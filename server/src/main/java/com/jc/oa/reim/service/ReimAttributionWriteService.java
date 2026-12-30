package com.jc.oa.reim.service;

import com.baomidou.mybatisplus.core.conditions.update.LambdaUpdateWrapper;
import com.jc.oa.accounting.ProjectAccountingConstants;
import com.jc.oa.accounting.service.ProjectAccountingWriteService;
import com.jc.oa.common.base.OaTexts;
import com.jc.oa.common.base.OaTime;
import com.jc.oa.reim.dto.ReimAttributionRequest;
import com.jc.oa.reim.dto.ReimAttributionView;
import com.jc.oa.reim.entity.ReimbursementEntity;
import com.jc.oa.reim.enums.ReimLogAction;
import com.jc.oa.reim.mapper.ReimMapper;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * 财务调整报销费用归属月 (POST /api/reim/attribution-month, ticket 02):
 * 跨月补报时财务可把终审后的成本改归到正确月份; 仅改归属月并留痕 (前后值), 不改金额与
 * 已确认发生日期, 付款事实 (payAt) 不动; 台账/汇总按新归属月即时重算 (无快照)。
 */
@Service
@RequiredArgsConstructor
public class ReimAttributionWriteService {

    private final ReimMapper reimMapper;
    private final ReimAttributionValidator validator;
    private final ReimLogWriter logs;
    private final ProjectAccountingWriteService accounting;

    @Transactional
    public ReimAttributionView setMonth(ReimAttributionRequest req) {
        String month = validator.requireMonth(req.attributionMonth());
        ReimbursementEntity row = validator.requireByCode(req.id());
        String before = OaTexts.text(row.getAttributionMonth());
        if (!month.equals(before)) {
            reimMapper.update(null, new LambdaUpdateWrapper<ReimbursementEntity>()
                    .eq(ReimbursementEntity::getId, row.getId())
                    .set(ReimbursementEntity::getAttributionMonth, month)
                    .set(ReimbursementEntity::getUpdatedAt, OaTime.now()));
            logs.add(row.getId(), ReimLogAction.ATTRIBUTION_MONTH, before, month);
            if (row.getProjectId() != null) {
                accounting.recompute(row.getProjectId(),
                        ProjectAccountingConstants.TRIGGER_REIM_MONTH);
            }
        }
        return new ReimAttributionView(OaTexts.text(row.getCode()), month);
    }
}
