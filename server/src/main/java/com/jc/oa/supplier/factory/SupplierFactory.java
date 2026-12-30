package com.jc.oa.supplier.factory;

import com.jc.oa.common.base.OaTime;
import com.jc.oa.common.security.ActorUtils;
import static com.jc.oa.common.base.OaConstants.EMPTY;

import com.jc.oa.supplier.SupplierConstants;
import com.jc.oa.supplier.SupplierPortalProps;
import com.jc.oa.supplier.dto.SupplierProfileRequest;
import com.jc.oa.supplier.entity.SupBankAccountEntity;
import com.jc.oa.supplier.entity.SupChangeReqEntity;
import com.jc.oa.supplier.entity.SupContactEntity;
import com.jc.oa.supplier.entity.SupExtDataEntity;
import com.jc.oa.supplier.entity.SupFileEntity;
import com.jc.oa.supplier.entity.SupInviteEntity;
import com.jc.oa.supplier.entity.SupSupplierEntity;
import java.math.BigDecimal;
import java.security.SecureRandom;
import java.util.Map;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;
import com.jc.oa.common.base.OaTexts;
import com.jc.oa.supplier.mapping.SupplierMapping;
import com.jc.oa.supplier.service.SupplierLogWriter;
import com.jc.oa.supplier.service.SupplierQueryService;

/**
 * 供应商域实体初始化出口): 空壳档/邀约/联系人/账户/附件/载体/变更申请的「造行」单点
 * (含 patch 载体)。token 生成与 7 天 TTL 是邀约行内容的一部分, 一并收拢;
 * SR 编号查重依赖申请表, 留在 SupplierChangeService (BP2 B 案后门户激活不再建单)。
 */
@Component
@RequiredArgsConstructor
public class SupplierFactory {

    private static final SecureRandom RANDOM = new SecureRandom();

    private final SupplierPortalProps portalProps;

    /** 邀约建号的全空壳档: status=2 待供应商完善 + NOT NULL 列空壳占位 */
    public SupSupplierEntity shellSupplier(String name) {
        SupSupplierEntity row = new SupSupplierEntity();
        row.setName(name);
        row.setStatus(2);
        applyShellDefaults(row);
        row.setInvitedBy(SupplierLogWriter.currentName());
        return row;
    }

    /** 邀约行: 32 位 hex token, 7 天有效, 发起人 = 会话显示名 */
    public SupInviteEntity newInvite(long supplierId) {
        byte[] raw = new byte[16];
        RANDOM.nextBytes(raw);
        StringBuilder token = new StringBuilder(32);
        for (byte b : raw) {
            token.append(String.format(SupplierConstants.FMT_HEX2, b));
        }
        SupInviteEntity invite = new SupInviteEntity();
        invite.setSupplierId(supplierId);
        invite.setToken(token.toString());
        invite.setInviteBy(SupplierLogWriter.currentName());
        invite.setExpiresAt(OaTime.now().plusDays(portalProps.inviteTokenTtlDays()));
        return invite;
    }

    /** token 用讫 patch (used_at=now) */
    public SupInviteEntity inviteUsedPatch(SupInviteEntity old) {
        SupInviteEntity patch = new SupInviteEntity();
        patch.setId(old.getId());
        patch.setUsedAt(OaTime.now());
        return patch;
    }

    /** 联系人行 (phone 相同行保留 user_id 账号关联, 由调用方传入映射) */
    public SupContactEntity contact(long supplierId, SupplierProfileRequest.Contact c,
            Map<String, Long> phoneUser) {
        int role = SupplierMapping.roleValue(c.role());
        SupContactEntity row = new SupContactEntity();
        row.setSupplierId(supplierId);
        row.setName(OaTexts.text(c.name()));
        row.setPosition(OaTexts.text(c.title()));
        row.setPhone(OaTexts.text(c.phone()));
        row.setEmail(OaTexts.text(c.email()));
        row.setWechat(OaTexts.text(c.wechat()));
        row.setContactRole(role);
        row.setIsMain(role == 1);
        row.setUserId(phoneUser.get(OaTexts.text(c.phone())));
        return row;
    }

    /** 账户关系行 upsert: existing 非 null 时原行覆写 (保 id/创建痕) */
    public SupBankAccountEntity bankAccount(long supplierId, SupBankAccountEntity existing,
            SupplierProfileRequest.Account a) {
        SupBankAccountEntity row = existing == null ? new SupBankAccountEntity() : existing;
        if (existing == null) {
            row.setSupplierId(supplierId);
        }
        row.setBankName(OaTexts.trim(a.bank()));
        row.setBranchNo(OaTexts.trim(a.bankNo()));
        row.setAccountNoEnc(OaTexts.trim(a.acct()));
        row.setAccountName(OaTexts.trim(a.holder()));
        row.setIsDefault(Boolean.TRUE.equals(a.def()));
        row.setRemark(OaTexts.blankToNull(a.remark()));
        return row;
    }

    /** 附件行 (size KB → 字节; path 空归 NULL) */
    public SupFileEntity file(long supplierId, String kind, SupplierProfileRequest.FileItem f,
            String operator) {
        BigDecimal kb = SupplierMapping.num(f.size());
        SupFileEntity row = new SupFileEntity();
        row.setSupplierId(supplierId);
        row.setKind(kind);
        row.setName(OaTexts.trim(f.name()));
        row.setSize(kb == null ? 0L : kb.multiply(BigDecimal.valueOf(1024)).longValue());
        row.setPath(OaTexts.blankToNull(f.path()));
        row.setUploadedBy(operator);
        return row;
    }

    /** ext 载体新行 (tags 与 extraAccounts 同 JSON 互不覆盖) */
    public SupExtDataEntity extData(long supplierId) {
        SupExtDataEntity row = new SupExtDataEntity();
        row.setBizObject(SupplierQueryService.EXT_BIZ);
        row.setBizId(supplierId);
        return row;
    }

    /** 变更申请单: code=SR+8 位 base36 服务端发号后传入, state=待商务确认 */
    public SupChangeReqEntity changeReq(String code, long supplierId, String fieldsJson,
            String payloadJson, String initiatedBy) {
        SupChangeReqEntity row = new SupChangeReqEntity();
        row.setCode(code);
        row.setSupplierId(supplierId);
        row.setState(SupplierConstants.REQ_PENDING);
        row.setFields(fieldsJson);
        row.setPayload(payloadJson);
        row.setInitiatedBy(initiatedBy);
        row.setInitiatedAt(OaTime.now());
        return row;
    }

    /** 审批后回写申请单 patch: confirm 生效 (note 显式 null 保历史原因, 见 SupplierChangeService);
     *  reviewer_id 走会话提取落 id 不落串 (V61, 改名自动跟随, 读侧反查 username 直出) */
    public SupChangeReqEntity changeReqStatePatch(SupChangeReqEntity row, boolean confirm, String reason) {
        SupChangeReqEntity patch = new SupChangeReqEntity();
        patch.setId(row.getId());
        patch.setState(confirm ? SupplierConstants.REQ_APPLIED : SupplierConstants.REQ_REJECTED);
        patch.setReviewedBy(SupplierLogWriter.currentName());
        patch.setReviewerId(ActorUtils.idOrNull());
        patch.setReviewedAt(OaTime.now());
        patch.setNote(confirm ? null : reason);
        return patch;
    }

    /** 主档状态 patch (初始完善确认置启用 / 审批链) */
    public SupSupplierEntity statusPatch(long id, int status) {
        SupSupplierEntity patch = new SupSupplierEntity();
        patch.setId(id);
        patch.setStatus(status);
        return patch;
    }

    /** 邀约空壳占位 (NOT NULL 无空值表示的列, 读侧待完善态归一 "", 见 SupplierMapping) */
    private void applyShellDefaults(SupSupplierEntity row) {
        row.setTeamType(1);
        row.setOverseas(false);
        row.setCategory(EMPTY);
        row.setRegisterCountry(EMPTY);
        row.setRegisterAddress(EMPTY);
        row.setRegisteredCapital(BigDecimal.ZERO);
        row.setFoundedOn(SupplierMapping.EMPTY_DATE);
        row.setRevenueSharePct(BigDecimal.ZERO);
        row.setVatRate(13);
        row.setSpecialInvoice(false);
        row.setCoopAgreement(false);
        row.setPersonIdType(EMPTY);
        row.setPersonIdNo(EMPTY);
        row.setPersonIdExpiry(SupplierMapping.EMPTY_DATE);
        row.setHeadcount(0);
    }
}
