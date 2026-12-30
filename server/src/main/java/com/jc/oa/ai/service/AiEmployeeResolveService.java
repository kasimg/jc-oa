package com.jc.oa.ai.service;

import com.jc.oa.ai.dto.AiEmployeeResolveItemView;
import com.jc.oa.ai.dto.AiEmployeeResolveRequest;
import com.jc.oa.ai.dto.AiEmployeeResolveView;
import com.jc.oa.ai.mapper.AiEmployeeRefMapper;
import com.jc.oa.ai.mapper.AiEmployeeRefMapper.EmployeeRow;
import com.jc.oa.ai.mapping.AiEmployeeMapping;
import com.jc.oa.common.base.OaConstants;
import com.jc.oa.common.role.RoleKeySource;
import com.jc.oa.hros.approval.ApprovalConstants;
import java.util.List;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * 员工批量匹配服务 (纯读, 零副作用): 池 = 启用内部非演示账号经 approvalCandidates 读键窄化,
 * 逐项按显示名精确匹配 + username 可选消歧, 逐项态/计数全走 {@link AiEmployeeMapping} 单源。
 */
@Transactional(readOnly = true)
@Service
@RequiredArgsConstructor
public class AiEmployeeResolveService {

    private final AiEmployeeRefMapper employeeRefs;
    private final AiAccessValidator access;
    private final RoleKeySource roleKeySource;

    /** 批量解析: 不可读整键不发时 access 抛 AI-0008 (HTTP 403 FORBIDDEN) */
    public AiEmployeeResolveView resolve(AiEmployeeResolveRequest req) {
        List<EmployeeRow> rows = access.readable(ApprovalConstants.KEY_CANDIDATES,
                employeeRefs.employees(OaConstants.DEMO_REMARK_PREFIX));
        RoleKeySource.RoleKeysSnapshot roles = roleKeySource.snapshot();
        List<AiEmployeeResolveItemView> items = req.items().stream()
                .map(item -> AiEmployeeMapping.itemOf(item.sourceRef(),
                        AiEmployeeMapping.hitsOf(rows, item.name(), item.username()), roles))
                .toList();
        return AiEmployeeMapping.viewOf(items);
    }
}
