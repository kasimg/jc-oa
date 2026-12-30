package com.jc.oa.supplier.service;

import static com.jc.oa.common.base.OaConstants.EMPTY;

import com.jc.oa.supplier.dto.SupplierAccountView;
import com.jc.oa.supplier.dto.SupplierChangeReqView;
import com.jc.oa.supplier.SupplierConstants;
import com.jc.oa.supplier.dto.SupplierContactView;
import com.jc.oa.supplier.dto.SupplierExpView;
import com.jc.oa.supplier.dto.SupplierFileView;
import com.jc.oa.supplier.dto.SupplierLogView;
import com.jc.oa.supplier.entity.SupBankAccountEntity;
import com.jc.oa.supplier.entity.SupChangeLogEntity;
import com.jc.oa.supplier.entity.SupChangeReqEntity;
import com.jc.oa.supplier.entity.SupContactEntity;
import com.jc.oa.supplier.entity.SupExpEntity;
import com.jc.oa.supplier.entity.SupFileEntity;
import com.jc.oa.supplier.mapper.SupplierAccountRefMapper.SharedAccountRef;
import com.jc.oa.supplier.service.support.SupplierAccountDiffSupport;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.function.Predicate;
import com.jc.oa.common.base.OaTexts;
import com.jc.oa.supplier.mapping.SupplierMapping;

/**
 * 供应商 bootstrap 行的嵌套段组装 (纯静态, 契约 §1): contacts / accounts (表+载体合并) /
 * 六附件分组 / exp / changeReqs / logs。形状单源, 读服务与写端点返回体共用。
 */
final class SupplierRowAssembler {

    /** 附件分组的 前端键 → sup_file.kind 归一映射 (V61 起法人身份证正/反两键; 键序 = 契约 §1 出参序) */
    static final List<String[]> FILE_GROUPS = List.of(
            new String[] {SupplierConstants.BASES, SupplierConstants.FILE_BASE},
            new String[] {SupplierConstants.LICENSE_FILES, SupplierConstants.FILE_LICENSE},
            new String[] {SupplierConstants.LEGAL_ID_FRONT_FILES, SupplierConstants.FILE_LEGAL_ID_FRONT},
            new String[] {SupplierConstants.LEGAL_ID_BACK_FILES, SupplierConstants.FILE_LEGAL_ID_BACK},
            new String[] {SupplierConstants.CREDIT_FILES, SupplierConstants.FILE_CREDIT},
            new String[] {SupplierConstants.TAX_FILES, SupplierConstants.FILE_TAX},
            new String[] {SupplierConstants.OTHER_FILES, SupplierConstants.FILE_OTHER});

    /** 供应商自看会话里的操作人代人词 (内部审批人姓名/账号不下发) */
    private static final String SELF_ACTOR = "我方";

    private SupplierRowAssembler() {
    }

    /** contacts: {name,title,phone,email,wechat,role,main} (id ASC) */
    static List<SupplierContactView> contacts(List<SupContactEntity> rows) {
        List<SupplierContactView> out = new ArrayList<>();
        for (SupContactEntity r : rows) {
            out.add(new SupplierContactView(OaTexts.text(r.getName()),
                    OaTexts.text(r.getPosition()), OaTexts.text(r.getPhone()),
                    OaTexts.text(r.getEmail()), OaTexts.text(r.getWechat()),
                    SupplierMapping.roleText(r.getContactRole()),
                    Boolean.TRUE.equals(r.getIsMain())));
        }
        return out;
    }

    /** accounts: sup_bank_account 一对多全量 (id ASC, 带稳定 id / 备注 / 未付清绑定单号) */
    static List<SupplierAccountView> accounts(List<SupBankAccountEntity> rows,
            Map<Long, List<String>> boundBills) {
        List<SupplierAccountView> out = new ArrayList<>();
        if (rows == null) {
            return out;
        }
        for (SupBankAccountEntity r : rows) {
            out.add(new SupplierAccountView(r.getId(), OaTexts.text(r.getBankName()),
                    OaTexts.text(r.getBranchNo()), OaTexts.text(r.getAccountNoEnc()),
                    OaTexts.text(r.getAccountName()), Boolean.TRUE.equals(r.getIsDefault()),
                    OaTexts.text(r.getRemark()),
                    boundBills.getOrDefault(r.getId(), List.of())));
        }
        return out;
    }

    /** 附件分组: {name,size,path}, size 字节 → KB (mock 对齐; id ASC 组内序); path 空串 = 历史行无实体件 */
    static SupplierFileGroups fileGroups(List<SupFileEntity> rows) {
        List<SupplierFileView> bases = new ArrayList<>();
        List<SupplierFileView> license = new ArrayList<>();
        List<SupplierFileView> legalIdFront = new ArrayList<>();
        List<SupplierFileView> legalIdBack = new ArrayList<>();
        List<SupplierFileView> credit = new ArrayList<>();
        List<SupplierFileView> tax = new ArrayList<>();
        List<SupplierFileView> other = new ArrayList<>();
        for (SupFileEntity r : rows) {
            String key = kindToFrontend(r.getKind());
            if (key == null) {
                continue;
            }
            // KB 恒在 int 域; 用 int 规避全局 Jackson Long→String (mock size 是 JSON number)
            SupplierFileView view = new SupplierFileView(OaTexts.text(r.getName()),
                    r.getSize() == null ? 0 : (int) (r.getSize() / 1024),
                    OaTexts.text(r.getPath()));
            switch (key) {
                case SupplierConstants.BASES -> bases.add(view);
                case SupplierConstants.LICENSE_FILES -> license.add(view);
                case SupplierConstants.LEGAL_ID_FRONT_FILES -> legalIdFront.add(view);
                case SupplierConstants.LEGAL_ID_BACK_FILES -> legalIdBack.add(view);
                case SupplierConstants.CREDIT_FILES -> credit.add(view);
                case SupplierConstants.TAX_FILES -> tax.add(view);
                default -> other.add(view);
            }
        }
        return new SupplierFileGroups(bases, license, legalIdFront, legalIdBack, credit, tax, other);
    }

    /** 附件分组中转件 (包可见; 文件组具名后 putAll 摊平改 record 解包) */
    record SupplierFileGroups(List<SupplierFileView> bases, List<SupplierFileView> licenseFiles,
            List<SupplierFileView> legalIdFrontFiles, List<SupplierFileView> legalIdBackFiles,
            List<SupplierFileView> creditFiles, List<SupplierFileView> taxFiles,
            List<SupplierFileView> otherFiles) {
    }

    /** sup_file.kind → 前端附件组键 (未知 kind 忽略, 脏数据容忍) */
    static String kindToFrontend(String kind) {
        for (String[] group : FILE_GROUPS) {
            if (group[1].equals(kind)) {
                return group[0];
            }
        }
        return null;
    }

    /** exp: {name,intro,party,scale,amount,unit} (sort_no ASC; amount_wan 万元, unit 标注单位) */
    static List<SupplierExpView> exps(List<SupExpEntity> rows) {
        List<SupplierExpView> out = new ArrayList<>();
        for (SupExpEntity r : rows) {
            out.add(new SupplierExpView(OaTexts.text(r.getName()),
                    OaTexts.text(r.getIntro()), OaTexts.text(r.getParty()),
                    OaTexts.text(r.getScale()), SupplierMapping.outNum(r.getAmountWan()),
                    SupplierMapping.WAN_UNIT));
        }
        return out;
    }

    /**
     * changeReqs: {id,at,by,state,fields,reviewedBy,reviewedByAcct,reviewedAt,rejectNote}
     * (fields JSONB 直出; initiated_at DESC + id DESC; 审批两列供详情时间线, 未审批为空串;
     * reviewedByAcct = reviewer_id 反查 username 直出 (V61 防重名, 旧单/未审批空串=前端纯姓名);
     * rejectNote = V31 既有 note 列, 只由驳回填 , 详情「信息变更」页签时间线读它。
     * fields 行经 visible 谓词收窄 (2026-11-07 从严刀 D3②c 延伸): 行上 HIDE 的格, diff 行的
     * 旧值/新值一并剔除 (整行去掉, 与行级 HIDE「键不存在」同效果); 非 Map 脏形状原样保留不裁。)
     */
    static List<SupplierChangeReqView> changeReqs(List<SupChangeReqEntity> rows, Map<Long, String> accts,
            Predicate<String> visible, boolean supplierView, long supplierId, String supplierName,
            List<SharedAccountRef> activeAccounts) {
        List<SupplierChangeReqView> out = new ArrayList<>();
        for (SupChangeReqEntity r : rows) {
            Long rid = r.getReviewerId();
            String reviewedBy = OaTexts.text(r.getReviewedBy());
            String reviewedByAcct = rid == null ? EMPTY : accts.getOrDefault(rid, EMPTY);
            if (supplierView) {
                // 供应商自看: 审阅人只出「我方」(空保持空), 审批账号一律清空 (计划档 §3.3 R1)
                reviewedBy = OaTexts.hasText(reviewedBy) ? SELF_ACTOR : EMPTY;
                reviewedByAcct = EMPTY;
            }
            // 跨供应商同卡与异名收款账户警示仅对内部商务审核下发, 供应商端恒空表防信息泄露
            List<String> warnings = supplierView ? List.of()
                    : SupplierAccountDiffSupport.warnings(
                            SupplierMapping.toProfile(r.getPayload()),
                            supplierId, supplierName, activeAccounts);
            out.add(new SupplierChangeReqView(OaTexts.text(r.getCode()),
                    SupplierMapping.dateTime(r.getInitiatedAt()),
                    OaTexts.text(r.getInitiatedBy()), OaTexts.text(r.getState()),
                    diffRows(SupplierMapping.parseList(r.getFields()), visible),
                    reviewedBy, reviewedByAcct,
                    SupplierMapping.dateTime(r.getReviewedAt()), OaTexts.text(r.getNote()), warnings));
        }
        return out;
    }

    /** diff 行收窄: k 命中 visible 谓词才保留 (非 Map 脏形状放行, 不因形状漂移毁数据) */
    private static List<Object> diffRows(List<Object> fields, Predicate<String> visible) {
        List<Object> out = new ArrayList<>();
        for (Object f : fields) {
            if (!(f instanceof Map<?, ?> m) || visible.test(OaTexts.textOrNull(m.get(SupplierConstants.FIELD_KEY)))) {
                out.add(f);
            }
        }
        return out;
    }

    /** logs: {at,who,field,from,to} 读侧倒序 (A8: id DESC, 详情页顶新); who=created_by 反查昵称;
     * field 列 (中文 label) 经 visible 谓词收窄 —— 与变更单同口径, 行上 HIDE 的格留痕 from/to 不发 */
    static List<SupplierLogView> logs(List<SupChangeLogEntity> rows, Map<Long, String> nicks,
            Predicate<String> visible, boolean supplierView) {
        List<SupplierLogView> out = new ArrayList<>();
        for (SupChangeLogEntity r : rows) {
            if (!visible.test(OaTexts.text(r.getFieldKey()))) {
                continue;
            }
            String who = r.getCreatedBy() == null ? EMPTY : nicks.getOrDefault(r.getCreatedBy(), EMPTY);
            if (supplierView && OaTexts.hasText(who)) {
                // 供应商自看: 留痕操作人只出「我方」(空保持空, 计划档 §3.3 R1)
                who = SELF_ACTOR;
            }
            out.add(new SupplierLogView(SupplierMapping.dateTime(r.getCreatedAt()), who,
                    OaTexts.text(r.getFieldKey()), OaTexts.text(r.getOldValue()),
                    OaTexts.text(r.getNewValue())));
        }
        return out;
    }
}
