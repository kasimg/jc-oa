package com.jc.oa.project.service;

import com.jc.oa.common.base.OaConstants;
import com.jc.oa.common.base.OaTexts;
import com.jc.oa.inquiry.service.InquiryProjectUnlinkWriteService;
import com.jc.oa.project.ProjectConstants;
import com.jc.oa.project.entity.PrjProjectEntity;
import com.jc.oa.project.mapper.PrjCustomerRefMapper;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

/**
 * 换客户成功后的旧关联解除与客户变更留痕 (ADR 0014 / ticket 05-06).
 * 校验闸 (ProjectCustomerLockValidator) 只管判定与请求归一, 跨域写与审计组装独立在此.
 */
@Component
@RequiredArgsConstructor
public class ProjectCustomerChangeWriter {

    private final PrjCustomerRefMapper customerRefs;
    private final ProjectContractUnlinkHandler contractUnlink;
    private final InquiryProjectUnlinkWriteService inquiryUnlink;

    /** 换客户成功后解除原客户合同/询报价与本项目的关联 (同事务; 先询报价后合同, 任一步失败整体回滚) */
    public void unlinkOldLinks(PrjProjectEntity current) {
        if (current.getCustomerId() == null) {
            return;
        }
        inquiryUnlink.unlinkProject(current.getCustomerId(), current.getId());
        contractUnlink.unlinkProject(current.getCustomerId(), current.getCode());
    }

    /** 换客户留痕: 原/新客户显示名 + 人读文案 (只查这两个客户, 不扫全量客户) */
    public Trail trail(PrjProjectEntity current, Long target) {
        List<Long> ids = new ArrayList<>(2);
        if (current.getCustomerId() != null) {
            ids.add(current.getCustomerId());
        }
        if (target != null && !ids.contains(target)) {
            ids.add(target);
        }
        Map<Long, String> names = new LinkedHashMap<>();
        if (!ids.isEmpty()) {
            for (PrjCustomerRefMapper.CustomerNameRef ref : customerRefs.customerNamesByIds(ids)) {
                if (ref.id() != null) {
                    String name = OaTexts.text(ref.name());
                    names.put(ref.id(), name.isEmpty() ? OaTexts.text(ref.shortName()) : name);
                }
            }
        }
        String from = display(current.getCustomerId(), names);
        String to = display(target, names);
        return new Trail(from, to,
                String.format(ProjectConstants.FMT_NAME_CHANGE, ProjectConstants.LABEL_CUSTOMER, from, to));
    }

    /** 维护留痕文案与列: 换客户时前置客户变更并带原/新客户名, 未换客户沿用原人员/计价文案 */
    public LogEntry logEntry(PrjProjectEntity current, Long target, boolean customerChanged,
            List<String> personnelChanges, String pricingDetail) {
        Trail trail = customerChanged ? trail(current, target) : null;
        List<String> changes = personnelChanges;
        if (trail != null) {
            changes = new ArrayList<>(personnelChanges.size() + 1);
            changes.add(trail.detail());
            changes.addAll(personnelChanges);
        }
        return new LogEntry(trail == null ? null : trail.from(), trail == null ? null : trail.to(),
                ProjectPersonnel.mergeDetail(changes, pricingDetail));
    }

    private static String display(Long customerId, Map<Long, String> names) {
        if (customerId == null) {
            return OaConstants.DASH;
        }
        return names.getOrDefault(customerId, String.valueOf(customerId));
    }

    public record Trail(String from, String to, String detail) {
    }

    public record LogEntry(String from, String to, String detail) {
    }
}
