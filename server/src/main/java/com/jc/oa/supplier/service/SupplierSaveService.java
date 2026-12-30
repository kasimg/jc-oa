package com.jc.oa.supplier.service;

import com.jc.oa.supplier.SupplierErrorCode;
import com.jc.oa.supplier.dto.SupplierProfileRequest;
import com.jc.oa.supplier.dto.SupplierRowView;
import com.jc.oa.supplier.entity.SupSupplierEntity;
import java.util.List;
import java.util.Map;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * 商务直接维护 (契约 §2 /save, admin 形态): 主档+contacts+accounts 全量覆盖并生效,
 * 逐字段 diff 留痕 (field=中文 label, from→to)。与 /change-submit 的区别: 不走审批单、
 * 不带附件组快照 (契约 §2 save 行未列 files)、企业必填校验 (SUP-0004)。
 */
@Service
@RequiredArgsConstructor
public class SupplierSaveService {

    private final SupplierApply apply;
    private final SupplierDiffService diffService;
    private final SupplierLogWriter logs;
    private final SupplierQueryService queryService;
    private final SupplierFormatGuard formatGuard;
    private final SupplierDeleteValidator deleteValidator;
    private final SupplierBankAccountGuard bankGuard;
    private final SupplierWriteService writeService;

    /** 全量覆盖 + 逐字段留痕; 返回重读聚合行 (前端 splice 重注) */
    @Transactional
    public SupplierRowView save(SupplierProfileRequest req) {
        SupSupplierEntity current = writeService.lockRow(req.id());
        deleteValidator.assertNotPendingDelete(current.getId());
        formatGuard.guard(req);
        if (SupplierAgreementWriteService.hasAgreementInput(req)) {
            throw SupplierErrorCode.AGREEMENT_PORTAL_ONLY.of();
        }
        apply.validateCompany(req);
        apply.validateContacts(req.contacts(), false);
        bankGuard.assertMaintainable(current.getId(), req.accounts());
        apply.validateAccounts(req.accounts());
        Map<String, Object> before = SupplierQueryService.toMap(queryService.rowOf(current.getId()));
        List<SupplierField> fields = diffService.diff(req, before, false, false);
        apply.rewriteMain(current, req);
        apply.rewriteContacts(current.getId(), req.contacts());
        Map<String, Object> ext = queryService.extData(current.getId());
        apply.rewriteAccounts(current.getId(), req.accounts(), ext);
        // 丙4 延伸: 直改已生效, 在途草稿留着就是下次打开拿旧草稿盖掉刚生效的档 —— 一并清 (任务书只点名 change-submit, 此为同语义防护)
        apply.clearDraft(current.getId());
        for (SupplierField field : fields) {
            logs.change(current.getId(), field.label(), field.from(), field.to());
        }
        return queryService.rowOf(current.getId());
    }
}
