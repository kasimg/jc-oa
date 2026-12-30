package com.jc.oa.customer.mapping;

import static com.jc.oa.common.base.OaConstants.EMPTY;

import com.jc.oa.common.base.OaTime;
import com.jc.oa.common.base.handler.OaJsonb;
import com.jc.oa.customer.CustomerConstants;
import com.jc.oa.customer.CustomerErrorCode;
import com.jc.oa.customer.dto.ContractFileView;
import com.jc.oa.customer.dto.ContractTermView;
import com.jc.oa.customer.dto.ContractView;
import com.jc.oa.customer.dto.CustomerInvoiceView;
import com.jc.oa.customer.entity.CusContractEntity;
import com.jc.oa.customer.entity.CusCustomerInvoiceEntity;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;
import static com.jc.oa.common.base.OaTexts.text;
import static com.jc.oa.common.base.OaTexts.trim;
import static com.jc.oa.common.base.OaTexts.hasText;
import com.jc.oa.common.base.OaTexts;
import java.util.Arrays;

/**
 * 客户域读映射单源 (契约 §1): DB 列 ↔ 抓包行键的口径全部集中在这里,
 * 读服务与写服务共用, 避免「bootstrap 行」与「写端点返回体」两处形状漂移。
 *
 * <p>三条硬口径:
 * ① 可空文本一律归一为 "" (抓包恒字符串);
 * ② 状态 SMALLINT 0/1 ↔ "启用"/"停用";
 * ③ 时间按全局约定 "yyyy-MM-dd HH:mm:ss", 日期按 ISO "yyyy-MM-dd" (null → "")。</p>
 */
public final class CustomerMapping {

    /** 0 启用 1 停用 (V8 列注释) */
    public static final int STATUS_ON = 0;
    public static final int STATUS_OFF = 1;
    /** 客户状态词 (启用/停用; 单源 CustomerConstants) */
    public static final String TEXT_ON = CustomerConstants.STATUS_ON;
    public static final String TEXT_OFF = CustomerConstants.STATUS_OFF;


    private CustomerMapping() {
    }



    public static String dateTime(LocalDateTime value) {
        return value == null ? EMPTY : OaTime.DATE_TIME.format(value);
    }

    /** 日期按 ISO "yyyy-MM-dd" (null → "") */
    public static String date(LocalDate value) {
        return value == null ? EMPTY : value.toString();
    }

    /**
     * 金额 → 全局字符串口径 (契约 §1): null / 0 一律 "0", 其余去尾零。
     * 抓包是 amount: 500000 / taxRate: 6 (number), DB 是 NUMERIC(16,2) → 不去尾零会多出 ".00"。
     */
    public static String amountText(BigDecimal value) {
        if (value == null || value.signum() == 0) {
            return CustomerConstants.NUM_ZERO;
        }
        return value.stripTrailingZeros().toPlainString();
    }

    /** 状态码 → 字面量 (null 兜底启用) */
    public static String statusText(Integer code) {
        return code != null && code == STATUS_OFF ? TEXT_OFF : TEXT_ON;
    }

    /** 字面量 → 状态码, 值域外按参数校验失败处理 (§2 校验语义) */
    public static int statusCode(String status) {
        if (TEXT_ON.equals(status)) {
            return STATUS_ON;
        }
        if (TEXT_OFF.equals(status)) {
            return STATUS_OFF;
        }
        throw CustomerErrorCode.STATUS_INVALID.of();
    }

    /**
     * 库内逗号串 → 商务负责人名单 (0924-01 /)。恒返回非 null (空档给空表),
     * CustomerView 直出 (FA2 面 6 撤 Map 桥) 与 Jackson 序列化才可能在「一位都没选」上也逐字节一致。
     */
    public static List<String> ownerList(String csv) {
        return normalizeOwners(Arrays.asList(text(csv).split(CustomerConstants.SEP_COMMA)));
    }

    /** 商务负责人名单 → 库内逗号串 (口径同 ownerList; null/空表 → "") */
    public static String joinOwners(List<String> owners) {
        return String.join(CustomerConstants.SEP_COMMA, normalizeOwners(owners));
    }

    /** 首位单值 (喂老读者的兼容格): 名单为空 → ""; 恒由服务端派生, 不认客户端发来的 bizOwner */
    public static String firstOwner(List<String> owners) {
        List<String> list = normalizeOwners(owners);
        return list.isEmpty() ? EMPTY : list.get(0);
    }

    /** 名单归一: trim + 去空 + 去重保序 —— 与前端 customers.ts 的 nameList 同口径 */
    private static List<String> normalizeOwners(List<String> owners) {
        if (owners == null) {
            return List.of();
        }
        return owners.stream()
                .map(OaTexts::trim)
                .filter(OaTexts::hasText)
                .distinct()
                .toList();
    }

    /** 开票子表行 → 抓包 invoices 元素 */
    public static CustomerInvoiceView invoiceRow(CusCustomerInvoiceEntity e) {
        return new CustomerInvoiceView(text(e.getTitle()), text(e.getTaxNo()), text(e.getPhone()),
                text(e.getBankName()), text(e.getBankAccount()), text(e.getAddress()), text(e.getMailAddress()));
    }

    /** 合同行 → 前端 contracts[] 元素 (by = 创建人昵称; 跨表反查由 QueryService 查好传入, 装配保持纯函数) */
    public static ContractView contract(CusContractEntity c, String by) {
        return new ContractView(
                String.valueOf(c.getId()),
                text(c.getNo()),
                text(c.getName()),
                text(c.getKind()),
                amountText(c.getAmount()),
                amountText(c.getTaxRate()),
                date(c.getFromDate()),
                date(c.getToDate()),
                date(c.getSignedOn()),
                text(c.getOwner()),
                c.getCustomerId() == null ? EMPTY : String.valueOf(c.getCustomerId()),
                text(c.getNote()),
                terms(c.getTerms()),
                files(c.getFiles()),
                projectIds(c.getProjectIds()),
                date(c.getEndedOn()),
                text(c.getEndedWhy()),
                dateTime(c.getCreatedAt()),
                text(by));
    }

    /** 收款节点 JSONB → 具名行集 (PR4 补刀: 直透改白名单); 空/白回空表, 坏值抛 (OaJsonb 严格口径, Q10) */
    public static List<ContractTermView> terms(String raw) {
        return OaJsonb.readList(raw, ContractTermView.class).stream()
                .map(ContractTermView::compact).toList();
    }

    /** 附件 JSONB → 具名行集 (同 terms 口径) */
    public static List<ContractFileView> files(String raw) {
        return OaJsonb.readList(raw, ContractFileView.class).stream()
                .map(ContractFileView::compact).toList();
    }

    /** 关联项目 id JSONB → List */
    public static List<String> projectIds(String raw) {
        return OaJsonb.readStrList(raw);
    }


    /** 开票行是否填了任一项 (BR-CUS-3: 全空行不落库) */
    public static boolean filled(CustomerInvoiceView r) {
        return hasText(r.title()) || hasText(r.taxNo()) || hasText(r.tel()) || hasText(r.bank())
                || hasText(r.acct()) || hasText(r.addr()) || hasText(r.mail());
    }

    /**
     * 两张开票行是否完全一致 (先 trim 再比, null 与 "" 等价)。
     * 用于「成组校验只复查被改动的行」—— 与前端 CustomerDrawer 的 origInvoices 快照同口径 (契约 §2)。
     */
    public static boolean sameInvoice(CustomerInvoiceView a, CustomerInvoiceView b) {
        return invoiceFields(a).equals(invoiceFields(b));
    }

    /** 开票行 7 个字段, 顺序固定 (整单比对唯一口径) */
    private static List<String> invoiceFields(CustomerInvoiceView r) {
        return List.of(nonNullTrim(r.title()), nonNullTrim(r.taxNo()), nonNullTrim(r.tel()),
                nonNullTrim(r.bank()), nonNullTrim(r.acct()), nonNullTrim(r.addr()), nonNullTrim(r.mail()));
    }

    private static String nonNullTrim(String value) {
        String trimmed = trim(value);
        return trimmed == null ? EMPTY : trimmed;
    }
}
