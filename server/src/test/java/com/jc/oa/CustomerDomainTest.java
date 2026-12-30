package com.jc.oa;

import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import com.jc.oa.customer.dto.CustomerContractsReadResult;
import com.jc.oa.customer.dto.CustomersReadResult;
import com.jc.oa.customer.dto.CustomerInvoiceView;
import com.jc.oa.customer.dto.CustomerSaveRequest;
import com.jc.oa.customer.entity.CusCustomerLogEntity;
import com.jc.oa.customer.mapper.CusCustomerLogMapper;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.ResponseEntity;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * 客户域集成测试 (D-cust 契约 §4) —— 真 PG + 真实 HTTP + Session Cookie, MockMvc=0 (风格照 AuthChainTest)。
 * 覆盖: bootstrap customers 键集合与逐列形状 (含派生列 / short 回退 / 全空开票行丢弃)
 * + 两个写动作 (save 新增·编辑, status 停启用) + 每个错误码。
 * 各用例用独立代号, 互不依赖执行顺序 (同 JVM 共用一个临时库)。
 */
public class CustomerDomainTest extends CustomerTestSupport {

    @Autowired
    CusCustomerLogMapper logMapper;

    // ---------------------------------------------------------------- 读: 两键读端点

    @Test
    void readShellsDeclareBothCustomerDomainKeys() {
        // 本域键集合精确断言 (契约 §4): 只报 customers + contracts (B9b: 键集声明读壳注解,
        // 原 contributor.tables().keySet() 随聚合退役; 多声明一个键 = 撞别域的坑)
        assertThat(PolicyKeyReader.keys(CustomersReadResult.class, CustomerContractsReadResult.class))
                .containsExactly("customers", "contracts");
        assertThat(rows("customers")).isNotNull();
        assertThat(rows("contracts")).isNotNull();
    }

    @Test
    void savedRowIsReadableThroughBootstrapWithCaptureShape() {
        String json = save("SM-001", "冒烟客户甲", "", "短视频", "对接人A", "13800000001", "启用",
                List.of(new CustomerInvoiceView("冒烟客户甲有限公司", "91110000MA0000001A", "010-1",
                        "招行", "622200020000123456", "北京市", "邮寄地址"),
                        new CustomerInvoiceView("", "", "", "", "", "", "")));
        assertThat(read(json, "$.code", String.class)).isEqualTo("OK");
        String id = read(json, "$.data.id", String.class);
        assertThat(id).matches("\\d+");
        // 全局 Long→String 约定: id 是字符串 (抓包是 number)
        // 派生两键 projects/ar 2026-11-07 数据域清欠期② Q13 删除 (前端零消费, 跨域聚合退役): 写端点回读不再带
        @SuppressWarnings("unchecked")
        Map<String, Object> echoed = read(json, "$.data", Map.class);
        assertThat(echoed).doesNotContainKeys("projects", "ar");
        assertThat(read(json, "$.data.createdAt", String.class))
                .matches("\\d{4}-\\d{2}-\\d{2} \\d{2}:\\d{2}:\\d{2}");
        // 简称为空 → 保真下发空串 (0a7b0d87 R5 翻案: 装配期回退全称退役——回退值会绕过 name 的
        // MASK 漏真名, 显示回退收 web utils custShortText 单点); 全空开票行不落库
        assertThat(read(json, "$.data.short", String.class)).isEmpty();
        assertThat(read(json, "$.data.invoices", List.class)).hasSize(1);
        assertThat(read(json, "$.data.invoices[0].taxNo", String.class)).isEqualTo("91110000MA0000001A");

        List<Map<String, Object>> rows = rowsOf("SM-001");
        assertThat(rows).hasSize(1);
        Map<String, Object> row = rows.get(0);
        assertThat(row).containsEntry("id", id).containsEntry("name", "冒烟客户甲")
                .containsEntry("status", "启用").containsEntry("note", "");
        // B2 行包砍 contact/phone (B9b 端点轨), 详情口径由写端点回读 (上方 $.data) 承载; projects/ar Q13 起全链删除
        assertThat(row).doesNotContainKeys("contact", "phone", "projects", "ar");
        // 抓包的 _v 与本仓 mock 的 logs 都不下发 (契约 §5-B); shortName 是 record 组件名,
        // 必须被 @JsonProperty("short") 覆盖掉, 否则前端逐字段映射会拿到 undefined
        assertThat(row).doesNotContainKeys("_v", "logs", "shortName", "shortname");
    }

    // ---------------------------------------------------------------- 写: save

    @Test
    void saveAcceptsCapturedKeyNamesOnTheWire() {
        // 前端按抓包键名发 short; @JsonProperty 在 record 组件上不生效时这里会静默丢简称 (假绿防线)
        String json = postJson("/api/customer/save", "{\"code\":\"SM-011\",\"name\":\"SMOKE-WIRE\","
                + "\"short\":\"WIRE-SHORT\",\"bizOwners\":[\"林川\"],\"status\":\"启用\",\"invoices\":[]}");
        assertThat(read(json, "$.code", String.class)).isEqualTo("OK");
        assertThat(read(json, "$.data.short", String.class)).isEqualTo("WIRE-SHORT");
    }

    @Test
    void updateAppliesChangesAndWritesFieldLevelLogs() {
        String json = save("SM-002", "冒烟客户乙", "乙简", "电商", "B", "", "启用", List.of());
        String id = read(json, "$.data.id", String.class);
        assertThat(read(json, "$.data.invoices", List.class)).isEmpty();

        String edited = saveAs(id, "SM-002", "冒烟客户乙改", "乙简", "金融,教育", "B", "", "停用", "新备注",
                List.of(new CustomerInvoiceView("乙抬头", "91110000MA0000002B", "", "", "", "", "")));
        assertThat(read(edited, "$.code", String.class)).isEqualTo("OK");
        assertThat(read(edited, "$.data.name", String.class)).isEqualTo("冒烟客户乙改");
        assertThat(read(edited, "$.data.status", String.class)).isEqualTo("停用");
        // 行业多选 chips (R01 同步): wire 上是数组, 库内落逗号串、读侧原样回出
        assertThat(read(edited, "$.data.industry", String.class)).isEqualTo("金融,教育");
        assertThat(read(edited, "$.data.invoices", List.class)).hasSize(1);

        List<CusCustomerLogEntity> logs = logsOf(id);
        assertThat(logs).extracting(CusCustomerLogEntity::getFieldKey)
                .contains("create", "name", "industry", "status", "note");
        // 未改动字段不留痕 (简称/对接人)
        assertThat(logs).extracting(CusCustomerLogEntity::getFieldKey).doesNotContain("short", "contact");
        // 操作人从 session 取, 请求体不接受 who
        assertThat(logs).allSatisfy(log -> assertThat(log.getCreatedBy()).isEqualTo(smokeUserId));
    }

    @Test
    void duplicateNameOrCodeRejectedAsCustomer0001() {
        save("SM-003", "冒烟客户丙", "", "", "", "", "启用", List.of());
        assertThat(read(save("SM-004", "冒烟客户丙", "", "", "", "", "启用", List.of()),
                "$.code", String.class)).isEqualTo("CUS-0001");
        assertThat(read(save("SM-003", "另一个名字", "", "", "", "", "启用", List.of()),
                "$.code", String.class)).isEqualTo("CUS-0001");
        // 编辑自身不算重复 (前端 CustomerDrawer 用 id 比对排除, 服务端同口径)
        assertThat(read(saveAs(idOf("SM-003"), "SM-003", "另一个名字", "", "", "", "", "启用", "", List.of()),
                "$.code", String.class)).isEqualTo("OK");
    }

    @Test
    void invoiceGroupValidationRejectsPartialRowAsCustomer0003() {
        assertThat(read(save("SM-005", "冒烟客户丁", "", "", "", "", "启用",
                List.of(new CustomerInvoiceView("只有抬头", "", "", "", "", "", ""))), "$.code", String.class))
                .isEqualTo("CUS-0003");
        assertThat(read(save("SM-006", "冒烟客户戊", "", "", "", "", "启用",
                List.of(new CustomerInvoiceView("", "91110000MA0000005C", "", "", "", "", ""))),
                "$.code", String.class)).isEqualTo("CUS-0003");
    }

    @Test
    void untouchedLegacyInvoiceRowPassesGroupValidationOnEdit() {
        // 已知坑复刻 (AGENTS.md): 存量开票行「有抬头无税号」本身不满足成组校验, 一字未改时
        // 编辑备注/改名必须放行; 一旦动了这一行 (补银行名仍缺税号) 就恢复拦截。
        String id = seedDirtyInvoiceCustomer("SM-010", "冒烟客户癸", "只有抬头");
        assertThat(read(saveAs(id, "SM-010", "冒烟客户癸改", "", "", "", "", "启用", "备注",
                List.of(new CustomerInvoiceView("只有抬头", "", "", "", "", "", ""))), "$.code", String.class))
                .isEqualTo("OK");
        assertThat(read(post("/api/customer/status", Map.of("id", id, "status", "停用")),
                "$.data.name", String.class)).isEqualTo("冒烟客户癸改");
        // 行被改动 → 复查生效
        assertThat(read(saveAs(id, "SM-010", "冒烟客户癸改", "", "", "", "", "启用", "备注",
                List.of(new CustomerInvoiceView("只有抬头", "", "010-9", "", "", "", ""))), "$.code", String.class))
                .isEqualTo("CUS-0003");
        // 同一行补齐税号 → 通过, 且脏行不残留 (整单覆盖后只剩这一条)
        String fixed = saveAs(id, "SM-010", "冒烟客户癸改", "", "", "", "", "启用", "备注",
                List.of(new CustomerInvoiceView("只有抬头", "91110000MA0000010D", "010-9", "", "", "", "")));
        assertThat(read(fixed, "$.code", String.class)).isEqualTo("OK");
        assertThat(read(fixed, "$.data.invoices", List.class)).hasSize(1);
        assertThat(read(fixed, "$.data.invoices[0].taxNo", String.class)).isEqualTo("91110000MA0000010D");
    }

    @Test
    void invalidArgumentsReturnEnvelopeCodes() {
        // 状态值域外 / 必填缺失 / id 不存在 / id 非数字 (原站 id 混杂, 本仓统一数字串)
        assertThat(read(save("SM-007", "冒烟客户己", "", "", "", "", "作废", List.of()), "$.code", String.class))
                .isEqualTo("CUS-0008");
        assertThat(read(post("/api/customer/save", new CustomerSaveRequest(null, "", "SM-008", "缺名称",
                List.of(), List.of(), "", "", "启用", "", List.of(), null)), "$.code", String.class)).isEqualTo("COMMON-0001");
        assertThat(read(post("/api/customer/status", Map.of("id", "99999999", "status", "停用")),
                "$.code", String.class)).isEqualTo("CUS-0002");
        assertThat(read(post("/api/customer/status", Map.of("id", "C066", "status", "停用")),
                "$.code", String.class)).isEqualTo("CUS-0002");
    }

    @Test
    void overlongNameAndCodeRejectedBySizeLimit() {
        // 长度上限 (2026-10-28 刀): @Size 对齐列宽 name 200 / code 50, bean validation → COMMON-0001;
        // 边界值放行
        assertThat(read(save("SM-014", "客".repeat(201), "", "", "", "", "启用", List.of()),
                "$.code", String.class)).isEqualTo("COMMON-0001");
        assertThat(read(save("SM-014", "客".repeat(201), "", "", "", "", "启用", List.of()),
                "$.message", String.class)).isEqualTo("name 客户名称最长 200 字");
        assertThat(read(save("S".repeat(51), "冒烟客户超长代号", "", "", "", "", "启用", List.of()),
                "$.code", String.class)).isEqualTo("COMMON-0001");
        assertThat(read(save("SM-014", "客".repeat(200), "", "", "", "", "启用", List.of()),
                "$.code", String.class)).isEqualTo("OK");
    }

    @Test
    void clearedOptionalFieldsActuallyPersist() {
        // MyBatis-Plus updateById 默认跳过 null 字段 (updateStrategy=NOT_NULL):
        // 若把「用户清空备注/行业/对接人」归一成 null 送进去, SET 子句里没有这一列 → 库里旧值原封不动,
        // 而返回体却是新值 → 前端当场以为改成功了。故本域可空文本一律落 ""。此用例是那条口径的守门人。
        String json = save("SM-012", "冒烟客户清理", "清理简", "金融", "老对接人", "13800000012", "启用", List.of());
        String id = read(json, "$.data.id", String.class);
        assertThat(read(json, "$.data.note", String.class)).isEmpty();
        String withNote = saveAs(id, "SM-012", "冒烟客户清理", "清理简", "金融", "老对接人", "13800000012",
                "启用", "要清掉的备注", List.of());
        assertThat(read(withNote, "$.data.note", String.class)).isEqualTo("要清掉的备注");

        String cleared = saveAs(id, "SM-012", "冒烟客户清理", "", "", "", "", "启用", "", List.of());
        assertThat(read(cleared, "$.code", String.class)).isEqualTo("OK");
        assertThat(read(cleared, "$.data.industry", String.class)).isEmpty();
        assertThat(read(cleared, "$.data.contact", String.class)).isEmpty();
        assertThat(read(cleared, "$.data.phone", String.class)).isEmpty();
        assertThat(read(cleared, "$.data.note", String.class)).isEmpty();
        // 简称清空 → 保真下发空串不残留旧简称 (0a7b0d87 R5 翻案: 回退全称退役, 显示回退在前端)
        assertThat(read(cleared, "$.data.short", String.class)).isEmpty();
        // 回读读端点同一行 (B9b 端点轨): 行包活键清空归一与写回读同映射同判 (contact/phone 随 B2 行包砍除)
        Map<String, Object> row = rowsOf("SM-012").get(0);
        assertThat(row).containsEntry("industry", "")
                .containsEntry("note", "").containsEntry("short", "");
        // 清空动作各自留痕
        assertThat(logsOf(id)).extracting(CusCustomerLogEntity::getFieldKey).contains("industry", "note");
    }

    // ---------------------------------------------------------------- 写: status

    @Test
    void statusToggleSwitchesBothDirectionsAndIsIdempotent() {
        String id = read(save("SM-009", "冒烟客户庚", "", "", "", "", "启用", List.of()),
                "$.data.id", String.class);
        assertThat(read(post("/api/customer/status", Map.of("id", id, "status", "停用")),
                "$.data.status", String.class)).isEqualTo("停用");
        // 同态重放: 直接回读, 不追加留痕
        long before = logCount(id, "status");
        assertThat(read(post("/api/customer/status", Map.of("id", id, "status", "停用")),
                "$.data.status", String.class)).isEqualTo("停用");
        assertThat(logCount(id, "status")).isEqualTo(before);
        assertThat(read(post("/api/customer/status", Map.of("id", id, "status", "启用")),
                "$.data.status", String.class)).isEqualTo("启用");
        assertThat(read(post("/api/customer/status", Map.of("id", id, "status", "未知态")),
                "$.code", String.class)).isEqualTo("CUS-0008");
    }

    @Test
    void statusOmittedTogglesCurrentState() {
        // 契约 §2 的缺省语义: 不传 status = 取反当前态 (本仓前端恒显式传, 但端点形状要照契约成立)
        String id = read(save("SM-013", "冒烟客户缺省态", "", "", "", "", "启用", List.of()),
                "$.data.id", String.class);
        assertThat(read(post("/api/customer/status", Map.of("id", id)), "$.data.status", String.class))
                .isEqualTo("停用");
        assertThat(read(post("/api/customer/status", Map.of("id", id, "status", "")),
                "$.data.status", String.class)).isEqualTo("启用");
        // 缺省取反同样留痕
        assertThat(logsOf(id)).extracting(CusCustomerLogEntity::getFieldKey).containsExactly("create", "status", "status");
    }

    @Test
    void anonymousRequestsRejectedBeforeBusinessLogic() {
        ResponseEntity<String> anon = rest.postForEntity("/api/customer/save",
                Map.of("name", "无会话", "code", "SM-ANON", "status", "启用"), String.class);
        assertThat(anon.getStatusCode().value()).isEqualTo(401);
        assertThat(anon.getBody()).contains("AUTH-401");
    }

    // ---------------------------------------------------------------- helpers

    private String save(String code, String name, String shortName, String industry, String contact,
            String phone, String status, List<CustomerInvoiceView> invoices) {
        // B1 (2026-10-19) 起 create 必带商务负责人 (CUS-0011), 夹具恒挂一人; 2026-10-28 起编辑同闸, 编辑夹具同带
        return post("/api/customer/save", new CustomerSaveRequest(null, name, code, shortName, inds(industry),
                List.of("林川"), contact, phone, status, "", invoices, null));
    }

    private String saveAs(String id, String code, String name, String shortName, String industry,
            String contact, String phone, String status, String note, List<CustomerInvoiceView> invoices) {
        // 2026-10-28 口径收紧: 编辑也不许清空商务负责人 (CUS-0011 双侧), 编辑夹具恒带原名单
        return post("/api/customer/save", new CustomerSaveRequest(id, name, code, shortName, inds(industry),
                List.of("林川"), contact, phone, status, note, invoices, null));
    }

    /** 行业入参用逗号串书写, wire 上发数组 (与前端 chips 多选同形); ""/null = 空数组 */
    private static List<String> inds(String s) {
        return s == null || s.isEmpty() ? List.of() : List.of(s.split(","));
    }

    @SuppressWarnings("unchecked")
    private List<Map<String, Object>> rowsOf(String code) {
        List<Map<String, Object>> rows = (List<Map<String, Object>>) rows("customers");
        return rows.stream().filter(r -> code.equals(r.get("code"))).toList();
    }

    private String idOf(String code) {
        return String.valueOf(rowsOf(code).get(0).get("id"));
    }

    private List<CusCustomerLogEntity> logsOf(String customerId) {
        return logMapper.selectList(Wrappers.<CusCustomerLogEntity>lambdaQuery()
                .eq(CusCustomerLogEntity::getCustomerId, Long.valueOf(customerId))
                .orderByAsc(CusCustomerLogEntity::getId));
    }

    private long logCount(String customerId, String fieldKey) {
        return logMapper.selectCount(Wrappers.<CusCustomerLogEntity>lambdaQuery()
                .eq(CusCustomerLogEntity::getCustomerId, Long.valueOf(customerId))
                .eq(CusCustomerLogEntity::getFieldKey, fieldKey));
    }
}
