package com.jc.oa;

import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import com.jc.oa.customer.entity.CusCustomerEntity;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * 商务负责人必填 (2026-10-28 口径收紧, CUS-0011): 创建/编辑双侧同拦, 空名单/缺键都拒 ——
 * 缺商务负责人=业务错误, 商务离职交接 =「换成接手人」而非清空 (原 Q13=B 编辑可清空定案作废)。
 * 文案照项目侧 PRJ-0017 同一句, HTTP 恒 200 信封回码。
 */
public class CustomerBizOwnerRequiredTest extends CustomerTestSupport {

    @Test
    @DisplayName("create 报文不带 bizOwners 键 → CUS-0011, 库里不落行 (拒在写库前)")
    void createWithoutBizOwnersKeyRejectsAsCus0011() {
        String code = "B1-CUS-A";
        String json = postJson("/api/customer/save", "{\"code\":\"" + code + "\",\"name\":\"B1 缺键客户\","
                + "\"status\":\"启用\",\"invoices\":[]}");
        assertThat(read(json, "$.code", String.class)).isEqualTo("CUS-0011");
        assertThat(read(json, "$.message", String.class)).isEqualTo("商务负责人必填，至少选一位");
        assertThat(countByCode(code)).as("被拒的创建不许留半行").isZero();
    }

    @Test
    @DisplayName("create 显式空数组同拒 (trim/去空归一后为空也算「一位都没选」)")
    void createWithEmptyOwnersRejectsAsCus0011() {
        String json = postJson("/api/customer/save", "{\"code\":\"B1-CUS-B\",\"name\":\"B1 空名单客户\","
                + "\"bizOwners\":[\"\", \"  \"],\"status\":\"启用\",\"invoices\":[]}");
        assertThat(read(json, "$.code", String.class)).isEqualTo("CUS-0011");
    }

    @Test
    @DisplayName("create 带名单 → 放行 (闸只拦空, 不挑人)")
    void createWithOwnersPasses() {
        String json = postJson("/api/customer/save", "{\"code\":\"B1-CUS-C\",\"name\":\"B1 带名单客户\","
                + "\"bizOwners\":[\"林川\"],\"status\":\"启用\",\"invoices\":[]}");
        assertThat(read(json, "$.code", String.class)).isEqualTo("OK");
    }

    @Test
    @DisplayName("红线钉: update 清空名单同拒 CUS-0011 (编辑也不许清空, 交接=换人)")
    void updateClearingOwnersRejectsAsCus0011() {
        String created = postJson("/api/customer/save", "{\"code\":\"B1-CUS-D\",\"name\":\"B1 先填后清\","
                + "\"bizOwners\":[\"林川\"],\"status\":\"启用\",\"invoices\":[]}");
        String id = read(created, "$.data.id", String.class);
        String json = postJson("/api/customer/save", "{\"id\":\"" + id + "\",\"code\":\"B1-CUS-D\","
                + "\"name\":\"B1 先填后清\",\"bizOwners\":[],\"status\":\"启用\",\"invoices\":[]}");
        assertThat(read(json, "$.code", String.class))
                .as("编辑也不许清空 —— 缺商务负责人=业务错误 (2026-10-28 口径收紧)").isEqualTo("CUS-0011");
        assertThat(countByCode("B1-CUS-D")).as("被拒的更新不改老行").isEqualTo(1);
    }

    private int countByCode(String code) {
        return customerMapper.selectCount(
                Wrappers.<CusCustomerEntity>lambdaQuery().eq(CusCustomerEntity::getCode, code)).intValue();
    }
}
