package com.jc.oa.common.base.handler;

import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.jc.oa.common.base.OaConstants;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import com.jc.oa.common.base.OaTexts;

/**
 * JSONB 读写唯一共享 mapper (收编 flow FlowJsonUtils / settle SettleJsonUtils, 方法词表刀1)。
 * 刻意不用 Spring 全局 ObjectMapper: 全局定制把 Long/BigDecimal 序列化成字符串
 * (JacksonConfig, 面向 HTTP 报文), 而 JSONB 内必须保 JSON number (data.budget=3000 照抓包口径)。
 * 严格口径: 不配 FAIL_ON_UNKNOWN_PROPERTIES=false (Jackson 默认拒绝未知字段);
 * 脏数据在反序列化即抛 IllegalState, 不吞 (红线 10) —— 上线前 dev 库预扫兜底 (任务计划刀4 T19)。
 */
public final class OaJsonb {

    private static final ObjectMapper MAPPER = new ObjectMapper();

    private OaJsonb() {
    }

    /** 共享 mapper (convertValue 等延伸用法; 别拿去配宽松特性) */
    public static ObjectMapper mapper() {
        return MAPPER;
    }

    /** 对象 → JSON 串 (JSONB 写入); 失败包 IllegalState (程序性错误, 不做业务码) */
    public static String write(Object value) {
        try {
            return MAPPER.writeValueAsString(value);
        } catch (Exception e) {
            throw new IllegalStateException(OaConstants.JSON_SERIALIZE_FAIL, e);
        }
    }

    /** JSON 串 → List&lt;Map&gt; (fields/nodes/pay_note_logs/periods 族); 空/白 → 可变空表 */
    public static List<Map<String, Object>> readList(String json) {
        if (!OaTexts.hasText(json)) {
            return new ArrayList<>();
        }
        try {
            List<Map<String, Object>> rows = MAPPER.readValue(json, new TypeReference<List<Map<String, Object>>>() { });
            return rows == null ? new ArrayList<>() : rows;
        } catch (Exception e) {
            throw new IllegalStateException(OaConstants.JSON_DESER_FAIL, e);
        }
    }

    /** JSON 串 → 具名条目列表 (record 出参版, 逐条 convertValue); 空/白 → 可变空表 */
    public static <T> List<T> readList(String json, Class<T> type) {
        List<T> out = new ArrayList<>();
        for (Map<String, Object> item : readList(json)) {
            out.add(MAPPER.convertValue(item, type));
        }
        return out;
    }

    /** JSON 串 → 元素形状不限的数组 (tags/acceptance_stages/alloc 等标量与对象混存的历史列); 空/白 → 可变空表 */
    public static List<Object> readAnyList(String json) {
        if (!OaTexts.hasText(json)) {
            return new ArrayList<>();
        }
        try {
            List<Object> rows = MAPPER.readValue(json, new TypeReference<List<Object>>() { });
            return rows == null ? new ArrayList<>() : rows;
        } catch (Exception e) {
            throw new IllegalStateException(OaConstants.JSON_DESER_FAIL, e);
        }
    }

    /** JSON 串 → 字符串数组 (_files/channels/node_approvers 族); 空/白 → 可变空表 */
    public static List<String> readStrList(String json) {
        if (!OaTexts.hasText(json)) {
            return new ArrayList<>();
        }
        try {
            List<String> rows = MAPPER.readValue(json, new TypeReference<List<String>>() { });
            return rows == null ? new ArrayList<>() : rows;
        } catch (Exception e) {
            throw new IllegalStateException(OaConstants.JSON_DESER_FAIL, e);
        }
    }

    /** JSON 串 → 对象 Map (data/stage 载体); 空/白 → 可变空表 (键序保插入序) */
    public static Map<String, Object> readMap(String json) {
        if (!OaTexts.hasText(json)) {
            return new LinkedHashMap<>();
        }
        try {
            Map<String, Object> rows = MAPPER.readValue(json, new TypeReference<Map<String, Object>>() { });
            return rows == null ? new LinkedHashMap<>() : rows;
        } catch (Exception e) {
            throw new IllegalStateException(OaConstants.JSON_DESER_FAIL, e);
        }
    }

    /** JSON 串 → 具名对象 (库内脏数据严格读: 空/白 → null, 脏数据炸出来不吞) */
    public static <T> T read(String json, Class<T> type) {
        if (!OaTexts.hasText(json)) {
            return null;
        }
        try {
            return MAPPER.readValue(json, type);
        } catch (Exception e) {
            throw new IllegalStateException(OaConstants.JSON_DESER_FAIL, e);
        }
    }

    /** JSON 串 → 具名对象 (客户端入参边界专用: 空/格式非法 → null, 由调用方折参数错误码)。
     *  库内脏数据不走本方法 —— 那类必须按严格口径炸出来, 不许静默吞 (同类头注)。 */
    public static <T> T readOrNull(String json, Class<T> type) {
        if (!OaTexts.hasText(json)) {
            return null;
        }
        try {
            return MAPPER.readValue(json, type);
        } catch (Exception e) { // swallow-ok: 客户端入参宽容读, 格式非法折 null 由调用方折参数错误码 (方法契约明载)
            return null;
        }
    }

    /** record 出参 → LinkedHashMap (键序=组件声明序, 供老 Map 形状对齐) */
    public static Map<String, Object> toMap(Object view) {
        return MAPPER.convertValue(view, new TypeReference<LinkedHashMap<String, Object>>() { });
    }
}
