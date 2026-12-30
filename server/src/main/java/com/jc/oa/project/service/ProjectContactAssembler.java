package com.jc.oa.project.service;

import com.jc.oa.common.base.OaTexts;
import com.jc.oa.project.dto.ProjectContactView;
import com.jc.oa.project.mapper.PrjCustomerRefMapper;
import com.jc.oa.project.mapping.ProjectMapping;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * 项目行客户对接人装配 (V295): 库内存对接人 id 字符串数组, 读侧按 id 现查姓名并过滤悬空。
 * 列表行 (bootstrap rows) 与详情行 (rowOf) 走同一套拼装; 300 行上限倒逼自
 * {@link ProjectQueryService} 拆出 (与 ProjectLogAssembler 同款纯静态拆分)。
 */
final class ProjectContactAssembler {

    private ProjectContactAssembler() {
    }

    /** 客户对接人投影: id → name; 软删行查询已滤, null id/name 跳过 */
    static Map<Long, String> names(List<PrjCustomerRefMapper.CustomerContactRef> refs) {
        Map<Long, String> out = new LinkedHashMap<>();
        for (PrjCustomerRefMapper.CustomerContactRef row : refs) {
            if (row.id() != null && row.name() != null) {
                out.put(row.id(), row.name());
            }
        }
        return out;
    }

    /** id 数组 (JSONB) → 行: 解析成功且 map 有姓名才出 (悬空过滤); id 照全局约定出字符串 */
    static List<ProjectContactView> rows(String json, Map<Long, String> names) {
        List<ProjectContactView> out = new ArrayList<>();
        for (String id : ProjectMapping.nameList(json)) {
            String name = names.get(OaTexts.longOr(id, null));
            if (name != null) {
                out.add(new ProjectContactView(OaTexts.text(id), name));
            }
        }
        return out;
    }
}