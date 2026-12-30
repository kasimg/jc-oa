package com.jc.oa.ai.service;

import com.jc.oa.ai.entity.AiAuditLogEntity;
import com.jc.oa.ai.mapper.AiAuditLogMapper;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

/**
 * AI 审计行写库小件 (独立 REQUIRES_NEW 事务): 单点 insert, 异常由调用方 warn (照 OpLogWriter 语义)。
 */
@Component
@RequiredArgsConstructor
public class AiAuditWriter {

    private final AiAuditLogMapper auditMapper;

    /** 独立事务落一行审计 */
    @Transactional(propagation = Propagation.REQUIRES_NEW)
    public void insert(AiAuditLogEntity row) {
        auditMapper.insert(row);
    }
}
