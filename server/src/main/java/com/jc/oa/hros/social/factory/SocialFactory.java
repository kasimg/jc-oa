package com.jc.oa.hros.social.factory;

import com.jc.oa.common.base.OaTexts;
import com.jc.oa.hros.org.util.OrgIdUtils;
import com.jc.oa.hros.social.SocialConstants;
import com.jc.oa.hros.social.SocialErrorCode;
import com.jc.oa.hros.social.dto.SocialRecordSaveRequest;
import com.jc.oa.hros.social.entity.SocialRecordEntity;
import com.jc.oa.hros.social.enums.SocialFundKindEnum;
import com.jc.oa.hros.social.enums.SocialRecordStatusEnum;
import java.math.BigDecimal;
import java.math.RoundingMode;
import org.springframework.stereotype.Component;

/**
 * 社保域写路径实体造行与格式闸单源 (红线 E20: new + set 住 factory/)。
 * 格式闸 (年月/险种枚举/状态枚举/金额) 在此收口; 员工存在性、同月同险种查重等 DB 闸
 * 留在 WriteService (同 PayrollFactory 分工)。
 * 金额未传回落口径: null = 新增落 DB 默认 0 / 编辑 updateById 空列不覆盖保留原值 (同薪酬)。
 * 〔台账桩裁剪〕无缴费比例/基数上下限联动校验 —— 只闸非负与列宽。
 */
@Component
public class SocialFactory {

    /** 缴纳记录实体 (新增/编辑共用; status 未传留 null 走上述回落口径) */
    public SocialRecordEntity record(SocialRecordSaveRequest req) {
        SocialRecordEntity r = new SocialRecordEntity();
        r.setEmployeeId(SocialErrorCode.ID_INVALID.require(
                OrgIdUtils.parseOrNull(req.employeeId())));
        r.setStatYear(requirePeriod(req.statYear(), SocialConstants.STAT_YEAR_MIN,
                SocialConstants.STAT_YEAR_MAX));
        r.setStatMonth(requirePeriod(req.statMonth(), 1, 12));
        SocialFundKindEnum kind = SocialErrorCode.KIND_INVALID
                .require(SocialFundKindEnum.ofCode(req.fundKind()));
        r.setFundKind(kind.code());
        r.setBaseAmount(requireAmount(req.baseAmount()));
        r.setCompanyAmount(requireAmount(req.companyAmount()));
        r.setPersonalAmount(requireAmount(req.personalAmount()));
        if (req.status() != null) {
            SocialRecordStatusEnum status = SocialRecordStatusEnum.ofCode(req.status());
            if (status == null || status == SocialRecordStatusEnum.STOPPED) {
                throw SocialErrorCode.STATUS_INVALID.of(OaTexts.text(req.status()));
            }
            r.setStatus(status.code());
        }
        return r;
    }

    /** 年月闸 (null/越界同折 SOC-1008, 出原值词面; 请求 @Min/@Max 契约闸之外的入口防御) */
    private int requirePeriod(Integer value, int min, int max) {
        if (value == null || value < min || value > max) {
            throw SocialErrorCode.PERIOD_INVALID.of(OaTexts.text(value));
        }
        return value;
    }

    /** 金额闸 (负数/超 NUMERIC(12,2) 列宽 SOC-1005; 统一分位标度) */
    private BigDecimal requireAmount(BigDecimal raw) {
        if (raw == null) {
            return null;
        }
        if (raw.signum() < 0 || raw.compareTo(SocialConstants.AMOUNT_MAX) > 0) {
            throw SocialErrorCode.AMOUNT_INVALID.of(raw.toPlainString(),
                    SocialConstants.AMOUNT_MAX.toPlainString());
        }
        return raw.setScale(SocialConstants.MONEY_SCALE, RoundingMode.HALF_UP);
    }
}
