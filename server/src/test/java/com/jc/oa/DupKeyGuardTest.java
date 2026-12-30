package com.jc.oa;

import com.jc.oa.asset.AssetErrorCode;
import com.jc.oa.common.web.BizException;
import com.jc.oa.common.web.DupKeyGuard;
import com.jc.oa.common.web.ErrorCode;
import com.jc.oa.project.ProjectErrorCode;
import com.jc.oa.settle.SettleErrorCode;
import com.jc.oa.system.auth.SysManageErrorCode;
import java.util.Map;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.springframework.dao.DuplicateKeyException;
import org.assertj.core.api.InstanceOfAssertFactories;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * FX4 单测: uk 撞号翻译器 —— ①机制四条 (映射命中折业务码 / 表外约束原样重抛 /
 * 识别不出约束名原样重抛 / 正常路径透传), ②四域映射表钉码 (约束名 ↔ 业务码逐条,
 * 供 DupKeyTranslateTest 集成与各域写链共用口径)。约束名取自 Spring 转译后的
 * message 链正则; supplier 域保留 SupplierUniqueGuard 原件未并 (已在产)。
 */
@Tag("release-boundary")
class DupKeyGuardTest {

    private static final Map<String, ErrorCode> TEST_UKS = Map.of("uk_x", TestCode.X_DUP);

    private enum TestCode implements ErrorCode {
        X_DUP("TST-0001", "测试撞号");

        private final String code;
        private final String message;

        TestCode(String code, String message) {
            this.code = code;
            this.message = message;
        }

        @Override public String code() {
            return code;
        }

        @Override public String message() {
            return message;
        }
    }

    private static BizException thrownBy(DuplicateKeyException e, Map<String, ErrorCode> uks) {
        return assertThatThrownBy(() -> DupKeyGuard.guard(() -> {
            throw e;
        }, uks)).isInstanceOf(BizException.class).asInstanceOf(
                InstanceOfAssertFactories.type(BizException.class)).actual();
    }

    @Test
    void mappedConstraintFoldsToBusinessCode() {
        BizException e = thrownBy(new DuplicateKeyException(
                "duplicate key value violates unique constraint \"uk_x\""), TEST_UKS);
        assertThat(e.getErrorCode().code()).isEqualTo("TST-0001");
        assertThat(e.getMessage()).isEqualTo("测试撞号");
    }

    @Test
    void constraintFoundAlongCauseChain() {
        DuplicateKeyException origin = new DuplicateKeyException("could not execute statement",
                new RuntimeException("duplicate key value violates unique constraint \"uk_x\""));
        assertThat(thrownBy(origin, TEST_UKS).getErrorCode().code()).isEqualTo("TST-0001");
    }

    @Test
    void unknownConstraintRethrowsOriginal() {
        DuplicateKeyException origin = new DuplicateKeyException(
                "duplicate key value violates unique constraint \"uk_other\"");
        assertThatThrownBy(() -> DupKeyGuard.guard(() -> {
            throw origin;
        }, TEST_UKS)).isSameAs(origin);
    }

    @Test
    void noConstraintHintRethrowsOriginal() {
        DuplicateKeyException origin = new DuplicateKeyException("could not execute statement");
        assertThatThrownBy(() -> DupKeyGuard.guard(() -> {
            throw origin;
        }, TEST_UKS)).isSameAs(origin);
    }

    @Test
    void plainActionPassesThrough() {
        int[] box = new int[1];
        DupKeyGuard.guard(() -> box[0] = 41, TEST_UKS);
        assertThat(box[0]).isEqualTo(41);
    }

    @Test
    void projectMapPinsPrj0021() {
        assertThat(ProjectErrorCode.DUP_UKS).containsEntry("uk_prj_project_code", ProjectErrorCode.CODE_DUP);
        assertThat(ProjectErrorCode.CODE_DUP.code()).isEqualTo("PRJ-0021");
    }

    @Test
    void assetMapPinsAst0014() {
        assertThat(AssetErrorCode.DUP_UKS).containsEntry("uk_asset_item_code", AssetErrorCode.CODE_DUP);
        assertThat(AssetErrorCode.CODE_DUP.code()).isEqualTo("AST-0014");
    }

    @Test
    void settleMapPinsFiveConstraints() {
        assertThat(SettleErrorCode.DUP_UKS)
                .containsEntry("uk_settle_apply_code", SettleErrorCode.APPLY_CODE_DUP)
                .containsEntry("uk_settle_apply_batch_code", SettleErrorCode.BATCH_CODE_DUP)
                .containsEntry("uk_settle_urge_log_code", SettleErrorCode.URGE_CODE_DUP)
                .containsEntry("uk_settle_bill_first", SettleErrorCode.BILL_DUP)
                .containsEntry("uk_settle_bill_code", SettleErrorCode.BILL_CODE_DUP)
                .containsEntry("uk_settle_bill_apply_apply", SettleErrorCode.APPLY_TAKEN)
                .containsEntry("uk_settle_customer_project_month", SettleErrorCode.CUSTOMER_MONTH_DUP_RACE);
        assertThat(SettleErrorCode.APPLY_CODE_DUP.code()).isEqualTo("STL-0017");
        assertThat(SettleErrorCode.URGE_CODE_DUP.code()).isEqualTo("STL-0018");
        assertThat(SettleErrorCode.BILL_DUP.code()).isEqualTo("STL-0015");
        assertThat(SettleErrorCode.BILL_CODE_DUP.code()).isEqualTo("STL-0068");
        assertThat(SettleErrorCode.APPLY_TAKEN.code()).isEqualTo("STL-0016");
        assertThat(SettleErrorCode.CUSTOMER_MONTH_DUP_RACE.code()).isEqualTo("STL-0058");
    }

    @Test
    void roleMapPinsSys0053() {
        assertThat(SysManageErrorCode.DUP_UKS).containsEntry("uk_sys_role_key", SysManageErrorCode.ROLE_CODE_EXISTS);
        assertThat(SysManageErrorCode.ROLE_CODE_EXISTS.code()).isEqualTo("SYS-0053");
    }
}
