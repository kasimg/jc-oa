package com.jc.oa.hros.recruitment.entity;

import com.baomidou.mybatisplus.annotation.TableName;
import com.jc.oa.common.base.BaseEntity;
import java.time.LocalDate;
import lombok.Getter;
import lombok.Setter;

/**
 * 候选人 (V110 hros_rec_candidate)。口径照原站 = 投递记录而非自然人: 同一人可跨渠道
 * 多次建档, 同渠道同手机防撞档 (写侧闸 REC-1012 + partial unique 兜底, 软删行不占位)。
 * 〔自研定案〕职位挂靠走 position_id → org 域 hros_position (V114 深化第一刀, 与
 * hros_rec_job 同一坐标口径); intent_position 自由文本列保留不动, 存量行 position_id
 * 为 NULL —— 可空增量, 建档仍可只填文本 (原站 candidate_record 强挂 job_position 外键,
 * 本仓允许「先建档后补挂靠」的演示动线)。
 * status 漏斗档位见 RecruitmentStageEnum, 只许经 transition 动作改 (save 编辑不碰状态列)。
 */
@Getter
@Setter
@TableName("hros_rec_candidate")
public class RecruitmentCandidateEntity extends BaseEntity {

    /** 候选人姓名 */
    private String name;

    /** 手机 (11 位形态闸 REC-1011; 演示种子一律 199 虚号) */
    private String mobile;

    /** 意向职位 (自由文本; 深化第一刀起与新列并存, 存量行不回填) */
    private String intentPosition;

    /** 应聘职位 (hros_position, 可空; V114 ALTER 增列。〔自研定案〕挂的正是 org 岗位主档 ——
     *  招聘职位 hros_rec_job.position_id 同一坐标, 故职位筛选/挂档计数天然对齐;
     *  停用职位不可新挂 REC-1055, 无招聘扩展档不可挂 REC-1057) */
    private Long positionId;

    /** 来源渠道 (hros_rec_channel) */
    private Long channelId;

    /** 漏斗档位 (30/31/32/40/43/50/53/54, DB CHECK 限定值域) */
    private Integer status;

    /** 备注 (可空) */
    private String remark;

    /** 投递日期 (空 = 建档当日, 写侧默认 OaTime.today) */
    private LocalDate applyDate;
}
