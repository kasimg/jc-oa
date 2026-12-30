package com.jc.oa.settle.mapper;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Select;

/**
 * 报销域跨域只读投影 (ticket 02): 已终审项目报销行 → 其他应付, 按费用归属月并入
 * 项目月度台账与结算汇总。纯投影 (无聚合/无写), 归属与口径计算回 settle 域内存完成。
 */
@Mapper
public interface SettleReimRefMapper {

    /** 已终审项目报销投影行 (state 2 待付款/3 已付款; 审批中与驳回不计; 同一报销一行只计一次) */
    record OtherPayableRef(Long id, String code, Long projectId, String attributionMonth,
            BigDecimal amount) {
    }

    /** 全量已终审且挂项目的报销 (归属月为空不参与入账) */
    @Select("""
        select id, code, project_id as projectId, attribution_month as attributionMonth, amount
        from reim_reimbursement
        where deleted = false and project_id is not null
          and state in (2, 3) and attribution_month is not null
        order by id
        """)
    List<OtherPayableRef> approvedProjectReims();

    /** 已付款项目报销投影 (经营分析现金支出按实际付款日 paid_on 归集) */
    record PaidReimRef(Long id, String code, Long projectId, String attributionMonth,
            BigDecimal amount, LocalDate paidOn) {
    }

    @Select("""
        select id, code, project_id as projectId, attribution_month as attributionMonth,
        amount, paid_on as paidOn
        from reim_reimbursement
        where deleted = false and project_id is not null and state = 3
        order by id
        """)
    List<PaidReimRef> paidProjectReims();
}
