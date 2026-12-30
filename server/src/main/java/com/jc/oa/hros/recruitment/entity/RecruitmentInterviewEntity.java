package com.jc.oa.hros.recruitment.entity;

import com.baomidou.mybatisplus.annotation.TableName;
import com.jc.oa.common.base.BaseEntity;
import java.time.LocalDateTime;
import lombok.Getter;
import lombok.Setter;

/**
 * 面试安排 (V114 hros_rec_interview)。一条 = 一轮面试〔自研定案: 原站 round/interviewCount
 * 多轮形态以「同候选人多条记录按时刻升序」等价表达, 不建轮次列 —— YAGNI, 红线 H〕。
 * way 形式码值照原站 interview_way 枚举 1 现场 / 2 电话 / 3 视频 (recruitment.md §2.4 〔包〕);
 * status 四档 1 待面 / 2 完成 / 3 爽约 / 4 取消为〔自研定案〕—— 原站新建/评价/签到族
 * 端点未取证 (§3.5〔待探测〕), 本仓只落「安排 + 结果登记 + 取消」三步,
 * 面试官多选、评价模板、签到码、邀约通知、日历冲突检测全部不做。
 * 状态流转纪律 (单源 RecruitmentInterviewStatusEnum): 待面态可改可取消,
 * finish 只从待面落完成/爽约并写 opinion, cancel 只从待面落取消 (定格态不可再变 REC-1065)。
 */
@Getter
@Setter
@TableName("hros_rec_interview")
public class RecruitmentInterviewEntity extends BaseEntity {

    /** 候选人 (hros_rec_candidate) */
    private Long candidateId;

    /** 面试时刻 (timestamptz 经全局 TimestamptzTypeHandler 折东八区墙钟, 同打卡时刻口径) */
    private LocalDateTime interviewAt;

    /** 形式 (1 现场 / 2 电话 / 3 视频, DB CHECK 限定值域) */
    private Integer way;

    /** 地点 / 会议链接 / 联系电话文案 (单列口径〔自研定案: 原站 interview_address 与视频链接分列,
     *  本仓按形式语义由前端提示词分流, 后端只留一个文本位〕) */
    private String place;

    /** 状态 (1 待面 / 2 完成 / 3 爽约 / 4 取消) */
    private Integer status;

    /** 结果意见 (完成/爽约登记时写, 可空) */
    private String opinion;

    /** 备注 (安排动因 / 取消原因留痕位, 可空) */
    private String remark;
}
