package com.jc.oa.supplier.mapping;

import static com.jc.oa.common.base.OaConstants.EMPTY;

import com.jc.oa.common.base.OaExpiryUtils;
import com.jc.oa.common.base.handler.OaJsonb;
import com.jc.oa.supplier.dto.SupplierProfileRequest;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Map;
import com.jc.oa.common.base.OaTime;
import com.jc.oa.supplier.SupplierConstants;
import com.jc.oa.common.base.OaConstants;
import com.jc.oa.common.base.OaTexts;
import static com.jc.oa.common.base.OaTexts.text;

/**
 * 供应商域映射单源 (契约 §1): 状态值域、档案编号/门户账号、日期哨兵、占比/税点渲染、
 * 联系人角色、JSONB 解析全在这里, 读服务与写服务共用, 避免形状漂移。
 *
 * <p>数值口径: revShare/taxRate 前端是 "35%"/"6%" 形字符串 → 输出侧拼 %;
 * capital/lastRevenue/people/exp.amount 是 JSON number → 经 {@link #outNum} 出
 * Integer/Double (Map 承载不落 Double 字段, ArchUnit §2.6-6)。null 语义: 可空文本落 "" (A10); NOT NULL 无空值表示的列用哨兵 —— founded_on/person_id_expiry
 * 未填存 1970-01-01 (读侧归一 ""); team_type/vat_rate 空壳占位 1/13 (读侧待完善态归一 "")。</p>
 */
public final class SupplierMapping {

    /** 以万元登记的资料字段单位标注 */
    public static final String WAN_UNIT = "万元";

    /** 档案编号前缀: "S-" + 4 位零填充 sup_supplier.id (与 D-proj parties[].sup 同口径) */
    /** 门户账号前缀: "s" + 4 位零填充供应商 id (mock createInvitedSupplier 的 s00xx) */
    /** NOT NULL 日期列的「未填」哨兵 (founded_on / person_id_expiry) */
    public static final LocalDate EMPTY_DATE = OaExpiryUtils.EMPTY_DATE;
    /** 档案状态值域 → 中文 (V31 列注释: 0 启用 1 停用 2 待供应商完善) */
    private static final String[] STATE_TEXT = {SupplierConstants.STATUS_ENABLED, SupplierConstants.STATUS_DISABLED, SupplierConstants.STATUS_SHELL};
    /** 联系人角色值域 → 中文 (V9 列注释) */
    private static final String[] ROLE_TEXT = {EMPTY, SupplierConstants.ROLE_PRIMARY, SupplierConstants.ROLE_BACKUP, SupplierConstants.ROLE_NORMAL};

    private SupplierMapping() {
    }

    /** 状态数值 → 中文 (值域外兜底启用) */
    public static String stateText(Integer status) {
        int code = status == null ? 0 : status;
        return code >= 0 && code < STATE_TEXT.length ? STATE_TEXT[code] : STATE_TEXT[0];
    }

    /**
     * 供应商材料过期判定单源 (必填与展示统一 B3 定案 5), 与前端 web/src/biz/supplier.ts
     * materialRows 同口径: 任一源到期日早于今天 = 过期拦; null/哨兵 1970-01-01 未维护不拦;
     * 剩余 ≤30 天 (soon) 不拦 —— 未维护 ≠ 过期, 判成过期会锁死一批供应商。个人类型
     * (teamType=2) 无执照恒不拦 (前端 s.type==='个人' 同判)。证件有效期企业取 legal_id_expiry、
     * 个人取 person_id_expiry (2026-10-30 并轨, OaExpiryUtils 按类型二选一)。合同源后端暂无表
     * (S 线待裁决), 调用侧传 null = 不拦, 表落地后消费域投影补查传参, 本判定不动。
     */
    public static boolean materialExpired(Integer teamType, LocalDate licenseExpiry, LocalDate legalIdExpiry,
            LocalDate personIdExpiry, LocalDate creditReportExpiry, LocalDate contractExpiry) {
        return OaExpiryUtils.materialExpired(teamType, licenseExpiry, legalIdExpiry, personIdExpiry,
                creditReportExpiry, contractExpiry);
    }

    /** 供应商 id → 档案编号 (S-00xx 定宽; seq<100 四位, 契约 §1) */
    public static String code(Long id) {
        return id == null ? EMPTY : SupplierConstants.SUP_CODE_PREFIX + String.format(SupplierConstants.FMT_CODE4, id);
    }

    /** 档案编号 → 供应商 id (写端点入口反解; 非法返回 null) */
    public static Long parseCode(String code) {
        return parseTail(code, SupplierConstants.SUP_CODE_PREFIX);
    }

    /** 供应商 id → 门户账号 (s00xx) */
    public static String account(long id) {
        return SupplierConstants.PORTAL_PREFIX + String.format(SupplierConstants.FMT_CODE4, id);
    }

    /** 门户账号 → 供应商 id (登录定位档案; 非法返回 null) */
    public static Long parseAccount(String account) {
        return parseTail(account, SupplierConstants.PORTAL_PREFIX);
    }

    private static Long parseTail(String value, String prefix) {
        if (value == null) {
            return null;
        }
        String digits = OaTexts.trim(value);
        if (!digits.startsWith(prefix)) {
            return null;
        }
        return OaTexts.longOr(digits.substring(prefix.length()), null);
    }


    /**
     * 负责人证件号码列 (person_id_no) 的落值: 提交带了 idNo 就用它 —— 个人类型下这一格是该档的
     * **唯一去重键** (uk_sup_supplier_person_id, 只管 team_type=2); 没带才退回法人证件号镜像
     * (该列 NOT NULL, 企业档的「负责人」即法人, 与本列接线前的行为一致)。
     * 返回 null = 两格都没提供 = 该列不改动。
     */
    public static String personIdNo(SupplierProfileRequest p) {
        if (p.idNo() != null) {
            return text(p.idNo());
        }
        return p.legalIdNo() == null ? null : text(p.legalIdNo());
    }

    public static String dateTime(LocalDateTime value) {
        return value == null ? EMPTY : OaTime.DATE_TIME.format(value);
    }

    /** 日期 ISO; null 或哨兵 1970-01-01 → "" (未填) */
    public static String date(LocalDate value) {
        if (value == null || EMPTY_DATE.equals(value)) {
            return EMPTY;
        }
        return value.toString();
    }

    /** 解析 yyyy-MM-dd; 空串 → null (可空列) 或哨兵 (NOT NULL 列, 调用侧决定); 非法 → null */
    public static LocalDate parseDate(String value) {
        return OaTime.parseDate(value);
    }

    /** 解析 yyyy-MM-dd; 空/非法 → 哨兵 1970-01-01 (NOT NULL 日期列用) */
    public static LocalDate parseDateOrSentinel(String value) {
        LocalDate parsed = parseDate(value);
        return parsed == null ? EMPTY_DATE : parsed;
    }

    /** 团队类型数值 → 中文 (1 企业 2 个人; 其他 → "") */
    public static String typeText(Integer teamType) {
        if (Integer.valueOf(SupplierConstants.TEAM_TYPE_COMPANY).equals(teamType)) {
            return SupplierConstants.TYPE_COMPANY;
        }
        if (Integer.valueOf(SupplierConstants.TEAM_TYPE_PERSONAL).equals(teamType)) {
            return SupplierConstants.TYPE_PERSONAL;
        }
        return EMPTY;
    }

    /** 团队类型中文 → 数值 (空/非法 → null, 调用侧保留原值) */
    public static Integer typeValue(String type) {
        if (SupplierConstants.TYPE_COMPANY.equals(type)) {
            return SupplierConstants.TEAM_TYPE_COMPANY;
        }
        if (SupplierConstants.TYPE_PERSONAL.equals(type)) {
            return SupplierConstants.TEAM_TYPE_PERSONAL;
        }
        return null;
    }

    /** 占比渲染: 35 → "35%" (去尾零); 空壳占位 0 同样出 "0%", 待完善态由读侧归一 "" */
    public static String pctText(BigDecimal pct) {
        if (pct == null) {
            return EMPTY;
        }
        return pct.stripTrailingZeros().toPlainString() + SupplierConstants.PCT_SIGN;
    }

    /** 税点渲染: 6 → "6%" */
    public static String vatText(Integer vatRate) {
        return vatRate == null ? EMPTY : vatRate + SupplierConstants.PCT_SIGN;
    }

    /** 占比解析: "35%" / "35" → 35; 空/非法 → null (写侧落 0) */
    public static BigDecimal parsePct(String value) {
        return num(value == null ? null : OaTexts.trim(value.replace(SupplierConstants.PCT_SIGN, EMPTY)));
    }

    /** 税点解析: "6%" → 6; 空/非法 → null */
    public static Integer parseVat(String value) {
        BigDecimal parsed = parsePct(value);
        return parsed == null ? null : Integer.valueOf(parsed.intValue());
    }

    /** 联系人角色数值 → 中文 (值域外兜底普通) */
    public static String roleText(Integer role) {
        if (role == null || role < 1 || role >= ROLE_TEXT.length) {
            return ROLE_TEXT[3];
        }
        return ROLE_TEXT[role];
    }

    /** 联系人角色中文 → 数值 (主对接人 1 / 备用对接人 2 / 其他 3) */
    public static int roleValue(String role) {
        if (SupplierConstants.ROLE_PRIMARY.equals(role)) {
            return 1;
        }
        if (SupplierConstants.ROLE_BACKUP.equals(role)) {
            return 2;
        }
        return 3;
    }

    /** 请求侧数值归一: Number/数字字符串 → BigDecimal; "" / null → null */
    public static BigDecimal num(Object value) {
        return OaTexts.num(value);
    }

    /** 输出侧标度: BigDecimal → JSON number。整数出 Integer, 小数出 Double, null → 0 (mock 数字键恒 0 兜底) */
    public static Object outNum(BigDecimal value) {
        return OaTexts.outNum(value);
    }

    /** 附件组/文本留痕渲染: 空档 "—" */
    public static String dashIfBlank(String value) {
        return OaTexts.firstNonBlank(value, OaConstants.DASH);
    }

    /** JSONB 字符串 → List (空/白回空表; 坏值抛, OaJsonb 严格口径 Q10) */
    public static List<Object> parseList(String json) {
        return OaJsonb.readAnyList(json);
    }

    /** JSONB 字符串 → Map (空/白回空表; 坏值抛同上) */
    public static Map<String, Object> parseMap(String json) {
        return OaJsonb.readMap(json);
    }

    /** 对象 → JSONB 字符串 (实体 JSONB 列写入用) */
    public static String toJson(Object value) {
        return OaJsonb.write(value);
    }

    /** payload JSONB → 资料快照 record (confirm 回写主档用); 坏值归 null = 上层 CHANGE_SNAPSHOT_BAD 业务信号, 刻意不抛 */
    public static SupplierProfileRequest toProfile(String json) {
        if (!OaTexts.hasText(json)) {
            return null;
        }
        try {
            return OaJsonb.mapper().readValue(json, SupplierProfileRequest.class);
        } catch (Exception e) {
            return null; // swallow-ok: 坏 payload 归 null = 上层 CHANGE_SNAPSHOT_BAD 业务信号, 刻意不抛
        }
    }
}
