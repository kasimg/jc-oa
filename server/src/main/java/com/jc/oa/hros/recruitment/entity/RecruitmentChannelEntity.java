package com.jc.oa.hros.recruitment.entity;

import com.baomidou.mybatisplus.annotation.TableName;
import com.jc.oa.common.base.BaseEntity;
import lombok.Getter;
import lombok.Setter;

/**
 * 招聘渠道 (V110 hros_rec_channel)。名称未删行内唯一 (写侧闸 REC-1002 + partial unique 兜底);
 * 〔自研裁剪〕原站渠道的 show_color 颜色列与外部招聘网站对接 (bello/6 站发布跳转) 一期不做,
 * 差异登记 recruitment.md 回填。停用渠道不可新挂候选人 (写侧闸), 已有挂档不强制清退。
 */
@Getter
@Setter
@TableName("hros_rec_channel")
public class RecruitmentChannelEntity extends BaseEntity {

    /** 渠道名 (未删行内唯一) */
    private String name;

    /** 启用开关 */
    private Boolean enabled;

    /** 展示排序 (小在前, 0~9999) */
    private Integer sortOrder;
}
