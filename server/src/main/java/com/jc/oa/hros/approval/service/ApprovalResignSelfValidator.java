package com.jc.oa.hros.approval.service;

import com.jc.oa.common.base.OaTexts;
import com.jc.oa.common.base.handler.OaJsonb;
import com.jc.oa.hros.approval.ApprovalErrorCode;
import com.jc.oa.hros.approval.ApprovalResignTexts;
import com.jc.oa.hros.approval.entity.ApprovalFormEntity;
import com.jc.oa.hros.approval.enums.ApprovalTypeEnum;
import com.jc.oa.hros.approval.mapper.ApprovalOrgRefMapper;
import java.util.LinkedHashMap;
import java.util.Map;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

/**
 * 离职本人发起闸 (刀⑤ D28/D42): 审批中心发起的离职单, 离职员工 = 当前发起人 ——
 * 客户端 ext.employeeId 传他人拒 APR-1141; 发起账号未绑花名册档案拒 APR-1140 (原句);
 * 原因文字 ≤200 服务端兜底 (APR-1143); 通过后权威写 ext (employeeId = 本人, leaveType = 1 主动,
 * 剔除原因类别 —— 本人发起不记类别 D31)。备注必填只在网页表单拦 (手机端表单字段留后继线, D8)。
 * 跨域受控发起 (人事单据发起审批) 不走本闸, 保留被动离职代发 (D30)。
 */
@Component
@RequiredArgsConstructor
public class ApprovalResignSelfValidator {

    private final ApprovalOrgRefMapper orgRefMapper;

    /** 发起/重提口调用: 校验并权威写入 ext (非离职型直接返回) */
    public void checkAndBind(ApprovalFormEntity form, Long applicant) {
        if (!Integer.valueOf(ApprovalTypeEnum.RESIGN.code()).equals(form.getFormType())) {
            return;
        }
        ApprovalOrgRefMapper.EmployeeDeptRow self = applicant == null ? null
                : orgRefMapper.deptOfApplicant(applicant);
        if (self == null) {
            throw ApprovalErrorCode.RESIGN_EMPLOYEE_UNBOUND.of();
        }
        Map<String, Object> ext = extOf(form);
        assertSelfMatches(ext, self);
        String remark = trimOrNull(ext.get(ApprovalResignTexts.EXT_KEY_REMARK));
        String desc = trimOrNull(ext.get(ApprovalResignTexts.EXT_KEY_LEAVE_REASON_DESC));
        requireDescLength(desc);
        bindExt(form, ext, self, remark, desc);
    }

    /** 客户端带的 employeeId 只能是本人 (代发/串号拒) */
    private static void assertSelfMatches(Map<String, Object> ext,
            ApprovalOrgRefMapper.EmployeeDeptRow self) {
        Object rawEmployee = ext.get(ApprovalResignTexts.EXT_KEY_EMPLOYEE_ID);
        if (rawEmployee != null
                && !String.valueOf(self.employeeId()).equals(String.valueOf(rawEmployee))) {
            throw ApprovalErrorCode.RESIGN_NOT_SELF.of();
        }
    }

    /** 原因说明长度闸 (超限拒) */
    private static void requireDescLength(String desc) {
        if (desc != null && desc.length() > ApprovalResignTexts.REASON_DESC_MAX) {
            throw ApprovalErrorCode.RESIGN_DESC_TOO_LONG.of();
        }
    }

    /** 权威回写 ext: 本人 employeeId + 自愿离职型 + 原因说明/备注 */
    private static void bindExt(ApprovalFormEntity form, Map<String, Object> ext,
            ApprovalOrgRefMapper.EmployeeDeptRow self, String remark, String desc) {
        ext.put(ApprovalResignTexts.EXT_KEY_EMPLOYEE_ID, String.valueOf(self.employeeId()));
        ext.put(ApprovalResignTexts.EXT_KEY_LEAVE_TYPE, ApprovalResignTexts.LEAVE_TYPE_VOLUNTARY);
        ext.remove(ApprovalResignTexts.EXT_KEY_LEAVE_REASON);
        putText(ext, ApprovalResignTexts.EXT_KEY_LEAVE_REASON_DESC, desc);
        putText(ext, ApprovalResignTexts.EXT_KEY_REMARK, remark);
        form.setExt(OaJsonb.write(ext));
    }

    @SuppressWarnings("unchecked")
    private static Map<String, Object> extOf(ApprovalFormEntity form) {
        // 客户端 ext 是原始串: 非法 JSON 折空表 (随后权威重写), 不让 500 冒到审批人
        Map<String, Object> raw = OaTexts.hasText(form.getExt())
                ? OaJsonb.readOrNull(form.getExt(), Map.class)
                : null;
        return raw == null ? new LinkedHashMap<>() : new LinkedHashMap<>(raw);
    }

    /** trim 后空 = null (「空 = 没填」入库口径) */
    private static String trimOrNull(Object raw) {
        return raw == null ? null : OaTexts.blankToNull(String.valueOf(raw));
    }

    private static void putText(Map<String, Object> ext, String key, String value) {
        if (value == null) {
            ext.remove(key);
        } else {
            ext.put(key, value);
        }
    }
}