// 供应商详情页 11 栏目定义、第二竖栏配置与只读子表列定义（保持与 PageTabs TABS 同源）
import type { RailSubTab } from '@/layouts/railLayout'
import type { OaCol } from '@/components/OaTable.vue'
import type { SupplierAccount, SupplierContact, SupplierLog } from '@/data/suppliers'
import type { SupMatKey } from '@/biz/supplier'

export const SUPPLIER_DETAIL_TABS = [
  { key: 'base', label: '概览', shortLabel: '概览' },
  { key: 'materials', label: '材料有效期', shortLabel: '材料' },
  { key: 'change', label: '信息变更', shortLabel: '变更' },
  { key: 'contacts', label: '联系人', shortLabel: '联系人' },
  { key: 'accounts', label: '收款账户', shortLabel: '账户' },
  { key: 'files', label: '资质附件', shortLabel: '附件' },
  { key: 'settle', label: '承接与结算', shortLabel: '结算' },
  { key: 'projlogs', label: '项目参与记录', shortLabel: '项目' },
  { key: 'tags', label: '能力标签', shortLabel: '标签' },
  { key: 'taxfiles', label: '完税凭证', shortLabel: '完税' },
  { key: 'changelogs', label: '变更日志', shortLabel: '日志' },
] as const

export type SupplierDetailTabKey = typeof SUPPLIER_DETAIL_TABS[number]['key']

export function buildSupplierDetailSubTabs(pendingCount: number): RailSubTab[] {
  return SUPPLIER_DETAIL_TABS.map((t) => ({
    name: t.key,
    title: t.key === 'change' && pendingCount > 0 ? `${t.label}（${pendingCount}）` : t.label,
    shortLabel: t.shortLabel,
  }))
}

export interface MatRowView {
  mat: string
  exp: string
  left: number | null
  src: string
  badge: { cls: string; text: string }
}

export const SUPPLIER_MAT_SRC: Record<SupMatKey, string> = {
  credit: '上传日 + 3 个月（可改）',
  license: '主档营业执照有效期',
  legalId: '主档法人证件有效期',
}

export function buildMatCols(remindLeadDays: number): OaCol<MatRowView>[] {
  return [
    { key: 'mat', title: '材料', strong: true, filterType: 'enum' },
    { key: 'exp', title: '到期日', num: true, filterType: 'date', filterValue: (r) => r.exp || '', sortValue: (r) => r.exp || '', text: (r) => r.exp || '—' },
    { key: 'left', title: '剩余天数', num: true, filterType: 'num', filterValue: (r) => r.left, sortValue: (r) => r.left, text: (r) => String(r.left ?? '—') },
    { key: 'lead', title: '提醒提前量', filterType: 'enum', text: () => `${remindLeadDays} 天` },
    { key: 'badge', title: '状态', filterType: 'enum', filterValue: (r) => r.badge.text, text: (r) => r.badge.text },
    { key: 'src', title: '到期时间来源', filterType: 'enum' },
  ]
}

export function buildContactCols(contactAccount: (name: string) => string): OaCol<SupplierContact>[] {
  return [
    { key: 'name', title: '姓名', strong: true, filterType: 'text' },
    { key: 'title', title: '职务', filterType: 'enum', filterValue: (c) => c.title || '', text: (c) => c.title || '—' },
    { key: 'phone', title: '手机号 / 登录账号', num: true, filterType: 'text', filterValue: (c) => c.phone || '', text: (c) => c.phone || '—' },
    { key: 'email', title: '邮箱', filterType: 'text', filterValue: (c) => c.email || '', text: (c) => c.email || '—' },
    { key: 'role', title: '对接角色', strong: true, filterType: 'enum' },
    { key: 'acct', title: '系统账号', filterType: 'enum', filterValue: (c) => contactAccount(c.name) || '未开通', text: (c) => contactAccount(c.name) || '未开通' },
  ]
}

export const SUPPLIER_ACCT_COLS: OaCol<SupplierAccount>[] = [
  { key: 'bank', title: '收款银行', strong: true, filterType: 'enum' },
  { key: 'def', title: '默认', width: 'w-[76px]', filterType: 'enum', filterValue: (a) => (a.def ? '默认' : '备用'), text: (a) => (a.def ? '默认' : '备用') },
  { key: 'bankNo', title: '银行行号', num: true, filterType: 'text', filterValue: (a) => a.bankNo || '', text: (a) => a.bankNo || '—' },
  { key: 'acct', title: '收款人账号', num: true, filterType: 'text' },
  { key: 'holder', title: '开户名', filterType: 'enum' },
  { key: 'remark', title: '备注/用途', filterType: 'text', filterValue: (a) => a.remark || '', text: (a) => a.remark || '—' },
  { key: 'boundBills', title: '占用结算单', filterType: 'text', filterValue: (a) => (a.boundBills ?? []).join('、'), text: (a) => ((a.boundBills ?? []).length ? a.boundBills!.join('、') : '—') },
]

export function buildLogCols(isSupplier: boolean): OaCol<SupplierLog>[] {
  return [
    { key: 'field', title: '字段', type: 'badge', filterType: 'enum', tone: () => 'plain' },
    { key: 'from', title: '原值', filterType: 'text', filterValue: (l) => l.from || '', text: (l) => l.from || '—' },
    { key: 'to', title: '新值', filterType: 'text', filterValue: (l) => l.to || '', text: (l) => l.to || '—' },
    { key: 'at', title: '时间', num: true, filterType: 'date', filterValue: (l) => l.at || '', sortValue: (l) => l.at || '' },
    { key: 'who', title: '操作人', filterType: 'enum', filterValue: (l) => (isSupplier && l.who ? '我方' : l.who) || '', text: (l) => (isSupplier && l.who ? '我方' : l.who) },
  ]
}
