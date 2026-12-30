package com.jc.oa.project.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.jc.oa.project.entity.PrjPricingEntity;
import java.util.List;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;

/**
 * prj_pricing mapper (单表查走 wrapper)。
 * sup_supplier 名字反查与状态/材料闸投影 2026-11-07 迁 {@link PrjSupplierRefMapper}。
 */
@Mapper
public interface PrjPricingMapper extends BaseMapper<PrjPricingEntity> {

    /**
     * 实时事件的读侧聚合水位 (实时事件刀 2026-11-15): 未删行计数 + 最大 updated_at 组成纯文本指纹,
     * 扫描线程只比对串变没变 (与 {@link PrjProjectMapper#fingerprint()} 各自比对, 同轮只广播一次)。
     */
    @Select("""
        select count(*)::text || '/' || coalesce(extract(epoch from max(updated_at))::text, '-')
        from prj_pricing where deleted = false
        """)
    String fingerprint();

    /** 自营明细存在正数完成量 (手填 done_manual 或遗留基线 base_done): 所属客户锁定证据 */
    @Select("""
        select exists(select 1 from prj_pricing where project_id = #{projectId} and deleted = false
          and supplier_id is null and (done_manual > 0 or base_done > 0))
        """)
    boolean positiveDone(@Param("projectId") long projectId);

    /** 有正数完成量的项目 id 集 (按给定项目过滤, 列表批量判锁) */
    @Select("""
        <script>
        select distinct project_id from prj_pricing where deleted = false and supplier_id is null
          and (done_manual > 0 or base_done > 0) and project_id in
        <foreach collection='projectIds' item='pid' open='(' separator=',' close=')'>#{pid}</foreach>
        </script>
        """)
    List<Long> projectIdsWithPositiveDone(@Param("projectIds") List<Long> projectIds);
}
