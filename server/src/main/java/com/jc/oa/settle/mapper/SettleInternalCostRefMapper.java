package com.jc.oa.settle.mapper;

import java.math.BigDecimal;
import java.util.List;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Select;

/**
 * baseoperating 域基地内部结算跨域只读投影 (settle 对账与经营分析消费, ticket 06):
 * 纯投影无聚合 (钦定 *RefMapper 形态), 仅读取 active_line_count > 0 的生效月单并在内存汇总;
 * 与 base_internal_settlement_line (deleted = false) 保持同源零容差。
 */
@Mapper
public interface SettleInternalCostRefMapper {

    /** 生效基地内部结算月单投影 (active_line_count > 0; 含 0 元有效结算) */
    record InternalSettleRef(Long id, Long projectId, String projectCode, Long baseId,
            String baseName, String attributionMonth, Integer activeLineCount,
            BigDecimal amountTotal) {
    }

    /** 全量生效基地内部结算月单 */
    @Select("""
        select id, project_id as projectId, project_code as projectCode, base_id as baseId,
        base_name as baseName, attribution_month as attributionMonth,
        active_line_count as activeLineCount, amount_total as amountTotal
        from base_internal_settlement
        where deleted = false and active_line_count > 0
        order by id
        """)
    List<InternalSettleRef> activeSettlements();
}
