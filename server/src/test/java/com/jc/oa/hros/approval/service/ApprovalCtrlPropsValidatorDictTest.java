package com.jc.oa.hros.approval.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import com.jc.oa.hros.approval.ApprovalConstants;
import com.jc.oa.hros.approval.ApprovalCtrlConstants;
import com.jc.oa.hros.approval.dto.ApprovalCtrlProps;
import com.jc.oa.hros.approval.mapper.ApprovalSystemRefMapper;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Set;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * 控件池多实例口径单测 (审批表单与流程整理 v2 刀②): 顶层字典单选放开多栏 —— 两个
 * dictPick 实例各绑不同字典类型应通过保存口 props 闸 (闸按实例校验, 非按类型单例);
 * 单例名单收缩后 amount 等仍拒续例。纯单测不启容器, mapper 走 Mockito。
 */
class ApprovalCtrlPropsValidatorDictTest {

    private final ApprovalSystemRefMapper systemRefMapper = mock(ApprovalSystemRefMapper.class);
    private final ApprovalCtrlPropsValidator validator = new ApprovalCtrlPropsValidator(systemRefMapper);

    @Test
    @DisplayName("两个 dictPick 实例各绑不同字典类型: 保存口 props 闸通过 (原单例名单已放开)")
    void twoDictPickInstancesWithDifferentDictTypesPass() {
        when(systemRefMapper.dictTypeEnabled("expense_type")).thenReturn(true);
        when(systemRefMapper.dictTypeEnabled("leave_kind")).thenReturn(true);
        Map<String, ApprovalCtrlProps> meta = new LinkedHashMap<>();
        meta.put("dictPick", props("费用类型", "expense_type"));
        meta.put("dictPick#2", props("假别", "leave_kind"));
        assertThatCode(() -> validator.check(Set.of("dictPick", "dictPick#2"), meta, 2001))
                .doesNotThrowAnyException();
    }

    @Test
    @DisplayName("第二栏字典类型不存在或停用: 逐实例校验仍拒 (带实例名上屏)")
    void secondDictPickInstanceStillGated() {
        when(systemRefMapper.dictTypeEnabled("expense_type")).thenReturn(true);
        when(systemRefMapper.dictTypeEnabled("gone_type")).thenReturn(false);
        Map<String, ApprovalCtrlProps> meta = new LinkedHashMap<>();
        meta.put("dictPick", props("费用类型", "expense_type"));
        meta.put("dictPick#2", props("假别", "gone_type"));
        assertThatThrownBy(() -> validator.check(Set.of("dictPick", "dictPick#2"), meta, 2001))
                .hasMessage("「假别」绑定的字典类型不存在或已停用");
    }

    @Test
    @DisplayName("单例名单: dictPick 出单例, amount/attach/project/coAccount/base 仍恒单例; 池十五件")
    void singleInstanceListShrinks() {
        assertThat(ApprovalCtrlConstants.singleInstance(ApprovalCtrlConstants.CUSTOM_CONTROL_DICT_PICK))
                .isFalse();
        for (String type : new String[] {
                ApprovalConstants.CUSTOM_CONTROL_AMOUNT, ApprovalCtrlConstants.CUSTOM_CONTROL_ATTACH,
                ApprovalCtrlConstants.CUSTOM_CONTROL_LINES, ApprovalCtrlConstants.CUSTOM_CONTROL_PROJECT,
                ApprovalCtrlConstants.CUSTOM_CONTROL_CO_ACCOUNT, ApprovalCtrlConstants.CUSTOM_CONTROL_BASE}) {
            assertThat(ApprovalCtrlConstants.singleInstance(type)).as("恒单例 %s", type).isTrue();
        }
        assertThat(ApprovalCtrlConstants.CUSTOM_CONTROL_POOL).hasSize(15)
                .contains(ApprovalCtrlConstants.CUSTOM_CONTROL_BASE);
    }

    private static ApprovalCtrlProps props(String name, String dictType) {
        return new ApprovalCtrlProps(name, false, "", "", dictType, null, null);
    }
}