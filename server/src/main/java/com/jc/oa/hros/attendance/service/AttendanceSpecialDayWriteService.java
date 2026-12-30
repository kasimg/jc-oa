package com.jc.oa.hros.attendance.service;

import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import com.jc.oa.common.base.OaConstants;
import com.jc.oa.hros.attendance.AttendanceErrorCode;
import com.jc.oa.hros.attendance.dto.AttendanceIdRequest;
import com.jc.oa.hros.attendance.dto.AttendanceSpecialDaySaveRequest;
import com.jc.oa.hros.attendance.dto.AttendanceSpecialDayView;
import com.jc.oa.hros.attendance.entity.AttendanceGroupSpecialDayEntity;
import com.jc.oa.hros.attendance.factory.AttendanceCalendarFactory;
import com.jc.oa.hros.attendance.mapper.AttendanceGroupSpecialDayMapper;
import com.jc.oa.hros.attendance.mapping.AttendanceMapping;
import com.jc.oa.hros.org.util.OrgIdUtils;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * 组级特殊日期写服务 (V144 刀1): 新增/编辑 + 删除, 挂 attendance.group.edit 点。
 * 组存在性闸 (ATT-1001) + 组×日期未删行内唯一 (ATT-1058)。
 */
@Service
@RequiredArgsConstructor
public class AttendanceSpecialDayWriteService {

    private final AttendanceGroupSpecialDayMapper specialDayMapper;
    private final AttendanceQueryService queryService;
    private final AttendanceCalendarFactory calendarFactory;

    /** 新增/编辑合一: 组存在闸 → 组×日期查重 (编辑排除自身) → 落库 → 回显行 */
    @Transactional
    public AttendanceSpecialDayView save(AttendanceSpecialDaySaveRequest req) {
        Long id = OrgIdUtils.parseOrNull(req.id());
        AttendanceGroupSpecialDayEntity current = id == null ? null
                : AttendanceErrorCode.SPECIAL_DAY_NOT_FOUND.require(specialDayMapper.selectById(id));
        AttendanceGroupSpecialDayEntity entity = calendarFactory.specialDay(req);
        AttendanceErrorCode.GROUP_NOT_FOUND.require(queryService.findGroupOrNull(entity.getGroupId()));
        assertPairUnique(entity, current);
        if (current == null) {
            specialDayMapper.insert(entity);
        } else {
            entity.setId(current.getId());
            specialDayMapper.updateById(entity);
        }
        return AttendanceMapping.specialDayView(specialDayMapper.selectById(entity.getId()));
    }

    /** 删除: 查无 ATT-1059; 逻辑删 */
    @Transactional
    public void delete(AttendanceIdRequest req) {
        AttendanceGroupSpecialDayEntity special = AttendanceErrorCode.SPECIAL_DAY_NOT_FOUND
                .require(specialDayMapper.selectById(OrgIdUtils.parseOrNull(req.id())));
        specialDayMapper.deleteById(special.getId());
    }

    /** 组×日期未删行内唯一, 编辑排除自身 (ATT-1058) */
    private void assertPairUnique(AttendanceGroupSpecialDayEntity entity,
            AttendanceGroupSpecialDayEntity self) {
        AttendanceGroupSpecialDayEntity hit = specialDayMapper.selectOne(
                Wrappers.<AttendanceGroupSpecialDayEntity>lambdaQuery()
                        .eq(AttendanceGroupSpecialDayEntity::getGroupId, entity.getGroupId())
                        .eq(AttendanceGroupSpecialDayEntity::getSpecialDate, entity.getSpecialDate())
                        .ne(self != null, AttendanceGroupSpecialDayEntity::getId,
                                self == null ? null : self.getId())
                        .last(OaConstants.SQL_LIMIT_ONE));
        if (hit != null) {
            throw AttendanceErrorCode.SPECIAL_DAY_DUPLICATE.of();
        }
    }
}
