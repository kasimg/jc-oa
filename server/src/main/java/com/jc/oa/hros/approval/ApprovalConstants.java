package com.jc.oa.hros.approval;

import java.util.Set;

/**
 * 审批域常量 (读键 / 写权限点 / 闸值), 收编散落字面量 (红线 C21)。
 * 读键名 = permission-policy.json readAcl 键 (生成器扫 @PolicyKey 单源), 改键 = 改前端契约。
 */
public final class ApprovalConstants {

    // ==== 读键 (GET /api/approval/* 响应壳 @PolicyKey 引用) ====
    public static final String KEY_TODO = "approvalTodo";
    public static final String KEY_MINE = "approvalMine";
    public static final String KEY_HANDLED = "approvalHandled";
    public static final String KEY_DETAIL = "approvalDetail";
    /** 审批路由读键 (GET /api/approval/routes, V145 刀2) */
    public static final String KEY_ROUTES = "approvalRoutes";
    /** 审批人候选读键 (GET /api/approval/candidates, V162 登录即可读) */
    public static final String KEY_CANDIDATES = "approvalCandidates";
    /** 流程定义读键 (GET /api/approval/flowdef, V163 登录即可读; 画布/回退展示共用) */
    public static final String KEY_FLOW_DEF = "approvalFlowDef";
    /** 自定义审批类型读键 (GET /api/approval/customtype, 本刀登录即可读; 发起下拉/画布 chips 共用) */
    public static final String KEY_CUSTOM_TYPE = "approvalCustomType";
    public static final String KEY_PATCH_CARD_USAGE = "approvalPatchCardUsage";
    // ==== 写权限点 (@RequiresPoint 引用; 一期仅 admin 基线持有, PointGate admin 恒通 ====
    // 演示用户承接审批人节点靠「业务闸 = 节点指派人」判定, 功能点播种后置, 见 approval.md 回填)
    // 2026-10-29 流转面解耦: FORM_APPLY/REVIEW_POINT 八端点退役 (指派即授权, APR-1030 族真闸);
    // sys_menu 点行清理另立刀 (TODO 总板登记)
    public static final String HANDOVER_POINT = "approval.handover.edit";
    /** 流程定义维护点 (POST /flowdef/save; V163 刀A 新点 —— route 写口退役后画布保存的唯一写口) */
    public static final String FLOW_DEF_EDIT_POINT = "approval.flowdef.edit";
    /** MyBatis @Param 名 (V145 节点式待办谓词) */
    public static final String CURRENT_SEQ = "currentSeq";
    public static final String NODE_KIND = "nodeKind";
    public static final String FORM_ID = "formId";
    public static final String DEPARTMENT_ID = "departmentId";
    public static final String FORM_TYPE = "formType";
    /** MyBatis @Param 名 (刀4 列表筛选: 状态码/关键字) */
    public static final String STATUS = "status";
    public static final String KW = "kw";
    public static final String SYS_USER_ID = "sysUserId";
    /** 申请账号集 @Param 名 (ApprovalOrgRefMapper.employeeIdsBySysUserIds) */
    public static final String SYS_USER_IDS = "sysUserIds";
    /** 月区间起止 @Param 名 (ApprovalFormMapper 聚合与窗口投影) */
    public static final String MONTH_START = "monthStart";
    public static final String MONTH_END = "monthEnd";
    /** 单据 id 集 @Param 名 (ApprovalFormMapper.overtimeFormDatesByIds) */
    public static final String FORM_IDS = "formIds";
    /** 发起人名命中集空哨兵 (刀4 /todo kw 筛: foreach 恒非空, 负 id 不在 sys_user 正数域恒不命中) */
    public static final long NO_HIT_USER_ID = -1L;
    /** 假种码 @Param 名 (ApprovalAttendanceRefMapper.leaveTypeExists) */
    public static final String LEAVE_TYPE_CODE = "code";
    public static final String COMMA = ", ";
    /** 数字 id CSV 连接符 (无空格; tag 选人集投影 string_to_array 入参) */
    public static final String NUM_CSV_SEP = ",";
    /** MyBatis @Param 形参名 (标签 id CSV 投影) */
    public static final String LABEL_ID_CSV = "labelIdCsv";
    /** MyBatis @Param 形参名 (部门 id CSV 投影, V163 dept_tag 来源) */
    public static final String DEPT_ID_CSV = "deptIdCsv";
    // ==== V145 节点链 JSON 键 (ApprovalNodeParser 解析 / 前端契约同形) ====
    public static final String NODE_KEY_KIND = "kind";
    public static final String NODE_KEY_MODE = "mode";
    public static final String NODE_KEY_SOURCE = "source";
    public static final String NODE_KEY_USER_IDS = "userIds";
    /** 叶节点「允许发起人自选追加」键 (仅 true 时写; 缺键 = false, 存量零迁移) */
    public static final String NODE_KEY_ALLOW_APPEND = "allowAppend";
    public static final String NODE_KEY_LEVEL = "level";
    public static final String NODE_KEY_TAG_IDS = "tagIds";
    /** 指定角色来源载荷 roleKeys + @Param CSV 名 (V327 主数据删除) */
    public static final String NODE_KEY_ROLE_KEYS = "roleKeys";
    public static final String ROLE_KEYS_CSV = "roleKeysCsv";
    public static final String NODE_KEY_WORK_DATE = "workDate";
    public static final String NODE_KEY_PUNCH_TYPE = "punchType";
    public static final String NODE_KEY_PUNCHED_AT = "punchedAt";
    public static final String NODE_KEY_STAGE_NO = "stageNo";
    /** 调班目标班次键 (与 attendance 域 EXCHANGE_KEY_TARGET_SHIFT_ID 同值, 红线 D19b 两域各自常量化) */
    public static final String NODE_KEY_TARGET_SHIFT_ID = "targetShiftId";
    // ==== V163 流程树 JSON 键 (ApprovalFlowTreeParser / 前端画布契约同形) ====
    public static final String NODE_KEY_BRANCHES = "branches";
    public static final String NODE_KEY_DEFAULT_NODES = "defaultNodes";
    public static final String NODE_KEY_DEPT_IDS = "deptIds";
    public static final String BRANCH_KEY_NAME = "name";
    public static final String BRANCH_KEY_PRIORITY = "priority";
    public static final String BRANCH_KEY_CONDITIONS = "conditions";
    public static final String BRANCH_KEY_NODES = "nodes";
    /** 树分支点 kind 值 (叶 approver|cc 由 RouteKindEnum 闸, branch 由本解析器闸) */
    public static final String KIND_BRANCH = "branch";
    public static final String COND_KEY_DIM = "dim";
    public static final String COND_KEY_OP = "op";
    public static final String COND_KEY_VALUES = "values";
    public static final String COND_KEY_VALUE = "value";
    public static final String COND_KEY_VALUE2 = "value2";
    /** 发起人条件三型载荷键 (刀2: 1 部门含下级 / 2 标签 / 3 成员, ApprovalInitiatorKindEnum) */
    public static final String COND_KEY_INITIATOR_KIND = "initiatorKind";
    // ==== 流程树结构上限 (整树保存校验; 刀B 起深度 5 + 每分支点分支数 10, 前端 FLOW_TREE_BRANCH_MAX 同值) ====
    public static final int FLOW_TREE_MAX_DEPTH = 5;
    public static final int FLOW_TREE_MAX_NODES = 30;
    public static final int FLOW_TREE_MAX_BRANCHES = 10;
    // ==== V145 文案模板 (String.format 单源; concat 禁令出口) ====
    public static final String TEXT_UNKNOWN_KIND = "未知节点类型 %s";
    public static final String TEXT_UNKNOWN_SOURCE = "未知选人来源 %s";
    public static final String TEXT_UNKNOWN_MODE = "未知审批方式 %s";
    public static final String TEXT_NODES_EMPTY = "节点链不能为空";
    public static final String TEXT_NODES_NO_APPROVER = "节点链不含任何审批节点";
    public static final String TEXT_MEMBER_ID_INVALID = "成员 id 非法";
    public static final String TEXT_MEMBERS_EMPTY = "指定成员节点不能为空";
    /** 自选追加与申请人自选互斥 (两语义共吃同一队列, 同树共存不可解释; 物化前拒) */
    public static final String TEXT_APPEND_CHOICE_CONFLICT =
            "同一流程内「允许发起人自选追加」与「申请人自选」节点不能共存";
    public static final String TEXT_TAGS_EMPTY = "指定标签节点不能为空";
    /** 指定角色节点 roleKeys 空表拒 (V327) */
    public static final String TEXT_ROLE_KEYS_EMPTY = "「指定角色」节点须至少选择一个角色";
    public static final String TEXT_LEVEL_INVALID = "连续多级负责人级数须为 1~5";
    public static final String TEXT_EMPTY_NODE_REJECT = "节点选人来源解析为空（%s）";
    public static final String TEXT_DEDUP_AUTO_PASS = "审批人去重自动通过";
    public static final String TEXT_COND_UNKNOWN_DEDUP = "审批人去重方式码值非法";
    public static final String TEXT_COND_UNKNOWN_EMPTY_MODE = "节点无人兜底方式码值非法";
    /** V163 起条件闸单源 ApprovalFlowTreeParser (route 写口退役, 三词面沿用) */
    public static final String TEXT_COND_UNKNOWN_OP = "未知时长算子";
    public static final String TEXT_COND_BETWEEN_ORDER = "介于条件须上界不小于下界";
    public static final String TEXT_COND_PRIORITY_RANGE = "优先级须为 1~999";
    public static final String TEXT_HANDOVER_SAME = "交接双方不能为同一人";
    // ==== V163 流程树文案 (String.format 单源) ====
    public static final String TEXT_TREE_PARSE_INVALID = "流程树不是合法 JSON 数组";
    public static final String TEXT_TREE_BRANCH_EMPTY = "分支点必须至少配一个条件分支";
    public static final String TEXT_TREE_BRANCH_DEFAULT_REQUIRED = "分支点必须配默认分支";
    public static final String TEXT_TREE_BRANCH_NAME_REQUIRED = "分支名不能为空";
    public static final String TEXT_TREE_BRANCH_PRIORITY_DUP = "同分支点下分支优先级重复";
    public static final String TEXT_TREE_BRANCH_OVER = "每个分支点最多 %d 条条件分支";
    public static final String TEXT_TREE_CONDITIONS_EMPTY = "条件分支必须至少配一条条件";
    public static final String TEXT_TREE_DEPTH_OVER = "流程树嵌套深度超上限 %d";
    public static final String TEXT_TREE_NODES_OVER = "流程树节点总数超上限 %d";
    public static final String TEXT_TREE_NO_APPROVER = "流程树不含任何审批节点";
    public static final String TEXT_COND_DIM_UNKNOWN = "未知条件维度 %s";
    public static final String TEXT_COND_DIM_NOT_ALLOWED = "该审批类型不支持条件维度 %s";
    public static final String TEXT_COND_VALUES_REQUIRED = "条件维度 %s 须提供值集合";
    public static final String TEXT_COND_INITIATOR_KIND_INVALID = "发起人条件类型码值非法";
    public static final String TEXT_COND_VALUE_INVALID = "条件比较值 %s 非法";
    public static final String TEXT_COND_DEPT_TAG_EMPTY = "部门×标签节点须同时指定部门与标签";
    public static final String TEXT_DEF_NAME_REQUIRED = "流程定义名不能为空";
    public static final String TEXT_DURATION_RANGE = "起止日期超出可折算范围";
    public static final String TEXT_FOLLOW_SIGN = "或签节点由「%s」通过，自动随签";
    public static final String TEXT_CC_SEP = " · ";
    public static final String VERB_APPROVED = "已通过";
    public static final String VERB_REJECTED = "已驳回";

    // ==== V145 日志模板 (log {} 占位单源) ====
    public static final String LOG_FOLLOWUP_OVERTIME = "审批通过回写: 加班单 {} 已入读时派生口径 (月报), 无需写侧动作";
    public static final String LOG_FOLLOWUP_DEFERRED = "审批通过回写: 单 {} 类型 {} 刀3/刀4 接线, 暂忽略";
    public static final String LOG_LEAVE_NO_BRIDGE = "审批通过回写: 请假单 {} 申请人未桥接员工, 跳过重算";
    public static final String LOG_LEAVE_RECALCED = "审批通过回写: 请假单 {} 已重算 {}~{} 日结与月报";
    public static final String LOG_PATCH_CARD_EXT_MISSING = "审批通过回写: 补卡单 {} ext 缺必填字段, 跳过补流水";
    public static final String LOG_PATCH_CARD_TYPE_INVALID = "审批通过回写: 补卡单 {} punchType 非法, 跳过补流水";
    public static final String LOG_PATCH_CARD_TIME_INVALID = "审批通过回写: 补卡单 {} punchedAt 格式非法, 跳过补流水";
    public static final String LOG_PATCH_CARD_DONE = "审批通过回写: 补卡单 {} 已补流水并重算 {} 日结与月报";
    public static final String LOG_PATCH_CARD_DUP = "补卡回写: 员工 {} 时刻 {} 已有打卡, 幂等跳过";
    public static final String LOG_PATCH_CARD_INSERTED = "补卡回写: 员工 {} 补 {} 卡落流水 (组快照 {})";
    public static final String LOG_PATCH_CARD_NAME_MISSING = "补卡回写: 员工 {} 维表行缺失, 人名列未拼";

    /** MyBatis @Param 名 (mapper 注解参数位, 照 FlowConstants.ID 先收入域常量, 不入字面量基线) */
    public static final String APPROVER_USER_ID = "approverUserId";
    public static final String APPLICANT_USER_ID = "applicantUserId";

    /** 撤销原因长度上限 (原站 detail 实证「撤销原因≤50字」校验) */
    public static final int UNDO_REASON_MAX_LEN = 50;

    /** 审批链节点数上限 (一期顺序单签 1~10 级, 同 step 表 CHECK 值域) */
    public static final int CHAIN_MAX_SIZE = 10;

    /** 请假假种值域 (V117 leave_type: 1~4, 码表同 attendance AttendanceLeaveTypeEnum; 本域只按数值校验不 import) */
    public static final int LEAVE_TYPE_MIN = 1;
    public static final int LEAVE_TYPE_MAX = 14;

    // ==== 本刀: 自定义审批类型 (2000+) 与全类型附件 ====
    /** 自定义审批类型码基线 (内置 1~103 不动; hros_approval_custom_type 发号, form_type CHECK 同批放行 >= 2000) */
    public static final int CUSTOM_TYPE_BASE = 2000;
    /** 单据附件个数上限 (前后端同值; 文件本体 FileStore biz=approval, 单据只存元数据快照) */
    public static final int ATTACH_MAX_FILES = 10;
    /** 附件盘上路径首段 (FileStore biz=approval; 附件 path 闸 = 防把别域文件挂进审批单) */
    public static final String BIZ_APPROVAL = "approval";
    /** 附件路径前缀校验用 (path 须以此开头) */
    public static final String ATTACH_PATH_PREFIX = BIZ_APPROVAL + "/";
    /** 自定义类型名长度上限 (同 flow_def.name) */
    public static final int CUSTOM_TYPE_NAME_MAX = 100;
    /** 备注长度上限 */
    public static final int CUSTOM_TYPE_REMARK_MAX = 500;
    /** 发号起点 (现存最大自定义码 +1, 无存量 = 本值) */
    public static final String TEXT_CUSTOM_TYPE_NAME_REQUIRED = "类型名称不能为空";
    public static final String TEXT_CUSTOM_TYPE_DISABLED = "该自定义审批已停用，不能发起";
    public static final String TEXT_CUSTOM_TYPE_HAS_FORMS = "该类型已有审批单，无法删除（可停用）";
    public static final String TEXT_ATTACH_OVER = "附件至多 %s 个";
    public static final String TEXT_ATTACH_PATH_INVALID = "附件「%s」不是本次上传的审批文件，请重新上传";
    public static final String TEXT_DEPT_SUBTREE_EMPTY = "「指定部门（含下级）」节点须至少选择一个部门";

    // ==== 本刀: 审批模板体系 (维度按控件推导 + 通用控件 ext) ====
    /** 模板种类: 1 默认流程 (每型恰一, 部分唯一索引兜底; 刀2 变体体系退役, 读写只认 1) */
    public static final int DEF_KIND_DEFAULT = 1;
    /** 自定义类型表单通用控件 ext 键与控件名 (V172 池仅金额, 刀3 扩六件; 事由/附件恒有不进池) */
    public static final String CUSTOM_EXT_KEY_CONTROLS = "controls";
    /** 控件设置 ext 键 (键 = 控件键, 值 = {name,required,hint,content}; 仅 note 消费 content) */
    public static final String CUSTOM_EXT_KEY_META = "meta";
    /** 控件区位置 ext 键 (true = 通用控件区排在业务字段组之前; 缺键/false = 现状字段组在上) */
    public static final String CUSTOM_EXT_KEY_CONTROLS_FIRST = "controlsFirst";
    /** 控件设置条目键 (meta 值对象内) */
    public static final String CTRL_META_KEY_NAME = "name";
    public static final String CTRL_META_KEY_REQUIRED = "required";
    public static final String CTRL_META_KEY_HINT = "hint";
    public static final String CTRL_META_KEY_CONTENT = "content";
    /** 单据 ext 通用控件快照条目键 (k 控件键 / n 名称 / t 类型 / v 值) */
    public static final String CTRL_SNAPSHOT_KEY_K = "k";
    public static final String CTRL_SNAPSHOT_KEY_N = "n";
    public static final String CTRL_SNAPSHOT_KEY_T = "t";
    public static final String CTRL_SNAPSHOT_KEY_V = "v";
    public static final String CUSTOM_CONTROL_AMOUNT = "amount";
    public static final String CUSTOM_CONTROL_TEXT = "text";
    public static final String CUSTOM_CONTROL_TEXTAREA = "textarea";
    public static final String CUSTOM_CONTROL_NUMBER = "number";
    public static final String CUSTOM_CONTROL_DATE = "date";
    public static final String CUSTOM_CONTROL_NOTE = "note";
    // ==== 控件化刀1: 绑定三控件 (L1 选项源绑定; 值闸 = 各自 RefMapper 存在性投影) ====
    /** 成员控件 → sys_user (发起选人, 值 = 未删账号 id) */
    public static final String CUSTOM_CONTROL_MEMBER = "member";
    /** 部门控件 → hros_department (发起选部门, 值 = 未删部门 id) */
    public static final String CUSTOM_CONTROL_DEPT = "dept";
    /** 假期类型控件 → hros_leave_type (发起选假种, 值 = 假种 code; 不闸启用位, 不破坏停种在途重提) */
    public static final String CUSTOM_CONTROL_LEAVE_TYPE = "leaveType";
    /** 控件池 v2 (段 B 起十四件, 基地组件刀十五件; 集合单源搬 ApprovalCtrlConstants; 此处保旧名引用) */
    public static final Set<String> CUSTOM_CONTROL_POOL = ApprovalCtrlConstants.CUSTOM_CONTROL_POOL;
    /** 单据 ext 通用控件快照键 (刀3: {"ctrls":[{"k","n","t","v"}...]}; 服务端权威重写) */
    public static final String FORM_EXT_KEY_CTRLS = "ctrls";
    /** 自定义类型 ext 缺省 (存量行回填同值 = 金额选填恒有) */
    public static final String CUSTOM_EXT_DEFAULT = "{\"controls\":[\"amount\"]}";
    /** 条件维刀: 维度随表单形状走 (金额控件/假期类型供给), 失效条件保存时人话拒不自动清理 */
    public static final String TEXT_COND_DIM_GONE = "该类型未提供「%s」维度，请先删除流程条件中的对应项再保存";
    public static final String TEXT_CUSTOM_CONTROL_UNKNOWN = "未知表单控件 %s";
    public static final String TEXT_AMOUNT_CONTROL_OFF = "该类型未启用金额控件，不能提交金额";
    /** 控件区位置闸 (只对绑了业务组件的模板有意义: 纯自定义型没有字段组可越) */
    public static final String TEXT_CONTROLS_FIRST_NO_COMPONENT = "该类型没有业务字段组，控件区位置无从调整";
    /** 控件区位置闸 (没有控件区可移) */
    public static final String TEXT_CONTROLS_FIRST_EMPTY = "该类型还没有控件，先添加控件再调整位置";
    // ---- 刀3 表单设计器: 控件设置闸与发起快照文案 ----
    /** 控件名缺省折默认名 (服务端归一单源; web 词表同值镜像) */
    public static final String TEXT_CTRL_NAME_AMOUNT = "金额";
    public static final String TEXT_CTRL_NAME_TEXT = "单行输入";
    public static final String TEXT_CTRL_NAME_TEXTAREA = "多行输入";
    public static final String TEXT_CTRL_NAME_NUMBER = "数字";
    public static final String TEXT_CTRL_NAME_DATE = "日期";
    public static final String TEXT_CTRL_NAME_NOTE = "说明文字";
    /** 绑定三控件默认名 (控件化刀1; web 词表同值镜像) */
    public static final String TEXT_CTRL_NAME_MEMBER = "成员";
    public static final String TEXT_CTRL_NAME_DEPT = "部门";
    public static final String TEXT_CTRL_NAME_LEAVE_TYPE = "假期类型";
    // ---- 控件化刀1: 绑定控件发起值闸文案 (存在性投影 APR-1099 族) ----
    public static final String TEXT_CTRL_MEMBER_INVALID = "「%s」选择的成员不存在";
    public static final String TEXT_CTRL_DEPT_INVALID = "「%s」选择的部门不存在";
    public static final String TEXT_CTRL_LEAVE_TYPE_INVALID = "「%s」选择的假期类型不存在";
    // ---- 控件化刀2 设计器: 组件绑定与字段能力闸文案 ----
    /** 锁名字段提交改名即拒 (APR-1099 族; 能力表单源 ApprovalComponentEnum) */
    public static final String TEXT_COMPONENT_FIELD_NAME_LOCKED = "「%s」为业务消费字段，名称不可修改";
    /** meta 提交了该组件不含的字段键 */
    public static final String TEXT_COMPONENT_FIELD_UNKNOWN = "业务组件不含字段 %s";
    /** 绑定键不在 19 组件注册表 (APR-1103) */
    public static final String TEXT_COMPONENT_INVALID = "未知业务组件 %s";
    /** 通用控件键与组件字段键同键 (leaveType/note 两键跨池), 拒重复添加 */
    public static final String TEXT_COMPONENT_DUP_FIELD = "「%s」已随业务组件自带，不能重复添加";
    /** 控件设置长度上限 (名称/填写提示/说明内容) */
    public static final int CTRL_NAME_MAX = 30;
    public static final int CTRL_HINT_MAX = 100;
    public static final int CTRL_CONTENT_MAX = 500;
    /** 控件填写值长度上限 (发起闸与 web maxlength 同值) */
    public static final int CTRL_TEXT_MAX = 200;
    public static final int CTRL_TEXTAREA_MAX = 2000;
    public static final int CTRL_NUMBER_MAX = 20;
    public static final String TEXT_CTRL_NOTE_CONTENT_REQUIRED = "说明文字控件须填写说明内容";
    public static final String TEXT_CTRL_NAME_OVER = "控件名过长（至多 %s 字）";
    public static final String TEXT_CTRL_HINT_OVER = "填写提示过长（至多 %s 字）";
    public static final String TEXT_CTRL_CONTENT_OVER = "说明内容过长（至多 %s 字）";
    public static final String TEXT_CTRL_UNKNOWN_OFF = "表单控件「%s」不存在或未启用";
    public static final String TEXT_CTRL_NOT_DATA = "「%s」不是填写项（金额走金额栏，说明文字由管理员配置）";
    public static final String TEXT_CTRL_REQUIRED = "请填写「%s」";
    public static final String TEXT_CTRL_OVER = "「%s」过长（至多 %s 字）";
    public static final String TEXT_CTRL_NOT_NUMBER = "「%s」须填写数字";
    public static final String TEXT_CTRL_DATE_INVALID = "「%s」须为合法日期（yyyy-MM-dd）";
    public static final String TEXT_CTRL_DUPLICATED = "控件「%s」重复填写";
    public static final String TEXT_CUSTOM_EXT_KEY_UNKNOWN = "自定义审批不支持扩展字段「%s」";
    public static final String TEXT_CTRL_EXT_INVALID = "表单控件数据格式有误";
    /** flowdef 读口 rows 键 (def = 默认流程行, 刀2 变体体系退役) */
    public static final String FLOW_DEF_ROWS_KEY_DEF = "def";
    /** flowdef 读口 rows 键 (单人选人节点候选; 刀①: 每项 {source, userIds}, 空 = 无待选节点) */
    public static final String FLOW_DEF_ROWS_KEY_SINGLE_NODES = "singleNodes";
    /** F 刀可用性闸点名连接符 (多个不可用审批人顿号连, 进 APR-1129 文案) */
    public static final String TEXT_NAME_LIST_SEP = "、";

    private ApprovalConstants() {
    }
    /** 账号类别词面自持 (2026-11-08 SYS_ACCOUNTS 退役刀): candidates 行 type 出参两值 —— 与 system 域
     *  SystemConstants.USER_TYPE_* 同值双源 (跨域 import 纪律禁 approval→system, 词面自持照合同域先例); 值域变化两处同步。 */
    public static final String USER_TYPE_SUPPLIER = "supplier";
    public static final String USER_TYPE_INTERNAL = "internal";
}
