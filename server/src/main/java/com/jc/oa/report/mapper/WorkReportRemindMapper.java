package com.jc.oa.report.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.jc.oa.report.ReportConstants;
import com.jc.oa.report.entity.WorkReportRemindEntity;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;
import org.apache.ibatis.annotations.Update;

/**
 * 工作汇报提醒台账 mapper: 建行/查询走 wrapper, 认领置位一条 @Update (受影响 1 行才算抢到)。
 * 未发出行按周期扫描 (V203 部分索引 idx_work_report_remind_scan 服务)。
 */
@Mapper
public interface WorkReportRemindMapper extends BaseMapper<WorkReportRemindEntity> {

    /** 认领: sent_at 置位即占住 (抢不到 = 别轮已处理), 不设分布式锁 */
    @Update("""
            update work_report_remind
               set sent_at = #{now}, updated_at = #{now}
             where id = #{remindId} and sent_at is null and deleted = false
            """)
    int claim(@Param(ReportConstants.PARAM_REMIND_ID) long remindId,
            @Param(ReportConstants.PARAM_NOW) LocalDateTime now);

    /** 该周期已建行的未交者 (含已处理; 补建判重用) */
    @Select("""
            select user_id from work_report_remind
             where deleted = false and period_date = #{period}
            """)
    List<Long> userIdsFor(@Param(ReportConstants.PARAM_PERIOD) LocalDate period);

    /** 该周期未处理的行 (认领候选; 上限护栏防积压轮爆) */
    @Select("""
            select * from work_report_remind
             where deleted = false and period_date = #{period} and sent_at is null
             order by id
             limit #{limit}
            """)
    List<WorkReportRemindEntity> unsentFor(@Param(ReportConstants.PARAM_PERIOD) LocalDate period,
            @Param(ReportConstants.PARAM_LIMIT) int limit);
}
