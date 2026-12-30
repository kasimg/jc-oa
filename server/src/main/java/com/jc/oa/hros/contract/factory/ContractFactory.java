package com.jc.oa.hros.contract.factory;

import com.jc.oa.common.base.OaTexts;
import com.jc.oa.common.base.OaTime;
import com.jc.oa.hros.contract.ContractConstants;
import com.jc.oa.hros.contract.ContractErrorCode;
import com.jc.oa.hros.contract.entity.ContractTypeEntity;
import com.jc.oa.hros.contract.entity.EmpContractEntity;
import com.jc.oa.hros.contract.enums.EmpContractStatusEnum;
import com.jc.oa.hros.contract.mapper.ContractEmployeeRefMapper.EmployeeRow;
import java.time.LocalDate;
import org.springframework.stereotype.Component;

/**
 * 合同族写路径实体造行单源 (红线 E20: new + set 住 factory/)。
 * 日期窗口与类型结束日规则在此收口 (固定期限必填 / 无固定期限禁带 / 任务期限可空),
 * 引用存在性与状态机编排留 WriteService; 状态按起期是否晚于今天折 0/3。
 */
@Component
public class ContractFactory {

    /** 新签合同实体 (signDate 缺省当天, 由调用方传入已解析值) */
    public EmpContractEntity contract(EmployeeRow employee, ContractTypeEntity type, Long companyId,
            String contractNo, LocalDate start, LocalDate end, Integer termYear, LocalDate signDate,
            int signNum, String remark) {
        assertWindow(type.getTypeNumber(), start, end);
        EmpContractEntity e = new EmpContractEntity();
        e.setEmployeeId(employee.id());
        e.setContractTypeId(type.getId());
        e.setContractTypeNumber(type.getTypeNumber());
        e.setContractNo(contractNo);
        e.setContractCompanyId(companyId);
        e.setStartDate(start);
        e.setEndDate(end);
        e.setTermYear(termYear);
        e.setSignNum(signNum);
        e.setStatus(statusOf(start));
        e.setSignDate(signDate);
        e.setRemark(OaTexts.blankToNull(remark));
        return e;
    }

    /** 续签新合同实体: 复制类型/主体/员工, 签订次数 +1, 起期由调用方按连续口径算好 */
    public EmpContractEntity renewal(EmpContractEntity old, LocalDate start, LocalDate end,
            LocalDate signDate, String contractNo) {
        assertWindow(old.getContractTypeNumber(), start, end);
        EmpContractEntity e = new EmpContractEntity();
        e.setEmployeeId(old.getEmployeeId());
        e.setContractTypeId(old.getContractTypeId());
        e.setContractTypeNumber(old.getContractTypeNumber());
        e.setContractNo(contractNo);
        e.setContractCompanyId(old.getContractCompanyId());
        e.setStartDate(start);
        e.setEndDate(end);
        e.setTermYear(old.getTermYear());
        e.setSignNum((old.getSignNum() == null ? 0 : old.getSignNum()) + 1);
        e.setStatus(statusOf(start));
        e.setSignDate(signDate);
        return e;
    }

    /** 合同期闸: 无固定期限禁带结束日; 其余 (任务期限除外) 必填结束日; 结束日不早于开始日 */
    public void assertWindow(Integer typeNumber, LocalDate start, LocalDate end) {
        if (typeNumber != null && typeNumber == ContractConstants.TYPE_OPEN_ENDED && end != null) {
            throw ContractErrorCode.END_DATE_FORBIDDEN.of();
        }
        boolean endOptional = typeNumber != null && (typeNumber == ContractConstants.TYPE_OPEN_ENDED
                || typeNumber == ContractConstants.TYPE_TASK_BASED);
        if (!endOptional && end == null) {
            throw ContractErrorCode.END_DATE_REQUIRED.of();
        }
        if (end != null && end.isBefore(start)) {
            throw ContractErrorCode.DATE_RANGE_INVALID.of(OaTime.DATE.format(end),
                    OaTime.DATE.format(start));
        }
    }

    /** 起期在未来 = 未执行 (3), 否则执行中 (0) */
    private static int statusOf(LocalDate start) {
        return start.isAfter(OaTime.today()) ? EmpContractStatusEnum.NOT_STARTED.code()
                : EmpContractStatusEnum.ACTIVE.code();
    }
}
