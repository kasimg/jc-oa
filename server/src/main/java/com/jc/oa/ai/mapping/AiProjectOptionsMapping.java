package com.jc.oa.ai.mapping;

import com.jc.oa.ai.dto.AiProjectOptionsView;
import com.jc.oa.ai.mapper.AiProjectOptionsRefMapper.CustomerStageRow;
import com.jc.oa.ai.mapper.AiProjectOptionsRefMapper.DictOptionRow;
import com.jc.oa.common.base.OaTexts;
import com.jc.oa.common.base.handler.OaJsonb;
import java.util.List;

/**
 * 项目业务选项读映射单源: stages JSON 解析 / 环节与字典行装配 (纯函数)。
 */
public final class AiProjectOptionsMapping {

    private AiProjectOptionsMapping() {
    }

    /** stages JSON 文本 → 去空白保序的字符串数组 (空/白 JSON 折空表) */
    public static List<String> stageStages(String json) {
        return OaJsonb.readStrList(json).stream()
                .map(OaTexts::trim)
                .filter(value -> !value.isEmpty())
                .toList();
    }

    /** 客户环节行 → 环节视图 (id 出字符串) */
    public static AiProjectOptionsView.CustomerStage stageOf(CustomerStageRow row) {
        return new AiProjectOptionsView.CustomerStage(String.valueOf(row.id()), row.name(),
                stageStages(row.stages()), row.sortNo());
    }

    /** 字典行 → 选项视图 */
    public static AiProjectOptionsView.DictOption dictOf(DictOptionRow row) {
        return new AiProjectOptionsView.DictOption(row.value(), row.label());
    }

    /** 三组行 → 选项壳 (行序由 SQL 序保证, 原样保序) */
    public static AiProjectOptionsView viewOf(List<CustomerStageRow> stages,
            List<DictOptionRow> dataTypes, List<DictOptionRow> units) {
        return new AiProjectOptionsView(
                stages.stream().map(AiProjectOptionsMapping::stageOf).toList(),
                dataTypes.stream().map(AiProjectOptionsMapping::dictOf).toList(),
                units.stream().map(AiProjectOptionsMapping::dictOf).toList());
    }
}
