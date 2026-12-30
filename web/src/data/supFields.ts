// 供应商域·字段词表 (刀D2 自 data/suppliers.ts 拆出, 纯搬移零行为变化)
// 覆盖: 字段字典 (原 supplier/index.vue 兜底原站 diff 暴露内部字段名的缺陷; diff 与落值由数据层接管, 视图只管渲染) +
//   抽屉字段行元数据 (SRC biz/supplierEdit.js SUP_FORM 逐字) 与团队类型显隐。
// 纯词表叶 (只 type-only 回指 Supplier 行形状), 台账住 supStore, 附件分区住 supFiles。
import type { Supplier, SupplierAgreement } from './suppliers'

/** 协议编号与签署日期是否齐全（新增/选用/默认判定单源） */
export function isAgreementComplete(a: Pick<SupplierAgreement, 'agreementNo' | 'signedOn'>): boolean {
  return !!a.agreementNo.trim() && !!a.signedOn
}

// —— 字段字典 (原 supplier/index.vue 兜底原站 diff 暴露内部字段名的缺陷; diff 与落值由数据层接管, 视图只管渲染) ——
export const BOOL_KEYS = new Set(['overseas', 'special', 'agreement'])
export const NUM_KEYS = new Set(['capital', 'lastRevenue', 'people'])
/** 日期控件键 (乙1): 抽屉里渲染 <input type="date">，值口径 YYYY-MM-DD；存量 "—" 回显为空、不碰不改 */
export const DATE_KEYS = new Set(['foundedAt', 'firstCoop', 'licenseExp', 'legalIdExp', 'idExp', 'creditExp', 'agreementSignedOn'])
export const FIELD_LABELS: Record<string, string> = {
  name: '供应商名称',
  status: '状态',
  type: '团队类型',
  cat: '团队分类',
  overseas: '境外团队',
  legal: '法人姓名',
  regAddr: '注册地址',
  addrDetail: '详细地址',
  capital: '注册资金（万）',
  foundedAt: '成立时间',
  firstCoop: '首次合作时间',
  lastRevenue: '上年度营收',
  revShare: '近一年合作收入占比',
  people: '人数',
  usci: '统一社会信用代码',
  licenseExp: '营业执照有效期',
  special: '是否可开专票',
  taxRate: '开票税点',
  agreement: '是否签署合作协议',
  credit: '纳税信用级别',
  agreementNo: '框架协议号',
  agreementSignedOn: '框架协议签署日期',
  legalIdNo: '法人证件号码',
  legalIdExp: '法人证件有效期',
  idType: '法人证件类型',
  idNo: '法人证件号码',
  idExp: '法人证件有效期',
  creditExp: '信用报告到期日',
  tags: '能力标签',
  contacts: '联系人',
  accounts: '收款账户',
  // 附件组的中文名与后端 SupplierDiffService / SRC biz/supplier.js supFieldLabel 逐字一致:
  // 变更单在两条轨上渲染同一个字符串 (fieldLabel 优先取本表, 视图不自己拼)。
  // legalIdFiles 历史键不在此表 —— 存量变更单后端行自带 label, 展示走 fieldLabel fallback
  bases: '基地展示（附件）',
  licenseFiles: '营业执照（附件）',
  legalIdFrontFiles: '法人身份证正面（附件）',
  legalIdBackFiles: '法人身份证反面（附件）',
  creditFiles: '信用报告（附件）',
  taxFiles: '完税凭证（附件）',
  otherFiles: '其他证件（附件）',
}

export function fieldLabel(f: { k: string, label: string }): string {
  return FIELD_LABELS[f.k] ?? f.label
}

/** diff 值显示: 布尔转是/否, 其余字符串直出(不 Number 化, 规避精度丢失) */
export function dispVal(k: string, raw: string): string {
  if (BOOL_KEYS.has(k)) return raw === 'true' || raw === '是' ? '是' : '否'
  return raw
}

/**
 * 抽屉字段行元数据 (SRC biz/supplierEdit.js SUP_FORM 逐字)：`req` 决定红星、`hint` 决定字段下那行灰字、
 * `only` 决定它随团队类型出现还是消失 (fieldShown)。三样都参与校验而不只是长相 —— hint 里
 * 「一季度一续：到期不续期停用系统」「名称不能和已有供应商重复」是商务真拿来当验收口径的话。
 * `formOnly` = 只进抽屉不进只读页签 (SRC SupplierDetail.vue baseKv 没有「人数」这一行)。
 */
export interface SupFieldRow {
  k: keyof Supplier
  label: string
  req?: boolean
  only?: 'corp' | 'person'
  formOnly?: boolean
  /** 抽屉 label 的单位后缀 (乙2): 万元/%，只进抽屉渲染，不进 diff 与只读页签文案 */
  unit?: string
}

export const BASE_ROWS: SupFieldRow[] = [
  { k: 'name', label: '供应商名称', req: true },
  { k: 'type', label: '团队类型', req: true },
  { k: 'cat', label: '团队分类', req: true },
  { k: 'overseas', label: '境外团队', req: true },
  { k: 'legal', label: '法人姓名', req: true, only: 'corp' },
  { k: 'regAddr', label: '注册地址', req: true },
  { k: 'addrDetail', label: '详细地址', req: true },
  { k: 'capital', label: '注册资金', req: true, unit: '万元' },
  { k: 'foundedAt', label: '成立时间', req: true },
  { k: 'firstCoop', label: '首次合作时间' },
  { k: 'lastRevenue', label: '上年度营收', unit: '万元' },
  { k: 'revShare', label: '近一年合作收入占比', unit: '%' },
  { k: 'people', label: '人数', formOnly: true },
]
export const QUAL_ROWS: SupFieldRow[] = [
  { k: 'usci', label: '统一社会信用代码', req: true, only: 'corp' },
  { k: 'licenseExp', label: '营业执照有效期', req: true, only: 'corp' },
  { k: 'special', label: '是否可开专票', req: true },
  { k: 'taxRate', label: '开票税点', req: true },
  { k: 'agreement', label: '是否签署合作协议', req: true },
  { k: 'credit', label: '纳税信用级别' },
  { k: 'legalIdNo', label: '法人证件号码', req: true, only: 'corp' },
  { k: 'legalIdExp', label: '法人证件有效期', only: 'corp' },
  { k: 'idType', label: '法人证件类型', req: true },
  { k: 'idNo', label: '法人证件号码', req: true, only: 'person' },
  { k: 'idExp', label: '法人证件有效期', req: true, only: 'person' },
  { k: 'creditExp', label: '信用报告到期日', req: true },
]

/** 抽屉 / 上送 / 校验共用的全量标量行 (顺序 = 后端 SupplierDiffService.SCALARS) */
export const FORM_ROWS: SupFieldRow[] = [...BASE_ROWS, ...QUAL_ROWS]
/** 只读页签的行 (formOnly 项不进「基础信息 / 资质 · 税务」两卡) */
export const BASE_KV_ROWS: SupFieldRow[] = BASE_ROWS.filter((r) => !r.formOnly)
export const QUAL_KV_ROWS: SupFieldRow[] = QUAL_ROWS.filter((r) => !r.formOnly)

/**
 * 字段随团队类型显隐 (SRC biz/supplierEdit.js fieldShown 逐字)：个人类型没有法人与营业执照，
 * 那几项不该要求他填。2026-10-30 并轨后企业档只剩法人四件套 (legal/idType/legalIdNo/legalIdExp)，
 * 「法人证件号码/有效期」的个人版 (idNo/idExp) 只在个人类型露出 —— 企业档那一列是法人证件号的镜像，
 * 让商务在抽屉里改它就等于有第二个真相。
 */
export function fieldShown(f: SupFieldRow, type: string): boolean {
  return !f.only || (f.only === 'corp' ? type === '企业' : type !== '企业')
}

/** 某团队类型下真正出现在抽屉里、也真正上送的标量行 (隐藏字段不上送：后端把显式空串当「清空」) */
export function formRowsOf(type: string): SupFieldRow[] {
  return FORM_ROWS.filter((r) => fieldShown(r, type))
}
