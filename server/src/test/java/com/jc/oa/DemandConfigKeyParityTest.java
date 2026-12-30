package com.jc.oa;

import com.jc.oa.demand.DemandConstants;
import com.jc.oa.system.SystemConstants;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * 需求默认受理人配置键双源校验 (红线 19b: 消费域自持别域词值必须配 parity 钉):
 * DemandConstants 自持副本与 system 域单源逐值一致, 改键两处必须同步, 漂移即红。
 */
class DemandConfigKeyParityTest {

    @Test
    void defaultHandlerKeyMatchesSystemConstants() {
        assertThat(DemandConstants.DEMAND_DEFAULT_HANDLER_KEY)
                .isEqualTo(SystemConstants.DEMAND_DEFAULT_HANDLER_KEY);
    }
}
