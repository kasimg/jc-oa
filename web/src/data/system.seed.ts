// 系统配置域留在 src 的常量本 = 三本「目录」，不是业务演示值：
// ① 字典 18 行 (code / 中文名 / UI 顺序) —— 后端 /dictTypes 只回运行时新建的类型，
//    缺这本目录字典页就没有行名与顺序 (依据 server DictTypeView 注释「前端 DICT_ROWS 常量只持有 seed 18 本」)；
// ② 9 条固定流程节点表 —— 与代码实现一一对应的审批链说明，流程审批页「固定流程」面板与审批记录「流程」筛选的数据源
//    （原第 10 条「供应商合同」2026-11-07 撤: 流程从未落过单据, 合同台账随假入口清账整域下线）；
// ③ 12 张消息模板默认文案与变量契约 —— mock 轨模板页数据源 (真轨走 GET /msg/templates，后端自带全套；
//    原第 13 张「结算催促」2026-11-07 退役 —— 催办真发站内信, 正文单源在后端 settle_urge 模板)。
// 三本目录该不该由后台出，记在 S5/S6 那一刀；在此之前它们照旧留 src。
// 字典 values 列是抓包快照：真轨 applyDict 整列覆写，显示的是后台值，初值只在换水完成前可见。
// 其余 8 块演示行 (付款主体/渠道/标签值/流转记录/在途待办/打款公司/模板自定义档/备份清单)
// 已于 2026-10-21 清出到 web/tests/fixtures/system-demo.seed.ts，对应数组出厂恒空。
import type { DictRow, FlowDef, MsgTplDef } from './system'
// MSG_TPLS 引分类词表键 (seed → biz 值合法, biz/messages 刻意不引 data 无环)
import { MSG_KINDS } from '@/biz/messages'

/** 原站默认顺序 (第 1 页 10 条 → 第 2 页 8 条; 「付款主体」不入列表=DICT_ELSEWHERE · F116) */
export const DICT_ROWS_SEED: DictRow[] = [
  { name: "标签分类", code: "tagCat", values: ["项目标签"] },
  { name: "标注数据类型", code: "dataType", values: ["短视频分类", "关键帧抽取", "商品图像框选", "文本情感", "点云 3D 框", "语音转写"] },
  { name: "成本二级维度", code: "costL2", values: ["人工成本", "项目成本", "管理成本", "—"] },
  { name: "成本一级维度", code: "costL1", values: ["生产成本", "财务成本", "税费成本"] },
  { name: "打款备注", code: "payNote", values: ["费用报销", "差旅费报销", "技术服务费", "工资", "服务费"] },
  { name: "抵扣方式", code: "deduct", values: ["全额抵扣", "不抵扣", "待认证"] },
  { name: "发票类型", code: "invType", values: ["专票", "普票"] },
  { name: "付款周期", code: "payWay", values: ["月中（15日）全付", "月末全付", "月中月末各半"], keys: ["MONTHLY_MID", "MONTHLY_END", "HALF_HALF"] },
  { name: "计价单位", code: "unit", values: ["条", "张", "帧", "分钟", "小时", "手"] },
  { name: "税率档位", code: "taxRate", values: ["13%", "9%", "6%", "3%", "1%"] },
  { name: "通用状态", code: "status", values: ["启用", "停用"] },
  { name: "团队分类", code: "teamCat", values: ["标注团队", "采集团队", "技术外包", "咨询", "采集+标注团队"] },
  // kbfileCat 行必须有: applyDict 回灌只覆写种子已有行, 缺行则后端 DICT 键被丢弃
  // (2026-10-20 实测: V70 配库后下拉仍空即此因); 六项与 V70 migration 初始集同源
  { name: "公司资料类目", code: "kbfileCat", values: ["制度定稿", "表单模板", "合同模板", "VI 源文件", "扫描件", "其他"] },
  { name: "团队类型", code: "teamType", values: ["企业", "个人"] },
  { name: "行业", code: "industry", values: ["短视频", "电商", "游戏", "自动驾驶", "金融", "教育"] },
  { name: "验收环节", code: "acceptStage", values: ["数据采集", "数据清洗", "标注", "质检", "返修", "验收"] },
  { name: "银行列表", code: "bankList", values: ["工商银行", "建设银行", "江苏银行", "浦发银行", "招商银行", "农商银行", "中国银行", "交通银行", "农业银行", "邮储银行", "中信银行", "兴业银行", "民生银行", "光大银行", "平安银行", "华夏银行", "广发银行", "浙商银行", "渤海银行", "恒丰银行"] },
  { name: "账户类型", code: "acctKind", values: ["普通账户", "还款账户"] },
  { name: "证件类型", code: "idType", values: ["身份证", "护照", "港澳通行证"] },
  // CT3/CT5/AS3: 资产两本 keyed 字典 (V41 seed 同值; keys=英文标识; W1 起 ids=行主键锚点,
  // mock 手写 9001 段稳定假 id —— 真轨 id 由后端 identity 出, 环境间漂移, 不进任何代码/种子常量语义)
  // assetCat 11 类与 V76 全量替换同值; 英文标识整体留空 (发号链已删, 真轨 dict_code=NULL)
  // assetOrg 字典后端 V306 已退役 (使用部门改引组织树部门, 资产域吃 deptRows/ORG_DEPT_TREE);
  // mock 轨保留此行仅作通用 keyed 字典测试夹具 (资产域不再消费), 真轨无此字典
  { name: "使用部门", code: "assetOrg", values: ["总公司"], keys: ["ZGS"], ids: ["9001"] },
  {
    name: "资产类别",
    code: "assetCat",
    values: ["笔记本电脑", "台式机", "显示器", "电脑配件", "服务器/存储/路由器", "手机/充电宝", "办公家具", "办公电器", "健身器材", "线缆", "其他"],
    ids: ["9002", "9003", "9004", "9005", "9006", "9007", "9008", "9009", "9010", "9011", "9012"],
  },
]

/** 10 条系统固定流程 — 节点表与代码实现一一对应 (SRC components/flow/FixedFlows.vue:23) */
export const SYS_FLOWS_SEED: FlowDef[] = [
  { name: "结算申请", nodes: [
    { n: "PM 提交", role: "项目负责人", act: "提交" },
    { n: "商务审批", role: "项目的商务负责人", act: "通过 / 回退" },
    { n: "供应商确认", role: "供应商", act: "确认 / 回退" },
    { n: "总经办审批", role: "总经办", act: "通过 / 回退" },
    { n: "财务审批", role: "财务", act: "通过 / 回退" },
  ] },
  { name: "结算单", nodes: [
    { n: "供应商发起", role: "供应商", act: "勾选已审批通过的申请发起" },
    { n: "财务审批", role: "财务", act: "通过（绑定收款账户）/ 退回" },
    { n: "供应商上传材料", role: "供应商", act: "上传盖章件与发票（PDF）" },
    { n: "财务确认", role: "财务", act: "确认 / 驳回" },
    { n: "付款", role: "财务", act: "网银付款 + 流水回写" },
  ] },
  { name: "报销", nodes: [
    { n: "报销人发起", role: "员工", act: "提交（必须上传发票）" },
    { n: "财务审批", role: "财务", act: "通过（定用途 + 打款备注）/ 驳回" },
    { n: "总经办审批", role: "总经办", act: "通过（生成付款待办）/ 驳回" },
    { n: "付款", role: "财务", act: "线下付款 + 流水匹配" },
  ] },
  { name: "请假", nodes: [
    { n: "员工提交", role: "员工", act: "提交" },
    { n: "人事审批", role: "人事", act: "通过（写回假勤明细）/ 驳回" },
  ] },
  { name: "考勤月报", nodes: [
    { n: "人事发起", role: "人事", act: "提交财务" },
    { n: "财务审批", role: "财务", act: "通过（月报锁定落档）/ 驳回" },
  ] },
  { name: "工资条", nodes: [
    { n: "财务批量发送", role: "财务", act: "按月发起 N 个实例" },
    { n: "员工确认", role: "员工", act: "确认 / 驳回（备注必填）" },
  ] },
  { name: "非研发时间", nodes: [
    { n: "研发组长发起", role: "项目负责人", act: "提交（多选人员 + 起止时间）" },
    { n: "项目总监审批", role: "项目总监", act: "通过（扣减研发工时）/ 驳回" },
  ] },
  { name: "项目交接", nodes: [
    { n: "PM 发起", role: "项目负责人", act: "指定新 PM" },
    { n: "商务确认", role: "商务", act: "通过 / 驳回" },
  ] },
  { name: "供应商变更", nodes: [
    { n: "供应商发起", role: "供应商", act: "提交变更 / 标签申请" },
    { n: "商务确认", role: "商务", act: "通过（覆盖主档）/ 驳回" },
  ] },
]

export const MSG_TPLS_SEED: MsgTplDef[] = [
  { k: 'approval.todo', name: '审批待办', type: MSG_KINDS.settle, vars: ['单号', '项目', '供应商', '结算周期', '付款月份', '金额', '审批角色'], title: '结算申请待{审批角色}审批', body: '{单号}（{项目} · {供应商}）待{审批角色}审批，结算周期 {结算周期}，金额 {金额} 元。' },
  { k: 'supplier.confirm', name: '供应商确认待办', type: MSG_KINDS.settle, vars: ['单号', '项目', '供应商', '结算周期', '付款月份', '金额'], title: '结算申请待你确认', body: '{单号}（{项目}）待你确认，结算周期 {结算周期}，金额 {金额} 元。' },
  { k: 'apply.reject', name: '结算申请回退', type: MSG_KINDS.settle, vars: ['单号', '项目', '供应商', '意见', '回退人'], title: '结算申请被回退', body: '{单号} 被{回退人}回退：{意见}' },
  { k: 'bill.reject', name: '结算单驳回', type: MSG_KINDS.settle, vars: ['结算单号', '供应商', '付款月份', '金额', '意见'], title: '结算单材料被驳回', body: '{结算单号} 材料被驳回：{意见}。请重新上传盖章件与发票后再次提交确认。' },
  // 0924-01：原「生成许可通知」（财务先发起、供应商再生成）随那一步一起下线，换成财务审批通过的通知
  { k: 'bill.approved', name: '结算单审批通过', type: MSG_KINDS.settle, vars: ['结算单号', '供应商', '付款月份', '金额'], title: '结算单已审批，请上传材料', body: '{结算单号}（付款月份 {付款月份}，{金额} 元）财务已审批，请下载结算单盖章后连同发票（PDF）上传确认。' },
  { k: 'pay.success', name: '结算单付款成功', type: MSG_KINDS.settle, vars: ['结算单号', '供应商', '打款公司', '付款月份', '金额', '收款账户'], title: '结算单付款成功', body: '{结算单号} 已付款成功，金额 {金额} 元，付款月份 {付款月份}，打款公司 {打款公司}。' },
  { k: 'pay.failed', name: '结算单支付失败', type: MSG_KINDS.settle, vars: ['结算单号', '供应商', '金额', '说明'], title: '结算单支付失败', body: '{结算单号} 支付失败（金额 {金额} 元）：{说明}。财务会重新发起付款。' },
  { k: 'ar.overdue', name: '超期催收', type: MSG_KINDS.dun, vars: ['单号', '客户', '金额', '超期天数', '催收次数'], title: '应收超期提醒', body: '{单号} 已超期 {超期天数} 天，金额 {金额} 元，已催收 {催收次数} 次。' },
  { k: 'proj.urge', name: '项目催办', type: MSG_KINDS.urge, vars: ['项目', '供应商', '发起人', '事项', '期望完成时间'], title: '项目催办：{项目}', body: '{发起人} 就 {项目} 向你发起催办：{事项}。期望完成时间：{期望完成时间}。' },
  { k: 'material.expire', name: '材料到期提醒', type: MSG_KINDS.urge, vars: ['供应商', '材料', '到期日', '剩余天数'], title: '材料即将到期：{材料}', body: '{供应商} 的{材料}将于 {到期日} 到期，还有 {剩余天数} 天。过期将停止登录系统，请及时续期。' },
  { k: 'contract.expire', name: '合同到期提醒', type: MSG_KINDS.urge, vars: ['供应商', '合同号', '到期日', '剩余天数'], title: '合同即将到期', body: '{供应商} 的合同 {合同号} 将于 {到期日} 到期，还有 {剩余天数} 天，请及时续签。' },
  { k: 'notice', name: '公告群发', type: MSG_KINDS.announce, vars: ['标题', '正文', '发布人', '受众'], title: '{标题}', body: '{正文}' },
]
