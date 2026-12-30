package com.jc.oa.hros.payroll.service;

import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import com.jc.oa.common.base.OaConstants;
import com.jc.oa.common.base.OaTexts;
import com.jc.oa.hros.org.util.OrgIdUtils;
import com.jc.oa.hros.payroll.PayrollErrorCode;
import com.jc.oa.hros.payroll.PayrollZoneSqlSupport;
import com.jc.oa.hros.payroll.dto.PayrollIdRequest;
import com.jc.oa.hros.payroll.dto.PayrollSettlementSaveRequest;
import com.jc.oa.hros.payroll.entity.PayrollSettlementEntity;
import com.jc.oa.hros.payroll.enums.PayrollOpActionEnum;
import com.jc.oa.hros.payroll.enums.PayrollOpModuleEnum;
import com.jc.oa.hros.payroll.factory.PayrollFactory;
import com.jc.oa.hros.payroll.mapper.PayrollEmployeeRefMapper;
import com.jc.oa.hros.payroll.mapper.PayrollSettlementMapper;
import com.jc.oa.hros.payroll.service.support.PayrollFormatGate;
import java.time.LocalDate;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * 离职结算写服务 (刀2 V151)。结算: 员工唯一 (SAL-1064), 结算日 ≥ 入职日
 * (SAL-1065, 原站 personnel.md 口径)。成功路径落操作记录; 员工在册校验随档案闸口径
 * (结算允许已离职员工 —— 结算本就发生在离职时点, 只要求员工存在)。
 * 两个写口均为单人写: 目标员工须在操作人数据范围内 (SAL-1097)。
 */
@Service
@RequiredArgsConstructor
public class PayrollSettlementWriteService {

    private final PayrollSettlementMapper settlementMapper;
    private final PayrollQueryService queryService;
    private final PayrollFactory factory;
    private final PayrollOpLogWriteService opLog;
    private final PayrollBatchScopeValidator batchScope;
    private final PayrollZoneValidator zoneValidator;

    /** 结算登记/编辑 (id 空 = 新增; 员工唯一; 结算日 ≥ 入职日) */
    @Transactional
    public Long saveSettlement(PayrollSettlementSaveRequest req) {
        Long employeeId = factory.requireId(req.employeeId());
        batchScope.checkVisible(employeeId);
        zoneValidator.assertEmployeeInCurrentZone(employeeId);
        PayrollEmployeeRefMapper.EmployeeRow employee = requireEmployee(employeeId);
        PayrollSettlementEntity current = findSettlementOf(employeeId);
        if (current != null && !current.getId().equals(OrgIdUtils.parseOrNull(req.id()))) {
            throw PayrollErrorCode.SETTLEMENT_DUPLICATED.of(OaTexts.text(employee.empName()));
        }
        LocalDate settlementDate = PayrollFormatGate.requireDate(req.settlementDate());
        if (employee.hireDate() != null && settlementDate.isBefore(employee.hireDate())) {
            throw PayrollErrorCode.SETTLEMENT_DATE_INVALID.of(settlementDate.toString(),
                    employee.hireDate().toString());
        }
        PayrollSettlementEntity entity = factory.settlement(req, employeeId);
        if (current == null) {
            settlementMapper.insert(entity);
            opLog.record(PayrollOpModuleEnum.SETTLEMENT, PayrollOpActionEnum.CREATE,
                    OaTexts.text(employee.empName()), OaConstants.EMPTY);
        } else {
            entity.setId(current.getId());
            PayrollZoneSqlSupport.updateById(settlementMapper, entity, PayrollSettlementEntity::getId,
                    PayrollSettlementEntity::getZone);
            opLog.record(PayrollOpModuleEnum.SETTLEMENT, PayrollOpActionEnum.UPDATE,
                    OaTexts.text(employee.empName()), OaConstants.EMPTY);
        }
        return entity.getId();
    }

    /** 删除结算单 (逻辑删; 单人写口 SAL-1097) */
    @Transactional
    public void deleteSettlement(PayrollIdRequest req) {
        PayrollSettlementEntity row = PayrollErrorCode.SETTLEMENT_NOT_FOUND.require(
                PayrollZoneSqlSupport.selectById(settlementMapper, PayrollSettlementEntity::getId,
                        PayrollSettlementEntity::getZone, factory.requireId(req.id())));
        batchScope.checkVisible(row.getEmployeeId());
        PayrollZoneSqlSupport.deleteById(settlementMapper, PayrollSettlementEntity::getId,
                PayrollSettlementEntity::getZone, row.getId());
        opLog.record(PayrollOpModuleEnum.SETTLEMENT, PayrollOpActionEnum.DELETE,
                OaTexts.text(queryService.employeeNameOf(row.getEmployeeId())), OaConstants.EMPTY);
    }

    /** 员工存在闸 (结算允许已离职; 查无 SAL-1030) */
    private PayrollEmployeeRefMapper.EmployeeRow requireEmployee(Long employeeId) {
        PayrollEmployeeRefMapper.EmployeeRow row = queryService.employeeRowOf(employeeId);
        if (row == null) {
            throw PayrollErrorCode.EMPLOYEE_NOT_FOUND.of(OaTexts.text(employeeId));
        }
        return row;
    }

    /** 员工现存结算单 (可空) */
    private PayrollSettlementEntity findSettlementOf(Long employeeId) {
        return settlementMapper.selectOne(PayrollZoneSqlSupport.query(Wrappers.<PayrollSettlementEntity>lambdaQuery()
                .eq(PayrollSettlementEntity::getEmployeeId, employeeId)
                .last(OaConstants.SQL_LIMIT_ONE), PayrollSettlementEntity::getZone));
    }
}
