package com.jc.oa.project.mapping;

import static com.jc.oa.common.base.OaConstants.EMPTY;
import com.jc.oa.common.base.OaConstants;

import com.jc.oa.project.ProjectConstants;
import com.jc.oa.project.dto.ProjectRangeView;
import com.jc.oa.project.entity.PrjProjectEntity;
import com.jc.oa.project.mapper.PrjCustomerRefMapper;
import com.jc.oa.common.base.handler.OaJsonb;
import java.math.BigDecimal;
import java.util.Arrays;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import com.jc.oa.common.base.OaTime;
import com.jc.oa.common.base.OaMoneyUtils;
import com.jc.oa.common.base.OaTexts;
import static com.jc.oa.common.base.OaTexts.text;

/**
 * 项目域映射单源 (契约 §1): 状态数值↔中文、供应商编号、数值标度、JSONB 解析全在这里,
 * 读服务与写服务共用, 避免 bootstrap 行与写端点返回体形状漂移。
 *
 * <p>数值口径 (契约 §1「数值口径」): 本域抓包数值键是 JSON number (区别 customers 域字符串),
 * 全局 JacksonConfig 的 BigDecimal→String 会破坏形状 → 输出一律先经 {@link #outNum}
 * 转 Integer/Double (Map 承载, 不落 Double 字段 —— ArchUnit §2.6-6 禁 double/float 字段,
 * BigDecimal 只存在于实体内部, 不直接序列化)。null 照抓包 (ap:null=价未定, 不写 0)。</p>
 */
public final class ProjectMapping {

    /** 供应商档案编号口径: "S-" + 4 位零填充 id (跨域约定, 待 D-sup 接线后单源化) */
    /** 价格区间末端 (闭区间时间线的"无限远", 原站样例值) */
    /** 留痕 act 值域与 pricingLogs 分流单源已迁 {@link ProjectLogActionEnum} */

    /** 0试标中 1执行中 2已验收 3已对账 4已开票 5已收款 6已终止 (V10 列注释 ↔ PROJ_FLOW+TERMINATED) */
    private static final String[] STATE_TEXT = {
        ProjectConstants.PRJ_TRIAL, ProjectConstants.PRJ_RUNNING, ProjectConstants.PRJ_ACCEPTED, ProjectConstants.PRJ_RECONCILED, ProjectConstants.PRJ_INVOICED,
        ProjectConstants.PRJ_PAID, ProjectConstants.PRJ_TERMINATED};

    private ProjectMapping() {
    }

    /** 状态数值 → 中文 (值域外兜底试标中) */
    public static String stateText(Integer status) {
        int code = status == null ? 0 : status;
        return STATE_TEXT[Math.clamp(code, 0, STATE_TEXT.length - 1)];
    }

    /** 状态链是否还能推进 (5 已收款为链尾, 6 已终止链外) */
    public static boolean advanceable(Integer status) {
        return status != null && status >= 0 && status <= 4;
    }

    /** 已终止态值 (V10: 6) — 删除前置态 */
    public static final int STATUS_TERMINATED = 6;
    /** 已收款态值 (V10: 5) — 逆流转唯一来源态 */
    public static final int STATUS_PAID = 5;
    /** 执行中态值 (V10: 1) — 逆流转目标态 (月度轮回重新执行) */
    public static final int STATUS_RUNNING = 1;

    /** 是否可逆流转回执行中: 仅「已收款」(5) 可回; 已终止(6) 仍为终态 */
    public static boolean recyclable(Integer status) {
        return status != null && status == STATUS_PAID;
    }

    /** 供应商 id → 档案编号 (parties[].sup / 日报 sup / 催办 target) */
    public static String supNo(Long supplierId) {
        return supplierId == null ? EMPTY : ProjectConstants.SUP_PREFIX + String.format(ProjectConstants.FMT_SUP_CODE, supplierId);
    }

    /** 档案编号 → 供应商 id (写端点入口反解; 编号非法返回 null) */
    public static Long parseSup(String sup) {
        if (sup == null) {
            return null;
        }
        String digits = OaTexts.trim(sup.replace(ProjectConstants.SUP_PREFIX, EMPTY).replace(ProjectConstants.SUP_PLAIN, EMPTY));
        return OaTexts.longOr(digits, null);
    }


    public static String dateTime(LocalDateTime value) {
        return value == null ? EMPTY : OaTime.DATE_TIME.format(value);
    }

    /** 日期 ISO "yyyy-MM-dd" (null → "") */
    public static String date(LocalDate value) {
        return value == null ? EMPTY : value.toString();
    }

    /** 解析 yyyy-MM-dd (非法返回 null, 调用侧抛 PRJ-0004) */
    public static LocalDate parseDate(String value) {
        return OaTime.parseDate(value);
    }

    /** 请求侧数值归一: Number/数字字符串 → BigDecimal; "" / null → null (价未定) */
    public static BigDecimal num(Object value) {
        return OaTexts.num(value);
    }

    /**
     * 输出侧标度: BigDecimal → JSON number。整数值出 Integer (186000 不是 186000.0, 照抓包),
     * 小数出 Double, null 透传 (ap:null 不写 0)。int 越界的大数降级 Double, 不触发全局 Long→String。
     */
    public static Object outNum(BigDecimal value) {
        return value == null ? null : OaTexts.outNum(value);
    }

    /** 单价输出: 十进制字符串 (省略无效尾零, 如 0.0055 / 7), null 透传 (价未定); 禁止经 Double 中转 (ADR 0005) */
    public static Object outPrice(BigDecimal value) {
        return value == null ? null : OaMoneyUtils.decText(value);
    }

    /** 金额类留痕文案: null → "待定" (抓包 @待定), 其余去尾零 (5.00 → 5) */
    public static String apText(BigDecimal value) {
        if (value == null) {
            return ProjectConstants.AMOUNT_PENDING;
        }
        return value.stripTrailingZeros().toPlainString();
    }

    /** 组合串 "type · unit · stage" (环节空落 "-", 抓包文案口径) */
    public static String combo(String type, String unit, String stage) {
        return String.format(ProjectConstants.FMT_COMBO, text(type), text(unit),
                OaTexts.firstNonBlank(stage, ProjectConstants.STAGE_UNSET));
    }

    /** JSONB 字符串 → List (空/白回空表; 坏值抛, OaJsonb 严格口径 Q10, 原 §5-C2 容忍随 Q10 预扫退役) */
    public static List<Object> parseList(String json) {
        return OaJsonb.readAnyList(json);
    }

    /** JSONB 字符串 → Map (heads/people 用; 空/白回空表; 坏值抛同上) */
    public static Map<String, Object> parseMap(String json) {
        return OaJsonb.readMap(json);
    }

    /** 价格区间 JSONB 字符串 → 可编辑列表副本（pricing-save 保区间与 range-save/del 共用） */
    public static List<Map<String, Object>> parseRanges(String json) {
        return new ArrayList<>(OaJsonb.readList(json));
    }

    /**
     * 显示名数组列 (JSONB) → 名单: 坏/空值归 [] 并逐项归一。
     * 口径与前端 projects.ts 的 nameList 一致 (trim + 去空 + 去重保序), 数组为空即「一位都没指定」,
     * 读侧照常出 [] 不出 null —— 老行的回落单值 (pm / biz_owner) 是**前端** nameList 的语义,
     * 后端只保证数组键恒在、恒是数组。
     */
    public static List<String> nameList(String json) {
        return normalizeNames(parseList(json));
    }

    /** 请求侧名单归一 (供 {@link ProjectPersonnel} 复用同一口径) */
    public static List<String> normalizeExternal(List<String> names) {
        return normalizeNames(names);
    }

    /** 库内逗号串名单 (biz_owners 投影) → 名单: trim + 去空 + 去重保序, 恒非 null (空档回空表);
     *  原 customer 域 ownerList 口径照搬 (0924-01 商务负责人池, 人员守卫候选池用) */
    public static List<String> csvNameList(String csv) {
        return normalizeNames(Arrays.asList(text(csv).split(ProjectConstants.SEP_COMMA)));
    }

    /** null → "" 并 trim */
    public static String trimToEmpty(String value) {
        return value == null ? EMPTY : OaTexts.trim(value);
    }

    /** 名单首位单值 (回写 pm / biz_owner 兼容格): 空名单 → ""; 恒由服务端派生, 不认客户端发来的单值 */
    public static String firstName(List<String> names) {
        List<String> list = normalizeNames(names);
        return list.isEmpty() ? EMPTY : list.get(0);
    }

    /** 名单给人看 (留痕值): 「赵一凡、孙晓」; 空名单出「—」 (与前端 projectChanges 的 cmp 同口径) */
    public static String namesText(List<String> names) {
        String joined = String.join(ProjectConstants.SEP_DUNHAO, normalizeNames(names));
        return joined.isEmpty() ? OaConstants.DASH : joined;
    }

    /** 名单归一: trim + 去空 + 去重保序 (入参可是 JSONB 解析出的 List, 非字符串元素按 toString 收) */
    private static List<String> normalizeNames(List<?> names) {
        if (names == null) {
            return List.of();
        }
        List<String> out = new ArrayList<>();
        for (Object item : names) {
            if (item == null) {
                continue;
            }
            String name = OaTexts.trim(item.toString());
            if (!name.isEmpty() && !out.contains(name)) {
                out.add(name);
            }
        }
        return List.copyOf(out);
    }

    /** 行内客户 id 格 (null → 空串) */
    public static String customerCell(PrjProjectEntity p) {
        return p.getCustomerId() == null ? EMPTY : String.valueOf(p.getCustomerId());
    }

    /** 行内客户全称 (客户档缺失 → 空串) */
    public static String customerName(PrjProjectEntity p, Map<Long, PrjCustomerRefMapper.CustomerNameRef> custs) {
        PrjCustomerRefMapper.CustomerNameRef cust = p.getCustomerId() == null ? null : custs.get(p.getCustomerId());
        return cust == null ? EMPTY : OaTexts.text(cust.name());
    }

    /** 行内客户简称 (客户档缺失 → 空串) */
    public static String customerShort(PrjProjectEntity p, Map<Long, PrjCustomerRefMapper.CustomerNameRef> custs) {
        PrjCustomerRefMapper.CustomerNameRef cust = p.getCustomerId() == null ? null : custs.get(p.getCustomerId());
        return cust == null ? EMPTY : OaTexts.text(cust.shortName());
    }

    /** 准确率格 (null → 空串, 数值走 outNum) */
    public static Object accuracyCell(PrjProjectEntity p) {
        return p.getAccuracy() == null ? EMPTY : outNum(p.getAccuracy());
    }

    /** 内部成员数 (null → 0) */
    public static int insiders(PrjProjectEntity p) {
        return p.getInsiderCount() == null ? 0 : p.getInsiderCount();
    }

    /** 创建人显示名 (创建人 null → 空串) */
    public static String createdByCell(PrjProjectEntity p, Map<Long, String> nicks) {
        return p.getCreatedBy() == null ? EMPTY : nicks.getOrDefault(p.getCreatedBy(), EMPTY);
    }

    /** 对象 → JSONB 字符串 (实体 JSONB 列写入用) */

    /** 价格区间 JSONB → 区间视图行 (空/坏值归空表; 单价出十进制字符串) */
    public static List<ProjectRangeView> rangeRows(String ranges) {
        List<ProjectRangeView> out = new ArrayList<>();
        for (Object o : parseList(ranges)) {
            if (!(o instanceof Map<?, ?> m)) {
                continue;
            }
            out.add(new ProjectRangeView(outPrice(num(m.get(ProjectConstants.AP))),
                    outPrice(num(m.get(ProjectConstants.AR))),
                    text(OaTexts.textOrNull(m.get(ProjectConstants.FROM))),
                    text(OaTexts.textOrNull(m.get(ProjectConstants.TO))),
                    text(OaTexts.textOrNull(m.get(ProjectConstants.NOTE)))));
        }
        return out;
    }

    /** 组合行 done = base_done + done_manual (与日报解耦, V297 单源) */
    public static BigDecimal comboDone(BigDecimal baseDone, BigDecimal doneManual) {
        BigDecimal base = baseDone == null ? BigDecimal.ZERO : baseDone;
        BigDecimal manual = doneManual == null ? BigDecimal.ZERO : doneManual;
        return base.add(manual);
    }

    public static String toJson(Object value) {
        return OaJsonb.write(value);
    }
}
