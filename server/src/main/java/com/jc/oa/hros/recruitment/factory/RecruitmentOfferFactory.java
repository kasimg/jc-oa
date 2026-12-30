package com.jc.oa.hros.recruitment.factory;

import com.jc.oa.common.base.OaTexts;
import com.jc.oa.common.base.OaTime;
import com.jc.oa.hros.recruitment.RecruitmentConstants;
import com.jc.oa.hros.recruitment.RecruitmentErrorCode;
import com.jc.oa.hros.recruitment.dto.RecruitmentOfferSaveRequest;
import com.jc.oa.hros.recruitment.entity.RecruitmentOfferEntity;
import java.math.BigDecimal;
import java.time.LocalDate;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

/**
 * Offer 写路径造行与格式闸单源 (红线 E20; 体量独立成厂: RecruitmentFactory 逼近 300 行上限,
 * Checkstyle FileLength 强制拆分, 同域第二 Factory 登记)。
 * 状态/发出时间不在此赋值 —— 待发态与流转只经 WriteService 动作端点改
 * (同「档位只经 transition」「开关只经 toggle」纪律);
 * candidateId 数字闸复用 RecruitmentFactory.requireId (REC-1013);
 * 薪资字符串构造 BigDecimal (红线 5): 非数字/负值/越界 0~999999.99/超两位小数拒 REC-1074;
 * 预计入职日与有效期严格 yyyy-MM-dd (OaTime.parseDate 单源, 空或非法 REC-1073)。
 */
@Component
@RequiredArgsConstructor
public class RecruitmentOfferFactory {

    /** 薪资金额上限 (词面进域常量, BigDecimal 字符串构造) */
    private static final BigDecimal SALARY_MAX = new BigDecimal(RecruitmentConstants.OFFER_SALARY_MAX_TEXT);

    private final RecruitmentFactory recruitmentFactory;

    /** Offer 实体 (新增/编辑共用造行; 档位闸/查重闸留 WriteService 现查) */
    public RecruitmentOfferEntity offer(RecruitmentOfferSaveRequest req) {
        RecruitmentOfferEntity o = new RecruitmentOfferEntity();
        o.setCandidateId(recruitmentFactory.requireId(req.candidateId()));
        o.setSalaryText(OaTexts.text(OaTexts.trim(req.salaryText())));
        o.setSalaryAmount(requireSalary(req.salaryAmount()));
        o.setEntryDate(requireDate(req.entryDate()));
        o.setValidUntil(requireDate(req.validUntil()));
        o.setRemark(OaTexts.blankToNull(OaTexts.trim(req.remark())));
        return o;
    }

    /** 薪资金额闸 (字符串入参显式拒非数字形态 REC-1074, 不吃参数级绑定错误) */
    private BigDecimal requireSalary(String raw) {
        String text = OaTexts.text(OaTexts.trim(raw));
        BigDecimal amount;
        try {
            amount = new BigDecimal(text);
        } catch (NumberFormatException e) {
            throw RecruitmentErrorCode.OFFER_SALARY_INVALID.of(text);
        }
        if (amount.signum() < 0 || amount.compareTo(SALARY_MAX) > 0
                || amount.scale() > RecruitmentConstants.OFFER_SALARY_MAX_SCALE) {
            throw RecruitmentErrorCode.OFFER_SALARY_INVALID.of(text);
        }
        return amount;
    }

    /** Offer 日期闸 (必填; 空或非法 yyyy-MM-dd 拒 REC-1073) */
    private LocalDate requireDate(String raw) {
        LocalDate date = OaTexts.hasText(raw) ? OaTime.parseDate(raw) : null;
        if (date == null) {
            throw RecruitmentErrorCode.OFFER_DATE_INVALID.of(OaTexts.text(OaTexts.trim(raw)));
        }
        return date;
    }
}
