package com.jc.oa;

import com.jc.oa.supplier.dto.SupplierProfileRequest;
import com.jc.oa.supplier.mapper.SupplierAccountRefMapper.SharedAccountRef;
import com.jc.oa.supplier.service.SupplierField;
import com.jc.oa.supplier.service.support.SupplierAccountDiffSupport;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * ADR 0019 多收款账户 diff 与商务审核警示单测 (纯函数, 不起 Spring).
 */
class SupplierAccountDiffSupportTest {

    private static SupplierProfileRequest reqWithAccounts(List<SupplierProfileRequest.Account> accounts) {
        return new SupplierProfileRequest("S-0001", null, null, null, null, null, null, null,
                null, null, null, null, null, null, null, null, null, null, null,
                null, null, null, null, null, null, null, null, null,
                null, accounts, null, null, null, null, null, null, null, null, null);
    }

    private static Map<String, Object> oldRow(long id, String bank, String bankNo, String acct,
            String holder, boolean def, String remark) {
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("id", id);
        m.put("bank", bank);
        m.put("bankNo", bankNo);
        m.put("acct", acct);
        m.put("holder", holder);
        m.put("def", def);
        m.put("remark", remark);
        return m;
    }

    @Test
    void diffsAddRemoveAndFieldLevelByIdIncludingRemarkAndDefault() {
        Map<String, Object> current = Map.of("accounts", List.of(
                oldRow(10L, "招商银行", "308584000013", "6225000000001001", "甲公司", true, "基本户"),
                oldRow(11L, "建设银行", "105100000012", "6227000000001002", "甲公司", false, "旧专户")));
        SupplierProfileRequest req = reqWithAccounts(List.of(
                // 10 号仅切默认 + 改备注
                new SupplierProfileRequest.Account(10L, "招商银行", "308584000013", "6225000000001001", "甲公司", false, "备用基本户"),
                // 新增 12 号并设为默认
                new SupplierProfileRequest.Account(null, "工商银行", "102100000011", "6222000000001003", "张三", true, "新专户")));

        List<SupplierField> out = new ArrayList<>();
        SupplierAccountDiffSupport.accounts(req, current, out);

        assertThat(out).extracting(SupplierField::k).containsExactly(
                "accounts.10.remark",
                "accounts.10.def",
                "accounts.6222000000001003",
                "accounts.11");
        assertThat(out.get(0).from()).isEqualTo("基本户");
        assertThat(out.get(0).to()).isEqualTo("备用基本户");
        assertThat(out.get(1).from()).isEqualTo("是");
        assertThat(out.get(1).to()).isEqualTo("否");
        assertThat(out.get(2).from()).isEqualTo("—");
        assertThat(out.get(2).to()).contains("工商银行 6222000000001003").contains("新专户").contains("默认");
        assertThat(out.get(3).to()).isEqualTo("—");
        assertThat(out.get(3).from()).contains("建设银行 6227000000001002");
    }

    @Test
    void fallsBackToAccountNoWhenIncomingOmitsId() {
        Map<String, Object> current = Map.of("accounts", List.of(
                oldRow(20L, "招商银行", "308584000013", "6225000000002001", "乙公司", true, "")));
        SupplierProfileRequest req = reqWithAccounts(List.of(
                new SupplierProfileRequest.Account(null, "招商银行", "308584000013", "6225000000002001", "乙公司", true, "工资专户")));

        List<SupplierField> out = new ArrayList<>();
        SupplierAccountDiffSupport.accounts(req, current, out);

        assertThat(out).hasSize(1);
        assertThat(out.get(0).k()).isEqualTo("accounts.20.remark");
        assertThat(out.get(0).from()).isEqualTo("—");
        assertThat(out.get(0).to()).isEqualTo("工资专户");
    }

    @Test
    void emitsDiffHolderAndCrossSupplierWarningsOnlyForOtherSuppliers() {
        SupplierProfileRequest req = reqWithAccounts(List.of(
                new SupplierProfileRequest.Account(null, "招商银行", "308584000013", "6225000000003001", "乙公司", true, ""),
                new SupplierProfileRequest.Account(null, "建设银行", "105100000012", "6227000000003002", "李四", false, "")));
        List<SharedAccountRef> active = List.of(
                new SharedAccountRef(1L, "乙公司", "6225000000003001"),
                new SharedAccountRef(2L, "丙公司", "6227000000003002"));

        List<String> warnings = SupplierAccountDiffSupport.warnings(req, 1L, "乙公司", active);

        assertThat(warnings).hasSize(2);
        assertThat(warnings.get(0)).contains("异名收款账户").contains("李四").contains("乙公司");
        assertThat(warnings.get(1)).contains("跨供应商同卡").contains("6227000000003002").contains("丙公司");
    }

    @Test
    void usesPayloadSupplierNameWhenRenamingInSameChangeRequest() {
        SupplierProfileRequest req = new SupplierProfileRequest("S-0001", "新公司名", null, null, null,
                null, null, null, null, null, null, null, null, null, null, null, null, null, null,
                null, null, null, null, null, null, null, null, null, null,
                List.of(new SupplierProfileRequest.Account(null, "招商银行", "308584000013",
                        "6225000000004001", "新公司名", true, "")),
                null, null, null, null, null, null, null, null, null);
        assertThat(SupplierAccountDiffSupport.warnings(req, 1L, "旧公司名", List.of())).isEmpty();
    }
}
