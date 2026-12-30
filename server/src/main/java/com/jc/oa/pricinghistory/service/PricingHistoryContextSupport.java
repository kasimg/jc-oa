package com.jc.oa.pricinghistory.service;

import com.jc.oa.common.base.OaTexts;
import com.jc.oa.pricinghistory.PricingHistoryConstants;
import com.jc.oa.pricinghistory.entity.PricingHistoryEntity;
import com.jc.oa.pricinghistory.mapper.PricingHistoryRefMapper;
import com.jc.oa.pricinghistory.mapper.PricingHistoryRefMapper.CustomerRef;
import com.jc.oa.pricinghistory.mapper.PricingHistoryRefMapper.ProjectRef;
import java.util.List;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

/**
 * 历史计价台账归属上下文 (项目/客户/行业/负责人/PM 快照): 写入口只按 id 补齐当时快照,
 * 缺失的归属显式加入 missing, 不用当前配置回填旧记录.
 */
@Component
@RequiredArgsConstructor
public class PricingHistoryContextSupport {

    private final PricingHistoryRefMapper refMapper;

    /** 归属上下文快照; 未查到的字段为空白 */
    public record Context(Long projectId, String projectCode, String projectName, String industry,
            String owner, String pm, Long customerId, String customerName) {

        public static Context empty() {
            return new Context(null, "", "", "", "", "", null, "");
        }
    }

    /** 按项目补齐项目/客户/行业/负责人/PM 快照 */
    public Context ofProject(Long projectId) {
        if (projectId == null) {
            return Context.empty();
        }
        ProjectRef project = refMapper.project(projectId);
        if (project == null) {
            return new Context(projectId, "", "", "", "", "", null, "");
        }
        CustomerRef customer = project.customerId() == null ? null : refMapper.customer(project.customerId());
        String customerName = customer == null ? "" : OaTexts.text(customer.name());
        String industry = customer == null ? "" : OaTexts.text(customer.industry());
        String owner = customer == null ? "" : OaTexts.text(customer.bizOwner());
        if (!OaTexts.hasText(owner)) {
            owner = OaTexts.text(project.bizOwner());
        }
        Long customerId = customer != null ? customer.id() : project.customerId();
        return new Context(project.id(), OaTexts.text(project.code()), OaTexts.text(project.name()),
                industry, owner, OaTexts.text(project.pm()), customerId, customerName);
    }

    /** 按客户补齐客户/行业/负责人 (未立项询价用) */
    public Context ofCustomer(Long customerId, String customerName) {
        CustomerRef customer = customerId == null ? null : refMapper.customer(customerId);
        if (customer == null) {
            return new Context(null, "", "", "", "", "", customerId, OaTexts.text(customerName));
        }
        return new Context(null, "", "", OaTexts.text(customer.industry()),
                OaTexts.text(customer.bizOwner()), "", customer.id(), OaTexts.text(customer.name()));
    }

    public void apply(PricingHistoryEntity entity, Context ctx) {
        entity.setProjectId(ctx.projectId());
        entity.setProjectCode(ctx.projectCode());
        entity.setProjectName(ctx.projectName());
        entity.setIndustry(ctx.industry());
        // 执行侧负责人跟项目 PM; 客户侧跟客户归属商务
        boolean execSide = PricingHistoryConstants.SIDE_EXECUTION.equals(entity.getSide());
        entity.setOwner(execSide && OaTexts.hasText(ctx.pm()) ? ctx.pm() : ctx.owner());
        entity.setPm(ctx.pm());
        entity.setCustomerId(ctx.customerId());
        entity.setCustomerName(ctx.customerName());
    }

    /** 缺失归属显式标记: 项目/行业/负责人/客户档案任一未知即入 missing */
    public void addMissing(List<String> missing, Context ctx) {
        if (ctx.projectId() == null) {
            add(missing, PricingHistoryConstants.MISSING_PROJECT);
        }
        if (!OaTexts.hasText(ctx.industry())) {
            add(missing, PricingHistoryConstants.MISSING_INDUSTRY);
        }
        if (!OaTexts.hasText(ctx.owner())) {
            add(missing, PricingHistoryConstants.MISSING_OWNER);
        }
        if (ctx.customerId() == null && !OaTexts.hasText(ctx.customerName())) {
            add(missing, PricingHistoryConstants.MISSING_CUSTOMER_ARCHIVE);
        }
    }

    public static void add(List<String> missing, String code) {
        if (code != null && !missing.contains(code)) {
            missing.add(code);
        }
    }
}
