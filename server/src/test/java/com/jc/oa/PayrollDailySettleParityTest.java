package com.jc.oa;

import static org.assertj.core.api.Assertions.assertThat;

import com.jc.oa.hros.payroll.PayrollConstants;
import com.jc.oa.report.ReportConstants;
import com.jc.oa.report.enums.ReportSettleStatusEnum;
import org.junit.jupiter.api.Test;

/**
 * 日报结算双源钉 (V287; 红线 19b「自持 + 双源校验」先例, 照 PayrollAttArchiveParityTest):
 * 薪酬侧自持起算月配置键与已确认状态码 (跨域不 import report 域 main 类), 本测试钉与 report 域
 * 单源逐值一致 —— report 侧改键/改码值先改单源, 本测试红点名薪酬侧同步
 * (测试 import 别域不受域闸限制)。
 */
class PayrollDailySettleParityTest {

    @Test
    void settleStartKeyMatchesReportConstant() {
        assertThat(PayrollConstants.SETTLE_START_KEY).isEqualTo(ReportConstants.SETTLE_START_KEY);
    }

    @Test
    void settleConfirmedStatusMatchesReportEnum() {
        assertThat(PayrollConstants.SETTLE_STATUS_CONFIRMED).isEqualTo(ReportSettleStatusEnum.CONFIRMED.code());
    }
}