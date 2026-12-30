package com.jc.oa.hros.recruitment.entity;

import com.baomidou.mybatisplus.annotation.TableName;
import com.jc.oa.common.base.BaseEntity;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;
import lombok.Getter;
import lombok.Setter;

/**
 * Offer 签发 (V116 hros_rec_offer)。候选人 50 录用档的平行实体 —— 八档漏斗单链零改动,
 * 51 已发Offer / 52 待入职两档仍不进漏斗 (recruitment.md 回填差异登记)。
 * 〔自研定案〕状态五档词面自研: 原站 offer_status「待回复1/已接受2/已失效3/已拒绝4」〔包〕
 * 与本仓「待发/已发待接受/已接受/已拒绝/已撤回」的对应: 待发是发布前草稿位 (原站单发端点未取证),
 * 「失效」改「撤回」显式动作化; 已接受/已拒绝/已撤回为终局定格 (不可编辑 REC-1075、不可再动作 REC-1076)。
 * 一人同时至多一张有效 offer (待发或未回收, partial unique 兜底 + 代码闸 REC-1072);
 * 撤回后重新签发 = 新行, 不建 parent 重发链 (YAGNI)。
 * 联动: 候选人 50→53 已入职须存在已接受 offer (REC-1077, 照面试前置闸 REC-1066 手法); 50→54 放弃不设闸。
 * 模板渲染/邮件短信触达/候选人自助回执门户不做。
 */
@Getter
@Setter
@TableName("hros_rec_offer")
public class RecruitmentOfferEntity extends BaseEntity {

    /** 候选人 (hros_rec_candidate; 编辑不换挂靠, 换候选人须撤回重签〔自研定案〕) */
    private Long candidateId;

    /** 薪资文案 (总包/口径自由文本, 展示主位) */
    private String salaryText;

    /** 薪资金额 (BigDecimal, 红线 5; 禁 double/float) */
    private BigDecimal salaryAmount;

    /** 预计入职日 */
    private LocalDate entryDate;

    /** Offer 有效期截止日 (超期不自动失效〔自研定案: 原站失效动作未取证〕) */
    private LocalDate validUntil;

    /** 状态 (1 待发 / 2 已发待接受 / 3 已接受 / 4 已拒绝 / 5 已撤回, DB CHECK 限定值域) */
    private Integer status;

    /** 发出时间 (send 时落 OaTime.now, 待发态为空) */
    private LocalDateTime sentAt;

    /** 候选人回复意见 (accept/decline 登记时写, 可空) */
    private String opinion;

    /** HR 签发备注 (可空) */
    private String remark;
}
