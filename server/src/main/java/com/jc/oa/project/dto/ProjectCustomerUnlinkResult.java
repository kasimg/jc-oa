package com.jc.oa.project.dto;

import java.util.List;

/**
 * 换客户关联解除提示 (读侧按当前角色读取权限裁剪):
 * hasLinks = 是否存在原客户关联单据 (含无权查看详情者); docs = 可展示的可见单据清单.
 */
public record ProjectCustomerUnlinkResult(boolean hasLinks, List<ProjectCustomerUnlinkView> docs) {

    public static ProjectCustomerUnlinkResult none() {
        return new ProjectCustomerUnlinkResult(false, List.of());
    }
}
