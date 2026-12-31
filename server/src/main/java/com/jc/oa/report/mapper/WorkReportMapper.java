package com.jc.oa.report.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.jc.oa.report.ReportConstants;
import com.jc.oa.report.entity.WorkReportEntity;
import java.time.LocalDate;
import java.util.List;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;

/**
 * 工作汇报主表 mapper: 单表 CRUD 走 wrapper 链 (mine/today), 关系查询两条 @Select
 * (收到箱 = receivers @> 包含查询走 GIN; 月度提交明细 = 按人×周期行集)。
 */
@Mapper
public interface WorkReportMapper extends BaseMapper<WorkReportEntity> {

    /** 月度提交明细行 (人 × 周期; 统计的实交集合与提醒的「当期已交」判定同源) */
    record SubmittedRow(long reporterUserId, LocalDate periodDate) {
    }

    /**
     * 收到箱: 我是汇报对象的行 (快照形状 [{id,name}], @> 单键对象包含即命中;
     * GIN jsonb_path_ops, V203)。周期倒序, 上限护栏。
     */
    @Select("""
            select * from work_report w
             where w.deleted = false
               and w.receivers @> jsonb_build_array(jsonb_build_object('id', #{userId}))
             order by w.period_date desc, w.id desc
             limit #{limit}
            """)
    List<WorkReportEntity> receivedList(@Param(ReportConstants.PARAM_USER_ID) long userId,
            @Param(ReportConstants.PARAM_LIMIT) int limit);

    /** 区间内提交明细 (人 × 周期; 覆盖不重复计 —— 一人一周期一行由唯一索引保证) */
    @Select("""
            select reporter_user_id as reporterUserId, period_date as periodDate
              from work_report
             where deleted = false
               and period_date >= #{start} and period_date <= #{end}
            """)
    List<SubmittedRow> submittedRows(@Param(ReportConstants.PARAM_START) LocalDate start,
            @Param(ReportConstants.PARAM_END) LocalDate end);

    /** 附件相对路径反查关联工作汇报 (ADR 0023 工作汇报附件行级读闸) */
    @Select("""
            select * from work_report
             where deleted = false
               and attachments @> cast(#{probe} as jsonb)
            """)
    List<WorkReportEntity> selectByAttachmentPath(@Param("probe") String probe);
}
