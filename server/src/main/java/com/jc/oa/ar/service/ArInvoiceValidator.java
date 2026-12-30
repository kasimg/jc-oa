package com.jc.oa.ar.service;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import com.jc.oa.ar.ArErrorCode;
import com.jc.oa.ar.dto.ArInvoiceFormInput;
import com.jc.oa.ar.dto.ArInvoiceLaunchRequest;
import com.jc.oa.ar.dto.ArInvoiceUpdateRequest;
import com.jc.oa.ar.entity.FinInvoiceEntity;
import com.jc.oa.ar.mapper.ArRefMapper;
import com.jc.oa.ar.mapper.FinInvoiceMapper;
import com.jc.oa.ar.mapping.ArMapping;
import com.jc.oa.common.base.OaMoneyUtils;
import com.jc.oa.common.base.OaTexts;
import com.jc.oa.common.base.OaTime;
import com.jc.oa.common.trail.dto.TrailFieldChangeInput;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

import static com.jc.oa.common.base.OaTexts.text;
import static com.jc.oa.common.base.OaTexts.trim;

/**
 * 销项发票表单规则闸 (ticket 04): 真实票号/票面日期/开票主体与购销双方、单项目归属所选客户、
 * 票面三金额核对、保存后更正前后值计算与原因必填、原件路径校验与 OCR 原值仅留声明键。
 * 失败抛域码; 服务仅编排与落库。
 */
@Component
@RequiredArgsConstructor
public class ArInvoiceValidator {

    private final ArRefMapper refMapper;
    private final FinInvoiceMapper invoiceMapper;

    /** 按 id 取发票 (缺 → AR-0011) */
    public FinInvoiceEntity requireInvoice(String id) {
        Long invoiceId = OaTexts.longOr(trim(id), null);
        FinInvoiceEntity row = invoiceId == null ? null : invoiceMapper.selectById(invoiceId);
        return ArErrorCode.INVOICE_NOT_FOUND.require(row);
    }

    /** 开票登记校验 (含票号防重复与客户-项目归属) */
    public ArInvoiceFormInput.Launch validateLaunch(ArInvoiceLaunchRequest req) {
        ArInvoiceFormInput.Target target = requireTarget(req.customer(), req.proj());
        String invoiceNo = requireInvoiceNo(req.invoiceNo());
        checkInvoiceNoFree(invoiceNo, null);
        LocalDate issuedOn = requireIssuedOn(req.issuedOn());
        String type = requireType(req.type());
        BigDecimal rate = requireTaxRate(req.tax());
        int deduct = requireDeduct(req.deduct());
        ArInvoiceFieldSupport.Amounts amounts = ArInvoiceFieldSupport.resolveAmounts(req.amount(),
                req.amountExcl(), req.taxAmount(), rate, null, true);
        ArInvoiceFormInput.Fields fields = new ArInvoiceFormInput.Fields(invoiceNo, issuedOn, type, rate, deduct, amounts.gross(),
                amounts.excl(), amounts.tax(), trim(req.buyerName()), trim(req.buyerTaxId()),
                trim(req.sellerName()), trim(req.sellerTaxId()), target);
        return new ArInvoiceFormInput.Launch(fields, ArInvoiceFieldSupport.attachment(req.attachment()),
                ArInvoiceFieldSupport.ocrRaw(req.ocrRaw()), ArInvoiceFieldSupport.confirmed(fields),
                optionalDueOn(req.dueOn()));
    }

    /** 约定回款日 (可选): 空 → null; 非法日期 → AR-0005 */
    private static LocalDate optionalDueOn(String raw) {
        String text = trim(raw);
        if (text.isEmpty()) {
            return null;
        }
        LocalDate value = OaTime.parseDate(text);
        if (value == null) {
            throw ArErrorCode.FORM_INVALID.of();
        }
        return value;
    }

    /** 保存后更正校验: 未提交字段沿用原值; 关键字段变化必填原因; 有关联时禁止改客户/项目 */
    public ArInvoiceFormInput.Update validateUpdate(FinInvoiceEntity existing, ArInvoiceUpdateRequest req,
            boolean hasLinks) {
        ArInvoiceFormInput.Target target = resolveUpdateTarget(existing, req, hasLinks);
        String invoiceNo = resolveInvoiceNo(existing, req);
        LocalDate issuedOn = resolveIssuedOn(existing, req);
        String type = resolveType(existing, req);
        BigDecimal rate = resolveRate(existing, req);
        int deduct = resolveDeduct(existing, req);
        boolean touched = req.amount() != null || req.tax() != null;
        BigDecimal grossRaw = req.amount() != null ? req.amount() : existing.getAmountIncl();
        ArInvoiceFieldSupport.Amounts amounts = ArInvoiceFieldSupport.resolveAmounts(grossRaw,
                req.amountExcl(), req.taxAmount(), rate, existing, touched);
        ArInvoiceFormInput.Fields fields = new ArInvoiceFormInput.Fields(invoiceNo, issuedOn, type, rate, deduct, amounts.gross(),
                amounts.excl(), amounts.tax(), pick(req.buyerName(), existing.getBuyerName()),
                pick(req.buyerTaxId(), existing.getBuyerTaxId()),
                pick(req.sellerName(), existing.getSellerName()),
                pick(req.sellerTaxId(), existing.getSellerTaxId()), target);
        List<TrailFieldChangeInput> changes = changes(existing, fields);
        if (!changes.isEmpty() && !OaTexts.hasText(req.reason())) {
            throw ArErrorCode.CORRECT_REASON_REQUIRED.of();
        }
        return new ArInvoiceFormInput.Update(fields, changes);
    }

    private ArInvoiceFormInput.Target resolveUpdateTarget(FinInvoiceEntity existing, ArInvoiceUpdateRequest req,
            boolean hasLinks) {
        String effCustomer = req.customer() != null ? req.customer() : text(existing.getCustomerId());
        String effProj = req.proj() != null ? req.proj() : existingProjectCode(existing);
        ArInvoiceFormInput.Target target = requireTarget(effCustomer, effProj);
        boolean changed = !Objects.equals(target.customerId(), existing.getCustomerId())
                || !Objects.equals(target.projectId(), existing.getProjectId());
        if (hasLinks && changed) {
            throw ArErrorCode.INVOICE_HAS_LINKS.of();
        }
        return target;
    }

    private String resolveInvoiceNo(FinInvoiceEntity existing, ArInvoiceUpdateRequest req) {
        String invoiceNo = req.invoiceNo() != null ? requireInvoiceNo(req.invoiceNo())
                : requireInvoiceNo(existing.getInvoiceNo());
        if (!invoiceNo.equals(trim(existing.getInvoiceNo()))) {
            checkInvoiceNoFree(invoiceNo, existing.getId());
        }
        return invoiceNo;
    }

    private static LocalDate resolveIssuedOn(FinInvoiceEntity existing, ArInvoiceUpdateRequest req) {
        return req.issuedOn() != null ? requireIssuedOn(req.issuedOn())
                : requireIssuedOn(ArMapping.date(existing.getIssuedOn()));
    }

    private static String resolveType(FinInvoiceEntity existing, ArInvoiceUpdateRequest req) {
        return req.type() != null ? requireType(req.type()) : requireType(existing.getInvoiceType());
    }

    private static BigDecimal resolveRate(FinInvoiceEntity existing, ArInvoiceUpdateRequest req) {
        return req.tax() != null ? requireTaxRate(req.tax())
                : requireTaxRate(ArMapping.taxText(existing.getTaxRate()));
    }

    private static int resolveDeduct(FinInvoiceEntity existing, ArInvoiceUpdateRequest req) {
        return req.deduct() != null ? requireDeduct(req.deduct())
                : requireDeduct(ArMapping.deductText(existing.getDeductType()));
    }

    private static String pick(String incoming, String fallback) {
        return incoming != null ? trim(incoming) : text(fallback);
    }

    // ---------- 字段解析 ----------

    private ArInvoiceFormInput.Target requireTarget(String customer, String proj) {
        ArRefMapper.CustRef cust = requireCustomer(customer);
        String projCode = trim(proj);
        ArRefMapper.PrjRef project = requireProject(projCode);
        if (!cust.cid().equals(project.customerId())) {
            throw ArErrorCode.PROJECT_CUSTOMER_MISMATCH.of();
        }
        return new ArInvoiceFormInput.Target(cust.cid(), text(cust.cname()), project.pid(), text(project.pname()), projCode);
    }

    private ArRefMapper.CustRef requireCustomer(String customer) {
        Long custId = ArMapping.custIdValue(customer);
        ArRefMapper.CustRef cust = custId == null ? null : refMapper.customerById(custId);
        if (cust == null || cust.cid() == null) {
            throw ArErrorCode.FORM_INVALID.of();
        }
        return cust;
    }

    private ArRefMapper.PrjRef requireProject(String projCode) {
        if (projCode.isEmpty()) {
            throw ArErrorCode.FORM_INVALID.of();
        }
        ArRefMapper.PrjRef project = refMapper.byCode(projCode);
        if (project == null || project.pid() == null) {
            throw ArErrorCode.FORM_INVALID.of();
        }
        return project;
    }

    private static String requireInvoiceNo(String raw) {
        String value = trim(raw);
        if (value.isEmpty() || value.length() > 64) {
            throw ArErrorCode.FORM_INVALID.of();
        }
        return value;
    }

    private void checkInvoiceNoFree(String invoiceNo, Long excludeId) {
        LambdaQueryWrapper<FinInvoiceEntity> w = Wrappers.<FinInvoiceEntity>lambdaQuery()
                .eq(FinInvoiceEntity::getDirection, 1).eq(FinInvoiceEntity::getInvoiceNo, invoiceNo);
        if (excludeId != null) {
            w.ne(FinInvoiceEntity::getId, excludeId);
        }
        if (invoiceMapper.selectCount(w) > 0) {
            throw ArErrorCode.INVOICE_DUP.of();
        }
    }

    private static LocalDate requireIssuedOn(String raw) {
        LocalDate value = OaTime.parseDate(trim(raw));
        if (value == null) {
            throw ArErrorCode.FORM_INVALID.of();
        }
        return value;
    }

    private static String requireType(String raw) {
        String type = trim(raw);
        if (!com.jc.oa.ar.ArConstants.INV_TYPE_SPECIAL.equals(type)
                && !com.jc.oa.ar.ArConstants.INV_TYPE_NORMAL.equals(type)) {
            throw ArErrorCode.FORM_INVALID.of();
        }
        return type;
    }

    private static BigDecimal requireTaxRate(String tax) {
        BigDecimal rate = ArMapping.taxRateValue(tax);
        if (rate == null) {
            throw ArErrorCode.FORM_INVALID.of();
        }
        return rate;
    }

    private static int requireDeduct(String deduct) {
        int value = ArMapping.deductValue(trim(deduct));
        if (value == 0) {
            throw ArErrorCode.FORM_INVALID.of();
        }
        return value;
    }

    private String existingProjectCode(FinInvoiceEntity existing) {
        if (existing.getProjectId() == null) {
            return "";
        }
        ArRefMapper.PrjRef project = refMapper.byId(existing.getProjectId());
        return project == null ? "" : text(project.pcode());
    }

    private List<TrailFieldChangeInput> changes(FinInvoiceEntity existing, ArInvoiceFormInput.Fields f) {
        List<TrailFieldChangeInput> out = new ArrayList<>();
        String oldProj = existingProjectCode(existing);
        BigDecimal oldExcl = existing.getAmountExcl() != null ? OaMoneyUtils.cents(existing.getAmountExcl())
                : ArMapping.derivedExcl(existing.getAmountIncl(), existing.getTaxRate());
        BigDecimal oldTax = existing.getTaxAmount() != null ? OaMoneyUtils.cents(existing.getTaxAmount())
                : ArMapping.derivedTax(existing.getAmountIncl(), oldExcl);
        add(out, "invoiceNo", "票号", text(existing.getInvoiceNo()), f.invoiceNo());
        add(out, "issuedOn", "开票日期", ArMapping.date(existing.getIssuedOn()),
                ArMapping.date(f.issuedOn()));
        add(out, "buyerName", "购方名称", trim(existing.getBuyerName()), f.buyerName());
        add(out, "buyerTaxId", "购方税号", trim(existing.getBuyerTaxId()), f.buyerTaxId());
        add(out, "sellerName", "开票主体", trim(existing.getSellerName()), f.sellerName());
        add(out, "sellerTaxId", "销方税号", trim(existing.getSellerTaxId()), f.sellerTaxId());
        add(out, "type", "票种", text(existing.getInvoiceType()), f.type());
        add(out, "tax", "税率", ArMapping.taxText(existing.getTaxRate()), ArMapping.taxText(f.taxRate()));
        add(out, "amount", "价税合计", OaMoneyUtils.moneyText(existing.getAmountIncl()),
                OaMoneyUtils.moneyText(f.amountIncl()));
        add(out, "amountExcl", "不含税金额", OaMoneyUtils.moneyText(oldExcl),
                OaMoneyUtils.moneyText(f.amountExcl()));
        add(out, "taxAmount", "税额", OaMoneyUtils.moneyText(oldTax),
                OaMoneyUtils.moneyText(f.taxAmount()));
        add(out, "deduct", "抵扣方式", ArMapping.deductText(existing.getDeductType()), ArMapping.deductText(f.deduct()));
        add(out, "customer", "客户", text(existing.getCustomerId()), text(f.target().customerId()));
        add(out, "project", "项目", oldProj, f.target().projCode());
        return out;
    }

    private static void add(List<TrailFieldChangeInput> out, String field, String label,
            String before, String after) {
        if (!Objects.equals(before, after)) {
            out.add(TrailFieldChangeInput.of(field, label, before, after));
        }
    }
}
