package com.jc.oa.ai.mapping;

import com.jc.oa.ai.dto.AiDemandIssueView;
import com.jc.oa.ai.dto.AiDemandPreviewView;
import com.jc.oa.ai.dto.AiDemandRequest;
import com.jc.oa.common.base.OaTexts;
import com.jc.oa.common.base.handler.OaJsonb;
import com.jc.oa.demand.dto.DemandAiIssueView;
import com.jc.oa.demand.dto.DemandAiPreviewResult;
import com.jc.oa.demand.dto.DemandAttachRequest;
import com.jc.oa.demand.dto.DemandCreateRequest;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * AI 需求预检/提交映射单源: 请求映射 / 预检视图装配 / 首条问题文案 / 审计参数 JSON (纯函数)。
 */
public final class AiDemandMapping {

    private AiDemandMapping() {
    }

    /** AI 请求 → 需求域 create 请求 (附件缺省归一为空表, 提交人恒由服务端会话主体决定) */
    public static DemandCreateRequest requestOf(AiDemandRequest req) {
        if (req == null) {
            return new DemandCreateRequest(null, null, null, null, null, null, List.of());
        }
        List<DemandAttachRequest> attachments = req.attachments() == null
                ? List.of() : req.attachments();
        return new DemandCreateRequest(req.title(), req.description(), req.category(),
                req.priority(), req.dueDate(), req.handlerId(), attachments);
    }

    /** 需求域预检结果 → AI 视图 */
    public static AiDemandPreviewView previewViewOf(DemandAiPreviewResult result) {
        return new AiDemandPreviewView(result.submittable(), result.title(), result.description(),
                result.category(), result.priority(), result.priorityText(), result.dueDate(),
                result.handlerUserId(), result.handlerName(),
                result.issues().stream().map(AiDemandMapping::issueOf).toList());
    }

    private static AiDemandIssueView issueOf(DemandAiIssueView issue) {
        return new AiDemandIssueView(issue.field(), issue.code(), issue.message());
    }

    /** 首条问题文案 (无则 null) */
    public static String firstIssueMessage(DemandAiPreviewResult result) {
        return result.issues().stream().map(DemandAiIssueView::message)
                .filter(OaTexts::hasText).findFirst().orElse(null);
    }

    /** 审计 params: 预检可提交性与问题数 */
    public static String paramsPreview(DemandAiPreviewResult result) {
        Map<String, Object> params = new LinkedHashMap<>();
        params.put("submittable", result.submittable());
        params.put("issueCount", result.issues().size());
        return OaJsonb.write(params);
    }

    /** 审计 params: 需求单号 */
    public static String paramsDemandCode(String demandCode) {
        Map<String, Object> params = new LinkedHashMap<>();
        params.put("demandCode", OaTexts.text(demandCode));
        return OaJsonb.write(params);
    }

    /** 审计 params: 提交/重放标记 */
    public static String paramsSubmit(boolean replayed) {
        Map<String, Object> params = new LinkedHashMap<>();
        params.put("replayed", replayed);
        return OaJsonb.write(params);
    }

    /** 审计 params: 越权尝试标记 */
    public static String paramsForbidden() {
        Map<String, Object> params = new LinkedHashMap<>();
        params.put("allowed", false);
        return OaJsonb.write(params);
    }
}
