package com.jc.oa.hros.approval.service;

import com.jc.oa.hros.approval.mapper.ApprovalFormMapper;
import com.jc.oa.hros.approval.mapper.ApprovalOrgRefMapper;
import java.time.LocalDate;
import java.util.Collection;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * 审批单口径只读窗口 (数据域清欠期② K 型收编, 2026-11-07): 「已批加班单计数」的聚合主体 =
 * 本域 hros_approval_form, 口径归审批域单源 —— 原 SQL 自考勤侧 AttendanceApprovalRefMapper
 * 原样搬进 ApprovalFormMapper, 本窗口只暴露这些读法, 消费方 (attendance 月报重算 / 加班折
 * 单据日期维) 注入窗口。返回窗口内嵌 record (不外泄 entity / mapper 行类型); 只读, 禁写。
 * 包C 跨域 SQL 收窄 (2026-11-07): 聚合 SQL 改按申请人账号分组 (ApprovalFormMapper), 本窗口
 * 出口前批量折算员工 id —— sys_user→员工 id 经 {@link ApprovalOrgRefMapper#employeeIdsBySysUserIds}
 * (未删行内唯一索引 1:1, 无绑定账号的聚合行丢弃 = 原 inner join 桥 miss 同语义)。
 * 〔2026-11-07 算薪口径 B 刀〕「员工×月不带薪请假天数」读法退役: duration_days 预留列一期
 * 恒 NULL 恒 0, 且跨月单重叠月各全额一次; 该口径随 V283 老规则退役删除 (考勤域门面已删, 无消费方)。
 * 跨域消费登记 DomainFacadeTest.FACADE_ALLOWLIST「包3」段 (评审注释点名消费域与用途)。
 */
@Service
@RequiredArgsConstructor
public class ApprovalLeaveFormQuery {

    /** 员工×月已批加班单条数行 (月报 overtime_count 维度) */
    public record OvertimeCountRow(long employeeId, long cnt) {
    }

    /** 已批加班单 id→起日行 (考勤入账加班折单据日期维; 窗口出参具名 record, 不外泄 mapper 行) */
    public record OvertimeStartDateRow(long formId, LocalDate startDate) {
    }

    private final ApprovalFormMapper formMapper;
    private final ApprovalOrgRefMapper orgRefMapper;

    /** 与本月重叠的已批加班单按员工计数 (月报 overtime_count 派生单源) */
    @Transactional(readOnly = true)
    public List<OvertimeCountRow> overtimeCounts(LocalDate monthStart, LocalDate monthEnd) {
        List<ApprovalFormMapper.OvertimeCountRow> rows =
                formMapper.overtimeCounts(monthStart, monthEnd);
        Map<Long, Long> employeeBySysUser = employeeIdsBySysUser(rows.stream()
                .map(ApprovalFormMapper.OvertimeCountRow::sysUserId).toList());
        return rows.stream()
                .filter(r -> employeeBySysUser.containsKey(r.sysUserId()))
                .map(r -> new OvertimeCountRow(employeeBySysUser.get(r.sysUserId()), r.cnt()))
                .toList();
    }

    /**
     * 单据 id 集→起日行集 (仅已批加班单: form_type=12 / status=2 / 未删, 与原考勤入账聚合的
     * join 谓词同面; 包C 供考勤把流水按 source_form_id 折单据日期维; id 集空短路回空)。
     */
    @Transactional(readOnly = true)
    public List<OvertimeStartDateRow> overtimeFormStartDates(Collection<Long> formIds) {
        if (formIds.isEmpty()) {
            return List.of();
        }
        return formMapper.overtimeFormDatesByIds(List.copyOf(formIds)).stream()
                .map(r -> new OvertimeStartDateRow(r.id(), r.startDate()))
                .toList();
    }

    /**
     * 起日落在区间内的已批加班单 id→起日行集 (原考勤区间聚合的日期过滤谓词在 f.start_date 上,
     * 同面搬进窗口 SQL —— 区间外单据不出审批域, 考勤侧不拉全量单; 非聚合投影)。
     */
    @Transactional(readOnly = true)
    public List<OvertimeStartDateRow> overtimeFormStartDatesBetween(LocalDate monthStart,
            LocalDate monthEnd) {
        return formMapper.overtimeFormDatesBetween(monthStart, monthEnd).stream()
                .map(r -> new OvertimeStartDateRow(r.id(), r.startDate()))
                .toList();
    }

    /** 申请账号集→员工 id 批量折算 (RefMapper 投影 1:1; 空集短路回空 map) */
    private Map<Long, Long> employeeIdsBySysUser(List<Long> sysUserIds) {
        if (sysUserIds.isEmpty()) {
            return Map.of();
        }
        return orgRefMapper.employeeIdsBySysUserIds(sysUserIds).stream().collect(
                Collectors.toMap(ApprovalOrgRefMapper.EmployeeIdRow::sysUserId,
                        ApprovalOrgRefMapper.EmployeeIdRow::employeeId));
    }
}
