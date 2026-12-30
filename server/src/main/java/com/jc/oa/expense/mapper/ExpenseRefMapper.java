package com.jc.oa.expense.mapper;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;

/**
 * 费用域跨表只读投影 (禁写): 项目主档代号/名称反查、报销单存在与状态投影、
 * 核销到费用单号的银行流水投影 (纯投影无聚合, 归属域口径计算回内存).
 */
@Mapper
public interface ExpenseRefMapper {

    /** 项目主档投影 (pid → code/name) */
    record ProjectRef(Long pid, String code, String name) {
    }

    /** 报销单投影 (关联去重校验用) */
    record ReimRef(Long rid, String code, Integer state, BigDecimal amount, Long projectId,
            String attributionMonth, LocalDate paidOn) {
    }

    /** 银行流水核销投影 (doc_code = 费用单号, 已剔除流水不进) */
    record FlowLinkRef(String docCode, Long flowId, LocalDate tradeDate, BigDecimal amount) {
    }

    /** 项目编号 → id/编号/名称 (费用归属项目反查) */
    @Select("""
        select id as pid, code as code, name as name from prj_project
        where code = #{code} and deleted = false limit 1
        """)
    ProjectRef projectByCode(@Param("code") String code);

    /** 报销单号 → 报销行 (项目报销单凭证关联与防重复用) */
    @Select("""
        select id as rid, code as code, state as state, amount as amount,
        project_id as projectId, attribution_month as attributionMonth, paid_on as paidOn
        from reim_reimbursement where code = #{code} and deleted = false limit 1
        """)
    ReimRef reimByCode(@Param("code") String code);

    /** 全量 live 流水核销关系 (doc_code 非空; 读侧按费用单号过滤) */
    @Select("""
        select m.doc_code as docCode, f.id as flowId, f.trade_date as tradeDate,
        f.amount as amount
        from bank_flow_match m
        join bank_flow f on f.id = m.flow_id
        where m.voided = false and m.deleted = false and f.excluded = 0
        order by f.trade_date, f.id
        """)
    List<FlowLinkRef> flowLinks();
}
