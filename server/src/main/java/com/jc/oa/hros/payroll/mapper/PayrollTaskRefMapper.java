package com.jc.oa.hros.payroll.mapper;

import com.jc.oa.hros.payroll.PayrollConstants;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;

/**
 * 任务域量事实只读反查投影 (红线 D19b: 跨域只读走消费域 *RefMapper, 单表/只读 join 投影 +
 * 写死 deleted 过滤, 禁写; 照 PayrollAttendanceRefMapper 先例, 不改 base 域代码)。
 * D 刀消费三处 (薪酬项目模型计划 §2.7 联动三步: 事实源域定稿 → 薪酬投影 → 闸 + 引擎):
 * ① 量结事实 overQtyRows (kind 9 超量绩效引擎; 定稿标记 = base_task_settle (task_id, ym) 唯一,
 *    量事实 = settle_row.over_qty × 任务计价组合, 点结后冻结);
 * ② 定稿闸 settledTaskIds + openTasks (绑定项目下全部未终止任务当月已否点结, 未点结整批拒 SAL-1120);
 * ③ 固定绩效带出 memberRows + dailyRows (kind 1 prjFixed 生成期; 在册窗口与主任务取量在 Java 判,
 *    日报只拉原始单量行不聚合 —— 19b 投影免登记口径)。
 * 金额/单价/保底一律不碰 (共识 4: 薪酬不读任务域任何金额数据, 只认超量值与原始单量)。
 * 禁注入 base 域 mapper/entity。
 */
@Mapper
public interface PayrollTaskRefMapper {

    /** 量结事实行 (人×月×任务×单位; refName 组装料: title 回落「项目名×基地名」的展示口径随行带出) */
    record TaskOverQtyRow(long empId, long taskId, long projectId, String unit, BigDecimal overQty,
            String title, String projectName, String baseName) {
    }

    /**
     * 指定月份全部量结明细 × 任务计价组合 (不按项目过滤: 同批可挂多个 kind 9 项目, 引擎按自身
     * config.projectId 取用; 单任务一单位, 同单位多任务 = 多行, 求和在引擎; 禁写, 只读)。
     */
    @Select("""
        select r.emp_id, t.id as task_id, t.project_id, t.unit, r.over_qty,
               t.title, p.name as project_name, b.name as base_name
          from base_task_settle s
          join base_task_settle_row r on r.settle_id = s.id and r.deleted = false
          join base_task t on t.id = s.task_id and t.deleted = false
          join prj_project p on p.id = t.project_id and p.deleted = false
     left join base_info b on b.id = t.base_id and b.deleted = false
         where s.ym = #{ym} and s.deleted = false
           and t.task_type = 'LEGACY'
        """)
    List<TaskOverQtyRow> overQtyRows(@Param(PayrollConstants.PARAM_YM) String ym);

    /** 当月已点结老任务 id 集 (定稿闸判据 = base_task_settle (task_id, ym) 行存在; 仅限 LEGACY 任务, 禁写只读) */
    @Select("""
        select s.task_id
          from base_task_settle s
          join base_task t on t.id = s.task_id and t.deleted = false
         where s.ym = #{ym} and s.deleted = false
           and t.task_type = 'LEGACY'
        """)
    List<Long> settledTaskIds(@Param(PayrollConstants.PARAM_YM) String ym);

    /** 未点结候选任务行 (定稿闸点名清单; 项目名/基地名随行, 任务展示回落口径同上) */
    record TaskOpenRow(long id, long projectId, String title, String projectName, String baseName) {
    }

    /**
     * 项目下全部未终止老任务的当月点结候选 (基地经营任务 OPERATING 彻底排除，不阻断本部算薪；
     * 已终止任务排除; 禁写, 只读)。
     */
    @Select("""
        select t.id, t.project_id, t.title, p.name as project_name, b.name as base_name
          from base_task t
          join prj_project p on p.id = t.project_id and p.deleted = false
     left join base_info b on b.id = t.base_id and b.deleted = false
         where t.deleted = false and t.created_at < #{monthEndExclusive}
           and (t.status is null or t.status <> 3)
           and t.task_type = 'LEGACY'
        """)
    List<TaskOpenRow> openTasks(@Param(PayrollConstants.PARAM_MONTH_END_EXCLUSIVE) LocalDateTime monthEndExclusive);

    /** 在册成员行 (prjFixed 带出候选; 在册窗口 join/quit 判定在 Java, 边界可单测) */
    record TaskMemberRow(long taskId, long empId, long projectId, String unit, LocalDate joinDate,
            LocalDate quitDate, String title, String projectName, String baseName) {
    }

    /** 全部老任务在册成员 × 计价单位 (排除 OPERATING 基地经营任务; 禁写, 只读) */
    @Select("""
        select m.task_id, m.emp_id, t.project_id, t.unit, m.join_date, m.quit_date,
               t.title, p.name as project_name, b.name as base_name
          from base_task_member m
          join base_task t on t.id = m.task_id and t.deleted = false
          join prj_project p on p.id = t.project_id and p.deleted = false
     left join base_info b on b.id = t.base_id and b.deleted = false
         where m.deleted = false
           and t.task_type = 'LEGACY'
        """)
    List<TaskMemberRow> memberRows();

    /** 日报单量原始行 (主任务判定原料 = Σ 当月单量, Java 折算不落聚合 SQL; 禁写, 只读) */
    record TaskDailyQtyRow(long taskId, long empId, BigDecimal qty) {
    }

    /** 指定月份全部老任务日报单量行 (排除 OPERATING 基地经营任务; 禁写, 只读) */
    @Select("""
        select d.task_id, d.emp_id, d.qty
          from base_task_daily d
          join base_task t on t.id = d.task_id and t.deleted = false
         where d.deleted = false
           and t.task_type = 'LEGACY'
           and d.report_date >= #{monthStart} and d.report_date <= #{monthEnd}
        """)
    List<TaskDailyQtyRow> dailyRows(@Param(PayrollConstants.PARAM_MONTH_START) LocalDate monthStart,
            @Param(PayrollConstants.PARAM_MONTH_END) LocalDate monthEnd);

    /** 项目名 (定稿闸清单词面; 查无 = null 调用方跳过; 禁写, 只读) */
    @Select("""
        select name from prj_project
         where deleted = false and id = #{projectId}
        """)
    String findProjectName(@Param(PayrollConstants.PARAM_PROJECT_ID) long projectId);

    /** 项目编号 → 内部序号 (写侧绑定: 接口收发编号, config 存内部序号; 查无返回 null; 禁写, 只读) */
    @Select("""
        select id from prj_project
         where deleted = false and code = #{projectCode}
        """)
    Long findProjectIdByCode(@Param(PayrollConstants.PARAM_PROJECT_CODE) String projectCode);
}
