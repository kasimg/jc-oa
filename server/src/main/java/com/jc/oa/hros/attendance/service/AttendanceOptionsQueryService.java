package com.jc.oa.hros.attendance.service;

import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import com.jc.oa.hros.attendance.dto.AttendanceCardPointView;
import com.jc.oa.hros.attendance.dto.AttendanceCardWifiView;
import com.jc.oa.hros.attendance.dto.AttendanceGroupOptionView;
import com.jc.oa.hros.attendance.dto.AttendanceShiftView;
import com.jc.oa.hros.attendance.entity.AttendanceCardPointEntity;
import com.jc.oa.hros.attendance.entity.AttendanceCardWifiEntity;
import com.jc.oa.hros.attendance.entity.AttendanceGroupEntity;
import com.jc.oa.hros.attendance.entity.AttendanceShiftEntity;
import com.jc.oa.hros.attendance.mapper.AttendanceCardPointMapper;
import com.jc.oa.hros.attendance.mapper.AttendanceCardWifiMapper;
import com.jc.oa.hros.attendance.mapper.AttendanceGroupMapper;
import com.jc.oa.hros.attendance.mapper.AttendanceGroupMemberMapper;
import com.jc.oa.hros.attendance.mapper.AttendanceShiftMapper;
import com.jc.oa.hros.attendance.mapping.AttendanceMapping;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * 考勤候选读服务 (2026-11-07 数据源单源刀): 考勤组 / 班次 / 打卡地点 / 打卡 WiFi 四个
 * 「全量未删 + 无分页」候选读面集中一处 —— 全站对应下拉唯一数据源, 禁再借各分页读口拉候选。
 * 与 {@link AttendanceQueryService} 同律 (readAcl=["*"] 一期无行级差异, 配置字典非数据可见性);
 * id 升序稳定, 前端过滤。
 */
@Transactional(readOnly = true)
@Service
@RequiredArgsConstructor
public class AttendanceOptionsQueryService {

    private final AttendanceGroupMapper groupMapper;
    private final AttendanceGroupMemberMapper groupMemberMapper;
    private final AttendanceShiftMapper shiftMapper;
    private final AttendanceCardPointMapper pointMapper;
    private final AttendanceCardWifiMapper wifiMapper;

    /** 考勤组候选: 全量未删组窄投影 (含停用行, enabled 前端自裁; 组员数随行, 排班计划弹窗词面用) */
    public List<AttendanceGroupOptionView> groupOptions() {
        Map<Long, Long> counts = groupMemberMapper.countByGroup().stream().collect(
                Collectors.toMap(AttendanceGroupMemberMapper.GroupCountRow::groupId,
                        AttendanceGroupMemberMapper.GroupCountRow::cnt, (a, b) -> a));
        return groupMapper.selectList(Wrappers.<AttendanceGroupEntity>lambdaQuery()
                        .orderByAsc(AttendanceGroupEntity::getId))
                .stream()
                .map(g -> AttendanceMapping.groupOptionView(g,
                        counts.getOrDefault(g.getId(), 0L)))
                .toList();
    }

    /** 班次候选: 全量未删班次全行视图 (组弹窗/设班/排班计划下拉唯一数据源) */
    public List<AttendanceShiftView> shiftOptions() {
        return shiftMapper.selectList(Wrappers.<AttendanceShiftEntity>lambdaQuery()
                        .orderByAsc(AttendanceShiftEntity::getId))
                .stream().map(AttendanceMapping::shiftView).toList();
    }

    /** 打卡地点候选: 全量未删地点全行视图 (App/门户打卡与自助面板唯一数据源, 行含经纬度与范围) */
    public List<AttendanceCardPointView> cardPointOptions() {
        return pointMapper.selectList(Wrappers.<AttendanceCardPointEntity>lambdaQuery()
                        .orderByAsc(AttendanceCardPointEntity::getId))
                .stream().map(AttendanceMapping::cardPointView).toList();
    }

    /** 打卡 WiFi 候选: 全量未删 WiFi 全行视图 (同上口径) */
    public List<AttendanceCardWifiView> cardWifiOptions() {
        return wifiMapper.selectList(Wrappers.<AttendanceCardWifiEntity>lambdaQuery()
                        .orderByAsc(AttendanceCardWifiEntity::getId))
                .stream().map(AttendanceMapping::cardWifiView).toList();
    }
}
