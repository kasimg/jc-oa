package com.jc.oa.project.service;

import com.jc.oa.common.base.OaTexts;
import com.jc.oa.common.base.handler.OaJsonb;
import com.jc.oa.common.permission.BootstrapKeys;
import com.jc.oa.common.permission.PermissionPolicy;
import com.jc.oa.common.permission.PointGate;
import com.jc.oa.common.permission.RoleView;
import com.jc.oa.inquiry.InquiryConstants;
import com.jc.oa.project.ProjectConstants;
import com.jc.oa.project.dto.ProjectCustomerUnlinkResult;
import com.jc.oa.project.dto.ProjectCustomerUnlinkView;
import com.jc.oa.project.entity.PrjProjectEntity;
import com.jc.oa.project.mapper.PrjCustomerUnlinkRefMapper;
import com.jc.oa.project.mapper.PrjCustomerUnlinkRefMapper.ContractRef;
import com.jc.oa.project.mapper.PrjCustomerUnlinkRefMapper.InquiryRef;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * 换客户旧关联提示读服务 (ticket 06): 原客户合同/成交询报价是否关联本项目 +
 * 当前角色有权读取的可见单据清单. 关联本身不触发锁定; 无权读取该类单据时只留布尔不泄露详情.
 */
@Transactional(readOnly = true)
@Service
@RequiredArgsConstructor
public class ProjectCustomerUnlinkQueryService {

    private final PrjCustomerUnlinkRefMapper unlinkRef;
    private final PermissionPolicy permissionPolicy;
    private final PointGate pointGate;

    Map<Long, ProjectCustomerUnlinkResult> unlinkHints(List<PrjProjectEntity> projects, RoleView role) {
        Map<Long, ProjectCustomerUnlinkResult> out = new LinkedHashMap<>();
        if (projects.isEmpty()) {
            return out;
        }
        List<Long> customerIds = projects.stream().map(PrjProjectEntity::getCustomerId)
                .filter(Objects::nonNull).distinct().toList();
        List<Long> projectIds = projects.stream().map(PrjProjectEntity::getId).toList();
        List<ContractRef> contracts = customerIds.isEmpty() ? List.of()
                : unlinkRef.contractsForCustomers(customerIds);
        List<InquiryRef> inquiries = unlinkRef.inquiriesForProjects(projectIds);
        Map<Long, List<ContractRef>> contractMap = contractsByProject(projects, contracts);
        Map<Long, List<InquiryRef>> inquiryMap = inquiriesByProject(projects, inquiries);
        boolean canContract = mayRead(BootstrapKeys.CONTRACTS, role);
        boolean canInquiry = mayRead(InquiryConstants.READ_KEY, role)
                && pointGate.holds("act:inquiry.view");
        for (PrjProjectEntity p : projects) {
            out.put(p.getId(), hintOf(contractMap.getOrDefault(p.getId(), List.of()),
                    inquiryMap.getOrDefault(p.getId(), List.of()), canContract, canInquiry));
        }
        return out;
    }

    private static Map<Long, List<ContractRef>> contractsByProject(List<PrjProjectEntity> projects,
            List<ContractRef> contracts) {
        Map<String, PrjProjectEntity> byCode = new LinkedHashMap<>();
        for (PrjProjectEntity p : projects) {
            byCode.put(p.getCode(), p);
        }
        Map<Long, List<ContractRef>> out = new LinkedHashMap<>();
        for (ContractRef c : contracts) {
            for (String code : OaJsonb.readStrList(c.projectIds())) {
                PrjProjectEntity p = byCode.get(code);
                if (p != null && Objects.equals(p.getCustomerId(), c.customerId())) {
                    out.computeIfAbsent(p.getId(), k -> new ArrayList<>()).add(c);
                }
            }
        }
        return out;
    }

    private static Map<Long, List<InquiryRef>> inquiriesByProject(List<PrjProjectEntity> projects,
            List<InquiryRef> inquiries) {
        Map<Long, PrjProjectEntity> byId = new LinkedHashMap<>();
        for (PrjProjectEntity p : projects) {
            byId.put(p.getId(), p);
        }
        Map<Long, List<InquiryRef>> out = new LinkedHashMap<>();
        for (InquiryRef q : inquiries) {
            PrjProjectEntity p = byId.get(q.projectId());
            if (p != null && Objects.equals(p.getCustomerId(), q.customerId())) {
                out.computeIfAbsent(p.getId(), k -> new ArrayList<>()).add(q);
            }
        }
        return out;
    }

    private static ProjectCustomerUnlinkResult hintOf(List<ContractRef> cs, List<InquiryRef> qs,
            boolean canContract, boolean canInquiry) {
        List<ProjectCustomerUnlinkView> docs = new ArrayList<>();
        if (canContract) {
            addContracts(docs, cs);
        }
        if (canInquiry) {
            addInquiries(docs, qs);
        }
        return new ProjectCustomerUnlinkResult(!cs.isEmpty() || !qs.isEmpty(), List.copyOf(docs));
    }

    private static void addContracts(List<ProjectCustomerUnlinkView> docs, List<ContractRef> cs) {
        for (ContractRef c : cs) {
            docs.add(new ProjectCustomerUnlinkView(ProjectConstants.UNLINK_KIND_CONTRACT,
                    OaTexts.text(c.no()), OaTexts.text(c.name())));
        }
    }

    private static void addInquiries(List<ProjectCustomerUnlinkView> docs, List<InquiryRef> qs) {
        for (InquiryRef q : qs) {
            docs.add(new ProjectCustomerUnlinkView(ProjectConstants.UNLINK_KIND_INQUIRY,
                    String.format(InquiryConstants.FMT_CODE, q.id()), inquiryDocName(q)));
        }
    }

    private boolean mayRead(String readKey, RoleView role) {
        return role != null && !role.supplierSession() && permissionPolicy.readable(readKey, role);
    }

    private static String inquiryDocName(InquiryRef q) {
        String type = OaTexts.text(q.dataType());
        String stage = OaTexts.text(q.stage());
        if (type.isEmpty()) {
            return stage;
        }
        return stage.isEmpty() ? type : type + " · " + stage;
    }
}
