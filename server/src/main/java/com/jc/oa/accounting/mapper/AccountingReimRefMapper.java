package com.jc.oa.accounting.mapper;

import java.math.BigDecimal;
import java.util.List;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;

/**
 * reim 域跨域只读投影 (accounting 消费): 已终审 (state 2/3) 项目报销;
 * 纯投影无聚合 (钦定 *RefMapper 形态), 其他应付合计在 accounting 域内存完成。
 */
@Mapper
public interface AccountingReimRefMapper {

    /** 已终审项目报销投影 (按费用归属月计入其他费用) */
    record ApprovedReimRef(Long id, String code, Long projectId, String attributionMonth,
            BigDecimal amount) {
    }

    @Select("""
        select id, code, project_id as projectId, attribution_month as attributionMonth, amount
        from reim_reimbursement
        where deleted = false and project_id = #{projectId} and state in (2, 3)
        order by id
        """)
    List<ApprovedReimRef> approvedProjectReims(@Param("projectId") Long projectId);
}
