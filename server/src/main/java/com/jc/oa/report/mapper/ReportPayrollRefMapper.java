package com.jc.oa.report.mapper;

import com.jc.oa.report.ReportConstants;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;

/**
 * hros_sal_monthly 只读反查投影 (红线 D19b: 跨域只读走消费域 *RefMapper, 禁写)。
 * 日报结算「取消确认」前置闸: 该月月度单已确认锁定则拒 (D27 联动)。
 * status 码值 = 3 已确认锁定 (PayrollMonthlyStatusEnum.LOCKED, 只读契约在此钉死;
 * 双源校验见 ReportPayrollStatusParityTest)。
 */
@Mapper
public interface ReportPayrollRefMapper {

    /** 本考勤组该月是否存在已确认锁定的月度单 (存在 = 该组结算不可取消确认) */
    @Select("""
            select exists(select 1 from hros_sal_monthly m
                           join hros_sal_group g on g.id = m.group_id
                          where m.deleted = false
                            and m.stat_year = #{year}
                            and m.stat_month = #{month}
                            and m.status = #{lockedStatus}
                            and g.deleted = false
                            and g.att_group_id = #{attGroupId})
            """)
    boolean existsLockedMonthly(@Param(ReportConstants.PARAM_ATT_GROUP_ID) long attGroupId,
            @Param(ReportConstants.PARAM_YEAR) int year,
            @Param(ReportConstants.PARAM_MONTH) int month,
            @Param(ReportConstants.PARAM_LOCKED_STATUS) int lockedStatus);
}