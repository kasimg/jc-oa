package com.jc.oa.hros.recruitment.entity;

import com.baomidou.mybatisplus.annotation.TableField;
import com.baomidou.mybatisplus.annotation.TableName;
import com.jc.oa.common.base.BaseEntity;
import com.jc.oa.common.base.handler.JsonbTypeHandler;
import lombok.Getter;
import lombok.Setter;

/**
 * 招聘职位 (V114 hros_rec_job)。〔自研定案〕职位主数据复用 org 域 hros_position
 * (V100 岗位主档), 招聘侧只建这张轻量扩展表 —— 一岗位一条在招记录 (position_id 未删行内
 * partial unique, 写侧闸 REC-1052), 不在招聘域重建平行职位表 (原站 job_position 是独立实体
 * 挂 job_title_id 回指 orgs 岗系, 本仓取「扩展档」形态, 差异登记 recruitment.md 回填)。
 * title 是对外发布名 (可与岗位主档名不同), 空值由写侧回落岗位名;
 * recruiting 在招开关只经 /job/toggle 改 (save 不碰, 同候选人档位只经 transition 的纪律);
 * channel_ids JSONB 存投放渠道 id 字符串数组快照 (照考勤组 scope_* 手法, JsonbTypeHandler 直存 String)。
 */
@Getter
@Setter
@TableName(value = "hros_rec_job", autoResultMap = true)
public class RecruitmentJobEntity extends BaseEntity {

    /** 关联岗位 (hros_position, 逻辑外键; 未删行内唯一) */
    private Long positionId;

    /** 对外职位名称 */
    private String title;

    /** 招聘人数 (1~999) */
    private Integer headcount;

    /** 在招开关 (停招拦候选人新挂 REC-1055, 既有挂档不强制清退) */
    private Boolean recruiting;

    /** 职责与要求文案 (可空) */
    private String dutyRequire;

    /** 投放渠道 id 快照 (JSON 字符串数组; 渠道存在性写侧闸 REC-1056) */
    @TableField(value = "channel_ids", typeHandler = JsonbTypeHandler.class)
    private String channelIds;
}
