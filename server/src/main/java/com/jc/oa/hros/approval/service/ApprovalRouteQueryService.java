package com.jc.oa.hros.approval.service;

import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import com.jc.oa.common.base.OaConstants;
import com.jc.oa.hros.approval.dto.ApprovalRouteListView;
import com.jc.oa.hros.approval.dto.ApprovalRouteView;
import com.jc.oa.hros.approval.entity.ApprovalCustomTypeEntity;
import com.jc.oa.hros.approval.entity.ApprovalRouteEntity;
import com.jc.oa.hros.approval.mapper.ApprovalCustomTypeMapper;
import com.jc.oa.hros.approval.mapper.ApprovalRouteMapper;
import com.jc.oa.hros.approval.mapping.ApprovalMapping;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * 审批路由查询服务 (V145 建读轨; V163 刀A 起写口退役): 路由表进只读维护态,
 * 流程配置唯一写口 = flowdef/save (画布整树)。运行时「定义未建回退 route」仍消费
 * {@link #enabledRoutes}, 存量规则数据在新画布接管该型后自然冻结。
 */
@Transactional(readOnly = true)
@Service
@RequiredArgsConstructor
public class ApprovalRouteQueryService {

    private final ApprovalRouteMapper routeMapper;
    private final ApprovalCustomTypeMapper customTypeMapper;

    /**
     * 路由规则列表 (读端点消费): priority 升序, 默认分支沉底 (is_default 排尾), 分页不做
     * 〔自研定案: 每型规则量级演示口径全量行〕。类型名吃
     * {@link ApprovalMapping#typeTextOf} 单源 (自建型读库行名, 不再落空)。
     */
    public ApprovalRouteListView routeList(Integer formType) {
        Map<Integer, String> customNames = customNames();
        List<ApprovalRouteView> rows = routeMapper.selectList(
                        Wrappers.<ApprovalRouteEntity>lambdaQuery()
                                .eq(formType != null, ApprovalRouteEntity::getFormType, formType)
                                .orderByAsc(ApprovalRouteEntity::getIsDefault)
                                .orderByAsc(ApprovalRouteEntity::getPriority)
                                .orderByAsc(ApprovalRouteEntity::getId))
                .stream().map(r -> ApprovalMapping.routeView(r, customNames)).toList();
        return new ApprovalRouteListView(rows);
    }

    /** 自定义类型名映射 (formType→名; 类型名解析口共用, ArchUnit 零 Map 出参: 私有组装) */
    private Map<Integer, String> customNames() {
        return customTypeMapper.listAll().stream()
                .collect(Collectors.toMap(ApprovalCustomTypeEntity::getFormType,
                        t -> t.getName() == null ? OaConstants.EMPTY : t.getName(), (a, b) -> a));
    }

    /** 全型启用规则 (Resolver 消费; id 升序稳定) */
    public List<ApprovalRouteEntity> enabledRoutes(Integer formType) {
        return routeMapper.selectList(Wrappers.<ApprovalRouteEntity>lambdaQuery()
                .eq(ApprovalRouteEntity::getFormType, formType)
                .eq(ApprovalRouteEntity::getEnabled, true)
                .orderByAsc(ApprovalRouteEntity::getPriority));
    }
}
