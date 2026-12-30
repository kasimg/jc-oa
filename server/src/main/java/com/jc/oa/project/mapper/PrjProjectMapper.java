package com.jc.oa.project.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.jc.oa.project.ProjectConstants;
import com.jc.oa.project.entity.PrjProjectEntity;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;
import org.apache.ibatis.annotations.Update;

/** prj_project mapper (单表查走 wrapper, 零 XML) */
@Mapper
public interface PrjProjectMapper extends BaseMapper<PrjProjectEntity> {

    /**
     * 实时事件的读侧聚合水位 (实时事件刀 2026-11-15): 未删行计数 + 最大 updated_at 组成一个纯文本指纹,
     * 扫描线程只比对串变没变 —— 不逐行扫、不问细节。软删 count 变小、编辑 max 变大, 任一即失效。
     */
    @Select("""
        select count(*)::text || '/' || coalesce(extract(epoch from max(updated_at))::text, '-')
        from prj_project where deleted = false
        """)
    String fingerprint();

    /**
     * 按原态推进状态 (2026-11-07 期2包D 自 ar/mapper/ArProjectMapper 原样迁入归属域;
     * 跨域消费只经 {@link com.jc.oa.project.service.ProjectCrossWriteService} 窗口):
     * 照前端 arAdvanceProj 仅 status===from 才推, UPDATE 带原态条件防并发硬跳,
     * 0 行 = 原态已变/已删 (调用方静默不推不告警)。
     */
    @Update("""
        update prj_project set status = #{to}, updated_at = now()
        where id = #{id} and status = #{from} and deleted = false
        """)
    int advanceStatus(@Param(ProjectConstants.ID) Long id, @Param(ProjectConstants.FROM) Integer from,
            @Param(ProjectConstants.TO) Integer to);

    /** 锁项目主档行 (换客户保存与首次生产事实写入串行化; 项目不存在/已删返回 null) */
    @Select("select id from prj_project where id = #{id} and deleted = false for update")
    Long lockById(@Param(ProjectConstants.ID) Long id);

    /** 同日项目发号事务级咨询锁: 串行化取号与落库, 并发创建各自取得不同编号 */
    @Select("select pg_advisory_xact_lock(hashtext(#{key}))")
    Object lockCodeDay(@Param("key") String key);

    /** 项目编号全表占用计数 (绕开逻辑删除: uk_prj_project_code 全表唯一含软删行, 发号须算占号) */
    @Select("select count(*) from prj_project where code = #{code}")
    long countByCodeIncludingDeleted(@Param("code") String code);

    /** 客户环节被项目引用计数 (V306 查 customer_stage_ids 数组包含; 兼容老单选列) */
    @Select("""
        select count(*) from prj_project
        where deleted = false
          and (customer_stage_id = #{stageId}
               or customer_stage_ids @> jsonb_build_array(#{stageId}::text)
               or customer_stage_ids @> jsonb_build_array(#{stageId}))
        """)
    long countByCustomerStageId(@Param(ProjectConstants.STAGE_ID) Long stageId);
}
