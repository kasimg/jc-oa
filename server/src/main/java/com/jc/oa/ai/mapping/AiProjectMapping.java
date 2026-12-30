package com.jc.oa.ai.mapping;

import com.jc.oa.ai.AiConstants;
import com.jc.oa.ai.AiErrorCode;
import com.jc.oa.ai.dto.AiProjectBatchView;
import com.jc.oa.ai.dto.AiProjectItemIssueView;
import com.jc.oa.ai.dto.AiProjectItemRequest;
import com.jc.oa.ai.dto.AiProjectItemView;
import com.jc.oa.ai.dto.AiProjectPreviewView;
import com.jc.oa.ai.dto.AiResult;
import com.jc.oa.ai.enums.AiProjectItemStatusEnum;
import com.jc.oa.ai.enums.AiStatusEnum;
import com.jc.oa.common.base.handler.OaJsonb;
import com.jc.oa.project.dto.ProjectSaveRequest;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * AI 项目写链映射单源: 请求映射 / 逐项视图装配 / 汇总计数 / 安全参数 JSON / 外层信封 (纯函数)。
 */
public final class AiProjectMapping {

    private AiProjectMapping() {
    }

    /** AI 条目 → 项目域 create 请求 (customer = 已校验客户 id 串; name 先剥两端 Unicode 空白/零宽) */
    public static ProjectSaveRequest requestOf(AiProjectItemRequest item, String customerId) {
        return new ProjectSaveRequest(null, normalizeName(item.name()), customerId, null, item.pms(),
                item.bizOwners(), item.assistants(), item.started(), item.deadline(),
                item.accuracy(), item.insiders(), item.members(), item.tags(), null,
                item.customerContacts(), null, null, null, null, item.customerStageIds(),
                item.pricingRows(), null, null);
    }

    /** 预检通过条目 */
    public static AiProjectItemView readyItem(String sourceRef) {
        return new AiProjectItemView(sourceRef, AiProjectItemStatusEnum.READY,
                AiConstants.OK_CODE, AiConstants.OK_TEXT, null, false, List.of());
    }

    /** 同客户同名跳过条目 (不回传既有项目编号) */
    public static AiProjectItemView skippedItem(String sourceRef) {
        return new AiProjectItemView(sourceRef, AiProjectItemStatusEnum.SKIPPED,
                AiConstants.CODE_PROJECT_NAME_DUP, AiConstants.TEXT_NAME_DUP, null, false,
                List.of());
    }

    /** null 条目逐项待补结果 (items:[null] 按条目报错, 不抛 500) */
    public static AiProjectItemView nullItem() {
        return needsInputItem(null, List.of(issueOf("item", AiConstants.CODE_INVALID_INPUT,
                AiConstants.TEXT_ITEM_REQUIRED)));
    }

    /** AI 项目名归一化: 剥两端 Unicode 空白与零宽字符 (OaTexts.trim 不覆盖 NBSP/零宽) */
    public static String normalizeName(String raw) {
        if (raw == null) {
            return null;
        }
        int start = 0;
        int end = raw.length();
        while (start < end && isNameBlank(raw.charAt(start))) {
            start++;
        }
        while (end > start && isNameBlank(raw.charAt(end - 1))) {
            end--;
        }
        return raw.substring(start, end);
    }

    private static boolean isNameBlank(char ch) {
        return Character.isWhitespace(ch) || Character.isSpaceChar(ch)
                || ch == '​' || ch == '‌' || ch == '‍' || ch == '﻿';
    }

    /** 待补输入条目 (code/message 取首条 issue) */
    public static AiProjectItemView needsInputItem(String sourceRef,
            List<AiProjectItemIssueView> issues) {
        List<AiProjectItemIssueView> safe = issues == null ? List.of() : issues;
        AiProjectItemIssueView first = safe.isEmpty()
                ? issueOf("", AiConstants.CODE_INVALID_INPUT, AiConstants.TEXT_PROJECT_INVALID)
                : safe.get(0);
        return new AiProjectItemView(sourceRef, AiProjectItemStatusEnum.NEEDS_INPUT,
                first.code(), first.message(), null, false, safe);
    }

    /** 已创建条目 */
    public static AiProjectItemView createdItem(String sourceRef, String projectCode) {
        return new AiProjectItemView(sourceRef, AiProjectItemStatusEnum.CREATED,
                AiConstants.OK_CODE, AiConstants.OK_TEXT, projectCode, false, List.of());
    }

    /** 系统失败条目 (retryable=true) */
    public static AiProjectItemView failedItem(String sourceRef, String message) {
        return new AiProjectItemView(sourceRef, AiProjectItemStatusEnum.FAILED,
                AiConstants.CODE_SYSTEM_ERROR, message, null, true, List.of());
    }

    /** 项目数据不合法条目 (未知 BizException 固定安全句) */
    public static AiProjectItemView invalidItem(String sourceRef) {
        return new AiProjectItemView(sourceRef, AiProjectItemStatusEnum.FAILED,
                AiConstants.CODE_PROJECT_INVALID, AiConstants.TEXT_PROJECT_INVALID, null, false,
                List.of());
    }

    /** 无候选问题视图 */
    public static AiProjectItemIssueView issueOf(String field, String code, String message) {
        return issueOf(field, code, message, List.of());
    }

    /** 带候选问题视图 */
    public static AiProjectItemIssueView issueOf(String field, String code, String message,
            List<String> candidates) {
        return new AiProjectItemIssueView(field, code, message,
                candidates == null ? List.of() : candidates);
    }

    /** 逐项结果 → 预览汇总壳 */
    public static AiProjectPreviewView previewViewOf(List<AiProjectItemView> items) {
        return new AiProjectPreviewView(items.size(), countOf(items, AiProjectItemStatusEnum.READY),
                countOf(items, AiProjectItemStatusEnum.SKIPPED),
                countOf(items, AiProjectItemStatusEnum.NEEDS_INPUT),
                countOf(items, AiProjectItemStatusEnum.FAILED), items);
    }

    /** 逐项结果 → 批量汇总壳 */
    public static AiProjectBatchView batchViewOf(List<AiProjectItemView> items) {
        return new AiProjectBatchView(items.size(), countOf(items, AiProjectItemStatusEnum.CREATED),
                countOf(items, AiProjectItemStatusEnum.SKIPPED),
                countOf(items, AiProjectItemStatusEnum.NEEDS_INPUT),
                countOf(items, AiProjectItemStatusEnum.FAILED), items);
    }

    /** 审计 params: {"total":n} (JSON 串) */
    public static String paramsTotal(int total) {
        Map<String, Object> params = new LinkedHashMap<>();
        params.put("total", total);
        return OaJsonb.write(params);
    }

    /** 审计 params: {"projectCode":"..."} (JSON 串) */
    public static String paramsProjectCode(String projectCode) {
        Map<String, Object> params = new LinkedHashMap<>();
        params.put("projectCode", projectCode);
        return OaJsonb.write(params);
    }

    /** 预览外层信封映射 (§3.3 表) */
    public static AiResult<AiProjectPreviewView> previewEnvelope(AiProjectPreviewView view) {
        if (view.needsInput() > 0) {
            return AiResult.of(AiStatusEnum.NEEDS_INPUT,
                    AiErrorCode.PROJECT_ITEMS_NEED_INPUT.code(),
                    AiErrorCode.PROJECT_ITEMS_NEED_INPUT.message(), view, false);
        }
        if (view.failed() > 0) {
            return AiResult.of(AiStatusEnum.FAILED, AiErrorCode.SYSTEM_ERROR.code(),
                    AiErrorCode.SYSTEM_ERROR.message(), view, true);
        }
        return AiResult.of(AiStatusEnum.SUCCESS, AiConstants.OK_CODE, AiConstants.OK_TEXT, view,
                false);
    }

    /** 批量创建外层信封映射 (§3.3 表) */
    public static AiResult<AiProjectBatchView> batchEnvelope(AiProjectBatchView view) {
        if (view.created() > 0) {
            return partialEnvelope(view);
        }
        if (view.failed() > 0) {
            return AiResult.of(AiStatusEnum.FAILED, AiErrorCode.SYSTEM_ERROR.code(),
                    AiErrorCode.SYSTEM_ERROR.message(), view, true);
        }
        if (view.needsInput() > 0) {
            return AiResult.of(AiStatusEnum.NEEDS_INPUT,
                    AiErrorCode.PROJECT_ITEMS_NEED_INPUT.code(),
                    AiErrorCode.PROJECT_ITEMS_NEED_INPUT.message(), view, false);
        }
        return AiResult.of(AiStatusEnum.SUCCESS, AiConstants.OK_CODE, AiConstants.OK_TEXT, view,
                false);
    }

    private static AiResult<AiProjectBatchView> partialEnvelope(AiProjectBatchView view) {
        if (view.failed() > 0) {
            return AiResult.of(AiStatusEnum.PARTIAL_SUCCESS, AiErrorCode.SYSTEM_ERROR.code(),
                    AiErrorCode.SYSTEM_ERROR.message(), view, true);
        }
        if (view.needsInput() > 0) {
            return AiResult.of(AiStatusEnum.PARTIAL_SUCCESS,
                    AiErrorCode.PROJECT_ITEMS_NEED_INPUT.code(),
                    AiErrorCode.PROJECT_ITEMS_NEED_INPUT.message(), view, false);
        }
        if (view.skipped() > 0) {
            return AiResult.of(AiStatusEnum.PARTIAL_SUCCESS, AiConstants.OK_CODE,
                    AiConstants.TEXT_PARTIAL, view, false);
        }
        return AiResult.of(AiStatusEnum.SUCCESS, AiConstants.OK_CODE, AiConstants.OK_TEXT, view,
                false);
    }

    private static int countOf(List<AiProjectItemView> items, AiProjectItemStatusEnum status) {
        return (int) items.stream().filter(item -> item.status() == status).count();
    }
}
