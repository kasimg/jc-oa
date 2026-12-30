package com.jc.oa.project.dto;

import com.jc.oa.common.permission.RowIdView;
import java.util.List;

/**
 * 供应商分组出参 ({sup, items}, supplier_id 分组 id ASC)。
 * 分组行实现 {@link RowIdView} 供 self 白名单归属裁行 (FA2 面 4): parties 元素在记录形
 * projects 行内不再走 sup 键查, 由本口自报档案编号 —— 与 Map 行 parties[].sup 同值同形。
 */
public record ProjectPartyView(String sup, List<ProjectItemView> items, Boolean supAccount) implements RowIdView {

    @Override
    public Object rowId() {
        return sup;
    }
}
