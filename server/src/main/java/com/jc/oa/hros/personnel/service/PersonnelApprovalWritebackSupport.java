package com.jc.oa.hros.personnel.service;

import com.jc.oa.common.base.OaTexts;
import com.jc.oa.common.base.handler.OaJsonb;
import com.jc.oa.hros.approval.event.ApprovalApprovedInput;
import com.jc.oa.hros.org.util.OrgIdUtils;
import com.jc.oa.hros.personnel.PersonnelConstants;
import java.util.Map;
import org.springframework.stereotype.Component;

/**
 * 人事审批回写公共件 (审批完结联动刀 2026-11-04): 四 handler 共用的事件载荷解析 ——
 * 事件 ext (人事侧发起单据恒带 employeeId, 审批中心独立发起可有可无) 与缺省折算,
 * 无状态纯解析, 闸与留痕归各 handler。
 */
@Component
class PersonnelApprovalWritebackSupport {

    /** 事件 ext → Map (空 = 空 Map) */
    Map<String, Object> extOf(ApprovalApprovedInput event) {
        return OaTexts.hasText(event.ext()) ? OaJsonb.readMap(event.ext()) : Map.of();
    }

    /** ext.employeeId (缺/不可折 = null, 调用方留痕跳过) */
    Long employeeIdOf(Map<String, Object> ext) {
        return OrgIdUtils.parseOrNull(OaTexts.text(ext.get(PersonnelConstants.EXT_KEY_EMPLOYEE_ID)));
    }

    /** ext 值 → Integer (数值/数字串皆收, 其余 null) */
    static Integer intOf(Object raw) {
        if (raw == null) {
            return null;
        }
        return OaTexts.intOr(OaTexts.trim(String.valueOf(raw)), null);
    }
}
