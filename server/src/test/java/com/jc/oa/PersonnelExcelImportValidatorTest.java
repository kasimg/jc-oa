package com.jc.oa;

import com.jc.oa.common.web.BizException;
import com.jc.oa.hros.personnel.PersonnelFieldConstants;
import com.jc.oa.hros.personnel.service.PersonnelExcelImportValidator;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockMultipartFile;
import java.util.ArrayList;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * 花名册导入闸单测 (红线 I 节 24: 规则外置 PersonnelExcelImportValidator 后的行为钉,
 * 纯参数闸无查库依赖直接实例化): 文件层空/超大/扩展名 → 数据行层空/超行 →
 * 表头必填列 (新增=姓名/更新=工号) → 全空数据。
 */
class PersonnelExcelImportValidatorTest {

    private final PersonnelExcelImportValidator validator = new PersonnelExcelImportValidator();

    @Test
    void fileGateCoversEmptySizeTypeInOrder() {
        assertCode("PER-1072", () -> validator.checkImportFile(null));
        assertCode("PER-1072", () -> validator.checkImportFile(
                file("roster.xlsx", new byte[0])));
        assertCode("PER-1080", () -> validator.checkImportFile(file("roster.xlsx",
                new byte[(int) (PersonnelFieldConstants.IMPORT_MAX_BYTES + 1)])));
        assertCode("PER-1073", () -> validator.checkImportFile(
                file("roster.txt", new byte[1])));
        assertThatCode(() -> validator.checkImportFile(
                file("roster.xls", new byte[1]))).doesNotThrowAnyException();
    }

    @Test
    void rowGateRejectsEmptySheetAndOverLimit() {
        assertCode("PER-1081", () -> validator.checkRows(List.of()));
        assertCode("PER-1075", () -> validator.checkRows(
                rowsOf(PersonnelFieldConstants.IMPORT_MAX_ROWS + 2)));
        assertThatCode(() -> validator.checkRows(
                rowsOf(PersonnelFieldConstants.IMPORT_MAX_ROWS + 1))).doesNotThrowAnyException();
    }

    @Test
    void headerGateKeysOnImportMode() {
        assertCode("PER-1082", () -> validator.checkHeader(-1, 3, 1));
        assertCode("PER-1082", () -> validator.checkHeader(2, -1, 2));
        assertThatCode(() -> validator.checkHeader(-1, 3, 2)).doesNotThrowAnyException();
    }

    @Test
    void hasDataGateRejectsHeaderOnlySheet() {
        assertCode("PER-1081", () -> validator.checkHasData(false));
        assertThatCode(() -> validator.checkHasData(true)).doesNotThrowAnyException();
    }

    private static MockMultipartFile file(String name, byte[] content) {
        return new MockMultipartFile("file", name, null, content);
    }

    private static List<List<String>> rowsOf(int size) {
        List<List<String>> rows = new ArrayList<>();
        rows.add(List.of("姓名", "工号"));
        for (int i = 1; i < size; i++) {
            rows.add(List.of("人" + i, "NO" + i));
        }
        return rows;
    }

    private static void assertCode(String expected, Runnable call) {
        assertThatThrownBy(call::run)
                .isInstanceOfSatisfying(BizException.class,
                        e -> assertThat(e.getErrorCode().code()).isEqualTo(expected));
    }
}
