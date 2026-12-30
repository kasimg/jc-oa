package com.jc.oa.hros.payroll.service;

import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import com.jc.oa.common.base.OaConstants;
import com.jc.oa.common.base.OaTexts;
import com.jc.oa.common.base.OaTime;
import com.jc.oa.common.base.handler.OaJsonb;
import com.jc.oa.common.security.ActorUtils;
import com.jc.oa.hros.payroll.dto.BasePayrollPerfSnapshotView.EmpSnapshotRow;
import com.jc.oa.hros.payroll.dto.BasePayrollPerfSnapshotView.SnapshotData;
import com.jc.oa.hros.payroll.entity.BasePayrollPerfSnapshotEntity;
import com.jc.oa.hros.payroll.entity.PayrollGroupEntity;
import com.jc.oa.hros.payroll.entity.PayrollMonthlyEntity;
import com.jc.oa.hros.payroll.enums.PayrollItemValueKindEnum;
import com.jc.oa.hros.payroll.mapper.BasePayrollPerfSnapshotMapper;
import com.jc.oa.hros.payroll.mapper.PayrollAttendanceRefMapper;
import com.jc.oa.hros.payroll.mapper.PayrollAttendanceRefMapper.AttMonthlyRow;
import com.jc.oa.hros.payroll.mapper.PayrollEmployeeRefMapper;
import com.jc.oa.hros.payroll.mapper.PayrollEmployeeRefMapper.BaseEmpRow;
import com.jc.oa.hros.payroll.service.support.BasePayrollPerfCalcSupport;
import com.jc.oa.hros.payroll.service.support.BasePayrollPerfCalcSupport.EmpPerfResult;
import com.jc.oa.hros.payroll.service.support.BasePayrollPerfFactsSupport;
import com.jc.oa.hros.payroll.service.support.BasePayrollPerfSnapshotSupport;
import com.jc.oa.hros.payroll.service.support.PayrollCalcSupport;
import com.jc.oa.hros.payroll.service.support.PayrollCalcSupport.Column;
import java.math.BigDecimal;
import java.time.YearMonth;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * 基地项目绩效算薪快照落库与封账冻结写服务 (V465 ticket 08).
 */
@Service
@RequiredArgsConstructor
public class BasePayrollPerfSnapshotWriteService {

    private final BasePayrollPerfSnapshotMapper snapshotMapper;
    private final PayrollAttendanceRefMapper attendanceRefMapper;
    private final PayrollEmployeeRefMapper employeeRefMapper;
    private final PayrollQueryService payrollQueryService;

    /** 算薪后保存最新计算依据快照 (CALCULATED) */
    @Transactional
    public void saveCalcSnapshot(long baseId, PayrollGroupEntity group, int year, int month,
            BasePayrollPerfFactsSupport facts, List<PayrollMonthlyEntity> rows) {
        String groupName = OaTexts.text(payrollQueryService.attGroupNameOf(group.getId()));
        SnapshotData data = buildSnapshotData(baseId, group, groupName, year, month, facts, rows);
        BasePayrollPerfSnapshotEntity entity = findSnapshot(baseId, group.getId(), year, month);
        String json = OaJsonb.write(data);
        if (entity == null) {
            entity = new BasePayrollPerfSnapshotEntity();
            entity.setBaseId(baseId);
            entity.setGroupId(group.getId());
            entity.setStatYear(year);
            entity.setStatMonth(month);
            entity.setYm(YearMonth.of(year, month).toString());
            entity.setStatus(BasePayrollPerfSnapshotQueryService.STATUS_CALCULATED);
            entity.setSealVersion(0);
            entity.setCalculatedAt(OaTime.now());
            entity.setSnapshotJson(json);
            snapshotMapper.insert(entity);
            return;
        }
        entity.setStatus(BasePayrollPerfSnapshotQueryService.STATUS_CALCULATED);
        entity.setCalculatedAt(OaTime.now());
        entity.setSealedAt(null);
        entity.setSealedBy(null);
        entity.setSealedByName(null);
        entity.setSnapshotJson(json);
        snapshotMapper.updateById(entity);
    }

    /** 封账锁定: 严格冻结上次算薪的快照与当前月单三合计, 绝不重读实时量结或规则 */
    @Transactional
    public void sealSnapshot(long baseId, long groupId, int year, int month,
            int sealVersion, List<PayrollMonthlyEntity> rows) {
        BasePayrollPerfSnapshotEntity entity = findSnapshot(baseId, groupId, year, month);
        if (entity == null) {
            return;
        }
        SnapshotData saved = OaJsonb.read(entity.getSnapshotJson(), SnapshotData.class);
        SnapshotData frozen = BasePayrollPerfSnapshotSupport.freezeSalaryTotals(saved, rows);
        entity.setStatus(BasePayrollPerfSnapshotQueryService.STATUS_SEALED);
        entity.setSealVersion(sealVersion);
        entity.setSealedAt(OaTime.now());
        entity.setSealedBy(ActorUtils.idOrNull());
        entity.setSealedByName(ActorUtils.nicknameOrSystem());
        entity.setSnapshotJson(OaJsonb.write(frozen));
        snapshotMapper.updateById(entity);
    }

    /** 反封账时解除快照冻结状态 (供 Ticket 09 复用) */
    @Transactional
    public void unsealSnapshot(long baseId, long groupId, int year, int month) {
        BasePayrollPerfSnapshotEntity entity = findSnapshot(baseId, groupId, year, month);
        if (entity == null) {
            return;
        }
        entity.setStatus(BasePayrollPerfSnapshotQueryService.STATUS_CALCULATED);
        entity.setSealedAt(null);
        entity.setSealedBy(null);
        entity.setSealedByName(null);
        snapshotMapper.updateById(entity);
    }

    private SnapshotData buildSnapshotData(long baseId, PayrollGroupEntity group, String groupName,
            int year, int month, BasePayrollPerfFactsSupport facts, List<PayrollMonthlyEntity> rows) {
        Map<Long, BaseEmpRow> empById = employeeRefMapper.baseEmployees().stream()
                .collect(Collectors.toMap(BaseEmpRow::employeeId, e -> e, (a, b) -> a));
        Map<Long, AttMonthlyRow> attByEmp = attendanceRefMapper.monthlyRows(year, month).stream()
                .collect(Collectors.toMap(AttMonthlyRow::employeeId, a -> a, (a, b) -> a));
        List<EmpSnapshotRow> empRows = new ArrayList<>();
        for (PayrollMonthlyEntity row : rows) {
            EmpPerfResult perf = BasePayrollPerfCalcSupport.computeEmployee(row.getEmployeeId(), facts);
            BaseEmpRow emp = empById.get(row.getEmployeeId());
            AttMonthlyRow att = attByEmp.get(row.getEmployeeId());
            empRows.add(new EmpSnapshotRow(
                    row.getId(), row.getEmployeeId(),
                    emp == null ? OaConstants.EMPTY : OaTexts.text(emp.empNo()),
                    emp == null ? OaConstants.EMPTY : OaTexts.text(emp.empName()),
                    BasePayrollPerfSnapshotSupport.toAttStats(att),
                    resolveColumnPerfAmount(row, perf.perfAmount()),
                    row.getGrossAmount(), row.getTaxAmount(), row.getNetAmount(),
                    row.getStatus(), !perf.zeroReasons().isEmpty(), perf.zeroReasons(), perf.details()));
        }
        return new SnapshotData(baseId, group.getId(), group.getAttGroupId(), groupName,
                year, month, YearMonth.of(year, month).toString(),
                BasePayrollPerfSnapshotSupport.buildTaskSnapshots(facts), facts.rules(), empRows);
    }

    private static BigDecimal resolveColumnPerfAmount(PayrollMonthlyEntity row, BigDecimal computed) {
        for (Column c : PayrollCalcSupport.readColumns(row.getItemValues())) {
            if (c.valueKind() == PayrollItemValueKindEnum.BASE_PROJECT_PERF.code()) {
                return OaTexts.nvl(c.amount());
            }
        }
        return OaTexts.nvl(computed);
    }

    private BasePayrollPerfSnapshotEntity findSnapshot(long baseId, long groupId, int year, int month) {
        return snapshotMapper.selectOne(Wrappers.<BasePayrollPerfSnapshotEntity>lambdaQuery()
                .eq(BasePayrollPerfSnapshotEntity::getBaseId, baseId)
                .eq(BasePayrollPerfSnapshotEntity::getGroupId, groupId)
                .eq(BasePayrollPerfSnapshotEntity::getStatYear, year)
                .eq(BasePayrollPerfSnapshotEntity::getStatMonth, month)
                .last(OaConstants.SQL_LIMIT_ONE));
    }
}
