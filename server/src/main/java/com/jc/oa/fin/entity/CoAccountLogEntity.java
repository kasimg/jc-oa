package com.jc.oa.fin.entity;

import com.baomidou.mybatisplus.annotation.TableName;
import com.jc.oa.common.base.AppendOnlyEntity;
import lombok.Getter;
import lombok.Setter;

/**
 * 公司账户变更留痕 (V18 co_account_log, append-only: 永不 UPDATE/DELETE, CI grep 挡)。
 * 一次保存里每变一个字段落一行 (V18 注释「操作人/字段/原值→新值」); 主行删除后历史行保留
 * (审计语义), 只是读键按 live 主行聚合、不再出现。
 *
 * <p>V18 只给了单列 detail (VARCHAR 500) 承载「字段/原值→新值」三元组, 本仓落 JSON
 * {@code {"field":"公司主体","from":"a","to":"b"}} (读侧宽容解析, 坏 JSON 时 field 退显原文);
 * 新建行的首条留痕 field=新建、to=「主体 · 银行 · 账号」, 与前端 mock 首条留痕同句。</p>
 */
@Getter
@Setter
@TableName("co_account_log")
public class CoAccountLogEntity extends AppendOnlyEntity {

    /** 归属的 co_account.id (物理主键; 删除后成孤儿行, 保留) */
    private Long accountId;

    /** 三元组 JSON: {"field","from","to"} (V18 单列 detail, JSON 落法见类注) */
    private String detail;

    /** 操作人显示名 (会话 nickname, 服务端取, 不信前端) */
    private String operatorName;
}
