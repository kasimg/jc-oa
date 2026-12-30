package com.jc.oa.base.service;

import com.jc.oa.base.BaseConstants;
import com.jc.oa.base.mapping.BaseMapping;
import com.jc.oa.base.mapper.BaseInfoMapper;
import com.jc.oa.common.base.OaTexts;
import com.jc.oa.hros.datascope.OrgDataScopeService;
import java.util.List;
import java.util.stream.Collectors;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * 基地读服务 (行集; 开支列不进列表 —— 报表端点 level=base 是权威, 列表只保档案轻快)。
 */
@Transactional(readOnly = true)
@Service
@RequiredArgsConstructor
public class BaseInfoQueryService {

    private final BaseInfoMapper baseMapper;
    private final OrgDataScopeService dataScope;

    /** 基地行集 (数据域随行; kw 编码/节点名模糊) */
    public List<BaseMapping.BaseInfoView> bases(String kw) {
        var visible = dataScope.visibleDeptIdsOrNull();
        String deptCsv = visible == null ? null
                : visible.stream().map(String::valueOf).collect(Collectors.joining(BaseConstants.SEPARATOR_CSV));
        return baseMapper.search(deptCsv, OaTexts.blankToNull(OaTexts.trim(kw))).stream()
                .map(BaseMapping::baseInfo)
                .toList();
    }
}
