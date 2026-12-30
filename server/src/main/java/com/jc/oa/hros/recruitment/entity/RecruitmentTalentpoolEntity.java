package com.jc.oa.hros.recruitment.entity;

import com.baomidou.mybatisplus.annotation.TableName;
import com.jc.oa.common.base.BaseEntity;
import lombok.Getter;
import lombok.Setter;

/**
 * 人才库沉淀位 (V116 hros_rec_talentpool)。
 * 〔自研定案〕原站人才库是独立档案实体 (talent + talent_group 树形文件夹 + 激活/导入链〔包 §2.5〕),
 * 本仓简化为「终局档候选人沉淀位」—— 只许 32 初筛淘汰 / 43 未录 / 54 放弃 入池 (REC-1081),
 * 53 已入职转员工口径不归人才库; 一人一池位 (软删行不占位, 出池后可再入, REC-1082 + partial unique 兜底);
 * 入池时间 = created_at 单源 (不另建列); 入池备注 = 原站 candidate_record2talent「加入原因」位〔包〕。
 * 「转候选人重新跟进」不做 —— 漏斗不可逆纪律 (REC-1022) 下重新跟进无落点, 登记后置;
 * 文件夹树 / 简历文件导入 / 人才激活 / 批量关联职位全部不做 (recruitment.md 回填)。
 * tags 为字符串数组 JSONB 快照 (同 job.channel_ids 口径, 脏行展示折跳过)。
 */
@Getter
@Setter
@TableName("hros_rec_talentpool")
public class RecruitmentTalentpoolEntity extends BaseEntity {

    /** 候选人 (hros_rec_candidate; 只挂终局档, 出池 = 软删本行) */
    private Long candidateId;

    /** 标签数组 JSONB (字符串数组快照, 写侧归一去空/去重, 单项 ≤20 字 REC-1083) */
    private String tags;

    /** 入池备注 (沉淀动因留痕位, 可空) */
    private String remark;
}
