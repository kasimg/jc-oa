package com.jc.oa.hros.contract.mapping;

import com.jc.oa.common.base.OaConstants;
import com.jc.oa.common.base.OaTexts;
import com.jc.oa.common.base.OaTime;
import com.jc.oa.hros.contract.ContractConstants;
import com.jc.oa.hros.contract.dto.ContractCompanyView;
import com.jc.oa.hros.contract.dto.ContractNeedTerminateRowView;
import com.jc.oa.hros.contract.dto.ContractNotSignedRowView;
import com.jc.oa.hros.contract.dto.ContractRowView;
import com.jc.oa.hros.contract.dto.ContractTypeView;
import com.jc.oa.hros.contract.entity.ContractCompanyEntity;
import com.jc.oa.hros.contract.entity.ContractTypeEntity;
import com.jc.oa.hros.contract.entity.EmpContractEntity;
import com.jc.oa.hros.contract.enums.ContractWorkStatusEnum;
import com.jc.oa.hros.contract.enums.ContractWorkTypeEnum;
import com.jc.oa.hros.contract.enums.EmpContractStatusEnum;
import com.jc.oa.hros.contract.mapper.ContractEmployeeRefMapper.EmployeeRow;
import com.jc.oa.hros.contract.mapper.ContractEmployeeRefMapper.ContractAggRow;
import com.jc.oa.hros.contract.mapper.ContractEmployeeRefMapper.NeedTerminatePageRow;
import com.jc.oa.hros.contract.mapper.ContractEmployeeRefMapper.NotSignedPageRow;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;

/**
 * 合同族实体 → 视图装配 (纯函数, 无 DB 访问)。
 * 展示态 (2 已到期 / 3→0 起期已到) 在读时现算, 库内 status 原值随行回给前端做排障。
 */
public final class ContractMapping {

    private ContractMapping() {
    }

    public static ContractTypeView typeView(ContractTypeEntity e) {
        return new ContractTypeView(e.getId(), e.getTypeNumber(), e.getTitle(),
                parseWorkTypes(e.getWorkTypes()), e.getIsSystem(), e.getIsUsed(),
                e.getOrderNo(), e.getRemark());
    }

    public static ContractCompanyView companyView(ContractCompanyEntity e) {
        return new ContractCompanyView(e.getId(), e.getName(), e.getShortName(), e.getLegalPerson(),
                e.getProvinceName(), e.getCityName(), e.getTownName(), e.getAddress(),
                e.getContactName(), e.getIsManage());
    }

    public static ContractRowView contractRow(EmpContractEntity c, EmployeeRow employee,
            String departmentName, String positionName, String typeTitle, String companyName,
            LocalDate today, int expiringSoonDays) {
        EmpContractStatusEnum display = displayStatus(c, today);
        return new ContractRowView(c.getId(), c.getEmployeeId(),
                employee == null ? null : employee.empName(),
                employee == null ? null : employee.empNo(),
                departmentName, positionName, c.getContractNo(), c.getContractTypeId(),
                c.getContractTypeNumber(), typeTitle, c.getContractCompanyId(), companyName,
                dateText(c.getStartDate()), dateText(c.getEndDate()), c.getTermYear(),
                c.getSignNum(), display == null ? null : display.code(), c.getStatus(),
                EmpContractStatusEnum.textOf(display == null ? null : display.code()),
                expiring(c, today, expiringSoonDays), dateText(c.getSignDate()),
                dateText(c.getFinalizeDate()),
                dateText(c.getEndDateActual()), c.getEndReason(), c.getRemark());
    }

    /** 未签行拼装: 页行 (无聚合 SQL) + 本域末次合同结束日 (Java 按 employeeId 合并) */
    public static ContractNotSignedRowView notSignedRow(NotSignedPageRow r, LocalDate lastEndDate) {
        return new ContractNotSignedRowView(r.employeeId(), r.empName(), r.empNo(),
                r.departmentName(), r.positionName(), dateText(r.hireDate()), r.workStatus(),
                ContractWorkStatusEnum.textOf(r.workStatus()), ContractWorkTypeEnum.textOf(r.workType()),
                dateText(lastEndDate));
    }

    /** 待解除行拼装: 页行 (无聚合 SQL) + 本域合同聚合 (Java 按 employeeId 合并) */
    public static ContractNeedTerminateRowView needTerminateRow(NeedTerminatePageRow r,
            ContractAggRow agg) {
        return new ContractNeedTerminateRowView(r.employeeId(), r.empName(), r.empNo(),
                dateText(r.leaveDate()), agg.contractCount(), dateText(agg.minEndDate()),
                dateText(agg.maxEndDate()));
    }

    /** 读时展示态: 执行中过期 → 已到期; 未执行到起期 → 执行中; 其余照库值 */
    public static EmpContractStatusEnum displayStatus(EmpContractEntity c, LocalDate today) {
        EmpContractStatusEnum raw = EmpContractStatusEnum.ofCode(c.getStatus());
        if (raw == null) {
            return null;
        }
        boolean pastEnd = c.getEndDate() != null && c.getEndDate().isBefore(today);
        if (raw == EmpContractStatusEnum.ACTIVE && pastEnd) {
            return EmpContractStatusEnum.EXPIRED;
        }
        if (raw == EmpContractStatusEnum.NOT_STARTED) {
            if (pastEnd) {
                return EmpContractStatusEnum.EXPIRED;
            }
            if (!c.getStartDate().isAfter(today)) {
                return EmpContractStatusEnum.ACTIVE;
            }
        }
        return raw;
    }

    /** 窗口内到期 (含今天; 未结束合同才算; 窗口天数 props 传入) */
    public static boolean expiring(EmpContractEntity c, LocalDate today, int expiringSoonDays) {
        if (c.getEndDate() == null || c.getEndDate().isBefore(today)) {
            return false;
        }
        EmpContractStatusEnum raw = EmpContractStatusEnum.ofCode(c.getStatus());
        boolean open = raw == EmpContractStatusEnum.ACTIVE || raw == EmpContractStatusEnum.NOT_STARTED;
        return open && c.getEndDate().isBefore(today.plusDays(expiringSoonDays + 1L));
    }

    /** 逗号串 → 码列表 (空串/脏值跳过; 保持字典顺序) */
    public static List<Integer> parseWorkTypes(String csv) {
        List<Integer> out = new ArrayList<>();
        if (csv == null) {
            return out;
        }
        for (String part : csv.split(ContractConstants.WORK_TYPES_SEP)) {
            try {
                out.add(Integer.parseInt(OaTexts.trim(part)));
            } catch (NumberFormatException ignored) { // swallow-ok: 字典串逐段解析, 脏段跳过不炸整列表
                // 字典脏值不炸列表, 按「不限」外的无效项跳过
            }
        }
        return out;
    }

    private static String dateText(LocalDate date) {
        return date == null ? OaConstants.EMPTY : OaTime.DATE.format(date);
    }
}
