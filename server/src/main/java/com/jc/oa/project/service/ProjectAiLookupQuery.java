package com.jc.oa.project.service;

import com.jc.oa.project.dto.ProjectRowView;
import java.util.List;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

/**
 * 项目域 AI 窄读门面: 只开放 rowOfCode(String), 内部直委 {@link ProjectQueryService#rowOfCode}
 * (与 GET /api/project/{id} 同一聚合行读口); 跨域消费域 ai, 已在 DomainFacadeTest.FACADE_ALLOWLIST
 * 带评审注释登记。
 */
@Service
@RequiredArgsConstructor
public class ProjectAiLookupQuery {

    private final ProjectQueryService queryService;

    /** 按项目编号取聚合行; 不存在/已删抛 PRJ-0001 (由消费域折叠为不可见) */
    public ProjectRowView rowOfCode(String code) {
        return queryService.rowOfCode(code);
    }

    /** 全量项目行 (AI 项目检索候选; 可见范围由消费域 ReadGate projects 收窄) */
    public List<ProjectRowView> rows() {
        return queryService.rows();
    }
}
