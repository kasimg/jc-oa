package com.jc.oa.ai.service;

import com.jc.oa.ai.dto.AiProjectItemRequest;
import com.jc.oa.ai.dto.AiProjectItemView;
import com.jc.oa.ai.mapping.AiProjectFailureMapping;
import com.jc.oa.ai.mapper.AiProjectRefMapper;
import com.jc.oa.common.base.OaTexts;
import com.jc.oa.common.web.BizException;
import com.jc.oa.project.dto.ProjectRowView;
import com.jc.oa.project.dto.ProjectSaveRequest;
import com.jc.oa.project.mapping.ProjectMapping;
import com.jc.oa.project.service.ProjectAiCreateWriteService;
import java.util.List;
import org.springframework.stereotype.Component;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * AI 项目写链执行器: 经 project 窄写门面走 REQUIRES_NEW 事务; preview 成功后回滚 (零副作用) 复用全部业务校验。
 */
@Component
public class AiProjectCreateRunner {

    private final ProjectAiCreateWriteService writeService;
    private final TransactionTemplate template;
    private final AiProjectRefMapper projectRefs;

    public AiProjectCreateRunner(ProjectAiCreateWriteService writeService,
            PlatformTransactionManager transactionManager, AiProjectRefMapper projectRefs) {
        this.writeService = writeService;
        this.projectRefs = projectRefs;
        this.template = new TransactionTemplate(transactionManager);
        this.template.setPropagationBehavior(TransactionDefinition.PROPAGATION_REQUIRES_NEW);
    }

    /** 提交创建 (独立 REQUIRES_NEW 事务, 异常只回滚本项) */
    public ProjectRowView create(ProjectSaveRequest req) {
        return template.execute(status -> writeService.create(req));
    }

    /** 预检: 同 create 链后立即标记回滚, 零副作用且不复写业务校验 */
    public ProjectRowView preview(ProjectSaveRequest req) {
        return template.execute(status -> {
            ProjectRowView row = writeService.create(req);
            status.setRollbackOnly();
            return row;
        });
    }

    /** 业务异常 → 逐项结果 (候选池来自 ai 域只读投影, 固定安全句) */
    public AiProjectItemView translate(AiProjectItemRequest item, BizException e) {
        Long customerId = OaTexts.longOr(OaTexts.trim(item.customerId()), null);
        List<String> owners = customerId == null ? List.of()
                : ProjectMapping.csvNameList(projectRefs.customerOwners(customerId));
        List<String> assistants = ProjectMapping.normalizeExternal(projectRefs.assistantNames());
        return AiProjectFailureMapping.itemOf(item, e, owners, assistants);
    }
}
