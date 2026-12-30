package com.jc.oa.accounting.service;

import com.jc.oa.accounting.dto.ProjectForecastRowView;
import com.jc.oa.accounting.mapper.AccountingProjectRefMapper;
import com.jc.oa.accounting.mapper.AccountingProjectRefMapper.ProjectRef;
import com.jc.oa.accounting.mapping.ProjectForecastMapping;
import com.jc.oa.accounting.service.ProjectAccountingSource.Snapshot;
import com.jc.oa.common.base.OaTexts;
import java.util.ArrayList;
import java.util.List;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * 项目全期预估与经营核算读服务: 按业务事实实时计算 (不依赖快照出数); 支持按项目编号单查
 * (读端点与写后回读共用) 或不传项目取全部非删项目; 行裁/字段脱敏在 ReadGate + Jackson 层。
 */
@Transactional(readOnly = true)
@Service
@RequiredArgsConstructor
public class ProjectForecastQueryService {

    private final ProjectAccountingSource source;
    private final AccountingProjectRefMapper projectRefMapper;

    /** 读口行集: project 空 = 全部非删项目, 否则单项目 (查无返回空表) */
    public List<ProjectForecastRowView> rows(String projectCode) {
        String code = OaTexts.trim(projectCode);
        if (OaTexts.hasText(code)) {
            ProjectRef project = projectRefMapper.byCode(code);
            if (project == null) {
                return List.of();
            }
            ProjectAccountingResult result = compute(project.pid());
            return result == null ? List.of() : List.of(ProjectForecastMapping.rowView(result));
        }
        List<ProjectForecastRowView> out = new ArrayList<>();
        for (ProjectRef project : projectRefMapper.allActive()) {
            ProjectAccountingResult result = compute(project.pid());
            if (result != null) {
                out.add(ProjectForecastMapping.rowView(result));
            }
        }
        return out;
    }

    /** 单项目回读 (写端点/重算共用; 项目不存在返回 null) */
    public ProjectForecastRowView rowOf(Long projectId) {
        ProjectAccountingResult result = compute(projectId);
        return result == null ? null : ProjectForecastMapping.rowView(result);
    }

    /** 单项目实时计算结果 (重算比对用; 项目不存在返回 null) */
    public ProjectAccountingResult compute(Long projectId) {
        if (projectId == null) {
            return null;
        }
        Snapshot snap = source.load(projectId);
        return snap == null ? null : ProjectAccountingCalcSupport.compute(snap);
    }
}
