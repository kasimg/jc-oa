package com.jc.oa.hros.approval.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.baomidou.mybatisplus.core.metadata.IPage;
import com.jc.oa.hros.approval.ApprovalAttendanceRuleTexts;
import com.jc.oa.hros.approval.ApprovalConstants;
import com.jc.oa.hros.approval.entity.ApprovalFormEntity;
import java.time.LocalDate;
import java.util.List;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;

/**
 * hros_approval_form mapper —— 分页/条件查全部走单表 wrapper (红线 D19;
 * 「待我审批」= status=1 且 current_approver_user_id=我, 派生列由写侧同事务维护,
 * 真值在 step 表, 脏了可按 seq 重算, 见 V104 注释)。
 * 数据域清欠期② K 型收编 (2026-11-07): 「员工×月已批加班单计数」原考勤侧聚合
 * (AttendanceApprovalRefMapper, 月报 overtime_count 消费) 搬回归属域, 经
 * ApprovalLeaveFormQuery 窗口暴露; 「员工×月不带薪请假天数」同刀收编过 (原工资侧
 * PayrollAttendanceRefMapper), 2026-11-07 算薪口径 B 刀退役 —— duration_days 预留列
 * 一期恒 NULL 恒 0, 且跨月单重叠月各全额一次; 该口径随 V283 老规则退役删除 (已无消费方)。
 * 包C 跨域 SQL 收窄 (2026-11-07): 聚合去 hros_employee 借桥 join —— 聚合按
 * applicant_user_id 分组, sys_user→员工 id 批量折算放窗口
 * (ApprovalOrgRefMapper.employeeIdsBySysUserIds, 未删行内唯一索引 1:1)。
 */
@Mapper
public interface ApprovalFormMapper extends BaseMapper<ApprovalFormEntity> {

    /** 行锁重读审批单主行 (写事务串行化 approve/reject/undo 并发; 仅未删行) */
    @Select("""
        select * from hros_approval_form
         where id = #{id} and deleted = false
         for update
        """)
    ApprovalFormEntity selectByIdForUpdate(@Param("id") long id);

    /** 同假种审批中在途单行 (刀B B3 在途占额度预检: 逐笔按统一精算口折天/折分钟) */
    record InflightLeaveRow(LocalDate startDate, LocalDate endDate,
            Integer startSlot, Integer endSlot, String ext) {
    }

    /**
     * 待我审批分页 (V145 节点式谓词): 指针模式 (current_approver_user_id) OR 节点模式
     * (current_seq 的未处理审批行含我) —— 或签/会签多人节点指针列置 null, 靠 EXISTS 命中。
     * 刀4 列表筛选: formType/status 精确 (null 不筛), kw 模糊命中单号词面 (id) +
     * 事由 reason + 发起人显示名 —— 名字反查按红线 19b 走消费域 RefMapper 投影
     * (ApprovalUserRefMapper.userIdsNameLike, 刀1 displayName 三级兜底口径), 本查询按
     * 命中 id 集 IN, 不在 form SQL 里跨域 join; nameHitIds 恒非空 (调用方空集折
     * {@link ApprovalConstants#NO_HIT_USER_ID} 哨兵, foreach 无空集语法坑); ilike 口径
     * 照 TaskMainMapper 先例。
     */
    @Select("""
        <script>
        select f.* from hros_approval_form f
         where f.deleted = false and f.status = 1
           and (f.current_approver_user_id = #{approverUserId}
                or exists (select 1 from hros_approval_step s
                            where s.form_id = f.id and s.deleted = false
                              and s.node_kind = 1 and s.action is null
                              and s.seq = f.current_seq
                              and s.approver_user_id = #{approverUserId}))
           and (cast(#{formType} as int) is null or f.form_type = #{formType})
           and (cast(#{status} as int) is null or f.status = #{status})
           and (cast(#{kw} as text) is null
                or cast(f.id as text) ilike '%' || #{kw} || '%'
                or f.reason ilike '%' || #{kw} || '%'
                or f.applicant_user_id in
                <foreach collection='nameHitIds' item='uid' open='(' separator=',' close=')'>#{uid}</foreach>)
         order by f.id desc
        </script>
        """)
    IPage<ApprovalFormEntity> selectTodoPage(IPage<ApprovalFormEntity> page,
            @Param(ApprovalConstants.APPROVER_USER_ID) Long approverUserId,
            @Param(ApprovalConstants.FORM_TYPE) Integer formType,
            @Param(ApprovalConstants.STATUS) Integer status,
            @Param(ApprovalConstants.KW) String kw,
            @Param("nameHitIds") List<Long> nameHitIds);

    /**
     * 我发起的分页 (刀4 列表筛选): formType/status 精确 (null 不筛) + kw 模糊三路,
     * 筛选谓词与 {@link #selectTodoPage} 逐字同构 —— 本端点发起人恒为本人, 发起人名
     * 一路 = kw 命中本人显示名时全集命中; 既有 formType/status 行为不变 (原 wrapper
     * eq 条件与 cast-null-恒真形态等价), 排序 id 倒序同旧。
     */
    @Select("""
        <script>
        select f.* from hros_approval_form f
         where f.deleted = false
           and f.applicant_user_id = #{applicantUserId}
           and (cast(#{formType} as int) is null or f.form_type = #{formType})
           and (cast(#{status} as int) is null or f.status = #{status})
           and (cast(#{kw} as text) is null
                or cast(f.id as text) ilike '%' || #{kw} || '%'
                or f.reason ilike '%' || #{kw} || '%'
                or f.applicant_user_id in
                <foreach collection='nameHitIds' item='uid' open='(' separator=',' close=')'>#{uid}</foreach>)
         order by f.id desc
        </script>
        """)
    IPage<ApprovalFormEntity> selectMinePage(IPage<ApprovalFormEntity> page,
            @Param(ApprovalConstants.APPLICANT_USER_ID) Long applicantUserId,
            @Param(ApprovalConstants.FORM_TYPE) Integer formType,
            @Param(ApprovalConstants.STATUS) Integer status,
            @Param(ApprovalConstants.KW) String kw,
            @Param("nameHitIds") List<Long> nameHitIds);

    /**
     * 全部审批单分页 (管理员视角, 企微导入试点补件): 谓词与 {@link #selectMinePage} 逐字同构,
     * 仅去掉申请人过滤; 鉴权在 QueryService (非 admin 拒 APR-1147), 本方法不判身份。
     */
    @Select("""
        <script>
        select f.* from hros_approval_form f
         where f.deleted = false
           and (cast(#{formType} as int) is null or f.form_type = #{formType})
           and (cast(#{status} as int) is null or f.status = #{status})
           and (cast(#{kw} as text) is null
                or cast(f.id as text) ilike '%' || #{kw} || '%'
                or f.reason ilike '%' || #{kw} || '%'
                or f.applicant_user_id in
                <foreach collection='nameHitIds' item='uid' open='(' separator=',' close=')'>#{uid}</foreach>)
         order by f.id desc
        </script>
        """)
    IPage<ApprovalFormEntity> selectAllPage(IPage<ApprovalFormEntity> page,
            @Param(ApprovalConstants.FORM_TYPE) Integer formType,
            @Param(ApprovalConstants.STATUS) Integer status,
            @Param(ApprovalConstants.KW) String kw,
            @Param("nameHitIds") List<Long> nameHitIds);

    /** 同申请人同假种审批中 (status=1) 在途单行集 (刀B B3 在途占额度; excludeFormId 排除本单,
     * null 不排) —— 只数审批中: status=2 已通过的单在回写口扣过流水, 再计即双算;
     * 驳回/撤销 (3/4) 不占额度 (自动释放)。
     */
    @Select("""
        select f.start_date as startDate, f.end_date as endDate, f.start_slot as startSlot,
               f.end_slot as endSlot, f.ext::text as ext
          from hros_approval_form f
         where f.deleted = false
           and f.applicant_user_id = #{sysUserId}
           and f.form_type = 9
           and f.leave_type = #{leaveType}
           and f.status = 1
           and ((#{excludeFormId}::bigint is null) or f.id <> #{excludeFormId}::bigint)
        """)
    List<InflightLeaveRow> inflightLeaveRowsOf(
            @Param(ApprovalConstants.SYS_USER_ID) Long sysUserId,
            @Param(ApprovalAttendanceRuleTexts.LEAVE_TYPE) int leaveType,
            @Param("excludeFormId") Long excludeFormId);

    /** 申请账号×月已批加班单条数行 (包C: 聚合按申请人账号分组, 员工 id 由窗口批量折算) */
    record OvertimeCountRow(long sysUserId, long cnt) {
    }

    /**
     * 与本月重叠的已批加班单按申请人账号计数 (月汇总 overtime_count 派生单源; 码值
     * form_type=12 加班 / status=2 已通过; 包C: 去 hros_employee 借桥 join, 改按
     * applicant_user_id 分组, 员工 id 折算在窗口 ApprovalLeaveFormQuery)。
     */
    @Select("""
        select f.applicant_user_id as sys_user_id, count(*) as cnt
        from hros_approval_form f
        where f.deleted = false
          and f.form_type = 12
          and f.status = 2
          and f.start_date <= #{monthEnd}
          and (f.end_date is null or f.end_date >= #{monthStart})
        group by f.applicant_user_id
        """)
    List<OvertimeCountRow> overtimeCounts(@Param(ApprovalConstants.MONTH_START) LocalDate monthStart,
            @Param(ApprovalConstants.MONTH_END) LocalDate monthEnd);

    /** 已批加班单 id→起日投影行 (包C: 考勤入账加班折单据日期维的单据判据面; 禁写) */
    record OvertimeFormDateRow(long id, LocalDate startDate) {
    }

    /**
     * 单据 id 集内的已批加班单起日 (考勤流水 source_form_id 集反查单据日期; 单据判据 =
     * form_type=12 加班 / status=2 已通过 / 未删 —— 与原考勤聚合 join 谓词同面)。
     */
    @Select("""
        <script>
        select id, start_date
          from hros_approval_form
         where deleted = false and form_type = 12 and status = 2 and id in
        <foreach collection='formIds' item='id' open='(' separator=',' close=')'>#{id}</foreach>
        </script>
        """)
    List<OvertimeFormDateRow> overtimeFormDatesByIds(@Param(ApprovalConstants.FORM_IDS) List<Long> formIds);

    /**
     * 起日落在区间内的已批加班单 id→起日 (原考勤区间聚合的日期过滤谓词在 f.start_date 上,
     * 同面搬进窗口 SQL —— 不把无关单据拉出审批域; 非聚合投影)。
     */
    @Select("""
        select id, start_date
          from hros_approval_form
         where deleted = false and form_type = 12 and status = 2
           and start_date >= #{monthStart} and start_date <= #{monthEnd}
        """)
    List<OvertimeFormDateRow> overtimeFormDatesBetween(
            @Param(ApprovalConstants.MONTH_START) LocalDate monthStart, @Param(ApprovalConstants.MONTH_END) LocalDate monthEnd);

    /** 附件相对路径反查关联审批单 (ADR 0023 审批附件行级读闸; 返回列表兼容重提单共享同一 path) */
    @Select("""
            select * from hros_approval_form
             where deleted = false
               and attachments @> cast(#{probe} as jsonb)
            """)
    List<ApprovalFormEntity> selectByAttachmentPath(@Param("probe") String probe);
}
