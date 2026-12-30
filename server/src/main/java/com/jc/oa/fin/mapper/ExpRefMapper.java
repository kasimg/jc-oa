package com.jc.oa.fin.mapper;

import com.jc.oa.fin.FinConstants;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;

/**
 * 支出分类删除闸口的引用计数 (, 只读禁写)。
 *
 * <p>判据与本仓前端 {@code src/data/exptree.ts} 的 {@code expDeleteBlock} 逐条对齐:
 * 子节点 (走 {@code ExpQueryService.isLeaf}, 按 E 编码判) / 备注映射 / 银行流水 / 报销单。成本台账 (cost) 不单独设闸 —— 它的行由结算单与
 * 报销在打款时点落库, 上游两张表已在闸内; 挂点指向的节点被删属前端已预期的「节点不存在」态
 * (视图自带红标)。bank_flow / reim_reimbursement 有 deleted 列, raw SQL 手加条件
 * (MP 逻辑删只作用于实体, 不作用于 @Select)。</p>
 */
@Mapper
public interface ExpRefMapper {

    /** 指向该节点的备注映射数 */
    @Select("select count(*) from exp_note_map where node_id = #{nodeId}")
    Long countNoteMap(@Param(FinConstants.NODE_ID) long nodeId);

    /** 挂在该节点上的有效流水数 */
    @Select("select count(*) from bank_flow where node_id = #{nodeId} and deleted = false")
    Long countFlow(@Param(FinConstants.NODE_ID) long nodeId);

    /** 是否已有以该节点为定档用途的有效报销单 (存在性改写: 只作 >0 判断, 结果与原 count 等价) */
    @Select("select exists(select 1 from reim_reimbursement where node_id = #{nodeId} and deleted = false)")
    boolean existsReim(@Param(FinConstants.NODE_ID) long nodeId);
}
