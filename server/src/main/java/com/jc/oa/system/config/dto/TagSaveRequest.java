package com.jc.oa.system.config.dto;

import jakarta.validation.constraints.NotBlank;
import java.util.List;
import com.jc.oa.system.config.dto.TagValueView;

/**
 * 标签维护保存入参 (全量覆写语义): cat=标签分类显示名 (即 tag_ 前缀字典类型的 dict_name),
 * values=该分类的新标签值全集 (顺序即展示顺序)。空列表 = 清空该分类。
 */
public record TagSaveRequest(
        @NotBlank(message = "标签分类不能为空") String cat,
        List<TagValueView> values) {
}
