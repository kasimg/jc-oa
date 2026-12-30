package com.jc.oa.hros.personnel;

import com.jc.oa.hros.personnel.dto.EntryOptionView;
import com.jc.oa.hros.personnel.enums.AccountTypeEnum;
import com.jc.oa.hros.personnel.enums.CredentialsTypeEnum;
import com.jc.oa.hros.personnel.enums.EducationEnum;
import com.jc.oa.hros.personnel.enums.MaritalStatusEnum;
import com.jc.oa.hros.personnel.enums.PoliticsStatusEnum;
import com.jc.oa.hros.personnel.enums.SexEnum;
import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * 入职登记表自助填报文案/选项单源 (红线 C21: 中文长句不收散落字面量)。
 * 选项值 = 员工主档落库码; 文本类选项 (民族/银行/关系) 原样回写文本列。
 */
public final class PersonnelEntryFormTexts {

    // ==== 链接状态 (门户展示三态 + 无效态) ====
    public static final String STATE_VALID = "valid";
    public static final String STATE_SUBMITTED = "submitted";
    public static final String STATE_EXPIRED = "expired";
    public static final String STATE_INVALID = "invalid";
    public static final String STATE_NONE = "none";

    /** 入职声明正文 (自拟口径, 非原站文案) */
    public static final String STATEMENT = "本人承诺所填信息真实、准确、完整，如有虚假或隐瞒，愿承担相应责任。";

    /** 布尔控件 (type=19) 的取值 */
    public static final String OPTION_TRUE = "true";
    public static final String OPTION_FALSE = "false";


    /** 多行段必填报错 (段名 + 至少一行) */
    public static final String BLOCK_REQUIRED_ROW = "%s 至少填写一行";

    /** 提交体解析失败日志 (payload 坏档时降级为空提交, 不挡 HR 读提交状态) */
    public static final String LOG_PAYLOAD_BROKEN = "入职登记表 payload 解析失败 tokenId={}";
    public static final int MAX_TEXT = 200;
    public static final int MAX_LONG_TEXT = 2000;
    public static final int MAX_SIGNATURE = 2_000_000;

    /** 工作经历回写 work_desc 的拼段标签 (登记表多出的离职原因/证明人/备注进工作描述) */
    public static final String WORK_DESC_PART_SEP = "；";
    public static final String WORK_DESC_LEAVE_REASON = "离职原因：";
    public static final String WORK_DESC_REFEREE = "证明人：";
    public static final String WORK_DESC_REFEREE_TEL = "证明人电话：";
    public static final String WORK_DESC_REMARK = "工作备注：";
    public static final int WORK_DESC_MAX = 500;

    private static final List<EntryOptionView> BOOL_OPTIONS =
            List.of(new EntryOptionView(OPTION_TRUE, "是"), new EntryOptionView(OPTION_FALSE, "否"));

    private PersonnelEntryFormTexts() {
    }

    /** 段号 → 中文段名 (单源在字段配置 PersonnelEntrySignTexts) */
    public static String blockTitle(int sort) {
        return PersonnelEntrySignTexts.blockTitle(sort);
    }

    /** 各下拉/单选字段的候选值 (键 = 字段键; 未列出的 type=5/6 由前端退化为文本框) */
    public static Map<String, List<EntryOptionView>> options() {
        Map<String, List<EntryOptionView>> out = new LinkedHashMap<>();
        out.put("sex", Arrays.stream(SexEnum.values())
                .map(e -> new EntryOptionView(String.valueOf(e.code()), e.text())).toList());
        out.put("politicsStatus", Arrays.stream(PoliticsStatusEnum.values())
                .map(e -> new EntryOptionView(String.valueOf(e.code()), e.text())).toList());
        out.put("credentialsType", Arrays.stream(CredentialsTypeEnum.values())
                .map(e -> new EntryOptionView(String.valueOf(e.code()), e.text())).toList());
        out.put("isMarried", Arrays.stream(MaritalStatusEnum.values())
                .map(e -> new EntryOptionView(String.valueOf(e.code()), e.text())).toList());
        out.put("accountType", Arrays.stream(AccountTypeEnum.values())
                .map(e -> new EntryOptionView(String.valueOf(e.code()), e.text())).toList());
        out.put("education", Arrays.stream(EducationEnum.values())
                .map(e -> new EntryOptionView(String.valueOf(e.code()), e.text())).toList());
        out.put("nation", textOptions("汉族", "回族", "满族", "蒙古族", "壮族", "维吾尔族", "藏族",
                "苗族", "彝族", "土家族", "朝鲜族", "侗族", "瑶族", "白族", "其他"));
        out.put("bankName", textOptions("中国工商银行", "中国建设银行", "中国农业银行", "中国银行",
                "交通银行", "招商银行", "浦发银行", "中国民生银行", "兴业银行", "中信银行", "光大银行",
                "平安银行", "华夏银行", "广发银行", "中国邮政储蓄银行", "其他"));
        out.put("relativeRelation", textOptions("配偶", "父亲", "母亲", "子女", "兄弟姐妹", "其他"));
        out.put("entryStatement", List.of(new EntryOptionView(STATEMENT, STATEMENT)));
        for (String key : List.of("hasChildren", "isFirstSocialsecurity", "isFirstHousingfund",
                "contactIsPrimary")) {
            out.put(key, BOOL_OPTIONS);
        }
        return out;
    }

    private static List<EntryOptionView> textOptions(String... labels) {
        return Arrays.stream(labels).map(label -> new EntryOptionView(label, label)).toList();
    }
}
