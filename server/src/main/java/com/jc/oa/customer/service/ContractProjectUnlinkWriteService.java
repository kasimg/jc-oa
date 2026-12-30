package com.jc.oa.customer.service;

import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import com.jc.oa.common.base.OaTexts;
import com.jc.oa.common.base.handler.OaJsonb;
import com.jc.oa.customer.entity.CusContractEntity;
import com.jc.oa.customer.mapper.CusContractMapper;
import com.jc.oa.customer.mapping.CustomerMapping;
import com.jc.oa.project.service.ProjectContractUnlinkHandler;
import java.util.ArrayList;
import java.util.List;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * 换客户解除原客户合同与本项目关联 (ticket 06, 项目域窄写窗口调用):
 * 仅移除 projectIds 中的目标项目编号, 合同主档/原客户归属/其他项目关联/历史保持不变.
 */
@Service
@RequiredArgsConstructor
public class ContractProjectUnlinkWriteService implements ProjectContractUnlinkHandler {

    private final CusContractMapper contractMapper;

    /** @return 解除了关联的合同数 (同事务, 失败整体回滚) */
    @Transactional
    public int unlinkProject(long customerId, String projectCode) {
        if (!OaTexts.hasText(projectCode)) {
            return 0;
        }
        List<CusContractEntity> rows = contractMapper.selectList(
                Wrappers.<CusContractEntity>lambdaQuery()
                        .eq(CusContractEntity::getCustomerId, customerId)
                        .orderByAsc(CusContractEntity::getId));
        int changed = 0;
        for (CusContractEntity row : rows) {
            List<String> ids = CustomerMapping.projectIds(row.getProjectIds());
            if (!ids.contains(projectCode)) {
                continue;
            }
            List<String> left = new ArrayList<>(ids);
            left.removeIf(projectCode::equals);
            row.setProjectIds(OaJsonb.write(left));
            contractMapper.updateById(row);
            changed++;
        }
        return changed;
    }
}
