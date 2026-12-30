package com.jc.oa.settle.service;

import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import com.jc.oa.common.base.OaTexts;
import com.jc.oa.settle.dto.SettleCustomerCycleView;
import com.jc.oa.settle.entity.SettleProjectCycleEntity;
import com.jc.oa.settle.mapper.SettleProjectCycleMapper;
import com.jc.oa.settle.mapper.SettleProjectRefMapper;
import com.jc.oa.settle.mapping.SettleCustomerPeriodMapping;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

/** 项目结算周期读口: 以项目为界, 无记录默认自然月结 (不沿用同客户其他项目)。 */
@Component
@RequiredArgsConstructor
@Transactional(readOnly = true)
public class SettleCustomerCycleQuery {

    private final SettleProjectCycleMapper cycleMapper;

    public SettleCustomerCycleView viewOf(SettleProjectRefMapper.CustomerProjRef project) {
        return SettleCustomerPeriodMapping.cycleView(project.pid(), project.pname(),
                rowOf(project.pid()));
    }

    /** 项目当前周期行 (无记录 null) */
    public SettleProjectCycleEntity rowOf(Long projectId) {
        if (projectId == null) {
            return null;
        }
        var rows = cycleMapper.selectList(Wrappers.<SettleProjectCycleEntity>lambdaQuery()
                .eq(SettleProjectCycleEntity::getProjectId, projectId)
                .orderByAsc(SettleProjectCycleEntity::getId));
        return rows.isEmpty() ? null : rows.get(0);
    }

    /** 视图兜底 (供应商会话占位等无项目上下文场景) */
    public static SettleCustomerCycleView defaultView(String projectId, String projectName) {
        return SettleCustomerPeriodMapping.cycleView(OaTexts.longOr(projectId, null), projectName, null);
    }
}
