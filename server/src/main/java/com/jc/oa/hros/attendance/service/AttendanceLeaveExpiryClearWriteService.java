package com.jc.oa.hros.attendance.service;

import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import com.jc.oa.common.base.OaTexts;
import com.jc.oa.common.base.OaTime;
import com.jc.oa.hros.attendance.AttendanceLeaveExpiryConstants;
import com.jc.oa.hros.attendance.dto.AttendanceLeaveSchemaView;
import com.jc.oa.hros.attendance.entity.AttendanceLeaveBalanceEntity;
import com.jc.oa.hros.attendance.entity.AttendanceLeaveSchemaEntity;
import com.jc.oa.hros.attendance.entity.AttendanceLeaveTypeEntity;
import com.jc.oa.hros.attendance.enums.AttendanceLeaveTypeEnum;
import com.jc.oa.hros.attendance.mapper.AttendanceLeaveBalanceLogMapper;
import com.jc.oa.hros.attendance.mapper.AttendanceLeaveBalanceMapper;
import com.jc.oa.hros.attendance.mapper.AttendanceLeaveSchemaMapper;
import com.jc.oa.hros.attendance.mapper.AttendanceLeaveTypeMapper;
import com.jc.oa.hros.attendance.util.AttendanceSchemaAssignParser;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * 额度种假期到期自动清零写服务 (V349):
 * ① 年假 (leaveType=5): 不论有效期模式, 清 stat_year < 当前年的全部剩余桶 (次年 1/1 生效);
 * ② 非年假方案: 按方案 endDate, 结束日期当天仍有效, 次日凌晨清该方案覆盖的员工×年度桶剩余;
 * ③ 无方案的额度种 (如调休手动账) 不自动清零; 流水 change_type=9 到期清零 (非清零分界,
 *    保留历史发放/已用), 幂等: 剩余 <=0 不写流水。
 */
@Service
@Transactional
@RequiredArgsConstructor
public class AttendanceLeaveExpiryClearWriteService {

    private final AttendanceLeaveBalanceMapper balanceMapper;
    private final AttendanceLeaveBalanceLogMapper logMapper;
    private final AttendanceLeaveSchemaMapper schemaMapper;
    private final AttendanceLeaveTypeMapper leaveTypeMapper;
    private final AttendanceBalanceLedgerSupport ledger;

    /** 清零全部已到期额度桶 (业务日 today: 年假清往年, 非年假方案清 endDate < today); 返回写流水桶数 */
    public int clearExpired(LocalDate today) {
        Map<Integer, String> typeNames = leaveTypeNames();
        Map<BucketKey, LocalDate> candidates = new LinkedHashMap<>();
        collectAnnual(today.getYear(), candidates);
        collectNonAnnual(today, candidates);
        int cleared = 0;
        for (Map.Entry<BucketKey, LocalDate> entry : candidates.entrySet()) {
            String leaveTypeName = typeNames.getOrDefault(entry.getKey().leaveType(),
                    AttendanceLeaveTypeEnum.textOf(entry.getKey().leaveType()));
            if (clearBucket(entry.getKey(), entry.getValue(), leaveTypeName)) {
                cleared++;
            }
        }
        return cleared;
    }

    /** 年假候选桶: 余额行 ∪ 往年流水组合 (不考虑方案是否存在/启用/autoGrant) */
    private void collectAnnual(int currentYear, Map<BucketKey, LocalDate> out) {
        int type = AttendanceLeaveTypeEnum.ANNUAL.code();
        List<AttendanceLeaveBalanceEntity> rows = balanceMapper.selectList(
                Wrappers.<AttendanceLeaveBalanceEntity>lambdaQuery()
                        .eq(AttendanceLeaveBalanceEntity::getLeaveType, type)
                        .lt(AttendanceLeaveBalanceEntity::getStatYear, currentYear));
        for (AttendanceLeaveBalanceEntity row : rows) {
            if (row.getStatYear() != null) {
                putBucket(out, new BucketKey(row.getEmployeeId(), type, row.getStatYear()),
                        LocalDate.of(row.getStatYear(), 12, 31));
            }
        }
        for (AttendanceLeaveBalanceLogMapper.BalanceBucketRow row
                : logMapper.distinctBucketsBefore(type, currentYear)) {
            putBucket(out, new BucketKey(row.employeeId(), type, row.statYear()),
                    LocalDate.of(row.statYear(), 12, 31));
        }
    }

    /** 非年假候选桶: 未删方案 (停用也算) 覆盖的员工×年度桶, 到期日取同桶方案最大 endDate, 过期 (<today) 才入候选 */
    private void collectNonAnnual(LocalDate today, Map<BucketKey, LocalDate> out) {
        List<AttendanceLeaveSchemaEntity> schemes = schemaMapper.selectList(
                Wrappers.<AttendanceLeaveSchemaEntity>lambdaQuery()
                        .ne(AttendanceLeaveSchemaEntity::getLeaveType,
                                AttendanceLeaveTypeEnum.ANNUAL.code())
                        .isNotNull(AttendanceLeaveSchemaEntity::getEndDate));
        Map<BucketKey, LocalDate> expiryByBucket = new LinkedHashMap<>();
        for (AttendanceLeaveSchemaEntity scheme : schemes) {
            accumulateScheme(scheme, expiryByBucket);
        }
        for (Map.Entry<BucketKey, LocalDate> entry : expiryByBucket.entrySet()) {
            if (entry.getValue().isBefore(today)) {
                out.putIfAbsent(entry.getKey(), entry.getValue());
            }
        }
    }

    private void accumulateScheme(AttendanceLeaveSchemaEntity scheme,
            Map<BucketKey, LocalDate> expiryByBucket) {
        List<Long> employees = AttendanceSchemaAssignParser.parseEmployeeIds(scheme.getEmployeeIds());
        List<AttendanceLeaveSchemaView.YearDays> yearDays =
                AttendanceSchemaAssignParser.parseYearDays(scheme.getYearDays());
        for (Long employeeId : employees) {
            for (AttendanceLeaveSchemaView.YearDays day : yearDays) {
                if (day.days() != null && day.days().signum() > 0) {
                    BucketKey key = new BucketKey(employeeId, scheme.getLeaveType(), day.year());
                    putBucketByMax(expiryByBucket, key, scheme.getEndDate());
                }
            }
        }
    }

    private boolean clearBucket(BucketKey key, LocalDate expiryDate, String leaveTypeName) {
        String remark = String.format(AttendanceLeaveExpiryConstants.REMARK_EXPIRY_CLEAR,
                OaTexts.text(leaveTypeName), key.year(), expiryDate.format(OaTime.DATE));
        if (Integer.valueOf(AttendanceLeaveTypeEnum.COMPENSATORY.code()).equals(key.leaveType())) {
            int remaining = ledger.compensatoryMinutesOf(key.employeeId(), key.year());
            if (remaining <= 0) {
                return false;
            }
            ledger.appendLog(key.employeeId(), key.leaveType(), key.year(),
                    AttendanceLeaveExpiryConstants.BALANCE_EXPIRY_CLEAR, BigDecimal.ZERO, null, null,
                    remark, -remaining, null);
            return true;
        }
        BigDecimal remaining = ledger.balanceAfter(key.employeeId(), key.leaveType(), key.year());
        if (remaining.signum() <= 0) {
            return false;
        }
        ledger.appendLog(key.employeeId(), key.leaveType(), key.year(),
                AttendanceLeaveExpiryConstants.BALANCE_EXPIRY_CLEAR, remaining.negate(), BigDecimal.ZERO,
                null, remark, 0, null);
        return true;
    }

    private Map<Integer, String> leaveTypeNames() {
        return leaveTypeMapper.selectList(Wrappers.<AttendanceLeaveTypeEntity>lambdaQuery()).stream()
                .collect(Collectors.toMap(AttendanceLeaveTypeEntity::getCode,
                        AttendanceLeaveTypeEntity::getName, (a, b) -> a));
    }

    private static void putBucket(Map<BucketKey, LocalDate> out, BucketKey key, LocalDate date) {
        if (key.employeeId() != null && key.year() != null && date != null) {
            out.putIfAbsent(key, date);
        }
    }

    private static void putBucketByMax(Map<BucketKey, LocalDate> out, BucketKey key, LocalDate date) {
        if (key.employeeId() == null || key.year() == null || date == null) {
            return;
        }
        LocalDate old = out.get(key);
        if (old == null || date.isAfter(old)) {
            out.put(key, date);
        }
    }

    private record BucketKey(Long employeeId, Integer leaveType, Integer year) {
    }
}