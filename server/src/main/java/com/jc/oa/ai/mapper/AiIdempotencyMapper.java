package com.jc.oa.ai.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.jc.oa.ai.entity.AiIdempotencyEntity;
import org.apache.ibatis.annotations.Delete;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;

/**
 * ai_idempotency_key 读写 Mapper (wrapper 链式 + 未完成占位物理删单点)。
 */
@Mapper
public interface AiIdempotencyMapper extends BaseMapper<AiIdempotencyEntity> {

    /** 删除未完成占位行 (response_json IS NULL 才删; @TableLogic 逻辑删仍占唯一索引, 不能同键重试) */
    @Delete("delete from ai_idempotency_key where id = #{id} and response_json is null")
    int deletePlaceholder(@Param("id") Long id);
}
