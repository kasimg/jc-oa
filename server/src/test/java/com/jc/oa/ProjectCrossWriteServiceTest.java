package com.jc.oa;

import com.jc.oa.common.web.BizException;
import com.jc.oa.common.web.CommonErrorCode;
import com.jc.oa.project.service.ProjectCrossWriteService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * 项目跨域写窄写窗口 {@link ProjectCrossWriteService} 集成测试 (期2包D) ——
 * 核心是回滚钉: 窗口写入后同一事务内后续步骤失败时, 项目状态与留痕一起回滚
 * (证明窗口与调用方同事务 = 默认传播, 当初 W5 特批理由「拆归属域写服务破原子性」不成立;
 * 若窗口误配 REQUIRES_NEW, 回滚后写入仍在 = 此钉红)。夹具 9500-9599 段自建自清。
 */
public class ProjectCrossWriteServiceTest extends OaIntegrationTest {

    /** 同事务失败钉 (禁裸 throw: BizException 是 RuntimeException, 事务回滚语义同调用方炸单) */
    private static BizException nail() {
        return new BizException(CommonErrorCode.SYSTEM_ERROR, "钉: 窗口写入后的后续步骤失败");
    }

    @Autowired
    private JdbcTemplate jdbc;
    @Autowired
    private PlatformTransactionManager txManager;
    @Autowired
    private ProjectCrossWriteService window;

    @BeforeEach
    void cleanFixtures() {
        cleanTables("prj_change_log"); // T5 单源收编 (append-only 表清桩禁裸 delete; 各类 @BeforeEach 全清同先例)
        jdbc.update("delete from prj_project where id between 9500 and 9599");
        jdbc.update("delete from cus_customer where id between 9500 and 9599");
        jdbc.update("""
                insert into cus_customer (id, name, code, status, biz_owners, biz_owner, created_by, created_at, updated_at)
                OVERRIDING SYSTEM VALUE values (9599, '窗口钉兜底客户', 'PRJ-C9599', 0, '管理员', '管理员', null, now(), now())
                on conflict (id) do nothing
                """);
    }

    /** 直插项目桩 (照 ArTestSupport 同款列集; status 对齐 V10 值域) */
    private void insertProject(long id, int status) {
        jdbc.update("""
                insert into prj_project (id, code, name, start_on, status, customer_id, pm, pms,
                    biz_owners, biz_owner, created_by, created_at, updated_at)
                OVERRIDING SYSTEM VALUE values (?, 'PRJ-RB', '窗口回滚钉项目', DATE '2026-08-01', ?, 9599,
                    '管理员', '["管理员"]'::jsonb, '["管理员"]'::jsonb, '管理员', null, now(), now())
                """, id, status);
    }

    private int projectStatus(long id) {
        return jdbc.queryForObject("select status from prj_project where id = ?", Integer.class, id);
    }

    private int logCount(long projectId) {
        return jdbc.queryForObject("select count(*) from prj_change_log where project_id = ?", Integer.class, projectId);
    }

    @Test
    void advanceRollsBackWithCallerTransaction() {
        insertProject(9501, 3); // 已对账(3)
        TransactionTemplate tx = new TransactionTemplate(txManager);
        assertThatThrownBy(() -> tx.execute(status -> {
            assertThat(window.advanceOnInvoiced(9501L, "AR 开票并生成待收款")).isTrue();
            // 模拟同事务后续步骤失败 (调用方流程炸, 如应收行撞唯一键)
            throw nail();
        })).isInstanceOf(BizException.class);
        // 状态与留痕一起回滚 (窗口若自起事务, 此处 status=4 且留痕 1 行 = 红)
        assertThat(projectStatus(9501)).isEqualTo(3);
        assertThat(logCount(9501)).isZero();
        // 事后单独调窗口照常生效 (证明回滚来自事务合一, 不是窗口坏)
        assertThat(window.advanceOnInvoiced(9501L, "AR 开票并生成待收款")).isTrue();
        assertThat(projectStatus(9501)).isEqualTo(4);
        assertThat(logCount(9501)).isEqualTo(1);
        String detail = jdbc.queryForObject(
                "select detail from prj_change_log where project_id = 9501", String.class);
        assertThat(detail).isEqualTo("已对账 → 已开票（AR 开票并生成待收款）");
    }

    @Test
    void settleLogRollsWithCallerTransaction() {
        insertProject(9502, 0); // 试标中(0), 状态机无关, 只钉留痕
        TransactionTemplate tx = new TransactionTemplate(txManager);
        assertThatThrownBy(() -> tx.execute(status -> {
            window.logSettleApply(9502L, false, "流测供应商 2026-09 金额 800");
            throw nail();
        })).isInstanceOf(BizException.class);
        assertThat(logCount(9502)).isZero();
        // 提交形态 act 逐字 (期2包D 收编 ProjectLogActionEnum.SETTLE_SUBMIT)
        window.logSettleApply(9502L, false, "流测供应商 2026-09 金额 800");
        assertThat(logCount(9502)).isEqualTo(1);
        assertThat(jdbc.queryForObject(
                "select action from prj_change_log where project_id = 9502", String.class))
                .isEqualTo("发起结算申请");
        // 草稿形态 act 逐字 (SETTLE_DRAFT)
        window.logSettleApply(9502L, true, "流测供应商 2026-09 金额 800");
        assertThat(jdbc.queryForObject(
                "select action from prj_change_log where project_id = 9502 order by id desc limit 1",
                String.class)).isEqualTo("存结算草稿");
    }

    @Test
    void advanceSkipsWhenProjectNotAtFromState() {
        insertProject(9503, 1); // 执行中(1), 非已对账
        assertThat(window.advanceOnInvoiced(9503L, "AR 开票并生成待收款")).isFalse();
        assertThat(projectStatus(9503)).isEqualTo(1);
        assertThat(logCount(9503)).isZero();
        // 收款推进同理: 未停在已开票(4) 不推不留痕
        assertThat(window.advanceOnReceived(9503L, "AR 确认收款")).isFalse();
        assertThat(logCount(9503)).isZero();
    }
}
