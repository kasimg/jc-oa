package com.jc.oa;

import com.jc.oa.customer.dto.CustomerSaveRequest;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Map;
import javax.sql.DataSource;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import java.sql.Connection;
import java.sql.SQLException;
import org.springframework.core.io.FileSystemResource;
import org.springframework.core.io.support.EncodedResource;
import org.springframework.jdbc.datasource.init.ScriptUtils;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * U05 · 客户「商务负责人」落库的行为回归 (`[Schema批准 2026-09-29批1]` 第 2 项连带, 甲方 0924-01)。
 *
 * <p>前端侧 (F66) 早已在发/收 bizOwners, 库里没有落点 —— 真库链一刷新就丢, U04 的存量项目回填
 * 与 U07 的「商务审批只认项目的商务负责人」行级资格都读不到东西。本类钉四件事:
 * ① V33 段② 真的建出两列且能反复重放 (同文件 append 会让 checksum 失配、整文件重跑, 幂等是硬要求);
 * ② 写往返: 名单进逗号串、出数组, 兼容单值 bizOwner 由服务端按首位派生 (客户端发的不算);
 * ③ 留痕键 bizOwners 只在真变了时出一条, 且与库里现值同一形状可比;
 * ④ 0924-01 的另一半: 对接人/联系电话离开表单后, 前端不再发这两个键 —— 存量值必须留在行上,
 *    不能被归一口径顺手抹成 "" (原站语义「不在这里抹」; 显式发 "" 才叫清空)。</p>
 *
 * <p>bizOwners 与 contact/phone 是**相反**的两种缺省语义: 名单键缺省 = 「一位都没选」按空清单落
 * (前端恒带当前名单), 联系方式键缺省 = 「这次不改」。2026-10-28 口径收紧后名单空清单在闸上即拒
 * (CUS-0011 创建/编辑双侧), 本类的空名单用例只余「同拒」一钉; ④ 的联系方式缺省语义不受影响。</p>
 */
public class CustomerBizOwnersU05Test extends CustomerTestSupport {

    private static final String V33 = "src/main/resources/db/migration/V33__permission_and_project_personnel.sql";

    @Autowired
    DataSource dataSource;

    /** 库里那格原文 (逗号串) —— 读形状由 CustomerView 负责, 本方法验的是「落库形态」这一层 */
    private String ownersCell(String code) {
        return jdbc.queryForObject("select coalesce(biz_owners, '<NULL>') from cus_customer where code = ?",
                String.class, code);
    }

    private String ownerCell(String code) {
        return jdbc.queryForObject("select coalesce(biz_owner, '<NULL>') from cus_customer where code = ?",
                String.class, code);
    }

    private String contactCell(String code) {
        return cell("contact_name", code);
    }

    private String phoneCell(String code) {
        return cell("contact_phone", code);
    }

    private String cell(String column, String code) {
        return jdbc.queryForObject("select coalesce(" + column + ", '<NULL>') from cus_customer where code = ?",
                String.class, code);
    }

    /** 把新增报文改成编辑报文 (补 id) 并换掉名单 —— 除 id 与名单外一个键都不加 (contact/phone 仍不发) */
    private static String edit(String body, String id, String owner) {
        return body.replace("{\"code\"", "{\"id\":\"" + id + "\",\"code\"")
                .replace("\"bizOwners\":[\"林川\"]", "\"bizOwners\":[\"" + owner + "\"]");
    }

    // ---------------------------------------------------------------- ① migration 段②

    @Test
    @DisplayName("V33 已随 Flyway 落号一次; 段② 两列都在 (DEFAULT '' 定义仍在), 整文件重放不报错也不改形状 (幂等)")
    void v33AddsBothColumnsAndReplaysIdempotently() {
        assertThat(jdbc.queryForObject(
                "select count(*) from flyway_schema_history where version = '33'", Integer.class))
                .as("V33 在 flyway_schema_history 里恰好一行").isEqualTo(1);
        assertThat(columns()).contains("biz_owners", "biz_owner");
        // V178 闸后新建行恒有名单 (夹具兜底「管理员」), V33 的 DEFAULT '' 定义钉 information_schema
        assertThat(jdbc.queryForObject("select column_default from information_schema.columns"
                + " where table_name = 'cus_customer' and column_name = 'biz_owners'", String.class))
                .as("V33 段② 的 NOT NULL DEFAULT '' 定义未变").contains("''");
        insertCustomer("U05-MIG-1", "U05 迁移冒烟客户");
        assertThat(ownersCell("U05-MIG-1")).as("V178 后新行恒带名单 (夹具兜底管理员)").isEqualTo("管理员");
        replay(V33);
        replay(V33);
        assertThat(columns()).contains("biz_owners", "biz_owner");
        assertThat(ownersCell("U05-MIG-1")).as("重放不动已落数据").isEqualTo("管理员");
    }

    // 原用例 seedDoesNotBackfillOwners (静态钉 db/seed/customer.sql 列清单不含 biz_owners/biz_owner)
    // 已删 (2026-10-22 存量债刀): db/seed/ 域 seed 未随骨架拷入沙箱 (README「冒烟与复位」), 被钉文件
    // 不存在 (git ls-files db/seed 零命中), server/db/reset-dev.sh 复位链引用的也是这批缺失文件;
    // 本类其余 V33/写链/留痕用例不依赖此文件。

    @Test
    @DisplayName("V178 闸后无名单客户建不出来 → 新建客户 bootstrap 恒出非空数组而不是 null/缺键 (前端 nameList 不用防 null)")
    void bootstrapEmitsArrayNotNullForFreshRows() {
        insertCustomer("U05-EMPTY", "U05 空名单客户");
        Map<String, Object> row = bootstrapRow("U05-EMPTY");
        assertThat(row).containsKey("bizOwners");
        assertThat((List<?>) row.get("bizOwners")).as("V178 闸兜底, 名单恒非空").isNotEmpty();
        assertThat(row.get("bizOwner")).isNotNull();
    }

    // ---------------------------------------------------------------- ② 写往返

    @Test
    @DisplayName("保存名单 → 回读为数组、库里为逗号串, bizOwner 由服务端取首位")
    void saveRoundTripsOwnersArrayAndDerivesFirstValue() {
        String json = save(Map.of("code", "U05-A", "name", "U05 商务负责人甲",
                "owners", List.of("林川", "周颖")));
        assertThat(read(json, "$.code", String.class)).isEqualTo("OK");
        assertThat(read(json, "$.data.bizOwners", List.class)).containsExactly("林川", "周颖");
        assertThat(read(json, "$.data.bizOwner", String.class)).isEqualTo("林川");
        assertThat(ownersCell("U05-A")).isEqualTo("林川,周颖");
        assertThat(ownerCell("U05-A")).isEqualTo("林川");
        // bootstrap 读链同一形状 (contributor 与写端点回读共用 toRow, 两处不许各说各话)
        assertThat(bootstrapRow("U05-A").get("bizOwners"))
                .as("bootstrap 行同形状").isEqualTo(List.of("林川", "周颖"));
    }

    @Test
    @DisplayName("客户端发来的 bizOwner 不算数 (兼容格恒由首位派生, 且多余键不会 400)")
    void clientSentBizOwnerIsIgnoredAndUnknownKeysTolerated() {
        // 原报文而非对象版: 前端 saveCustomer 的载荷里就有 bizOwner 这一格, 必须验真实 wire 形状
        String body = """
                {"code":"U05-B","name":"U05 商务负责人乙","short":"乙","industry":["短视频"],
                 "bizOwners":["田磊"],"bizOwner":"冒名的人","status":"启用","note":"","invoices":[]}
                """;
        String json = postJson("/api/customer/save", body);
        assertThat(read(json, "$.code", String.class)).isEqualTo("OK");
        assertThat(read(json, "$.data.bizOwner", String.class))
                .as("兼容格只认 bizOwners[0], 不许存出两套真相").isEqualTo("田磊");
        assertThat(ownerCell("U05-B")).isEqualTo("田磊");
    }

    @Test
    @DisplayName("名单归一: trim + 去空 + 去重保序 (与前端 nameList 同口径)")
    void ownersAreTrimmedDedupedAndOrderKept() {
        String json = save(Map.of("code", "U05-C", "name", "U05 归一",
                "owners", List.of(" 林川 ", "林川", "", "  ", "周颖")));
        assertThat(read(json, "$.data.bizOwners", List.class)).containsExactly("林川", "周颖");
        assertThat(ownersCell("U05-C")).isEqualTo("林川,周颖");
    }

    @Test
    @DisplayName("编辑清空名单同拒 CUS-0011 (2026-10-28 口径收紧: 缺商务负责人=业务错误, 交接=换人)")
    void clearingOwnersRejectsAsCus0011() {
        save(Map.of("code", "U05-D", "name", "U05 先填后清", "owners", List.of("林川", "周颖")));
        String id = idOf("U05-D");
        String json = save(Map.of("id", id, "code", "U05-D", "name", "U05 先填后清", "owners", List.of()));
        assertThat(read(json, "$.code", String.class))
                .as("编辑也不许清空 —— 商务离职交接=「换成接手人」").isEqualTo("CUS-0011");
        assertThat(ownersCell("U05-D")).as("被拒的更新不改老行").isEqualTo("林川,周颖");
    }

    // ---------------------------------------------------------------- ③ 留痕

    @Test
    @DisplayName("改名单出一条 field_key=bizOwners 的留痕 (值为逗号串), 原样重放不再补一条")
    void ownerChangeWritesOneLogAndSameListWritesNone() {
        String json = save(Map.of("code", "U05-E", "name", "U05 留痕", "owners", List.of("林川")));
        String id = read(json, "$.data.id", String.class);
        assertThat(bizOwnerLogs(id)).as("新增只出 create 一条, 名单不重复记").isEmpty();
        save(Map.of("id", id, "code", "U05-E", "name", "U05 留痕", "owners", List.of("周颖", "林川")));
        assertThat(bizOwnerLogs(id)).as("改名单出一条").hasSize(1);
        String again = save(Map.of("id", id, "code", "U05-E", "name", "U05 留痕",
                "owners", List.of("周颖", "林川")));
        assertThat(read(again, "$.code", String.class)).isEqualTo("OK");
        assertThat(bizOwnerLogs(id)).as("名单一字未改 → 不再补假留痕").hasSize(1);
        assertThat(jdbc.queryForObject(
                        "select old_value from cus_customer_log where customer_id = ? and field_key = 'bizOwners'"
                                + " order by id desc limit 1", String.class, Long.valueOf(id)))
                .as("留痕两侧都是库内逗号串口径").isEqualTo("林川");
    }

    // ---------------------------------------------------------------- ④ 存量联系方式不被抹

    @Test
    @DisplayName("前端真实报文不再发 contact/phone 两键 → 存量值留在行上; 显式发 \"\" 才叫清空")
    void absentContactKeysKeepStoredValues() {
        String body = """
                {"code":"U05-F","name":"U05 联系方式","short":"联","industry":["短视频"],
                 "bizOwners":["林川"],"status":"启用","note":"","invoices":[]}
                """;
        String json = postJson("/api/customer/save", body);
        String id = read(json, "$.data.id", String.class);
        jdbc.update("update cus_customer set contact_name = ?, contact_phone = ? where id = ?",
                "王经理", "13800005566", Long.valueOf(id));
        // 编辑一次 (只动名单), 报文形状照 CustomerDrawer 的真实载荷: 除了 id 没有别的键多出 contact/phone
        postJson("/api/customer/save", edit(body, id, "周颖"));
        assertThat(contactCell("U05-F")).as("键缺省 = 这次不改, 存量对接人不许被归一口径抹掉").isEqualTo("王经理");
        assertThat(phoneCell("U05-F")).isEqualTo("13800005566");
        assertThat(bizOwnerLogs(id)).as("只动了名单 → 只出这一条 bizOwners 留痕").hasSize(1);
        assertThat(jdbc.queryForObject(
                "select count(*) from cus_customer_log where customer_id = ? and field_key in ('contact','phone')",
                Integer.class, Long.valueOf(id)))
                .as("保留值两侧同值, 不许冒出 contact/phone 假留痕").isZero();
        // 显式清空仍然生效 (两键各发空串)
        postJson("/api/customer/save", edit(body, id, "林川")
                .replace("\"note\":\"\"", "\"contact\":\"\",\"phone\":\"\",\"note\":\"\""));
        assertThat(contactCell("U05-F")).as("显式发 \"\" = 清空, 与「键缺省 = 不改」是两件事").isEmpty();
        assertThat(phoneCell("U05-F")).isEmpty();
    }

    // ---------------------------------------------------------------- 夹具

    /** 前端 CustomerDrawer 的载荷形状 (contact/phone 不发, 名单必发) */
    private String save(Map<String, Object> fields) {
        String id = (String) fields.get("id");
        @SuppressWarnings("unchecked")
        List<String> owners = (List<String>) fields.get("owners");
        return post("/api/customer/save", new CustomerSaveRequest(id,
                (String) fields.get("name"), (String) fields.get("code"),
                (String) fields.getOrDefault("short", ""), List.of("短视频"),
                owners, null, null, "启用", "", List.of(), null));
    }

    private List<String> bizOwnerLogs(String id) {
        return jdbc.queryForList("select old_value || ' → ' || new_value from cus_customer_log "
                        + "where customer_id = ? and field_key = 'bizOwners' order by id",
                String.class, Long.valueOf(id));
    }

    private String idOf(String code) {
        return jdbc.queryForObject("select id from cus_customer where code = ?", String.class, code);
    }

    /** 直读 SQL 文件重放 (照 ProjectPricePermU03Test): 幂等段要能在已落过的库上反复跑 */
    private void replay(String path) {
        try (Connection c = dataSource.getConnection()) {
            ScriptUtils.executeSqlScript(c,
                    new EncodedResource(
                            new FileSystemResource(path), StandardCharsets.UTF_8));
        } catch (SQLException e) {
            throw new IllegalStateException("重放 " + path + " 失败: " + e.getMessage(), e);
        }
    }

    private List<String> columns() {
        return jdbc.queryForList("""
                select column_name from information_schema.columns
                 where table_name = 'cus_customer' and column_name in ('biz_owners','biz_owner')
                """, String.class);
    }

    @SuppressWarnings("unchecked")
    private Map<String, Object> bootstrapRow(String code) {
        List<Map<String, Object>> rows = (List<Map<String, Object>>) rows("customers");
        return rows.stream().filter(r -> code.equals(r.get("code"))).findFirst().orElseThrow();
    }
}
