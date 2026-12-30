package com.jc.oa.hros.attendance.service;

import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import com.jc.oa.common.base.OaConstants;
import com.jc.oa.hros.attendance.AttendanceErrorCode;
import com.jc.oa.hros.attendance.dto.AttendanceHolidaySaveRequest;
import com.jc.oa.hros.attendance.dto.AttendanceHolidayView;
import com.jc.oa.hros.attendance.dto.AttendanceIdRequest;
import com.jc.oa.hros.attendance.entity.AttendanceHolidayEntity;
import com.jc.oa.hros.attendance.factory.AttendanceCalendarFactory;
import com.jc.oa.hros.attendance.mapper.AttendanceHolidayMapper;
import com.jc.oa.hros.attendance.mapping.AttendanceMapping;
import com.jc.oa.hros.org.util.OrgIdUtils;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import java.time.LocalDate;

/**
 * 全局节假日写服务 (V144 刀1): 新增/编辑 + 删除。
 * 日期未删行内唯一 (ATT-1056, 编辑排除自身; DB partial unique 兜底) —— 演示种子的休日
 * 可编辑可删, 调休班日由本服务维护 (官方口径人工录入, 不做自动同步)。
 */
@Service
@RequiredArgsConstructor
public class AttendanceHolidayWriteService {

    private final AttendanceHolidayMapper holidayMapper;
    private final AttendanceCalendarFactory calendarFactory;

    /** 新增/编辑合一: id 空 = 插入; 日期查重 (编辑排除自身) → 落库 → 回显行 */
    @Transactional
    public AttendanceHolidayView save(AttendanceHolidaySaveRequest req) {
        Long id = OrgIdUtils.parseOrNull(req.id());
        AttendanceHolidayEntity current = id == null ? null
                : AttendanceErrorCode.HOLIDAY_NOT_FOUND.require(holidayMapper.selectById(id));
        AttendanceHolidayEntity entity = calendarFactory.holiday(req);
        assertDateUnique(entity.getHolidayDate(), current);
        if (current == null) {
            holidayMapper.insert(entity);
        } else {
            entity.setId(current.getId());
            holidayMapper.updateById(entity);
        }
        return AttendanceMapping.holidayView(holidayMapper.selectById(entity.getId()));
    }

    /** 删除: 查无 ATT-1057; 逻辑删 */
    @Transactional
    public void delete(AttendanceIdRequest req) {
        AttendanceHolidayEntity holiday = AttendanceErrorCode.HOLIDAY_NOT_FOUND.require(
                holidayMapper.selectById(OrgIdUtils.parseOrNull(req.id())));
        holidayMapper.deleteById(holiday.getId());
    }

    /** 节假日日期未删行内唯一, 编辑排除自身 (ATT-1056) */
    private void assertDateUnique(LocalDate date, AttendanceHolidayEntity self) {
        if (date == null) {
            return;
        }
        AttendanceHolidayEntity hit = holidayMapper.selectOne(
                Wrappers.<AttendanceHolidayEntity>lambdaQuery()
                        .eq(AttendanceHolidayEntity::getHolidayDate, date)
                        .ne(self != null, AttendanceHolidayEntity::getId,
                                self == null ? null : self.getId())
                        .last(OaConstants.SQL_LIMIT_ONE));
        if (hit != null) {
            throw AttendanceErrorCode.HOLIDAY_DATE_DUPLICATE.of(date);
        }
    }
}
