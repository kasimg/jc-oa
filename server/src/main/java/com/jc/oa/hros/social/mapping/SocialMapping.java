package com.jc.oa.hros.social.mapping;

import com.jc.oa.common.base.OaTexts;
import com.jc.oa.hros.social.SocialConstants;
import com.jc.oa.hros.social.dto.SocialRecordView;
import com.jc.oa.hros.social.entity.SocialRecordEntity;
import com.jc.oa.hros.social.enums.SocialFundKindEnum;
import com.jc.oa.hros.social.enums.SocialRecordStatusEnum;

/**
 * 社保域读映射单源 (红线 E20: 纯函数单向 entity→view, 跨表反查参数化传入)。
 * 人名由调用方从员工维表带入, 缺失折空串 (同 PayrollMapping 口径);
 * 年月词面模板收编 SocialConstants.YM_TEXT_FORMAT (红线 21e, 禁散拼)。
 */
public final class SocialMapping {

    private SocialMapping() {
    }

    /** 缴纳记录行视图 (分页/写端点回显共用) */
    public static SocialRecordView recordView(SocialRecordEntity r, String employeeName) {
        return new SocialRecordView(r.getId(), r.getEmployeeId(), OaTexts.text(employeeName),
                r.getStatYear(), r.getStatMonth(),
                String.format(SocialConstants.YM_TEXT_FORMAT, r.getStatYear(), r.getStatMonth()),
                r.getFundKind(), SocialFundKindEnum.textOf(r.getFundKind()),
                r.getBaseAmount(), r.getCompanyAmount(), r.getPersonalAmount(),
                r.getStatus(), SocialRecordStatusEnum.textOf(r.getStatus()));
    }
}
