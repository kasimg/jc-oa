package com.jc.oa.supplier.service;

import com.jc.oa.common.base.OaConstants;
import com.jc.oa.common.permission.RoleViewSource;
import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import com.jc.oa.supplier.SupplierConstants;
import com.jc.oa.supplier.SupplierErrorCode;
import com.jc.oa.supplier.dto.SupplierProfileRequest;
import com.jc.oa.supplier.dto.SupplierReviewRequest;
import com.jc.oa.supplier.dto.SupplierRowView;
import com.jc.oa.supplier.entity.SupChangeReqEntity;
import com.jc.oa.supplier.entity.SupSupplierEntity;
import com.jc.oa.supplier.mapper.SupChangeReqMapper;
import com.jc.oa.supplier.mapper.SupSupplierMapper;
import java.security.SecureRandom;
import java.util.List;
import java.util.Map;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import com.jc.oa.common.base.OaTexts;
import com.jc.oa.supplier.mapping.SupplierMapping;
import com.jc.oa.supplier.factory.SupplierFactory;
import java.util.ArrayList;

/**
 * 变更申请双通道 (契约 §2 /change-submit + /change-review):
 * 提交不改主档 —— 服务端算 fields diff 落 sup_change_req (code=SR+8 位 base36,
 * payload 全量快照); confirm 时 payload 回写主档 + 逐字段留痕 + req→已生效,
 * 待供应商完善的主档一并置启用 (AGENTS 定稿: 初始完善确认后即启用, 修正 mock 缺陷);
 * reject 时 req→已驳回 + 主档留痕「变更申请 → 已驳回 (SRxx) · 原因：xxx」，原因另存 V31 既有的
 * sup_change_req.note 列 (读侧下发为 rejectNote， 起零 migration)。
 *
 * <p>submit 成功后同事务定向通知商务总监 (/ 甲方口头①), review 落定后反向通知供应商门户
 * 账号 (/ SRC req 支: 确认与驳回都发, 驳回带原因), 均见 {@link SupplierChangeNotifier}。</p>
 */
@Service
@RequiredArgsConstructor
public class SupplierChangeService {

    private static final SecureRandom RANDOM = new SecureRandom();
    private static final String BASE36 = SupplierConstants.BASE36;

    private final SupSupplierMapper supplierMapper;
    private final SupChangeReqMapper changeReqMapper;
    private final SupplierApply apply;
    private final SupplierMoneyGuard moneyGuard;
    private final SupplierDiffService diffService;
    private final SupplierLogWriter logs;
    private final SupplierQueryService queryService;
    private final SupplierChangeNotifier notifier;
    private final SupplierFactory factory;
    private final SupplierFormatGuard formatGuard;
    private final SupplierSelfWriteValidator selfWrite;
    private final SupplierAgreementWriteService agreementWriteService;
    private final SupplierDeleteValidator deleteValidator;
    private final SupplierBankAccountGuard bankGuard;
    private final SupplierWriteService writeService;
    private final RoleViewSource roleViews;

    /** 供应商发起 (supplier 形态): 归属闸 → 校验 → diff → 审批单; 不改主档 (契约 §5-B) */
    @Transactional
    public SupplierRowView submit(SupplierProfileRequest req) {
        // 供应商会话只能给自己的档提交 (取行之前判, 别家编号与不存在同码; 内部角色不设闸)
        selfWrite.checkOwnArchive(req.id());
        if (!roleViews.current().supplierSession() && SupplierAgreementWriteService.hasAgreementInput(req)) {
            throw SupplierErrorCode.AGREEMENT_PORTAL_ONLY.of();
        }
        if (req.agreements() == null && (req.agreementNo() != null || req.agreementSignedOn() != null)) {
            throw SupplierErrorCode.AGREEMENT_FIELDS_INVALID.of();
        }
        SupSupplierEntity current = writeService.lockRow(req.id());
        deleteValidator.assertNotPendingDelete(current.getId());
        formatGuard.guard(req);
        apply.validateContacts(req.contacts(), true);
        bankGuard.assertMaintainable(current.getId(), req.accounts());
        apply.validateAccounts(req.accounts());
        Map<String, Object> before = SupplierQueryService.toMap(queryService.rowOf(current.getId()));
        boolean shell = Integer.valueOf(SupplierConstants.ARCHIVE_STATUS_PENDING).equals(current.getStatus());
        List<SupplierField> fields = diffService.diff(req, before, true, shell);
        fields.addAll(agreementWriteService.proposed(current.getId(), req.agreements()));
        // 壳档 diff 恒含预设状态行 (待供应商完善→启用), 摘掉它判业务字段: 全是状态行 = 纯空单,
        // 拒 SUP-0007 (2026-10-16 BP1: 堵 API 直发绕 UI 必填建只有状态行的空单);
        // 放行时保留原 fields 落库 —— 首填单必须带走开闸状态行, confirm 的置启用留痕靠它
        if (fields.stream().allMatch(f -> SupplierConstants.STATUS.equals(f.k()))) {
            throw SupplierErrorCode.NO_CHANGE.of();
        }
        SupChangeReqEntity row = factory.changeReq(nextCode(), current.getId(),
                SupplierMapping.toJson(fields), SupplierMapping.toJson(req),
                SupplierLogWriter.currentName());
        changeReqMapper.insert(row);
        // 丙4: 提交成功即清草稿 (draft_payload 与审批单同事务落定, 不留两份在途真相)
        apply.clearDraft(current.getId());
        notifier.notify(current, row.getCode(), fields);
        return queryService.rowOf(current.getId());
    }

    /** 商务审批: confirm 生效回写 / reject 驳回留痕 (动作名照契约 confirm|reject) */
    @Transactional
    public SupplierRowView review(SupplierReviewRequest req) {
        SupSupplierEntity current = writeService.lockRow(req.id());
        deleteValidator.assertNotPendingDelete(current.getId());
        SupChangeReqEntity row = SupplierErrorCode.CHANGE_NOT_FOUND.require(
                changeReqMapper.selectOne(Wrappers.<SupChangeReqEntity>lambdaQuery()
                        .eq(SupChangeReqEntity::getCode, req.req())
                        .eq(SupChangeReqEntity::getSupplierId, current.getId())
                        .orderByDesc(SupChangeReqEntity::getId).last(OaConstants.SQL_LIMIT_ONE)));
        if (!SupplierConstants.REQ_PENDING.equals(row.getState())) {
            throw SupplierErrorCode.CHANGE_HANDLED.of();
        }
        boolean confirm = SupplierConstants.ACTION_CONFIRM.equals(req.action());
        if (!confirm && !SupplierConstants.ACTION_REJECT.equals(req.action())) {
            throw SupplierErrorCode.CHANGE_ACTION_BAD.of();
        }
        String reason = OaTexts.trim(req.reason());
        // 必填在这一层判，不在 Bean Validation：@NotBlank 分不出「哪个 action 下才必填」，
        // 而只在前端弹窗判 = 绕过 UI 就能驳回得无声无息 (供应商只看到一个「已驳回」，不知道该改什么)
        if (!confirm && reason.isEmpty()) {
            throw SupplierErrorCode.REJECT_NO_REASON.of();
        }
        if (confirm) {
            applyPayload(current, row);
        } else {
            rejectPayload(current, row, reason);
        }
        patchReq(row, confirm, reason);
        // 审批结果反向投递给供应商门户账号 (/ SRC req 支): 驳回正文带原因,
        // 供应商不点开「信息变更」页签也该知道被驳了、该改什么
        notifier.notifyReviewed(current, row.getCode(), confirm, reason);
        return queryService.rowOf(current.getId());
    }

    /** confirm: payload 回写主档+contacts+accounts+files, 逐字段留痕; 待完善 → 置启用 */
    private void applyPayload(SupSupplierEntity current, SupChangeReqEntity row) {
        SupplierProfileRequest payload = SupplierMapping.toProfile(row.getPayload());
        if (payload == null) {
            throw SupplierErrorCode.CHANGE_SNAPSHOT_BAD.of();
        }
        // 窗口期防抢占: confirm 前按最新库态重查协议并落库 (兼容切换前在途旧工单)
        List<SupplierField> fields = parseFields(row.getFields());
        // 无金额权限确认含金额变更 = 整单拒绝 (静默保旧值会造成账实不一致; 2026-12-04 生产事故)
        moneyGuard.requireChangesAllowed(fields);
        fields = agreementWriteService.confirm(current, payload, fields);
        apply.rewriteMain(current, payload);
        apply.rewriteContacts(current.getId(), payload == null ? null : payload.contacts());
        Map<String, Object> ext = queryService.extData(current.getId());
        apply.rewriteAccounts(current.getId(), payload == null ? null : payload.accounts(), ext);
        apply.rewriteFiles(current.getId(), payload, SupplierLogWriter.currentName());
        for (SupplierField field : fields) {
            logs.change(current.getId(), field.label(), field.from(), field.to());
        }
        // 状态行 (submit 时预设 待供应商完善→启用) 与置启用同步出现; 已启用主档无此行
        if (Integer.valueOf(SupplierConstants.ARCHIVE_STATUS_PENDING).equals(current.getStatus())) {
            patchStatus(current.getId(), SupplierConstants.ARCHIVE_STATUS_ENABLED);
            logs.change(current.getId(), SupplierConstants.LABEL_STATUS, SupplierConstants.STATUS_SHELL, SupplierConstants.STATUS_ENABLED);
        }
        logs.change(current.getId(), SupplierConstants.LOG_APPLY, row.getCode(),
                String.format(SupplierConstants.LOG_CONFIRM_TO_FMT, fields.size()));
    }

    /**
     * reject: 主档留痕「变更申请 → 已驳回 (SRxx) · 原因：xxx」, 主档不动。
     * 原因同时进这一行 —— 申请单上的 note 是给供应商看「我该改什么」，变更日志这一行是给
     * 事后翻台账的人看「这家为什么被驳过」，SRC 那句注释说得直接:「事后只能靠这条日志回答」。
     */
    private void rejectPayload(SupSupplierEntity current, SupChangeReqEntity row, String reason) {
        logs.change(current.getId(), SupplierConstants.LOG_REJECT, row.getCode(),
                String.format(SupplierConstants.LOG_REJECT_TO_FMT, row.getCode(), reason));
    }

    /**
     * 审批后回写申请单自身。驳回原因落 V31 既有的 {@code note} 列 —— 这一列建表时就给了、
     * 七年来既没人写也没人读 (的六附件组、 的 person_id_no 同族: 列在, 功能没在),
     * 用它承载 rejectNote 因此**零 migration**。confirm 时显式给 null (不是空串) —— MP 的 NOT_NULL
     * 更新策略让该列保持原值，先驳回后重新提交再确认的单不会被后续 confirm 抹掉历史原因。
     */
    private void patchReq(SupChangeReqEntity row, boolean confirm, String reason) {
        changeReqMapper.updateById(factory.changeReqStatePatch(row, confirm, reason));
    }

    private void patchStatus(long id, int status) {
        supplierMapper.updateById(factory.statusPatch(id, status));
    }

    private static List<SupplierField> parseFields(String json) {
        List<SupplierField> out = new ArrayList<>();
        for (Object o : SupplierMapping.parseList(json)) {
            if (o instanceof Map<?, ?> m) {
                out.add(new SupplierField(OaTexts.textOrNull(m.get(SupplierConstants.FIELD_KEY)),
                        OaTexts.textOrNull(m.get(SupplierConstants.FIELD_LABEL)),
                        OaTexts.textOrNull(m.get(SupplierConstants.FIELD_FROM)),
                        OaTexts.textOrNull(m.get(SupplierConstants.FIELD_TO))));
            }
        }
        return out;
    }

    /** code = SR + 8 位 base36 (契约 §2; 撞 uk 续掷, 重掷上限 {@link SupplierConstants#REQ_CODE_RETRY_MAX}) */
    private String nextCode() {
        for (int n = 0; n < SupplierConstants.REQ_CODE_RETRY_MAX; n++) {
            String code = SupplierConstants.REQ_CODE_PREFIX + randomBase36();
            if (changeReqMapper.selectCount(Wrappers.<SupChangeReqEntity>lambdaQuery()
                    .eq(SupChangeReqEntity::getCode, code)) == 0) {
                return code;
            }
        }
        throw SupplierErrorCode.CODE_GEN_CONFLICT.of();
    }

    /** 8 位随机 base36 串 (变更单编号唯一生成点; 门户激活 BP2 B 案后不建单不复用此口径) */
    static String randomBase36() {
        StringBuilder sb = new StringBuilder(8);
        for (int i = 0; i < 8; i++) {
            sb.append(BASE36.charAt(RANDOM.nextInt(BASE36.length())));
        }
        return sb.toString();
    }
}
