package com.jc.oa.hros.recruitment.entity;

import com.baomidou.mybatisplus.annotation.TableName;
import com.jc.oa.common.base.BaseEntity;
import lombok.Getter;
import lombok.Setter;

/**
 * 漏斗状态流转留痕 (V110 hros_rec_stage_log)。append-only: 代码侧只有 insert,
 * 禁 UPDATE/DELETE (红线 D18); 建档登记行 from_status = NULL, 其后每跳一行 (from→to)。
 * 继承 BaseEntity 系审计列口径所致 (红线 D18b), deleted 列恒 false, 无删除路径。
 */
@Getter
@Setter
@TableName("hros_rec_stage_log")
public class RecruitmentStageLogEntity extends BaseEntity {

    /** 候选人 (hros_rec_candidate) */
    private Long candidateId;

    /** 流转前档位 (建档登记行 = NULL) */
    private Integer fromStatus;

    /** 流转后档位 */
    private Integer toStatus;

    /** 流转备注 (淘汰/放弃动因留痕位, 可空) */
    private String remark;
}
