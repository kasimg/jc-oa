package com.jc.oa.hros.attendance.service;

import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import com.jc.oa.common.base.OaConstants;
import com.jc.oa.common.base.OaTexts;
import com.jc.oa.hros.attendance.AttendanceErrorCode;
import com.jc.oa.hros.attendance.dto.AttendanceCardPointSaveRequest;
import com.jc.oa.hros.attendance.dto.AttendanceCardPointView;
import com.jc.oa.hros.attendance.dto.AttendanceIdRequest;
import com.jc.oa.hros.attendance.entity.AttendanceCardPointEntity;
import com.jc.oa.hros.attendance.entity.AttendanceCardWifiEntity;
import com.jc.oa.hros.attendance.factory.AttendanceCalendarFactory;
import com.jc.oa.hros.attendance.mapper.AttendanceCardPointMapper;
import com.jc.oa.hros.attendance.mapper.AttendanceCardWifiMapper;
import com.jc.oa.hros.attendance.mapping.AttendanceMapping;
import com.jc.oa.hros.org.util.OrgIdUtils;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * 打卡地点写服务 (V144 刀1): 新增/编辑 + 删除。
 * 地点名未删行内唯一 (ATT-1053); 打卡流水对 card_point_id 只留引用快照,
 * 删除不校验引用 (历史流水列保留旧 id 展示位, 台账语义)。
 */
@Service
@RequiredArgsConstructor
public class AttendanceCardPointWriteService {

    private final AttendanceCardPointMapper pointMapper;
    private final AttendanceCardWifiMapper wifiMapper;
    private final AttendanceCalendarFactory calendarFactory;

    /** 新增/编辑合一: id 空 = 插入; 名称查重 (编辑排除自身) → 落库 → 回显行 */
    @Transactional
    public AttendanceCardPointView save(AttendanceCardPointSaveRequest req) {
        Long id = OrgIdUtils.parseOrNull(req.id());
        AttendanceCardPointEntity current = id == null ? null
                : AttendanceErrorCode.CARD_POINT_NOT_FOUND.require(pointMapper.selectById(id));
        AttendanceCardPointEntity entity = calendarFactory.cardPoint(req);
        assertNameUnique(entity.getName(), current);
        if (current == null) {
            pointMapper.insert(entity);
        } else {
            entity.setId(current.getId());
            pointMapper.updateById(entity);
        }
        return AttendanceMapping.cardPointView(pointMapper.selectById(entity.getId()));
    }

    /** 删除: 查无 ATT-1052; 逻辑删 + 级联软删名下 WiFi (V297 一地点多 WiFi, 防孤儿台账) */
    @Transactional
    public void delete(AttendanceIdRequest req) {
        AttendanceCardPointEntity point = AttendanceErrorCode.CARD_POINT_NOT_FOUND.require(
                pointMapper.selectById(OrgIdUtils.parseOrNull(req.id())));
        wifiMapper.delete(Wrappers.<AttendanceCardWifiEntity>lambdaQuery()
                .eq(AttendanceCardWifiEntity::getCardPointId, point.getId()));
        pointMapper.deleteById(point.getId());
    }

    /** 地点名未删行内唯一, 编辑排除自身 (ATT-1053) */
    private void assertNameUnique(String name, AttendanceCardPointEntity self) {
        if (!OaTexts.hasText(name)) {
            return;
        }
        AttendanceCardPointEntity hit = pointMapper.selectOne(
                Wrappers.<AttendanceCardPointEntity>lambdaQuery()
                        .eq(AttendanceCardPointEntity::getName, name)
                        .ne(self != null, AttendanceCardPointEntity::getId,
                                self == null ? null : self.getId())
                        .last(OaConstants.SQL_LIMIT_ONE));
        if (hit != null) {
            throw AttendanceErrorCode.CARD_POINT_NAME_DUPLICATE.of(name);
        }
    }
}
