package com.jc.oa;

import com.jc.oa.msg.service.NotifyTemplateValidatorRunner;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.transaction.annotation.Transactional;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * 通知配置对账闸 (防错 1, 计划档 §3.1「对账闸」表): 迁移后真库必须满足
 * 代码登记模板 ↔ 库内模板行 ↔ 路由 ↔ 受众/渠道 bean 全配套, {@code problems()} 为空;
 * 反向两例 (删唯一路由行 / 正文去掉一个声明变量) 证闸真能识别漏配, 事务回滚不留脏数据。
 */
public class NotifyTemplateReconcileTest extends OaIntegrationTest {

    /** 只有一条路由行的模板 (V242; 删掉即「无路由」) */
    private static final String TPL_SINGLE_ROUTE = "base_settle";
    /** 契约含 {reason} 的模板 (去掉占位即「契约不一致」) */
    private static final String TPL_CONTRACT = "settle_rejected";

    @Autowired
    private NotifyTemplateValidatorRunner runner;

    /** 主闸: 迁移后测试库全量对账零问题 (漏模板/路由/受众/渠道 CI 即红) */
    @Test
    void migratedDatabaseHasNoProblems() {
        // 防空表假绿: 对账确有输入 (模板行与路由行都由迁移种入)
        assertThat(jdbc.queryForObject("select count(*) from sys_msg_template", Integer.class))
                .isPositive();
        assertThat(jdbc.queryForObject("select count(*) from sys_msg_route", Integer.class))
                .isPositive();
        assertThat(runner.problems()).isEmpty();
    }

    /** 反向自证: 删掉模板唯一路由行 → problems 含「无路由」条目 */
    @Test
    @Transactional
    void missingRouteRowIsReported() {
        int removed = jdbc.update("delete from sys_msg_route where template_key = ?", TPL_SINGLE_ROUTE);
        assertThat(removed).isPositive();
        assertThat(runner.problems())
                .containsExactly("模板未配置启用路由, 不会有任何发送: " + TPL_SINGLE_ROUTE);
    }

    /** 反向自证: 正文去掉一个声明变量 → problems 含「契约不一致」条目 */
    @Test
    @Transactional
    void brokenPlaceholderIsReported() {
        String content = jdbc.queryForObject(
                "select content_tpl from sys_msg_template where msg_type = ?", String.class, TPL_CONTRACT);
        String broken = content.replace("{reason}", "");
        assertThat(broken).isNotEqualTo(content);
        jdbc.update("update sys_msg_template set content_tpl = ? where msg_type = ?", broken, TPL_CONTRACT);
        assertThat(runner.problems())
                .containsExactly("消息模板变量契约不一致, 跳过发送: " + TPL_CONTRACT
                        + " (缺少占位: reason)");
    }
}
