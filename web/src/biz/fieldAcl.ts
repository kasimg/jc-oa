// 字段权限登记簿展示文案 (FA5 走查反馈) — 纯展示映射, 零判定逻辑: 不建 schema 显隐层,
// 字段显隐完全由响应形状承载 (红线原文); 缺键由消费方回退英文标识, 不白屏
// 叫法对齐业务页现役列名, 不发明新词: mid/end 照结算页「拆批(月中/月末)」,
// capital/lastRevenue/revShare 照供应商档案表单「注册资金/上年度营收/近一年合作收入占比」

/** readKey → 登记簿中文名 (permission-policy.json fieldAcl 13 键; B5 起 custMap 入登记簿) */
export const READ_KEY_LABELS: Record<string, string> = {
  bankAccounts: '银行账户',
  bankFlows: '银行流水',
  contracts: '合同',
  costs: '成本',
  custMap: '客户名称映射',
  customers: '客户',
  invoices: '发票',
  projects: '项目',
  receivables: '应收',
  assetItems: '资产台账',
  reimbursements: '报销',
  settleApplies: '结算申请',
  settleBills: '结算单',
  suppliers: '供应商',
}

/** field → 中文名 (跨 readKey 同名同义, 故单级映射; 21 键) */
export const FIELD_LABELS: Record<string, string> = {
  balance: '余额',
  amount: '金额',
  ar: '应收',
  ap: '应付',
  name: '名称',
  short: '简称',
  tax: '税额',
  price: '单价',
  bonus: '奖金',
  mid: '月中批',
  end: '月末批',
  capital: '注册资金',
  lastRevenue: '上年度营收',
  revShare: '近一年合作收入占比',
  note: '备注', // B2 客户域新挂格 (customers.note VISIBLE)
  invoices: '开票信息', // B2 客户域新挂格 (customers.invoices VISIBLE, 含银行账号/税号)
  customerName: '客户全称', // B3 项目域新挂格 (projects.customerName, 登记默认 HIDE)
  customerShort: '客户简称', // B3 项目域新挂格 (projects.customerShort, 登记默认 VISIBLE)
  supplierName: '供应商名称', // B6 结算域新挂格 (settleApplies/settleBills.supplierName, 登记默认 VISIBLE)
  projName: '项目归属', // B7a 财务域新挂格 (bankFlows.projName, 登记默认 VISIBLE)
  projectName: '使用项目', // B8a 资产域新挂格 (assetItems.projectName, 登记默认 VISIBLE)
}
