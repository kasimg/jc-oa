package com.jc.oa.demand.service;

import com.jc.oa.demand.dto.DemandAiPreviewResult;
import com.jc.oa.demand.dto.DemandAiSubmitResult;
import com.jc.oa.demand.dto.DemandCreateRequest;
import com.jc.oa.demand.dto.DemandView;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * 需求域 AI 窄写窗口: 只开放需求提交, 同事务内先按预检规则实时复核 (分类/受理人/默认受理人)
 * 再走 {@link DemandWriteService#create} 全链 (提交人 = 当前密钥实际员工, 落单 + 流水 + 通知受理人)。
 * 跨域消费域 ai, 已在 DomainFacadeTest.FACADE_ALLOWLIST 带评审注释登记。
 */
@Service
@RequiredArgsConstructor
@Transactional
public class DemandAiWriteService {

    private final DemandAiPreviewQuery previewQuery;
    private final DemandWriteService writeService;

    /** 提交: 预检不通过直接回问题 (不落单); 通过则复用 create 状态机与通知 */
    public DemandAiSubmitResult submit(DemandCreateRequest req) {
        DemandAiPreviewResult preview = previewQuery.preview(req);
        if (!preview.submittable()) {
            return new DemandAiSubmitResult(null, preview);
        }
        DemandCreateRequest normalized = new DemandCreateRequest(preview.title(),
                preview.description(), preview.category(), preview.priority(), preview.dueDate(),
                String.valueOf(preview.handlerUserId()), req.attachments());
        DemandView view = writeService.create(normalized);
        return new DemandAiSubmitResult(view, preview);
    }
}
