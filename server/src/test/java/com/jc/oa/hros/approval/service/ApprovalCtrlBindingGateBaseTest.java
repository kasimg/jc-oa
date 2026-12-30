package com.jc.oa.hros.approval.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import com.jc.oa.hros.approval.ApprovalCtrlConstants;
import com.jc.oa.hros.approval.mapper.ApprovalAttendanceRefMapper;
import com.jc.oa.hros.approval.mapper.ApprovalFinRefMapper;
import com.jc.oa.hros.approval.mapper.ApprovalOrgRefMapper;
import com.jc.oa.hros.approval.mapper.ApprovalProjectRefMapper;
import com.jc.oa.hros.approval.mapper.ApprovalSystemRefMapper;
import com.jc.oa.hros.approval.mapper.ApprovalUserRefMapper;
import com.jc.oa.hros.approval.service.support.ApprovalCtrlBindingGate;
import com.jc.oa.hros.approval.service.support.ApprovalCtrlValueGate;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * 基地业务组件绑定/值闸单测 (审批表单与流程整理 v2 刀②): 值 = JSON {id,name},
 * id 查 base_info 存在性并按库行当前名权威重写 (照 project/coAccount 实体控件先例);
 * 查无/坏形状各拒各的人话 (APR-1099)。RefMapper 走 Mockito, 不启容器。
 */
class ApprovalCtrlBindingGateBaseTest {

    private final ApprovalSystemRefMapper systemRefMapper = mock(ApprovalSystemRefMapper.class);
    private final ApprovalCtrlBindingGate gate = new ApprovalCtrlBindingGate(
            mock(ApprovalUserRefMapper.class), mock(ApprovalOrgRefMapper.class),
            mock(ApprovalAttendanceRefMapper.class), systemRefMapper,
            mock(ApprovalProjectRefMapper.class), mock(ApprovalFinRefMapper.class));

    @Test
    @DisplayName("resolve: 基地 id 存在回当前名; 非数字/查无回 null")
    void resolveReturnsAuthoritativeBaseName() {
        when(systemRefMapper.baseNameOf(42L)).thenReturn("云谷作业基地");
        assertThat(gate.resolve(ApprovalCtrlConstants.CUSTOM_CONTROL_BASE, "42", null))
                .isEqualTo("云谷作业基地");
        assertThat(gate.resolve(ApprovalCtrlConstants.CUSTOM_CONTROL_BASE, "not-a-number", null))
                .isNull();
        assertThat(gate.resolve(ApprovalCtrlConstants.CUSTOM_CONTROL_BASE, "43", null)).isNull();
    }

    @Test
    @DisplayName("实体值权威化: {id,name} 的 name 换库行当前名, 旧快照名不落新单")
    void entityValueRewrittenWithCurrentName() {
        when(systemRefMapper.baseNameOf(42L)).thenReturn("云谷作业基地");
        assertThat(ApprovalCtrlValueGate.resolveEntity(ApprovalCtrlConstants.CUSTOM_CONTROL_BASE,
                "{\"id\":\"42\",\"name\":\"旧基地名\"}", "作业基地", gate))
                .isEqualTo("{\"id\":\"42\",\"name\":\"云谷作业基地\"}");
    }

    @Test
    @DisplayName("实体值闸: 基地查无 / 非 {id,name} JSON 各拒 (APR-1099 人话带控件名)")
    void entityValueRejections() {
        assertThatThrownBy(() -> ApprovalCtrlValueGate.resolveEntity(
                ApprovalCtrlConstants.CUSTOM_CONTROL_BASE,
                "{\"id\":\"99\",\"name\":\"已删基地\"}", "作业基地", gate))
                .hasMessage("「作业基地」选择的基地不存在");
        assertThatThrownBy(() -> ApprovalCtrlValueGate.resolveEntity(
                ApprovalCtrlConstants.CUSTOM_CONTROL_BASE, "just-text", "作业基地", gate))
                .hasMessage("「作业基地」的值无效，请重新选择");
    }

    @Test
    @DisplayName("base 归实体控件形态 (走 {id,name} 权威化链而非纯文本长闸)")
    void baseIsEntityControl() {
        assertThat(ApprovalCtrlValueGate.isEntityControl(ApprovalCtrlConstants.CUSTOM_CONTROL_BASE))
                .isTrue();
    }
}