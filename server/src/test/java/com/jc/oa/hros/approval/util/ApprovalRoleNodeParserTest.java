package com.jc.oa.hros.approval.util;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.jc.oa.hros.approval.enums.ApprovalNodeSourceEnum;
import com.jc.oa.hros.approval.util.ApprovalNodeParser.RouteNode;
import org.junit.jupiter.api.Test;

/** V327 审批角色来源解析单测: roleKeys 载荷往返与空表拒。 */
class ApprovalRoleNodeParserTest {

    @Test
    void roleNodeParsesKeys() {
        RouteNode node = ApprovalNodeParser.parse(
                "[{\"kind\":\"approver\",\"mode\":\"any\",\"source\":\"role\",\"roleKeys\":[\"bdirector\"]}]")
                .get(0);
        assertThat(node.sourceEnum()).isEqualTo(ApprovalNodeSourceEnum.ROLE);
        assertThat(node.roleKeys()).containsExactly("bdirector");
    }

    @Test
    void missingRoleKeysRejected() {
        assertThatThrownBy(() -> ApprovalNodeParser.parse(
                "[{\"kind\":\"approver\",\"mode\":\"any\",\"source\":\"role\",\"roleKeys\":[]}]"))
                .isInstanceOf(RuntimeException.class)
                .hasMessageContaining("「指定角色」节点须至少选择一个角色");
    }
}