package com.jc.oa.settle.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.jc.oa.settle.entity.SettleBillEntity;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;

/**
 * settle_bill mapper (单表查走 wrapper, 零 XML) —— code uk 唯一 requireRow 按 code 定位。
 */
@Mapper
public interface SettleBillMapper extends BaseMapper<SettleBillEntity> {

    /** 本档结算单材料 path 包含查 (供应商文件读闸: 仅自行结算单的 stamp/inv 可读; probe = [{"path":...}]) */
    @Select("""
            select count(*) from settle_bill
            where deleted = false and supplier_id = #{sid}
              and (stamp_files @> cast(#{probe} as jsonb) or inv_files @> cast(#{probe} as jsonb))
            """)
    int countOwnBillFiles(@Param("sid") Long sid, @Param("probe") String probe);
}
