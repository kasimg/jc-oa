package com.jc.oa.ai.service;

import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import com.jc.oa.ai.entity.AiIdempotencyEntity;
import com.jc.oa.ai.mapper.AiIdempotencyMapper;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

/**
 * AI 幂等行写库小件 (独立 REQUIRES_NEW 事务): 占位插入与响应快照回填 (照 AiAuditWriter 语义)。
 */
@Component
@RequiredArgsConstructor
public class AiIdempotencyWriter {

    private final AiIdempotencyMapper mapper;

    /** 独立事务插入占位行 (撞唯一索引由调用方重查) */
    @Transactional(propagation = Propagation.REQUIRES_NEW)
    public void insert(AiIdempotencyEntity row) {
        mapper.insert(row);
    }

    /** 独立事务回填首次响应原文 (仅首次) */
    @Transactional(propagation = Propagation.REQUIRES_NEW)
    public void saveResponse(Long id, String responseJson) {
        mapper.update(null, Wrappers.<AiIdempotencyEntity>lambdaUpdate()
                .eq(AiIdempotencyEntity::getId, id)
                .set(AiIdempotencyEntity::getResponseJson, responseJson));
    }

    /** 独立事务删未完成占位行 (异常退出释放同键; 逻辑删仍占唯一索引故走物理删) */
    @Transactional(propagation = Propagation.REQUIRES_NEW)
    public void deletePlaceholder(Long id) {
        mapper.deletePlaceholder(id);
    }
}
