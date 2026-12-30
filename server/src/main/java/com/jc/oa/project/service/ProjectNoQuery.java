package com.jc.oa.project.service;

import com.jc.oa.project.mapping.ProjectMapping;
import org.springframework.stereotype.Service;

/**
 * 项目供应商编号口径窗口 (2026-11-07 域边界从严刀期3包G): "S-" + 4 位零填充 id
 * (D-sup 口径) 的跨域开口 —— 消费域 ar (发票进项 customer 列) 与 settle
 * (结算单/付款许可编号、供应商显示列兜底) 经此取号, 不再各自拼格式或 import
 * project 常量/Mapping。纯委托 {@link ProjectMapping#supNo} (域内单源不动, 不改语义),
 * 无 DB, 只读。
 */
@Service
public class ProjectNoQuery {

    /** 供应商 id → 编号 "S-" + 4 位零填充 (D-sup 口径; null → 空串) */
    public String supNo(Long supplierId) {
        return ProjectMapping.supNo(supplierId);
    }
}
