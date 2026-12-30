package com.jc.oa.hros.approval.service;

import static org.assertj.core.api.Assertions.assertThat;

import com.jc.oa.hros.approval.ApprovalCtrlConstants;
import com.jc.oa.hros.approval.dto.ApprovalCtrlProps;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * 报销内置明细列锁形状比对单测 (V252 报销模板固化刀, 纯函数不启容器): 保存口对 2100 preset
 * 行的 lines.children 与内置五列逐列比对 (类型/列名/必填/字典绑定, 列序在内); 另钉 Java
 * 常量与 V252 迁移 SQL 同形 (迁移后模板形状断言)。
 */
class ApprovalCtrlPropsValidatorPresetTest {

    private static final String V252 = "src/main/resources/db/migration/"
            + "V252__reim_template_lock.sql";
    private static final Pattern CHILD = Pattern.compile(
            "\\{\"t\": \"([^\"]*)\", \"name\": \"([^\"]*)\"(?:, \"dictType\": \"([^\"]*)\")?,"
                    + " \"required\": (true|false)\\}");

    @Test
    @DisplayName("内置五列原样 = 放行 (列名前后空白归一后仍算同形)")
    void builtinChildrenPass() {
        assertThat(ApprovalCtrlPropsValidator.samePresetChildren(children("费用类型", true)))
                .isTrue();
        assertThat(ApprovalCtrlPropsValidator.samePresetChildren(children(" 费用类型 ", true)))
                .isTrue();
    }

    @Test
    @DisplayName("列名/必填/字典绑定/增删列/列序任一改动 = 拒")
    void lockedColumnsRejectAnyChange() {
        assertThat(ApprovalCtrlPropsValidator.samePresetChildren(children("费用类别", true)))
                .as("改列名").isFalse();
        assertThat(ApprovalCtrlPropsValidator.samePresetChildren(children("费用类型", false)))
                .as("改必填").isFalse();
        List<ApprovalCtrlProps.Child> dictOff = children("费用类型", true);
        dictOff.set(0, new ApprovalCtrlProps.Child("dictPick", "费用类型", true, "other", null));
        assertThat(ApprovalCtrlPropsValidator.samePresetChildren(dictOff))
                .as("改字典绑定").isFalse();
        List<ApprovalCtrlProps.Child> extra = children("费用类型", true);
        extra.add(new ApprovalCtrlProps.Child("text", "备注", false, null, null));
        assertThat(ApprovalCtrlPropsValidator.samePresetChildren(extra))
                .as("加列").isFalse();
        List<ApprovalCtrlProps.Child> missing = children("费用类型", true);
        missing.remove(missing.size() - 1);
        assertThat(ApprovalCtrlPropsValidator.samePresetChildren(missing))
                .as("删列").isFalse();
        List<ApprovalCtrlProps.Child> reordered = children("费用类型", true);
        reordered.add(reordered.remove(0));
        assertThat(ApprovalCtrlPropsValidator.samePresetChildren(reordered))
                .as("换列序").isFalse();
        assertThat(ApprovalCtrlPropsValidator.samePresetChildren(null))
                .as("无 children").isFalse();
    }

    @Test
    @DisplayName("V252 迁移 SQL 的 lines.children 与 PRESET_REIM_LINES 常量逐列同形 (两源漂移即红)")
    void migrationSqlMatchesPresetConstant() throws IOException {
        String sql = Files.readString(Path.of(V252), StandardCharsets.UTF_8);
        List<ApprovalCtrlConstants.PresetChild> preset = ApprovalCtrlConstants.PRESET_REIM_LINES;
        List<ApprovalCtrlConstants.PresetChild> fromSql = new ArrayList<>();
        Matcher m = CHILD.matcher(sql);
        while (m.find()) {
            fromSql.add(new ApprovalCtrlConstants.PresetChild(m.group(1), m.group(2),
                    Boolean.parseBoolean(m.group(4)), m.group(3)));
        }
        assertThat(fromSql).as("迁移里恰好内置五列").hasSize(preset.size());
        for (int i = 0; i < preset.size(); i++) {
            ApprovalCtrlConstants.PresetChild p = preset.get(i);
            ApprovalCtrlConstants.PresetChild s = fromSql.get(i);
            assertThat(s.t()).as("第 %d 列类型", i + 1).isEqualTo(p.t());
            assertThat(s.name()).as("第 %d 列列名", i + 1).isEqualTo(p.name());
            assertThat(s.required()).as("第 %d 列必填", i + 1).isEqualTo(p.required());
            assertThat(s.dictType()).as("第 %d 列字典绑定", i + 1).isEqualTo(p.dictType());
        }
    }

    /** 内置五列 (首列列名/必填可换值用于反例; 其余照常量) */
    private static List<ApprovalCtrlProps.Child> children(String firstName, boolean firstRequired) {
        List<ApprovalCtrlConstants.PresetChild> preset = ApprovalCtrlConstants.PRESET_REIM_LINES;
        List<ApprovalCtrlProps.Child> out = new ArrayList<>();
        for (int i = 0; i < preset.size(); i++) {
            ApprovalCtrlConstants.PresetChild p = preset.get(i);
            out.add(new ApprovalCtrlProps.Child(p.t(), i == 0 ? firstName : p.name(),
                    i == 0 ? firstRequired : p.required(), p.dictType(), null));
        }
        return out;
    }
}
