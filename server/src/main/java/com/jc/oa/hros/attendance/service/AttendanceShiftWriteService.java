package com.jc.oa.hros.attendance.service;

import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import com.jc.oa.common.base.OaConstants;
import com.jc.oa.common.base.OaTexts;
import com.jc.oa.hros.attendance.AttendanceErrorCode;
import com.jc.oa.hros.attendance.dto.AttendanceIdRequest;
import com.jc.oa.hros.attendance.dto.AttendanceShiftSaveRequest;
import com.jc.oa.hros.attendance.dto.AttendanceShiftView;
import com.jc.oa.hros.attendance.entity.AttendanceShiftEntity;
import com.jc.oa.hros.attendance.factory.AttendanceCalendarFactory;
import com.jc.oa.hros.attendance.mapper.AttendanceGroupMapper;
import com.jc.oa.hros.attendance.mapper.AttendanceShiftMapper;
import com.jc.oa.hros.attendance.mapping.AttendanceMapping;
import com.jc.oa.hros.org.util.OrgIdUtils;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import com.jc.oa.hros.attendance.entity.AttendanceGroupEntity;

/**
 * 班次写服务 (V144 刀1): 新增/编辑 (班次工时/时段闸在 Factory) + 删除守卫。
 * 班次名未删行内唯一 (ATT-1045); 仍被考勤组挂接不可删 (ATT-1046, 先改组挂接;
 * 挂接计数直接数 hros_att_group.shift_id, 含停用组 —— 静默摘挂会让日结失锚)。
 */
@Service
@RequiredArgsConstructor
public class AttendanceShiftWriteService {

    private final AttendanceShiftMapper shiftMapper;
    private final AttendanceGroupMapper groupMapper;
    private final AttendanceCalendarFactory calendarFactory;

    /** 新增/编辑合一: id 空 = 插入; 名称查重 (编辑排除自身) → 落库 → 回显行 */
    @Transactional
    public AttendanceShiftView save(AttendanceShiftSaveRequest req) {
        Long id = OrgIdUtils.parseOrNull(req.id());
        AttendanceShiftEntity current = id == null ? null
                : AttendanceErrorCode.SHIFT_NOT_FOUND.require(shiftMapper.selectById(id));
        AttendanceShiftEntity entity = calendarFactory.shift(req);
        assertNameUnique(entity.getName(), current);
        if (current == null) {
            shiftMapper.insert(entity);
        } else {
            entity.setId(current.getId());
            shiftMapper.updateById(entity);
        }
        return AttendanceMapping.shiftView(shiftMapper.selectById(entity.getId()));
    }

    /** 删除守卫: 仍被组挂接不可删 (ATT-1046); 查无 ATT-1044; 逻辑删 */
    @Transactional
    public void delete(AttendanceIdRequest req) {
        AttendanceShiftEntity shift = AttendanceErrorCode.SHIFT_NOT_FOUND.require(
                shiftMapper.selectById(OrgIdUtils.parseOrNull(req.id())));
        long bound = groupMapper.selectCount(Wrappers.<AttendanceGroupEntity>lambdaQuery()
                .eq(AttendanceGroupEntity::getShiftId, shift.getId()));
        if (bound > 0) {
            throw AttendanceErrorCode.SHIFT_HAS_GROUPS.of(OaTexts.text(shift.getName()), bound);
        }
        shiftMapper.deleteById(shift.getId());
    }

    /** 班次名未删行内唯一, 编辑排除自身 (ATT-1045) */
    private void assertNameUnique(String name, AttendanceShiftEntity self) {
        if (!OaTexts.hasText(name)) {
            return;
        }
        AttendanceShiftEntity hit = shiftMapper.selectOne(
                Wrappers.<AttendanceShiftEntity>lambdaQuery()
                        .eq(AttendanceShiftEntity::getName, name)
                        .ne(self != null, AttendanceShiftEntity::getId,
                                self == null ? null : self.getId())
                        .last(OaConstants.SQL_LIMIT_ONE));
        if (hit != null) {
            throw AttendanceErrorCode.SHIFT_NAME_DUPLICATE.of(name);
        }
    }
}
