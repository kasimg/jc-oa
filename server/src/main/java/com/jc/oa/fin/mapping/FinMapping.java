package com.jc.oa.fin.mapping;

import static com.jc.oa.common.base.OaConstants.EMPTY;

import com.jc.oa.common.permission.PermissionConstants;
import com.jc.oa.fin.FinConstants;
import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.jc.oa.common.base.handler.OaJsonb;
import com.fasterxml.jackson.databind.ser.impl.SimpleBeanPropertyFilter;
import com.fasterxml.jackson.databind.ser.impl.SimpleFilterProvider;
import com.jc.oa.fin.dto.AcctReadView;
import com.jc.oa.fin.entity.AcctMapEntity;
import com.jc.oa.fin.entity.AcctSubjectEntity;
import java.math.BigDecimal;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import com.jc.oa.common.base.OaTexts;
import static com.jc.oa.common.base.OaTexts.text;

/**
 * fin 域映射单源 (契约 §1): source/dir/批次状态值域中文互转、BA-/BF-/PR- 编码格式化与反解、
 * 载体 JSON 解析、数值口径全在这里, 读服务与写服务共用避免形状漂移。
 *
 * <p>数值口径: amount 前端是 JSON number → 经 {@link #outNum} 出 Integer/Double
 * (Map 承载不落 Double 字段, ArchUnit §2.6-6)。source 值域 1结算/2报销/3补认/4系统拆分
 * (V19 列注释) + 5工资代付 (本仓扩展, 契约 §5-B); 4 系统拆分读侧并入「补认」展示。</p>
 */
public final class FinMapping {

    /** 导入批次「行数」载体 biz_object (sys_field_data; 本仓导入不解析文件内容, 行数是前端展示值 → 契约 §5-B) */
    public static final String BATCH_CARRIER = FinConstants.BATCH_CARRIER;

    /** cost.source 值域 → 前端 CostSource 中文 (0/未知兜底补认) */
    private static final String[] SOURCE_TEXT = {FinConstants.MAKEUP, FinConstants.SOURCE_SETTLE,
            FinConstants.SOURCE_REIM, FinConstants.MAKEUP, FinConstants.MAKEUP, FinConstants.SOURCE_SALARY};

    /** bank_flow.direction 值域 → 中文 (V19 列注释: 1 支出 2 收入) */
    private static final String[] DIR_TEXT = {FinConstants.DIR_OUT, FinConstants.DIR_OUT, FinConstants.DIR_IN};

    /** bank_pull_batch.state 值域 → 前端 state 中文 (V19: 0 待确认 1 已落表 2 已作废) */
    private static final String[] BATCH_STATE = {FinConstants.BATCH_PENDING, FinConstants.BATCH_POSTED, FinConstants.BATCH_EXCLUDED};

    /** co_account.kind 值域 ↔ 前端中文 (V18 ck_co_account_kind: 1 普通账户 2 还款账户,) */
    private static final String[] KIND_TEXT = {FinConstants.NORMAL_ACCOUNT, FinConstants.NORMAL_ACCOUNT,
            FinConstants.REPAY_ACCOUNT};

    /** 桥 mapper: 注册「全放行」filter 吃掉出参 record 的 @JsonFilter —— toMap 只做同形转换,
     */
    private static final ObjectMapper JSON = new ObjectMapper().setFilterProvider(
            new SimpleFilterProvider().setFailOnUnknownId(false)
                    .addFilter(PermissionConstants.FILTER_ID, SimpleBeanPropertyFilter.serializeAll()));

    private FinMapping() {
    }

    /** cost.source 数值 → 中文 (null/值域外兜底「补认」) */
    public static String sourceText(Integer source) {
        int code = source == null ? 3 : source;
        return code >= 0 && code < SOURCE_TEXT.length ? SOURCE_TEXT[code] : SOURCE_TEXT[3];
    }

    /** bank_flow.direction 数值 → 中文 (null/未知兜底「支出」) */
    public static String dirText(Integer direction) {
        int code = direction == null ? 1 : direction;
        return code >= 0 && code < DIR_TEXT.length ? DIR_TEXT[code] : DIR_TEXT[1];
    }

    /** 账户行 id → 前端 `BA-01` 形态 */
    public static String accountCode(long id) {
        return String.format(FinConstants.FMT_ACCOUNT_CODE, id);
    }

    /** 流水行 id → 前端 `BF-015` 形态 (三位, 与 mock 存量编号同宽) */
    public static String flowCode(long id) {
        return String.format(FinConstants.FMT_FLOW_CODE, id);
    }

    /** 解析规则行 id → 前端 `PR-01` 形态 (两位, 与 mock 存量编号同宽) */
    public static String ruleCode(long id) {
        return String.format(FinConstants.FMT_RULE_CODE, id);
    }

    /** bank_pull_batch.state 数值 → 前端值域中文 (V19 注释 2 作「已作废」, 前端叫「已剔除」) */
    public static String batchState(Integer state) {
        int code = state == null ? 0 : state;
        return code >= 0 && code < BATCH_STATE.length ? BATCH_STATE[code] : BATCH_STATE[0];
    }

    /** co_account.kind 数值 → 前端中文 (null/值域外兜底「普通账户」; 反向 kindOf 见 CoAcctWriteService) */
    public static String kindText(Integer kind) {
        int code = kind == null ? 1 : kind;
        return code >= 0 && code < KIND_TEXT.length ? KIND_TEXT[code] : KIND_TEXT[1];
    }

    /** 前端账户类型中文 → co_account.kind 数值 (值域外 → null, 调用方折 COA-0007) */
    public static Integer kindOf(String text) {
        if (FinConstants.REPAY_ACCOUNT.equals(text)) {
            return 2;
        }
        return FinConstants.NORMAL_ACCOUNT.equals(text) ? 1 : null;
    }

    /** 前端行编号 (BA-01 / BF-015 / PR-01) 尾段数字 → 主键; 非数字/缺段 → null (调用方折业务码) */
    public static Long idOfCode(String code) {
        if (code == null) {
            return null;
        }
        String digits = OaTexts.trim(code).replaceAll(FinConstants.RE_STRIP_HEAD, EMPTY);
        return OaTexts.longOr(digits, null);
    }


    // ---------- 会计科目读视图 ----------

    /** 科目行 → 前端 subjects[] 元素 (aux 斜杠串拆数组) */
    public static AcctReadView.SubjectLine subjectLine(AcctSubjectEntity r, boolean leaf) {
        return new AcctReadView.SubjectLine(r.getCode(), text(r.getName()), text(r.getCat()),
                text(r.getDir()), leaf,
                !OaTexts.hasText(r.getAux())
                        ? List.of() : List.of(r.getAux().split(FinConstants.SEP_PATH)),
                text(r.getNote()));
    }

    /** 细目映射行 → expMaps[] 元素 (warn 由前端种子快照合并, 本键不出) */
    public static AcctReadView.ExpMapLine expMapLine(AcctMapEntity m) {
        return new AcctReadView.ExpMapLine(m.getNode(), text(m.getDebit()),
                m.getCredit() == null ? null : text(m.getCredit()),
                m.getNote() == null ? null : text(m.getNote()));
    }


    /** 输出侧标度: BigDecimal → JSON number。整数出 Integer, 小数出 Double, null → 0 */
    public static Object outNum(BigDecimal value) {
        return OaTexts.outNum(value);
    }

    /** 载体数值键收敛: Number → Integer/Double (JSON 已是 number), 缺键/坏值 → 0 */
    public static Object numOf(Object value) {
        if (value instanceof Number number) {
            return outNum(new BigDecimal(number.toString()));
        }
        return 0;
    }

    /** 出参 record → 老 LinkedHashMap 形状 (bootstrap 批量链同形桥; 键序 = record 组件声明序) */
    public static Map<String, Object> toMap(Object view) {
        return JSON.convertValue(view, new TypeReference<LinkedHashMap<String, Object>>() {
        });
    }

    /** 载体 JSONB 文本 → Map (空/白回空表; 坏值抛, OaJsonb 严格口径 Q10) */
    public static Map<String, Object> parseMap(String json) {
        return OaJsonb.readMap(json);
    }

    /** 载体 alloc JSONB 文本 → List ([{projectId,projectName,amount}]; 坏值抛同上) */
    public static List<Object> parseList(String json) {
        return OaJsonb.readAnyList(json);
    }

    /** 对象 → JSONB 文本 (写侧): JSONB 内须保 JSON number, 不用 Spring 全局 mapper (Long/BigDecimal 串化) */
    public static String writeJson(Object value) {
        return OaJsonb.write(value);
    }
}
