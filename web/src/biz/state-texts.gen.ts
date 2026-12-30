// GENERATED — 改 JSON 别改本文件 (源: ../server/src/main/resources/constants/state-texts.json, C1 唯一源)
// 重跑: node web/tools/gen-state-texts.mjs (一次落 web/app 两份); 新鲜度由 tests/state-texts.test.ts 钉住。
// 消费: 现役常量文件 (biz/proj.ts, biz/settle.ts, data/settles.ts, ...) re-export 本文件的导出, 消费方引原名零改动。
// 形状: 每族两份 —— NAME 键值表 key→label (状态比较引键, 红线 A8) + NAME_LIST 词面数组 (order 序 = 库序/链序, 下拉/筛选用)。
// value=null 的族 (库值即词面本身或读侧现算: supplier.change_state / asset.state / bank.recon_state 部分) 键值表照常生成
// —— web 只消费词面, 库值码不进 web; 要纯词面数组吃 NAME_LIST。
// settle.chain 是 server 实序 (财务审批在链尾), C4 起即现役链单源: biz/settle.ts 的 APPLY_NODES 从
// SETTLE_CHAIN_NODES 派生、SETTLE_FLOW 随之, 手抄链表已退役, 别再另抄一份。

// project.state —— prj_project.status SMALLINT (V10/V31 列注释 0~6)
export const PROJECT_STATES = {
  trial: "试标中",
  running: "执行中",
  accepted: "已验收",
  reconciled: "已对账",
  invoiced: "已开票",
  paid: "已收款",
  done: "已终止",
} as const
export const PROJECT_STATES_LIST = ["试标中", "执行中", "已验收", "已对账", "已开票", "已收款", "已终止"] as const

// settle.apply_state —— settle_apply.status SMALLINT (V15 列注释 0~6)
export const APPLY_STATES = {
  draft: "草稿",
  biz: "待商务审批",
  sup: "待供应商确认",
  gm: "待总经办审批",
  fin: "待财务审批",
  done: "已结算",
  returned: "已回退",
} as const
export const APPLY_STATES_LIST = ["草稿", "待商务审批", "待供应商确认", "待总经办审批", "待财务审批", "已结算", "已回退"] as const

// settle.chain —— settle_apply.status 推进 (/pass status+1, SettleApplyService); settle_apply_step.node/role 留痕
export const SETTLE_CHAIN_NODES = [
  { key: "pm", node: "PM 提交", role: "项目经理", state: "草稿", value: 0 },
  { key: "biz", node: "商务审批", role: "商务专员", state: "待商务审批", value: 1 },
  { key: "sup", node: "供应商确认", role: "供应商", state: "待供应商确认", value: 2 },
  { key: "gm", node: "总经办审批", role: "总经办", state: "待总经办审批", value: 3 },
  { key: "fin", node: "财务审批", role: "财务", state: "待财务审批", value: 4 },
] as const
export const SETTLE_CHAIN = ["草稿","待商务审批","待供应商确认","待总经办审批","待财务审批","已结算"] as const
export const SETTLE_CHAIN_OFF = ["已回退"] as const
/** 结算单侧只读镜像节点 (ROLE_BY_NODE 含付款节点, 不占申请链位) */
export const SETTLE_CHAIN_PAY_MIRROR = { node: "付款", role: "财务" } as const

// settle.bill_state —— settle_bill.status SMALLINT (V15 列注释 0~5 + 新链扩 6/7 + V319 扩 8 支付中)
export const BILL_KEYS = {
  upload: "待供应商上传确认",
  confirm: "待财务确认",
  pay: "待付款",
  paid: "支付成功",
  fail: "支付失败",
  rejected: "已驳回",
  fin: "待财务审批",
  returned: "已退回",
  paying: "支付中",
} as const
export const BILL_KEYS_LIST = ["待供应商上传确认", "待财务确认", "待付款", "支付成功", "支付失败", "已驳回", "待财务审批", "已退回", "支付中"] as const

// settle.pay_way —— settle_apply.pay_way (V15: 1 月中 2 月末 3 各半)
export const WAYS: string[] = ["月中（15日）全付", "月末全付", "月中月末各半"]

// supplier.status —— sup_supplier.status SMALLINT (V31 列注释 0 启用 1 停用 2 待供应商完善)
export const SUPPLIER_STATES = {
  active: "启用",
  disabled: "停用",
  pending: "待供应商完善",
} as const
export const SUPPLIER_STATES_LIST = ["启用", "停用", "待供应商完善"] as const

// supplier.change_state —— sup_change_req.state VARCHAR —— 库值即词面本身
export const CHANGE_STATES = {
  pending: "待商务确认",
  rejected: "已驳回",
  active: "已生效",
} as const
export const CHANGE_STATES_LIST = ["待商务确认", "已驳回", "已生效"] as const

// customer.status —— cus_customer.status SMALLINT (0 启用 1 停用)
export const CUSTOMER_STATES = {
  active: "启用",
  disabled: "停用",
} as const
export const CUSTOMER_STATES_LIST = ["启用", "停用"] as const

// reim.state —— reim_reimbursement.state SMALLINT (V18 列注释 0~4; 1 号位显示名 0924-01 起叫总经办)
export const REIM_STATES = {
  fin: "待财务审批",
  gm: "待总经办审批",
  pay: "待付款",
  paid: "已付款",
  rejected: "已驳回",
} as const
export const REIM_STATES_LIST = ["待财务审批", "待总经办审批", "待付款", "已付款", "已驳回"] as const

// reim.fee_type —— reim_reimbursement.fee_type SMALLINT (1 项目 2 非项目 3 研发; 0 号位占位不用)
export const REIM_FEE_TYPES = {
  proj: "项目费用",
  nonProj: "非项目费用",
  rd: "研发项目",
} as const
export const REIM_FEE_TYPES_LIST = ["项目费用", "非项目费用", "研发项目"] as const

// asset.state —— 不落列 —— 由 asset_log 最后一条状态日志现算 (AssetMapping.statusOf)
export const ASSET_STATES = {
  idle: "闲置",
  inUse: "在用",
  repair: "维修中",
  scrapped: "已报废",
  lost: "已丢失",
} as const
export const ASSET_STATES_LIST = ["闲置", "在用", "维修中", "已报废", "已丢失"] as const

// asset.kind —— asset_log.kind SMALLINT (1~8; 资产状态子动作族, 状态机见 AssetKindEnum)
export const ASSET_KINDS = {
  issue: "领用",
  return: "归还",
  transfer: "调拨",
  repair: "送修",
  fixed: "修复",
  scrap: "报废",
  lost: "丢失",
  check: "盘点",
} as const
export const ASSET_KINDS_LIST = ["领用", "归还", "调拨", "送修", "修复", "报废", "丢失", "盘点"] as const

// asset.holder —— 不落列 —— asset_log.who 哨兵文本 (在库 = 空持有人的显示/导入值; 公共 = 公共设备哨兵, 与人名同存同流转, 读面按人查看排除)
export const ASSET_HOLDERS = {
  inStock: "在库",
  public: "公共",
} as const
export const ASSET_HOLDERS_LIST = ["在库", "公共"] as const

// ar.state —— fin_receivable.status SMALLINT (V16 列注释 0~2)
export const AR_STATES = {
  pending: "整理中",
  entered: "已录入",
  paid: "已回款",
} as const
export const AR_STATES_LIST = ["整理中", "已录入", "已回款"] as const

// ar.dun_way —— fin_ar_dunning.method SMALLINT (V16 列注释 1 电话 2 邮件 3 企微 4 上门)
export const AR_DUN_WAYS: string[] = ["电话", "邮件", "企业微信", "上门"]

// invoice.pay_state —— fin_invoice.pay_state SMALLINT (V16 列注释 0 未收款 1 已收款 2 红冲)
export const PAY_STATES = {
  unpaid: "未收款",
  paid: "已收款",
  reversed: "红冲",
} as const
export const PAY_STATES_LIST = ["未收款", "已收款", "红冲"] as const

// invoice.deduct —— fin_invoice.deduct_type SMALLINT (V16 列注释 1~3)
export const INV_DEDUCTS = {
  full: "全额抵扣",
  none: "不抵扣",
  pending: "待认证",
} as const
export const INV_DEDUCTS_LIST = ["全额抵扣", "不抵扣", "待认证"] as const

// invoice.dir —— fin_invoice.direction SMALLINT (V16 列注释 1 销项 2 进项)
export const INVOICE_DIRS = {
  out: "销项",
  in: "进项",
} as const
export const INVOICE_DIRS_LIST = ["销项", "进项"] as const

// bank.recon_state —— bank_pull_batch.state SMALLINT (V19: 0/1/2) + 流水核销态读侧现算
export const RECON_STATES = {
  pending: "待确认",
  landed: "已落表",
  toWrite: "待核销",
  written: "已核销",
  dropped: "已剔除",
} as const
export const RECON_STATES_LIST = ["待确认", "已落表", "待核销", "已核销", "已剔除"] as const

// flow.instance_state —— flow_instance.status SMALLINT (V14: 0 审批中 1 已通过 2 已驳回 3 已撤回)
export const FLOW_STATES = {
  running: "审批中",
  passed: "已通过",
  rejected: "已驳回",
  withdrawn: "已撤回",
} as const
export const FLOW_STATES_LIST = ["审批中", "已通过", "已驳回", "已撤回"] as const

// demand.state —— demand_main.status SMALLINT (V273 列注释 0~5)
export const DEMAND_STATES = {
  pending: "待受理",
  processing: "处理中",
  waitingAccept: "待验收",
  done: "已完成",
  rejected: "已驳回",
  cancelled: "已取消",
} as const
export const DEMAND_STATES_LIST = ["待受理", "处理中", "待验收", "已完成", "已驳回", "已取消"] as const

// reconcile.check_state —— recon_invoice_diff.check_state VARCHAR —— 库值即词面本身
export const RECON_CHECK_STATES = {
  pendingLink: "待关联结算",
  matched: "一致",
  toConfirm: "待确认",
  confirmed: "已确认",
} as const
export const RECON_CHECK_STATES_LIST = ["待关联结算", "一致", "待确认", "已确认"] as const

// reconcile.progress_state —— recon_invoice_diff.progress_state VARCHAR —— 库值即词面本身 (初次相符空=不创建差异事项)
export const RECON_PROGRESS_STATES = {
  todo: "待办",
  pending: "待处理",
  inProgress: "处理中",
  confirmed: "已确认",
  resolved: "已解决",
} as const
export const RECON_PROGRESS_STATES_LIST = ["待办", "待处理", "处理中", "已确认", "已解决"] as const

// reconcile.settlement_state —— 读侧现算: 归属月是否有客户结算期 (SettleReconcileConstants SETTLED/UNSETTLED)
export const RECONCILE_SETTLEMENT_STATES = {
  settled: "已结算",
  unsettled: "未结算",
} as const
export const RECONCILE_SETTLEMENT_STATES_LIST = ["已结算", "未结算"] as const

// reconcile.verify_state —— 读侧现算: 历史快照/存量回款/存量结算单缺失项标注 (SettleReconcileConstants VERIFIED/PENDING_VERIFY)
export const RECONCILE_VERIFY_STATES = {
  verified: "已核实",
  pending: "待核实",
} as const
export const RECONCILE_VERIFY_STATES_LIST = ["已核实", "待核实"] as const

// reconcile.exception_kind —— 读侧现算: 对账异常中心行类型 (ReconcileExceptionConstants KIND_TODO/KIND_EXCEPTION)
export const RECON_EXCEPTION_KINDS = {
  todo: "待办",
  exception: "异常",
} as const
export const RECON_EXCEPTION_KINDS_LIST = ["待办", "异常"] as const

// reconcile.exception_category —— 读侧现算: 对账异常中心分类 (ReconcileExceptionConstants CAT_*)
export const RECON_EXCEPTION_CATEGORIES = {
  invoicePendingLink: "先开票待关联结算",
  settleUninvoiced: "客户已结算未开票",
  invoiceDiff: "逐票结算开票差异",
  receiptDiff: "回款金额差异",
  invoiceUnpaid: "已开票未回款",
  invoiceOverdue: "已开票未回款（逾期）",
  applyUnbilled: "供应商已结算未成单",
  billUnpaid: "结算单未付清",
  cumulativeOverspend: "累计超支",
} as const
export const RECON_EXCEPTION_CATEGORIES_LIST = ["先开票待关联结算", "客户已结算未开票", "逐票结算开票差异", "回款金额差异", "已开票未回款", "已开票未回款（逾期）", "供应商已结算未成单", "结算单未付清", "累计超支"] as const

// inquiry.status —— inquiry_quote.status SMALLINT (V383 列注释 0~2)
export const INQUIRY_STATES = {
  open: "跟进中",
  won: "已成交",
  lost: "未成交",
} as const
export const INQUIRY_STATES_LIST = ["跟进中", "已成交", "未成交"] as const

// expense.kind —— fin_expense.kind VARCHAR (project 项目专项费用 / pending 待归属费用 / public 公司公共费用)
export const EXPENSE_KINDS = {
  project: "项目专项费用",
  pending: "待归属费用",
  public: "公司公共费用",
} as const
export const EXPENSE_KINDS_LIST = ["项目专项费用", "待归属费用", "公司公共费用"] as const

// project.accounting_state —— 派生值 (prj_project.status + 已确认收支/人工确认项; 不落库为独立列)
export const ACCOUNTING_STATES = {
  running: "执行中",
  pending: "待核算完成",
  completed: "核算完成",
} as const
export const ACCOUNTING_STATES_LIST = ["执行中", "待核算完成", "核算完成"] as const
