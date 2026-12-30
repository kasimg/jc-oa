package com.jc.oa.project.dto;

/**
 * 换客户将解除的原客户关联单据 (仅当前角色有权读取的合同/询报价记录).
 * kind = contract / inquiry; code/name 为单据编号与展示名.
 */
public record ProjectCustomerUnlinkView(String kind, String code, String name) {
}
