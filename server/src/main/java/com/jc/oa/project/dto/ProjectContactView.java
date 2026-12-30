package com.jc.oa.project.dto;

/**
 * 项目行客户对接人 (prj_project.customer_contacts → 前端 customerContacts 元素)。
 * 库内存对接人 id 字符串数组, 读侧按 id 现查姓名并过滤悬空 (软删/跨客户), 形状与客户侧
 * contacts 元素同构 (id 照全局 Long→String 约定出字符串)。
 */
public record ProjectContactView(String id, String name) {
}