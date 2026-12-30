package com.jc.oa.baseoperating.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.jc.oa.baseoperating.BaseOperatingConstants;
import com.jc.oa.baseoperating.entity.BaseInternalSettlementEntity;
import java.time.LocalDateTime;
import org.apache.ibatis.annotations.Insert;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;

/**
 * 基地内部结算月单主表 Mapper（支持并发安全原子建单 + FOR UPDATE 串行化）。
 */
@Mapper
public interface BaseInternalSettlementMapper extends BaseMapper<BaseInternalSettlementEntity> {

    @Insert("""
            INSERT INTO base_internal_settlement (
                created_by, created_at, updated_by, updated_at, deleted,
                project_id, project_code, project_name, base_id, base_name,
                attribution_month, active_line_count, amount_total, version
            ) VALUES (
                #{createdBy}, #{now}, #{createdBy}, #{now}, FALSE,
                #{projectId}, #{projectCode}, #{projectName}, #{baseId}, #{baseName},
                #{ym}, 0, 0, 1
            )
            ON CONFLICT (project_id, base_id, attribution_month) WHERE deleted = FALSE DO NOTHING
            """)
    int insertIgnoreConflict(
            @Param("createdBy") Long createdBy,
            @Param("now") LocalDateTime now,
            @Param(BaseOperatingConstants.PARAM_PROJECT_ID) long projectId,
            @Param(BaseOperatingConstants.PARAM_PROJECT_CODE) String projectCode,
            @Param("projectName") String projectName,
            @Param(BaseOperatingConstants.PARAM_BASE_ID) long baseId,
            @Param("baseName") String baseName,
            @Param(BaseOperatingConstants.PARAM_YM) String ym);

    @Select("""
            SELECT id, created_by, created_at, updated_by, updated_at, deleted,
                   project_id, project_code, project_name, base_id, base_name,
                   attribution_month, active_line_count, amount_total, version
              FROM base_internal_settlement
             WHERE project_id = #{projectId}
               AND base_id = #{baseId}
               AND attribution_month = #{ym}
               AND deleted = FALSE
             FOR UPDATE
            """)
    BaseInternalSettlementEntity selectByKeyForUpdate(
            @Param(BaseOperatingConstants.PARAM_PROJECT_ID) long projectId,
            @Param(BaseOperatingConstants.PARAM_BASE_ID) long baseId,
            @Param(BaseOperatingConstants.PARAM_YM) String ym);

    @Select("""
            SELECT id, created_by, created_at, updated_by, updated_at, deleted,
                   project_id, project_code, project_name, base_id, base_name,
                   attribution_month, active_line_count, amount_total, version
              FROM base_internal_settlement
             WHERE id = #{id}
               AND deleted = FALSE
             FOR UPDATE
            """)
    BaseInternalSettlementEntity selectByIdForUpdate(@Param(BaseOperatingConstants.PARAM_ID) long id);
}
