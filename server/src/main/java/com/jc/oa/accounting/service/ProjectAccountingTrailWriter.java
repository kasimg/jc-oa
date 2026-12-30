package com.jc.oa.accounting.service;

import com.jc.oa.accounting.ProjectAccountingConstants;
import com.jc.oa.accounting.mapper.AccountingProjectRefMapper.ProjectRef;
import com.jc.oa.accounting.mapping.ProjectForecastMapping;
import com.jc.oa.common.base.OaTexts;
import com.jc.oa.common.base.OaTime;
import com.jc.oa.common.trail.dto.TrailActorInput;
import com.jc.oa.common.trail.dto.TrailChangesInput;
import com.jc.oa.common.trail.dto.TrailDocumentInput;
import com.jc.oa.common.trail.dto.TrailFieldChangeInput;
import com.jc.oa.common.trail.dto.TrailStatusInput;
import com.jc.oa.common.trail.service.BizTrailWriteService;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

/**
 * 项目经营核算统一业务留痕写出: 重算前后比对, 经营核算状态变化写状态流转, 金额/预估/缺失等
 * 字段变化写字段变更; 与业务变更同事务提交, 历史只追加; 单据类型属客户敏感侧 (非金额角色不发)。
 */
@Component
@RequiredArgsConstructor
public class ProjectAccountingTrailWriter {

    private final BizTrailWriteService trailWrite;

    /** 重算结果留痕 (before = 上次快照 map, 缺省空表 = 首次) */
    public void recordRecompute(ProjectRef project, Map<String, Object> before,
            Map<String, Object> after, String trigger) {
        String oldState = OaTexts.text(before.get("accountingState"));
        String newState = OaTexts.text(after.get("accountingState"));
        if (!oldState.equals(newState)) {
            trailWrite.recordStatusChange(new TrailStatusInput(doc(project), OaTime.today(),
                    "STATUS", TrailActorInput.currentUser(), OaTexts.trim(trigger),
                    ProjectForecastMapping.stateText(oldState),
                    ProjectForecastMapping.stateText(newState)));
        }
        List<TrailFieldChangeInput> changes = new ArrayList<>();
        for (Map.Entry<String, Object> entry : after.entrySet()) {
            String key = entry.getKey();
            if ("accountingState".equals(key)) {
                continue;
            }
            Object oldValue = before.get(key);
            Object newValue = entry.getValue();
            if (Objects.equals(oldValue, newValue)) {
                continue;
            }
            changes.add(TrailFieldChangeInput.of(key, ProjectForecastMapping.labelOf(key),
                    ProjectForecastMapping.trailValue(key, oldValue),
                    ProjectForecastMapping.trailValue(key, newValue)));
        }
        if (!changes.isEmpty()) {
            trailWrite.recordFieldChange(new TrailChangesInput(doc(project), OaTime.today(),
                    "UPDATE", TrailActorInput.currentUser(), OaTexts.trim(trigger), changes));
        }
    }

    private static TrailDocumentInput doc(ProjectRef project) {
        return new TrailDocumentInput(ProjectAccountingConstants.DOC_TYPE, project.pid(),
                OaTexts.text(project.pcode()), 1, OaTexts.text(project.pcode()),
                OaTexts.text(project.pname()), "", "");
    }
}
