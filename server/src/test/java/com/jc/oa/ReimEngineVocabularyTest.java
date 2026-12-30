package com.jc.oa;

import static org.assertj.core.api.Assertions.assertThat;

import com.jc.oa.hros.approval.ApprovalConstants;
import com.jc.oa.hros.approval.ApprovalCtrlConstants;
import com.jc.oa.reim.ReimConstants;
import org.junit.jupiter.api.Test;

/**
 * 引擎单 ext.ctrls 快照折值键逐字钉 (刀3 迁引擎): reim 折值键 (ReimConstants.CTRL_KEY_*)
 * 是审批域快照契约的照抄件 (红线 19b 消费域自持须配双源校验; 主代码不许 import 审批常量
 * —— 跨域 import 纪律), 必须与审批域单源逐值一致 —— 审批域改快照键时本测试红, 提醒同步
 * (测试对照 import 不受闸限制, 照 ContractNotSignedVocabularyTest 先例)。
 */
class ReimEngineVocabularyTest {

    @Test
    void engine_fold_keys_match_approval_snapshot_verbatim() {
        assertThat(ReimConstants.CTRL_KEY_CTRLS)
                .isEqualTo(ApprovalConstants.FORM_EXT_KEY_CTRLS);
        assertThat(ReimConstants.CTRL_KEY_K).isEqualTo(ApprovalConstants.CTRL_SNAPSHOT_KEY_K);
        assertThat(ReimConstants.CTRL_KEY_V).isEqualTo(ApprovalConstants.CTRL_SNAPSHOT_KEY_V);
        assertThat(ReimConstants.CTRL_KEY_DICT_PICK)
                .isEqualTo(ApprovalCtrlConstants.CUSTOM_CONTROL_DICT_PICK);
        assertThat(ReimConstants.CTRL_KEY_PROJECT)
                .isEqualTo(ApprovalCtrlConstants.CUSTOM_CONTROL_PROJECT);
        assertThat(ReimConstants.CTRL_KEY_ENTITY_ID)
                .isEqualTo(ApprovalCtrlConstants.ENTITY_ID_KEY);
        assertThat(ReimConstants.CTRL_KEY_LINES)
                .isEqualTo(ApprovalCtrlConstants.FORM_EXT_KEY_LINES);
        assertThat(ReimConstants.CTRL_KEY_ROWS)
                .isEqualTo(ApprovalCtrlConstants.LINES_SNAPSHOT_KEY_ROWS);
        assertThat(ReimConstants.CTRL_KEY_OCCURRED)
                .isEqualTo(ApprovalConstants.CUSTOM_CONTROL_DATE);
        assertThat(ReimConstants.CTRL_KEY_PERIOD)
                .isEqualTo(ApprovalConstants.CUSTOM_CONTROL_TEXT + "#2");
    }

    @Test
    void engine_form_type_matches_seed() {
        assertThat(ReimConstants.REIM_FORM_TYPE).isEqualTo(2100);
    }
}
