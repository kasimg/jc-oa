package com.jc.oa.settle.mapper;

import com.jc.oa.settle.SettleConstants;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;

/**
 * 客户结算更正历史只读投影 (ticket 07): 读统一留痕 biz_trail_record 的字段变更行,
 * 复用既有 append-only 留痕表, 纯投影无聚合/无写 (跨域读免登记).
 */
@Mapper
public interface SettleCustomerHistoryRefMapper {

    /** 客户结算留痕投影行 (payload JSONB 以 ::text 读出) */
    record TrailRow(Long id, Long docId, Integer docVersion, String action, String actorName,
            String reason, LocalDate occurredOn, String payload, LocalDateTime createdAt) {
    }

    /** 多张客户结算记录的字段变更历史 (按发生先后升序) */
    @Select("""
        <script>
        select id, doc_id as docId, doc_version as docVersion, action, actor_name as actorName, reason,
        occurred_on as occurredOn, payload::text as payload, created_at as createdAt
        from biz_trail_record
        where doc_type = 'customer_settlement' and kind = 'FIELD_CHANGE'
          and doc_id in <foreach collection='ids' item='id' open='(' separator=',' close=')'>#{id}</foreach>
        order by id
        </script>
        """)
    List<TrailRow> history(@Param(SettleConstants.IDS) List<Long> ids);
}
