package com.jc.oa.hros.org;

import com.jc.oa.common.web.ErrorCode;

/**
 * 组织架构域错误码 (ORG-1xxx) —— 业务失败一律 HTTP 200 + envelope code (工程细化 §1.2),
 * 文案为本仓自拟口径, 删除校验逐条对应 V100 表间引用关系。
 */
public enum OrgErrorCode implements ErrorCode {

    /** 部门不存在 (含逻辑删 / id 非数字) */
    DEPARTMENT_NOT_FOUND("ORG-1001", "部门不存在或已删除"),

    /** 有未删除子部门即拒删 */
    DEPARTMENT_HAS_CHILDREN("ORG-1002", "该部门下还有子部门，无法删除"),

    /** 有岗位挂靠即拒删 */
    DEPARTMENT_HAS_POSITION("ORG-1004", "该部门下还有岗位，无法删除"),

    /** 部门编码全局唯一 (V100 部分唯一索引, V125 真名对齐 serial_no; 撞值文案照 §7.1 30009 语义) */
    DEPARTMENT_CODE_EXISTS("ORG-1005", "组织编码 {} 已被其他组织使用"),

    /** 环校验: 新上级不能是自己或自己的后代 */
    DEPARTMENT_PARENT_INVALID("ORG-1006", "部门不能挂到自己或自己的下级之下"),

    /** 组织名称含分隔符 (原站实测 30028: 名称禁「/」) */
    DEPARTMENT_NAME_FORBIDDEN("ORG-1007", "组织名称不能包含 /"),

    /** 组织简称长度带 2~15 字 (仅传了值才校验) */
    DEPARTMENT_SHORT_NAME_INVALID("ORG-1008", "组织简称须为 2~15 字"),

    /** 组织类型不在 13 预置字典内 (hros_org_type, 翻案依据 §7.2 只读字典) */
    ORG_TYPE_NOT_FOUND("ORG-1009", "组织类型不在字典内"),

    /** 已停用部门禁走在用接口 (§7.1 原站 30013 语义; 回收站走 info/closed) */
    DEPARTMENT_ALREADY_CLOSED("ORG-1016", "该部门已停用，无法进行该操作"),

    /** 停用日期必填 (§7.1 close_date 必填; 停用原因非必填) */
    DEPARTMENT_CLOSE_DATE_INVALID("ORG-1017", "停用日期为必填，格式须为 yyyy-MM-dd"),

    /** 未停用部门无需还原 */
    DEPARTMENT_NOT_CLOSED("ORG-1018", "该部门未停用，无需还原"),

    /** 还原启用日期必填 (§7.1 open 必填 id+name+open_date) */
    DEPARTMENT_OPEN_DATE_INVALID("ORG-1019", "启用日期为必填，格式须为 yyyy-MM-dd"),

    /** 还原时名称须与停用前一致 (任务书口径; 原站还原可改名一点不复刻) */
    DEPARTMENT_REOPEN_NAME_MISMATCH("ORG-1020", "还原时组织名称须与停用前一致"),

    /** 有在职员工 (试用/正式/待离职) 即拒删 (§7.1 seq=62/85 30003 语义) */
    DEPARTMENT_HAS_ACTIVE_EMPLOYEE("ORG-1051", "该部门下还有在职员工，无法删除"),

    /** 负责人/分管领导占用即拒删 (§7.1 seq=85 10208 兼任语义) */
    DEPARTMENT_LEADER_OCCUPIED("ORG-1052", "该组织下存在兼任员工，请先删除员工兼任后再操作"),

    /** 还原时父链未启用 (原站未观测, 沙箱裁量: 先还原上级再还原下级) */
    DEPARTMENT_PARENT_NOT_OPEN("ORG-1053", "上级组织尚未启用，请先还原上级组织"),

    /** 合并源与目标相同 */
    DEPARTMENT_MERGE_SELF("ORG-1054", "合并的源部门和目标部门不能相同"),

    /** 合并双方都必须处于启用态 */
    DEPARTMENT_MERGE_STATUS_INVALID("ORG-1055", "只有启用状态的部门才能合并"),

    /** 选人引用查无 (负责人/分管领导写口用) */
    EMPLOYEE_NOT_FOUND("ORG-1056", "员工不存在或已删除"),

    /** 岗位类别不存在 */
    CATEGORY_NOT_FOUND("ORG-1011", "岗位类别不存在或已删除"),

    /** 有子类别即拒删 */
    CATEGORY_HAS_CHILDREN("ORG-1012", "该类别下还有子类别，无法删除"),

    /** 有岗位引用即拒删 */
    CATEGORY_HAS_POSITION("ORG-1013", "该类别下还有岗位，无法删除"),

    /** 类别编码唯一 */
    CATEGORY_CODE_EXISTS("ORG-1014", "岗位类别编码 {} 已存在"),

    /** 环校验: 新上级类别不能是自己或自己的后代 */
    CATEGORY_PARENT_INVALID("ORG-1015", "岗位类别不能挂到自己或自己的下级之下"),

    /** 岗位不存在 */
    POSITION_NOT_FOUND("ORG-1021", "岗位不存在或已删除"),

    /** 岗位编码唯一 */
    POSITION_CODE_EXISTS("ORG-1022", "岗位编号 {} 已存在"),

    /** 在职人数统计列非负 */
    POSITION_ON_DUTY_INVALID("ORG-1023", "在职人数须为不小于 0 的整数"),

    /** 职级不存在 */
    JOB_LEVEL_NOT_FOUND("ORG-1031", "职级不存在或已删除"),

    /** 职级编码唯一 */
    JOB_LEVEL_CODE_EXISTS("ORG-1032", "职级编码 {} 已存在"),

    /** 职级通道不存在 */
    JOB_CHANNEL_NOT_FOUND("ORG-1057", "职级通道不存在或已删除"),

    /** 通道名称唯一 (沙箱裁量: 原站重复行为未观测, 唯一防模板重复落库) */
    JOB_CHANNEL_NAME_EXISTS("ORG-1058", "职级通道名称 {} 已存在"),

    /** 通道下还有分组或职级即拒删 (原站删除语义未观测, 沙箱按引用保护) */
    JOB_CHANNEL_HAS_CHILDREN("ORG-1059", "该通道下还有分组或职级，无法删除"),

    /** 职级分组不存在 */
    JOB_GROUP_NOT_FOUND("ORG-1060", "职级分组不存在或已删除"),

    /** 同通道内分组名唯一 (沙箱裁量) */
    JOB_GROUP_NAME_EXISTS("ORG-1061", "该通道下已存在同名分组"),

    /** 分组下还有职级即拒删 */
    JOB_GROUP_HAS_LEVELS("ORG-1062", "该分组下还有职级，无法删除"),

    /** 职等 1..100 (原站 add 必填 grade, §7.5) */
    JOB_LEVEL_GRADE_INVALID("ORG-1063", "职等须为 1~100 的整数"),

    /** 新三层写口必须挂通道 (旧「序列 × 档级」兼容入口按 seriesName 自动落通道) */
    JOB_LEVEL_CHANNEL_REQUIRED("ORG-1064", "所属职级通道为必填"),

    /** 分组必须属于所选通道 */
    JOB_LEVEL_GROUP_CHANNEL_MISMATCH("ORG-1065", "所选分组不属于该职级通道"),

    /** 模板 id 不在可观测枚举内 (原站三套只采到 solo) */
    JOB_LEVEL_TEMPLATE_NOT_FOUND("ORG-1066", "职级模板不存在"),

    /** 岗位正在使用该职级即拒删 (原站 10208 语义, §7.3/§7.5) */
    JOB_LEVEL_POSITION_OCCUPIED("ORG-1067", "岗位正在使用该职级，不能删除"),

    /** 职务不存在 (含逻辑删 / id 非数字) */
    JOB_POSITION_NOT_FOUND("ORG-1068", "职务不存在或已删除"),

    /** 合并源与目标相同 (原站 merge 未观测, 沙箱裁量) */
    JOB_POSITION_MERGE_SELF("ORG-1069", "合并的源职务和目标职务不能相同"),

    /** 员工标签不存在 (含逻辑删 / id 非数字) */
    EMPLOYEE_LABEL_NOT_FOUND("ORG-1070", "员工标签不存在或已删除"),

    /** 标签重名 (原站 132222「员工标签名称已存在」, §7.6) */
    EMPLOYEE_LABEL_NAME_EXISTS("ORG-1071", "员工标签名称已存在"),

    /** 合并源与目标相同 (沙箱裁量: 原站合并未观测) */
    EMPLOYEE_LABEL_MERGE_SELF("ORG-1072", "合并的源标签和目标标签不能相同"),

    /** 工作区域不存在 (含逻辑删 / id 非数字) */
    WORK_AREA_NOT_FOUND("ORG-1073", "工作区域不存在或已删除"),

    /** 区域层级上限 3 级 (原站 10208「工作区域层级暂只支持3级」, §7.7) */
    WORK_AREA_LEVEL_LIMIT("ORG-1074", "工作区域层级暂只支持3级"),

    /** 工作地点不存在 (含逻辑删 / id 非数字) */
    WORK_PLACE_NOT_FOUND("ORG-1075", "工作地点不存在或已删除"),

    /** 省份不在沙箱区划字典内 (原站区划 id 体系不可观测, 见 V130 偏离注释) */
    WORK_PLACE_PROVINCE_INVALID("ORG-1076", "工作地点省份不在区划字典内"),

    /** 城市不属于所选省份 (区划字典校验) */
    WORK_PLACE_CITY_INVALID("ORG-1077", "工作地点城市不属于所选省份"),

    /** 还原时名称须与停用前一致 (任务书口径: 改名式还原的名称闸) */
    POSITION_REOPEN_NAME_MISMATCH("ORG-1078", "还原时岗位名称须与停用前一致"),

    /** 未停用岗位无需还原 */
    POSITION_NOT_DISABLED("ORG-1079", "该岗位未停用，无需启用"),

    /** 停用日期可选, 传了须是 yyyy-MM-dd */
    POSITION_CLOSE_DATE_INVALID("ORG-1080", "停用日期格式须为 yyyy-MM-dd"),

    /** 启用日期可选, 传了须是 yyyy-MM-dd */
    POSITION_OPEN_DATE_INVALID("ORG-1081", "启用日期格式须为 yyyy-MM-dd"),

    /** 岗位合并源与目标相同 */
    POSITION_MERGE_SELF("ORG-1083", "合并的源岗位和目标岗位不能相同"),

    /** 汇报关系不能挂自己 */
    POSITION_RELATION_SELF("ORG-1084", "岗位不能设置自己为汇报岗位"),

    /** 汇报关系环校验 (A 挂到自己的后代下) */
    POSITION_RELATION_CYCLE("ORG-1085", "汇报关系不能形成环，请检查上级/下级设置"),

    /** 架构图管理机构不存在 (含逻辑删 / id 非数字) */
    AGENCY_NOT_FOUND("ORG-1088", "管理机构不存在或已删除"),

    /** 数据范围类型不在四类枚举内 (dept/work_area/contract_company/business_line) */
    SCOPE_TYPE_INVALID("ORG-1089", "数据范围类型不合法"),

    /** 数据范围对象不存在 (id 须为数字串且命中 dept/work_area 实体; 两类无实体源除外) */
    SCOPE_OBJECT_INVALID("ORG-1090", "所选数据范围对象不存在或已删除"),

    /** 导入文件扩展名不在 .xlsx/.xls 白名单 */
    IMPORT_FILE_TYPE_INVALID("ORG-1091", "导入文件仅支持 .xlsx/.xls 格式"),

    /** 空文件上传 */
    IMPORT_FILE_EMPTY("ORG-1092", "导入文件不能为空"),

    /** 单文件超过 10MB (本域独立上限, 全局 multipart 为 30MB) */
    IMPORT_FILE_TOO_LARGE("ORG-1093", "导入文件不能超过 10MB"),

    /** filePath 形状非法/文件不存在/已过期 (两步协议第二步找不到第一步落的盘) */
    IMPORT_FILE_MISSING("ORG-1094", "导入文件不存在或已过期，请重新上传"),

    /** EasyExcel 解析失败或表内无可读行 */
    IMPORT_FILE_UNREADABLE("ORG-1095", "导入文件无法解析，请检查表格格式"),

    /** 表头缺少本次导入必需的列 */
    IMPORT_HEADER_MISSING("ORG-1096", "导入文件缺少必填列：{}"),

    /** 只有表头、没有数据行 */
    IMPORT_SHEET_EMPTY("ORG-1097", "表格没有可导入的数据行"),

    /** 批量调动员工列表为空 */
    EMPLOYEE_BATCH_EMPTY("ORG-1098", "请至少选择一名员工"),

    /** 批量调动存在查无/非在职员工 */
    EMPLOYEE_BATCH_INVALID("ORG-1099", "员工不存在或已不在职：{}"),

    /** 所选员工已全部在目标部门 (源/目标相同) */
    EMPLOYEE_BATCH_SAME_DEPARTMENT("ORG-1100", "所选员工已在目标部门，无需调动"),

    /** 批量调动目标部门不存在或已停用 */
    DEPARTMENT_TARGET_INVALID("ORG-1101", "目标部门不存在或已停用"),

    /** 批量调动生效日期可选, 传了须是 yyyy-MM-dd */
    EMPLOYEE_BATCH_DATE_INVALID("ORG-1102", "调动生效日期格式须为 yyyy-MM-dd"),

    /** xlsx 生成/落盘失败 */
    EXCEL_EXPORT_FAILED("ORG-1103", "导出文件生成失败，请稍后重试"),

    /** 导入行级校验失败的载体码 (具体原因随 message 逐行进错误 Excel, 不逐条造码) */
    IMPORT_ROW_INVALID("ORG-1104", "导入行校验失败：{}"),

    /** 边界不变式 (permission-governance §12.3): 边界组织 (分支机构/子公司/分公司) 之下不得再挂边界组织 */
    DEPARTMENT_BOUNDARY_NESTED("ORG-1105", "边界组织（分支机构/子公司/分公司）之下不能再挂边界组织");

    private final String code;
    private final String message;

    OrgErrorCode(String code, String message) {
        this.code = code;
        this.message = message;
    }

    @Override
    public String code() {
        return code;
    }

    @Override
    public String message() {
        return message;
    }
}
