package com.jc.oa.ai.mapping;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.jc.oa.ai.dto.AiProjectResolveRequest;
import com.jc.oa.common.base.OaTexts;
import com.jc.oa.common.base.handler.OaJsonb;
import com.jc.oa.settle.dto.SettleBizReturnBatchView;
import com.jc.oa.settle.dto.SettleBizReturnPreviewView;
import com.jc.oa.settle.dto.SettleBizReturnRequest;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/** AI 结算/项目检索/商务退回审计参数与逐项码收集 (纯函数)。 */
public final class AiSettleMapping {

    private AiSettleMapping() {
    }

    /** 项目检索审计参数 */
    public static String paramsResolve(AiProjectResolveRequest req) {
        Map<String, Object> params = new LinkedHashMap<>();
        if (req != null) {
            put(params, "keyword", req.keyword());
            put(params, "code", req.code());
            params.put("onlyMyBiz", Boolean.TRUE.equals(req.onlyMyBiz()));
        }
        return OaJsonb.write(params);
    }

    /** 结算申请筛选查询审计参数 */
    public static String paramsApplySearch(String project, String period, String supplier,
            String status, String batch, boolean onlyMyBiz) {
        Map<String, Object> params = new LinkedHashMap<>();
        put(params, "project", project);
        put(params, "period", period);
        put(params, "supplier", supplier);
        put(params, "status", status);
        put(params, "batch", batch);
        params.put("onlyMyBiz", onlyMyBiz);
        return OaJsonb.write(params);
    }

    /** 商务退回请求审计参数 (单号清单与沟通确认标志) */
    public static String paramsReturn(SettleBizReturnRequest req) {
        Map<String, Object> params = new LinkedHashMap<>();
        List<String> ids = new ArrayList<>();
        if (req != null && req.items() != null) {
            for (SettleBizReturnRequest.Item item : req.items()) {
                if (item != null && OaTexts.hasText(item.id())) {
                    ids.add(item.id().trim());
                }
            }
        }
        params.put("ids", ids);
        params.put("communicatedWithSupplier",
                req != null && Boolean.TRUE.equals(req.communicatedWithSupplier()));
        return OaJsonb.write(params);
    }

    /** 预检结果全部可退判定 */
    public static boolean allReversible(SettleBizReturnPreviewView view) {
        return view.totalApplies() > 0 && view.reversibleCount() == view.totalApplies();
    }

    /** 预检逐项单号 (审计 biz_codes) */
    public static List<String> previewCodes(SettleBizReturnPreviewView view) {
        List<String> out = new ArrayList<>();
        for (SettleBizReturnPreviewView.Unit unit : view.units()) {
            for (SettleBizReturnPreviewView.Item item : unit.items()) {
                out.add(item.code());
            }
        }
        return out;
    }

    /** 预检首条阻断/待确认文案 */
    public static String firstPreviewBlock(SettleBizReturnPreviewView view) {
        for (SettleBizReturnPreviewView.Unit unit : view.units()) {
            for (SettleBizReturnPreviewView.Item item : unit.items()) {
                if (OaTexts.hasText(item.blockMessage())) {
                    return item.blockMessage();
                }
            }
        }
        return null;
    }

    /** 执行回执实际退回成功单号集合 */
    public static List<String> appliedCodes(SettleBizReturnBatchView view) {
        List<String> out = new ArrayList<>();
        for (SettleBizReturnBatchView.Unit unit : view.units()) {
            for (SettleBizReturnBatchView.Item item : unit.items()) {
                if (item.success()) {
                    out.add(item.code());
                }
            }
        }
        return out;
    }

    /** 执行回执首条跳过文案 */
    public static String firstBatchBlock(SettleBizReturnBatchView view) {
        for (SettleBizReturnBatchView.Unit unit : view.units()) {
            if (OaTexts.hasText(unit.blockMessage())) {
                return unit.blockMessage();
            }
        }
        return null;
    }

    /** 首次响应快照 JSON → 信封 status/code 与成功单号 (重放审计复用) */
    public static ReplayInfo replayInfo(ObjectMapper mapper, String body) {
        try {
            JsonNode root = mapper.readTree(body);
            List<String> codes = new ArrayList<>();
            JsonNode units = root.path("data").path("units");
            for (JsonNode unit : units) {
                for (JsonNode item : unit.path("items")) {
                    if (item.path("success").asBoolean(false)) {
                        codes.add(item.path("code").asText(""));
                    }
                }
            }
            return new ReplayInfo(root.path("status").asText("SUCCESS"),
                    root.path("code").asText("OK"), root.path("traceId").asText(""), codes);
        } catch (JsonProcessingException e) {
            throw new IllegalStateException("AI 商务退回响应快照解析失败", e);
        }
    }

    public record ReplayInfo(String status, String code, String traceId, List<String> codes) {
    }

    private static void put(Map<String, Object> params, String key, String value) {
        if (OaTexts.hasText(value)) {
            params.put(key, value);
        }
    }
}
