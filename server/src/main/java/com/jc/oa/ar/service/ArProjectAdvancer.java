package com.jc.oa.ar.service;

import com.jc.oa.ar.ArConstants;
import com.jc.oa.ar.mapper.ArRefMapper;
import com.jc.oa.common.base.OaTexts;
import com.jc.oa.project.service.ProjectCrossWriteService;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

/**
 * AR → 项目跨域状态推进 (契约 §0: 经项目域窄写窗口 {@link ProjectCrossWriteService},
 * 与应收单/发票同事务推进+留痕; 原 ar 域自备 prj_project/prj_change_log 写 mapper 已退役)。
 * 语义照前端 arAdvanceProj: 项目恰停在原态才推, 否则静默不动
 * (原站口径「从别的状态硬跳会把那一步吃掉」); 状态机 (已对账→已开票 / 已开票→已收款)
 * 留在项目域, 本域不认项目状态值。
 */
@Component
@RequiredArgsConstructor
public class ArProjectAdvancer {

    private final ArRefMapper refMapper;
    private final ProjectCrossWriteService projectWindow;

    /** 开票: 项目域「开票推进」(仅已对账(3) → 已开票(4)) */
    public boolean advanceToInvoiced(String projCode) {
        if (!OaTexts.hasText(projCode)) {
            return false;
        }
        ArRefMapper.PrjRef project = refMapper.byCode(OaTexts.trim(projCode));
        if (project == null || project.pid() == null) {
            return false;
        }
        return projectWindow.advanceOnInvoiced(project.pid(), ArConstants.LOG_INVOICE_ADVANCE);
    }

    /** 确认收款: 项目域「收款推进」(仅已开票(4) → 已收款(5)); 应收行只存 project_id, confirm-pay 用 */
    public boolean advanceToReceived(Long projectId) {
        if (projectId == null) {
            return false;
        }
        return projectWindow.advanceOnReceived(projectId, ArConstants.LOG_RECEIVE_ADVANCE);
    }
}
