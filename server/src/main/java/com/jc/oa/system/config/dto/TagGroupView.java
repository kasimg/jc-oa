package com.jc.oa.system.config.dto;

import java.util.List;
import com.jc.oa.system.config.dto.TagValueView;

/**
 * 标签分类一行 (写端点回灌用): cat=分类显示名, values=保存后的标签值全集。
 * 与抓包 DICT.tagVals 的分类同义, 但 values 显式带 {v,t} 以便前端把标识符一并回灌。
 */
public record TagGroupView(String cat, List<TagValueView> values) {
}
