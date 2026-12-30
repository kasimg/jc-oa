package com.jc.oa.hros.approval;

import com.jc.oa.common.web.ErrorCode;

/**
 * 审批域错误码 (APR-1xxx) —— 业务失败一律 HTTP 200 + envelope code (照 PER-1xxx 先例)。
 * 状态机与权限闸为自研设计 (不等价原站), 关键偏离在对应枚举注释与原站差异登记:
 * ① 驳回即终局 (原站 op=11「已退回」重路由行为证据不足, 一期不做退回修改);
 * ② 撤销仅发起人且未审前 (原站「审批中即可撤销」口径更宽);
 * ③ 审批动作只有节点指派人可执行, admin 基线也不 exempt (功能点闸与业务闸两道不互代,
 *    照 FX6 对 /api/flow/approve 的翻案口径)。
 */
public enum ApprovalErrorCode implements ErrorCode {

    /** 单据不存在 (含逻辑删 / id 非数字; 查无与越权查看分码, 但「单据不存在」优先判) */
    FORM_NOT_FOUND("APR-1001", "审批单不存在或已删除"),

    /** 类型闸: 一期内置三型 (9请假/10外出/12加班), 其余原站 type 码一律拒 */
    TYPE_INVALID("APR-1002", "审批类型须为枚举码: 9=请假, 10=外出, 12=加班"),

    /** 日期格式闸 (yyyy-MM-dd) */
    DATE_INVALID("APR-1003", "日期 {} 不是合法的 yyyy-MM-dd"),

    /** 请假/加班起+止都必填 (外出仅必填起始日, 止日可空 = 单日) */
    DATE_REQUIRED("APR-1004", "{} 类型必须填写结束日期"),

    /** 结束日期早于开始日期 */
    DATE_RANGE_INVALID("APR-1005", "结束日期 {} 早于开始日期 {}"),

    /** 内置型申请事由必填 (原 @NotBlank 注解; 自定义型全去预设不设此闸) */
    REASON_REQUIRED("APR-1006", "申请事由为必填"),

    /** 内置型开始日期必填 (原 @NotBlank 注解; 自定义型可空) */
    START_DATE_REQUIRED("APR-1007", "开始日期为必填"),

    /** 审批链至少一个节点 */
    APPROVER_EMPTY("APR-1010", "审批人不能为空 (至少指定一人, 至多 {} 人)"),

    /** 审批人 id 非数字或不在可用账号集 (未删 + 启用; 停用号不能登录, 入链即死档) */
    APPROVER_NOT_FOUND("APR-1011", "审批人 {} 不存在或不可用"),

    /** 审批/驳回: 当前会话不是当前节点指派人 (越权审批; admin 也不例外) */
    NOT_CURRENT_APPROVER("APR-1030", "您不是当前审批节点的应处理人"),

    /** 节点已处理幂等闸 (数据兜底: 正常经 current_step 指针走不到, 防派生列脏) */
    STEP_ALREADY_ACTED("APR-1031", "该审批节点已处理，不可重复操作"),

    /** 终局后动作闸: 单据不在「审批中」状态时 approve/reject/undo 一律拒 */
    FORM_NOT_RUNNING("APR-1032", "单据当前状态「{}」不允许该操作"),

    /** 撤销仅发起人 */
    UNDO_NOT_APPLICANT("APR-1040", "仅发起人可撤销本审批单"),

    /** 未审前才可撤: 任一节点已有动作即不可撤 (自研收紧, 登记偏离原站) */
    UNDO_AFTER_ACTED("APR-1041", "已有节点完成审批动作，不可撤销"),

    /** 驳回意见必填 (写侧闸, DTO @NotBlank 之外再钉一道契约) */
    COMMENT_REQUIRED("APR-1050", "驳回必须填写审批意见"),

    /** 详情仅相关人可见: 发起人 / 链上任一审批人 / admin 基线之外无权查看 */
    VIEW_FORBIDDEN("APR-1060", "非本审批单相关人，无权查看"),

    /**
     * 请假单假种闸 (V117): leave_type 可空 (空 = 未归因, 余额回退 FIFO);
     * 传值须 1~4 —— 值域同 attendance AttendanceLeaveTypeEnum, 本域不 import 该枚举 (避免域耦合),
     * 只按数值码校验 (码表口径在 approval.md / attendance.md 回填钉死)。
     */
    LEAVE_TYPE_INVALID("APR-1070", "请假假种须为已启用的假期类型 (1~14, 码位对齐假种字典)"),

    /** 请假单半日档闸 (V117): start_slot/end_slot 可空 (空 = 全天); 传值须 1上午/2下午; 同日 PM 起 + AM 止空区间拒 */
    SLOT_INVALID("APR-1071", "请假半天档须为 1=上午 / 2=下午 (或不填=全天), 且结束半日不得早于开始半日"),
    /** V145: 命中申请人自选节点但请求未带自选链 */
    CHOICE_CHAIN_REQUIRED("APR-1072", "该审批流程要求申请人自选审批人，请选择审批人"),

    /** V145: 申请人自选链人数超出节点容量 (单节点至多 10 人, 对齐链上限) */
    CHOICE_CHAIN_TOO_LONG("APR-1073", "自选审批人至多 {} 人"),

    /** V145: 路由节点链非法 (空链/未知 kind/mode/source/无成员); V163 刀A 起兼闸流程定义树叶 */
    ROUTE_NODES_INVALID("APR-1079", "审批节点链非法: {}"),

    /** V145: 抄送人值域闸 (不存在/停用/超量; 口径同审批人选人闸) */
    CC_USERS_INVALID("APR-1081", "抄送人 {} 不存在或不可用"),

    /** V145: 补卡单扩展字段缺必填 (workDate/punchType/punchedAt) */
    PATCH_CARD_EXT_INVALID("APR-1082", "补卡申请缺少必填项: {}"),

    /** V145: 时长折算基准闸 (起止日非法/跨度过长) */
    DURATION_INVALID("APR-1083", "时长折算失败: {}"),

    /** V145: 路由节点链 JSON 非法 (非数组/解析失败) */
    ROUTE_NODES_PARSE_INVALID("APR-1084", "节点链配置不是合法 JSON 数组"),
    HANDOVER_PARAM_INVALID("APR-1087", "交接参数不合法（双方不能为同一人且目标须在职）"),

    /** V162 催办: 仅发起人 */
    URGE_NOT_APPLICANT("APR-1089", "仅发起人可催办本审批单"),
    /** V162 催办: 当前节点无待处理审批行 (全部已处理 / 指针脏) */
    URGE_NO_PENDING("APR-1090", "当前节点已无待处理审批人，无需催办"),
    /** V162 重提: 仅发起人 */
    RESUBMIT_NOT_APPLICANT("APR-1091", "仅发起人可重新提交本审批单"),
    /** V162 重提: 仅「已驳回」终局单 */
    RESUBMIT_NOT_REJECTED("APR-1092", "仅「已驳回」单据可重新提交，当前状态「{}」"),
    /** V163 流程定义保存闸: 树结构/条件维度元数据/发起范围/链级配置任一非法 (细节见 {} 文案) */
    FLOW_DEF_INVALID("APR-1093", "流程定义非法: {}"),
    /**
     * 审批流设计器刀3 发起申请节点: 类型默认流程树首配了发起范围 (三型) 且当前操作人未命中
     * —— 直投口 (HTTP apply / 重提) 拒; 跨域受控发起不受限。原「发起范围闸」旧码同号退役后
     * 复用, 文案改为节点口径 (语义轴: 与本类型 apply_hidden 停发闸 APR-1134 互相独立)。
     */
    INITIATOR_NOT_OPEN("APR-1094", "该审批类型未向您开放发起"),
    /** 自定义审批类型闸 (本刀): 不存在/已删/停用均不可发起 */
    CUSTOM_TYPE_INVALID("APR-1095", "该自定义审批不存在或已停用，不能发起"),
    /** 自定义类型删除守卫: 该型已有审批单 (含历史) 时拒删, 引导走停用 */
    CUSTOM_TYPE_HAS_FORMS("APR-1096", "该类型已有审批单，无法删除（可停用）"),
    /** 附件闸 (本刀): 超量 / path 非 biz=approval 落盘件, 细节见 {} 文案 */
    ATTACH_INVALID("APR-1097", "{}"),
    /** 金额控件闸 (V172 模板刀): 自定义类型 ext.controls 未启用金额而提交带金额 */
    CUSTOM_AMOUNT_OFF("APR-1098", "该类型未启用金额控件，不能提交金额"),
    /** 刀3 表单设计器: 通用控件保存/发起闸 (未知控件/必填缺/超长/格式/杂键, 细节见 {} 文案) */
    CTRL_INVALID("APR-1099", "{}"),
    /** 控件化刀1: 系统预设组件行不可删 (只可停用) */
    PRESET_UNDELETABLE("APR-1101", "系统预设组件不可删除，可停用"),
    /** 控件化刀2 设计器: 组件绑定不可更换 (预设行恒定; 自定义行可解绑后重绑, 不支持直换) */
    COMPONENT_LOCKED("APR-1102", "业务组件绑定不可更换（预设组件固定；自定义模板请先解绑再绑其他组件）"),
    /** 控件化刀2 设计器: 绑定键不在组件注册表 (19 组件外) */
    COMPONENT_INVALID("APR-1103", "未知业务组件 %s"),

    /** 工资考勤全链刀② B2: 请假时长须为假种最小单位的整数倍 (hros_leave_type.min_minutes, 提交即拒不静默取整) */
    LEAVE_GRANULARITY_INVALID("APR-1104", "「{}」最小申请单位 {} 分钟，申请时长 {} 分钟须为其整数倍"),

    /** 工资考勤全链刀② B3: 年假/调休不透支 (发起口按工作日估算预检; 通过口考勤侧精算再闸) */
    LEAVE_BALANCE_INSUFFICIENT("APR-1105", "「{}」余额不足：当前剩余 {}，本次申请 {}"),

    /** 工资考勤全链刀② C1: 加班须提前申请 (开始时刻须晚于提交时刻; 已开始/已结束不得补申请) */
    OVERTIME_NOT_ADVANCE("APR-1106", "加班须提前申请：开始时刻 {} 已过，不能补申请"),

    /** 工资考勤全链刀② C1: 加班时刻格式 HH:mm 且结束晚于开始 */
    OVERTIME_TIME_INVALID("APR-1107", "加班开始/结束时刻须为 HH:mm 且结束晚于开始"),

    /** 工资考勤全链刀② C1/C3: 加班单按日申请 (起止日须同一天, 跨天请分单) */
    OVERTIME_SINGLE_DAY("APR-1108", "加班单须按日申请，起止日期须为同一天"),

    // ==== 假种资格规则闸 (配给刀③, 参数化规则 V208 种子; 校验在 ApprovalLeaveEntitlementValidator) ====

    /** 婚假: 结婚登记日期必填 */
    MARRIAGE_DATE_REQUIRED("APR-1109", "请填写结婚登记日期 (以结婚证为准)"),

    /** 婚假: 在职期间结婚 */
    MARRIAGE_BEFORE_HIRE("APR-1110", "结婚登记日期 {} 早于入职日期 {}，婚假仅限在职期间结婚"),

    /** 婚假: 注册日起一年内 */
    MARRIAGE_WINDOW_INVALID("APR-1111", "婚假须在结婚登记日期 ({}) 起一年内发起"),

    /** 婚假: 一次休完 (此前已有在途/已批婚假单) */
    MARRIAGE_USED("APR-1112", "婚假仅可一次性休完，已存在在途或已批的婚假申请"),

    /** 婚假: 一笔休满资格天数 */
    MARRIAGE_DAYS_MISMATCH("APR-1113", "婚假须一次休满资格天数 {} 天 (按登记日年龄与再婚状况核算)"),

    /** 产假: 子类型必填 */
    MATERNITY_KIND_REQUIRED("APR-1114", "请选择产假子类型 (正常产/难产/流产)"),

    /** 产假: 休满核算天数 */
    MATERNITY_DAYS_MISMATCH("APR-1115", "产假须一次休满 {} 天 (按子类型与多胞胎数自动核算)"),

    /** 陪产假: 休满 15 天 */
    PATERNITY_DAYS_MISMATCH("APR-1116", "陪产假为 15 天，须一次休满"),

    /** 丧假: 亲属关系+去世日期必填 */
    BEREAVEMENT_FIELD_REQUIRED("APR-1117", "请选择亲属关系并填写去世日期"),

    /** 丧假: 去世一个月内 */
    BEREAVEMENT_WINDOW_INVALID("APR-1118", "丧假须在亲人去世 ({}) 一个月内发起"),

    /** 丧假: 天数上限 (一般 3 天, 路途远审批酌定最多 6) */
    BEREAVEMENT_DAYS_INVALID("APR-1119", "丧假一般 3 天，路途遥远最多 6 天，请核对申请天数"),

    /** 丧假: 同一去世事件仅一笔 */
    BEREAVEMENT_USED("APR-1120", "该去世日期已存在在途或已批的丧假申请 (一次用完)"),

    /** 产检假: 每月一天 */
    PRENATAL_MONTH_EXCEEDED("APR-1121", "产检假每月 1 天，本月已申请 {} 天"),

    /** 必填附件闸 (规则参数 attachLabel; 触发阈值 attachMinDays) */
    LEAVE_ATTACHMENT_REQUIRED("APR-1122", "该假种须上传附件「{}」"),

    /** 补卡月度上限 (考勤闭环测试刀 Q14; 员工发起闸, 人事补录不受限) */
    PATCH_CARD_MONTH_LIMIT("APR-1123", "每月最多补卡 {} 次，本月已申请 {} 次（含在途）"),

    /** 补卡日无排班 (2026-11-07 补卡排班带出刀: 未挂组/休息班/当日未排班出不了补卡时刻) */
    PATCH_CARD_NO_SHIFT("APR-1128", "补卡日期 {} 没有考勤排班（未挂考勤组、休息日或当日未排班），无法生成补卡时刻"),

    /** 事假须按小时申请 (2026-11-05 小时制刀: 关掉半天档旁路, 政策口径「事假最小单位 1 小时」单通道) */
    LEAVE_HOURS_REQUIRED("APR-1124", "「{}」须按小时申请，请填写请假小时数"),

    /** 小时数超出所选日期范围容量 (刀B 起按考勤日历出勤日全天分钟精算) */
    LEAVE_HOURS_OVER_RANGE("APR-1125", "申请小时数 {} 超出所选日期范围可容纳工时 {}"),

    /** 请假折算总时长为 0 直接拦 (刀B B2: 全休息日/节假日/当日休息班; 前端同步禁提交) */
    LEAVE_ZERO_DURATION("APR-1126", "折算请假时长为 0：所选日期都不用上班（休息日、节假日或休息班），请调整日期或时段"),

    /** 未挂考勤组不能请假 (刀B 2026-11-06 拍板: 无日历可算, 先挂组; 存量在途单回写仍 0 不扣不回滚) */
    LEAVE_NO_ATTENDANCE_GROUP("APR-1127", "还没有加入考勤组，算不出请假时长，加入考勤组后才能请假"),

    /**
     * F 刀「审批人可用性校验」(2026-11-11 拍板方案 A): 链物化完成、steps 落库前, 任一 APPROVER
     * 行的人离职/停用即拒并点名全部 ({} = 不可用人名顿号连); 抄送行不拦 (降级不挡单),
     * 无员工桥账号不判在职 (见 ApprovalOrgRefMapper.approverAvailabilityBySysUserIds)。
     * 与 APR-1079 (节点级 empty_node_mode=1 空集拒) 两回事: 本码是链级人员可用性。
     */
    APPROVER_UNAVAILABLE("APR-1129",
            "审批人 {} 不在职/账号已停用，不能发起——请更新流程审批人配置或联系管理员"),

    /** 固定班员工提调换班 (G13): 固定班日结不读排班矩阵, 批了不生效, 申请口直接拒 */
    SHIFT_EXCHANGE_FIXED_GROUP("APR-1130",
            "固定班制员工不支持调换班（日结按挂接班次判定，调班不会生效）"),

    /** 补卡超出可补天数窗口 (G11: 组配 patch_card_days, 只能补最近 N 天内的卡) */
    PATCH_CARD_DAYS_EXCEEDED("APR-1131", "补卡仅支持补最近 {} 天内的卡"),

    /** 刀3 金额 null 根治: 流程树数值维条件 (金额/时长) 缺比较值专属码 (原走 APR-1093 族) */
    FLOW_COND_VALUE_REQUIRED("APR-1132", "条件维度 {} 须提供比较值"),

    /** 刀3 模板排序: 重排载荷里的 form_type 无未删行 (幽灵行/已删行, 一律拒) */
    CUSTOM_TYPE_SORT_ROW_MISSING("APR-1133", "排序模板 {} 不存在或已删除"),

    /** 审批发起单源化刀: 类型行 apply_hidden=true (发起侧停发, 直调提交口拒; 设计器/列表照常可见) */
    TYPE_APPLY_HIDDEN("APR-1134", "该审批类型已停止发起"),

    /** 本刀自选追加范围闸: 请求 approverUserIds 有 id 落在树上 allowAppend 审批节点范围并集外
     *  ({} = 越界人名按请求队列序顿号连; 范围未配 = 不限不触发) */
    APPEND_APPROVER_OUT_OF_SCOPE("APR-1135", "所选追加审批人 {} 不在允许范围内"),

    /** 本刀自选追加范围闸: 请求 ccUserIds 有 id 落在树上 allowAppend 抄送节点范围并集外 (同族文案) */
    APPEND_CC_OUT_OF_SCOPE("APR-1136", "所选抄送人 {} 不在允许范围内"),

    /** 假勤表单精简刀: 外出开始/结束时刻选填, 填则须成对 HH:mm 且结束晚于开始 (照加班 APR-1107 同形) */
    OUTING_TIME_INVALID("APR-1137", "外出开始/结束时刻须为 HH:mm 且结束晚于开始"),

    /** 刀① 单人节点: 范围解析多人而发起请求未带 (或没带范围内) 的选定人 —— 由发起人选定一人;
     *  {} = 节点选人来源文案 (ApprovalNodeSourceEnum.text) */
    SINGLE_CHOICE_REQUIRED("APR-1138", "「单人」审批节点（{}）需由发起人选定一名审批人"),

    /** 时间三段式切片2 (D40): 按小时假种 ext.hours 须与服务器按起止日期+时刻自算一致
     *  ({} = 前端申报小时 / 服务端自算小时, 不一致拒, 防前端兜数) */
    LEAVE_HOURS_MISMATCH("APR-1139", "请假时长 {} 小时与起止时间自算的 {} 小时不一致，请重新填写"),

    /** 离职本人发起刀 (D42): 发起账号未绑花名册档案, 当场拒 (提示原句由用户钦定) */
    RESIGN_EMPLOYEE_UNBOUND("APR-1140", "你的账号未关联花名册档案，不能发起离职，请联系人事"),

    /** 离职本人发起刀 (D28): 客户端替他人提交离职一律拒 */
    RESIGN_NOT_SELF("APR-1141", "离职单须由本人发起，不能替其他员工提交"),

    /** 离职本人发起刀 (D37): 离职原因文字上限 200 字 */
    RESIGN_DESC_TOO_LONG("APR-1143", "离职原因不能超过 200 字"),

    /** 企微导入试点 D4 · 历史补录仅管理员 */
    BACKFILL_FORBIDDEN("APR-1144", "仅管理员可补录历史审批单"),

    /** 企微导入试点 D4 · 补录三件套必填 (原申请人/原发起时间 ISO yyyy-MM-ddTHH:mm/导入批次) */
    BACKFILL_INPUT_INVALID("APR-1145", "补录须指定原申请人、原发起时间与导入批次"),

    /** 企微导入试点 D4 · 原申请人须为可用账号 (未删 + 启用) */
    BACKFILL_APPLICANT_INVALID("APR-1146", "补录申请人 {} 不存在或不可用"),

    /** 管理员全局列表 (企微导入试点补件): 全部审批单仅 admin 基线可读 */
    ALL_VIEW_FORBIDDEN("APR-1147", "仅管理员可查看全部审批单"),

    /** 审批表单与流程整理 v4 (D6): 预设流程的类型名以代码枚举为准 (库行同名同步), rename 只拒
     *  类型 name 变更 —— 预设行字段名/required/提示与通用控件增删照旧放行 */
    PRESET_NAME_LOCKED("APR-1148", "预设流程的类型名称不可修改（名称以企微为准）"),

    /** v4 切片 D 申请人自选范围 (D12): 请求 approverUserIds 有 id 落在该节点 choiceScope 允许范围外
     *  ({} = 越界人名按请求队列序顿号连; kind 0/未配范围 = 不限不触发) */
    CHOICE_OUT_OF_SCOPE("APR-1149", "所选审批人 {} 不在「申请人自选」允许范围内"),

    /** 调班断链修复刀: 调班 ext 必填 workDate/targetShiftId, 缺项/不可判读带字段名 (照补卡 APR-1082 同形;
     *  原拟 APR-1138 已被 main 单人节点占用, 让号 APR-1150) */
    SHIFT_EXCHANGE_EXT_INVALID("APR-1150", "调班申请缺少必填项: {}"),

    /** 补卡仅限当月 (V304: 开关开时补卡日期须与今天同自然月; 闸序窗口后月限前) */
    PATCH_CARD_CROSS_MONTH("APR-1151", "补卡仅支持补当月的卡");

    private final String code;
    private final String message;

    ApprovalErrorCode(String code, String message) {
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
