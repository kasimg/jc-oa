package com.jc.oa.settle.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.jc.oa.settle.entity.SettleBillApplyEntity;
import java.util.List;
import org.apache.ibatis.annotations.Delete;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;

/**
 * settle_bill_apply mapper (单表查走 wrapper, 零 XML) —— 纯关联;
 * 批量的「结算单 → 所挂申请的项目」反查是多表 join, 照红线 19 走 @Select (批量, 不 N+1)。
 */
@Mapper
public interface SettleBillApplyMapper extends BaseMapper<SettleBillApplyEntity> {

    /** 申请物理删随删关联行 (结算单本身保留) */
    @Delete("DELETE FROM settle_bill_apply WHERE apply_id = #{applyId}")
    int hardDeleteByApplyId(@Param("applyId") long applyId);

    /** 结算单 → 所挂申请的项目 id 投影行 (settleBills 并集裁行与 settleMonths 可见口径共用) */
    record BillProjectRef(Long billId, Long projectId) {
    }

    /** 全量结算单↔申请已挂项目 (批量装载; 悬空申请/项目由调用侧按 code 索引兜掉) */
    @Select("""
        select ba.bill_id as billId, a.project_id as projectId
        from settle_bill_apply ba join settle_apply a on a.id = ba.apply_id
        where a.deleted = false
        """)
    List<BillProjectRef> billProjectIds();
}
