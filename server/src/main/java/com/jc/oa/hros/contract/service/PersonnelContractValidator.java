package com.jc.oa.hros.contract.service;

import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import com.jc.oa.common.base.OaTexts;
import com.jc.oa.common.base.OaTime;
import com.jc.oa.hros.contract.ContractErrorCode;
import com.jc.oa.hros.contract.ContractTexts;
import com.jc.oa.hros.contract.entity.ContractTypeEntity;
import com.jc.oa.hros.contract.entity.EmpContractEntity;
import com.jc.oa.hros.contract.enums.EmpContractStatusEnum;
import com.jc.oa.hros.contract.mapper.ContractEmployeeRefMapper.EmployeeRow;
import com.jc.oa.hros.contract.mapper.EmpContractMapper;
import com.jc.oa.hros.contract.mapping.ContractMapping;
import com.jc.oa.hros.org.util.OrgIdUtils;
import java.time.LocalDate;
import java.util.List;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

/**
 * 合同写规则闸 (红线 I 节 24: 多行规则判断外置): 执行位/可续签/在职/类型适用/编号唯一/结束日期域/类型启用
 * 与 id/日期解析闸。错误出口全走 ContractErrorCode, 闸序与原 service 方法体内判断顺序一致。
 */
@Component
@RequiredArgsConstructor
public class PersonnelContractValidator {

    private final EmpContractMapper contractMapper;

    /** 执行位闸: 只有执行中/未执行可操作, 其余状态 CTR-1012 带当前态文案 */
    public void checkOpen(EmpContractEntity c) {
        EmpContractStatusEnum status = EmpContractStatusEnum.ofCode(c.getStatus());
        if (status != EmpContractStatusEnum.ACTIVE && status != EmpContractStatusEnum.NOT_STARTED) {
            throw ContractErrorCode.STATUS_NOT_ALLOWED.of(EmpContractStatusEnum.textOf(c.getStatus()));
        }
    }

    /** 可续签闸: 已解除/已终止的合同不可续签 (CTR-1012) */
    public void checkRenewable(EmpContractEntity c) {
        EmpContractStatusEnum status = EmpContractStatusEnum.ofCode(c.getStatus());
        if (status == EmpContractStatusEnum.REMOVED || status == EmpContractStatusEnum.TERMINATED) {
            throw ContractErrorCode.STATUS_NOT_ALLOWED.of(EmpContractStatusEnum.textOf(c.getStatus()));
        }
    }

    /** 签订在职闸: 员工只收在职 1/2 (CTR-1004) */
    public void checkInService(EmployeeRow employee) {
        if (employee.workStatus() == null || (employee.workStatus() != 1 && employee.workStatus() != 2)) {
            throw ContractErrorCode.EMPLOYEE_STATUS_INVALID.of(employee.empName());
        }
    }

    /** 类型适用闸: 类型限定了用工性质时, 员工用工性质必须在列 (CTR-1006) */
    public void checkApplicable(ContractTypeEntity type, EmployeeRow employee) {
        List<Integer> workTypes = ContractMapping.parseWorkTypes(type.getWorkTypes());
        int workType = employee.workType() == null ? 0 : employee.workType();
        if (!workTypes.isEmpty() && !workTypes.contains(workType)) {
            throw ContractErrorCode.TYPE_WORK_TYPE_MISMATCH.of(type.getTitle());
        }
    }

    /** 合同编号唯一闸: 全表查重 (CTR-1002) */
    public void checkNoUnique(String contractNo) {
        Long count = contractMapper.selectCount(Wrappers.<EmpContractEntity>lambdaQuery()
                .eq(EmpContractEntity::getContractNo, contractNo));
        if (count > 0) {
            throw ContractErrorCode.CONTRACT_NO_DUPLICATE.of(contractNo);
        }
    }

    /** 合同结束闸 (解除/终止共用): 执行位 + 结束日须落在合同期内 (CTR-1013) */
    public void checkEndable(EmpContractEntity c, LocalDate date, String action) {
        checkOpen(c);
        if (date.isBefore(c.getStartDate())
                || (c.getEndDate() != null && date.isAfter(c.getEndDate()))) {
            throw ContractErrorCode.END_DATE_OUT_OF_RANGE.of(action, OaTime.DATE.format(date),
                    OaTime.DATE.format(c.getStartDate()), endText(c.getEndDate()));
        }
    }

    /** 类型启用闸: 查得但已停用视同不存在 (CTR-1005) */
    public void checkTypeUsable(ContractTypeEntity type) {
        if (!Boolean.TRUE.equals(type.getIsUsed())) {
            throw ContractErrorCode.TYPE_NOT_FOUND.of();
        }
    }

    /** id 解析闸: 非数字原文回填 CTR-1014 */
    public Long requireId(String raw) {
        Long id = OrgIdUtils.parseOrNull(raw);
        if (id == null) {
            throw ContractErrorCode.ID_INVALID.of(OaTexts.text(raw));
        }
        return id;
    }

    /** 日期解析闸: 非法日期原文回填 CTR-1008 */
    public LocalDate requireDate(String raw) {
        LocalDate date = OaTime.parseDate(raw);
        if (date == null) {
            throw ContractErrorCode.DATE_INVALID.of(OaTexts.text(raw));
        }
        return date;
    }

    /** 无固定期限合同结束日为空, 文案里以「长期」占位 */
    private static String endText(LocalDate end) {
        return end == null ? ContractTexts.OPEN_ENDED_LABEL : OaTime.DATE.format(end);
    }
}
