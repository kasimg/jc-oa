package com.jc.oa.hros.attendance.mapper;

import com.jc.oa.hros.attendance.AttendanceConstants;
import java.time.LocalDate;
import java.util.List;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;

/**
 * hros_approval_form 只读反查投影 (红线 D19b 跨域只读口径, 禁写)。
 * 考勤域消费 (月汇总「加班次数」聚合 K 型口径已于数据域清欠期②搬回归属域:
 * approval 域 ApprovalFormMapper + ApprovalLeaveFormQuery 窗口, 消费方改注入窗口):
 * ① 日结「已批请假单冲抵」按员工桥接账号 + 归属日查 (form_type=9 请假、
 * status=2 已通过, 码值单源在 approval 域枚举, 本 SQL 按只读契约消费并在注释钉死;
 * approval 域代码零改动 —— V117 起额外只读取 leave_type/start_slot/end_slot 三列); ② 假期余额
 * 「已用」派生 —— 年度内已批假单区间 + 假种 + 半日档 (V113 半派生模型, V117 假种归因 + 半天粒度)。
 * 桥接均走 hros_employee.sys_user_id; 命中即冲抵缺勤, V117 起半天档 (start_slot=PM/end_slot=AM)
 * 落边界半天 0.5〔自研定案, 差异登记 attendance.md 回填〕。
 * 销假口径 (2026-11-01 缺陷 F1): 已通过的销假单 (form_type=32, ext.originFormId 指向) 使原请假单
 * 失效 —— 冲抵与网格覆盖两处读口同带 not exists 子句 (工资侧口径同源, 已归 approval 域窗口)。
 * 包C 跨域 SQL 收窄 (2026-11-07): 两条聚合借审批单的读法退役 —— 入账加班折单据日期维改
 * 本域流水按 source_form_id 聚合 + 审批窗口 ApprovalLeaveFormQuery 出 id→起日 (日期过滤在
 * 窗口 SQL), 编排归 {@code AttendanceOvertimeCreditQuery}; 剩余语句全为非聚合投影
 * (hros_approval_form 跨域特批行同刀删行)。
 */
@Mapper
public interface AttendanceApprovalRefMapper {

    /**
     * 已批请假单投影行 (日结冲抵用: 带起止日 + 半日档 + 假种 + ext, 供调用方判定「归属日当日算半天还是整天」
     * 与班次派生请假 min (V199: leave_type 快照入日结; ext.hours 单日小时假覆盖半天档)。
     * leave_form_id 留痕; start_slot/end_slot V117 可空 = 全天档, 由 daily 冲抵段 Java 折 portion)。
     */
    record ApprovedLeaveRow(long formId, LocalDate startDate, LocalDate endDate,
            Integer startSlot, Integer endSlot, Integer leaveType, String ext) {
    }

    /** 已批加班单投影行 (V199: 单日单据 + ext 携 startTime/endTime; 日结读入账流水派生当日加班 min) */
    record ApprovedOvertimeRow(long formId, LocalDate startDate, String ext) {
    }

    /** 已批出差/外出单投影行 (V301 小时公差: 带起止日 + ext 时刻, 供窗口推导; 无时刻 = 整天公差) */
    record ApprovedTripRow(long formId, LocalDate startDate, LocalDate endDate, String ext) {
    }

    /** 流水按单聚合行 (包C: change_type=5 加班转入按 source_form_id 本域聚合, 单据日期维在审批窗口折) */
    record FormCreditRow(long employeeId, long sourceFormId, long minutes) {
    }

    /**
     * 年度内已批请假单区间行 (假期余额「已用」派生用): applicant_user_id 维度出区间 + 假种 +
     * 半日档, 员工归属由调用方经桥接列 Java 拼。leave_type 可空 = 未归因假单 (回退 FIFO)。
     */
    record ApprovedLeaveRangeRow(long sysUserId, LocalDate startDate, LocalDate endDate,
            Integer leaveType, Integer startSlot, Integer endSlot) {
    }

    /** 员工审批中请假单行 (刀B B3 在途占用展示: 折天/折分钟由精算单源逐笔算) */
    record InflightLeaveRow(Integer leaveType, LocalDate startDate, LocalDate endDate,
            Integer startSlot, Integer endSlot, String ext) {
    }

    /** 员工×区间已批请假单行 (日报结算整天假判定用: 带半日档, 整天档由调用方按归属日折) */
    record EmployeeLeaveRangeRow(long employeeId, LocalDate startDate, LocalDate endDate,
            Integer startSlot, Integer endSlot) {
    }

    /** 与区间重叠的已批假单行 (V149 排班网格「请假显假种」覆盖层; leave_type 已在 SQL 侧滤空) */
    record LeaveOverlapRow(long employeeId, Integer leaveType,
            LocalDate startDate, LocalDate endDate) {
    }

    /**
     * 员工审批中 (status=1) 请假单行集 (刀B B3 在途占额度展示; sys_user 桥接走子查询 ——
     * 与本 mapper 其余投影同手法; status=2 已扣减不计, 3/4 驳回撤销不占)。
     */
    @Select("""
        select f.leave_type, f.start_date, f.end_date, f.start_slot, f.end_slot,
               f.ext::text as ext
        from hros_approval_form f
        where f.deleted = false
          and f.form_type = 9
          and f.status = 1
          and f.applicant_user_id = (select e.sys_user_id from hros_employee e
                                      where e.id = #{employeeId} and e.deleted = false)
        """)
    List<InflightLeaveRow> inflightLeavesOfEmployee(@Param(AttendanceConstants.EMPLOYEE_ID) Long employeeId);

    /** 覆盖该归属日的已批请假单 (end_date 空按单日; 多条命中取任一条由调用方取首) */
    @Select("""
        select f.id as form_id, f.start_date, f.end_date, f.start_slot, f.end_slot, f.leave_type,
               f.ext::text as ext
        from hros_approval_form f
        where f.deleted = false
          and f.form_type = 9
          and f.status = 2
          and f.applicant_user_id = #{sysUserId}
          and f.start_date <= #{workDate}
          and (f.end_date is null or f.end_date >= #{workDate})
          and not exists (select 1 from hros_approval_form c
                           where c.deleted = false and c.form_type = 32 and c.status = 2
                             and c.ext ->> 'originFormId' = f.id::text)
        """)
    List<ApprovedLeaveRow> approvedLeavesCovering(
            @Param(AttendanceConstants.SYS_USER_ID) Long sysUserId,
            @Param(AttendanceConstants.WORK_DATE) LocalDate workDate);

    /**
     * 该归属日起始的已批加班单 (V199 C1: 加班单单日, start_date = 归属日; ext 携 startTime/endTime)。
     * 日结据此 + 调休转入流水派生当日入账加班 min (creditedOvertimeMinutes)。
     */
    @Select("""
        select f.id as form_id, f.start_date, f.ext::text as ext
        from hros_approval_form f
        where f.deleted = false
          and f.form_type = 12
          and f.status = 2
          and f.applicant_user_id = #{sysUserId}
          and f.start_date = #{workDate}
        """)
    List<ApprovedOvertimeRow> approvedOvertimesOn(
            @Param(AttendanceConstants.SYS_USER_ID) Long sysUserId,
            @Param(AttendanceConstants.WORK_DATE) LocalDate workDate);

    /**
     * 该归属日已入账的加班分钟 (V199 C2: 加班单通过且下班卡已有时 1:1 转入调休流水 change_type=5,
     * 按 id 集回溯流水 Σminutes —— 包C 收窄: 单据判据 (form_type=12/status=2) 与单据起日属审批
     * 口径, 经审批域窗口 ApprovalLeaveFormQuery 取 id→起日 (原日期谓词在 f.start_date 上, 同面
     * 进窗口), 本域只按 source_form_id 聚合流水; 消费编排 AttendanceOvertimeCreditQuery)。
     */
    @Select("""
        <script>
        select employee_id, source_form_id, coalesce(sum(minutes), 0) as minutes
          from hros_leave_balance_log
         where deleted = false
           and change_type = 5
           and source_form_id in
        <foreach collection='formIds' item='id' open='(' separator=',' close=')'>#{id}</foreach>
         group by employee_id, source_form_id
        </script>
        """)
    List<FormCreditRow> creditedMinuteRowsByFormIds(
            @Param(AttendanceConstants.FORM_IDS) List<Long> formIds);

    /**
     * 覆盖该归属日的已批出差/外出单 (V199 E2 整天公差 → V301 小时公差: form_type 10 公出 / 11 出差,
     * 带 ext 时刻供窗口推导; 无时刻 = 整天公差, 部分窗 = 窗外按卡判。end_date 空按单日;
     * 多条命中取首由调用方折, 与请假冲抵同口径。请假优先互斥在调用方 resolve 判)。
     */
    @Select("""
        select f.id as form_id, f.start_date, f.end_date, f.ext::text as ext
        from hros_approval_form f
        where f.deleted = false
          and f.form_type in (10, 11)
          and f.status = 2
          and f.applicant_user_id = #{sysUserId}
          and f.start_date <= #{workDate}
          and (f.end_date is null or f.end_date >= #{workDate})
        order by f.id
        """)
    List<ApprovedTripRow> approvedTripsCovering(@Param(AttendanceConstants.SYS_USER_ID) Long sysUserId,
            @Param(AttendanceConstants.WORK_DATE) LocalDate workDate);

    /**
     * 与年度区间重叠的全部已批请假单 (假期余额「已用」派生单源: 按 applicant_user_id 出区间 +
     * 假种 + 半日档, 员工归属由调用方经 hros_employee.sys_user_id 桥接列 Java 拼 —— 维表反查走
     * RefMapper 单表投影 + Java 拼, 红线 D19b; 跨年假单裁剪到自然年由调用方算, 半天档折 0.5
     * 由调用方按归属日判定〔自研定案, V117〕)。
     */
    @Select("""
        select applicant_user_id as sys_user_id, start_date, end_date,
               leave_type, start_slot, end_slot
        from hros_approval_form
        where deleted = false
          and form_type = 9
          and status = 2
          and start_date <= #{yearEnd}
          and (end_date is null or end_date >= #{yearStart})
        """)
    List<ApprovedLeaveRangeRow> approvedLeaveRanges(
            @Param(AttendanceConstants.YEAR_START) LocalDate yearStart,
            @Param(AttendanceConstants.YEAR_END) LocalDate yearEnd);

    /**
     * 与区间重叠的全部已批请假单 (V149 排班网格覆盖层: 员工×假种×起止, 网格日格判定
     * 「该日是否请假」用 —— 起止闭区间重叠, 半天档不投影 (展示只到「哪天请的什么假」粒度)。
     * join hros_employee 桥接; leave_type 空 (未归因) 不出 ——
     * 无假种词面可显, 日结冲抵语义不受影响。
     */
    @Select("""
        select e.id as employee_id, f.leave_type, f.start_date, f.end_date
        from hros_approval_form f
        join hros_employee e on e.deleted = false and e.sys_user_id = f.applicant_user_id
        where f.deleted = false
          and f.form_type = 9
          and f.status = 2
          and f.leave_type is not null
          and f.start_date <= #{monthEnd}
          and (f.end_date is null or f.end_date >= #{monthStart})
          and not exists (select 1 from hros_approval_form c
                           where c.deleted = false and c.form_type = 32 and c.status = 2
                             and c.ext ->> 'originFormId' = f.id::text)
        """)
    List<LeaveOverlapRow> leaveOverlaps(
            @Param(AttendanceConstants.MONTH_START) LocalDate monthStart,
            @Param(AttendanceConstants.MONTH_END) LocalDate monthEnd);

    /**
     * 员工×区间已批请假单 (日报结算整天假判定; 销假失效 guard 与 approvedLeavesCovering 同口径,
     * 半天档随行 —— 调用方按 AttendanceLeaveUtils.dayFraction 判「归属日是否整天」)。
     */
    @Select("""
        select e.id as employee_id, f.start_date, f.end_date, f.start_slot, f.end_slot
        from hros_approval_form f
        join hros_employee e on e.deleted = false and e.sys_user_id = f.applicant_user_id
        where f.deleted = false
          and f.form_type = 9
          and f.status = 2
          and e.id = #{employeeId}
          and f.start_date <= #{end}
          and (f.end_date is null or f.end_date >= #{start})
          and not exists (select 1 from hros_approval_form c
                           where c.deleted = false and c.form_type = 32 and c.status = 2
                             and c.ext ->> 'originFormId' = f.id::text)
        """)
    List<EmployeeLeaveRangeRow> approvedLeavesOfEmployee(
            @Param(AttendanceConstants.EMPLOYEE_ID) Long employeeId,
            @Param("start") LocalDate start, @Param("end") LocalDate end);

    /**
     * 销假原单 (2026-11-01 缺陷 F1): 申请人本人、已通过、且未被「另一张」已批销假单撤销的请假单
     * (本次销假单已在同事务置通过, 按 id 排除); 不符 = null, 回写侧拒 ATT-1072。
     */
    @Select("""
        select f.id as form_id, f.start_date, f.end_date, f.start_slot, f.end_slot, f.leave_type,
               f.ext::text as ext
        from hros_approval_form f
        where f.deleted = false
          and f.id = #{formId}
          and f.form_type = 9
          and f.status = 2
          and f.applicant_user_id = #{sysUserId}
          and not exists (select 1 from hros_approval_form c
                           where c.deleted = false and c.form_type = 32 and c.status = 2
                             and c.id <> #{cancelFormId}
                             and c.ext ->> 'originFormId' = f.id::text)
        """)
    ApprovedLeaveRow approvedLeaveOf(@Param(AttendanceConstants.FORM_ID) Long formId,
            @Param(AttendanceConstants.SYS_USER_ID) Long sysUserId,
            @Param(AttendanceConstants.CANCEL_FORM_ID) Long cancelFormId);

    /** 假种删除引用保护投影行: 流程定义树 (仅含 leaveType 字样者, 解析在 Validator) */
    record FlowDefTreeRow(long id, String tree) {
    }

    /** 假种删除引用保护 (2026-12-23): 顶层 leave_type 引用该假种的未删请假单 (任一状态) */
    @Select("""
        select f.id
        from hros_approval_form f
        where f.deleted = false
          and f.leave_type = #{leaveType}
        limit 1
        """)
    List<Long> formIdsByLeaveType(@Param(AttendanceConstants.LEAVE_TYPE) int leaveType);

    /** 假种删除引用保护: 自定义单 ext.ctrls 快照 k=leaveType 值等于该假种码的未删单 */
    @Select("""
        select f.id
        from hros_approval_form f
        where f.deleted = false
          and f.leave_type is null
          and f.ext -> 'ctrls' @> jsonb_build_array(
              jsonb_build_object('k', 'leaveType', 'v', CAST(#{leaveType} AS text)))
        limit 1
        """)
    List<Long> customFormIdsByLeaveType(@Param(AttendanceConstants.LEAVE_TYPE) int leaveType);

    /** 假种删除引用保护: 审批条件路由 leave_types 数组含该假种码的未删路由 */
    @Select("""
        select r.id
        from hros_approval_route r
        where r.deleted = false
          and r.leave_types is not null
          and exists (select 1 from jsonb_array_elements(r.leave_types) e
                       where e #>> '{}' = CAST(#{leaveType} AS text))
        limit 1
        """)
    List<Long> routeIdsByLeaveType(@Param(AttendanceConstants.LEAVE_TYPE) int leaveType);

    /** 假种删除引用保护: 含 leaveType 条件的未删流程定义树 (解析判 values 是否含码) */
    @Select("""
        select d.id, d.tree::text as tree
        from hros_approval_flow_def d
        where d.deleted = false
          and d.tree::text like '%leaveType%'
        """)
    List<FlowDefTreeRow> flowDefTreesWithLeaveType();
}
