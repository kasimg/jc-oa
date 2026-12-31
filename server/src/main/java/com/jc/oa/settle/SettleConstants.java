package com.jc.oa.settle;

import java.util.List;
import java.util.Set;

/**
 * 结算域共享常量 (权限点 / JSON 键 / 留痕词), 收编自散落字面量 (改进文档⑥, 2026-10-11 刀)。
 */
public final class SettleConstants {

    public static final String AGREEMENT_DATE_AT_GENERATION = "AT_GENERATION";

    /** 权限点: 结算申请 */
    public static final String APPLY_POINT = "settle.apply";
    /** 权限点: 删除已提交结算申请 (默认仅 admin) */
    public static final String DELETE_POINT = "settle.delete";
    /** 权限点: 结算打款 */
    public static final String PAY_POINT = "settle.pay";
    /** 权限点: 商务审核 */
    public static final String BIZ_APPROVE_POINT = "settle.bizApprove";
    /** 权限点: 商务确认 */
    public static final String CONFIRM_POINT = "settle.confirm";
    /** 权限点: 结算审核 */
    public static final String APPROVE_POINT = "settle.approve";
    /** 权限点: 财务审批 */
    public static final String FIN_APPROVE_POINT = "settle.finApprove";
    /** 权限点: 驳回 */
    public static final String REJECT_POINT = "settle.reject";
    /** 权限点: 账单上传 */
    public static final String BILL_UPLOAD_POINT = "bill.upload";
    /** 权限点: 账单确认 */
    public static final String BILL_CONFIRM_POINT = "bill.confirm";
    /** 权限点: 账单生成 */
    public static final String BILL_GEN_POINT = "bill.gen";
    /** 权限点: 账单备注 */
    public static final String BILL_NOTE_POINT = "bill.note";
    /** 权限点: 催办 */
    public static final String URGE_POINT = "settle.urge";

    /** 权限点: 结算记录全部 (库内点 act:settle.record.all; mySettleApplies?tab=all) */
    public static final String RECORD_ALL_POINT = "act:settle.record.all";
    /** 权限点: 结算单我负责的商务 (库内点 act:settle.bill.biz; settleBillTabs?tab=biz) */
    public static final String BILL_BIZ_POINT = "act:settle.bill.biz";
    /** 权限点: 结算单全部 (库内点 act:settle.bill.all; settleBillTabs?tab=all) */
    public static final String BILL_ALL_POINT = "act:settle.bill.all";

    /** mySettleApplies 四签值域 (缺省 mine; 未知 STL-0038; biz = 我负责的(商务): 全状态按登录昵称匹配项目商务负责人名单, admin 不豁免) */
    public static final String TAB_MINE = "mine";
    public static final String TAB_PENDING = "pending";
    public static final String TAB_BIZ = "biz";
    public static final String TAB_ALL = "all";
    public static final List<String> APPLY_TABS = List.of(TAB_MINE, TAB_PENDING, TAB_BIZ, TAB_ALL);
    /** settleBillTabs 二签值域 (结算单由供应商发起, 主站不设 mine 签; 未知/缺失 STL-0038) */
    public static final List<String> BILL_TABS = List.of(TAB_BIZ, TAB_ALL);

    /** settle 路径读闸点集 (V309 SettleFileReadGate: 持任一即读; 不含 bill.gen; ticket 06 摘 settle.permit) */
    public static final Set<String> SETTLE_READ_POINTS = Set.of(APPLY_POINT, BIZ_APPROVE_POINT,
            CONFIRM_POINT, APPROVE_POINT, FIN_APPROVE_POINT, REJECT_POINT, PAY_POINT,
            URGE_POINT, BILL_UPLOAD_POINT, BILL_CONFIRM_POINT, BILL_NOTE_POINT);

    /** 申请附件条数上限 (V309, 超限 STL-0005) */
    public static final int ATTACH_MAX = 5;

    /** 移动端待办原生动作串 (GET /api/settle/my-tasks 的 actions 值域, 对应写端点尾段) */
    public static final String ACTION_PASS = "pass";
    public static final String ACTION_REJECT = "reject";
    public static final String ACTION_RESUBMIT = "resubmit";
    public static final String ACTION_WITHDRAW = "withdraw";
    public static final String ACTION_DRAFT_SUBMIT = "draft-submit";

    /** 移动端待办业务域标注 (my-tasks 行 taskType/typeText, 多类型待办契约; 现阶段只此一域) */
    public static final String TASK_TYPE_SETTLE = "settle";
    public static final String TASK_TYPE_TEXT_SETTLE = "结算审批";

    /** 链上待我办状态 (1 待商务 / 3 待总经办 / 4 待财务; 2 待供应商不出 app) */
    public static final Set<Integer> MY_PENDING_STATUS = Set.of(1, 3, 4);

    /** payNoteLogs JSONB 留痕行键 (只写不读, 前端协议; AT 同族) */
    public static final String WHO = "who";
    public static final String FROM = "from";
    public static final String TO = "to";

    public static final String ID = "id";
    public static final String SID = "sid";
    public static final String AT = "at";

    /** 留痕节点文案: PM 提交 / 财务 */
    public static final String PM_SUBMIT = "PM 提交";
    public static final String FINANCE = "财务";

    /** settle 域域名标识 (历史聚合 contributor 期登记, 仅排障语义) */
    public static final String DOMAIN = "settle";

    /** 编号前缀族 (SettleMapping 发号四式; CodeNumbers 序号口径) */
    public static final String APPLY_CODE_PREFIX = "SA-";
    public static final String URGE_CODE_PREFIX = "UG-";
    public static final String BILL_CODE_PREFIX = "SB-";
    /** 申请批次号前缀 (V236, 批量发起同批; SB- 已被结算单占用, 批次取 BT-) */
    public static final String BATCH_CODE_PREFIX = "BT-";

    /** 成本挂点编码 (markPaid 照 mock 落 E2-4 外协采购; SettleMapping 单源挪入) */
    public static final String COST_NODE_CODE = "E2-4";

    /** 附件条目桥键 ({prefix}-{code}-{n} 形状) 与演示件 MIME */
    public static final String NAME = "name";
    public static final String SIZE = "size";
    public static final String TYPE = "type";
    public static final String PATH = "path";
    public static final String BY = "by";
    public static final String FILE_STAMP = "stamp";
    public static final String FILE_INV = "inv";

    /** 发号域词 (NextCodeController /api/code/next domain 参数) */
    public static final String DOMAIN_APPLY = "settleApply";
    public static final String DOMAIN_URGE = "settleUrge";

    /** stage 载体 biz_object 与 data 键 (sys_field_data 明细行暂存; 写走 SysFieldCarrierWriteService) */
    public static final String LINE_STAGE_OBJ = "settle_apply_line";
    public static final String LINE_STAGE = "stage";

    /** 供应商扩展载体键 (sys_field_data biz_object='supplier'; 发起选账户反查备用账户 extraAccounts,
     *  键面与供应商域 accounts[] 契约同字) */
    public static final String EXTRA_ACCOUNTS = "extraAccounts";
    public static final String BANK = "bank";

    /** mapper @Param 参数名 (#{} 引用同名) */
    public static final String BIZ_ID = "bizId";
    public static final String IDS = "ids";
    public static final String DATA = "data";
    public static final String ACCT = "acct";
    public static final String CODE = "code";
    public static final String BILL_ID = "billId";
    public static final String DICT_TYPE = "dictType";

    /** 申请状态值域中文 (前端 SETTLE_FLOW/SETTLE_RETURNED 逐字; 态 4 与结算单态 6 同词共用; V15:41 列注释作「3 待总经理」陈旧, 0924-2 改名裁决后以此为准, 对账源 constants/state-texts.json) */
    public static final String STATE_DRAFT = "草稿";
    public static final String STATE_BIZ = "待商务审批";
    public static final String STATE_SUP = "待供应商确认";
    public static final String STATE_GM = "待总经办审批";
    public static final String STATE_FIN = "待财务审批";
    public static final String STATE_SETTLED = "已结算";
    public static final String STATE_RETURNED = "已回退";

    /** 申请状态数值值域 (V15 列注释 0~6; 与上方中文按序对应, 状态闸具名化 2026-11-01 写法统一刀) */
    public static final int APPLY_STATUS_DRAFT = 0;
    public static final int APPLY_STATUS_BIZ = 1;
    public static final int APPLY_STATUS_SUP = 2;
    public static final int APPLY_STATUS_GM = 3;
    public static final int APPLY_STATUS_FIN = 4;
    public static final int APPLY_STATUS_SETTLED = 5;
    public static final int APPLY_STATUS_RETURNED = 6;

    /** 流转步骤 action 值域 (V15 列注释 0 存草稿 1 提交 2 通过 3 驳回 4 撤回 5 重提 6 财务驳回; 项目锁定证据复用) */
    public static final int STEP_ACTION_DRAFT = 0;
    public static final int STEP_ACTION_SUBMIT = 1;
    public static final int STEP_ACTION_PASS = 2;
    public static final int STEP_ACTION_REJECT = 3;
    public static final int STEP_ACTION_WITHDRAW = 4;
    public static final int STEP_ACTION_RESUBMIT = 5;
    public static final int STEP_ACTION_FIN_REJECT = 6;

    /** 结算单 Word 模板与下载 (模板二进制在 resources/templates/settle, 占位符见方案 §2.1) */
    public static final String DOC_TEMPLATE = "templates/settle/settle-bill.docx";
    public static final String DOC_MIME = "application/vnd.openxmlformats-officedocument.wordprocessingml.document";
    /** 下载文件名 = 单号_供应商名截 12 字_付款月.docx (前端 billDocName 同规则) */
    public static final String FMT_DOC_NAME = "%s_%s_%s.docx";
    public static final int DOC_NAME_SUP_MAX = 12;
    public static final String FMT_DOC_DATE = "%d年%d月%d日";
    public static final String PLACEHOLDER_OPEN = "{{";
    public static final String FMT_PLACEHOLDER = "{{%s}}";
    /** 金额对比容差 (到分; Q17-A/Q21) */
    /** 模板占位符键 ({{中文键}}; 单源 = settle-bill.docx 模板本体, 实施时逐键核对) */
    public static final String PH_SUP_NAME = "乙方名称";
    public static final String PH_SUP_ADDR = "乙方地址";
    public static final String PH_SUP_PHONE = "乙方电话";
    public static final String PH_SIGN_YEAR = "签署年";
    public static final String PH_SIGN_MONTH = "签署月";
    public static final String PH_SIGN_DAY = "签署日";
    public static final String PH_AGREEMENT_NO = "合同号";
    public static final String PH_SEQ = "序号";
    public static final String PH_PROJ = "项目名称";
    public static final String PH_UNIT = "计价单位";
    public static final String PH_QTY = "合格数据量";
    public static final String PH_PRICE = "定价";
    public static final String PH_AMOUNT = "结算金额";
    public static final String PH_TOTAL = "合计金额";
    public static final String PH_ISSUE_DATE = "出具日期";
    public static final String DOC_ADJUST = "其他调整";

    /** 结算单状态值域中文 (V15 0~5 + 扩 6/7 + V319 扩 8 支付中; 前端 BILL_STATES 逐字) */
    public static final String BILL_PENDING_UPLOAD = "待供应商上传确认";
    public static final String BILL_PENDING_FIN = "待财务确认";
    public static final String BILL_UNPAID = "待付款";
    public static final String BILL_PAYING = "支付中";
    public static final String PAY_SUCCESS = "支付成功";
    public static final String PAY_FAILED = "支付失败";
    public static final String BILL_REJECTED = "已驳回";
    public static final String BILL_RETURNED = "已退回";

    /** 结算单状态数值值域 (BILL_STATE_TEXT[0..8] 按序对应, 注意与申请值域同形不同义; 6=待财务审批共用申请态词) */
    public static final int BILL_STATUS_PENDING_UPLOAD = 0;
    public static final int BILL_STATUS_PENDING_FIN = 1;
    public static final int BILL_STATUS_UNPAID = 2;
    public static final int BILL_STATUS_PAY_SUCCESS = 3;
    public static final int BILL_STATUS_PAY_FAILED = 4;
    public static final int BILL_STATUS_REJECTED = 5;
    public static final int BILL_STATUS_PENDING_APPROVAL = 6;
    public static final int BILL_STATUS_RETURNED = 7;
    public static final int BILL_STATUS_PAYING = 8;

    /** 链上节点名与角色 (settle_apply_step.node / steps[].role; 前端 NODE_ROLE/ROLE_BY_NODE 逐字; gm 槽位 0924-2 改名「总经办」, 存量留痕行旧词「总经理审批」不回改, 读侧 getOrDefault 兜底空串) */
    public static final String NODE_BIZ = "商务审批";
    public static final String NODE_SUP = "供应商确认";
    public static final String NODE_GM = "总经办审批";
    public static final String NODE_FIN = "财务审批";
    public static final String NODE_PAY = "付款";
    public static final String ROLE_BIZ = "商务专员";
    public static final String ROLE_SUP = "供应商";
    public static final String ROLE_GM = "总经办";
    public static final String ROLE_PM = "项目经理";

    /** 付款方式值域中文与匹配词 (V15 pay_way 1/2/3; wayValue contains/startsWith 判定用) */
    public static final String WAY_MID_ALL = "月中（15日）全付";
    public static final String WAY_END_ALL = "月末全付";
    public static final String WAY_HALF = "月中月末各半";
    public static final String WAY_KEY_HALF = "各半";
    public static final String WAY_KEY_END = "月末";


    /** 留痕动作词 (steps/logs; 前端逐字; 项目变更留痕动作词已收编 project 域 ProjectLogActionEnum) */
    public static final String LOG_RESUBMIT = "修改后重新提交";
    public static final String LOG_WITHDRAW = "PM 撤回";
    public static final String LOG_WITHDRAW_NOTE = "商务审批前撤回修改";
    /** 结算单撤回理由 (rejectNote 落库; 前端规则层 BILL_WITHDRAW_NOTE 逐字) */
    public static final String BILL_WITHDRAW_NOTE = "供应商撤回，申请已释放，可重新发起";
    /** 已结算后驳回的留痕节点名 (链上没有当前节点, 主站时间轴归财务审批格) */
    public static final String NODE_FIN_REJECT = "财务驳回";
    /** 商务退回 (跨节点退回在途申请) 的留痕节点名 (读侧角色映射「商务专员」) */
    public static final String NODE_BIZ_RETURN = "商务退回";
    /** 拆批说明 (混合付款方式模板: 月中 X · 月末 Y（按各申请付款方式拆批）) */
    public static final String FMT_SPLIT_MIXED = "月中 %s · 月末 %s（按各申请付款方式拆批）";
    public static final String GEN_SUPPLEMENT = "（补结算）";
    public static final String URGE_CHANNEL_INAPP = "站内消息";
    /** STL-0030 催办发不出去的两种原因 ({} 填进错误文案; %s = 被催项目负责人) */
    public static final String FMT_URGE_NO_ACCOUNT = "找不到「%s」的可用账号";
    public static final String URGE_NO_ROUTE = "结算催办消息模板或发送路由未配置";
    public static final String BIZ_GATE_ANON = "当前会话";

    /** 打款公司字典类型 (sys_dict_data.dict_type; 字典 payer 行 = 打款公司唯一维护入口,
     *  结算域惰性登记 settle_payer 时读它) */
    public static final String PAYER_DICT_TYPE = "payer";
    /** 字典 payer 行 ext_json 键 (全称/地址/电话; 与系统配置域 PayerService#writeExt 同口径) */
    public static final String PAYER_EXT_FULL = "full";
    public static final String PAYER_EXT_ADDR = "addr";
    public static final String PAYER_EXT_TEL = "tel";
    /** 惰性登记 settle_payer 行的编码前缀 (code = 前缀 + 字典行 id; 与种子 ZJJC/BJJC/MAS 不撞) */
    public static final String PAYER_DICT_CODE_PREFIX = "DICT";

    /** 留痕结果模板 (%s/%d 走 String.format; 前端逐字) */
    public static final String FMT_PROJECT_DETAIL = "%s %s 金额 %s";
    public static final String FMT_BILL_UPLOAD_TO = "盖章件 %d 份 + 发票 %d 份，状态 → 待财务确认";
    public static final String FMT_BILL_FIN_CONFIRM = "材料核对无误，进入待付款，拆批：月中 %s / 月末 %s%s";
    public static final String FMT_BILL_REJECT_TO = "%s（第 %d 轮材料已归档）";
    public static final String FMT_BILL_RETURN_TO = "%s（%d 张申请已释放，可重新发起）";
    public static final String FMT_BILL_WITHDRAW_TO = "（%d 张申请已释放，可重新发起）";
    public static final String FMT_BILL_APPROVE_TO = "收款账户 %s · %s，待供应商上传盖章件与发票";
    public static final String FMT_PAY_NOTE_EXTRA = "；备注：%s";
    public static final String FMT_PAY_SUCCESS_TO = PAY_SUCCESS + "；成本计入「生产成本-项目成本 / 外协采购」%s";
    /** 分次付款登记留痕 (本笔金额/付款日/累计已付/待付; 付清腿另走 FMT_PAY_SUCCESS_TO) */
    public static final String FMT_PAY_REGISTER_TO = "已付 %s（%s），累计已付 %s / 待付 %s";
    public static final String FMT_PAY_REVERSE_TO = "冲正已付 %s（原付款日 %s）；原因：%s";
    public static final String FMT_GEN_LAUNCH_TO = "聚合 %d 张已结算申请%s，待财务审批";

    /** 拆批 batchNote 文案 (BR-STL-16.4 前端 splitBatch 逐字) */
    public static final String FMT_SPLIT_FOOT = "月中批 %s · 月末批 %s";
    public static final String FMT_SPLIT_END_ALL = "月末全付（%s）";
    public static final String FMT_SPLIT_HALF_MID_GONE = "月中月末各半，但付款月 %s 的 15 号已过，月中那一半并入月末批（%s）";
    public static final String FMT_SPLIT_HALF = "月中月末各半 · %s";
    public static final String FMT_SPLIT_MID_MID_GONE = "月中全付，但付款月 %s 的 15 号已过，并入月末批（%s）";
    public static final String FMT_SPLIT_MID_ALL = "月中全付（%s）";

    /** 编号段词与渲染 */
    public static final String SEP_BAR = "|";
    public static final String SEP_DASH = "-";
    public static final String SEP_DUNHAO = "、";
    public static final String SUPP_SUFFIX = "-B";
    public static final String MID_SUFFIX = "-15";
    public static final String NOTE_SEP = "；";
    public static final String COLON = "：";
    public static final String FMT_GROUP = "#,##0.###";
    public static final String FMT_MONEY2 = "%,.2f";
    public static final String FMT_DAY2 = "%02d";
    public static final String RE_SUP_HEAD = "^S-";
    public static final String RE_CUSTOMER_MONTH = "^\\d{4}-(0[1-9]|1[0-2])$";
    public static final String UNCLASSIFIED = "未归类";
    public static final String SUPP_CAP = "99";
    public static final String EXT_PDF = ".pdf";
    private SettleConstants() { }
}
