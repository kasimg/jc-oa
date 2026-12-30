package com.jc.oa.settle.service;

import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import com.jc.oa.common.web.DupKeyGuard;
import com.jc.oa.settle.SettleErrorCode;
import com.jc.oa.settle.dto.SettleCustomerCycleSaveRequest;
import com.jc.oa.settle.dto.SettleCustomerCycleView;
import com.jc.oa.settle.entity.SettleProjectCycleEntity;
import com.jc.oa.settle.factory.SettleCustomerFactory;
import com.jc.oa.settle.mapper.SettleProjectCycleMapper;
import com.jc.oa.settle.mapper.SettleProjectRefMapper;
import java.util.List;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * 项目结算周期写服务 (POST /api/settle/customer-cycle-save): 业务闸 requireBizViewer (项目为界) →
 * 周期值域校验 (自然月/跨月区间/手动指定) → 按项目 upsert, 不影响同客户其他项目与历史结算期间。
 */
@Transactional
@Service
@RequiredArgsConstructor
public class SettleCustomerCycleWriteService {

    private final SettleProjectRefMapper projectMapper;
    private final SettleProjectCycleMapper cycleMapper;
    private final SettleCustomerCycleQuery cycleQuery;
    private final SettleCustomerFactory factory;
    private final SettleCustomerValidator validator;
    private final SettleCustomerCycleValidator cycleValidator;
    private final SettleBizApproveGate bizGate;

    public SettleCustomerCycleView save(SettleCustomerCycleSaveRequest req) {
        SettleProjectRefMapper.CustomerProjRef project = validator.requireProject(req.project());
        validator.requireCustomerNotDeleting(project.customerId());
        validator.requireProjectNotDeleting(project.pid());
        bizGate.requireBizViewer(project.pid());
        SettleErrorCode.FORM_INVALID.require(project.customerId());
        SettleCustomerCycleValidator.CycleInput input = cycleValidator.requireCycle(
                req.type(), req.startDay(), req.endDay());
        SettleProjectCycleEntity existing = cycleQuery.rowOf(project.pid());
        if (existing != null) {
            existing.setCycleType(input.type());
            existing.setStartDay(input.startDay());
            existing.setEndDay(input.endDay());
            cycleMapper.updateById(existing);
        } else {
            DupKeyGuard.guard(() -> cycleMapper.insert(factory.cycle(project.pid(), input.type(),
                    input.startDay(), input.endDay())), SettleErrorCode.DUP_UKS);
        }
        return cycleQuery.viewOf(project);
    }

    /** 客户逻辑删除同事务清理其项目结算周期 (客户删除回写门面调用) */
    public void deleteByCustomer(long customerId) {
        List<Long> projectIds = projectMapper.projectIdsByCustomer(customerId);
        if (projectIds.isEmpty()) {
            return;
        }
        cycleMapper.delete(Wrappers.<SettleProjectCycleEntity>lambdaQuery()
                .in(SettleProjectCycleEntity::getProjectId, projectIds));
    }
}
