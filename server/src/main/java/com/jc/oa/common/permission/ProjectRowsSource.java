package com.jc.oa.common.permission;

import java.util.List;

/**
 * projects 全量行取数口 (B1a bootstrap 退役基建, {@link RoleViewSource} 同款接口套路):
 * 单键读闸算 ④ 连带判据 (projectScopeKeys 行裁) 需要 projects 全量行集 —— 聚合路径取自
 * contributor.tables(), 端点路径经本口, 两口必须同一数据源 ({@code ProjectQueryService.rows()}),
 * 分叉 = 行裁漂移。实现落 project 域 ..controller.. 包 (分层门禁: common 不许直依赖
 * ..service.., 同 contributor 先例)。
 */
public interface ProjectRowsSource {

    /** projects 全量行 (未窄化原样, 与聚合 contributors 输出同源) */
    List<?> projectRows();
}
