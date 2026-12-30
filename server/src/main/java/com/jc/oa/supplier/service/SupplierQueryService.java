package com.jc.oa.supplier.service;

import static com.jc.oa.common.base.OaConstants.EMPTY;

import com.jc.oa.common.base.OaConstants;
import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import com.jc.oa.supplier.SupplierConstants;
import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.ser.impl.SimpleBeanPropertyFilter;
import com.fasterxml.jackson.databind.ser.impl.SimpleFilterProvider;
import com.jc.oa.common.permission.BootstrapKeys;
import com.jc.oa.common.permission.PermissionConstants;
import com.jc.oa.common.permission.PermissionPolicy;
import com.jc.oa.common.permission.RoleView;
import com.jc.oa.common.permission.RoleViewSource;
import com.jc.oa.common.permission.annotation.Masked;
import com.jc.oa.supplier.SupplierErrorCode;
import com.jc.oa.supplier.dto.SupplierAgreementView;
import com.jc.oa.supplier.dto.SupplierRowView;
import com.jc.oa.supplier.dto.SupplierSections;
import com.jc.oa.supplier.entity.SupBankAccountEntity;
import com.jc.oa.supplier.entity.SupChangeLogEntity;
import com.jc.oa.supplier.entity.SupChangeReqEntity;
import com.jc.oa.supplier.entity.SupContactEntity;
import com.jc.oa.supplier.entity.SupExpEntity;
import com.jc.oa.supplier.entity.SupExtDataEntity;
import com.jc.oa.supplier.entity.SupFileEntity;
import com.jc.oa.supplier.entity.SupSupplierEntity;
import com.jc.oa.supplier.mapper.SupBankAccountMapper;
import com.jc.oa.supplier.mapper.SupChangeLogMapper;
import com.jc.oa.supplier.mapper.SupChangeReqMapper;
import com.jc.oa.supplier.mapper.SupContactMapper;
import com.jc.oa.supplier.mapper.SupExpMapper;
import com.jc.oa.supplier.mapper.SupExtDataMapper;
import com.jc.oa.supplier.mapper.SupFileMapper;
import com.jc.oa.supplier.mapper.SupSupplierMapper;
import com.jc.oa.supplier.mapper.SupplierAccountRefMapper;
import com.jc.oa.supplier.mapper.SupplierAccountRefMapper.SharedAccountRef;
import com.jc.oa.supplier.mapper.SupplierDeleteRefMapper;
import com.jc.oa.supplier.mapper.SupplierDeleteRefMapper.OpenBillAccountRef;
import com.jc.oa.common.base.MasterDeleteSupport;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Predicate;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import com.jc.oa.common.base.OaTexts;
import static com.jc.oa.common.base.OaTexts.firstNonBlank;
import com.jc.oa.supplier.mapping.SupplierMapping;

/**
 * 供应商读服务 —— bootstrap tables.suppliers 的唯一生产者 (契约 §1), 聚合嵌套全在行内。
 *
 * <p>组装规则 (严格照契约 §1 表格): id=S-00xx 定宽、状态 SMALLINT→中文、revShare/taxRate
 * 拼 %、附件六分组按 sup_file.kind 归一 (size 字节→KB)、accounts=关系表首条+载体溢出、
 * changeReqs fields JSONB 直出、logs 读侧倒序 (A8)。排序 (A8): suppliers 按主档 id ASC。</p>
 */
@Transactional(readOnly = true)
@Service
@RequiredArgsConstructor
public class SupplierQueryService {

    /** 扩展载体 biz_object (sys_field_data 内本域命名空间, 与字段配置域互不撞名) */
    /** 字面量单源 {@link SupplierConstants#EXT_BIZ} (public API 保形) */
    public static final String EXT_BIZ = SupplierConstants.EXT_BIZ;

    private final SupSupplierMapper supplierMapper;
    private final SupContactMapper contactMapper;
    private final SupBankAccountMapper accountMapper;
    private final SupFileMapper fileMapper;
    private final SupExpMapper expMapper;
    private final SupChangeReqMapper changeReqMapper;
    private final SupChangeLogMapper changeLogMapper;
    private final SupExtDataMapper extDataMapper;
    private final SupplierAccountRefMapper accountRefMapper;
    private final SupplierDeleteRefMapper deleteRefMapper;
    private final SupplierAgreementQuery agreementQuery;
    private final PermissionPolicy policy;
    private final RoleViewSource roleViews;

    /** bootstrap 用: 全量供应商聚合行 (注解 View 直出, FA2 面 1), 创建时间倒序 + id 倒序稳定 (批次6.5 裁决) */
    public List<SupplierRowView> rows() {
        List<SupSupplierEntity> suppliers = supplierMapper.selectList(Wrappers.<SupSupplierEntity>lambdaQuery()
                .orderByDesc(SupSupplierEntity::getCreatedAt).orderByDesc(SupSupplierEntity::getId));
        Set<Long> pending = pendingSupplierIds();
        boolean supplierView = roleViews.current().supplierSession();
        Map<Long, String> nicks = nicknames();
        Map<Long, String> accts = accounts();
        List<SharedAccountRef> activeAccounts = supplierView ? List.of() : accountRefMapper.activeBankAccounts();
        Map<Long, List<OpenBillAccountRef>> openBillsBySup = groupOpenBills(deleteRefMapper.allOpenBillAccounts());
        List<SupplierRowView> out = new ArrayList<>(suppliers.size());
        for (SupSupplierEntity s : suppliers) {
            out.add(rowOf(s, loaders(s.getId(), nicks, accts, activeAccounts,
                    openBillsBySup.getOrDefault(s.getId(), List.of())), pending.contains(s.getId())));
        }
        return out;
    }

    /** 写端点返回体: 与 rows 同一套映射, 单行版 (前端「重注该行」用) */
    public SupplierRowView rowOf(long id) {
        SupSupplierEntity s = SupplierErrorCode.NOT_FOUND.require(supplierMapper.selectById(id));
        boolean pending = deleteRefMapper.existsPending(MasterDeleteSupport.FORM_TYPE,
                MasterDeleteSupport.probe(MasterDeleteSupport.TARGET_SUPPLIER, String.valueOf(id)));
        boolean supplierView = roleViews.current().supplierSession();
        List<SharedAccountRef> activeAccounts = supplierView ? List.of() : accountRefMapper.activeBankAccounts();
        return rowOf(s, loaders(id, nicknames(), accounts(), activeAccounts,
                deleteRefMapper.openBillAccounts(id)), pending);
    }

    /** 按档案编号取主档 (缺/编号非法 → SUP-0002), 写服务共用入口 */
    public SupSupplierEntity requireRow(String code) {
        Long id = SupplierMapping.parseCode(code);
        return SupplierErrorCode.NOT_FOUND.require(id == null ? null : supplierMapper.selectById(id));
    }

    /** 按主键取主档 (缺 → SUP-0002) */
    public SupSupplierEntity requireRow(long id) {
        return SupplierErrorCode.NOT_FOUND.require(supplierMapper.selectById(id));
    }

    /** 该档有无待商务确认的变更单 (门户登录待完善档分支: 已提交待确认 vs 未提交/已驳回, B6b) */
    public boolean hasPendingChange(long supplierId) {
        return changeReqMapper.selectCount(Wrappers.<SupChangeReqEntity>lambdaQuery()
                .eq(SupChangeReqEntity::getSupplierId, supplierId)
                .eq(SupChangeReqEntity::getState, SupplierConstants.REQ_PENDING)) > 0;
    }

    /** 审批在途删除的供应商 id 集 (form_type=2130 status=1 且目标类型=supplier) */
    private Set<Long> pendingSupplierIds() {
        Set<Long> ids = new HashSet<>();
        for (String ext : deleteRefMapper.pendingExts(MasterDeleteSupport.FORM_TYPE)) {
            if (MasterDeleteSupport.TARGET_SUPPLIER.equals(MasterDeleteSupport.targetTypeOf(ext))) {
                Long id = OaTexts.longOr(MasterDeleteSupport.targetIdOf(ext), null);
                if (id != null) {
                    ids.add(id);
                }
            }
        }
        return ids;
    }

    /** 单行聚合 (私有装载器闭包, 供 rows/rowOf 共用) */
    private SupplierRowView rowOf(SupSupplierEntity s, Loaders l, boolean deletePending) {
        boolean pending = Integer.valueOf(SupplierConstants.ARCHIVE_STATUS_PENDING).equals(s.getStatus());
        SupplierAgreementView primary = l.agreements.stream().filter(SupplierAgreementView::def)
                .findFirst().orElse(l.agreements.isEmpty() ? null : l.agreements.getFirst());
        return new SupplierRowView(SupplierMapping.code(s.getId()),
                OaTexts.text(s.getName()), SupplierMapping.stateText(s.getStatus()),
                pending ? EMPTY : SupplierMapping.typeText(s.getTeamType()),
                OaTexts.text(s.getCategory()), Boolean.TRUE.equals(s.getOverseas()),
                OaTexts.text(s.getLegalName()),
                OaTexts.text(s.getRegisterCountry()),
                OaTexts.text(s.getRegisterAddress()),
                SupplierMapping.outNum(s.getRegisteredCapital()),
                SupplierMapping.date(s.getFoundedOn()), SupplierMapping.date(s.getFirstCoopOn()),
                SupplierMapping.outNum(s.getLastYearRevenue()),
                pending ? EMPTY : SupplierMapping.pctText(s.getRevenueSharePct()),
                s.getHeadcount() == null ? 0 : s.getHeadcount(),
                OaTexts.text(s.getCreditCode()),
                SupplierMapping.date(s.getLicenseExpiry()),
                Boolean.TRUE.equals(s.getSpecialInvoice()),
                pending ? EMPTY : SupplierMapping.vatText(s.getVatRate()),
                Boolean.TRUE.equals(s.getCoopAgreement()),
                OaTexts.text(s.getTaxCreditLevel()),
                primary == null ? EMPTY : primary.agreementNo(),
                primary == null ? EMPTY : primary.signedOn(),
                OaTexts.text(firstNonBlank(s.getIdCardNo(), s.getPersonIdNo())),
                SupplierMapping.date(s.getLegalIdExpiry()),
                OaTexts.text(s.getPersonIdType()),
                OaTexts.text(s.getPersonIdNo()),
                SupplierMapping.date(s.getPersonIdExpiry()),
                SupplierMapping.date(s.getCreditReportExpiry()),
                sections(s, extData(s.getId()), l), deletePending);
    }

    private static final ObjectMapper JSON = new ObjectMapper()
            .setFilterProvider(new SimpleFilterProvider().setFailOnUnknownId(false)
                    .addFilter(PermissionConstants.FILTER_ID,
                            SimpleBeanPropertyFilter.serializeAll()));

    /** Map 桥 (变更 diff 链吃 Map 形状: save/change/portal 的 before 快照; bootstrap 不再用) */
    static Map<String, Object> toMap(SupplierRowView view) {
        return JSON.convertValue(view, new TypeReference<>() { });
    }

    /** 行聚合的嵌套段 (载体 tags + 五张子表 + 建档时间; 标量段之后原序追加, checkstyle 方法 40 行上限拆出;
     *  实例方法 —— 变更单/留痕两段的收窄谓词要吃请求身份, 静态喂不进) */
    private SupplierSections sections(SupSupplierEntity s, Map<String, Object> ext, Loaders l) {
        boolean supplierView = roleViews.current().supplierSession();
        SupplierRowAssembler.SupplierFileGroups files = SupplierRowAssembler.fileGroups(l.files);
        Map<Long, List<String>> boundBills = SupplierBankAccountGuard.boundBillsByAccount(l.accounts, l.openBills);
        return new SupplierSections(tags(ext), SupplierRowAssembler.contacts(l.contacts),
                SupplierRowAssembler.accounts(l.accounts, boundBills), files.bases(),
                files.licenseFiles(), files.legalIdFrontFiles(), files.legalIdBackFiles(),
                files.creditFiles(), files.taxFiles(), files.otherFiles(),
                SupplierRowAssembler.exps(l.exps),
                SupplierRowAssembler.changeReqs(l.reqs, l.accts, diffFieldVisible(), supplierView,
                        s.getId(), s.getName(), l.activeAccounts),
                SupplierRowAssembler.logs(l.logs, l.nicks, logFieldVisible(), supplierView),
                SupplierMapping.dateTime(s.getCreatedAt()), l.agreements);
    }

    /** 变更单/留痕字段级收窄谓词 (嵌套 JSONB 不吃 Jackson filter, 装配层统一按 resolve 判定) */
    private Predicate<String> diffFieldVisible() {
        RoleView role = roleViews.current();
        return key -> policy.resolve(BootstrapKeys.SUPPLIERS, key, role) != Masked.Mode.HIDE;
    }

    private Predicate<String> logFieldVisible() {
        RoleView role = roleViews.current();
        return label -> {
            String key = SupplierDiffService.labelToKey(label);
            return key == null || policy.resolve(BootstrapKeys.SUPPLIERS, key, role) != Masked.Mode.HIDE;
        };
    }

    /** 各子表一次装载 (rows 全量跑批共享 nicks/accts/activeAccounts/openBills; rowOf 单档同形) */
    private Loaders loaders(long id, Map<Long, String> nicks, Map<Long, String> accts,
            List<SharedAccountRef> activeAccounts, List<OpenBillAccountRef> openBills) {
        return new Loaders(
                contactMapper.selectList(Wrappers.<SupContactEntity>lambdaQuery()
                        .eq(SupContactEntity::getSupplierId, id).orderByAsc(SupContactEntity::getId)),
                accountMapper.selectList(Wrappers.<SupBankAccountEntity>lambdaQuery()
                        .eq(SupBankAccountEntity::getSupplierId, id).orderByAsc(SupBankAccountEntity::getId)),
                fileMapper.selectList(Wrappers.<SupFileEntity>lambdaQuery()
                        .eq(SupFileEntity::getSupplierId, id).orderByAsc(SupFileEntity::getId)),
                expMapper.selectList(Wrappers.<SupExpEntity>lambdaQuery()
                        .eq(SupExpEntity::getSupplierId, id)
                        .orderByAsc(SupExpEntity::getSortNo).orderByAsc(SupExpEntity::getId)),
                changeReqMapper.selectList(Wrappers.<SupChangeReqEntity>lambdaQuery()
                        .eq(SupChangeReqEntity::getSupplierId, id)
                        .orderByDesc(SupChangeReqEntity::getInitiatedAt).orderByDesc(SupChangeReqEntity::getId)),
                changeLogMapper.selectList(Wrappers.<SupChangeLogEntity>lambdaQuery()
                        .eq(SupChangeLogEntity::getSupplierId, id)
                        .orderByDesc(SupChangeLogEntity::getCreatedAt).orderByAsc(SupChangeLogEntity::getId)),
                agreementQuery.views(id),
                nicks, accts, activeAccounts, openBills);
    }

    private static Map<Long, List<OpenBillAccountRef>> groupOpenBills(List<OpenBillAccountRef> rows) {
        Map<Long, List<OpenBillAccountRef>> out = new LinkedHashMap<>();
        if (rows == null) {
            return out;
        }
        for (OpenBillAccountRef r : rows) {
            if (r.supplierId() != null) {
                out.computeIfAbsent(r.supplierId(), k -> new ArrayList<>()).add(r);
            }
        }
        return out;
    }

    /** 审批人账号反查 map (V61: reviewer_id→username, 同 nicknames 套路) */
    private Map<Long, String> accounts() {
        Map<Long, String> accts = new LinkedHashMap<>();
        for (SupplierAccountRefMapper.AcctRef row : accountRefMapper.accounts()) {
            if (row.uid() != null && row.acct() != null) {
                accts.put(row.uid(), row.acct());
            }
        }
        return accts;
    }

    private Map<Long, String> nicknames() {
        Map<Long, String> nicks = new LinkedHashMap<>();
        for (SupplierAccountRefMapper.NickRef row : accountRefMapper.nicknames()) {
            if (row.uid() != null && row.nick() != null) {
                nicks.put(row.uid(), row.nick());
            }
        }
        return nicks;
    }

    /** 扩展载体行 (biz_object='supplier'; 缺行归空 Map) */
    public Map<String, Object> extData(long supplierId) {
        SupExtDataEntity row = extDataMapper.selectOne(Wrappers.<SupExtDataEntity>lambdaQuery()
                .eq(SupExtDataEntity::getBizObject, EXT_BIZ)
                .eq(SupExtDataEntity::getBizId, supplierId)
                .orderByAsc(SupExtDataEntity::getId).last(OaConstants.SQL_LIMIT_ONE));
        return row == null ? new LinkedHashMap<>() : SupplierMapping.parseMap(row.getData());
    }

    /** 载体 tags (seed 数据源; save 快照未列, 恒原样透传) */
    public static List<Object> tags(Map<String, Object> ext) {
        return ext.get(SupplierConstants.TAGS) instanceof List<?> list ? new ArrayList<>(list) : new ArrayList<>();
    }

    private record Loaders(List<SupContactEntity> contacts, List<SupBankAccountEntity> accounts,
            List<SupFileEntity> files, List<SupExpEntity> exps, List<SupChangeReqEntity> reqs,
            List<SupChangeLogEntity> logs, List<SupplierAgreementView> agreements,
            Map<Long, String> nicks, Map<Long, String> accts,
            List<SharedAccountRef> activeAccounts, List<OpenBillAccountRef> openBills) {
    }
}
