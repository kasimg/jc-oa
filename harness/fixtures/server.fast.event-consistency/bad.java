package com.jc.oa.sample;

import org.springframework.context.ApplicationEventPublisher;
import org.springframework.context.event.EventListener;
import org.springframework.stereotype.Component;
import org.springframework.transaction.event.TransactionPhase;
import org.springframework.transaction.event.TransactionalEventListener;

/** fixture 反例: AFTER_COMMIT 弱一致 + 越过分发器另立事务监听器 + 业务 @EventListener + 另立事件发布点, 期望命中 */
@Component
public class SampleComponent {

    private final ApplicationEventPublisher publisher;

    public SampleComponent(ApplicationEventPublisher publisher) {
        this.publisher = publisher;
    }

    @TransactionalEventListener(phase = TransactionPhase.AFTER_COMMIT)
    public void onApproved(Object event) {
        // 提交后弱一致写 = 账实不符雷区
    }

    @EventListener
    public void onBusinessFact(String event) {
        // 业务事件广播 = 总纲 19e 禁用, 跨域通知须走源域分发器 + 承接域登记
        publisher.publishEvent(event);
    }
}
