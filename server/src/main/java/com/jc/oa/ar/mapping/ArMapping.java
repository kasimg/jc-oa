package com.jc.oa.ar.mapping;

import static com.jc.oa.common.base.OaConstants.EMPTY;

import com.jc.oa.ar.ArConstants;
import com.jc.oa.ar.dto.ArFileView;
import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import com.jc.oa.common.base.OaTime;
import com.jc.oa.common.code.CodeNumbers;
import com.jc.oa.ar.entity.FinInvoiceEntity;
import com.jc.oa.ar.entity.FinReceivableEntity;
import com.jc.oa.ar.mapper.FinInvoiceMapper;
import com.jc.oa.ar.mapper.FinReceivableMapper;
import com.jc.oa.common.base.handler.OaJsonb;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;
import com.jc.oa.common.base.OaTexts;
import static com.jc.oa.common.base.OaTexts.text;

/**
 * AR 域映射单源 (契约 §1): 状态/方向/收款态/抵扣/催收方式值域、税率字面量互转、
 * 单号与发票号生成、日期渲染、数值口径全在这里, 读服务与写服务共用避免形状漂移。
 *
 * <p>数值口径 (ADR 0005): 金额经 {@link #moneyOut} 出两位小数十进制字符串; 附件大小等
 * 非金额计数仍经 {@link #outNum} 出 JSON number (Map 承载不落 Double 字段, ArchUnit §2.6-6)。
 * tax 保留 `6%` 字符串字面量 (契约 §5-B, 不拆数值), DB 侧存小数 0.06。</p>
 */
public final class ArMapping {

    /** 应收状态值域 → 中文 (V16 列注释: 0 整理中 1 已录入 2 已回款) */
    public static final String[] STATE_TEXT = {ArConstants.REC_ORGANIZING, ArConstants.REC_ENTERED, ArConstants.REC_PAID};
    /** 发票方向值域 → 中文 (V16 列注释: 1 销项 2 进项) */
    private static final String[] DIR_TEXT = {EMPTY, ArConstants.INV_OUT, ArConstants.INV_IN};
    /** 收款态值域 → 中文 (V16 列注释: 0 未收款 1 已收款 2 红冲) */
    private static final String[] PAY_TEXT = {ArConstants.PAY_UNPAID, ArConstants.PAY_PAID, ArConstants.PAY_RED_OFF};
    /** 抵扣值域 → 中文 (V16 列注释: 1 全额抵扣 2 不抵扣 3 待认证) */
    private static final String[] DEDUCT_TEXT = {EMPTY, ArConstants.DEDUCT_FULL, ArConstants.DEDUCT_NONE, ArConstants.DEDUCT_PENDING};
    /** 催收方式值域 → 中文 (V16 列注释: 1 电话 2 邮件 3 企微 4 上门; way 文案照前端 mock「企业微信」) */
    private static final String[] METHOD_TEXT = {EMPTY, ArConstants.METHOD_PHONE, ArConstants.METHOD_MAIL, ArConstants.METHOD_WECOM, ArConstants.METHOD_VISIT};
    /** 前端 INV_TAX_RATES 字面量值域 (开票弹窗下拉, 写侧校验) */
    public static final List<String> TAX_RATES = List.of(ArConstants.TAX_13, ArConstants.TAX_9, ArConstants.TAX_6, ArConstants.TAX_3, ArConstants.TAX_1);
    /** 销项发票号前缀 (抓包字面量 `25********NN`; 契约 §5-C2 跨年规则待定) */
    /** 应收单号前缀 AR-yymm-NN (前端 genArId 同款) */

    private ArMapping() {
    }

    // ---------- 值域互转 ----------

    /** 应收状态数值 → 中文 (值域外兜底整理中) */
    public static String stateText(Integer state) {
        int code = state == null ? 0 : state;
        return code >= 0 && code < STATE_TEXT.length ? STATE_TEXT[code] : STATE_TEXT[0];
    }

    /** 发票方向数值 → 中文 (1 销项 2 进项, 未知 → 销项兜底) */
    public static String dirText(Integer direction) {
        int code = direction == null ? 1 : direction;
        return code >= 1 && code < DIR_TEXT.length ? DIR_TEXT[code] : DIR_TEXT[1];
    }

    /** 发票方向中文 → 数值 (空/非法 → 0, 写侧校验拒绝) */
    public static int dirValue(String dir) {
        for (int i = 1; i < DIR_TEXT.length; i++) {
            if (DIR_TEXT[i].equals(dir)) {
                return i;
            }
        }
        return 0;
    }

    /** 收款态数值 → 中文 (0 未收款 1 已收款 2 红冲) */
    public static String payText(Integer payState) {
        int code = payState == null ? 0 : payState;
        return code >= 0 && code < PAY_TEXT.length ? PAY_TEXT[code] : PAY_TEXT[0];
    }

    /** 抵扣数值 → 中文 (1 全额抵扣 2 不抵扣 3 待认证) */
    public static String deductText(Integer deductType) {
        int code = deductType == null ? 1 : deductType;
        return code >= 1 && code < DEDUCT_TEXT.length ? DEDUCT_TEXT[code] : DEDUCT_TEXT[1];
    }

    /** 抵扣中文 → 数值 (空/非法 → 0, 写侧校验拒绝) */
    public static int deductValue(String deduct) {
        for (int i = 1; i < DEDUCT_TEXT.length; i++) {
            if (DEDUCT_TEXT[i].equals(deduct)) {
                return i;
            }
        }
        return 0;
    }

    /** 催收方式中文 → 数值 (空/非法 → 0, 写侧校验拒绝) */
    public static int methodValue(String way) {
        for (int i = 1; i < METHOD_TEXT.length; i++) {
            if (METHOD_TEXT[i].equals(way)) {
                return i;
            }
        }
        return 0;
    }

    /** 催收方式数值 → 中文 (dunLogs[].way) */
    public static String methodText(Integer method) {
        int code = method == null ? 1 : method;
        return code >= 1 && code < METHOD_TEXT.length ? METHOD_TEXT[code] : METHOD_TEXT[1];
    }

    /** 税率字面量 `6%` → 小数 0.06 (写侧; 值域外返回 null 由调用方拒绝) */
    public static BigDecimal taxRateValue(String tax) {
        String raw = tax == null ? EMPTY : OaTexts.trim(tax);
        if (!TAX_RATES.contains(raw) || !raw.endsWith(ArConstants.PCT_SIGN)) {
            return null;
        }
        return new BigDecimal(raw.substring(0, raw.length() - 1))
                .movePointLeft(2);
    }

    /** 税率小数 → 字面量 `6%` (读侧; 0.0600 → 6 → "6%") */
    public static String taxText(BigDecimal rate) {
        if (rate == null) {
            return EMPTY;
        }
        return rate.movePointRight(2).stripTrailingZeros().toPlainString() + ArConstants.PCT_SIGN;
    }

    // ---------- 单号生成 ----------

    /** 应收单号: AR-yymm-NN 月内递增 (前端 genArId 同款; 序号口径见 CodeNumbers) */
    public static String nextArCode(FinReceivableMapper mapper, LocalDate today) {
        String prefix = ArConstants.AR_CODE_PREFIX + OaTime.YYMM.format(today) + ArConstants.SEP_DASH;
        List<String> used = mapper.selectList(Wrappers.<FinReceivableEntity>lambdaQuery()
                .likeRight(FinReceivableEntity::getCode, prefix))
                .stream().map(FinReceivableEntity::getCode).toList();
        return CodeNumbers.next(prefix, 2, used);
    }

    /** 销项发票号: `25********NN` 服务端 max+1 (前端 genInvNo 同款; 进项票不参与) */
    public static String nextInvoiceNo(FinInvoiceMapper mapper) {
        List<String> used = mapper.selectList(Wrappers.<FinInvoiceEntity>lambdaQuery()
                .eq(FinInvoiceEntity::getDirection, 1)
                .likeRight(FinInvoiceEntity::getInvoiceNo, ArConstants.INV_NO_PREFIX))
                .stream().map(FinInvoiceEntity::getInvoiceNo).toList();
        return CodeNumbers.next(ArConstants.INV_NO_PREFIX, 2, used);
    }

    // ---------- 通用渲染 ----------


    /** 时间 → yyyy-MM-dd HH:mm:ss (logs/dunLogs[].at 与附件 at) */
    public static String dateTime(LocalDateTime value) {
        return value == null ? EMPTY : OaTime.DATE_TIME.format(value);
    }

    /** 日期 → yyyy-MM-dd (due/gotAt/date; null → "") */
    public static String date(LocalDate value) {
        return value == null ? EMPTY : value.toString();
    }

    /** ISO 字符串 → LocalDate (空/坏值 → null, 写侧宽容) */
    public static LocalDate dateValue(String value) {
        return OaTime.parseDate(value);
    }

    /** 客户档案 id 字符串 ("101") → Long (坏值 → null, 写侧 AR-0005) */
    public static Long custIdValue(String value) {
        String raw = value == null ? EMPTY : OaTexts.trim(value);
        if (raw.isEmpty()) {
            return null;
        }
        return OaTexts.longOr(raw, null);
    }

    /** 请求侧数值归一: Number/数字字符串 → BigDecimal; "" / null → null */
    public static BigDecimal num(Object value) {
        return OaTexts.num(value);
    }

    /** 输出侧: 金额 → 两位小数十进制字符串 (ADR 0005; null → "0.00") */
    public static String moneyOut(BigDecimal value) {
        return com.jc.oa.common.base.OaMoneyUtils.moneyText(value);
    }

    /** 不含税金额推导: ROUND(价税合计 / (1 + 税率), 2, HALF_UP) (票面未单独填写时使用) */
    public static BigDecimal derivedExcl(BigDecimal amountIncl, BigDecimal taxRate) {
        BigDecimal divisor = BigDecimal.ONE.add(OaTexts.nvl(taxRate));
        BigDecimal raw = OaTexts.nvl(amountIncl).divide(divisor, 2, java.math.RoundingMode.HALF_UP);
        return com.jc.oa.common.base.OaMoneyUtils.cents(raw);
    }

    /** 税额推导: 价税合计 - 不含税金额 */
    public static BigDecimal derivedTax(BigDecimal amountIncl, BigDecimal amountExcl) {
        return com.jc.oa.common.base.OaMoneyUtils.cents(
                OaTexts.nvl(amountIncl).subtract(OaTexts.nvl(amountExcl)));
    }

    /** 销项发票不含税金额文本 (V357 后为人工确认列; 存量空值按税率推导) */
    public static String amountExclText(FinInvoiceEntity inv) {
        BigDecimal value = inv.getAmountExcl() != null ? inv.getAmountExcl()
                : derivedExcl(inv.getAmountIncl(), inv.getTaxRate());
        return moneyOut(value);
    }

    /** 销项发票税额文本 (V357 后为人工确认列; 存量空值按不含税金额推导) */
    public static String taxAmountText(FinInvoiceEntity inv) {
        BigDecimal value = inv.getTaxAmount() != null ? inv.getTaxAmount()
                : derivedTax(inv.getAmountIncl(), inv.getAmountExcl() != null ? inv.getAmountExcl()
                        : derivedExcl(inv.getAmountIncl(), inv.getTaxRate()));
        return moneyOut(value);
    }

    /** 销项发票关联状态 (进项不适用返回空串) */
    public static String linkStatus(Integer direction, int linkCount) {
        if (!Integer.valueOf(1).equals(direction)) {
            return EMPTY;
        }
        return linkCount > 0 ? ArConstants.LINK_STATUS_LINKED : ArConstants.LINK_STATUS_PENDING;
    }

    /** 输出侧标度: BigDecimal → JSON number (仅附件大小等非金额计数; 金额一律走字符串出口) */
    public static Object outNum(BigDecimal value) {
        return OaTexts.outNum(value);
    }

    /** 附件条目 [{id,name,size,at,path}] (upload-settle 写侧; 形状照前端 ArFile, path 空串 = 无实体件) */
    public static ArFileView file(String id, String name, BigDecimal size, String at,
            String path) {
        return new ArFileView(id, text(name), outNum(size), text(at), text(path));
    }

    /** 附件列表解析 (空/白回空表; 宽容非 Map 项; 坏值抛, OaJsonb 严格口径 Q10) */
    public static List<Object> parseFiles(String json) {
        return OaJsonb.readAnyList(json);
    }

    /** 对象 → JSONB 字符串 (sys_field_data.data 写入用) */
    public static String toJson(Object value) {
        return OaJsonb.write(value);
    }
}
