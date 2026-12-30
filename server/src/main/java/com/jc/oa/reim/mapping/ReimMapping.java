package com.jc.oa.reim.mapping;

import static com.jc.oa.common.base.OaConstants.EMPTY;

import com.jc.oa.reim.ReimConstants;
import com.jc.oa.common.base.handler.OaJsonb;
import java.math.BigDecimal;
import java.security.SecureRandom;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import com.jc.oa.common.base.OaTime;
import com.jc.oa.common.base.OaTexts;
import static com.jc.oa.common.base.OaTexts.text;

/**
 * 报销域映射单源 (契约 §1): 状态/费用类型值域、单号生成、日期渲染、JSONB 解析全在这里,
 * 读服务与写服务共用, 避免形状漂移。
 *
 * <p>数值口径: amount 前端是 JSON number → 经 {@link #outNum} 出 Integer/Double
 * (Map 承载不落 Double 字段, ArchUnit §2.6-6)。null 语义: 可空文本落 "" (A10)。</p>
 */
public final class ReimMapping {

    /** 状态值域 → 中文 (V18 列注释: 0 待财务 1 待总经理 2 待付款 3 已付款 4 已驳回; 码表不动, 显示名 0924-01 起 1 号位叫总经办) */
    public static final String[] STATE_TEXT = {ReimConstants.STATE_FIN, ReimConstants.STATE_GM,
            ReimConstants.STATE_UNPAID, ReimConstants.STATE_PAID, ReimConstants.STATE_REJECTED};
    /** 费用类型值域 → 中文 (1 项目 2 非项目 3 研发; 0 号位占位不用) */
    private static final String[] FEE_TEXT = {EMPTY, ReimConstants.FEE_PROJECT, ReimConstants.FEE_NON_PROJECT, ReimConstants.FEE_RND};
    /** 费用类型非法哨兵 (写侧校验用, 读侧不会出现) */
    public static final int FEE_ILLEGAL = 0;
    /** 字面量单源 {@link ReimConstants#CODE_PREFIX} */
    public static final String CODE_PREFIX = ReimConstants.CODE_PREFIX;

    private static final SecureRandom RANDOM = new SecureRandom();
    private static final char[] CODE_CHARS = ReimConstants.CODE_CHARS.toCharArray();

    private ReimMapping() {
    }

    /** 状态数值 → 中文 (值域外兜底待财务审批) */
    public static String stateText(Integer state) {
        int code = state == null ? 0 : state;
        return code >= 0 && code < STATE_TEXT.length ? STATE_TEXT[code] : STATE_TEXT[0];
    }

    /** 费用类型数值 → 中文 (3 研发项目为本仓扩展; 未知值回退非项目费用, 契约 §1) */
    public static String feeTypeText(Integer feeType) {
        int code = feeType == null ? 2 : feeType;
        return code >= 1 && code < FEE_TEXT.length ? FEE_TEXT[code] : FEE_TEXT[2];
    }

    /** 费用类型中文 → 数值 (空/非法 → FEE_ILLEGAL, 写侧校验拒绝) */
    public static int feeTypeValue(String feeType) {
        for (int i = 1; i < FEE_TEXT.length; i++) {
            if (FEE_TEXT[i].equals(feeType)) {
                return i;
            }
        }
        return FEE_ILLEGAL;
    }


    /** created_at → 单据月 yyyy-MM (契约 §1: month 派生自创建时间) */
    public static String month(LocalDateTime createdAt) {
        return createdAt == null ? EMPTY : OaTime.MONTH.format(createdAt);
    }

    /** 时间 → yyyy-MM-dd HH:mm:ss (logs[].at) */
    public static String dateTime(LocalDateTime value) {
        return value == null ? EMPTY : OaTime.DATE_TIME.format(value);
    }

    /** 费用归属月 yyyy-MM 合法性 (V382 表单控件/财务改月/回写共用) */
    public static boolean validMonth(String value) {
        return value != null && value.matches("[0-9]{4}-(0[1-9]|1[0-2])");
    }

    /** 日期 → 归属月 yyyy-MM (空 → ""; 归属月默认取发生月份) */
    public static String monthOf(LocalDate date) {
        return date == null ? EMPTY : OaTime.MONTH.format(date);
    }

    /** 打款日期直出 yyyy-MM-dd (契约 §1: 新写统一日期; mock 旧值时刻字面量属快照保真) */
    public static String date(LocalDate value) {
        return value == null ? EMPTY : value.toString();
    }

    /** 生成单号: BXM + 8 位 [A-Z0-9], 调用侧查重重试 (uk_reim_code) */
    public static String genCode() {
        StringBuilder sb = new StringBuilder(CODE_PREFIX.length() + 8);
        sb.append(CODE_PREFIX);
        for (int i = 0; i < 8; i++) {
            sb.append(CODE_CHARS[RANDOM.nextInt(CODE_CHARS.length)]);
        }
        return sb.toString();
    }

    /** 请求侧数值归一: Number/数字字符串 → BigDecimal; "" / null → null */
    public static BigDecimal num(Object value) {
        return OaTexts.num(value);
    }

    /** 输出侧标度: BigDecimal → JSON number。整数出 Integer, 小数出 Double, null → 0 */
    public static Object outNum(BigDecimal value) {
        return OaTexts.outNum(value);
    }

    /** JSONB 字符串 → List (空/白回空表; 坏值抛, OaJsonb 严格口径 Q10) */
    public static List<Object> parseList(String json) {
        return OaJsonb.readAnyList(json);
    }

    /** 对象 → JSONB 字符串 (实体 inv_files 列写入用) */
    public static String toJson(Object value) {
        return OaJsonb.write(value);
    }

    /** payload JSONB → 附件列表 (直出形状; 坏值归空; path 键只在落过盘的项上出现) */
    public static List<Map<String, Object>> parseFiles(String json) {
        List<Object> raw = parseList(json);
        List<Map<String, Object>> out = new ArrayList<>(raw.size());
        for (Object item : raw) {
            if (item instanceof Map<?, ?> map) {
                Map<String, Object> file = new LinkedHashMap<>();
                file.put(ReimConstants.FILE_ID, text(map.get(ReimConstants.FILE_ID)));
                file.put(ReimConstants.FILE_NAME, text(map.get(ReimConstants.FILE_NAME)));
                file.put(ReimConstants.FILE_SIZE, outNum(num(map.get(ReimConstants.FILE_SIZE))));
                file.put(ReimConstants.FILE_TYPE, text(map.get(ReimConstants.FILE_TYPE)));
                Object path = map.get(ReimConstants.FILE_PATH);
                if (path != null) {
                    file.put(ReimConstants.FILE_PATH, text(path));
                }
                out.add(file);
            }
        }
        return out;
    }

    /** 引擎单 ext 折值 (刀3 迁引擎回写建行 + V382 发生日期/费用归属月): feeType = 明细行内
     *  「费用类型」列选项文本折码 (V252 固化的费用归属维度; 无明细/首行无该列 = 回退整单
     *  dictPick 值 —— 存量形状兼容), null = 都没值, FEE_ILLEGAL = 文本不在值域;
     *  projectCode = project 快照的项目编号; occurredOn = 明细首行「发生时间」; attributionMonth
     *  = 顶层 text#2「费用归属月」(未填 = null, 调用方按发生月份兜底)。
     *  快照是发起侧服务端权威重写产物, 键词双源钉在 ReimEngineVocabularyTest。 */
    public record EngineFold(Integer feeType, String projectCode, String occurredOn,
            String attributionMonth) {
    }

    /** 引擎单 ext 折值 (无 ext/形状不识别折 null 档, 调用方兜默认)。费用归属先看明细首行
     *  「费用类型」列 (V252 起整单 dictPick 是报销类型, 值域在 expense_flow_type, 折不出
     *  reim.fee_type)。 */
    public static EngineFold foldEngineCtrls(String ext) {
        if (!OaTexts.hasText(ext)) {
            return new EngineFold(null, null, null, null);
        }
        Map<String, Object> root = OaJsonb.readMap(ext);
        EngineFold ctrls = foldCtrls(root);
        Integer lineFee = firstLinesFeeType(root);
        return new EngineFold(lineFee != null ? lineFee : ctrls.feeType(),
                ctrls.projectCode(), firstLinesDate(root), ctrls.attributionMonth());
    }

    private static EngineFold foldCtrls(Map<String, Object> root) {
        Integer topFee = null;
        String projectCode = null;
        String attributionMonth = null;
        Object ctrls = root.get(ReimConstants.CTRL_KEY_CTRLS);
        if (ctrls instanceof List<?> rows) {
            for (Object item : rows) {
                if (!(item instanceof Map<?, ?> entry)) {
                    continue;
                }
                String dict = ctrlValue(entry, ReimConstants.CTRL_KEY_DICT_PICK);
                if (topFee == null && dict != null) {
                    topFee = feeTypeValue(dict);
                }
                String proj = ctrlValue(entry, ReimConstants.CTRL_KEY_PROJECT);
                if (proj != null) {
                    projectCode = projectCodeOf(proj);
                }
                String period = ctrlValue(entry, ReimConstants.CTRL_KEY_PERIOD);
                if (period != null) {
                    attributionMonth = period;
                }
            }
        }
        return new EngineFold(topFee, projectCode, null, attributionMonth);
    }

    /** 单控件条目取值 (键不符/值非文本/空白 = null) */
    private static String ctrlValue(Map<?, ?> entry, String key) {
        if (!key.equals(entry.get(ReimConstants.CTRL_KEY_K))
                || !(entry.get(ReimConstants.CTRL_KEY_V) instanceof String v)) {
            return null;
        }
        String trimmed = OaTexts.trim(v);
        return OaTexts.hasText(trimmed) ? trimmed : null;
    }

    /** 明细首行「发生时间」列折值 (无明细/无 rows/首行无该列 = null)
     *  shortcut: 多行明细只取首行发生时间并整单归一个月, 需要逐行费用日期/归属月时再拆行级 */
    private static String firstLinesDate(Map<String, Object> ext) {
        Object lines = ext.get(ReimConstants.CTRL_KEY_LINES);
        if (!(lines instanceof List<?> blocks) || blocks.isEmpty()) {
            return null;
        }
        for (Object block : blocks) {
            if (!(block instanceof Map<?, ?> b)
                    || !(b.get(ReimConstants.CTRL_KEY_ROWS) instanceof List<?> rows)
                    || rows.isEmpty()) {
                continue;
            }
            for (Object row : rows) {
                if (row instanceof Map<?, ?> cells
                        && cells.get(ReimConstants.CTRL_KEY_OCCURRED) instanceof String v
                        && OaTexts.hasText(v)) {
                    return OaTexts.trim(v);
                }
            }
        }
        return null;
    }

    /** 明细首行「费用类型」列折码 (无明细/无 rows/首行无该列/文本不在值域 = null) */
    private static Integer firstLinesFeeType(Map<String, Object> ext) {
        Object lines = ext.get(ReimConstants.CTRL_KEY_LINES);
        if (!(lines instanceof List<?> blocks) || blocks.isEmpty()) {
            return null;
        }
        for (Object block : blocks) {
            if (!(block instanceof Map<?, ?> b)
                    || !(b.get(ReimConstants.CTRL_KEY_ROWS) instanceof List<?> rows)
                    || rows.isEmpty()) {
                continue;
            }
            for (Object row : rows) {
                if (row instanceof Map<?, ?> cells
                        && cells.get(ReimConstants.CTRL_KEY_DICT_PICK) instanceof String v) {
                    int code = feeTypeValue(v);
                    return code == FEE_ILLEGAL ? null : code;
                }
            }
        }
        return null;
    }

    /** project 快照 JSON {id,name} → 项目编号 (形状不识别 = null) */
    private static String projectCodeOf(String json) {
        Object id = OaJsonb.readMap(json).get(ReimConstants.CTRL_KEY_ENTITY_ID);
        return id instanceof String s ? s : null;
    }
}
