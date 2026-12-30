package com.jc.oa.ai.service;

import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import com.jc.oa.ai.entity.AiIdempotencyEntity;
import com.jc.oa.ai.factory.AiProjectFactory;
import com.jc.oa.ai.mapper.AiIdempotencyMapper;
import com.jc.oa.ai.security.AiKeyPrincipal;
import com.jc.oa.ai.util.AiKeyUtils;
import com.jc.oa.common.base.handler.OaJsonb;
import lombok.RequiredArgsConstructor;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.stereotype.Service;

/**
 * AI 批量创建幂等服务: 头校验 (AI-0003) / (user_id, idem_key) 占位 / 同体重放 / 异体 AI-0012 /
 * 处理中 AI-0013 / 插占位撞唯一重查; request_hash = 请求体规范 JSON SHA-256。
 */
@Service
@RequiredArgsConstructor
public class AiIdempotencyService {

    private final AiIdempotencyMapper mapper;
    private final AiIdempotencyWriter writer;
    private final AiIdempotencyValidator validator;
    private final AiProjectFactory factory;

    /** 幂等结论: id = 幂等行 id; replayBody 非空 = 直接重放已存响应原文 */
    public record Claim(Long id, String replayBody) {
    }

    /** 校验头并占位: 无行插占位返回可继续; 同键同体已存响 → 重放; 处理中 → AI-0013; 异体 → AI-0012 */
    public Claim begin(String idemKey, Object req, AiKeyPrincipal principal) {
        String key = validator.requireKey(idemKey);
        Long userId = principal.principal().userId();
        String hash = AiKeyUtils.digest(OaJsonb.write(req));
        AiIdempotencyEntity existing = find(userId, key);
        if (existing != null) {
            return claimOf(existing, hash);
        }
        AiIdempotencyEntity row = factory.idempotencyRow(userId, key, hash);
        try {
            writer.insert(row);
            return new Claim(row.getId(), null);
        } catch (DuplicateKeyException e) {
            AiIdempotencyEntity raced = find(userId, key);
            if (raced == null) {
                throw e;
            }
            return claimOf(raced, hash);
        }
    }

    /** 完成首次处理: 回填首次响应原文 (重放逐字节取此列) */
    public void complete(Long id, String responseJson) {
        writer.saveResponse(id, responseJson);
    }

    /** 未预期失败释放未完成占位行: 物理删后同键可重新占用, 不留永久 AI-0013 */
    public void release(Long id) {
        writer.deletePlaceholder(id);
    }

    private AiIdempotencyEntity find(Long userId, String idemKey) {
        return mapper.selectOne(Wrappers.<AiIdempotencyEntity>lambdaQuery()
                .eq(AiIdempotencyEntity::getUserId, userId)
                .eq(AiIdempotencyEntity::getIdemKey, idemKey));
    }

    private Claim claimOf(AiIdempotencyEntity row, String hash) {
        validator.assertSameRequest(row, hash);
        validator.assertCompleted(row);
        return new Claim(row.getId(), row.getResponseJson());
    }
}
