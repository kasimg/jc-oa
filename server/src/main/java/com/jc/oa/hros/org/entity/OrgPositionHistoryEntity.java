package com.jc.oa.hros.org.entity;

import com.baomidou.mybatisplus.annotation.TableName;
import com.jc.oa.common.base.BaseEntity;
import lombok.Getter;
import lombok.Setter;

/**
 * 岗位变更留痕行 (V131 hros_position_history)。
 * 只插不改 (append-only): content 为中文一句, 操作人姓名写时落进正文
 * (原站 job_title/history/list 行形态, §7.3/§7.1); created_at 即 add_dt 毫秒来源。
 */
@Getter
@Setter
@TableName("hros_position_history")
public class OrgPositionHistoryEntity extends BaseEntity {

    /** 岗位 id */
    private Long jobTitleId;

    /** 中文一句 (含操作人姓名快照) */
    private String content;
}
