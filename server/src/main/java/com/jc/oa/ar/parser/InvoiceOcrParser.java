package com.jc.oa.ar.parser;

import com.jc.oa.ar.ArConstants;
import com.jc.oa.ar.ArOcrConstants;
import com.jc.oa.common.base.OaConstants;
import com.jc.oa.common.base.OaTexts;
import com.jc.oa.ocr.parser.OcrDocParser;
import java.math.BigDecimal;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import org.springframework.stereotype.Component;

/**
 * 销项发票识别定义: 票号 / 票面日期 / 购销双方名称与税号 / 票种 / 不含税金额 / 税额 / 价税合计 / 税率。
 * 只回开票登记能装的建议值: 票种归一二选一、金额只收正数数字串 (红冲负数折空)、税率归一五档 (多档/免税折空);
 * 认不出或对不上的一律落空串进 missing, 前端提示校正或手填。实现 ocr 钦定 SPI {@link OcrDocParser},
 * Spring 装配即入 ocr 注册表。
 */
@Component
public class InvoiceOcrParser implements OcrDocParser {

    /** 税率候选五档 (与 ArConstants / 前端 INV_TAX_RATES 同值) */
    private static final Set<String> TAX_RATES = Set.of(
            ArConstants.TAX_13, ArConstants.TAX_9, ArConstants.TAX_6, ArConstants.TAX_3, ArConstants.TAX_1);

    /** 正数数字串形状 (去币符/千分位后) */
    private static final Pattern NUMERIC = Pattern.compile("^\\d+(\\.\\d+)?$");
    /** 带百分号数字段 (可能一票多档) */
    private static final Pattern PERCENT = Pattern.compile("(\\d+(?:\\.\\d+)?)%");
    private static final BigDecimal HUNDRED = BigDecimal.valueOf(100);
    /** 票号/税号标签前缀 (OCR 偶尔把标签一起吐出来) */
    private static final Pattern INVOICE_LABEL = Pattern.compile("^(发票号码|发票号|号码|No\\.?|NO\\.?)[:：]?");
    private static final Pattern TAX_LABEL = Pattern.compile("^(纳税人识别号|统一社会信用代码|税号)[:：]?");
    private static final Pattern INVOICE_NO_OK = Pattern.compile("^[0-9A-Za-z]{4,64}$");
    private static final Pattern TAX_ID_OK = Pattern.compile("^[0-9A-Z]{15,20}$");

    @Override
    public String type() {
        return ArOcrConstants.TYPE_SALES_INVOICE;
    }

    @Override
    public List<String> fieldKeys() {
        return ArOcrConstants.FIELD_KEYS;
    }

    @Override
    public String guide() {
        return ArOcrConstants.PROMPT_SALES_INVOICE;
    }

    @Override
    public Map<String, String> normalize(Map<String, String> raw) {
        Map<String, String> out = new LinkedHashMap<>();
        for (Map.Entry<String, String> entry : raw.entrySet()) {
            out.put(entry.getKey(), clean(entry.getKey(), OaTexts.text(entry.getValue())));
        }
        return out;
    }

    private static String clean(String key, String value) {
        String identity = cleanIdentity(key, value);
        return identity != null ? identity : cleanFinancial(key, value);
    }

    private static String cleanIdentity(String key, String value) {
        return switch (key) {
            case ArOcrConstants.KEY_INVOICE_NO -> cleanInvoiceNo(value);
            case ArOcrConstants.KEY_ISSUED_ON -> cleanIssuedOn(value);
            case ArOcrConstants.KEY_BUYER_TAX_ID, ArOcrConstants.KEY_SELLER_TAX_ID -> cleanTaxId(value);
            case ArOcrConstants.KEY_BUYER_NAME, ArOcrConstants.KEY_SELLER_NAME -> OaTexts.trim(value);
            default -> null;
        };
    }

    private static String cleanFinancial(String key, String value) {
        return switch (key) {
            case ArOcrConstants.KEY_TYPE -> cleanType(value);
            case ArOcrConstants.KEY_AMOUNT_EXCL, ArOcrConstants.KEY_TAX_AMOUNT,
                    ArOcrConstants.KEY_AMOUNT -> cleanAmount(value);
            case ArOcrConstants.KEY_TAX -> cleanTax(value);
            default -> value;
        };
    }

    /** 票号: 去空白/标签后只留 4~64 位字母数字; 认不出折空 */
    private static String cleanInvoiceNo(String raw) {
        String v = INVOICE_LABEL.matcher(OcrDocParser.stripSpace(raw)).replaceFirst("");
        return INVOICE_NO_OK.matcher(v).matches() ? v : OaConstants.EMPTY;
    }

    /** 开票日期: 年/月/日或点/横线分隔转 ISO 日期; 非法折空 */
    private static String cleanIssuedOn(String raw) {
        String iso = OcrDocParser.toDateIso(raw);
        return iso == null ? OaConstants.EMPTY : iso;
    }

    /** 税号: 去空白/标签后转大写, 仅收 15~20 位字母数字 */
    private static String cleanTaxId(String raw) {
        String v = TAX_LABEL.matcher(OcrDocParser.stripSpace(raw)).replaceFirst("").toUpperCase();
        return TAX_ID_OK.matcher(v).matches() ? v : OaConstants.EMPTY;
    }

    /** 票种二选一: 普通发票/普票 → 普票; 专用发票/专票 → 专票; 其他票种 → 空 */
    private static String cleanType(String raw) {
        String v = OcrDocParser.stripSpace(raw);
        if (v.contains("普通发票") || v.contains(ArConstants.INV_TYPE_NORMAL)) {
            return ArConstants.INV_TYPE_NORMAL;
        }
        if (v.contains("专用发票") || v.contains(ArConstants.INV_TYPE_SPECIAL)) {
            return ArConstants.INV_TYPE_SPECIAL;
        }
        return OaConstants.EMPTY;
    }

    /** 三金额 (不含税/税额/价税合计): 去币符/千分位/元后只收正数数字串; 负数 (红冲) 与非法值折空 */
    private static String cleanAmount(String raw) {
        String v = OcrDocParser.stripSpace(raw)
                .replace("¥", OaConstants.EMPTY).replace("￥", OaConstants.EMPTY)
                .replace(",", OaConstants.EMPTY).replace("，", OaConstants.EMPTY)
                .replace("元", OaConstants.EMPTY);
        if (v.isEmpty() || v.startsWith("-") || v.startsWith("−") || v.startsWith("－") || v.contains("负")) {
            return OaConstants.EMPTY;
        }
        if (!NUMERIC.matcher(v).matches() || new BigDecimal(v).signum() <= 0) {
            return OaConstants.EMPTY;
        }
        return v;
    }

    /** 税率: 归一 13/9/6/3/1% 五档之一; 多档/免税/不征税/候选外一律折空 */
    private static String cleanTax(String raw) {
        String v = OcrDocParser.stripSpace(raw).replace('％', '%');
        if (v.isEmpty() || v.contains("免税") || v.contains("不征税")) {
            return OaConstants.EMPTY;
        }
        Set<String> hits = percentHits(v);
        if (!hits.isEmpty()) {
            return hits.size() == 1 ? hits.iterator().next() : OaConstants.EMPTY;
        }
        return normalizeRate(v, false);
    }

    /** 文本里所有百分号数字归一到档位; 任一档位非法即返回空集 (整串按没认出) */
    private static Set<String> percentHits(String text) {
        Set<String> hits = new LinkedHashSet<>();
        Matcher matcher = PERCENT.matcher(text);
        while (matcher.find()) {
            String rate = normalizeRate(matcher.group(1), true);
            if (rate.isEmpty()) {
                return Set.of();
            }
            hits.add(rate);
        }
        return hits;
    }

    /** 数字归一到档位: 已带 % 按百分数直读; 裸小数 <1 按比例放大 (0.06 → 6%); 候选外或非数字 → 空 */
    private static String normalizeRate(String raw, boolean percent) {
        String v = OcrDocParser.stripSpace(raw);
        if (!NUMERIC.matcher(v).matches()) {
            return OaConstants.EMPTY;
        }
        BigDecimal num = new BigDecimal(v);
        if (num.signum() <= 0) {
            return OaConstants.EMPTY;
        }
        BigDecimal pct = !percent && num.compareTo(BigDecimal.ONE) < 0 ? num.multiply(HUNDRED) : num;
        String text = pct.stripTrailingZeros().toPlainString() + ArConstants.PCT_SIGN;
        return TAX_RATES.contains(text) ? text : OaConstants.EMPTY;
    }
}
