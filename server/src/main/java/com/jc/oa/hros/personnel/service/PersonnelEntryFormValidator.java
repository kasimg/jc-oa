package com.jc.oa.hros.personnel.service;

import com.jc.oa.common.base.OaTexts;
import com.jc.oa.common.base.OaTime;
import com.jc.oa.hros.personnel.PersonnelEntryFormTexts;
import com.jc.oa.hros.personnel.PersonnelEntrySignTexts;
import com.jc.oa.hros.personnel.PersonnelErrorCode;
import com.jc.oa.hros.personnel.PersonnelFieldConstants;
import com.jc.oa.hros.personnel.dto.EntryOptionView;
import com.jc.oa.hros.personnel.dto.EntrySignFieldBlockView;
import com.jc.oa.hros.personnel.dto.EntrySignFieldItemView;
import com.jc.oa.hros.personnel.dto.EntrySubmitRequest;
import java.time.YearMonth;
import java.time.format.DateTimeParseException;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;
import org.springframework.stereotype.Component;

import static com.jc.oa.hros.personnel.PersonnelEntryFormKeys.ACCOUNT_TYPE;
import static com.jc.oa.hros.personnel.PersonnelEntryFormKeys.ACCOUNT_ADDRESS;
import static com.jc.oa.hros.personnel.PersonnelEntryFormKeys.ACCOUNT_CITY_NAME;
import static com.jc.oa.hros.personnel.PersonnelEntryFormKeys.BANK;
import static com.jc.oa.hros.personnel.PersonnelEntryFormKeys.BANK_NAME;
import static com.jc.oa.hros.personnel.PersonnelEntryFormKeys.BIRTHDAY;
import static com.jc.oa.hros.personnel.PersonnelEntryFormKeys.CONTACT_IS_PRIMARY;
import static com.jc.oa.hros.personnel.PersonnelEntryFormKeys.CREDENTIALS_NO;
import static com.jc.oa.hros.personnel.PersonnelEntryFormKeys.CREDENTIALS_TYPE;
import static com.jc.oa.hros.personnel.PersonnelEntryFormKeys.EDUCATION;
import static com.jc.oa.hros.personnel.PersonnelEntryFormKeys.EMAIL;
import static com.jc.oa.hros.personnel.PersonnelEntryFormKeys.EMP_NAME;
import static com.jc.oa.hros.personnel.PersonnelEntryFormKeys.ENROLLMENT_DT;
import static com.jc.oa.hros.personnel.PersonnelEntryFormKeys.FIRST_WORK_DATE;
import static com.jc.oa.hros.personnel.PersonnelEntryFormKeys.GRADUATION_DT;
import static com.jc.oa.hros.personnel.PersonnelEntryFormKeys.HAS_CHILDREN;
import static com.jc.oa.hros.personnel.PersonnelEntryFormKeys.HOUSING_FUND_NO;
import static com.jc.oa.hros.personnel.PersonnelEntryFormKeys.IS_FIRST_HOUSING_FUND;
import static com.jc.oa.hros.personnel.PersonnelEntryFormKeys.IS_FIRST_SOCIAL_SECURITY;
import static com.jc.oa.hros.personnel.PersonnelEntryFormKeys.IS_MARRIED;
import static com.jc.oa.hros.personnel.PersonnelEntryFormKeys.MOBILE;
import static com.jc.oa.hros.personnel.PersonnelEntryFormKeys.NATION;
import static com.jc.oa.hros.personnel.PersonnelEntryFormKeys.NATIVE_CITY_NAME;
import static com.jc.oa.hros.personnel.PersonnelEntryFormKeys.POLITICS_STATUS;
import static com.jc.oa.hros.personnel.PersonnelEntryFormKeys.PROFESSION;
import static com.jc.oa.hros.personnel.PersonnelEntryFormKeys.QQ;
import static com.jc.oa.hros.personnel.PersonnelEntryFormKeys.RELATIVE_BIRTHDAY;
import static com.jc.oa.hros.personnel.PersonnelEntryFormKeys.RESIDENTIAL_ADDRESS;
import static com.jc.oa.hros.personnel.PersonnelEntryFormKeys.SCHOOL;
import static com.jc.oa.hros.personnel.PersonnelEntryFormKeys.SEX;
import static com.jc.oa.hros.personnel.PersonnelEntryFormKeys.SIGNATURE;
import static com.jc.oa.hros.personnel.PersonnelEntryFormKeys.SKILL_RECEIVE_DT;
import static com.jc.oa.hros.personnel.PersonnelEntryFormKeys.SKILL_VALID_END_DT;
import static com.jc.oa.hros.personnel.PersonnelEntryFormKeys.SKILL_VALID_START_DT;
import static com.jc.oa.hros.personnel.PersonnelEntryFormKeys.SOCIAL_SECURITY_PC_NO;
import static com.jc.oa.hros.personnel.PersonnelEntryFormKeys.WAGE_CARD_NO;
import static com.jc.oa.hros.personnel.PersonnelEntryFormKeys.WECHAT;
import static com.jc.oa.hros.personnel.PersonnelEntryFormKeys.WORK_DUTY;
import static com.jc.oa.hros.personnel.PersonnelEntryFormKeys.WORK_END_DT;
import static com.jc.oa.hros.personnel.PersonnelEntryFormKeys.WORK_NAME;
import static com.jc.oa.hros.personnel.PersonnelEntryFormKeys.WORK_START_DT;

/**
 * 入职登记表提交校验与归一 (只认配置内的字段; 未配置键丢弃, 空值归一为 null)。
 * 必填按 field 配置逐项判; 多行段有任一必填项时要求至少一行非空。
 */
@Component
public class PersonnelEntryFormValidator {

    private static final List<EntrySignFieldBlockView> BLOCKS = PersonnelEntrySignTexts.blocks();

    private static final Map<String, String> TITLES = titles();

    private static final Set<String> DATE_KEYS = Set.of(BIRTHDAY, FIRST_WORK_DATE,
            ENROLLMENT_DT, GRADUATION_DT, WORK_START_DT, WORK_END_DT,
            SKILL_RECEIVE_DT, SKILL_VALID_START_DT, SKILL_VALID_END_DT);

    private static final Set<String> MONTH_KEYS = Set.of(RELATIVE_BIRTHDAY);

    private static final Set<String> BOOL_KEYS = Set.of(HAS_CHILDREN, IS_FIRST_SOCIAL_SECURITY,
            IS_FIRST_HOUSING_FUND, CONTACT_IS_PRIMARY);

    private static final Set<String> CODE_KEYS = Set.of(SEX, POLITICS_STATUS, CREDENTIALS_TYPE,
            IS_MARRIED, ACCOUNT_TYPE, EDUCATION);

    private static final Map<String, Integer> MAX_LENGTHS = maxLengths();

    /** 提交体归一 + 校验: 失败抛 PER-1087 / PER-1079 */
    public EntrySubmitRequest normalize(EntrySubmitRequest req) {
        Map<String, String> fields = cleanSingle(req.fields());
        Map<String, List<Map<String, String>>> rows = cleanRows(req.blockRows());
        assertRequired(fields, rows);
        assertValues(fields, rows);
        return new EntrySubmitRequest(fields, rows);
    }

    private static Map<String, String> cleanSingle(Map<String, String> input) {
        Map<String, String> raw = input == null ? Map.of() : input;
        Map<String, String> out = new LinkedHashMap<>();
        for (EntrySignFieldBlockView block : BLOCKS) {
            if (block.multiple()) {
                continue;
            }
            for (EntrySignFieldItemView item : block.items()) {
                String value = clean(raw.get(item.fieldKey()), item.fieldKey());
                if (value != null) {
                    out.put(item.fieldKey(), value);
                }
            }
        }
        return out;
    }

    private static Map<String, List<Map<String, String>>> cleanRows(
            Map<String, List<Map<String, String>>> input) {
        Map<String, List<Map<String, String>>> raw = input == null ? Map.of() : input;
        Map<String, List<Map<String, String>>> out = new LinkedHashMap<>();
        for (EntrySignFieldBlockView block : BLOCKS) {
            if (!block.multiple()) {
                continue;
            }
            List<Map<String, String>> rows = new ArrayList<>();
            for (Map<String, String> row : raw.getOrDefault(String.valueOf(block.sort()), List.of())) {
                Map<String, String> cleaned = cleanRow(block, row);
                if (!cleaned.isEmpty()) {
                    rows.add(cleaned);
                }
            }
            out.put(String.valueOf(block.sort()), rows);
        }
        return out;
    }

    private static Map<String, String> cleanRow(EntrySignFieldBlockView block,
            Map<String, String> row) {
        Map<String, String> raw = row == null ? Map.of() : row;
        Map<String, String> out = new LinkedHashMap<>();
        for (EntrySignFieldItemView item : block.items()) {
            String value = clean(raw.get(item.fieldKey()), item.fieldKey());
            if (value != null) {
                out.put(item.fieldKey(), value);
            }
        }
        return out;
    }

    private static String clean(String raw, String key) {
        String value = OaTexts.blankToNull(raw);
        if (value == null) {
            return null;
        }
        int max = MAX_LENGTHS.getOrDefault(key, PersonnelEntryFormTexts.MAX_TEXT);
        if (value.length() > max) {
            throw PersonnelErrorCode.FIELD_VALUE_INVALID.of(titleOf(key));
        }
        return value;
    }

    private static void assertRequired(Map<String, String> fields,
            Map<String, List<Map<String, String>>> rows) {
        Set<String> missing = new LinkedHashSet<>();
        for (EntrySignFieldBlockView block : BLOCKS) {
            if (block.multiple()) {
                assertRowsRequired(block, rows.getOrDefault(String.valueOf(block.sort()), List.of()),
                        missing);
            } else {
                for (EntrySignFieldItemView item : block.items()) {
                    if (item.required() && fields.get(item.fieldKey()) == null) {
                        missing.add(item.title());
                    }
                }
            }
        }
        if (!missing.isEmpty()) {
            throw PersonnelErrorCode.ENTRY_REQUIRED_MISSING.of(
                    String.join(PersonnelFieldConstants.BLOCK_VALUE_SEP, missing));
        }
    }

    private static void assertRowsRequired(EntrySignFieldBlockView block,
            List<Map<String, String>> rows, Set<String> missing) {
        boolean anyRequired = block.items().stream().anyMatch(EntrySignFieldItemView::required);
        if (anyRequired && rows.isEmpty()) {
            missing.add(String.format(PersonnelEntryFormTexts.BLOCK_REQUIRED_ROW, block.title()));
            return;
        }
        for (Map<String, String> row : rows) {
            for (EntrySignFieldItemView item : block.items()) {
                if (item.required() && row.get(item.fieldKey()) == null) {
                    missing.add(item.title());
                }
            }
        }
    }

    private static void assertValues(Map<String, String> fields,
            Map<String, List<Map<String, String>>> rows) {
        for (Map.Entry<String, String> entry : fields.entrySet()) {
            assertValue(entry.getKey(), entry.getValue());
        }
        for (List<Map<String, String>> blockRows : rows.values()) {
            for (Map<String, String> row : blockRows) {
                for (Map.Entry<String, String> entry : row.entrySet()) {
                    assertValue(entry.getKey(), entry.getValue());
                }
            }
        }
    }

    private static void assertValue(String key, String value) {
        if (DATE_KEYS.contains(key) && OaTime.parseDate(value) == null) {
            throw PersonnelErrorCode.FIELD_VALUE_INVALID.of(titleOf(key));
        }
        if (MONTH_KEYS.contains(key) && !isMonth(value)) {
            throw PersonnelErrorCode.FIELD_VALUE_INVALID.of(titleOf(key));
        }
        if (BOOL_KEYS.contains(key) && !PersonnelEntryFormTexts.OPTION_TRUE.equals(value)
                && !PersonnelEntryFormTexts.OPTION_FALSE.equals(value)) {
            throw PersonnelErrorCode.FIELD_VALUE_INVALID.of(titleOf(key));
        }
        if (CODE_KEYS.contains(key) && !codeSet(key).contains(value)) {
            throw PersonnelErrorCode.FIELD_VALUE_INVALID.of(titleOf(key));
        }
    }

    private static boolean isMonth(String value) {
        try {
            YearMonth.parse(value);
            return true;
        } catch (DateTimeParseException e) { // swallow-ok: yyyy-MM 格式探测, 解析失败即 false 走字段校验报错
            return false;
        }
    }

    /** 码值域单源 = 门户下拉候选 (PersonnelEntryFormTexts.options), 不另立一份硬编码码表 */
    private static Set<String> codeSet(String key) {
        return PersonnelEntryFormTexts.options().getOrDefault(key, List.of()).stream()
                .map(EntryOptionView::value)
                .collect(Collectors.toCollection(LinkedHashSet::new));
    }

    private static Map<String, String> titles() {
        Map<String, String> out = new LinkedHashMap<>();
        for (EntrySignFieldBlockView block : BLOCKS) {
            for (EntrySignFieldItemView item : block.items()) {
                out.put(item.fieldKey(), item.title());
            }
        }
        return out;
    }

    private static Map<String, Integer> maxLengths() {
        Map<String, Integer> out = new LinkedHashMap<>();
        out.put(EMP_NAME, 20);
        out.put(MOBILE, 20);
        out.put(EMAIL, 100);
        out.put(QQ, 30);
        out.put(WECHAT, 50);
        out.put(RESIDENTIAL_ADDRESS, 255);
        out.put(NATION, 50);
        out.put(CREDENTIALS_NO, 50);
        out.put(NATIVE_CITY_NAME, 100);
        out.put(ACCOUNT_CITY_NAME, 100);
        out.put(ACCOUNT_ADDRESS, 255);
        out.put(BANK_NAME, 100);
        out.put(BANK, 150);
        out.put(WAGE_CARD_NO, 50);
        out.put(SOCIAL_SECURITY_PC_NO, 50);
        out.put(HOUSING_FUND_NO, 50);
        out.put(SCHOOL, 100);
        out.put(PROFESSION, 100);
        out.put(WORK_NAME, 100);
        out.put(WORK_DUTY, 500);
        out.put(SIGNATURE, PersonnelEntryFormTexts.MAX_SIGNATURE);
        return out;
    }

    private static String titleOf(String key) {
        return TITLES.getOrDefault(key, key);
    }
}
