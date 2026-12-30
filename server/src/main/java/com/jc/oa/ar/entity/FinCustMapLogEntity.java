package com.jc.oa.ar.entity;

import com.baomidou.mybatisplus.annotation.TableName;
import com.jc.oa.common.base.AppendOnlyEntity;
import lombok.Getter;
import lombok.Setter;

/**
 * 映射变更留痕 (V17 fin_cust_map_log, append-only; 原站「映射变更留痕」)。
 * custmap-add 落 CREATE / custmap-update 落 UPDATE; 读侧 bootstrap 不输出 (契约 §1 只出 {pdf,cust})。
 */
@Getter
@Setter
@TableName("fin_cust_map_log")
public class FinCustMapLogEntity extends AppendOnlyEntity {

    /** 映射 id (fin_cust_map.id) */
    private Long mapId;

    /** 动作: CREATE/UPDATE */
    private String action;

    /** 留痕详情 (如 新增映射 北京快手科技有限公司 → 快手) */
    private String detail;

    /** 操作人显示名快照 */
    private String operatorName;
}
