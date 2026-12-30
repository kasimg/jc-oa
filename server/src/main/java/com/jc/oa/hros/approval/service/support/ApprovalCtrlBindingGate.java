package com.jc.oa.hros.approval.service.support;

import com.jc.oa.common.base.OaTexts;
import com.jc.oa.hros.approval.ApprovalConstants;
import com.jc.oa.hros.approval.ApprovalCtrlConstants;
import com.jc.oa.hros.approval.mapper.ApprovalAttendanceRefMapper;
import com.jc.oa.hros.approval.mapper.ApprovalFinRefMapper;
import com.jc.oa.hros.approval.mapper.ApprovalOrgRefMapper;
import com.jc.oa.hros.approval.mapper.ApprovalProjectRefMapper;
import com.jc.oa.hros.approval.mapper.ApprovalSystemRefMapper;
import com.jc.oa.hros.approval.mapper.ApprovalUserRefMapper;
import com.jc.oa.hros.org.util.OrgIdUtils;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

/**
 * 绑定控件存在性闸 (控件化刀1 + 段 B): 旧三件 member → sys_user / dept →
 * hros_department / leaveType → hros_leave_type 走 exists 值原样; 段 B 新绑定件走
 * resolve —— dictPick → sys_dict (dictType 传绑定类型编码, 存在回选项文本) /
 * project → prj_project (值 = 项目编号 code, 存在回当前名) / coAccount → co_account
 * (值 = 主键 id 串, 存在回「主体·银行·账号」) / base → base_info (值 = 基地主键 id 串,
 * 存在回当前名)。各走审批域 *RefMapper 只读投影
 * (红线 D19b)。值不可解析 = 不存在同拒 (格式坏与不存在同一句人话, 发起口不教攻击者形状)。
 */
@Component
@RequiredArgsConstructor
public class ApprovalCtrlBindingGate implements ApprovalCustomCtrlSupport.BindingChecker {

    private final ApprovalUserRefMapper userRefMapper;
    private final ApprovalOrgRefMapper orgRefMapper;
    private final ApprovalAttendanceRefMapper attendanceRefMapper;
    private final ApprovalSystemRefMapper systemRefMapper;
    private final ApprovalProjectRefMapper projectRefMapper;
    private final ApprovalFinRefMapper finRefMapper;

    @Override
    public boolean exists(String control, String value) {
        return switch (control) {
            case ApprovalConstants.CUSTOM_CONTROL_MEMBER -> {
                Long id = OrgIdUtils.parseOrNull(value);
                yield id != null && userRefMapper.userExists(id);
            }
            case ApprovalConstants.CUSTOM_CONTROL_DEPT -> {
                Long id = OrgIdUtils.parseOrNull(value);
                yield id != null && orgRefMapper.deptExists(id);
            }
            case ApprovalConstants.CUSTOM_CONTROL_LEAVE_TYPE -> {
                Integer code = parseCode(value);
                yield code != null && attendanceRefMapper.leaveTypeExists(code);
            }
            default -> true;
        };
    }

    @Override
    public String resolve(String control, String value, String dictType) {
        return switch (control) {
            case ApprovalCtrlConstants.CUSTOM_CONTROL_DICT_PICK -> dictPickValue(dictType, value);
            // 项目值 = 项目编号 code (web PROJECTS 台账 id 同口径); 查无 = null
            case ApprovalCtrlConstants.CUSTOM_CONTROL_PROJECT -> projectValue(value);
            case ApprovalCtrlConstants.CUSTOM_CONTROL_CO_ACCOUNT -> coAccountValue(value);
            case ApprovalCtrlConstants.CUSTOM_CONTROL_BASE -> baseValue(value);
            default -> null;
        };
    }

    /** 字典选项存在回原值, 否则 null */
    private String dictPickValue(String dictType, String value) {
        return OaTexts.hasText(dictType) && systemRefMapper.dictValueExists(dictType, value)
                ? value : null;
    }

    /** 项目编号存在回项目名, 否则 null */
    private String projectValue(String value) {
        return OaTexts.hasText(value) ? projectRefMapper.projectNameOf(value) : null;
    }

    /** 对公账户 id 存在回「主体·银行·账号」, 否则 null */
    private String coAccountValue(String value) {
        Long id = OrgIdUtils.parseOrNull(value);
        return id == null ? null : finRefMapper.coAccountNameOf(id);
    }

    /** 基地 id 存在回基地名, 否则 null */
    private String baseValue(String value) {
        Long id = OrgIdUtils.parseOrNull(value);
        return id == null ? null : systemRefMapper.baseNameOf(id);
    }

    /** 假种 code 解析 (非数字 = null → 不存在) */
    private Integer parseCode(String value) {
        return OaTexts.intOr(value, null);
    }
}
