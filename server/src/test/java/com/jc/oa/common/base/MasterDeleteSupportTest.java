package com.jc.oa.common.base;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

/** 主数据删除审批载荷协议单测: rawExt 可被引擎快照形状读回; probe 只含 type+id; 脏 ext 容错折 null。 */
@Tag("data-safety")
class MasterDeleteSupportTest {

    @Test
    void rawExtSnapshotRoundTrip() {
        String raw = MasterDeleteSupport.rawExt(MasterDeleteSupport.TARGET_CUSTOMER, "12", "客户甲", "重复建档");
        // 模拟审批引擎重写快照 (n/t 补全, 值原样)
        String snapshot = "{\"ctrls\":["
                + "{\"k\":\"text\",\"n\":\"对象类型\",\"t\":\"text\",\"v\":\"customer\"},"
                + "{\"k\":\"text#2\",\"n\":\"对象主键\",\"t\":\"text\",\"v\":\"12\"},"
                + "{\"k\":\"text#3\",\"n\":\"对象名称\",\"t\":\"text\",\"v\":\"客户甲\"},"
                + "{\"k\":\"textarea\",\"n\":\"删除原因\",\"t\":\"textarea\",\"v\":\"重复建档\"}]}";
        assertThat(raw).contains("\"ctrls\"");
        assertThat(MasterDeleteSupport.targetTypeOf(snapshot)).isEqualTo("customer");
        assertThat(MasterDeleteSupport.targetIdOf(snapshot)).isEqualTo("12");
        assertThat(MasterDeleteSupport.reasonOf(snapshot)).isEqualTo("重复建档");
        assertThat(MasterDeleteSupport.probe(MasterDeleteSupport.TARGET_CUSTOMER, "12"))
                .contains("\"k\":\"text\"").contains("\"v\":\"customer\"")
                .contains("\"k\":\"text#2\",\"v\":\"12\"")
                .doesNotContain("textarea").doesNotContain("text#3");
    }

    @Test
    void malformedExtFoldsNull() {
        assertThat(MasterDeleteSupport.ctrlValue("not-json", MasterDeleteSupport.CTRL_ID)).isNull();
        assertThat(MasterDeleteSupport.ctrlValue("{\"ctrls\":\"bad\"}", MasterDeleteSupport.CTRL_ID)).isNull();
        assertThat(MasterDeleteSupport.ctrlValue(null, MasterDeleteSupport.CTRL_TYPE)).isNull();
        assertThat(MasterDeleteSupport.reasonOf("{\"ctrls\":[{\"k\":\"textarea\",\"v\":\"\"}]}")).isNull();
    }
}