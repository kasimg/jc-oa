package com.jc.oa.project.service.support;

import com.jc.oa.common.base.OaTexts;
import com.jc.oa.project.ProjectConstants;
import com.jc.oa.project.ProjectErrorCode;
import com.jc.oa.project.dto.ProjectSaveRequest;
import com.jc.oa.project.entity.PrjPricingEntity;
import com.jc.oa.project.mapper.PrjDictRefMapper;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import org.springframework.util.CollectionUtils;

/**
 * 项目计价行校验共享小件 (2026-12-16 发版 PMD 类圈复杂度拆分): 旧表单请求行
 * 完整/值域/环节三闸与阶段集合判定; 域内公开。
 */
public final class ProjectPricingLineSupport {

    private ProjectPricingLineSupport() {
    }

    /** 三层一级明细入参 stage ⊆ 项目执行环节集; 越界 → PRJ-0027 */
    public static void assertLineStages(List<String> stages, List<ProjectSaveRequest.PricingLine> lines) {
        if (CollectionUtils.isEmpty(lines)) {
            return;
        }
        Set<String> set = stageSet(stages);
        if (set.isEmpty()) {
            throw ProjectErrorCode.STAGES_REQUIRED.of();
        }
        for (ProjectSaveRequest.PricingLine line : lines) {
            assertStageInSet(OaTexts.text(line.stage()), set, ProjectErrorCode.STAGE_OUTSIDE);
        }
    }

    /** 完整性闸·请求行侧 (create/update 共用, 先于环节闸 —— 行没填全谈不上越界): 不带行/空列表放行
     * (空数组 = 整段清空自身行, 与现状一致; update 漏带不判照 PRJ-0028 口径); 带行逐行查三键有文本,
     * 缺 → PRJ-0029 报第一个不完整行, 缺失字段中文名顿号连接 (照前端 label 逐字) */
    public static void assertLinesComplete(List<ProjectSaveRequest.Line> lines) {
        if (CollectionUtils.isEmpty(lines)) {
            return;
        }
        for (int i = 0; i < lines.size(); i++) {
            ProjectSaveRequest.Line line = lines.get(i);
            List<String> missing = new ArrayList<>();
            if (!OaTexts.hasText(line.type())) {
                missing.add(ProjectConstants.LABEL_LINE_TYPE);
            }
            if (!OaTexts.hasText(line.unit())) {
                missing.add(ProjectConstants.LABEL_LINE_UNIT);
            }
            if (!OaTexts.hasText(line.stage())) {
                missing.add(ProjectConstants.LABEL_LINE_STAGE);
            }
            if (!missing.isEmpty()) {
                throw ProjectErrorCode.PRICING_LINE_INCOMPLETE.of(i + 1,
                        String.join(ProjectConstants.SEP_DUNHAO, missing));
            }
        }
    }

    /** 值域闸·请求行侧 (create/update 共用, 完整性闸之后环节闸之前): 请求带行时逐行查 type ∈ dataType
     * 字典值集、unit ∈ unit 字典值集, 越界 → PRJ-0030 报第一个越界行 (照 PRJ-0029 行号从 1); stage 不走此闸
     * (项目环节值域由环节闸 0027 管)。比对口径: 字典值与行值各自 trim 后精确匹配。字典值集为空放行 ——
     * 字典是全局配置, 系统未初始化/未配不拦正常维护 (与环节闸「未配置环节拦」不同: 环节是项目自身数据) */
    public static void assertLinesInDict(PrjDictRefMapper dictMapper, List<ProjectSaveRequest.Line> lines) {
        if (CollectionUtils.isEmpty(lines)) {
            return;
        }
        Set<String> types = dictValues(dictMapper, ProjectConstants.DICT_TYPE_DATA_TYPE);
        Set<String> units = dictValues(dictMapper, ProjectConstants.DICT_TYPE_UNIT);
        for (int i = 0; i < lines.size(); i++) {
            ProjectSaveRequest.Line line = lines.get(i);
            assertInDict(types, line.type(), i + 1, ProjectConstants.LABEL_LINE_TYPE);
            assertInDict(units, line.unit(), i + 1, ProjectConstants.LABEL_LINE_UNIT);
        }
    }

    /** 空值跳过 (归 PRJ-0029 完整性闸口径, 闸序在本闸之前, 这里防御不放错文案); 值集空放行 (javadoc 口径) */
    public static void assertInDict(Set<String> allowed, String raw, int lineNo, String label) {
        if (allowed.isEmpty()) {
            return;
        }
        String value = OaTexts.trim(raw);
        if (value.isEmpty() || allowed.contains(value)) {
            return;
        }
        throw ProjectErrorCode.PRICING_LINE_VALUE_NOT_IN_DICT.of(lineNo, label, value);
    }

    /** 字典值集 (trim 后收, 空白值丢弃 —— 拿空白当可选值没有意义) */
    private static Set<String> dictValues(PrjDictRefMapper mapper, String dictType) {
        Set<String> out = new HashSet<>();
        for (String value : mapper.values(dictType)) {
            if (value != null && !value.isBlank()) {
                out.add(OaTexts.trim(value));
            }
        }
        return out;
    }

    /** 环节闸·请求行侧 (create/update 共用): 不带行 = 放行 (环节空本身合法); 带行则集合非空 (PRJ-0026)
     * 且每行 stage 非空并 ∈ 集合 (PRJ-0027, 报首个越界值, 照 PRJ-0024 先例) */
    public static void assertLinesInStages(List<String> stages, List<ProjectSaveRequest.Line> lines) {
        if (CollectionUtils.isEmpty(lines)) {
            return;
        }
        Set<String> set = stageSet(stages);
        if (set.isEmpty()) {
            throw ProjectErrorCode.STAGES_REQUIRED.of();
        }
        for (ProjectSaveRequest.Line line : lines) {
            assertStageInSet(OaTexts.text(line.stage()), set, ProjectErrorCode.STAGE_OUTSIDE);
        }
    }

    /** 环节闸·库行侧 (update 漏带 pricing 时对库里有自身行判): 行 stage ∈ merged 集合 (PRJ-0028, 报首个被引用环节) */
    public static void assertRowsInStages(List<String> stages, List<PrjPricingEntity> rows) {
        if (rows.isEmpty()) {
            return;
        }
        Set<String> set = stageSet(stages);
        for (PrjPricingEntity row : rows) {
            assertStageInSet(OaTexts.text(row.getStage()), set, ProjectErrorCode.STAGE_IN_USE);
        }
    }

    /** 先拦空再查 ∈ —— 防环节集合含空串脏值时绕过; 空值原样进文案 (呈现「」) 照 PRJ-0024 组合键先例 */
    private static void assertStageInSet(String stage, Set<String> set, ProjectErrorCode error) {
        if (!OaTexts.hasText(stage) || !set.contains(stage)) {
            throw error.of(stage);
        }
    }

    private static Set<String> stageSet(List<String> stages) {
        return stages == null ? Set.of() : new HashSet<>(stages);
    }
}
