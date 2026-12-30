package com.jc.oa.sample;

import org.springframework.boot.context.event.ApplicationReadyEvent;
import org.springframework.context.event.EventListener;
import org.springframework.stereotype.Component;

/** fixture 正例: ApplicationReadyEvent 生命周期钩子豁免; 注释提及 @TransactionalEventListener / TransactionPhase.AFTER_COMMIT 不算命中 (期望 0 命中) */
@Component
public class SampleComponent {

    @EventListener(ApplicationReadyEvent.class)
    public void onReady() {
        // 设计讨论里写到 TransactionPhase.AFTER_COMMIT 也不算命中
    }
}
