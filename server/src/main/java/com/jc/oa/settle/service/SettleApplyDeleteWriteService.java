package com.jc.oa.settle.service;

import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import com.jc.oa.settle.SettleConstants;
import com.jc.oa.settle.entity.SettleApplyEntity;
import com.jc.oa.settle.entity.SettleApplyStepEntity;
import com.jc.oa.settle.mapper.SettleApplyLineMapper;
import com.jc.oa.settle.mapper.SettleApplyMapper;
import com.jc.oa.settle.mapper.SettleApplyStepMapper;
import com.jc.oa.settle.mapper.SettleBillApplyMapper;
import com.jc.oa.system.sysadmin.service.SysFieldCarrierWriteService;
import java.util.List;
import java.util.function.Consumer;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * 结算申请物理删除动作: 草稿走 /draft-delete, 非草稿走 /delete; 两者共用整批级联清理。
 */
@Service
@RequiredArgsConstructor
public class SettleApplyDeleteWriteService {

    private final SettleApplyMapper applyMapper;
    private final SettleApplyLineMapper lineMapper;
    private final SettleApplyStepMapper stepMapper;
    private final SettleBillApplyMapper billApplyMapper;
    private final SysFieldCarrierWriteService carrierWrite;
    private final SettleApplyValidator validator;
    private final SettleApplyGuardValidator guardValidator;

    /** /draft-delete: 并集逐行过草稿归属闸与草稿闸, 物理删行/明细/留痕/关联/环节载体, 回实际影响行数 */
    @Transactional
    public int draftDelete(List<SettleApplyEntity> rows) {
        rows.forEach(validator::checkDraftOwner);
        return deleteRows(rows, validator::checkDraftState);
    }

    /** /delete: 非草稿仅审批中与已回退可删 (已结算/挂在用结算单硬禁); 关联结算单本身保留 */
    @Transactional
    public int deleteSubmitted(List<SettleApplyEntity> rows) {
        return deleteRows(rows, guardValidator::checkSubmittedState);
    }

    private int deleteRows(List<SettleApplyEntity> rows, Consumer<SettleApplyEntity> stateCheck) {
        for (SettleApplyEntity row : rows) {
            validator.checkTouchableProject(row.getProjectId());
            stateCheck.accept(row);
        }
        rows.forEach(this::hardDeleteApply);
        return rows.size();
    }

    private void hardDeleteApply(SettleApplyEntity row) {
        for (Long lineId : lineMapper.idsByApplyId(row.getId())) {
            carrierWrite.delete(SettleConstants.LINE_STAGE_OBJ, lineId);
        }
        billApplyMapper.hardDeleteByApplyId(row.getId());
        // append-only-ok: 申请物理删随删流转留痕 (删除功能按整单清理)
        stepMapper.delete(Wrappers.<SettleApplyStepEntity>lambdaQuery()
                .eq(SettleApplyStepEntity::getApplyId, row.getId()));
        lineMapper.hardDeleteByApplyId(row.getId());
        applyMapper.hardDeleteById(row.getId());
    }
}
