package com.jc.oa;

import com.jc.oa.customer.entity.CusContractEntity;
import com.jc.oa.customer.mapper.CusContractMapper;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * 客户域合同读映射测试 (D-cust 契约 §1/§4) —— 本 unit 合同「只读不写」(本仓合同页仍是占位),
 * 所以不经写端点: 直连 mapper 造一行, 再从 bootstrap tables.contracts 读回, 钉死抓包 19 键形状。
 *
 * <p>SOP 要点 (契约 §5-A 补记): 绕过 HTTP 的测试写入要自己补 created_by ——
 * OaMetaObjectHandler 的操作人取自 OperatorHolder (ThreadLocal, 只在请求线程有值),
 * 测试线程插进去是 null, contracts[].by 断言必然落空。</p>
 */
public class CustomerContractReadTest extends CustomerTestSupport {

    @Autowired
    CusContractMapper contractMapper;

    @Test
    @SuppressWarnings("unchecked")
    void contractRowKeepsCapturedShapeThroughBootstrap() {
        CusContractEntity contract = smokeContract("HT-SMOKE-001", "冒烟·数据标注框架合同", "框架协议");
        contract.setSignedOn(LocalDate.of(2026, 9, 1));
        contract.setFromDate(LocalDate.of(2026, 9, 1));
        contract.setToDate(LocalDate.of(2027, 8, 31));
        contract.setOwner("沈枭雄");
        contract.setProjectIds("[\"P1\",\"P2\"]");
        contract.setTerms("[{\"k\":\"t1\",\"name\":\"首付\",\"pct\":30}]");
        contract.setCreatedBy(smokeUserId);
        contractMapper.insert(contract);

        Map<String, Object> row = contractRowOf("HT-SMOKE-001");
        // 日期 ISO / 文本恒 string / 金额去尾零后仍是 string (抓包是 number, 全局约定改字符串)
        assertThat(row).containsEntry("id", String.valueOf(contract.getId()))
                .containsEntry("no", "HT-SMOKE-001").containsEntry("name", "冒烟·数据标注框架合同")
                .containsEntry("kind", "框架协议").containsEntry("amount", "500000")
                .containsEntry("taxRate", "6").containsEntry("from", "2026-09-01")
                .containsEntry("to", "2027-08-31").containsEntry("signedOn", "2026-09-01")
                .containsEntry("owner", "沈枭雄");
        // 抓包 customer 恒空串 (原站脏数据); 本仓如实落真实 customer_id —— customer_id 是 NOT NULL,
        // 故 "" 分支只在极端脏档下出现, 这里钉真实值
        assertThat(row).containsEntry("customer", String.valueOf(contract.getCustomerId()))
                .containsEntry("note", "")
                .containsEntry("endedOn", "").containsEntry("endedWhy", "");
        assertThat(row.get("at")).asString().matches("\\d{4}-\\d{2}-\\d{2} \\d{2}:\\d{2}:\\d{2}");
        assertThat(row.get("by")).isEqualTo(SMOKE_NAME);
        // JSONB 原文直透: 空数组、对象数组、id 数组都不加包装 (数值只断类型, json-smart/Jackson 整型宽度不等)
        List<Map<String, Object>> terms = (List<Map<String, Object>>) row.get("terms");
        List<Object> projectIds = (List<Object>) row.get("projectIds");
        assertThat((List<?>) row.get("files")).isEmpty();
        assertThat(projectIds).containsExactly("P1", "P2");
        assertThat(terms).singleElement().satisfies(t -> assertThat(t)
                .containsEntry("k", "t1").containsEntry("name", "首付"));
        assertThat(terms.get(0).get("pct")).isInstanceOf(Number.class);
        // 合同状态由日期推算、不落库 (V21 定案), 抓包亦无该键 → 读映射不产出
        assertThat(row).doesNotContainKeys("state", "status", "_v");
    }

    @Test
    @SuppressWarnings("unchecked")
    void jsonbNullAndMissingOperatorDegradeToEmptyArrayAndEmptyBy() {
        CusContractEntity contract = smokeContract("HT-SMOKE-002", "冒烟·jsonb null 合同", "单项合同");
        contract.setAmount(new BigDecimal("1.50"));
        // jsonb 'null' 是合法值 (列 NOT NULL 也拦不住它), 下发必须退化成空数组
        contract.setTerms("null");
        contractMapper.insert(contract);

        Map<String, Object> row = contractRowOf("HT-SMOKE-002");
        assertThat((List<?>) row.get("terms")).isEmpty();
        assertThat((List<?>) row.get("files")).isEmpty();
        // 金额去尾零; 无 created_by 时 by 留空 (抓包恒有值, 本仓不拿 null 去查昵称)
        assertThat(row).containsEntry("amount", "1.5").containsEntry("by", "");
    }

    /**
     * 合同冒烟行公共部分 (只读域没有写端点, 只能直连 mapper 造数)。
     * customer_id / amount 都是 NOT NULL (V21), 故挂靠一个真实客户并给默认金额。
     */
    private CusContractEntity smokeContract(String no, String name, String kind) {
        CusContractEntity contract = new CusContractEntity();
        contract.setNo(no);
        contract.setName(name);
        contract.setKind(kind);
        contract.setCustomerId(Long.valueOf(insertCustomer(no + "-CUST", "冒烟客户·" + no)));
        contract.setAmount(new BigDecimal("500000.00"));
        contract.setTaxRate(new BigDecimal("6.00"));
        return contract;
    }
}
