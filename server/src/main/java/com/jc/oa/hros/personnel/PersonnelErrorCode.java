package com.jc.oa.hros.personnel;

import com.jc.oa.common.web.ErrorCode;

/**
 * 人事域错误码 (PER-1xxx) —— 业务失败一律 HTTP 200 + envelope code (工程细化 §1.2)。
 * 校验闸全部对齐写侧探测台账 recon/probe/personnel-probe.jsonl:
 * 姓名特殊符号 (原站 800014)、sex/leave_reason 枚举码 (原站 800015)、试用期必填区间 (原站 800016)。
 * 两处「有意偏离原站」单列 (PER-1006 / PER-1026): 原站对未来的入职日/未到离职日静默 no-op,
 * 本仓改显式报错 —— 复刻不复制对方的沉默失败。
 */
public enum PersonnelErrorCode implements ErrorCode {

    /** 员工不存在 (含逻辑删 / id 非数字) */
    EMPLOYEE_NOT_FOUND("PER-1001", "员工不存在或已删除"),

    /** 姓名字符集闸 (中文/字母/·, 拒下划线等符号; 探测证实) */
    EMP_NAME_INVALID("PER-1002", "姓名不合法: 仅允许中文、字母与间隔号，长度 1~20"),

    /** sex 必须枚举码 (0=女, 1=男; 探测证实非码值直接被原站拒) */
    EMP_SEX_INVALID("PER-1003", "性别须为枚举码: 0=女, 1=男"),

    /** 工号在未删行内唯一 (V102 部分唯一索引) */
    EMP_NO_EXISTS("PER-1004", "工号 {} 已被占用"),

    /** 试用期月数 0~6, 确认入职必填 (探测: 原站缺失即 800016 必填拒) */
    EMP_PROBATION_INVALID("PER-1005", "试用期月数须为 0~6 的整数 (0 = 无试用期, 确认入职直接转正式)"),

    /**
     * 有意偏离原站: 原站 hire_date 晚于当天时 confirm_entry 返回 200 但静默不生效 (no-op);
     * 本仓明确报错, 不让「操作成功但状态没动」的沉默失败进复刻版。
     */
    HIRE_DATE_FUTURE("PER-1006", "入职日期 {} 晚于当天，不允许确认入职 (原站此情形静默不生效，本系统有意改为显式报错)"),

    /** 日期格式闸 (yyyy-MM-dd) */
    DATE_INVALID("PER-1007", "日期 {} 不是合法的 yyyy-MM-dd"),

    /** 状态机闸 (转正/离职/异动/删除共用「当前态不允许」出口, 带当前态文案) */
    STATUS_NOT_ALLOWED("PER-1008", "当前状态「{}」不允许该操作"),

    /** 引用的部门不存在 (hros_department) */
    DEPARTMENT_NOT_FOUND("PER-1010", "部门不存在或已删除"),

    /** 引用的岗位不存在 (hros_position) */
    POSITION_NOT_FOUND("PER-1011", "岗位不存在或已删除"),

    /** 待入职池动作只认 -1 待入职 (放弃/改资料/批量确认共用) */
    INTENT_STATUS_INVALID("PER-1050", "员工「{}」不在待入职状态"),

    /** 用工性质码 (入职入口层建档必填, 值域同 WorkTypeEnum) */
    WORK_TYPE_INVALID("PER-1051", "用工性质码 {} 不在枚举内"),

    /** 待入职记录缺入职日期 (旧数据或直建未填, 批量确认前须补全) */
    INTENT_HIRE_DATE_MISSING("PER-1052", "员工「{}」缺少入职日期，请先补全资料"),

    /** 离职类型枚举码 1~6 (探测 leave_type=1..6 全部可建单) */
    LEAVE_TYPE_INVALID("PER-1020", "离职类型须为 1~6 的枚举码 (1主动/2到期/3辞退/4裁员/5开除/6自动)"),

    /** 离职原因必须枚举码 (探测: 非枚举码原站 800015 直接拒) */
    LEAVE_REASON_INVALID("PER-1021", "离职原因码 {} 不在枚举内"),

    /** 已有待确认离职单即拒二次发起 */
    LEAVE_DUPLICATE("PER-1022", "该员工已有待确认的离职单，请先处理"),

    /** 最后工作日不得早于入职日期 */
    LEAVE_DATE_BEFORE_HIRE("PER-1023", "离职日期不得早于入职日期"),

    /** 离职单不存在 (含逻辑删) */
    LEAVE_NOT_FOUND("PER-1024", "离职单不存在或已删除"),

    /** 确认动作幂等闸 */
    LEAVE_ALREADY_CONFIRMED("PER-1025", "离职单已确认，不可重复操作"),

    /**
     * 有意偏离原站: 原站离职确认是日期驱动 —— leave_date 未到点 leave_confirm 也返回成功,
     * 员工停在 3 等系统跑批置 4 (探测证实「不是点确认立即变」); 本仓无跑批,
     * 未到期直接报错, 到期后由 HR 手动 confirm 完成 3→4。
     */
    LEAVE_DATE_NOT_REACHED("PER-1026", "离职生效日 {} 尚未到达，到期日当天或之后才能确认 (原站为日期驱动静默过渡，本系统有意改为显式报错)"),

    /** 异动类型枚举码 1调岗/2晋升/3降级 (样023 全集 {1,2,3,4,6,7,8} 的第一刀子集) */
    TRANSFER_TYPE_INVALID("PER-1040", "异动类型须为枚举码: 1=调岗, 2=晋升, 3=降级"),

    /** 异动至少要改部门或岗位之一 */
    TRANSFER_TARGET_EMPTY("PER-1041", "异动至少需指定新部门或新岗位之一"),

    /** 在途异动唯一位 (对齐原站 transfer_running=true 期间禁二次异动) */
    TRANSFER_PENDING_EXISTS("PER-1042", "该员工已有待生效的异动单，禁止重复发起"),

    /** 异动单不存在 (含逻辑删) */
    TRANSFER_NOT_FOUND("PER-1043", "异动单不存在或已删除"),

    /** 异动确认幂等闸 */
    TRANSFER_ALREADY_EFFECTIVE("PER-1044", "异动单已生效，不可重复确认"),

    /** 在途异动禁离职 (spec §4.3: transfer_running=true 期间禁二次异动/离职) */
    LEAVE_BLOCKED_BY_TRANSFER("PER-1045", "该员工存在待生效异动单，禁止发起离职"),

    /** 异动新旧值全同 (原站 230001「员工异动没有任何信息变化」) */
    TRANSFER_NO_CHANGE("PER-1046", "员工异动没有任何信息变化"),

    /** 异动生效日须晚于入职日 (原站 40001「生效日期需晚于入职日期」) */
    TRANSFER_DATE_BEFORE_HIRE("PER-1047", "生效日期 {} 须晚于入职日期"),

    /** 已撤销异动单不可确认 */
    TRANSFER_CANCELLED("PER-1048", "异动单已撤销，不可确认"),

    /** 已生效异动单不可撤销 */
    TRANSFER_CANCEL_EFFECTIVE("PER-1049", "异动单已生效，不可撤销"),

    /** 撤销/放弃离职时查无待确认单 */
    LEAVE_PENDING_NOT_FOUND("PER-1029", "该员工没有待确认的离职单"),

    /** 已撤销离职单不可确认 */
    LEAVE_CANCELLED("PER-1027", "离职单已撤销，不可确认"),

    /** 撤销离职的目标状态只收 1 试用 / 2 正式 (原站 work_status 键必填) */
    LEAVE_REVOKE_STATUS_INVALID("PER-1028", "撤销离职的目标状态须为 1 试用或 2 正式"),

    /** 回收站记录不存在/已还原 */
    RECYCLE_NOT_FOUND("PER-1090", "回收站记录不存在或已还原"),

    /** 批量动作未选记录 */
    BATCH_IDS_EMPTY("PER-1091", "请选择至少一条记录"),

    /** 自定义字段名必填 */
    FIELD_NAME_REQUIRED("PER-1060", "字段名称不能为空"),

    /** 自定义字段组/控件类型非法 */
    FIELD_TYPE_INVALID("PER-1061", "字段分组须为 10/20/30，控件类型须为 1/2/3/4/5/7"),

    /** 自定义字段不存在 (含逻辑删) */
    FIELD_NOT_FOUND("PER-1062", "自定义字段不存在或已删除"),

    /** field_key 形状不符 (field_ + 6 位数字) */
    FIELD_KEY_INVALID("PER-1063", "字段键格式不合法"),

    /** 字段键随机生成多次仍撞号 */
    FIELD_KEY_EXHAUSTED("PER-1067", "字段键生成失败，请稍后重试"),

    /** 自定义字段值超长 */
    CUSTOM_VALUE_TOO_LONG("PER-1064", "自定义字段「{}」的值超过 {} 字上限"),

    /** 列头 action 不在支持清单内 */
    HEADER_ACTION_INVALID("PER-1065", "列头 action 不支持: {}"),

    /** 列头选择里出现未登记字段 */
    HEADER_FIELD_INVALID("PER-1066", "列头字段「{}」不存在"),

    /** 高级搜索运算符不支持 */
    SEARCH_OPERATOR_INVALID("PER-1070", "搜索运算符「{}」不支持，可用 contains/eq/gte/lte"),

    /** 高级搜索字段不支持 */
    SEARCH_FIELD_INVALID("PER-1071", "搜索字段「{}」不支持"),

    /** 导入文件为空 */
    IMPORT_FILE_EMPTY("PER-1072", "导入文件为空"),

    /** 导入文件类型非法 */
    IMPORT_FILE_TYPE_INVALID("PER-1073", "导入文件仅支持 .xlsx/.xls"),

    /** 导入文件读不出 (损坏/非表格) */
    IMPORT_FILE_UNREADABLE("PER-1074", "导入文件无法解析，请使用导出模板填写"),

    /** 单次导入行数超上限 */
    IMPORT_ROW_LIMIT("PER-1075", "单次导入最多 {} 行"),

    /** 导出文件生成失败 */
    EXPORT_FAILED("PER-1076", "导出文件生成失败"),

    /** 导出/导入文件路径形状不符或文件不存在 */
    FILE_PATH_INVALID("PER-1077", "文件不存在或路径不合法"),

    /** 引用对象 (部门/岗位/职级/职务/工作地点/合同公司) 不存在 */
    REFERENCE_NOT_FOUND("PER-1078", "{}「{}」不存在"),

    /** 全量编辑字段取值不合法 (数字/布尔/枚举码解析失败) */
    FIELD_VALUE_INVALID("PER-1079", "字段「{}」的值不合法"),

    /** 导入文件超大小上限 */
    IMPORT_FILE_TOO_LARGE("PER-1080", "导入文件不能超过 10MB"),

    /** 导入表格没有数据行 */
    IMPORT_SHEET_EMPTY("PER-1081", "表格没有可导入的数据行"),

    /** 导入文件缺必填列 */
    IMPORT_HEADER_MISSING("PER-1082", "导入文件缺少必填列：{}"),

    /** 导入行校验失败 (错误 Excel 第二列) */
    IMPORT_ROW_INVALID("PER-1083", "导入行校验失败：{}"),

    /** 入职登记链接不存在 / 已随重发作废 */
    ENTRY_LINK_INVALID("PER-1084", "入职登记链接无效，请联系 HR 重新发送"),

    /** 入职登记链接过期 (7 天有效) */
    ENTRY_LINK_EXPIRED("PER-1085", "入职登记链接已过期，请联系 HR 重新生成"),

    /** 入职登记表已提交, 重复提交拒绝 */
    ENTRY_LINK_SUBMITTED("PER-1086", "入职登记表已提交，不能重复提交"),

    /** 登记表必填项缺失 (一次列全) */
    ENTRY_REQUIRED_MISSING("PER-1087", "请填写必填项：{}"),

    /** 登记表提交内容序列化失败 (程序性; 带底层原因) */
    ENTRY_PAYLOAD_BAD("PER-1088", "登记表内容保存失败: {}"),

    /** 明细行 (教育/工作经历/紧急联系人/家庭成员/附件) 不存在或已删除 */
    CHILD_ROW_NOT_FOUND("PER-1100", "明细记录不存在或已删除"),

    /** 关系码不在 RelationshipEnum 内 */
    RELATIONSHIP_INVALID("PER-1101", "关系码 {} 不在枚举内"),

    /** 学历码不在 EducationEnum 内 */
    EDUCATION_INVALID("PER-1102", "学历码 {} 不在枚举内"),

    /** 学位码不在 DegreeEnum 内 */
    DEGREE_INVALID("PER-1103", "学位码 {} 不在枚举内"),

    /** 附件材料类型 / 归属类型不在枚举内 */
    ATTACHMENT_TYPE_INVALID("PER-1104", "附件类型 {} 不在枚举内"),

    /** 明细起止日期倒挂 */
    DATE_RANGE_INVALID("PER-1105", "结束日期不得早于开始日期"),

    /** 附件相对路径未落在本域受控前缀 personnel/ 下 */
    ATTACHMENT_PATH_INVALID("PER-1106", "附件路径不合法，只接受本域上传返回的路径"),

    /** 导入模式只认 1 新增 / 2 按工号更新 */
    IMPORT_MODE_INVALID("PER-1107", "导入模式须为 1 (新增) 或 2 (更新)"),

    /** 异动台账页签只认 entry/formal/change/leave */
    LEDGER_TAB_INVALID("PER-1108", "台账页签 {} 不在值域内"),

    /** 该员工已有待确认的转正单 (在途唯一位, 先确认或等审批流程走完) */
    FORMAL_TASK_PENDING_EXISTS("PER-1109", "该员工已有待确认的转正单，请先处理"),

    /** 人事单据提交审批须至少指定一名审批人 */
    APPROVAL_CHAIN_REQUIRED("PER-1110", "提交审批须至少选择一名审批人"),

    /** 办理入职岗位信息段: 职级不存在 */
    JOB_LEVEL_NOT_FOUND("PER-1111", "职级不存在或已删除"),

    /** 办理入职岗位信息段: 工作地点不存在 */
    WORK_PLACE_NOT_FOUND("PER-1112", "工作地点不存在或已删除"),

    /** 登录账号绑定 (2026-11-01 缺陷 F8): 目标账号查无/停用/非内部账号 */
    ACCOUNT_BIND_TARGET_INVALID("PER-1113", "登录账号不存在、已停用或不可绑定"),

    /** 登录账号绑定: 账号已被其他员工关联 */
    ACCOUNT_BIND_TAKEN("PER-1114", "该登录账号已关联其他员工，请先解除原关联"),

    /** 登录账号绑定: 员工须在册才能绑定 */
    ACCOUNT_BIND_EMPLOYEE_INVALID("PER-1115", "员工不存在或非在职，不能绑定登录账号"),

    /** 刀⑤ D30: 人事发起入口只给被动离职 (主动须本人发起) */
    LEAVE_HR_PASSIVE_ONLY("PER-1116",
            "人事发起离职只支持被动类型（2 到期/3 辞退/4 裁员/5 开除/6 自动），主动离职须由本人发起"),

    /** 刀⑤ D30: 人事被动离职类别照旧必填 */
    LEAVE_HR_REASON_REQUIRED("PER-1117", "人事发起被动离职须选择离职原因类别");

    private final String code;
    private final String message;

    PersonnelErrorCode(String code, String message) {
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
