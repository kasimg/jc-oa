package com.jc.oa.hros.personnel;

import com.jc.oa.hros.personnel.dto.EntrySignFieldBlockView;
import com.jc.oa.hros.personnel.dto.EntrySignFieldItemView;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * 入职登记表字段配置文案单源 (只读, 对齐原站 field_list 的「分块 + 多行段」形状)。
 * 字段标题用本仓员工档案既有叫法; 仅作候选人自助填报的展示配置, 不落库、不参与花名册主档写入。
 */
public final class PersonnelEntrySignTexts {

    /** 字段项定义 (键/标题/控件码/必填) */
    private record ItemDef(String key, String title, int type, boolean required) {
    }

    /** 分块定义 (排序/可否多行/字段项) */
    private record BlockDef(int sort, boolean multiple, List<ItemDef> items) {
    }

    private static final String TEXT = "请输入";
    private static final String PICK = "请选择";

    private static final Map<Integer, String> BLOCK_TITLES = blockTitles();

    private static final List<BlockDef> BLOCKS = List.of(
            block(1, false,
                    item("empName", "姓名", 1, true),
                    item("nation", "民族", 5, false),
                    item("politicsStatus", "政治面貌", 5, false),
                    item("credentialsType", "证件类型", 5, false),
                    item("credentialsNo", "证件号码", 1, false),
                    item("sex", "性别", 4, false),
                    item("birthday", "出生日期", 12, false),
                    item("isMarried", "婚姻状况", 5, false),
                    item("hasChildren", "是否已育", 19, false),
                    item("firstWorkDate", "参加工作时间", 3, false),
                    item("nativeCityName", "籍贯", 17, false),
                    item("accountType", "户口性质", 5, false),
                    item("accountCityName", "户籍城市", 17, false),
                    item("accountAddress", "户籍地址", 7, false)),
            block(2, false,
                    item("bankName", "开户银行", 5, false),
                    item("bank", "工资卡开户行", 1, false),
                    item("wageCardNo", "工资卡号", 1, false)),
            block(3, false,
                    item("isFirstSocialsecurity", "本地首次缴纳社保", 19, false),
                    item("socialSecurityPcNo", "个人社保账号", 1, false),
                    item("isFirstHousingfund", "本地首次缴纳公积金", 19, false),
                    item("housingFundNo", "个人公积金账号", 1, false)),
            block(4, false,
                    item("mobile", "手机号码", 1, true),
                    item("email", "个人邮箱", 1, false),
                    item("qq", "QQ 号", 1, false),
                    item("wechat", "微信号", 1, false),
                    item("residentialAddress", "现居住地", 7, false)),
            block(5, true,
                    item("enrollmentDt", "教育开始时间", 3, false),
                    item("graduationDt", "教育结束时间", 3, false),
                    item("school", "毕业院校", 6, false),
                    item("profession", "毕业专业", 1, false),
                    item("education", "学历", 5, true),
                    item("certificateNo", "毕业证书编号", 1, false),
                    item("degreeNo", "学位证书编号", 1, false),
                    item("eduRemark", "教育备注", 7, false)),
            block(6, true,
                    item("workStartDt", "工作开始时间", 3, false),
                    item("workEndDt", "工作结束时间", 3, false),
                    item("workName", "工作单位", 1, true),
                    item("workDuty", "职务", 1, false),
                    item("workLeaveReason", "离职原因", 7, false),
                    item("referee", "证明人", 1, false),
                    item("refereeTel", "证明人电话", 1, false),
                    item("workRemark", "工作备注", 7, false)),
            block(7, true,
                    item("contactName", "紧急联系人", 1, true),
                    item("contactRelationship", "关系", 1, true),
                    item("contactPhone", "联系电话", 1, true),
                    item("contactAddress", "联系人地址", 1, false),
                    item("contactIsPrimary", "是否主要联系人", 19, false)),
            block(8, true,
                    item("relativeName", "家庭成员姓名", 1, true),
                    item("relativeRelation", "关系", 21, true),
                    item("relativeBirthday", "出生年月", 8, false),
                    item("relativeMobile", "成员电话", 1, false),
                    item("relativeCompany", "工作单位", 1, true),
                    item("relativeJobTitle", "任职职位", 1, false)),
            block(10, true,
                    item("skillCertificateType", "证书类型", 6, false),
                    item("skillName", "证书名称", 1, true),
                    item("skillIssueAgency", "发证机构", 1, false),
                    item("skillReceiveDt", "发证日期", 3, false),
                    item("skillValidStartDt", "有效期起始日", 3, false),
                    item("skillValidEndDt", "有效期到期日", 3, false),
                    item("skillRemark", "证件备注", 7, false)),
            block(11, true,
                    item("trainingName", "培训名称", 1, true),
                    item("trainingDate", "培训时间", 1, false),
                    item("trainingCertificate", "培训证书", 1, false),
                    item("trainingRemark", "培训备注", 7, false)),
            block(12, false,
                    item("entryStatement", "入职声明", 11, false),
                    item("signature", "手写签名", 16, true)));

    private PersonnelEntrySignTexts() {
    }

    /** 全部字段分块 (只读; 排序照配置) */
    public static List<EntrySignFieldBlockView> blocks() {
        List<EntrySignFieldBlockView> out = new ArrayList<>();
        for (BlockDef block : BLOCKS) {
            List<EntrySignFieldItemView> items = new ArrayList<>();
            int order = 0;
            for (ItemDef def : block.items()) {
                items.add(new EntrySignFieldItemView(def.key(), def.title(), def.type(),
                        def.required(), false, def.type() == 1 || def.type() == 7 ? TEXT : PICK,
                        order++));
            }
            out.add(new EntrySignFieldBlockView(block.sort(), blockTitle(block.sort()),
                    block.multiple(), items));
        }
        return out;
    }

    /** 段号 → 中文段名 (门户分节标题与后端必填报错共用) */
    public static String blockTitle(int sort) {
        return BLOCK_TITLES.getOrDefault(sort, "第 " + sort + " 段");
    }

    private static Map<Integer, String> blockTitles() {
        Map<Integer, String> out = new LinkedHashMap<>();
        out.put(1, "基本信息");
        out.put(2, "银行账户");
        out.put(3, "社保与公积金");
        out.put(4, "联系方式");
        out.put(5, "教育经历");
        out.put(6, "工作经历");
        out.put(7, "紧急联系人");
        out.put(8, "家庭成员");
        out.put(10, "证书");
        out.put(11, "培训经历");
        out.put(12, "声明与签名");
        return out;
    }

    private static BlockDef block(int sort, boolean multiple, ItemDef... items) {
        return new BlockDef(sort, multiple, List.of(items));
    }

    private static ItemDef item(String key, String title, int type, boolean required) {
        return new ItemDef(key, title, type, required);
    }
}
