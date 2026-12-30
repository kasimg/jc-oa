package com.jc.oa.hros.personnel.dto;

import com.jc.oa.hros.contract.dto.ContractRowView;
import java.util.List;

/**
 * 员工详情整页视图 (企微人事详情口径): 主档 + 组织名 + 多行明细 + 合同摘要 + 流程标记。
 * 明细列表以子表为准; 子表为空时由读服务按 V142 约定用 ov_* 单值列合成兜底行。
 */
public record EmployeeFullDetailView(
        EmployeeView employee,
        String jobPositionName,
        String jobLevelName,
        String jobCategoryName,
        String workPlaceName,
        String leaderName,
        String contractCompanyName,
        String account,
        String seatNo,
        /** 绑定的登录账号名 (sys_user.username, 2026-11-01 F8; 未绑定 null) */
        String boundUsername,
        /** 绑定的登录账号 id (未绑定 null) */
        Long boundUserId,
        Integer entrySource,
        String entrySourceText,
        List<PersonnelEducationRowView> educations,
        List<PersonnelWorkExpRowView> workExps,
        List<PersonnelEmergencyRowView> emergencies,
        List<PersonnelFamilyRowView> families,
        List<PersonnelAttachmentView> attachments,
        List<ContractRowView> contracts,
        LeaveView latestLeave,
        boolean transferPending,
        Long pendingTransferId,
        /** 工龄/司龄 (有效展示 + 自动值 + 手改标记; 基本信息卡/编辑弹窗) */
        PersonnelAgeView ages) {
}
