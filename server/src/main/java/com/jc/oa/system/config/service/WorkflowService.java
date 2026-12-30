package com.jc.oa.system.config.service;

import com.jc.oa.system.SystemConstants;
import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.jc.oa.system.config.SysConfigErrorCode;
import com.jc.oa.system.config.entity.SysWorkflowEntity;
import com.jc.oa.system.config.mapper.SysWorkflowMapper;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import com.jc.oa.common.base.OaTexts;

/**
 * 自定义工作流服务 (系统配置-自定义工作流页签的数据面, 契约 docs/api-contracts/system.md §1.3)。
 *
 * <p>只读: 原站该页「不提供任何编辑入口」(节点与角色由代码保证), 本仓照抄故无写端点。
 * 前端当前渲染写死的 SYS_FLOWS, 本键贡献出来供 /flowdef 只读总览与后续域复用。</p>
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class WorkflowService {

    private final SysWorkflowMapper workflowMapper;
    private final ObjectMapper objectMapper;

    public List<Map<String, Object>> list() {
        return workflowMapper.selectList(Wrappers.<SysWorkflowEntity>lambdaQuery()
                .orderByAsc(SysWorkflowEntity::getId)).stream().map(this::toRow).toList();
    }

    /** {id, code, biz, name, nodes[], enabled} —— nodes 原样透出 JSONB (保留存储键序) */
    private Map<String, Object> toRow(SysWorkflowEntity row) {
        Map<String, Object> out = new LinkedHashMap<>();
        out.put(SystemConstants.WF_ID, row.getId());
        out.put(SystemConstants.WF_CODE, row.getCode());
        out.put(SystemConstants.WF_BIZ, row.getBiz());
        out.put(SystemConstants.NAME, row.getName());
        out.put(SystemConstants.WF_NODES, readNodes(row));
        out.put(SystemConstants.WF_ENABLED, Boolean.TRUE.equals(row.getEnabled()));
        return out;
    }

    private Object readNodes(SysWorkflowEntity row) {
        if (!OaTexts.hasText(row.getNodes())) {
            return List.of();
        }
        try {
            return objectMapper.readValue(row.getNodes(),
                    new TypeReference<List<Map<String, Object>>>() {
                    });
        } catch (JsonProcessingException e) {
            throw SysConfigErrorCode.WORKFLOW_PARSE_BAD.of(row.getCode(), e.getMessage());
        }
    }
}
