package com.jc.oa;

import static org.assertj.core.api.Assertions.assertThat;

import com.jc.oa.hros.approval.enums.ApprovalStatusEnum;
import com.jc.oa.hros.approval.event.ApprovalStepApprovedInput;
import com.jc.oa.hros.approval.event.ApprovalSubmittedInput;
import com.jc.oa.hros.approval.event.ApprovalUndoneInput;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.context.ApplicationEvent;
import org.springframework.context.ApplicationListener;
import org.springframework.context.ConfigurableApplicationContext;
import org.springframework.context.PayloadApplicationEvent;

/**
 * 刀2 五时点事件集成钉: 提交/中间节点通过/撤销三新时点同事务发布进唯一分发器
 * (整单通过/驳回已有消费方, 下游后果钉在 AttendanceApprovalLinkFlowTest 等业务表断言测试)。
 * 收集器为测试运行期挂到共享上下文的应用监听器 (不再内嵌 @TestConfiguration 另起上下文);
 * 静态列表 @BeforeEach 清空防 Spring 上下文缓存串染。
 */
class ApprovalLifecycleEventsFlowTest extends PersonnelApprovalTestSupport {

    private static final String APPROVER_PASSWORD = "Approve2026";

    /** 共享上下文只注册一次监听器 (同一 JVM 跨类复用同一缓存上下文) */
    private static final Set<ConfigurableApplicationContext> REGISTERED =
            Collections.newSetFromMap(new IdentityHashMap<>());

    @Autowired
    private ConfigurableApplicationContext context;

    @BeforeEach
    void resetCollected() {
        if (REGISTERED.add(context)) {
            context.addApplicationListener((ApplicationListener<ApplicationEvent>) event -> {
                if (event instanceof PayloadApplicationEvent<?> payload) {
                    LifecycleCollector.on(payload.getPayload());
                }
            });
        }
        LifecycleCollector.start();
    }

    @AfterEach
    void stopCollected() {
        LifecycleCollector.stop();
    }

    static final class LifecycleCollector {
        static final List<ApprovalSubmittedInput> SUBMITTED = new ArrayList<>();
        static final List<ApprovalStepApprovedInput> STEP_APPROVED = new ArrayList<>();
        static final List<ApprovalUndoneInput> UNDONE = new ArrayList<>();
        private static volatile boolean recording;

        static void on(Object event) {
            if (!recording) {
                return;
            }
            if (event instanceof ApprovalSubmittedInput submitted) {
                SUBMITTED.add(submitted);
            } else if (event instanceof ApprovalStepApprovedInput approved) {
                STEP_APPROVED.add(approved);
            } else if (event instanceof ApprovalUndoneInput undone) {
                UNDONE.add(undone);
            }
        }

        static void start() {
            SUBMITTED.clear();
            STEP_APPROVED.clear();
            UNDONE.clear();
            recording = true;
        }

        static void stop() {
            recording = false;
            SUBMITTED.clear();
            STEP_APPROVED.clear();
            UNDONE.clear();
        }
    }

    @Test
    @DisplayName("EV01 提交事件: 审批中心发单即发 submitted, 载荷 formId/formType/发起人对")
    void submitPublishesSubmittedEvent() {
        long formId = applyCenter(1, Map.of(), "2026-11-01");
        assertThat(formStatus(formId)).isEqualTo(1);
        assertThat(LifecycleCollector.SUBMITTED).anySatisfy(event -> {
            assertThat(event.formId()).isEqualTo(formId);
            assertThat(event.formType()).isEqualTo(1);
            assertThat(event.applicantUserId()).isNotNull();
        });
    }

    @Test
    @DisplayName("EV02 两级链: 首节点审过 = stepApproved 恰一条 + 单据仍审批中; 审到终局不再追加 step")
    void midStepApprovePublishesStepApprovedOnce() {
        long apr01 = idOf("select id from sys_user where username = 'seed_apr01'");
        long apr02 = idOf("select id from sys_user where username = 'seed_apr02'");
        Map<String, Object> body = new HashMap<>();
        body.put("formType", 1);
        body.put("reason", "五时点事件集成测试");
        body.put("startDate", "2026-11-01");
        body.put("approverUserIds", List.of(String.valueOf(apr01), String.valueOf(apr02)));
        String resp = post("/api/approval/form/apply", body);
        assertOk(resp);
        long formId = Long.parseLong(dataValue(resp, "form.id"));
        // 首节点 (seed_apr01) 审过 → 指针推进第二节点, 发 stepApproved (seq = 刚通过节点序)
        assertOk(approveAs("seed_apr01", formId));
        assertThat(formStatus(formId)).as("单据应仍审批中").isEqualTo(1);
        assertThat(LifecycleCollector.STEP_APPROVED).hasSize(1).first().satisfies(event -> {
            assertThat(event.formId()).isEqualTo(formId);
            assertThat(event.formType()).isEqualTo(1);
            assertThat(event.seq()).isNotNull();
        });
        // 审到终局: 只发 approved (既有通道), stepApproved 不再追加
        approveToEnd(formId);
        assertThat(formStatus(formId)).isEqualTo(2);
        assertThat(LifecycleCollector.STEP_APPROVED).hasSize(1);
    }

    @Test
    @DisplayName("EV03 撤销事件: 发起人未审前撤销即发 undone + 单据终局已撤销")
    void undoPublishesUndoneEvent() {
        long formId = applyCenter(1, Map.of(), "2026-11-01");
        assertOk(post("/api/approval/form/undo",
                Map.of("id", String.valueOf(formId), "reason", "五时点事件撤销测试")));
        assertThat(formStatus(formId)).isEqualTo(ApprovalStatusEnum.CANCELLED.code());
        assertThat(LifecycleCollector.UNDONE).hasSize(1).first()
                .satisfies(event -> assertThat(event.formId()).isEqualTo(formId));
    }

    /** 指定审批人身份审单 (seed 桩号口令 Approve2026; 会话即用即建不缓存 —— 本类用例少) */
    private String approveAs(String username, long formId) {
        return postAs(loginSession(username, APPROVER_PASSWORD), "/api/approval/form/approve",
                Map.of("id", String.valueOf(formId), "comment", "同意"));
    }
}
