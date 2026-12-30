package com.jc.oa.supplier.service;

import com.jc.oa.common.base.OaTime;
import com.jc.oa.common.base.OaConstants;
import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import com.baomidou.mybatisplus.core.conditions.update.LambdaUpdateWrapper;
import com.jc.oa.supplier.SupplierConstants;
import com.jc.oa.supplier.SupplierErrorCode;
import com.jc.oa.supplier.dto.SupplierProfileRequest;
import com.jc.oa.supplier.entity.SupContactEntity;
import com.jc.oa.supplier.entity.SupExtDataEntity;
import com.jc.oa.supplier.entity.SupFileEntity;
import com.jc.oa.supplier.entity.SupSupplierEntity;
import com.jc.oa.supplier.mapper.SupContactMapper;
import com.jc.oa.supplier.mapper.SupExtDataMapper;
import com.jc.oa.supplier.mapper.SupFileMapper;
import com.jc.oa.supplier.mapper.SupSupplierMapper;
import java.math.BigDecimal;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;
import static com.jc.oa.common.base.OaTexts.trim;
import static com.jc.oa.common.base.OaTexts.hasText;
import com.jc.oa.supplier.mapping.SupplierMapping;
import com.jc.oa.supplier.factory.SupplierFactory;
import com.jc.oa.common.base.OaTexts;

/**
 * 供应商写原语 (save / change-review confirm / 门户激活共用):
 * 主档标量整行覆盖、contacts/accounts/files 逻辑删或对账重写、sys_field_data 载体 upsert。
 */
@Component
@Transactional
@RequiredArgsConstructor
public class SupplierApply {

    private final SupSupplierMapper supplierMapper;
    private final SupContactMapper contactMapper;
    private final SupFileMapper fileMapper;
    private final SupExtDataMapper extDataMapper;
    private final SupplierMoneyGuard money;
    private final SupplierFactory factory;
    private final SupplierAccountValidator accountValidator;
    private final SupplierAccountWriteService accountSync;

    /**
     * 主档标量整行覆盖 (payload 未给的键保留原值; 日期空串落哨兵/NULL 见 SupplierMapping)。
     * 金额/比率三列 (注册资本/分成比/去年营收) 过 {@link SupplierMoneyGuard#keep} (§6-③)。
     */
    public void rewriteMain(SupSupplierEntity current, SupplierProfileRequest p) {
        String personId = SupplierMapping.personIdNo(p);
        SupplierUniqueGuard.guard(() -> supplierMapper.update(null, new LambdaUpdateWrapper<SupSupplierEntity>()
                .eq(SupSupplierEntity::getId, current.getId())
                .set(hasText(p.name()), SupSupplierEntity::getName, trim(p.name()))
                .set(p.type() != null && SupplierMapping.typeValue(p.type()) != null,
                        SupSupplierEntity::getTeamType, SupplierMapping.typeValue(p.type()))
                .set(SupSupplierEntity::getOverseas,
                        p.overseas() == null ? current.getOverseas() : p.overseas())
                .set(p.cat() != null, SupSupplierEntity::getCategory, trim(p.cat()))
                .set(p.legal() != null, SupSupplierEntity::getLegalName, trim(p.legal()))
                .set(p.legalIdNo() != null, SupSupplierEntity::getIdCardNo, trim(p.legalIdNo()))
                .set(personId != null, SupSupplierEntity::getPersonIdNo, personId)
                .set(p.regAddr() != null, SupSupplierEntity::getRegisterCountry, trim(p.regAddr()))
                .set(p.addrDetail() != null, SupSupplierEntity::getRegisterAddress, trim(p.addrDetail()))
                .set(SupSupplierEntity::getRegisteredCapital, money.keep(
                        p.capital() == null ? null : orZero(SupplierMapping.num(p.capital())),
                        current.getRegisteredCapital()))
                .set(p.foundedAt() != null, SupSupplierEntity::getFoundedOn,
                        SupplierMapping.parseDateOrSentinel(p.foundedAt()))
                .set(p.firstCoop() != null, SupSupplierEntity::getFirstCoopOn,
                        SupplierMapping.parseDate(p.firstCoop()))
                .set(SupSupplierEntity::getRevenueSharePct, money.keep(
                        SupplierMapping.parsePct(p.revShare()), current.getRevenueSharePct()))
                .set(SupSupplierEntity::getLastYearRevenue, money.keep(
                        p.lastRevenue() == null ? null : SupplierMapping.num(p.lastRevenue()),
                        current.getLastYearRevenue()))
                .set(SupSupplierEntity::getUpdatedAt, OaTime.now())));
        rewriteQuals(current, p);
    }

    /** 资质段覆盖 (checkstyle 方法 40 行上限拆分; CHECK 列空值保留原值)。
     */
    private void rewriteQuals(SupSupplierEntity current, SupplierProfileRequest p) {
        Integer vat = p.taxRate() == null ? null
                : orPlaceholder(SupplierMapping.parseVat(p.taxRate()), current.getVatRate());
        SupplierUniqueGuard.guard(() -> supplierMapper.update(null, new LambdaUpdateWrapper<SupSupplierEntity>()
                .eq(SupSupplierEntity::getId, current.getId())
                .set(p.usci() != null, SupSupplierEntity::getCreditCode, trim(p.usci()))
                .set(p.licenseExp() != null, SupSupplierEntity::getLicenseExpiry,
                        SupplierMapping.parseDate(p.licenseExp()))
                .set(SupSupplierEntity::getVatRate, money.keep(vat, current.getVatRate()))
                .set(SupSupplierEntity::getSpecialInvoice,
                        p.special() == null ? current.getSpecialInvoice() : p.special())
                .set(SupSupplierEntity::getCoopAgreement,
                        p.agreement() == null ? current.getCoopAgreement() : p.agreement())
                .set(p.credit() != null, SupSupplierEntity::getTaxCreditLevel, trim(p.credit()))
                .set(p.idType() != null, SupSupplierEntity::getPersonIdType, trim(p.idType()))
                .set(p.idExp() != null, SupSupplierEntity::getPersonIdExpiry,
                        SupplierMapping.parseDateOrSentinel(p.idExp()))
                .set(p.legalIdExp() != null, SupSupplierEntity::getLegalIdExpiry,
                        SupplierMapping.parseDate(p.legalIdExp()))
                .set(p.creditExp() != null, SupSupplierEntity::getCreditReportExpiry,
                        SupplierMapping.parseDate(p.creditExp()))
                .set(SupSupplierEntity::getHeadcount,
                        p.people() == null ? current.getHeadcount() : p.people())
                .set(SupSupplierEntity::getUpdatedAt, OaTime.now())));
    }

    /** contacts 逻辑删整单重写 (phone 相同行保留 user_id 账号关联); 调用前先 validateContacts */
    public void rewriteContacts(long supplierId, List<SupplierProfileRequest.Contact> contacts) {
        if (contacts == null) {
            return;
        }
        Map<String, Long> phoneUser = new LinkedHashMap<>();
        for (SupContactEntity old : liveContacts(supplierId)) {
            if (old.getPhone() != null && old.getUserId() != null) {
                phoneUser.putIfAbsent(old.getPhone(), old.getUserId());
            }
        }
        contactMapper.delete(Wrappers.<SupContactEntity>lambdaQuery()
                .eq(SupContactEntity::getSupplierId, supplierId));
        for (SupplierProfileRequest.Contact c : safe(contacts)) {
            SupContactEntity row = factory.contact(supplierId, c, phoneUser);
            // : 手机号在生效行跨供应商全局唯一 (partial index), 撞上回 SUP-0012 而非裸 SYS-500
            SupplierUniqueGuard.guard(() -> contactMapper.insert(row));
        }
    }

    /** 联系人规则 (契约 §2 SUP-0006): 每人 name+phone; requireTwo=≥2; 恒恰一主 (有行时) */
    public void validateContacts(List<SupplierProfileRequest.Contact> contacts, boolean requireTwo) {
        List<SupplierProfileRequest.Contact> rows = safe(contacts);
        if (requireTwo && rows.size() < 2) {
            throw SupplierErrorCode.CONTACT_RULE.of();
        }
        int mains = 0;
        for (SupplierProfileRequest.Contact c : rows) {
            if (!hasText(c.name()) || !hasText(c.phone())) {
                throw SupplierErrorCode.CONTACT_RULE.of();
            }
            if (SupplierMapping.roleValue(c.role()) == 1) {
                mains++;
            }
        }
        if (!rows.isEmpty() && mains != 1) {
            throw SupplierErrorCode.CONTACT_RULE.of();
        }
    }

    /** 账户规则 (委托 {@link SupplierAccountValidator}) */
    public void validateAccounts(List<SupplierProfileRequest.Account> accounts) {
        accountValidator.validate(accounts);
    }

    /** 企业类型必填组 (契约 §2 SUP-0004): type=企业 时 legal/usci/licenseExp/legalIdNo 必填 */
    public void validateCompany(SupplierProfileRequest p) {
        if (!SupplierConstants.TYPE_COMPANY.equals(p.type())) {
            return;
        }
        if (!hasText(p.legal()) || !hasText(p.usci()) || !hasText(p.licenseExp())
                || !hasText(p.legalIdNo())) {
            throw SupplierErrorCode.COMPANY_REQUIRED.of();
        }
    }

    /** accounts 一对多对账重写 (委托 {@link SupplierAccountWriteService}; 顺手清理遗留 extraAccounts) */
    public void rewriteAccounts(long supplierId, List<SupplierProfileRequest.Account> accounts,
            Map<String, Object> ext) {
        if (accounts == null) {
            return;
        }
        accountSync.rewrite(supplierId, safe(accounts));
        if (ext != null && ext.remove(SupplierConstants.EXTRA_ACCOUNTS) != null) {
            saveExt(supplierId, ext);
        }
    }

    /** files 六组重写 (V61 起法人身份证拆正/反两 kind; size KB → 字节; path 随真上传, 空归 NULL; uploaded_by = 会话显示名) */
    public void rewriteFiles(long supplierId, SupplierProfileRequest p, String operator) {
        if (p == null) {
            return;
        }
        fileMapper.delete(Wrappers.<SupFileEntity>lambdaQuery()
                .eq(SupFileEntity::getSupplierId, supplierId));
        insertFiles(supplierId, SupplierConstants.FILE_BASE, p.bases(), operator);
        insertFiles(supplierId, SupplierConstants.FILE_LICENSE, p.licenseFiles(), operator);
        // 存量在途变更单 payload 仍是历史键 legalIdFiles (V61 前): 新两键都缺省时归正面, 防 confirm 旧单抹掉已传证件
        List<SupplierProfileRequest.FileItem> front = p.legalIdFrontFiles();
        List<SupplierProfileRequest.FileItem> back = p.legalIdBackFiles();
        if (front == null && back == null) {
            front = p.legalIdFiles();
        }
        insertFiles(supplierId, SupplierConstants.FILE_LEGAL_ID_FRONT, front, operator);
        insertFiles(supplierId, SupplierConstants.FILE_LEGAL_ID_BACK, back, operator);
        insertFiles(supplierId, SupplierConstants.FILE_CREDIT, p.creditFiles(), operator);
        insertFiles(supplierId, SupplierConstants.FILE_TAX, p.taxFiles(), operator);
        insertFiles(supplierId, SupplierConstants.FILE_OTHER, p.otherFiles(), operator);
    }

    private void insertFiles(long supplierId, String kind,
            List<SupplierProfileRequest.FileItem> files, String operator) {
        for (SupplierProfileRequest.FileItem f : safe(files)) {
            if (!OaTexts.hasText(f.name())) { continue; }
            fileMapper.insert(factory.file(supplierId, kind, f, operator));
        }
    }

    /** 载体 upsert (data = ext 全量; tags 与 extraAccounts 同 JSON 互不覆盖) */
    public void saveExt(long supplierId, Map<String, Object> ext) {
        SupExtDataEntity row = extDataMapper.selectOne(Wrappers.<SupExtDataEntity>lambdaQuery()
                .eq(SupExtDataEntity::getBizObject, SupplierQueryService.EXT_BIZ)
                .eq(SupExtDataEntity::getBizId, supplierId)
                .orderByAsc(SupExtDataEntity::getId).last(OaConstants.SQL_LIMIT_ONE));
        if (row == null) {
            row = factory.extData(supplierId);
        }
        row.setData(SupplierMapping.toJson(ext));
        if (row.getId() == null) {
            extDataMapper.insert(row);
        } else {
            extDataMapper.updateById(row);
        }
    }

    /** 清空草稿 (V63 丙4: 变更提交成功/商务直改生效后调用; NULL=无草稿, 幂等) */
    public void clearDraft(long supplierId) {
        supplierMapper.update(null, new LambdaUpdateWrapper<SupSupplierEntity>()
                .eq(SupSupplierEntity::getId, supplierId)
                .set(SupSupplierEntity::getDraftPayload, null));
    }

    private List<SupContactEntity> liveContacts(long supplierId) {
        return contactMapper.selectList(Wrappers.<SupContactEntity>lambdaQuery()
                .eq(SupContactEntity::getSupplierId, supplierId));
    }

    private static <T> List<T> safe(List<T> list) {
        return list == null ? List.of() : list;
    }

    private static BigDecimal orZero(BigDecimal value) {
        return value == null ? BigDecimal.ZERO : value;
    }

    /** 税点列 CHECK (13/9/6/3/1) 无空值表示: 清空/非法保留原值 (读侧待完善态归一 "") */
    private static Integer orPlaceholder(Integer parsed, Integer fallback) {
        return parsed == null ? fallback : parsed;
    }


}
