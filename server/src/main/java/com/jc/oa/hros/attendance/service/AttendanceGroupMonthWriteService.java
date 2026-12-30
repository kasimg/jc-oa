package com.jc.oa.hros.attendance.service;

import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import com.jc.oa.common.base.OaTime;
import com.jc.oa.common.security.ActorUtils;
import com.jc.oa.hros.attendance.AttendanceArchiveConstants;
import com.jc.oa.hros.attendance.AttendanceErrorCode;
import com.jc.oa.hros.attendance.dto.AttendanceGroupMonthSealRequest;
import com.jc.oa.hros.attendance.dto.AttendanceGroupMonthUnsealRequest;
import com.jc.oa.hros.attendance.dto.AttendanceGroupMonthView;
import com.jc.oa.hros.attendance.dto.AttendanceMonthlyAdjustRequest;
import com.jc.oa.hros.attendance.dto.AttendanceMonthlyView;
import com.jc.oa.hros.attendance.entity.AttendanceGroupEntity;
import com.jc.oa.hros.attendance.entity.AttendanceGroupMonthEntity;
import com.jc.oa.hros.attendance.entity.AttendanceGroupMonthMemberEntity;
import com.jc.oa.hros.attendance.entity.AttendanceMonthlyEntity;
import com.jc.oa.hros.attendance.enums.AttendanceArchiveActionEnum;
import com.jc.oa.hros.attendance.factory.AttendanceFactory;
import com.jc.oa.hros.attendance.factory.AttendanceGroupMonthFactory;
import com.jc.oa.hros.attendance.factory.AttendanceMonthlyFactory;
import com.jc.oa.hros.attendance.mapper.AttendanceGroupMonthMapper;
import com.jc.oa.hros.attendance.mapper.AttendanceGroupMonthMemberMapper;
import com.jc.oa.hros.attendance.mapper.AttendanceMonthlyAdjustLogMapper;
import com.jc.oa.hros.attendance.mapper.AttendanceMonthlyMapper;
import com.jc.oa.hros.attendance.mapping.AttendanceGroupMonthMapping;
import com.jc.oa.hros.attendance.mapping.AttendanceMapping;
import com.jc.oa.hros.org.util.OrgIdUtils;
import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.time.YearMonth;
import java.util.List;
import java.util.function.IntConsumer;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * 整组封账流转写服务 (V292 方案 v2 第二刀 D9–D13/D29): 封账/解封按「考勤组×月」一步,
 * 财务落档与行级封账下线; 人事改判保留 (原语义, 锁判据改为组已封账)。
 * 封账执行 = 写封账行 (sealed=true) → 重建名单快照 (旧快照软删后插) → 逐成员调休清零折钱
 * (pay_settled_at 幂等) → 每人写 action=1 留痕; 前置全闸在 AttendanceGroupMonthSealValidator。
 * 解封 = sealed=false + unsealed 三列, 不动确认状态、不删快照 (重封重建)。
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class AttendanceGroupMonthWriteService {

    private final AttendanceGroupMonthMapper groupMonthMapper;
    private final AttendanceGroupMonthMemberMapper snapshotMapper;
    private final AttendanceMonthlyMapper monthlyMapper;
    private final AttendanceMonthlyAdjustLogMapper logMapper;
    private final AttendanceGroupMonthQueryService groupMonthQueryService;
    private final AttendanceGroupMonthSealValidator sealValidator;
    private final AttendanceMonthlyWriteService monthlyWriteService;
    private final AttendanceLeaveBalanceAdjustWriteService adjustService;
    private final AttendanceArchiveValidator archiveValidator;
    private final AttendanceMonthLockValidator monthLock;
    private final AttendanceQueryService queryService;
    private final AttendanceFactory factory;
    private final AttendanceGroupMonthFactory groupMonthFactory;
    private final AttendanceMonthlyFactory monthlyFactory;

    /** 整组封账: 组存在 → 已结束月闸 → 前置四闸 → 封账行(固化base_id)/快照/折钱(纯净基地组跳过)/留痕 */
    @Transactional
    public AttendanceGroupMonthView seal(AttendanceGroupMonthSealRequest req) {
        AttendanceGroupEntity group = AttendanceErrorCode.GROUP_NOT_FOUND.require(
                queryService.findGroupOrNull(OrgIdUtils.parseOrNull(req.groupId())));
        int year = factory.requireYear(req.year());
        int month = factory.requireMonth(req.month());
        archiveValidator.requireClosedMonth(year, month);
        List<Long> members = sealValidator.assertSealable(group, year, month);
        AttendanceGroupMonthEntity row = storeSealed(group, year, month);
        rebuildSnapshot(row.getId(), members);
        settleAndLog(group, members, year, month);
        return AttendanceGroupMonthMapping.view(row);
    }

    /** 整组解封: 组存在 → 已封账行/理由/计薪未封账闸 → sealed=false + 解封三列 (不删快照) */
    @Transactional
    public AttendanceGroupMonthView unseal(AttendanceGroupMonthUnsealRequest req) {
        AttendanceGroupEntity group = AttendanceErrorCode.GROUP_NOT_FOUND.require(
                queryService.findGroupOrNull(OrgIdUtils.parseOrNull(req.groupId())));
        int year = factory.requireYear(req.year());
        int month = factory.requireMonth(req.month());
        AttendanceGroupMonthEntity row = groupMonthQueryService.findOrNull(group.getId(), year, month);
        String reason = sealValidator.assertUnsealable(row, group.getName(), year, month, req.remark());
        LocalDateTime now = OaTime.now();
        Long operator = ActorUtils.idOrNull();
        groupMonthMapper.update(null, Wrappers.<AttendanceGroupMonthEntity>lambdaUpdate()
                .set(AttendanceGroupMonthEntity::getSealed, Boolean.FALSE)
                .set(AttendanceGroupMonthEntity::getUnsealedAt, now)
                .set(AttendanceGroupMonthEntity::getUnsealedBy, operator)
                .set(AttendanceGroupMonthEntity::getUnsealReason, reason)
                .eq(AttendanceGroupMonthEntity::getId, row.getId()));
        row.setSealed(Boolean.FALSE);
        row.setUnsealedAt(now);
        row.setUnsealedBy(operator);
        row.setUnsealReason(reason);
        return AttendanceGroupMonthMapping.view(row);
    }

    /** 人事改判 (原语义): 组未封账才可改一列 + 留痕 (old/new/理由); 封账月拒 ATT-1082 */
    @Transactional
    public AttendanceMonthlyView adjust(AttendanceMonthlyAdjustRequest req) {
        YearMonth ym = YearMonth.of(factory.requireYear(req.year()), factory.requireMonth(req.month()));
        AttendanceMonthlyEntity monthly = AttendanceErrorCode.MONTHLY_NOT_FOUND.require(
                monthlyWriteService.findRow(OrgIdUtils.parseOrNull(req.employeeId()),
                        ym.getYear(), ym.getMonthValue()));
        String name = monthlyWriteService.employeeName(monthly.getEmployeeId());
        monthLock.requireOpen(monthly.getEmployeeId(), name, ym.atDay(1), ym.atEndOfMonth());
        archiveValidator.requireAdjustable(req.field(), req.value());
        String remark = archiveValidator.requireRemark(req.remark());
        String oldValue = applyField(monthly, req.field(), req.value());
        monthlyMapper.updateById(monthly);
        logMapper.insert(monthlyFactory.archiveLog(monthly, AttendanceArchiveActionEnum.ARCHIVE_ADJUST.code(),
                req.field(), oldValue, adjustText(req.value()), remark, ActorUtils.idOrNull()));
        return AttendanceMapping.monthlyView(monthly, name, false, null);
    }

    /** 封账行 upsert: 无行建行并固化 base_id, 有行 (解封后重封) 置 sealed=true 并刷新封账时间/人 */
    private AttendanceGroupMonthEntity storeSealed(AttendanceGroupEntity group, int statYear, int statMonth) {
        AttendanceGroupMonthEntity row = groupMonthQueryService.findOrNull(group.getId(), statYear, statMonth);
        LocalDateTime now = OaTime.now();
        Long operator = ActorUtils.idOrNull();
        if (row == null) {
            row = groupMonthFactory.groupMonth(group.getId(), statYear, statMonth, group.getBaseId());
            row.setSealed(Boolean.TRUE);
            row.setSealedAt(now);
            row.setSealedBy(operator);
            groupMonthMapper.insert(row);
            return row;
        }
        Long baseId = row.getBaseId() != null ? row.getBaseId() : group.getBaseId();
        groupMonthMapper.update(null, Wrappers.<AttendanceGroupMonthEntity>lambdaUpdate()
                .set(AttendanceGroupMonthEntity::getSealed, Boolean.TRUE)
                .set(AttendanceGroupMonthEntity::getSealedAt, now)
                .set(AttendanceGroupMonthEntity::getSealedBy, operator)
                .set(row.getBaseId() == null && baseId != null, AttendanceGroupMonthEntity::getBaseId, baseId)
                .eq(AttendanceGroupMonthEntity::getId, row.getId()));
        row.setSealed(Boolean.TRUE);
        row.setSealedAt(now);
        row.setSealedBy(operator);
        row.setBaseId(baseId);
        return row;
    }

    /** 名单快照重建 (D29): 先软删该封账行旧快照, 再按本次在册口径插新行 */
    private void rebuildSnapshot(Long groupMonthId, List<Long> members) {
        snapshotMapper.delete(Wrappers.<AttendanceGroupMonthMemberEntity>lambdaQuery()
                .eq(AttendanceGroupMonthMemberEntity::getGroupMonthId, groupMonthId));
        for (Long employeeId : members) {
            snapshotMapper.insert(groupMonthFactory.snapshotMember(groupMonthId, employeeId));
        }
    }

    /** 折钱 + 留痕: 纯净单基地考勤组 (base_id != null) 跳过调休清零折钱; 总部/保密区照旧走调休清零 */
    private void settleAndLog(AttendanceGroupEntity group, List<Long> members, int statYear, int statMonth) {
        boolean pureBaseGroup = group.getBaseId() != null;
        for (Long employeeId : members) {
            AttendanceMonthlyEntity monthly = AttendanceErrorCode.MONTHLY_NOT_FOUND.require(
                    monthlyWriteService.findRow(employeeId, statYear, statMonth));
            if (!pureBaseGroup) {
                settleCompensatory(monthly);
            }
            logMapper.insert(monthlyFactory.archiveLog(monthly,
                    AttendanceArchiveActionEnum.ARCHIVE_SEAL.code(), null, null, null,
                    AttendanceArchiveActionEnum.ARCHIVE_SEAL.text(), ActorUtils.idOrNull()));
        }
    }

    /** 调休折钱 (C4): 首次封账清零写 overtime_pay_minutes + pay_settled_at; 已结算过则跳过 */
    private void settleCompensatory(AttendanceMonthlyEntity monthly) {
        if (monthly.getPaySettledAt() != null) {
            log.info(AttendanceArchiveConstants.LOG_SEAL_SETTLED_SKIP,
                    monthlyWriteService.employeeName(monthly.getEmployeeId()), monthly.getStatYear(),
                    monthly.getStatMonth());
            return;
        }
        String name = monthlyWriteService.employeeName(monthly.getEmployeeId());
        int cleared = adjustService.clearMinutesForSeal(monthly.getEmployeeId(), monthly.getStatYear());
        LocalDateTime now = OaTime.now();
        monthly.setOvertimePayMinutes(cleared);
        monthly.setPaySettledAt(now);
        monthlyMapper.update(null, Wrappers.<AttendanceMonthlyEntity>lambdaUpdate()
                .set(AttendanceMonthlyEntity::getOvertimePayMinutes, cleared)
                .set(AttendanceMonthlyEntity::getPaySettledAt, now)
                .eq(AttendanceMonthlyEntity::getId, monthly.getId()));
        log.info(AttendanceArchiveConstants.LOG_SEAL_CLEARED, name, monthly.getStatYear(),
                monthly.getStatMonth(), cleared);
    }

    /** 改判列落值 (白名单与值域已由 Validator 闸; 返回旧值文本供留痕, 实出勤保留小数) */
    private static String applyField(AttendanceMonthlyEntity m, String field, BigDecimal value) {
        if (AttendanceArchiveConstants.FIELD_ATTEND_DAYS.equals(field)) {
            String old = adjustText(m.getAttendDays());
            m.setAttendDays(value);
            return old;
        }
        int v = value.intValueExact();
        return switch (field) {
            case AttendanceArchiveConstants.FIELD_LATE_COUNT -> swap(m.getLateCount(), v, m::setLateCount);
            case AttendanceArchiveConstants.FIELD_LATE_MINUTES -> swap(m.getLateMinutes(), v, m::setLateMinutes);
            case AttendanceArchiveConstants.FIELD_EARLY_COUNT -> swap(m.getEarlyCount(), v, m::setEarlyCount);
            case AttendanceArchiveConstants.FIELD_EARLY_MINUTES -> swap(m.getEarlyMinutes(), v, m::setEarlyMinutes);
            case AttendanceArchiveConstants.FIELD_MISS_CARD_COUNT -> swap(m.getMissCardCount(), v, m::setMissCardCount);
            case AttendanceArchiveConstants.FIELD_ABSENT_DAYS -> swap(m.getAbsentDays(), v, m::setAbsentDays);
            default -> swap(m.getShouldDays(), v, m::setShouldDays);
        };
    }

    /** 写整数值并返回旧值文本 (留痕形状与改判前一致: 整数十进制 / 空值 "null") */
    private static String swap(Integer old, int value, IntConsumer setter) {
        setter.accept(value);
        return String.valueOf(old);
    }

    /** 留痕值文本: 去尾零 (22.5 不显 22.500; 整数 20 不显 20.000) */
    private static String adjustText(BigDecimal value) {
        return value == null ? String.valueOf(value) : value.stripTrailingZeros().toPlainString();
    }
}