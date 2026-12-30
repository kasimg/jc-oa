package com.jc.oa;

import com.jc.oa.ar.ArConstants;
import com.jc.oa.ar.mapping.ArMapping;
import com.jc.oa.common.permission.PermissionConstants;
import com.jc.oa.common.trail.enums.TrailActionEnum;
import com.jc.oa.common.trail.enums.TrailDocTypeEnum;
import com.jc.oa.common.trail.enums.TrailKindEnum;
import com.jc.oa.expense.ExpenseConstants;
import com.jc.oa.project.ProjectCustomerLockAccessConstants;
import com.jc.oa.project.ProjectCustomerLockEvidenceConstants;
import com.jc.oa.project.enums.ProjectLogActionEnum;
import com.jc.oa.reim.ReimConstants;
import com.jc.oa.reim.mapping.ReimMapping;
import com.jc.oa.settle.SettleConstants;
import com.jc.oa.system.sysadmin.SysadminConstants;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * 所属客户锁定消费域词值双源校验 (红线 19b): project 域自持别域词值 (映射 SQL 常量 + 权限点前缀)
 * 须与归属域常量/枚举逐值一致; 归属域改词表时本测试先红, 提醒同步.
 */
class ProjectCustomerLockVocabularyTest {

    @Test
    void evidenceValuesMatchOwningDomains() {
        assertThat(ProjectCustomerLockEvidenceConstants.REIM_FEE_PROJECT)
                .isEqualTo(ReimMapping.feeTypeValue(ReimConstants.FEE_PROJECT));
        assertThat(ProjectCustomerLockEvidenceConstants.EXPENSE_KIND_PROJECT)
                .isEqualTo(ExpenseConstants.KIND_PROJECT);
        assertThat(ArMapping.dirText(ProjectCustomerLockEvidenceConstants.INVOICE_DIRECTION_OUT))
                .isEqualTo(ArConstants.INV_OUT);
        assertThat(ProjectCustomerLockEvidenceConstants.RECEIVABLE_STATUS_PAID)
                .isEqualTo(ArConstants.REC_STATUS_PAID);
        assertThat(ProjectCustomerLockEvidenceConstants.SETTLE_APPLY_STATUS_DRAFT)
                .isEqualTo(SettleConstants.APPLY_STATUS_DRAFT);
        assertThat(ProjectCustomerLockEvidenceConstants.SETTLE_STEP_ACTION_FIRST)
                .isEqualTo(SettleConstants.STEP_ACTION_SUBMIT);
        assertThat(ProjectCustomerLockEvidenceConstants.SETTLE_STEP_ACTION_LAST)
                .isEqualTo(SettleConstants.STEP_ACTION_FIN_REJECT);
        assertThat(ProjectCustomerLockEvidenceConstants.TRAIL_DOC_SALES_INVOICE)
                .isEqualTo(TrailDocTypeEnum.SALES_INVOICE.code());
        assertThat(ProjectCustomerLockEvidenceConstants.TRAIL_DOC_RECEIVABLE)
                .isEqualTo(TrailDocTypeEnum.RECEIVABLE.code());
        assertThat(ProjectCustomerLockEvidenceConstants.TRAIL_DOC_RECEIPT)
                .isEqualTo(TrailDocTypeEnum.RECEIPT.code());
        assertThat(ProjectCustomerLockEvidenceConstants.TRAIL_DOC_SETTLE_APPLY)
                .isEqualTo(TrailDocTypeEnum.SETTLE_APPLY.code());
        assertThat(ProjectCustomerLockEvidenceConstants.TRAIL_DOC_CUSTOMER_SETTLEMENT)
                .isEqualTo(TrailDocTypeEnum.CUSTOMER_SETTLEMENT.code());
        assertThat(ProjectCustomerLockEvidenceConstants.TRAIL_KIND_FIELD_CHANGE)
                .isEqualTo(TrailKindEnum.FIELD_CHANGE.code());
        assertThat(ProjectCustomerLockEvidenceConstants.TRAIL_KIND_STATUS_CHANGE)
                .isEqualTo(TrailKindEnum.STATUS_CHANGE.code());
        assertThat(ProjectCustomerLockEvidenceConstants.TRAIL_ACTION_SUBMIT)
                .isEqualTo(TrailActionEnum.SUBMIT.code());
        assertThat(ProjectCustomerLockEvidenceConstants.TRAIL_ACTION_CREATE)
                .isEqualTo(TrailActionEnum.CREATE.code());
        assertThat(ProjectCustomerLockEvidenceConstants.TRAIL_ACTION_CORRECT)
                .isEqualTo(TrailActionEnum.CORRECT.code());
        assertThat(ProjectCustomerLockEvidenceConstants.TRAIL_FIELD_PROJECT)
                .isEqualTo(ExpenseConstants.SNAP_PROJECT).isEqualTo(ReimConstants.CTRL_KEY_PROJECT);
        assertThat(ProjectCustomerLockEvidenceConstants.PROJECT_LOG_SETTLE_SUBMIT)
                .isEqualTo(ProjectLogActionEnum.SETTLE_SUBMIT.code());
    }

    @Test
    void accessWordsMatchOwningDomains() {
        assertThat(SysadminConstants.BASES).anyMatch(base ->
                PermissionConstants.BASE_BUSINESS.equals(base.code()));
        assertThat(SysadminConstants.BASES).anyMatch(base ->
                PermissionConstants.BASE_FINANCE.equals(base.code()));
        assertThat(SettleConstants.SETTLE_READ_POINTS).allMatch(point ->
                point.startsWith(ProjectCustomerLockAccessConstants.SETTLE_POINT_PREFIX)
                        || point.startsWith(ProjectCustomerLockAccessConstants.BILL_POINT_PREFIX));
        assertThat(SettleConstants.APPLY_POINT).startsWith(ProjectCustomerLockAccessConstants.SETTLE_POINT_PREFIX);
        assertThat(SettleConstants.BILL_GEN_POINT).startsWith(ProjectCustomerLockAccessConstants.BILL_POINT_PREFIX);
        assertThat(ProjectCustomerLockAccessConstants.SETTLE_BIZ_APPROVE_POINT)
                .isEqualTo(SettleConstants.BIZ_APPROVE_POINT);
        assertThat(ProjectCustomerLockAccessConstants.SETTLE_FIN_APPROVE_POINT)
                .isEqualTo(SettleConstants.FIN_APPROVE_POINT);
        assertThat(ReimConstants.PAY_POINT).startsWith(ProjectCustomerLockAccessConstants.REIM_POINT_PREFIX);
        assertThat(ReimConstants.FINANCE_POINT).startsWith(ProjectCustomerLockAccessConstants.REIM_POINT_PREFIX);
        assertThat(ProjectCustomerLockAccessConstants.EXPENSE_POINT).isEqualTo(ExpenseConstants.EDIT_POINT);
        assertThat(ArConstants.ENTRY).startsWith(ProjectCustomerLockAccessConstants.AR_POINT_PREFIX);
        assertThat(ArConstants.INVOICE_POINT).startsWith(ProjectCustomerLockAccessConstants.AR_POINT_PREFIX);
        assertThat(ArConstants.RECEIPT_POINT).startsWith(ProjectCustomerLockAccessConstants.AR_POINT_PREFIX);
        assertThat(ProjectCustomerLockAccessConstants.DUNNING_POINT).isEqualTo(ArConstants.DUNNING_POINT);
    }
}
