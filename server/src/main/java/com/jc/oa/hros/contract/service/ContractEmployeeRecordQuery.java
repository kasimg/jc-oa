package com.jc.oa.hros.contract.service;

import com.jc.oa.hros.contract.dto.ContractRowView;
import java.util.List;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * 员工合同记录只读窄窗口 (2026-11-07 数据域清欠期④, 总纲 19d 门面清单制): 人事员工全详情页「合同记录」块
 * 只要「某员工的签订记录前 N 条」, 不整类开放合同域主查询 {@link PersonnelContractQueryService} (9 个读口)。
 * 纯委托 recordPage (全部状态, 含已解除/已终止历史), 口径单源仍在合同域。
 */
@Service
@RequiredArgsConstructor
public class ContractEmployeeRecordQuery {

    private final PersonnelContractQueryService contractQueryService;

    /** 某员工签订记录第一页 (全部状态; limit = 条数上限) */
    @Transactional(readOnly = true)
    public List<ContractRowView> recordsOf(Long employeeId, long limit) {
        return contractQueryService.recordPage(null, null, null, null, null,
                String.valueOf(employeeId), 1, limit).rows();
    }
}
