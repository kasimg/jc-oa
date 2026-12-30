package com.jc.oa;

import com.jc.oa.settle.SettleConstants;
import com.jc.oa.supplier.mapper.SupplierAgreementRefMapper;
import java.lang.reflect.Method;
import org.apache.ibatis.annotations.Select;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * 供应商协议引用 SQL 的跨端状态码双源校验 (红线总纲: 消费域自持别域词值须配双源校验测试)。
 */
class SupplierAgreementRefDualSourceTest {

    @Test
    void openBillsExcludesMatchesSettlePaidAndReturnedConstants() throws NoSuchMethodException {
        Method method = SupplierAgreementRefMapper.class.getMethod("openBills", long.class);
        Select select = method.getAnnotation(Select.class);
        assertThat(select).isNotNull();
        String sql = String.join(" ", select.value());
        String expected = "b.status not in (" + SettleConstants.BILL_STATUS_PAY_SUCCESS
                + ", " + SettleConstants.BILL_STATUS_RETURNED + ")";
        assertThat(sql).contains(expected);
    }
}
