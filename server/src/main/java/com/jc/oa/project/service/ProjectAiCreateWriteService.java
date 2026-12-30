package com.jc.oa.project.service;

import com.jc.oa.project.dto.ProjectRowView;
import com.jc.oa.project.dto.ProjectSaveRequest;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * 项目域 AI 窄写门面: 只开放 create(ProjectSaveRequest), 内部直委 {@link ProjectWriteService#create}
 * (业务校验单源); 跨域消费域 ai, 已在 DomainFacadeTest.FACADE_ALLOWLIST 带评审注释登记。
 */
@Service
@RequiredArgsConstructor
public class ProjectAiCreateWriteService {

    private final ProjectWriteService writeService;

    /** 复用项目 create 全链 (事务与业务校验原样) */
    @Transactional
    public ProjectRowView create(ProjectSaveRequest req) {
        return writeService.create(req);
    }
}
