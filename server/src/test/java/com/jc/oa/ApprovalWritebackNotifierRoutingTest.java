package com.jc.oa;

import static org.assertj.core.api.Assertions.assertThat;

import com.jc.oa.hros.approval.event.ApprovalApprovedInput;
import com.jc.oa.hros.approval.event.ApprovalRejectedInput;
import com.jc.oa.hros.approval.event.ApprovalStepApprovedInput;
import com.jc.oa.hros.approval.event.ApprovalSubmittedInput;
import com.jc.oa.hros.approval.event.ApprovalUndoneInput;
import com.jc.oa.hros.approval.writeback.ApprovalWritebackHandler;
import com.jc.oa.hros.approval.writeback.ApprovalWritebackNotifier;
import java.util.ArrayList;
import java.util.Collection;
import java.util.List;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * 刀2 分发器路由单测 (纯 JUnit 不起 Spring): 静态码表优先 / 自定义型兜底 /
 * 内置声明不回写型留痕跳过。测试桩不落 @Component 不进主上下文 (守卫测试无感);
 * 自定义型码位 = 2001 (> CUSTOM_FORM_TYPE_BASE)。
 */
@Tag("data-safety")
class ApprovalWritebackNotifierRoutingTest {

    private static final int CUSTOM_TYPE = 2001;

    /** 收事件桩: 全五口覆写收 "时点:formType" 串 */
    private static final class CollectingHandler implements ApprovalWritebackHandler {
        final String name;
        final Collection<Integer> codes;
        final boolean custom;
        final List<String> received = new ArrayList<>();

        CollectingHandler(String name, Collection<Integer> codes, boolean custom) {
            this.name = name;
            this.codes = codes;
            this.custom = custom;
        }

        @Override public Collection<Integer> supports() {
            return codes;
        }

        @Override public void onApproved(ApprovalApprovedInput event) {
            received.add("approved:" + event.formType());
        }

        @Override public void onRejected(ApprovalRejectedInput event) {
            received.add("rejected:" + event.formType());
        }

        @Override public void onSubmitted(ApprovalSubmittedInput event) {
            received.add("submitted:" + event.formType());
        }

        @Override public void onStepApproved(ApprovalStepApprovedInput event) {
            received.add("stepApproved:" + event.formType());
        }

        @Override public void onUndone(ApprovalUndoneInput event) {
            received.add("undone:" + event.formType());
        }

        @Override public boolean supportsCustomType() {
            return custom;
        }
    }

    private static ApprovalApprovedInput approved(int formType) {
        return new ApprovalApprovedInput(1L, formType, 1L, null, null, null,
                null, null, null, null, null);
    }

    @Test
    @DisplayName("RT01 静态码优先: formType 9 事件只路由静态码 handler, 自定义兜底不收")
    void staticRegistryWinsOverCustomFallback() {
        CollectingHandler staticHandler = new CollectingHandler("static", List.of(9), false);
        CollectingHandler customHandler = new CollectingHandler("custom", List.of(), true);
        ApprovalWritebackNotifier notifier =
                new ApprovalWritebackNotifier(List.of(staticHandler, customHandler));
        notifier.onApproved(approved(9));
        assertThat(staticHandler.received).containsExactly("approved:9");
        assertThat(customHandler.received).isEmpty();
    }

    @Test
    @DisplayName("RT02 自定义型兜底: formType ≥ 2000 查表 miss 路由 supportsCustomType handler")
    void customTypeFallsBackToCustomHandler() {
        CollectingHandler staticHandler = new CollectingHandler("static", List.of(9), false);
        CollectingHandler customHandler = new CollectingHandler("custom", List.of(), true);
        ApprovalWritebackNotifier notifier =
                new ApprovalWritebackNotifier(List.of(staticHandler, customHandler));
        notifier.onApproved(approved(CUSTOM_TYPE));
        assertThat(customHandler.received).containsExactly("approved:" + CUSTOM_TYPE);
        assertThat(staticHandler.received).isEmpty();
    }

    @Test
    @DisplayName("RT03 内置声明不回写型 (10 公出): 无人承接不炸不路由 (留痕语义)")
    void builtInNoWritebackTypeRoutesNowhere() {
        CollectingHandler customHandler = new CollectingHandler("custom", List.of(), true);
        ApprovalWritebackNotifier notifier =
                new ApprovalWritebackNotifier(List.of(customHandler));
        notifier.onApproved(approved(10));
        assertThat(customHandler.received).isEmpty();
    }

    @Test
    @DisplayName("RT04 五时点全量: 自定义型 submitted/stepApproved/undone/rejected 四新口全到兜底")
    void allFiveLifecycleEventsRouteToCustomHandler() {
        CollectingHandler customHandler = new CollectingHandler("custom", List.of(), true);
        ApprovalWritebackNotifier notifier = new ApprovalWritebackNotifier(List.of(customHandler));
        notifier.onSubmitted(new ApprovalSubmittedInput(1L, CUSTOM_TYPE, 1L, null, null, null));
        notifier.onStepApproved(new ApprovalStepApprovedInput(1L, CUSTOM_TYPE, 1L, 1, null));
        notifier.onUndone(new ApprovalUndoneInput(1L, CUSTOM_TYPE, 1L, null));
        notifier.onRejected(new ApprovalRejectedInput(1L, CUSTOM_TYPE, 1L, null, null));
        assertThat(customHandler.received).containsExactly(
                "submitted:" + CUSTOM_TYPE,
                "stepApproved:" + CUSTOM_TYPE,
                "undone:" + CUSTOM_TYPE,
                "rejected:" + CUSTOM_TYPE);
    }

    @Test
    @DisplayName("RT05 未覆写口静默: 只覆写 onApproved 的 handler 对 submitted 不炸不收 (default 空)")
    void defaultMethodsStaySilent() {
        ApprovalWritebackHandler approvedOnly = new ApprovalWritebackHandler() {
            @Override public Collection<Integer> supports() {
                return List.of(9);
            }

            @Override public void onApproved(ApprovalApprovedInput event) {
            }
        };
        ApprovalWritebackNotifier notifier =
                new ApprovalWritebackNotifier(List.of(approvedOnly));
        notifier.onSubmitted(new ApprovalSubmittedInput(1L, 9, 1L, null, null, null));
        assertThat(approvedOnly.supports()).containsExactly(9);
    }
}
