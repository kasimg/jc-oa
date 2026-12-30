package com.jc.oa.hros.org.entity;

import com.baomidou.mybatisplus.annotation.TableName;
import com.jc.oa.common.base.BaseEntity;
import lombok.Getter;
import lombok.Setter;

/**
 * 工作区域变更留痕行 (V130 hros_work_area_history)。
 * 只插不改 (append-only 语义): content 为中文一句, 操作人显示名写时快照;
 * created_at 即原站 action_dt 毫秒来源。
 */
@Getter
@Setter
@TableName("hros_work_area_history")
public class OrgWorkAreaHistoryEntity extends BaseEntity {

    /** 工作区域 id */
    private Long areaId;

    /** 中文一句 (含操作人姓名快照) */
    private String content;

    /** 动作类型 (create / rename, 原站值型不可观测) */
    private String actionType;

    /** 操作人显示名快照 (原站行 action_name) */
    private String actionName;
}
