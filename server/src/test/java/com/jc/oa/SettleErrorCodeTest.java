package com.jc.oa;

import com.jc.oa.common.web.BizException;
import com.jc.oa.settle.service.SettleQueryService;
import org.springframework.beans.factory.annotation.Autowired;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * 结算域错误码逐条测试 (契约 §2 STL-0001~0006), 文案与契约逐字断言:
 * 0001 结算单/申请不存在、0002 当前状态不允许该操作、0003 驳回意见为必填、
 * 0004 打款月份不得早于结算周期、0005 表单校验失败、0006 材料必须盖章件与发票各至少一份。
 */
public class SettleErrorCodeTest extends SettleTestSupport {


    @Autowired
    private SettleQueryService queryService;

    @Test
    void stl0001NotFoundForBothApplyAndBill() {
        assertThat(code(post("/api/settle/pass", Map.of("id", "SA-0000-404"))))
                .isEqualTo("STL-0001");
        assertThat(message(post("/api/settle/pass", Map.of("id", "SA-0000-404"))))
                .isEqualTo("结算单/申请不存在");
        assertThat(code(post("/api/settle/bill-finance-confirm", Map.of("id", "SB-0000-404"))))
                .isEqualTo("STL-0001");
    }

    /** OPT-B6: 单行访问器缺行抛 STL-0001 拒写, 不再回空 Map 冒充数据 (empty-as-404) */
    @Test
    void stl0001SingleRowAccessorsRejectMissingRows() {
        assertThatThrownBy(() -> queryService.applyRowOf(999990101L))
                .isInstanceOfSatisfying(BizException.class,
                        e -> assertThat(e.getErrorCode().code()).isEqualTo("STL-0001"));
        assertThatThrownBy(() -> queryService.billRowOf(999990103L))
                .isInstanceOfSatisfying(BizException.class,
                        e -> assertThat(e.getErrorCode().code()).isEqualTo("STL-0001"));
        assertThatThrownBy(() -> queryService.urgeRowOf(999990104L))
                .isInstanceOfSatisfying(BizException.class,
                        e -> assertThat(e.getErrorCode().code()).isEqualTo("STL-0001"));
    }

    @Test
    void stl0002BadStateGatedOnChainAndBill() {
        insertSup(9101, "码测供应商", "张三", "4402****9101");
        insertProject(9101, "PRJ-Q1", "码测项目");
        // 非链上态 (草稿) pass; 结算单非对应态 upload/confirm
        insertApply(9301, "SA-2609-901", 9101, "码测供应商", 9101, "2026-09", 0, 1, "镇江嘉创", 3, "100");
        assertThat(code(post("/api/settle/pass", Map.of("id", "SA-2609-901"))))
                .isEqualTo("STL-0002");
        assertThat(message(post("/api/settle/pass", Map.of("id", "SA-2609-901"))))
                .isEqualTo("当前状态不允许该操作");
        insertBill(9501, "SB-2607-S9101", 9101, "码测供应商", "2026-07", "100", "100", "0", 1, null, null);
        assertThat(code(post("/api/settle/bill-upload", Map.of("id", "SB-2607-S9101"))))
                .isEqualTo("STL-0002");
    }

    @Test
    void stl0003RejectNoteRequired() {
        insertSup(9101, "码测供应商", "张三", "4402****9101");
        insertProject(9101, "PRJ-Q1", "码测项目");
        insertApply(9301, "SA-2609-901", 9101, "码测供应商", 9101, "2026-09", 1, 1, "镇江嘉创", 3, "100");
        String out = post("/api/settle/reject", Map.of("id", "SA-2609-901", "note", "  "));
        assertThat(code(out)).isEqualTo("STL-0003");
        assertThat(message(out)).isEqualTo("驳回意见为必填");
    }

    @Test
    void stl0004PayMonthMustNotBeEarlierThanPeriod() {
        insertSup(9101, "码测供应商", "张三", "4402****9101");
        insertProject(9101, "PRJ-Q1", "码测项目");
        String out = post("/api/settle/create", Map.of(
                "proj", "PRJ-Q1", "sup", "S-9101", "month", "2026-09", "payMonth", "2026-08",
                "payer", "镇江嘉创", "way", "月末全付",
                "lines", List.of(Map.of("type", "t", "unit", "u", "qty", 1, "price", 1,
                        "amount", 1, "bonus", 0, "note", "")),
                "asDraft", false));
        assertThat(code(out)).isEqualTo("STL-0004");
        assertThat(message(out)).isEqualTo("打款月份不得早于结算周期");
    }

    @Test
    void stl0005FormValidationForCreateAndUrge() {
        insertSup(9101, "码测供应商", "张三", "4402****9101");
        insertProject(9101, "PRJ-Q1", "码测项目");
        // create: 项目不存在; urge-pm: pm/month 必填
        String create = post("/api/settle/create", Map.of(
                "proj", "PRJ-404", "sup", "S-9101", "month", "2026-09", "payMonth", "2026-09",
                "payer", "镇江嘉创", "way", "月末全付",
                "lines", List.of(Map.of("type", "t", "unit", "u", "qty", 1, "price", 1,
                        "amount", 1, "bonus", 0, "note", "")),
                "asDraft", false));
        assertThat(code(create)).isEqualTo("STL-0005");
        assertThat(message(create)).isEqualTo("表单校验失败");
        assertThat(code(post("/api/settle/urge-pm", Map.of("pm", "张三", "month", ""))))
                .isEqualTo("STL-0005");
    }

    @Test
    void stl0006BillUploadRequiresBothStampAndInvoiceFiles() {
        insertSup(9101, "码测供应商", "张三", "4402****9101");
        insertBill(9501, "SB-2607-S9101", 9101, "码测供应商", "2026-07", "100", "100", "0", 0, null, null);
        String out = post("/api/settle/bill-upload", Map.of("id", "SB-2607-S9101",
                "files", Map.of("stamps", List.of(), "invs",
                        List.of(Map.of("name", "专票.pdf", "size", 1, "type", "application/pdf")))));
        assertThat(code(out)).isEqualTo("STL-0006");
        assertThat(message(out)).isEqualTo("材料必须盖章件与发票各至少一份");
    }
}
