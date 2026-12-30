package com.jc.oa.common.bootstrap;

import java.util.List;

/**
 * directory 目录键数据源 — bootstrap 顶层键通道 (tables 收窄链之外)。
 *
 * <p>directory 是全员通讯录口径 (启用内部账号), 任何登录会话同形下发, 不进
 * {@link com.jc.oa.common.permission.BootstrapNarrower} 角色收窄 —— 原站对供应商也发
 * directory (仅字段修剪, 门户期裁决另议, 见 permission-governance §2.3)。</p>
 *
 * <p>接口落 common、实现在 system 域: 分层门禁不允许 common 直接依赖 ..service..,
 * 链上只见本接口 (同 RoleViewSource 的注入套路)。消费方: 项目负责人 / 客户商务负责人 /
 * 资产领用人三处下拉 (一端点三消费, 批次 0.5/D1)。</p>
 */
public interface DirectorySource {

    /** 目录行 — 键名照原站抓包 directory 行子集; canBePm 与「负责人全员可选」定案相悖不发,
     *  roleBase/supplierId 零消费方不发 */
    record Row(String username, String displayName, String role, String roleName) {
    }

    /** 目录全量行, username ASC 定序 (消费方展示自排序) */
    List<Row> rows();
}
