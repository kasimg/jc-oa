package com.jc.oa.customer.factory;

import com.jc.oa.customer.CustomerConstants;
import static com.jc.oa.common.base.OaTexts.trim;

import com.fasterxml.jackson.databind.JsonNode;
import com.jc.oa.common.base.handler.OaJsonb;
import com.jc.oa.customer.CustomerErrorCode;
import com.jc.oa.customer.dto.ContractSaveRequest;
import com.jc.oa.customer.dto.CustomerContactView;
import com.jc.oa.customer.dto.CustomerInvoiceView;
import com.jc.oa.customer.dto.CustomerView;
import com.jc.oa.customer.entity.CusCustomerContactEntity;
import com.jc.oa.customer.entity.CusContractEntity;
import com.jc.oa.customer.entity.CusCustomerEntity;
import com.jc.oa.customer.entity.CusCustomerInvoiceEntity;
import com.jc.oa.customer.mapper.CusCustomerMapper;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.format.DateTimeParseException;
import java.util.ArrayList;
import java.util.List;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;
import com.jc.oa.common.base.OaTexts;
import static com.jc.oa.common.base.OaTexts.hasText;
import com.jc.oa.customer.mapping.CustomerMapping;

/**
 * 客户域实体初始化出口 : 合同实体 / 开票子表实体的「造行」单点。
 * 编号查重与留痕编排留写服务; 客户档存在性 (CUS-0002) 随造行走 DB 查重, 照 SettleFactory
 * 注入 mapper 先例。合同视图装配在 {@link CustomerMapping#contract} (查询映射, 与造行分族)。
 */
@Component
@RequiredArgsConstructor
public class CustomerFactory {

    /** kind 留空时的缺省值 (与 V21 列 DEFAULT 一致) */
    private static final String DEFAULT_KIND = CustomerConstants.DEFAULT_KIND;

    /** 税率缺省 (前端表单恒带 6; 留空按 0 收, 免税场景) */
    private static final BigDecimal DEFAULT_TAX_RATE = BigDecimal.ZERO;

    private final CusCustomerMapper customerMapper;

    /**
     * 合同实体 (前端键 → DB 列)。可空文本一律 ""、可空日期一律 null (进 SET 靠列上 ALWAYS);
     * 客户 id 必须指向未删客户档, 否则 CUS-0002 (V21 customer_id NOT NULL 无 FK, 服务端兜)。
     */
    public CusContractEntity contract(ContractSaveRequest req) {
        CusContractEntity entity = new CusContractEntity();
        entity.setNo(trim(req.no()));
        entity.setName(trim(req.name()));
        entity.setKind(hasText(req.kind()) ? trim(req.kind()) : DEFAULT_KIND);
        entity.setAmount(amount(req.amount()));
        entity.setTaxRate(taxRate(req.taxRate()));
        entity.setCustomerId(customerId(req.customer()));
        entity.setSignedOn(date(req.signedOn()));
        entity.setFromDate(date(req.from()));
        entity.setToDate(date(req.to()));
        entity.setEndedOn(date(req.endedOn()));
        entity.setOwner(trim(req.owner()));
        entity.setNote(trim(req.note()));
        entity.setEndedWhy(trim(req.endedWhy()));
        entity.setTerms(jsonArray(req.terms(), CustomerConstants.LABEL_TERMS));
        entity.setFiles(jsonArray(req.files(), CustomerConstants.LABEL_FILES));
        entity.setProjectIds(projectIds(req.projectIds()));
        return entity;
    }

    /** 对接人子表行 → 实体 (V295; 客户对接人刀写路径造行单点) */
    public CusCustomerContactEntity contact(long customerId, String name) {
        CusCustomerContactEntity e = new CusCustomerContactEntity();
        e.setCustomerId(customerId);
        e.setName(trim(name));
        return e;
    }

    /** 开票子表行 → 实体 (全空行已由调用方按 BR-CUS-3 过滤) */
    public CusCustomerInvoiceEntity invoice(long customerId, CustomerInvoiceView r) {
        CusCustomerInvoiceEntity e = new CusCustomerInvoiceEntity();
        e.setCustomerId(customerId);
        e.setTitle(trim(r.title()));
        e.setTaxNo(trim(r.taxNo()));
        e.setPhone(trim(r.tel()));
        e.setBankName(trim(r.bank()));
        e.setBankAccount(trim(r.acct()));
        e.setAddress(trim(r.addr()));
        e.setMailAddress(trim(r.mail()));
        return e;
    }

    /** 主档 → 抓包行 (读/写两轨共用形状; 行装配归 factory; projects/ar 派生键 2026-11-07 Q13 删除) */
    public static CustomerView toRow(CusCustomerEntity c, List<CustomerContactView> contacts,
            List<CustomerInvoiceView> invoices) {
        return toRow(c, contacts, invoices, false);
    }

    /** 带删除审批在途状态的读行装配 (V327) */
    public static CustomerView toRow(CusCustomerEntity c, List<CustomerContactView> contacts,
            List<CustomerInvoiceView> invoices, boolean deletePending) {
        return new CustomerView(
                String.valueOf(c.getId()),
                OaTexts.text(c.getCode()),
                OaTexts.text(c.getName()),
                // 简称保真下发 (2026-11-07 翻案 R5 落地, 总板 280): 空就是空, 不再装配期回退全称 ——
                // 回退值会给 pm「简称可见」档泄漏真名; 显示层回退由前端按本账号可见的名称格自补
                OaTexts.text(c.getShortName()),
                OaTexts.text(c.getIndustry()),
                // bizOwners 读侧 split 成数组 (0924-01 /); bizOwner 是库里那格兼容单值,
                // 两者各读各的列, 不做「数组空则回落单值」的二次加工 —— 那层兜底在前端 nameList。
                CustomerMapping.ownerList(c.getBizOwners()),
                OaTexts.text(c.getBizOwner()),
                OaTexts.text(c.getContactName()),
                OaTexts.text(c.getContactPhone()),
                contacts,
                CustomerMapping.statusText(c.getStatus()),
                OaTexts.text(c.getRemark()),
                CustomerMapping.dateTime(c.getCreatedAt()),
                invoices, deletePending);
    }

    /** 客户 id: 必须是数字且指向未删客户档, 否则 CUS-0002 */
    private Long customerId(String raw) {
        long id;
        try {
            id = Long.parseLong(trim(raw));
        } catch (NumberFormatException e) {
            throw CustomerErrorCode.NOT_FOUND.of();
        }
        if (customerMapper.selectById(id) == null) {
            throw CustomerErrorCode.NOT_FOUND.of();
        }
        return id;
    }

    /** 合同额: V21 ck_cus_contract_amount 定死 > 0, 前端金额留空折成的 "0" 在此被挡回 */
    private static BigDecimal amount(String raw) {
        BigDecimal value = decimal(raw, null, CustomerConstants.LABEL_CONTRACT_AMOUNT);
        if (value == null || value.signum() <= 0) {
            throw CustomerErrorCode.CONTRACT_AMOUNT_INVALID.of();
        }
        return value;
    }

    /** 税率: 留空折 0 (免税), 有值须 0~100 (百分数存法; V224 ck_cus_contract_tax_rate 同闸) */
    private static BigDecimal taxRate(String raw) {
        BigDecimal value = decimal(raw, DEFAULT_TAX_RATE, CustomerConstants.LABEL_TAX_RATE);
        if (value.signum() < 0 || value.compareTo(CustomerConstants.TAX_RATE_MAX) > 0) {
            throw CustomerErrorCode.CONTRACT_TAX_RATE_RANGE.of();
        }
        return value;
    }

    private static BigDecimal decimal(String raw, BigDecimal fallback, String label) {
        if (!hasText(raw)) {
            return fallback;
        }
        try {
            return new BigDecimal(trim(raw));
        } catch (NumberFormatException e) {
            throw CustomerErrorCode.CONTRACT_FIELD_NUM.of(label);
        }
    }

    /** 日期: 空串 = 未填 (null), 非 YYYY-MM-DD → CUS-0007 */
    private static LocalDate date(String raw) {
        if (!hasText(raw)) {
            return null;
        }
        try {
            return LocalDate.parse(trim(raw));
        } catch (DateTimeParseException e) {
            throw CustomerErrorCode.CONTRACT_DATE_INVALID.of();
        }
    }

    /** JSONB 原文直透: null → [], 非数组拒收 (读侧对非数组退化成 [], 前端 v-for 才不炸) */
    private String jsonArray(JsonNode node, String label) {
        if (node == null || node.isNull()) {
            return CustomerConstants.JSON_EMPTY;
        }
        if (!node.isArray()) {
            throw CustomerErrorCode.CONTRACT_FIELD_LIST.of(label);
        }
        return OaJsonb.write(node);
    }

    /** 项目编号数组: 空白项直接丢弃, 其余原样存 (与读侧 parseList 同串) */
    private String projectIds(List<String> ids) {
        List<String> kept = new ArrayList<>();
        if (ids != null) {
            for (String id : ids) {
                if (hasText(id)) {
                    kept.add(trim(id));
                }
            }
        }
        return OaJsonb.write(kept);
    }

}
