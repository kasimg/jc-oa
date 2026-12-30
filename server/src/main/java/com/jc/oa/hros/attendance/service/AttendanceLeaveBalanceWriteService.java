package com.jc.oa.hros.attendance.service;

import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import com.jc.oa.common.base.OaConstants;
import com.jc.oa.common.base.OaTexts;
import com.jc.oa.hros.attendance.AttendanceConstants;
import com.jc.oa.hros.attendance.AttendanceErrorCode;
import com.jc.oa.hros.attendance.dto.AttendanceIdRequest;
import com.jc.oa.hros.attendance.dto.AttendanceLeaveBalanceBatchSaveRequest;
import com.jc.oa.hros.attendance.dto.AttendanceLeaveBalanceSaveRequest;
import com.jc.oa.hros.attendance.dto.AttendanceLeaveBalanceView;
import com.jc.oa.hros.attendance.entity.AttendanceLeaveBalanceEntity;
import com.jc.oa.hros.attendance.entity.AttendanceLeaveBalanceLogEntity;
import com.jc.oa.hros.attendance.enums.AttendanceLeaveTypeEnum;
import com.jc.oa.hros.attendance.factory.AttendanceFactory;
import com.jc.oa.hros.attendance.mapper.AttendanceEmployeeRefMapper;
import com.jc.oa.hros.attendance.mapper.AttendanceLeaveBalanceMapper;
import com.jc.oa.hros.org.util.OrgIdUtils;
import java.math.BigDecimal;
import java.util.List;
import java.util.Objects;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * 假期余额写服务: 只维护「授予额度」(V113 半派生模型 —— 已用/剩余不落表、无回写链,
 * 读端点派生见 AttendanceLeaveBalanceQueryService)。
 * 新增/编辑合一 (id 空 = 新增); 员工×假种×年度 未删行内唯一 (ATT-1042, 编辑排除自身,
 * DB partial unique 兜底, 同 ATT-1002 风格); 删除为逻辑删。
 * 与 approval 联动**只读** —— 请假审批通过不改本表、本表写侧也不碰单据。
 * F-D8 (2026-11-05): save/delete 落「授予覆写」留痕流水 (change_type 8, days 恒 0
 * 不参与派生) —— V146「调整写流水」此前未覆盖本口, 覆写/删除无据可查。
 * 2026-12-25: saveBatch 多选员工批量分配同假种/年度/授予天数 (同一事务, 任一重复整批回滚);
 * 编辑授予时补调整流水抵消历史发放/调整净额, 保证结果 = 新授予 − 已用。
 */
@Service
@RequiredArgsConstructor
public class AttendanceLeaveBalanceWriteService {

    private final AttendanceLeaveBalanceMapper balanceMapper;
    private final AttendanceQueryService queryService;
    private final AttendanceLeaveBalanceQueryService balanceQueryService;
    private final AttendanceBalanceLedgerSupport ledger;
    private final AttendanceFactory factory;

    /** 值域闸在 Factory (年 ATT-1035 / 天数 ATT-1039) 与枚举 (假种 ATT-1038); 员工在册 ATT-1010 */
    @Transactional
    public AttendanceLeaveBalanceView save(AttendanceLeaveBalanceSaveRequest req) {
        Long id = OrgIdUtils.parseOrNull(req.id());
        AttendanceLeaveBalanceEntity current = id == null ? null
                : AttendanceErrorCode.BALANCE_NOT_FOUND.require(
                        balanceMapper.selectById(id));
        Long employeeId = AttendanceErrorCode.EMPLOYEE_NOT_FOUND.require(
                requireEmployeeOrNull(OrgIdUtils.parseOrNull(req.employeeId())));
        AttendanceLeaveTypeEnum type = AttendanceErrorCode.BALANCE_TYPE_INVALID.require(
                AttendanceLeaveTypeEnum.ofCode(req.leaveType()));
        int statYear = factory.requireYear(req.year());
        int grantedDays = factory.requireGrantedDays(req.grantedDays());
        // 删行后返回原行 (供回显)
        AttendanceLeaveBalanceEntity entity = current == null
                ? createNew(employeeId, type, statYear, grantedDays, req.remark())
                : factory.leaveBalance(employeeId, type.code(), statYear, grantedDays, req.remark());
        if (current != null) {
            assertNoDuplicate(entity, current);
            String markRemark = String.format(AttendanceConstants.TEXT_BALANCE_SAVE_OVERWRITE,
                    grantedOf(current).stripTrailingZeros().toPlainString(),
                    Integer.toString(grantedDays));
            entity.setId(current.getId());
            balanceMapper.updateById(entity);
            appendGrantOverrideOffset(employeeId, type, statYear, grantedDays, markRemark);
            ledger.appendLog(employeeId, type.code(), statYear, AttendanceConstants.BALANCE_SAVE_MARK,
                    BigDecimal.ZERO, ledger.balanceAfter(employeeId, type.code(), statYear),
                    null, joinMarkRemark(markRemark, req.remark()), 0, null);
        }
        return balanceQueryService.echoView(entity.getId());
    }

    /** 批量分配额度 (多选员工同假种/年度/授予天数/备注; 同一事务, 任一员工失败整批回滚) */
    @Transactional
    public void saveBatch(AttendanceLeaveBalanceBatchSaveRequest req) {
        AttendanceLeaveTypeEnum type = AttendanceErrorCode.BALANCE_TYPE_INVALID.require(
                AttendanceLeaveTypeEnum.ofCode(req.leaveType()));
        int statYear = factory.requireYear(req.year());
        int grantedDays = factory.requireGrantedDays(req.grantedDays());
        List<String> employeeIds = req.employeeIds() == null ? List.of()
                : req.employeeIds().stream().map(OaTexts::trim).filter(OaTexts::hasText)
                        .distinct().toList();
        for (String rawId : employeeIds) {
            Long employeeId = AttendanceErrorCode.EMPLOYEE_NOT_FOUND.require(
                    requireEmployeeOrNull(OrgIdUtils.parseOrNull(rawId)));
            createNew(employeeId, type, statYear, grantedDays, req.remark());
        }
    }

    /** 新增额度行 + 授予留痕流水 (save 新增分支与 saveBatch 共用单源) */
    private AttendanceLeaveBalanceEntity createNew(Long employeeId, AttendanceLeaveTypeEnum type,
            int statYear, int grantedDays, String remark) {
        AttendanceLeaveBalanceEntity entity = factory.leaveBalance(employeeId, type.code(),
                statYear, grantedDays, remark);
        assertNoDuplicate(entity, null);
        balanceMapper.insert(entity);
        String markRemark = String.format(AttendanceConstants.TEXT_BALANCE_SAVE_ADD,
                Integer.toString(grantedDays));
        ledger.appendLog(employeeId, type.code(), statYear, AttendanceConstants.BALANCE_SAVE_MARK,
                BigDecimal.ZERO, ledger.balanceAfter(employeeId, type.code(), statYear),
                null, joinMarkRemark(markRemark, remark), 0, null);
        return entity;
    }

    /**
     * 编辑授予额度时对齐流水口径: 目标剩余 = 新授予 − 已用(change_type=2 Σ|days|),
     * 用一笔 BALANCE_ADJUST 抵消历史发放/调整净额 (如方案发放流水), 避免旧流水叠加导致剩余偏大。
     * 调休假走分钟账 (本口不折算), 保持原逻辑。
     */
    private void appendGrantOverrideOffset(Long employeeId, AttendanceLeaveTypeEnum type,
            int statYear, int grantedDays, String remark) {
        if (type == AttendanceLeaveTypeEnum.COMPENSATORY) {
            return;
        }
        List<AttendanceLeaveBalanceLogEntity> logs =
                balanceQueryService.logsAfterClear(employeeId, type.code(), statYear);
        BigDecimal logSum = logs.stream()
                .map(l -> l.getDays() == null ? BigDecimal.ZERO : l.getDays())
                .reduce(BigDecimal.ZERO, BigDecimal::add);
        BigDecimal used = logs.stream()
                .filter(l -> Integer.valueOf(AttendanceConstants.BALANCE_DEDUCT)
                        .equals(l.getChangeType()))
                .map(l -> l.getDays() == null ? BigDecimal.ZERO : l.getDays().abs())
                .reduce(BigDecimal.ZERO, BigDecimal::add);
        BigDecimal delta = used.negate().subtract(logSum);
        if (delta.signum() == 0) {
            return;
        }
        BigDecimal target = BigDecimal.valueOf(grantedDays).subtract(used);
        ledger.appendLog(employeeId, type.code(), statYear, AttendanceConstants.BALANCE_ADJUST,
                delta, target, null, remark, 0, null);
    }

    /** 删除守卫: 查无 ATT-1041; 逻辑删 (主数据禁物理 DELETE); 删后落覆写留痕 (F-D8 同口径) */
    @Transactional
    public void delete(AttendanceIdRequest req) {
        AttendanceLeaveBalanceEntity row = AttendanceErrorCode.BALANCE_NOT_FOUND.require(
                balanceMapper.selectById(OrgIdUtils.parseOrNull(req.id())));
        balanceMapper.deleteById(row.getId());
        ledger.appendLog(row.getEmployeeId(), row.getLeaveType(), row.getStatYear(),
                AttendanceConstants.BALANCE_SAVE_MARK, BigDecimal.ZERO,
                ledger.balanceAfter(row.getEmployeeId(), row.getLeaveType(), row.getStatYear()),
                null, String.format(AttendanceConstants.TEXT_BALANCE_SAVE_DELETE,
                        grantedOf(row).stripTrailingZeros().toPlainString()), 0, null);
    }

    /** granted 显示值 (new 列优先兜老列, 与读侧派生 grantedDaysOf 同口径) */
    private static BigDecimal grantedOf(AttendanceLeaveBalanceEntity row) {
        return row.getGrantedDaysNew() != null ? row.getGrantedDaysNew()
                : BigDecimal.valueOf(row.getGrantedDays() == null ? 0 : row.getGrantedDays());
    }

    /** 留痕备注拼请求备注 (备注语义 = 动作说明在前, 经办人补充在后) */
    private static String joinMarkRemark(String mark, String userRemark) {
        String tail = OaTexts.blankToNull(OaTexts.trim(OaTexts.text(userRemark)));
        return tail == null ? mark
                : String.format(AttendanceConstants.TEXT_BALANCE_SAVE_JOIN, mark, tail);
    }

    /** 员工在册闸 (维表反查口径同考勤写侧: null = 不存在/已删, 调用方 require 折 ATT-1010) */
    private Long requireEmployeeOrNull(Long employeeId) {
        if (employeeId == null) {
            return null;
        }
        return queryService.allEmployeeRows().stream()
                .map(AttendanceEmployeeRefMapper.EmployeeRow::employeeId)
                .filter(employeeId::equals)
                .findFirst().orElse(null);
    }

    /** 员工×假种×年度 未删行内唯一, 编辑排除自身 (ATT-1042, 文案吃人名+年度+假种) */
    private void assertNoDuplicate(AttendanceLeaveBalanceEntity entity,
            AttendanceLeaveBalanceEntity self) {
        AttendanceLeaveBalanceEntity hit = balanceMapper.selectOne(
                Wrappers.<AttendanceLeaveBalanceEntity>lambdaQuery()
                        .eq(AttendanceLeaveBalanceEntity::getEmployeeId, entity.getEmployeeId())
                        .eq(AttendanceLeaveBalanceEntity::getLeaveType, entity.getLeaveType())
                        .eq(AttendanceLeaveBalanceEntity::getStatYear, entity.getStatYear())
                        .ne(self != null, AttendanceLeaveBalanceEntity::getId,
                                self == null ? null : self.getId())
                        .last(OaConstants.SQL_LIMIT_ONE));
        if (hit != null) {
            String name = queryService.allEmployeeRows().stream()
                    .filter(row -> Objects.equals(entity.getEmployeeId(), row.employeeId()))
                    .map(AttendanceEmployeeRefMapper.EmployeeRow::empName)
                    .findFirst().orElse(OaTexts.text(String.valueOf(entity.getEmployeeId())));
            throw AttendanceErrorCode.BALANCE_DUPLICATE.of(name, entity.getStatYear(),
                    AttendanceLeaveTypeEnum.textOf(entity.getLeaveType()));
        }
    }
}