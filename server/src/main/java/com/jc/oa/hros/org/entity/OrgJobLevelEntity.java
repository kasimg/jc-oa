package com.jc.oa.hros.org.entity;

import com.baomidou.mybatisplus.annotation.TableName;
import com.jc.oa.common.base.BaseEntity;
import lombok.Getter;
import lombok.Setter;

/**
 * 职级 (V100 hros_job_level, V127 升级三层) —— 通道 → 分组 → 职级, 职级自带职等 grade (1..100)。
 * series/series_name/level_no 是兼容镜像列: 旧平铺读口与旧前端弹窗仍按「序列 × 档级」读写,
 * 老数据原值保留; 新三层写口只写 channel_id/group_id/grade, 镜像列留空。
 */
@Getter
@Setter
@TableName("hros_job_level")
public class OrgJobLevelEntity extends BaseEntity {

    /** 职级名称 (如 初级/中级/高级) */
    private String name;

    /** 职级编码 (未删行内全局唯一) */
    private String code;

    /** 序列标识 (短码, 如 P/M) */
    private String series;

    /** 序列显示名 (如 专业序列) */
    private String seriesName;

    /** 序列内档级序号 (兼容镜像列, 新写口留空) */
    private Integer levelNo;

    /** 职等 1..100 (原站 add 必填 grade, §7.5) */
    private Integer grade;

    /** 所属通道 id (hros_job_channel, 新写口必填) */
    private Long channelId;

    /** 所属分组 id (hros_job_group, 可空 = 直挂通道) */
    private Long groupId;

    /** 全局排序 */
    private Integer sort;
}
