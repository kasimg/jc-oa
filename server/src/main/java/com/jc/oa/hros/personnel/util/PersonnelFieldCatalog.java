package com.jc.oa.hros.personnel.util;

import com.jc.oa.hros.personnel.PersonnelEditFieldTexts;
import com.jc.oa.hros.personnel.PersonnelFieldTexts;
import com.jc.oa.hros.personnel.PersonnelHeaderTexts;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.regex.Pattern;

/**
 * 员工字段字典目录 (info/new 五 section / 22 组 / 178 字段 + 编辑组 62 键 + 列头 62 系统列/14 默认列)。
 * 只做紧凑文本行的解析与按组/键查询, 不碰 DB; 自定义字段由服务层追加。
 */
public final class PersonnelFieldCatalog {

    /** 字段定义 (键/名/控件码/组号) */
    public record FieldDef(String key, String name, int fieldType, int group) {
    }

    /** 分组定义 (所属 section/组号/组名) */
    public record GroupDef(String section, int groupId, String title) {
    }

    /** section 定义 (键/名) */
    public record SectionDef(String section, String name) {
    }

    /** 列头字段定义 (固定列多一个停靠位; 宽/提示照原站基线) */
    public record HeaderDef(String key, String name, int fieldType, String businessType,
            boolean fixed, String dock, int group, int width, boolean tooltip) {
    }

    private static final List<SectionDef> SECTIONS = parseSections();
    private static final Map<Integer, GroupDef> GROUP_BY_ID = parseGroups();
    private static final List<FieldDef> INFO_FIELDS = parseInfoFields();
    private static final Map<String, FieldDef> FIELD_BY_KEY = parseFields();
    private static final List<HeaderDef> FIXED_HEADERS = parseFixedHeaders();
    private static final List<HeaderDef> SYSTEM_HEADERS = parseSystemHeaders();
    private static final Map<String, HeaderDef> HEADER_BY_KEY = parseHeaders();

    private PersonnelFieldCatalog() {
    }

    /** 全部 section (顺序照原站 info/new) */
    public static List<SectionDef> sections() {
        return SECTIONS;
    }

    /** 某 section 下的分组 (顺序照原站) */
    public static List<GroupDef> groupsOf(String section) {
        List<GroupDef> out = new ArrayList<>();
        for (GroupDef group : GROUP_BY_ID.values()) {
            if (group.section().equals(section)) {
                out.add(group);
            }
        }
        return out;
    }

    /** 某组的字段定义 (只含 info/new 的 178 条, 按字典顺序) */
    public static List<FieldDef> fieldsOfGroup(int groupId) {
        List<FieldDef> out = new ArrayList<>();
        for (FieldDef field : INFO_FIELDS) {
            if (field.group() == groupId) {
                out.add(field);
            }
        }
        return out;
    }

    /** 编辑组字段定义 (键顺序照原站 edit_info, 缺字典行时按列头补齐) */
    public static List<FieldDef> editFields(int groupId) {
        String[] keys = switch (groupId) {
            case PersonnelFieldTexts.EDIT_GROUP_WORK -> PersonnelEditFieldTexts.EDIT_WORK_KEYS;
            case PersonnelFieldTexts.EDIT_GROUP_BASIC -> PersonnelEditFieldTexts.EDIT_BASIC_KEYS;
            case PersonnelFieldTexts.EDIT_GROUP_CONTACT -> PersonnelEditFieldTexts.EDIT_CONTACT_KEYS;
            default -> new String[0];
        };
        List<FieldDef> out = new ArrayList<>();
        for (String key : keys) {
            FieldDef field = field(key);
            if (field != null) {
                out.add(field);
            }
        }
        return out;
    }

    /** 键 → 字段定义 (字典未收录时用列头行补齐, 再查不到 = null) */
    public static FieldDef field(String key) {
        FieldDef field = FIELD_BY_KEY.get(key);
        if (field != null) {
            return field;
        }
        HeaderDef header = HEADER_BY_KEY.get(key);
        return header == null ? null : new FieldDef(header.key(), header.name(),
                header.fieldType(), header.group());
    }

    /** 键 → 列头定义 (非列头字段 = null) */
    public static HeaderDef header(String key) {
        return HEADER_BY_KEY.get(key);
    }

    /** 62 个系统字段 (不含默认六列与默认附加八列; 顺序照原站) */
    public static List<HeaderDef> headerFields() {
        return SYSTEM_HEADERS;
    }

    /** 常驻首列 (头像/姓名/试用期/离职日期/离职类型/离职原因) */
    public static List<HeaderDef> fixedFields() {
        return FIXED_HEADERS;
    }

    /** 全部可保存列键 (固定 + 系统 + 默认附加) */
    public static List<String> headerKeys() {
        return List.copyOf(HEADER_BY_KEY.keySet());
    }

    /** 组名 (未登记组给兜底文案) */
    public static String groupTitle(int groupId) {
        GroupDef group = GROUP_BY_ID.get(groupId);
        return group == null ? String.format(PersonnelFieldTexts.GROUP_FALLBACK, groupId)
                : group.title();
    }

    /** section 名 (未登记 section 原样返回键) */
    public static String sectionName(String section) {
        for (SectionDef def : SECTIONS) {
            if (def.section().equals(section)) {
                return def.name();
            }
        }
        return section;
    }

    private static List<SectionDef> parseSections() {
        List<SectionDef> out = new ArrayList<>();
        for (String line : PersonnelFieldTexts.SECTIONS) {
            String[] parts = split(line, PersonnelFieldTexts.FIELD_SEP);
            out.add(new SectionDef(parts[0], parts[1]));
        }
        return List.copyOf(out);
    }

    private static Map<Integer, GroupDef> parseGroups() {
        Map<Integer, GroupDef> out = new LinkedHashMap<>();
        for (String line : PersonnelFieldTexts.GROUPS) {
            String[] parts = split(line, PersonnelFieldTexts.FIELD_SEP);
            int id = Integer.parseInt(parts[1]);
            out.put(id, new GroupDef(parts[0], id, parts[2]));
        }
        return out;
    }

    private static List<FieldDef> parseInfoFields() {
        List<FieldDef> out = new ArrayList<>();
        for (String line : PersonnelFieldTexts.FIELDS) {
            String[] parts = split(line, PersonnelFieldTexts.FIELD_SEP);
            out.add(new FieldDef(parts[0], parts[1],
                    Integer.parseInt(parts[2]), Integer.parseInt(parts[3])));
        }
        return List.copyOf(out);
    }

    private static Map<String, FieldDef> parseFields() {
        Map<String, FieldDef> out = new LinkedHashMap<>();
        for (FieldDef field : INFO_FIELDS) {
            out.putIfAbsent(field.key(), field);
        }
        for (String line : PersonnelEditFieldTexts.EXTRA_FIELDS) {
            String[] parts = split(line, PersonnelFieldTexts.FIELD_SEP);
            out.putIfAbsent(parts[0], new FieldDef(parts[0], parts[1],
                    Integer.parseInt(parts[2]), Integer.parseInt(parts[3])));
        }
        return out;
    }

    private static List<HeaderDef> parseFixedHeaders() {
        List<HeaderDef> out = new ArrayList<>();
        for (String line : PersonnelHeaderTexts.FIXED_FIELDS) {
            out.add(parseExtraHeader(line));
        }
        for (String line : PersonnelHeaderTexts.SELECTED_FIELDS) {
            out.add(parseExtraHeader(line));
        }
        return List.copyOf(out);
    }

    private static HeaderDef parseExtraHeader(String line) {
        String[] parts = split(line, PersonnelHeaderTexts.HEADER_SEP);
        return new HeaderDef(parts[0], parts[1], Integer.parseInt(parts[3]), parts[2],
                PersonnelHeaderTexts.FIXED_TRUE.equalsIgnoreCase(parts[4]), parts[5],
                Integer.parseInt(parts[6]), Integer.parseInt(parts[7]),
                Boolean.parseBoolean(parts[8]));
    }

    private static List<HeaderDef> parseSystemHeaders() {
        List<HeaderDef> out = new ArrayList<>();
        for (String line : PersonnelHeaderTexts.HEADER_FIELDS) {
            String[] parts = split(line, PersonnelHeaderTexts.HEADER_SEP);
            out.add(new HeaderDef(parts[0], parts[1], Integer.parseInt(parts[2]), parts[3],
                    false, PersonnelFieldTexts.EMPTY_TEXT, Integer.parseInt(parts[4]),
                    Integer.parseInt(parts[5]), Boolean.parseBoolean(parts[6])));
        }
        return List.copyOf(out);
    }

    private static Map<String, HeaderDef> parseHeaders() {
        Map<String, HeaderDef> out = new LinkedHashMap<>();
        for (HeaderDef def : FIXED_HEADERS) {
            out.put(def.key(), def);
        }
        for (HeaderDef def : SYSTEM_HEADERS) {
            out.put(def.key(), def);
        }
        return out;
    }

    private static String[] split(String line, String separator) {
        return line.split(Pattern.quote(separator), -1);
    }
}
