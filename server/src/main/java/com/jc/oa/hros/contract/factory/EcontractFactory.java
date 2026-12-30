package com.jc.oa.hros.contract.factory;

import com.jc.oa.common.base.OaTexts;
import com.jc.oa.common.base.OaTime;
import com.jc.oa.hros.contract.EcontractErrorCode;
import com.jc.oa.hros.contract.dto.EcontractSaveRequest;
import com.jc.oa.hros.contract.entity.EcontractEntity;
import com.jc.oa.hros.contract.enums.EcontractStatusEnum;
import com.jc.oa.hros.contract.enums.EcontractTermTypeEnum;
import com.jc.oa.hros.contract.enums.EcontractTypeEnum;
import com.jc.oa.hros.org.util.OrgIdUtils;
import java.time.LocalDate;
import org.springframework.stereotype.Component;

/**
 * 合同域写路径实体造行与格式闸单源 (红线 E20: new + set 住 factory/)。
 * 格式闸 (编号/类型枚举/期限与日期组合/id 数字) 在此收口; 编号查重、员工存在性等 DB 闸
 * 留在 WriteService (同 PayrollFactory 分工)。
 * 登记恒履行中 (status 不经客户端, 解除唯一入口 /terminate; 〔台账桩裁剪〕无签署/续签动作)。
 */
@Component
public class EcontractFactory {

    /** 合同实体 (新增/编辑共用; status 只在新增置履行中, 编辑保留原值由 WriteService 回填) */
    public EcontractEntity contract(EcontractSaveRequest req) {
        EcontractEntity c = new EcontractEntity();
        c.setEmployeeId(EcontractErrorCode.ID_INVALID.require(
                OrgIdUtils.parseOrNull(req.employeeId())));
        c.setContractNo(requireText(req.contractNo()));
        EcontractTypeEnum type = EcontractErrorCode.CONTRACT_TYPE_INVALID
                .require(EcontractTypeEnum.ofCode(req.contractType()));
        c.setContractType(type.code());
        EcontractTermTypeEnum term = EcontractErrorCode.TERM_TYPE_INVALID
                .require(EcontractTermTypeEnum.ofCode(req.termType()));
        c.setTermType(term.code());
        LocalDate start = requireDate(req.startDate());
        c.setStartDate(start);
        LocalDate end = parseEndDate(req.endDate());
        if (term == EcontractTermTypeEnum.TERM_FIXED && end == null) {
            throw EcontractErrorCode.FIXED_TERM_END_REQUIRED.of();
        }
        if (term == EcontractTermTypeEnum.TERM_OPEN && end != null) {
            throw EcontractErrorCode.OPEN_TERM_END_FORBIDDEN.of();
        }
        if (end != null && end.isBefore(start)) {
            throw EcontractErrorCode.DATE_RANGE_INVALID.of(dateText(end), dateText(start));
        }
        c.setEndDate(end);
        c.setStatus(EcontractStatusEnum.ACTIVE.code());
        c.setRemark(OaTexts.text(OaTexts.trim(req.remark())));
        return c;
    }

    /** 日期闸 (空/非法 CON-1006, 出原值词面; 宽容尾巴口径同招聘 applyDate) */
    public LocalDate requireDate(String raw) {
        LocalDate date = OaTime.parseDate(raw);
        if (date == null) {
            throw EcontractErrorCode.DATE_INVALID.of(OaTexts.text(OaTexts.trim(raw)));
        }
        return date;
    }

    /** 到期日解析 (可空语义: 空串 = 未填, 折 null 由期限组合闸裁决; 填了但非法 CON-1006) */
    private LocalDate parseEndDate(String raw) {
        String trimmed = OaTexts.text(OaTexts.trim(raw));
        if (!OaTexts.hasText(trimmed)) {
            return null;
        }
        return requireDate(trimmed);
    }

    /** 编号归一 (必填/≤50 由请求 @NotBlank/@Size 契约闸承担, 此处只收口 trim 语义) */
    private String requireText(String raw) {
        return OaTexts.text(OaTexts.trim(raw));
    }

    private String dateText(LocalDate date) {
        return date.format(OaTime.DATE);
    }
}
