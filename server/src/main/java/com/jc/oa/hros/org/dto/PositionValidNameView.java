package com.jc.oa.hros.org.dto;

import java.util.List;

/**
 * POST /api/org/position/valid-exist-name 出参 (原站 {is_valid,exist_objs[]})。
 * isValid 语义照原站实测: true = 查到了同名行 (前端据此提示「岗位名称已经存在」或引导还原),
 * false = 无同名可用; existObjs 行 {id,name,status} 供前端区分启用/停用。
 */
public record PositionValidNameView(
        boolean isValid,
        List<ExistObj> existObjs) {

    /** 同名岗位投影行 (status 1=启用 / 2=停用) */
    public record ExistObj(Long id, String name, Integer status) {
    }
}
