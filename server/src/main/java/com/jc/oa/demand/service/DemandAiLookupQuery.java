package com.jc.oa.demand.service;

import com.jc.oa.demand.dto.DemandDetailView;
import java.util.Optional;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * 需求域 AI 窄读窗口: 只开放按单号取详情 (沿用当事人/管理点可见闸), 供 AI 进度跟踪过
 * ReadGate demandDetail 读键。跨域消费域 ai, 已在 DomainFacadeTest.FACADE_ALLOWLIST 带评审注释登记。
 */
@Service
@RequiredArgsConstructor
@Transactional(readOnly = true)
public class DemandAiLookupQuery {

    private final DemandQueryService queryService;

    /** 按需求单号查详情; 不存在或对当前主体不可见返回空 */
    public Optional<DemandDetailView> detailByCode(String code) {
        return queryService.detailByCode(code);
    }
}
