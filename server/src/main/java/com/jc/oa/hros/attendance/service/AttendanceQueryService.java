package com.jc.oa.hros.attendance.service;

import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.jc.oa.common.base.OaConstants;
import com.jc.oa.common.base.OaTexts;
import com.jc.oa.common.base.OaTime;
import com.jc.oa.common.security.ActorUtils;
import com.jc.oa.common.web.PageSupport;
import com.jc.oa.common.web.dto.PageView;
import com.jc.oa.hros.attendance.AttendanceErrorCode;
import com.jc.oa.hros.attendance.dto.AttendanceDailyDetailView;
import com.jc.oa.hros.attendance.dto.AttendanceDailyView;
import com.jc.oa.hros.attendance.dto.AttendanceGroupDetailView;
import com.jc.oa.hros.attendance.dto.AttendanceGroupView;
import com.jc.oa.hros.attendance.dto.AttendanceMemberView;
import com.jc.oa.hros.attendance.dto.AttendancePunchView;
import com.jc.oa.hros.attendance.dto.AttendanceSelfView;
import com.jc.oa.hros.attendance.entity.AttendanceDailyEntity;
import com.jc.oa.hros.attendance.entity.AttendanceGroupEntity;
import com.jc.oa.hros.attendance.entity.AttendanceGroupMemberEntity;
import com.jc.oa.hros.attendance.entity.AttendancePunchEntity;
import com.jc.oa.hros.attendance.entity.AttendanceShiftEntity;
import com.jc.oa.hros.attendance.mapper.AttendanceDailyMapper;
import com.jc.oa.hros.attendance.mapper.AttendanceEmployeeRefMapper;
import com.jc.oa.hros.attendance.mapper.AttendanceGroupMapper;
import com.jc.oa.hros.attendance.mapper.AttendanceGroupMemberMapper;
import com.jc.oa.hros.attendance.mapper.AttendancePunchMapper;
import com.jc.oa.hros.attendance.mapping.AttendanceMapping;
import com.jc.oa.hros.attendance.service.support.AttendanceEmployeeSource;
import com.jc.oa.hros.datascope.OrgDataScopeService;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * 考勤读服务: 组分页/组详情(含成员)/打卡流水分页/日汇总分页/单人单日明细。
 * 键级 policy readAcl=["*"] scope=all 不变; 组织数据域行裁 (governance §12) 域内装配;
 * 人名/组名走 RefMapper 全量单查拼列 (红线 D19b 维表反查); 筛选值非法同「未筛选」
 * (日期折 OaTime.parseDate null, id 折 OrgIdUtils null —— 同 org 口径)。
 */
@Transactional(readOnly = true)
@Service
@RequiredArgsConstructor
public class AttendanceQueryService {

    private final AttendanceGroupMapper groupMapper;
    private final AttendanceGroupMemberMapper memberMapper;
    private final AttendancePunchMapper punchMapper;
    private final AttendanceDailyMapper dailyMapper;
    private final AttendanceEmployeeSource employeeSource;
    private final AttendanceCalendarService calendarService;
    private final OrgDataScopeService dataScope;

    /** 考勤组分页: keyword 模糊组名; enabled 未传 = 不筛选 (Boolean 绑定非法即参数级报错, 读筛选自研口径) */
    public PageView<AttendanceGroupView> groupPage(String keyword, Boolean enabled, long page,
            long size) {
        Page<AttendanceGroupEntity> result = groupMapper.selectPage(
                PageSupport.of(page, size),
                Wrappers.<AttendanceGroupEntity>lambdaQuery()
                        .like(OaTexts.hasText(keyword), AttendanceGroupEntity::getName,
                                OaTexts.text(OaTexts.trim(keyword)))
                        .eq(enabled != null, AttendanceGroupEntity::getEnabled, enabled)
                        .orderByDesc(AttendanceGroupEntity::getId));
        Map<Long, Long> counts = memberCounts();
        Map<Long, AttendanceShiftEntity> shifts = calendarService.shiftsOfGroups(
                result.getRecords()).stream().collect(
                Collectors.toMap(AttendanceShiftEntity::getId, s -> s, (a, b) -> a));
        List<AttendanceGroupView> rows = result.getRecords().stream()
                .map(g -> AttendanceMapping.groupView(g, counts.getOrDefault(g.getId(), 0L),
                        shifts.get(g.getShiftId())))
                .toList();
        return PageView.of(result.getTotal(), result.getCurrent(), result.getSize(), rows);
    }

    /** 组详情 = 组行 + 在册成员 (成员 id 升序; 查无 ATT-1001) */
    public AttendanceGroupDetailView groupDetail(Long id) {
        AttendanceGroupEntity group = AttendanceErrorCode.GROUP_NOT_FOUND.require(
                id == null ? null : groupMapper.selectById(id));
        List<AttendanceGroupMemberEntity> members = membersOf(group.getId());
        Set<Long> visible = dataScope.visibleEmployeeIdsOrNull();
        if (visible != null) {
            members = members.stream().filter(m -> visible.contains(m.getEmployeeId())).toList();
        }
        Map<Long, String> names = employeeNames();
        List<AttendanceMemberView> rows = members.stream()
                .map(m -> AttendanceMapping.member(m.getEmployeeId(), names.get(m.getEmployeeId())))
                .toList();
        return new AttendanceGroupDetailView(
                AttendanceMapping.groupView(group, members.size(),
                        calendarService.shiftById(group.getShiftId())), rows);
    }

    /** 打卡流水分页: 员工/归属日区间筛选; 时刻倒序 (补录审计动线) */
    public PageView<AttendancePunchView> punchPage(Long employeeId, String from, String to,
            long page, long size) {
        LocalDate fromDate = OaTime.parseDate(from);
        LocalDate toDate = OaTime.parseDate(to);
        Page<AttendancePunchEntity> paging = PageSupport.of(page, size);
        Set<Long> visible = dataScope.visibleEmployeeIdsOrNull();
        if (visible != null && visible.isEmpty()) {
            return PageView.of(0, paging.getCurrent(), paging.getSize(), List.of());
        }
        Page<AttendancePunchEntity> result = punchMapper.selectPage(
                paging,
                Wrappers.<AttendancePunchEntity>lambdaQuery()
                        .eq(employeeId != null, AttendancePunchEntity::getEmployeeId, employeeId)
                        .in(visible != null, AttendancePunchEntity::getEmployeeId, visible)
                        .ge(fromDate != null, AttendancePunchEntity::getWorkDate, fromDate)
                        .le(toDate != null, AttendancePunchEntity::getWorkDate, toDate)
                        .orderByDesc(AttendancePunchEntity::getPunchedAt)
                        .orderByDesc(AttendancePunchEntity::getId));
        Map<Long, String> names = employeeNames();
        List<AttendancePunchView> rows = result.getRecords().stream()
                .map(p -> AttendanceMapping.punchView(p, names.get(p.getEmployeeId())))
                .toList();
        return PageView.of(result.getTotal(), result.getCurrent(), result.getSize(), rows);
    }

    /** 日汇总分页: 员工/状态/归属日区间筛选; 日期倒序 (每日考勤列表动线) */
    public PageView<AttendanceDailyView> dailyPage(Long employeeId, Long status, String from,
            String to, long page, long size) {
        LocalDate fromDate = OaTime.parseDate(from);
        LocalDate toDate = OaTime.parseDate(to);
        Page<AttendanceDailyEntity> paging = PageSupport.of(page, size);
        Set<Long> visible = dataScope.visibleEmployeeIdsOrNull();
        if (visible != null && visible.isEmpty()) {
            return PageView.of(0, paging.getCurrent(), paging.getSize(), List.of());
        }
        Page<AttendanceDailyEntity> result = dailyMapper.selectPage(
                paging,
                Wrappers.<AttendanceDailyEntity>lambdaQuery()
                        .eq(employeeId != null, AttendanceDailyEntity::getEmployeeId, employeeId)
                        .in(visible != null, AttendanceDailyEntity::getEmployeeId, visible)
                        .eq(status != null, AttendanceDailyEntity::getStatus, status)
                        .ge(fromDate != null, AttendanceDailyEntity::getWorkDate, fromDate)
                        .le(toDate != null, AttendanceDailyEntity::getWorkDate, toDate)
                        .orderByDesc(AttendanceDailyEntity::getWorkDate)
                        .orderByAsc(AttendanceDailyEntity::getEmployeeId));
        Map<Long, String> names = employeeNames();
        Map<Long, String> groupNames = groupNames(result.getRecords().stream()
                .map(AttendanceDailyEntity::getGroupId).distinct().toList());
        List<AttendanceDailyView> rows = result.getRecords().stream()
                .map(d -> AttendanceMapping.dailyView(d, names.get(d.getEmployeeId()),
                        groupNames.get(d.getGroupId())))
                .toList();
        return PageView.of(result.getTotal(), result.getCurrent(), result.getSize(), rows);
    }

    /** 单人单日明细 = 日汇总行 + 当日流水 (时刻升序); 无日结行 ATT-1034 (先重算再查) */
    public AttendanceDailyDetailView dailyDetail(Long employeeId, String rawDate) {
        LocalDate workDate = OaTime.parseDate(rawDate);
        if (employeeId == null || workDate == null) {
            throw AttendanceErrorCode.DATE_INVALID.of(OaTexts.text(rawDate));
        }
        AttendanceDailyEntity daily = AttendanceErrorCode.DAILY_NOT_FOUND.require(
                dailyMapper.selectOne(Wrappers.<AttendanceDailyEntity>lambdaQuery()
                        .eq(AttendanceDailyEntity::getEmployeeId, employeeId)
                        .eq(AttendanceDailyEntity::getWorkDate, workDate)
                        .last(OaConstants.SQL_LIMIT_ONE)));
        Set<Long> visible = dataScope.visibleEmployeeIdsOrNull();
        if (visible != null && !visible.contains(daily.getEmployeeId())) {
            throw AttendanceErrorCode.DAILY_NOT_FOUND.of();
        }
        Map<Long, String> names = employeeNames();
        String groupName = groupNames(List.of(daily.getGroupId())).get(daily.getGroupId());
        List<AttendancePunchView> punches = punchesOf(employeeId, workDate).stream()
                .map(p -> AttendanceMapping.punchView(p, names.get(p.getEmployeeId())))
                .toList();
        return new AttendanceDailyDetailView(
                AttendanceMapping.dailyView(daily, names.get(employeeId), groupName), punches);
    }

    /** 当日流水 (时刻升序; 日结引擎与单人明细共用单源) */
    public List<AttendancePunchEntity> punchesOf(Long employeeId, LocalDate workDate) {
        return punchMapper.selectList(Wrappers.<AttendancePunchEntity>lambdaQuery()
                .eq(AttendancePunchEntity::getEmployeeId, employeeId)
                .eq(AttendancePunchEntity::getWorkDate, workDate)
                .orderByAsc(AttendancePunchEntity::getPunchedAt)
                .orderByAsc(AttendancePunchEntity::getId));
    }

    /**
     * 门户自助身份行 (V112 身份闸单源): 会话 sys_user id → hros_employee.sys_user_id 桥接列反查。
     * 禁前端传员工 id —— 查无绑定即 ATT-1040 (未绑定 = 无自助资格, 不是「查无」可空语义)。
     */
    public AttendanceEmployeeRefMapper.EmployeeRow selfEmployeeRow() {
        Long me = ActorUtils.idOrNull();
        AttendanceEmployeeRefMapper.EmployeeRow row =
                me == null ? null : employeeSource.findBySysUserId(me);
        return AttendanceErrorCode.SELF_NOT_BOUND.require(row);
    }

    /**
     * 门户自助身份员工 id (V112 身份闸单源的 primitive 门面): 供自助读面回筛自己数据,
     * 控制器只接 Long 不接 mapper 记录行 (分层红线: mapper 类型不外泄进 Controller)。
     */
    public Long selfEmployeeId() {
        return selfEmployeeRow().employeeId();
    }

    /** 门户自助总览: 身份 + 考勤组班次基准 + 当日上下班首末卡 (今日 = OaTime.today 东八区归属日单点);
     *  date 指定则算该日 (补卡发起按所选日期取班段, 与日结同一班次锚 workShiftFor) */
    public AttendanceSelfView selfOverview(LocalDate date) {
        AttendanceEmployeeRefMapper.EmployeeRow row = selfEmployeeRow();
        AttendanceGroupMemberEntity member = memberOfEmployee(row.employeeId());
        AttendanceGroupEntity group = member == null ? null : groupMapper.selectById(member.getGroupId());
        LocalDate day = date == null ? OaTime.today() : date;
        List<AttendancePunchEntity> punches = punchesOf(row.employeeId(), day);
        // 当天班次锚 (2026-11-01 缺陷 F3): 排班员工按当天排班显示班次与出勤, 与日结同源
        AttendanceShiftEntity dayShift = group == null ? null
                : calendarService.workShiftFor(group, row.employeeId(), day);
        return AttendanceMapping.selfView(row, group, dayShift,
                dayShift != null, day, punches);
    }

    /** 在册成员行 (组维度, id 升序) */
    public List<AttendanceGroupMemberEntity> membersOf(Long groupId) {
        return memberMapper.selectList(Wrappers.<AttendanceGroupMemberEntity>lambdaQuery()
                .eq(AttendanceGroupMemberEntity::getGroupId, groupId)
                .orderByAsc(AttendanceGroupMemberEntity::getId));
    }

    /** 员工挂组行 (可空语义: null = 未挂任何组; 一人至多一组由 partial unique 兜底) */
    public AttendanceGroupMemberEntity memberOfEmployee(Long employeeId) {
        return memberMapper.selectOne(Wrappers.<AttendanceGroupMemberEntity>lambdaQuery()
                .eq(AttendanceGroupMemberEntity::getEmployeeId, employeeId)
                .last(OaConstants.SQL_LIMIT_ONE));
    }

    /** 员工考勤组 (可空语义: null = 未挂组; 补卡排班带出刀新增, 供 attendance 域内适配消费) */
    public AttendanceGroupEntity groupOfEmployee(Long employeeId) {
        AttendanceGroupMemberEntity member = memberOfEmployee(employeeId);
        return member == null ? null : groupMapper.selectById(member.getGroupId());
    }

    /** 按登录账号反查员工挂组行 (G11 补卡组配置口径: sys_user → 员工桥接, 未绑定/未挂组 = null) */
    public AttendanceGroupMemberEntity memberOfSysUser(Long sysUserId) {
        AttendanceEmployeeRefMapper.EmployeeRow row =
                sysUserId == null ? null : employeeSource.findBySysUserId(sysUserId);
        return row == null ? null : memberOfEmployee(row.employeeId());
    }

    /** 同刻重复卡计数 (ATT-1020 闸; punched_at 等值精确判定) */
    public boolean punchExists(Long employeeId, LocalDateTime punchedAt) {
        return punchMapper.selectCount(Wrappers.<AttendancePunchEntity>lambdaQuery()
                .eq(AttendancePunchEntity::getEmployeeId, employeeId)
                .eq(AttendancePunchEntity::getPunchedAt, punchedAt)) > 0;
    }

    /** 本人最近一条打卡时刻 (全来源含 App 镜像/补录; 可空语义: null = 无流水 —— 间隔闸按真实到卡时刻计隔) */
    public LocalDateTime latestPunchAt(Long employeeId) {
        AttendancePunchEntity row = punchMapper.selectOne(Wrappers.<AttendancePunchEntity>lambdaQuery()
                .eq(AttendancePunchEntity::getEmployeeId, employeeId)
                .orderByDesc(AttendancePunchEntity::getPunchedAt)
                .last(OaConstants.SQL_LIMIT_ONE));
        return row == null ? null : row.getPunchedAt();
    }

    /**
     * 未删员工投影全量行 (红线 D19b 维表反查单源: 对外只出 List<record>,
     * 拼 Map 留在调用方本地; ArchUnit 零 Map 出参)。
     */
    public List<AttendanceEmployeeRefMapper.EmployeeRow> allEmployeeRows() {
        return employeeSource.activeEmployees();
    }

    /** 组 id→名称 Map (日汇总拼列私有源; 组已删折空串) */
    private Map<Long, String> groupNames(List<Long> ids) {
        if (ids.isEmpty()) {
            return Map.of();
        }
        return groupMapper.selectBatchIds(ids).stream()
                .collect(Collectors.toMap(AttendanceGroupEntity::getId,
                        AttendanceGroupEntity::getName, (a, b) -> a));
    }

/** 单行考勤组 (可空语义方法: null = 不存在/已删) */
    public AttendanceGroupEntity findGroupOrNull(Long id) {
        return id == null ? null : groupMapper.selectById(id);
    }

    private Map<Long, String> employeeNames() {
        return employeeSource.activeEmployees().stream().collect(Collectors.toMap(
                AttendanceEmployeeRefMapper.EmployeeRow::employeeId,
                AttendanceEmployeeRefMapper.EmployeeRow::empName, (a, b) -> a));
    }

    private Map<Long, Long> memberCounts() {
        return memberMapper.countByGroup().stream().collect(Collectors.toMap(
                AttendanceGroupMemberMapper.GroupCountRow::groupId,
                AttendanceGroupMemberMapper.GroupCountRow::cnt, (a, b) -> a));
    }
}
