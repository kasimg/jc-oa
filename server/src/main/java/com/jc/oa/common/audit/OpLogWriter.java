package com.jc.oa.common.audit;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.node.ArrayNode;
import com.fasterxml.jackson.databind.node.JsonNodeFactory;
import com.fasterxml.jackson.databind.node.ObjectNode;
import com.jc.oa.common.base.OaConstants;
import com.jc.oa.common.base.handler.OaJsonb;
import com.jc.oa.common.security.ActorUtils;
import com.jc.oa.common.security.LoginPrincipal;
import com.jc.oa.common.web.WebConstants;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.security.Principal;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Locale;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.slf4j.MDC;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.ui.Model;
import org.springframework.validation.BindingResult;
import org.springframework.web.multipart.MultipartFile;
import com.jc.oa.common.audit.entity.SysOpLogEntity;

/**
 * sys_op_log 落库出口 (轮6 ②, append-only)。参数序列化走 {@link OaJsonb#mapper()}
 * (JSONB 同款裸配置: 全局 mapper 有 Long→String 等 HTTP 定制, 审计要保 JSON 原貌;
 * 两边同为无模块默认口径, 置换不改变落库形状);
 * password 族掩码、超限截断保 JSONB 恒合法; record() 全异常吞为 warn ——
 * 审计独立生命周期不反噬业务 (轮6 Q6 裁决); REQUIRES_NEW = 该语义的事务形态,
 * 审计行独立提交, 不随业务事务回滚 (事务边界刀 2026-11-07)。
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class OpLogWriter {

    private final SysOpLogMapper mapper;

    /** 落一行; uri = 调用方给的入账路径 (切面给策略键, 模板段即掩码; 写闸 403 给原 URI); 组装与插入任何失败都只 warn */
    @Transactional(propagation = Propagation.REQUIRES_NEW)
    public void record(HttpServletRequest request, String uri, Object[] args, boolean ok,
            String errCode, int costMs) {
        try {
            mapper.insert(rowOf(request, uri, args, ok, errCode, costMs));
        } catch (Exception e) {
            log.warn(AuditConstants.LOG_INSERT_FAIL, e);
        }
    }

    private SysOpLogEntity rowOf(HttpServletRequest request, String uri, Object[] args, boolean ok,
            String errCode, int costMs) throws JsonProcessingException {
        SysOpLogEntity row = new SysOpLogEntity();
        LoginPrincipal me = ActorUtils.principal();
        row.setUserId(me == null ? null : me.userId());
        row.setUserName(ActorUtils.nicknameOrSystem());
        row.setMethod(request.getMethod());
        row.setUri(uriOf(uri, request));
        row.setParams(paramsJson(args));
        row.setOk(ok);
        row.setErrCode(errCode);
        row.setCostMs(costMs);
        String traceId = MDC.get(WebConstants.MDC_KEY);
        row.setTraceId(traceId == null ? OaConstants.EMPTY : traceId);
        row.setIp(request.getRemoteAddr());
        return row;
    }

    /** 入账 path + ?query (判定用裸 path, 落库带全量便于对账) */
    private static String uriOf(String uri, HttpServletRequest request) {
        String query = request.getQueryString();
        return query == null ? uri : uri + AuditConstants.URI_QUERY_SEP + query;
    }

    /** 参数 JSONB 串: 跳过 servlet 基建类型, multipart 记文件名; 掩码 password 族; 超限截断 */
    static String paramsJson(Object[] args) throws JsonProcessingException {
        List<Object> kept = new ArrayList<>();
        if (args != null) {
            Arrays.stream(args).map(OpLogWriter::keptOf).forEach(kept::add);
        }
        if (kept.size() == 1) {
            return fitted(writeJson(mask(OaJsonb.mapper().valueToTree(kept.get(0)))));
        }
        ObjectNode multi = JsonNodeFactory.instance.objectNode();
        for (int i = 0; i < kept.size(); i++) {
            multi.set(String.format(AuditConstants.FMT_ARG_KEY, i),
                    mask(OaJsonb.mapper().valueToTree(kept.get(i))));
        }
        return fitted(writeJson(multi));
    }

    /** servlet 基建类型不入账 (无审计价值); multipart 只记文件名 (body 巨大且非业务语义) */
    private static Object keptOf(Object arg) {
        if (arg == null || arg instanceof HttpServletRequest || arg instanceof HttpServletResponse
                || arg instanceof BindingResult || arg instanceof Principal || arg instanceof Model) {
            return null;
        }
        if (arg instanceof MultipartFile file) {
            return file.getOriginalFilename();
        }
        if (arg instanceof MultipartFile[] files) {
            return Arrays.stream(files).map(MultipartFile::getOriginalFilename).toList();
        }
        return arg;
    }

    /** 递归掩码: 键名 (小写) 含 password/pwd 的值换占位; 数组逐元下钻 */
    static JsonNode mask(JsonNode node) {
        if (node instanceof ObjectNode obj) {
            List<String> names = new ArrayList<>();
            obj.fieldNames().forEachRemaining(names::add);
            for (String name : names) {
                String lower = name.toLowerCase(Locale.ROOT);
                if (lower.contains(AuditConstants.MASK_KEY_PASSWORD)
                        || lower.contains(AuditConstants.MASK_KEY_PWD)) {
                    obj.put(name, AuditConstants.MASK_MARKER);
                } else {
                    mask(obj.get(name));
                }
            }
        } else if (node instanceof ArrayNode array) {
            array.forEach(OpLogWriter::mask);
        }
        return node;
    }

    /** 超限截断: 换 truncated 占位 (原文前 PARAMS_MAX_CHARS 字符作 preview), 保 JSON 合法 */
    static String fitted(String json) throws JsonProcessingException {
        if (json.length() <= AuditConstants.PARAMS_MAX_CHARS) {
            return json;
        }
        ObjectNode placeholder = JsonNodeFactory.instance.objectNode();
        placeholder.put(AuditConstants.KEY_TRUNCATED, true);
        placeholder.put(AuditConstants.KEY_PREVIEW,
                json.substring(0, AuditConstants.PARAMS_MAX_CHARS));
        return writeJson(placeholder);
    }

    private static String writeJson(JsonNode node) throws JsonProcessingException {
        return OaJsonb.mapper().writeValueAsString(node);
    }
}
