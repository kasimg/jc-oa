// 供应商演示种子守卫 (2026-11-27 供应商门户「打开就报错」刀):
// ① 两份种子的「启用」档必须按提交保存同一套规则全绿 (mobile 11 位 / USCC 18 位 / 国标校验位 /
//    账户行号 12 位与账号 9~25 位 / 联系人 ≥2 且恰一主对接)，哨兵值（星号）一律红；
// ② 双源同值：mock JSON (web/src/data/suppliers.seed.json) 与真轨 SQL (server/db/seed/supplier.sql)
//    按档名对齐，手机/信用代码/证件号/联系人/账户逐值一致 —— 只改一份 = 两个环境两种病；
// ③ 「待供应商完善」空壳不受必填约束 (只吃星号扫描)，新建/邀约流程本身有前后端双闸。
// 判据单源 = @/biz/validators (前端字段级提示与后端 SupplierFormatGuard 同口径)，本文件不另写正则。
// @vitest-environment node
import { readFileSync } from 'node:fs'
import { join } from 'node:path'
import { describe, expect, it, vi } from 'vitest'

vi.hoisted(() => vi.stubEnv('VITE_API_DOMAINS', 'mock'))
import { SUPPLIERS, draftFromSupplier, type Supplier } from '@/data/suppliers'
import { draftErrs } from '@/data/supChecks'
import { SUPPLIER_STATES } from '@/biz/state-texts.gen'
import { isAcctNo, isBankNo, isEmail, isIdCard18, isPhone, isUscc } from '@/biz/validators'

const read = (p: string): string => readFileSync(join(process.cwd(), p), 'utf8')
const seedJson = read('src/data/suppliers.seed.json')
const seedSql = read('../server/db/seed/supplier.sql')

/** 一张 INSERT 的列名与行 (行 = 顶层逗号切开的字面量, 解析只服务本守卫的三张表) */
interface SqlRows { cols: string[], rows: string[][] }

function insertRows(text: string, table: string): SqlRows {
  const head = new RegExp(`INSERT INTO ${table}\\s*\\(([^)]*)\\)[\\s\\S]*?VALUES`).exec(text)
  if (!head?.[1]) throw new Error(`种子缺 INSERT INTO ${table}`)
  const body = text.slice(head.index + head[0].length)
  const end = body.indexOf(';')
  if (end < 0) throw new Error(`${table} 的 INSERT 缺结尾分号`)
  return { cols: head[1].split(',').map((c) => c.trim()), rows: splitTuples(body.slice(0, end)) }
}

/** VALUES 区切成逐行 (括号深度与单引号内逗号不切) */
function splitTuples(text: string): string[][] {
  const out: string[][] = []
  let depth = 0
  let inQuote = false
  let start = -1
  for (let i = 0; i < text.length; i++) {
    const ch = text[i] ?? ''
    if (inQuote) {
      if (ch === "'") {
        if (text[i + 1] === "'") i++
        else inQuote = false
      }
      continue
    }
    if (ch === "'") inQuote = true
    else if (ch === '(') {
      if (depth === 0) start = i
      depth++
    } else if (ch === ')') {
      depth--
      if (depth === 0 && start >= 0) {
        out.push(splitTop(text.slice(start + 1, i)))
        start = -1
      }
    }
  }
  return out
}

/** 一行内顶层逗号切列 (嵌套 (SELECT …) 与单引号串不切) */
function splitTop(body: string): string[] {
  const out: string[] = []
  let depth = 0
  let inQuote = false
  let cur = ''
  for (let i = 0; i < body.length; i++) {
    const ch = body[i] ?? ''
    if (inQuote) {
      cur += ch
      if (ch === "'") {
        if (body[i + 1] === "'") cur += body[++i] ?? ''
        else inQuote = false
      }
      continue
    }
    if (ch === "'") {
      inQuote = true
      cur += ch
    } else if (ch === '(') {
      depth++
      cur += ch
    } else if (ch === ')') {
      depth--
      cur += ch
    } else if (ch === ',' && depth === 0) {
      out.push(cur.trim())
      cur = ''
    } else cur += ch
  }
  if (cur.trim()) out.push(cur.trim())
  return out
}

/** SQL 字面量 → 比较用串: 引号串脱引号 ('' 还原), NULL → '', TRUE/FALSE → true/false */
function literal(raw: string | undefined): string {
  if (raw == null || raw === 'NULL') return ''
  const quoted = /^'([\s\S]*)'(?:::[\w ]+)?$/.exec(raw)
  if (quoted?.[1] !== undefined) return quoted[1].replaceAll("''", "'")
  if (raw === 'TRUE') return 'true'
  if (raw === 'FALSE') return 'false'
  return raw
}

function cell(rows: SqlRows, row: string[], col: string): string {
  const i = rows.cols.indexOf(col)
  if (i < 0) throw new Error(`INSERT 缺列 ${col}`)
  return literal(row[i])
}

const supplierRows = insertRows(seedSql, 'sup_supplier')
const sqlSuppliers = supplierRows.rows.map((r) => ({
  id: cell(supplierRows, r, 'id'),
  name: cell(supplierRows, r, 'name'),
  status: cell(supplierRows, r, 'status'),
  teamType: cell(supplierRows, r, 'team_type'),
  usci: cell(supplierRows, r, 'credit_code'),
  idType: cell(supplierRows, r, 'person_id_type'),
  legalIdNo: cell(supplierRows, r, 'id_card_no'),
  idNo: cell(supplierRows, r, 'person_id_no'),
}))
const enabledSql = sqlSuppliers.filter((s) => s.status === '0')

const contactRows = insertRows(seedSql, 'sup_contact')
const liveContacts = contactRows.rows
  .filter((r) => cell(contactRows, r, 'deleted') === 'false')
  .map((r) => ({
    supplierId: cell(contactRows, r, 'supplier_id'),
    name: cell(contactRows, r, 'name'),
    phone: cell(contactRows, r, 'phone'),
    email: cell(contactRows, r, 'email'),
    role: cell(contactRows, r, 'contact_role'),
    main: cell(contactRows, r, 'is_main') === 'true',
  }))

const accountRows = insertRows(seedSql, 'sup_bank_account')
const bankAccounts = accountRows.rows
  .filter((r) => cell(accountRows, r, 'deleted') === 'false')
  .map((r) => ({
    supplierId: cell(accountRows, r, 'supplier_id'),
    bank: cell(accountRows, r, 'bank_name'),
    bankNo: cell(accountRows, r, 'branch_no'),
    acct: cell(accountRows, r, 'account_no_enc'),
    holder: cell(accountRows, r, 'account_name'),
    def: cell(accountRows, r, 'is_default') === 'true',
  }))

/** 载体 extraAccounts (云标一条备用账户; 其余档无该键) */
interface ExtraAccount { bank?: string, bankNo?: string, acct?: string, holder?: string, def?: boolean | string }

const extRows = insertRows(seedSql, 'sys_field_data')
const extraAccounts = new Map<string, ExtraAccount[]>()
for (const r of extRows.rows) {
  if (cell(extRows, r, 'biz_object') !== 'supplier' || cell(extRows, r, 'deleted') !== 'false') continue
  const data = JSON.parse(cell(extRows, r, 'data')) as { extraAccounts?: ExtraAccount[] }
  extraAccounts.set(cell(extRows, r, 'biz_id'), data.extraAccounts ?? [])
}

const accountsOf = (supplierId: string): Array<Record<string, string | boolean>> => [
  ...bankAccounts.filter((a) => a.supplierId === supplierId)
    .map((a) => ({ bank: a.bank, bankNo: a.bankNo, acct: a.acct, holder: a.holder, def: a.def })),
  ...(extraAccounts.get(supplierId) ?? []).map((a) => ({
    bank: a.bank ?? '', bankNo: a.bankNo ?? '', acct: a.acct ?? '', holder: a.holder ?? '',
    def: a.def === true || a.def === 'true',
  })),
]

const mockOf = (name: string): Supplier | undefined => SUPPLIERS.find((s) => s.name === name)
const roleText = (role: string): string => ({ 1: '主对接人', 2: '备用对接人', 3: '普通联系人' } as Record<string, string>)[role] ?? ''
const byPhone = (a: { phone: string }, b: { phone: string }): number => a.phone.localeCompare(b.phone)

describe('种子守卫判据本身 (防空转)', () => {
  it('星号/短号/坏校验位在真实判据下为假', () => {
    expect(isPhone('138****6677')).toBe(false)
    expect(isPhone('546456546')).toBe(false)
    expect(isUscc('91510100MA6C****7T')).toBe(false)
    expect(isUscc('56456456546')).toBe(false)
    expect(isIdCard18('510124198203124528')).toBe(false)
    expect(isAcctNo('4402****9981')).toBe(false)
    expect(isBankNo('56456456')).toBe(false)
  })
})

describe('双源同值 (mock JSON ↔ 真轨 SQL)', () => {
  it('启用档逐值一致: 信用代码/证件/联系人/账户', () => {
    expect(enabledSql.length).toBe(7)
    for (const s of enabledSql) {
      const mock = mockOf(s.name)
      expect(mock, `mock 种子缺「${s.name}」`).toBeDefined()
      expect(mock!.status).toBe(SUPPLIER_STATES.active)
      expect(mock!.type).toBe(s.teamType === '1' ? '企业' : '个人')
      expect(mock!.usci).toBe(s.usci)
      expect(mock!.idType).toBe(s.idType)
      expect(mock!.legalIdNo).toBe(s.legalIdNo)
      expect(mock!.idNo).toBe(s.idNo)
      const sqlContacts = liveContacts.filter((c) => c.supplierId === s.id)
        .map((c) => ({ name: c.name, phone: c.phone, email: c.email, role: roleText(c.role), main: c.main }))
        .sort(byPhone)
      const mockContacts = [...mock!.contacts]
        .map((c) => ({ name: c.name, phone: c.phone, email: c.email, role: c.role, main: c.main }))
        .sort(byPhone)
      expect(mockContacts, `${s.name} 联系人双源不一致`).toEqual(sqlContacts)
      expect(mock!.accounts, `${s.name} 账户双源不一致`).toEqual(accountsOf(s.id))
    }
  })
})

describe('启用档按提交保存规则全绿', () => {
  it('mock 种子: 每档走同一份 draftErrs (含联系人/账户段) 零错', () => {
    const enabled = SUPPLIERS.filter((s) => s.status === SUPPLIER_STATES.active)
    expect(enabled.length).toBe(7)
    for (const s of enabled) {
      const errs = draftErrs(s.id, draftFromSupplier(s), true)
      expect(errs, `${s.name}: ${errs.map((e) => `${e.k}=${e.msg}`).join('; ')}`).toEqual([])
    }
  })

  it('SQL 种子: 信用代码/证件校验位/联系人/账户同组规则零错', () => {
    for (const s of enabledSql) {
      if (s.teamType === '1') expect(isUscc(s.usci), `${s.name} 信用代码`).toBe(true)
      if (s.legalIdNo !== '' && (s.idType === '' || s.idType === '身份证')) {
        expect(isIdCard18(s.legalIdNo), `${s.name} 法人证件号`).toBe(true)
      }
      if (s.idType === '身份证' && s.idNo !== '') {
        expect(isIdCard18(s.idNo), `${s.name} 负责人证件号`).toBe(true)
      }
      const contacts = liveContacts.filter((c) => c.supplierId === s.id)
      expect(contacts.length, `${s.name} 联系人至少 2 位`).toBeGreaterThanOrEqual(2)
      expect(contacts.filter((c) => c.main).length, `${s.name} 恰一位主对接人`).toBe(1)
      for (const c of contacts) {
        expect(c.name !== '' && c.phone !== '', `${s.name} 联系人姓名手机号`).toBe(true)
        expect(isPhone(c.phone), `${s.name} 联系人 ${c.name} 手机号`).toBe(true)
        if (c.email !== '') expect(isEmail(c.email), `${s.name} 联系人 ${c.name} 邮箱`).toBe(true)
      }
      const accounts = accountsOf(s.id)
      expect(accounts.length, `${s.name} 有收款账户`).toBeGreaterThanOrEqual(1)
      const first = accounts[0]!
      expect([first.bank, first.bankNo, first.acct, first.holder].every((v) => typeof v === 'string' && v !== ''),
        `${s.name} 收款账户四项`).toBe(true)
      expect(isBankNo(String(first.bankNo)), `${s.name} 银行行号`).toBe(true)
      expect(isAcctNo(String(first.acct)), `${s.name} 收款账号`).toBe(true)
      for (const extra of accounts.slice(1)) {
        if (String(extra.bankNo) !== '') expect(isBankNo(String(extra.bankNo)), `${s.name} 备用账户行号`).toBe(true)
        expect(isAcctNo(String(extra.acct)), `${s.name} 备用账户账号`).toBe(true)
      }
    }
  })

  it('手机号全局不重复 (生效行)', () => {
    const phones = liveContacts.map((c) => c.phone)
    expect(new Set(phones).size).toBe(phones.length)
  })
})

describe('星号占位零容忍', () => {
  it('两份种子全文无 **** (SQL 注释里的 *** 不算)', () => {
    expect(seedJson).not.toContain('****')
    expect(seedSql).not.toContain('****')
  })
})