package com.jc.oa.hros.attendance.service;

import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import com.jc.oa.common.base.OaTime;
import com.jc.oa.common.security.ActorUtils;
import com.jc.oa.hros.attendance.entity.AttendanceGroupEntity;
import com.jc.oa.hros.attendance.entity.AttendanceGroupMonthEntity;
import com.jc.oa.hros.attendance.entity.AttendanceShiftEntity;
import com.jc.oa.hros.attendance.mapper.AttendanceGroupMapper;
import com.jc.oa.hros.attendance.mapper.AttendanceGroupMonthMapper;
import com.jc.oa.hros.attendance.mapper.AttendanceShiftMapper;
import java.time.LocalDateTime;
import java.time.YearMonth;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

/**
 * 基地门户隐式纯净考勤组域内落库协作器（总纲 19b：实体与 Mapper 不出 hros.attendance 域）。
 */
@Component
@RequiredArgsConstructor
class AttendanceImplicitGroupSupport {

    private static final String IMPLICIT_GROUP_SUFFIX = "·默认考勤组";
    private static final int GROUP_TYPE_SCHEDULED = 2;
    private static final int DEFAULT_WEEKDAY_MASK = 31;
    private static final String SQL_LIMIT_ONE = "LIMIT 1";

    private final AttendanceGroupMapper groupMapper;
    private final AttendanceGroupMonthMapper groupMonthMapper;
    private final AttendanceShiftMapper shiftMapper;

    @Transactional
    long ensureImplicitGroup(long baseId, String baseName) {
        AttendanceGroupEntity existing = groupMapper.selectOne(
                Wrappers.<AttendanceGroupEntity>lambdaQuery()
                        .eq(AttendanceGroupEntity::getBaseId, baseId)
                        .eq(AttendanceGroupEntity::getEnabled, Boolean.TRUE)
                        .orderByAsc(AttendanceGroupEntity::getId)
                        .last(SQL_LIMIT_ONE));
        if (existing != null) {
            return existing.getId();
        }
        String safeName = (baseName == null || baseName.isBlank())
                ? ("基地" + baseId + IMPLICIT_GROUP_SUFFIX)
                : (baseName.trim() + IMPLICIT_GROUP_SUFFIX);
        AttendanceGroupEntity created = new AttendanceGroupEntity();
        created.setName(safeName);
        created.setAttendanceType(GROUP_TYPE_SCHEDULED);
        created.setShiftId(resolveDefaultShiftId());
        created.setWorkdays(DEFAULT_WEEKDAY_MASK);
        created.setBiweekly(Boolean.FALSE);
        created.setEnabled(Boolean.TRUE);
        created.setBaseId(baseId);
        groupMapper.insert(created);
        return created.getId();
    }

    @Transactional(readOnly = true)
    boolean isImplicitMonthSealed(long baseId, YearMonth ym) {
        AttendanceGroupMonthEntity gm = groupMonthMapper.selectOne(
                Wrappers.<AttendanceGroupMonthEntity>lambdaQuery()
                        .eq(AttendanceGroupMonthEntity::getBaseId, baseId)
                        .eq(AttendanceGroupMonthEntity::getStatYear, ym.getYear())
                        .eq(AttendanceGroupMonthEntity::getStatMonth, ym.getMonthValue())
                        .eq(AttendanceGroupMonthEntity::getSealed, Boolean.TRUE)
                        .last(SQL_LIMIT_ONE));
        return gm != null;
    }

    @Transactional
    void sealImplicitMonth(long baseId, String baseName, YearMonth ym) {
        long groupId = ensureImplicitGroup(baseId, baseName);
        Long actorId = ActorUtils.require().userId();
        LocalDateTime now = OaTime.now();
        AttendanceGroupMonthEntity existing = groupMonthMapper.selectOne(
                Wrappers.<AttendanceGroupMonthEntity>lambdaQuery()
                        .eq(AttendanceGroupMonthEntity::getGroupId, groupId)
                        .eq(AttendanceGroupMonthEntity::getStatYear, ym.getYear())
                        .eq(AttendanceGroupMonthEntity::getStatMonth, ym.getMonthValue())
                        .last(SQL_LIMIT_ONE));
        if (existing != null) {
            existing.setSealed(Boolean.TRUE);
            existing.setSealedAt(now);
            existing.setSealedBy(actorId);
            existing.setBaseId(baseId);
            groupMonthMapper.updateById(existing);
            return;
        }
        AttendanceGroupMonthEntity row = new AttendanceGroupMonthEntity();
        row.setGroupId(groupId);
        row.setStatYear(ym.getYear());
        row.setStatMonth(ym.getMonthValue());
        row.setSealed(Boolean.TRUE);
        row.setSealedAt(now);
        row.setSealedBy(actorId);
        row.setBaseId(baseId);
        groupMonthMapper.insert(row);
    }

    @Transactional
    boolean unsealImplicitMonth(long baseId, YearMonth ym, String reason) {
        AttendanceGroupMonthEntity existing = groupMonthMapper.selectOne(
                Wrappers.<AttendanceGroupMonthEntity>lambdaQuery()
                        .eq(AttendanceGroupMonthEntity::getBaseId, baseId)
                        .eq(AttendanceGroupMonthEntity::getStatYear, ym.getYear())
                        .eq(AttendanceGroupMonthEntity::getStatMonth, ym.getMonthValue())
                        .eq(AttendanceGroupMonthEntity::getSealed, Boolean.TRUE)
                        .last(SQL_LIMIT_ONE));
        if (existing == null) {
            return false;
        }
        existing.setSealed(Boolean.FALSE);
        existing.setUnsealedAt(OaTime.now());
        existing.setUnsealedBy(ActorUtils.require().userId());
        existing.setUnsealReason(reason.trim());
        groupMonthMapper.updateById(existing);
        return true;
    }

    private long resolveDefaultShiftId() {
        AttendanceShiftEntity shift = shiftMapper.selectOne(
                Wrappers.<AttendanceShiftEntity>lambdaQuery()
                        .orderByAsc(AttendanceShiftEntity::getId)
                        .last(SQL_LIMIT_ONE));
        return shift == null ? 0L : shift.getId();
    }
}
