package com.jc.oa.demand.service;

import com.jc.oa.demand.dto.DemandAiPreviewResult;
import com.jc.oa.demand.dto.DemandCreateRequest;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * 需求域 AI 窄读窗口: 只开放需求预检, 纯读零副作用 (不落需求/流水/通知)。
 * 跨域消费域 ai, 已在 DomainFacadeTest.FACADE_ALLOWLIST 带评审注释登记。
 */
@Service
@RequiredArgsConstructor
@Transactional(readOnly = true)
public class DemandAiPreviewQuery {

    private final DemandAiValidator validator;

    /** 预检: 返回可提交性 + 归一化内容 + 逐项问题 */
    public DemandAiPreviewResult preview(DemandCreateRequest req) {
        DemandCreateRequest safe = req == null
                ? new DemandCreateRequest(null, null, null, null, null, null, null) : req;
        return validator.validate(safe);
    }
}
