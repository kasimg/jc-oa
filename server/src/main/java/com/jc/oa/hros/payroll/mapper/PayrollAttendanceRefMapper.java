package com.jc.oa.hros.payroll.mapper;

import com.jc.oa.hros.payroll.PayrollConstants;
import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.List;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;

/**
 * 考勤侧 (月报/组/组成员) 只读反查投影 (红线 D19b: 跨域只读走消费域 *RefMapper, 单表投影 +
 * 写死 deleted 过滤, 禁写; 照 PayrollEmployeeRefMapper 先例, 不改 attendance 域代码)。
 * 薪酬侧消费:
 * ① 算薪事实 calcRows (计算类型引擎取数 + 落档闸, 2026-11-09 组件化刀);
 * ② 计薪单读面「月报未确认」标注 / 导出考勤口径列 / 生成态正算折算 (monthlyRows);
 * ③ 薪资组并入考勤组第一刀: 配置行绑定考勤组的成员/名称/启用位/员工归属只读投影
 *    (V291 起薪资配置挂考勤组, 成员真值 = hros_att_group_member)。
 * 无该员工该月月报行 = 不在结果集。
 * V283 老规则退役: 不带薪请假天数窗口与月计薪天数档 1/2 取数随之删除。
 * 禁注入 attendance 域 mapper/entity。
 */
@Mapper
public interface PayrollAttendanceRefMapper {

    /** 月报投影行 (薪酬侧只消费扣款相关列; leave_days V117 起半天粒度 → BigDecimal, attend_days V332 起小数) */
    record AttMonthlyRow(long employeeId, int lateCount, int earlyCount, int missCardCount,
                         int absentDays, BigDecimal leaveDays, int confirmStatus,
                         int shouldDays, BigDecimal attendDays) {
    }

    /**
     * 指定年月的全部未删月报行 (idx_hros_att_monthly_period 单表扫, 沙箱演示量级; 禁写, 只读)。
     */
    @Select("""
        select employee_id, late_count, early_count, miss_card_count,
               absent_days, leave_days, confirm_status, should_days, attend_days
        from hros_att_monthly
        where stat_year = #{statYear} and stat_month = #{statMonth} and deleted = false
        """)
    List<AttMonthlyRow> monthlyRows(int statYear, int statMonth);

    /**
     * 算薪事实投影行 (2026-11-09 组件化刀; V292 整组封账刀: 落档闸退役, 封账月全批行即可用事实行;
     * archive_status 列停用后不再带回, 封账态单源 = hros_att_group_month);
     * personal/sick_leave_days = 派生天数 NUMERIC(6,3)
     * (Σ 当日假 min ÷ 当日班次全天 min, 总计划 §3-A4); overtime_pay_minutes = 封账折钱加班 min;
     * should_days = 应出勤天数 (在职截断); late/early_count = G1 计次; V283 起缺勤天数只进
     * 全勤判定 (老规则考勤折算引擎退役)。
     */
    record AttCalcRow(long employeeId, int shouldDays, int lateCount, int earlyCount,
                      int missCardCount, int absentDays, BigDecimal leaveDays, BigDecimal personalLeaveDays,
                      BigDecimal sickLeaveDays, int overtimePayMinutes) {
    }

    /**
     * 指定年月全部未删月报行的算薪事实 (V292 起不按落档过滤: 计算前置改为考勤组×月已封账,
     * 封账月内全部月报行即事实行)。
     */
    @Select("""
        select employee_id, should_days, late_count, early_count, miss_card_count,
               absent_days, leave_days, personal_leave_days, sick_leave_days, overtime_pay_minutes
        from hros_att_monthly
        where stat_year = #{statYear} and stat_month = #{statMonth} and deleted = false
        """)
    List<AttCalcRow> calcRows(int statYear, int statMonth);

    // ==== 薪资配置绑定考勤组只读投影 (V291 合组刀; 单表/join 直取列, 禁写) ====

    /**
     * 绑定考勤组的未删成员 id (按挂组行 id 升序 = 挂组时序); 考勤组已删/无成员 = 空集。
     */
    @Select("""
        select m.employee_id
        from hros_att_group_member m
        join hros_att_group g on g.id = m.group_id and g.deleted = false
        where m.group_id = #{attGroupId} and m.deleted = false
        order by m.id
        """)
    List<Long> membersOfAttGroup(long attGroupId);

    /** 配置行 id → 绑定考勤组名 (配置行与考勤组均未删; 未绑/任一方已删 = 不在结果集) */
    record SalGroupAttNameRow(long salGroupId, String name) {
    }

    String PARAM_BASE_ID = "baseId";

    /**
     * 全部配置行的绑定考勤组名 (报告/月表拼列批查; 两边未删, 缺失由调用方折空串/占位词)。
     */
    @Select("""
        <script>
        select s.id as sal_group_id, a.name
        from hros_sal_group s
        join hros_att_group a on a.id = s.att_group_id
        where s.deleted = false and a.deleted = false
        <if test="zone != null"> and s.zone = #{zone}</if>
        <if test="zone != null and zone == 2"> and s.base_id = #{baseId}</if>
        <if test="zone != null and zone != 2"> and s.base_id is null</if>
        </script>
        """)
    List<SalGroupAttNameRow> attGroupNames(@Param("zone") Integer zone, @Param(PARAM_BASE_ID) Long baseId);

    /** 候选下拉行 (配置行 id + 考勤组名/启用位/组类型; 两边未删, 单查 batch) */
    record SalGroupAttOptionRow(long salGroupId, long attGroupId, String name, boolean enabled,
            Integer attendanceType) {
    }

    /**
     * 全部可算薪配置行的候选投影 (考勤组未删; 考勤组停用也出, 前端自裁); id 升序。
     */
    @Select("""
        <script>
        select s.id as sal_group_id, s.att_group_id, a.name, a.enabled, a.attendance_type
        from hros_sal_group s
        join hros_att_group a on a.id = s.att_group_id
        where s.deleted = false and a.deleted = false
        <if test="zone != null"> and s.zone = #{zone}</if>
        <if test="zone != null and zone == 2"> and s.base_id = #{baseId}</if>
        <if test="zone != null and zone != 2"> and s.base_id is null</if>
        order by s.id
        </script>
        """)
    List<SalGroupAttOptionRow> attGroupOptions(@Param("zone") Integer zone, @Param(PARAM_BASE_ID) Long baseId);

    /**
     * 员工当前所属考勤组 id (一人至多一组; 员工未挂组/考勤组已删 = null)。
     */
    @Select("""
        select m.group_id
        from hros_att_group_member m
        join hros_att_group g on g.id = m.group_id and g.deleted = false
        where m.employee_id = #{employeeId} and m.deleted = false
        limit 1
        """)
    Long attGroupOfEmployee(long employeeId);

    /** 考勤组存在性投影 (未删 = id, 查无/已删 = null; 保存入口存在性闸用) */
    @Select("""
        select id
        from hros_att_group
        where id = #{attGroupId} and deleted = false
        """)
    Long findAttGroupId(long attGroupId);

    /** 考勤组类型 (未删; 查无/已删 = null) */
    @Select("""
        select attendance_type
        from hros_att_group
        where id = #{attGroupId} and deleted = false
        """)
    Integer attGroupType(long attGroupId);

    /** 考勤组启用位 (未删; 查无/已删 = null) */
    @Select("""
        select enabled
        from hros_att_group
        where id = #{attGroupId} and deleted = false
        """)
    Boolean attGroupEnabled(long attGroupId);

    /** 配置行绑定考勤组的启用位 (配置行与考勤组均未删; 查无 = null) */
    @Select("""
        <script>
        select a.enabled
        from hros_sal_group s
        join hros_att_group a on a.id = s.att_group_id
        where s.id = #{salGroupId} and s.deleted = false and a.deleted = false
        <if test="zone != null"> and s.zone = #{zone}</if>
        <if test="zone != null and zone == 2"> and s.base_id = #{baseId}</if>
        <if test="zone != null and zone != 2"> and s.base_id is null</if>
        </script>
        """)
    Boolean attGroupEnabledBySalGroup(@Param("salGroupId") long salGroupId,
            @Param("zone") Integer zone, @Param(PARAM_BASE_ID) Long baseId);

    // ==== 整组封账联动只读投影 (V292 第二刀; 单表/join 直取列, 禁写) ====

    /** 考勤组×月封账态 (sealed/sealed_at/base_id; 无行 = 未封账, 由调用方折 null) */
    record AttGroupSealRow(boolean sealed, LocalDateTime sealedAt, Long baseId) {
    }

    /**
     * 考勤组当月封账态 (未删组 + 未删月行; 无行/考勤组已删 = null = 未封账)。
     * 未删行内 (group_id, stat_year, stat_month) 唯一由 V292 partial unique 兜底, 单行直取。
     */
    @Select("""
        select gm.sealed, gm.sealed_at, gm.base_id
        from hros_att_group_month gm
        join hros_att_group g on g.id = gm.group_id and g.deleted = false
        where gm.group_id = #{attGroupId} and gm.stat_year = #{statYear}
          and gm.stat_month = #{statMonth} and gm.deleted = false
        """)
    AttGroupSealRow attGroupSealOf(@Param(PayrollConstants.PARAM_ATT_GROUP_ID) long attGroupId,
            @Param(PayrollConstants.PARAM_STAT_YEAR) int statYear,
            @Param(PayrollConstants.PARAM_STAT_MONTH) int statMonth);

    /**
     * 封账名单快照员工 id (封账时刻在册口径定格; join group_month→member, 两边未删, 按快照行 id 升序;
     * 未封账/无快照 = 空集)。计薪圈人只认本快照 (D29), 之后挂人摘人不影响已封账月份。
     */
    @Select("""
        select m.employee_id
        from hros_att_group_month gm
        join hros_att_group_month_member m on m.group_month_id = gm.id and m.deleted = false
        join hros_att_group g on g.id = gm.group_id and g.deleted = false
        where gm.group_id = #{attGroupId} and gm.stat_year = #{statYear}
          and gm.stat_month = #{statMonth} and gm.deleted = false
        order by m.id
        """)
    List<Long> snapshotEmployees(@Param(PayrollConstants.PARAM_ATT_GROUP_ID) long attGroupId,
            @Param(PayrollConstants.PARAM_STAT_YEAR) int statYear,
            @Param(PayrollConstants.PARAM_STAT_MONTH) int statMonth);

    /** 纯净基地考勤组选项投影 (hros_att_group.base_id = baseId) */
    record BaseAttGroupRow(long id, String name, boolean enabled) {
    }

    @Select("""
        select id, name, enabled
        from hros_att_group
        where deleted = false and base_id = #{baseId}
        order by id
        """)
    List<BaseAttGroupRow> baseAttGroups(@Param(PARAM_BASE_ID) long baseId);
}
