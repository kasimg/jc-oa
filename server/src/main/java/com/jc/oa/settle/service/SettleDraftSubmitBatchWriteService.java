package com.jc.oa.settle.service;

import static com.jc.oa.common.base.OaTexts.text;
import static com.jc.oa.common.base.OaTexts.trim;

import com.baomidou.mybatisplus.core.conditions.update.LambdaUpdateWrapper;
import com.jc.oa.common.base.OaTime;
import com.jc.oa.common.web.BizException;
import com.jc.oa.settle.SettleConstants;
import com.jc.oa.settle.entity.SettleApplyEntity;
import com.jc.oa.settle.factory.SettleFactory;
import com.jc.oa.settle.mapper.SettleApplyMapper;
import com.jc.oa.settle.mapper.SettleApplyStepMapper;
import java.util.List;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * 批量提交草稿 (/draft-submit-batch): 多批草稿 → 待商务, 同事务全或无;
 * 从 SettleBatchWriteService 拆出以守 service 文件 300 行线。
 */
@Service
@RequiredArgsConstructor
public class SettleDraftSubmitBatchWriteService {

    private final SettleApplyValidator validator;
    private final SettleBizApproveGate bizGate;
    private final SettleEntryValidator entryGate;
    private final SettleApplyEditWriter editWriter;
    private final SettleApplyStepMapper stepMapper;
    private final SettleApplyMapper applyMapper;
    private final SettleFactory factory;
    private final SettlePricingHistoryHook pricingHistoryHook;
    private final SettleTrailWriter trailWriter;
    private final SettleApplyNotifier notifier;

    /** /draft-submit-batch: 多批草稿 → 待商务 + 发起闸; 任一失败整次回滚, 报错点名批次/单号/供应商/原因 */
    @Transactional
    public int draftSubmitBatch(List<SettleApplyEntity> rows) {
        validate(rows);
        for (SettleApplyEntity row : rows) {
            stepMapper.insert(factory.step(row.getId(), row.getVersion(), SettleConstants.PM_SUBMIT, 1,
                    row.getInitiatorName(), text(row.getRemark())));
            applyMapper.update(null, new LambdaUpdateWrapper<SettleApplyEntity>()
                    .eq(SettleApplyEntity::getId, row.getId())
                    .set(SettleApplyEntity::getStatus, 1)
                    .set(SettleApplyEntity::getUpdatedAt, OaTime.now()));
            pricingHistoryHook.recordApplyStatus(row, 1, "DRAFT_SUBMIT", text(row.getRemark()));
            trailWriter.applyStatus(row, row.getVersion(), row.getStatus(), 1, "SUBMIT",
                    text(row.getRemark()), OaTime.today());
            notifier.submitted(row);
        }
        return rows.size();
    }

    private void validate(List<SettleApplyEntity> rows) {
        // 先校验草稿保存人归属 (ADR-0022), 越权直接回 STL-0001 不经 withContext 泄露单号与供应商名
        for (SettleApplyEntity row : rows) {
            validator.checkDraftOwner(row);
        }
        for (SettleApplyEntity row : rows) {
            try {
                validator.checkTouchableProject(row.getProjectId());
                validator.checkDraftState(row);
                bizGate.requireOwnerForCreate(row.getProjectId());
                entryGate.checkDraftSubmit(List.of(row));
                editWriter.requireDbLinesPriced(row.getId());
            } catch (BizException e) {
                throw withContext(e, row);
            }
        }
    }

    private static BizException withContext(BizException e, SettleApplyEntity row) {
        String batch = trim(row.getBatchCode());
        String head = batch.isEmpty()
                ? "单张申请 " + text(row.getCode())
                : "申请批次 " + batch + "（单号 " + text(row.getCode());
        String tail = batch.isEmpty() ? "（供应商 " : " · 供应商 ";
        String prefix = head + tail + text(row.getSupplierName()) + "）：";
        return e.getErrorCode().withPrefix(prefix, e.getMessage());
    }
}
