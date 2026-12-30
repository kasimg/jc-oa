package com.jc.oa.hros.adminass.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.jc.oa.hros.adminass.entity.AdminAssetEntity;
import java.util.List;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Select;

/** hros_adm_asset mapper —— 台账桩单表 wrapper 为主 (红线 19); 在用资产按持有人计数一条 @Select。 */
@Mapper
public interface AdminAssetMapper extends BaseMapper<AdminAssetEntity> {

    /** 持有人资产计数行 (holder 为空 = 闲置在库, 不计) */
    record HolderCountRow(long employeeId, long cnt) {
    }

    /**
     * 在用 (领用未归还) 资产按持有人分组计数 (禁写, 只读; 资产占用口径属行政资产域,
     * 2026-11-07 数据域清欠期② K 型自 PersonnelAdminAssetRefMapper 原样搬入, SQL 字面未动
     * —— 消费走 AdminAssetHolderQuery 窗口)。
     */
    @Select("""
        select holder_employee_id as employee_id, count(*) as cnt
        from hros_adm_asset
        where deleted = false and status = 1 and holder_employee_id is not null
        group by holder_employee_id
        """)
    List<HolderCountRow> countsByHolder();
}
