// F105 · 供应商编辑抽屉字段与校验 (diff-R16 §3)
// 钉四件事：① 两枚新字段 (人数 / 法人证件号码) 的元数据与只读页签归属；
// ② hints 与必填星号逐字照 SRC biz/supplierEdit.js SUP_FORM；
// ③ 校验五条文案逐字 (SRC checkSupplier / checkContacts / checkAccount)，且视图与写函数同一条规则；
// ④ 隐藏字段不上送 —— 后端把显式空串读成「清空」，企业档抽屉里没有「法人证件号码 (idNo) / 有效期 (idExp)」
//    那两格 (2026-10-30 并轨后 only:person)，把它带成 '' 就是抹掉 person_id_no (契约 §2 键缺省 = 不改动)。
import { readFileSync } from 'node:fs'
import { join } from 'node:path'
import { afterEach, describe, expect, it, vi } from 'vitest'

vi.hoisted(() => vi.stubEnv('VITE_API_DOMAINS', 'mock'))
import {
  BASE_KV_ROWS,
  BASE_ROWS,
  FORM_ROWS,
  QUAL_KV_ROWS,
  QUAL_ROWS,
  SUPPLIERS,
  draftError,
  draftErrAt,
  draftErrs,
  fieldShown,
  formRowsOf,
  saveSupplier,
  type SupEditDraft,
  type Supplier,
  type SupplierAccount,
  type SupplierContact,
} from '@/data/suppliers'
import { isPhone } from '@/biz/validators'

/** 后端 SupplierDiffService.SCALARS 的镜像清单 (两仓不互读文件，靠这一枚字面量钉住逐字一致) */
const BACKEND_SCALARS: [string, string][] = [
  ['name', '供应商名称'], ['type', '团队类型'], ['cat', '团队分类'], ['overseas', '海外团队'],
  ['legal', '法人姓名'], ['regAddr', '注册地址'], ['addrDetail', '详细地址'], ['capital', '注册资金（万）'],
  ['foundedAt', '成立时间'], ['firstCoop', '首次合作时间'], ['lastRevenue', '上年度营收'],
  ['revShare', '近一年合作收入占比'], ['people', '人数'], ['usci', '统一社会信用代码'],
  ['licenseExp', '营业执照有效期'], ['special', '可开专票'], ['taxRate', '开票税点'],
  ['agreement', '签署合作协议'], ['credit', '纳税信用级别'],
  ['legalIdNo', '法人证件号码'], ['legalIdExp', '法人证件有效期'], ['idType', '法人证件类型'], ['idNo', '法人证件号码'],
  ['idExp', '法人证件有效期'], ['creditExp', '信用报告到期日'],
]

function scalarsOf(s: Supplier): Record<string, string> {
  const d: Record<string, string> = {}
  for (const row of FORM_ROWS) {
    const raw = s[row.k]
    d[row.k as string] = typeof raw === 'boolean' ? String(raw) : String(raw ?? '')
  }
  return d
}
const rowOf = (id: string): Supplier => SUPPLIERS.find((s) => s.id === id)!
const c = (name: string, phone: string, role = '普通联系人'): SupplierContact =>
  ({ name, title: '', phone, email: '', wechat: '', role, main: role === '主对接人' })
const acc = (patch: Partial<SupplierAccount> = {}): SupplierAccount[] =>
  ([{ bank: '招商银行', bankNo: '308584000013', acct: '7559000000', holder: '某某公司', def: true, ...patch }])
/** 标量全合格的草稿 (省得每条校验用例被无关必填挡下)；taxRate 给五值内的 '6%'，不然乙2 的格式段会拦下所有用例 */
function okScalars(s: Supplier, patch: Record<string, string> = {}): Record<string, string> {
  const base = scalarsOf(s)
  for (const f of FORM_ROWS) if (f.req && !base[f.k as string]) base[f.k as string] = f.k === 'capital' ? '100' : f.k === 'taxRate' ? '6%' : 'X'
  return { ...base, ...patch }
}
const draft = (s: Supplier, patch: Partial<SupEditDraft> = {}): SupEditDraft => ({
  scalars: okScalars(s), contacts: s.contacts, accounts: s.accounts, ...patch,
})

describe('两枚新字段的元数据与只读页签归属', () => {
  it('人数在抽屉里、不在「基础信息」页签 (SRC baseKv 没有这一行)', () => {
    const people = BASE_ROWS.find((r) => r.k === 'people')
    expect(people).toMatchObject({ label: '人数', formOnly: true })
    expect(people?.req).toBeFalsy()
    expect(BASE_KV_ROWS.map((r) => r.k)).not.toContain('people')
    expect(FORM_ROWS.map((r) => r.k)).toContain('people')
    // 抽屉与只读页签两套行表同源：KV 全集 = 抽屉全集减 formOnly
    expect([...BASE_KV_ROWS, ...QUAL_KV_ROWS].map((r) => r.k)).toEqual(FORM_ROWS.filter((r) => !r.formOnly).map((r) => r.k))
  })

  it('法人证件号码紧跟 idType，且两枚都排在 legalIdNo 之后 (与后端 SCALARS 同序)', () => {
    // 框架协议改由供应商单独维护，主站标量表单不能直接修改
    expect(FORM_ROWS.map((r) => r.k as string).slice().sort()).toEqual(BACKEND_SCALARS.map(([k]) => k).slice().sort())
    // 相邻四格必须挨着：改法人/负责人证件那一段时，变更单的行序与后端 diff 一致
    expect(FORM_ROWS.slice(FORM_ROWS.findIndex((r) => r.k === 'legalIdNo'), FORM_ROWS.findIndex((r) => r.k === 'legalIdNo') + 6)
      .map((r) => r.k as string))
      .toEqual(['legalIdNo', 'legalIdExp', 'idType', 'idNo', 'idExp', 'creditExp'])
    const labels = Object.fromEntries(FORM_ROWS.map((r) => [r.k, r.label]))
    // 后端 SCALARS 与本仓展示措辞的既有差集，一处一句理由 (fieldLabel() 优先吃 FIELD_LABELS ⇒ 两轨渲染的都是本仓那一份)：
    //  · overseas —— 后端裸出「海外团队」，本仓渲染「境外团队」(diff-R04 在案)
    //  · capital —— 只读页签的值自带「万」，行标签留「注册资金」；SRC 表单那格才叫「注册资金（万）」
    //  · special / agreement —— 本仓两轨都带「是否」前缀 (SRC SUP_FORM 同)，后端 SCALARS 省了
    //  · 2026-10-30 并轨: 证件三件套两轨统一冠「法人」(后端 LABEL_* 与本表同批改名)
    for (const [k, label] of BACKEND_SCALARS) {
      if (['overseas', 'capital', 'special', 'agreement'].includes(k)) continue
      expect(labels[k], `裸键 ${k} 的中文与后端不一致`).toBe(label)
    }
    // 本行新引入的两枚必须逐字相同 —— 变更单上「人数 / 法人证件号码」两行两轨要长一个样
    expect(labels.people).toBe('人数')
    expect(labels.idNo).toBe('法人证件号码')
    expect(QUAL_ROWS.map((r) => r.k)).toEqual(['usci', 'licenseExp', 'special', 'taxRate', 'agreement', 'credit', 'legalIdNo', 'legalIdExp', 'idType', 'idNo', 'idExp', 'creditExp'])
    // 只读「资质 / 税务」页签有这一枚 (SRC taxKv: ['负责人证件号码', s.idNo])
    expect(QUAL_KV_ROWS.map((r) => r.k)).toContain('idNo')
  })

  it('seed 12 档都有 idNo 键 —— writeField 的 `k in s` 守卫会静默丢掉缺键的 mock 写入', () => {
    expect(SUPPLIERS.length).toBeGreaterThanOrEqual(12)
    for (const s of SUPPLIERS) expect(s, `${s.id} 缺 idNo 键`).toHaveProperty('idNo')
  })
})

describe('字段必填星号逐字照 SRC SUP_FORM（hint 已随 2026-11-02 提示文案精简刀摘除）', () => {
  const byKey = Object.fromEntries(FORM_ROWS.map((r) => [r.k as string, r]))

  it('标量字段行不再带 hint（字段旁小字全删，placeholder 另走）', () => {
    expect(FORM_ROWS.some((r) => 'hint' in r)).toBe(false)
  })

  it('req 与 only：企业那三格只属企业、idNo 只属个人、布尔也带星号但不参与必填', () => {
    expect(byKey.legal.only).toBe('corp')
    expect(byKey.usci.only).toBe('corp')
    expect(byKey.licenseExp.only).toBe('corp')
    expect(byKey.legalIdNo.only).toBe('corp')
    expect(byKey.idNo.only).toBe('person')
    for (const k of ['name', 'type', 'cat', 'overseas', 'legal', 'regAddr', 'addrDetail', 'capital', 'foundedAt', 'usci', 'licenseExp', 'special', 'taxRate', 'agreement', 'legalIdNo', 'idType', 'idNo', 'idExp', 'creditExp']) {
      expect(byKey[k].req, `${k} 该带星号`).toBe(true)
    }
    // 乙2: revShare 摘掉必填星 —— 空提交按 0 计 (Q15 定案)
    for (const k of ['firstCoop', 'lastRevenue', 'revShare', 'credit', 'people']) expect(byKey[k].req, `${k} 不该标必填`).toBeFalsy()
  })

  it('fieldShown / formRowsOf：企业没有 idNo/idExp（并轨后有效期也只属个人），个人没有法人与营业执照三格', () => {
    expect(fieldShown(byKey.idNo, '企业')).toBe(false)
    expect(fieldShown(byKey.idNo, '个人')).toBe(true)
    expect(fieldShown(byKey.idExp, '企业')).toBe(false)
    expect(fieldShown(byKey.idExp, '个人')).toBe(true)
    // 未选类型 (待完善空档) 按 SRC 的 `type !== '企业'` 分支：idNo/idExp 露、corp 三格藏
    expect(fieldShown(byKey.idNo, '')).toBe(true)
    expect(fieldShown(byKey.legal, '')).toBe(false)
    const corp = formRowsOf('企业').map((r) => r.k as string)
    const person = formRowsOf('个人').map((r) => r.k as string)
    expect(corp).toContain('legalIdNo')
    expect(corp).not.toContain('idNo')
    expect(corp).not.toContain('idExp')
    expect(person).toContain('idNo')
    expect(person).toContain('idExp')
    expect(person).not.toContain('usci')
    expect(person).not.toContain('licenseExp')
    expect(person).not.toContain('legal')
    expect(person).not.toContain('legalIdNo')
    expect(person).not.toContain('legalIdExp')
    // 不受 only 约束的都在两边出现
    for (const k of ['name', 'idType', 'creditExp', 'people']) {
      expect(corp).toContain(k)
      expect(person).toContain(k)
    }
  })
})

describe('校验五条文案逐字 (SRC checkSupplier / checkContacts / checkAccount)', () => {
  const s = rowOf('S-0030')

  it('① 至少需要 2 位联系人 (不再是一句自拟的「主对接人 + 备用」)', () => {
    expect(draftError(s.id, draft(s, { contacts: [c('甲', '13900000001')] }), true))
      .toBe('至少需要 2 位联系人')
    expect(draftError(s.id, draft(s, { contacts: [] }), true)).toBe('至少需要 2 位联系人')
  })

  it('② 姓名与手机号都要填 → ③ 11 位手机号那句点名到人', () => {
    expect(draftError(s.id, draft(s, { contacts: [c('甲', ''), c('乙', '13900000002', '主对接人')] }), true))
      .toBe('每位联系人的姓名与手机号都要填')
    expect(draftError(s.id, draft(s, {
      contacts: [c('张三', '0755-88886666'), c('李四', '13900000002', '主对接人')],
    }), true))
      .toBe('联系人「张三」的手机号要填 11 位手机号')
    // 座机/400 在这一档不行：供应商联系人只收手机号 (门户登录账号是 s00xx, 与手机号无关)
    expect(isPhone('0755-88886666')).toBe(false)
    expect(isPhone('4008888888')).toBe(false)
    expect(isPhone('13900000001')).toBe(true)
    expect(isPhone(' 139 0000 0001 ')).toBe(true)
    expect(isPhone('+8613900000001')).toBe(true)
    expect(isPhone('12345678901')).toBe(false)
  })

  it('④ 联系人手机号不能重复', () => {
    expect(draftError(s.id, draft(s, {
      contacts: [c('甲', '13900000007', '主对接人'), c('乙', '13900000007')],
    }), true)).toBe('联系人手机号不能重复')
  })

  it('主对接人：零位与多位各一句 (原来只有一句「有且仅有一位」)', () => {
    expect(draftError(s.id, draft(s, {
      contacts: [c('甲', '13900000001'), c('乙', '13900000002')],
    }), true)).toBe('请指定一位主对接人')
    expect(draftError(s.id, draft(s, {
      contacts: [c('甲', '13900000001', '主对接人'), c('乙', '13900000002', '主对接人')],
    }), true)).toBe('主对接人只能有一位，现在有 2 位')
  })

  it('⑤ 收款账户四项都要填（多账户逐行校验，至少 1 个）', () => {
    expect(draftError(s.id, draft(s, { accounts: acc({ bank: '' }) }), true))
      .toBe('账户 1 的收款银行必填')
    expect(draftError(s.id, draft(s, { accounts: acc({ bankNo: '' }) }), true))
      .toBe('账户 1 的银行行号必填')
    expect(draftError(s.id, draft(s, { accounts: acc({ acct: '' }) }), true))
      .toBe('账户 1 的收款人账号必填')
    expect(draftError(s.id, draft(s, { accounts: acc({ holder: '' }) }), true))
      .toBe('账户 1 的开户名必填')
    expect(draftError(s.id, draft(s, { accounts: [] }), true))
      .toBe('至少需要保留 1 个收款账户')
    // 商务直改那条路不查联系人与账户 (抽屉里不渲染它们；F104 同口径)
    expect(draftError(s.id, draft(s, { contacts: [], accounts: [] }), false)).toBe('')
  })

  it('「原来有值，不能清空」：只清已有值的必填格才报，历史空字段不挡路', () => {
    expect(draftError(s.id, draft(s, { scalars: okScalars(s, { legal: '' }) }), true))
      .toBe('法人姓名原来有值，不能清空')
    // S-0030 的首次合作时间本来就空 → 放行 (SRC 原注释：否则他连电话都改不成)
    expect(draftError(s.id, draft(s, { scalars: okScalars(s, { firstCoop: '' }) }), true)).toBe('')
    // 隐藏格不参与必填判定：个人档没有 usci / legalIdNo，空着也不报
    expect(draftError(s.id, draft(s, { scalars: okScalars(s, { type: '个人', usci: '', legal: '', legalIdNo: '', licenseExp: '', idNo: '440300199001010016' }) }), true))
      .toBe('')
    // 新建 (无 exist) 那一支：SRC 报「X必填」，本仓没有新建表单，留给这条兜住未来入口
    expect(draftError('S-NOPE', { scalars: { name: '新家', type: '企业' }, contacts: [], accounts: [] }, false))
      .toBe('团队分类必填')
  })

  it('首填(待供应商完善壳档)按新建口径较真必填 —— 空着就拦，不放行', () => {
    const shell = { ...rowOf('S-0030'), id: 'S-FILLSHELL', name: '首填壳档测试', status: '待供应商完善' } as Supplier
    SUPPLIERS.push(shell)
    try {
      // 同样清空 legal：生效档报「不能清空」，壳档报「必填」
      expect(draftError(shell.id, draft(shell, { scalars: okScalars(shell, { legal: '' }) }), true))
        .toBe('法人姓名必填')
      expect(draftError(s.id, draft(s, { scalars: okScalars(s, { legal: '' }) }), true))
        .toBe('法人姓名原来有值，不能清空')
    } finally {
      SUPPLIERS.splice(SUPPLIERS.indexOf(shell), 1)
    }
  })

  it('三把占用检查：名称重复 / 统一社会信用代码被占 / 法人证件号码被占', () => {
    expect(draftError(s.id, draft(s, { scalars: okScalars(s, { name: '数点科技有限公司' }) }), true))
      .toBe('这家供应商已经在系统里了')
    expect(draftError(s.id, draft(s, { scalars: okScalars(s, { usci: rowOf('S-0001').usci }) }), true))
      .toBe(`统一社会信用代码「${rowOf('S-0001').usci}」已被「数点科技有限公司」占用`)
    const s3 = rowOf('S003')
    const person = draft(s3, {
      scalars: okScalars(s3, { type: '个人', idNo: rowOf('S-0030').idNo }),
      contacts: [c('甲', '13900000001', '主对接人'), c('乙', '13900000002', '备用对接人')],
      accounts: acc(),
    })
    expect(draftError('S003', person, true))
      .toBe('法人证件号码已被「[UI测试]邀约侦察供应商」占用')
    // 自己占自己的原值不算占用 (没改这一格就能保存)
    expect(draftError(s.id, draft(s), true)).toBe('')
  })
})

describe('mock 轨落值：person_id_no 对企业档只是法人证件号的镜像', () => {
  afterEach(() => {
    const s = rowOf('S-0030')
    s.legalIdNo = '440300199001010016'
    s.idNo = '440300199001010016'
    s.taxRate = '6%'
    s.logs.length = 0
  })

  it('企业档改法人证件号码 → idNo 镜像跟着走 (与后端 SupplierMapping.personIdNo 同一句)', async () => {
    const s = rowOf('S-0030')
    s.logs.length = 0
    await saveSupplier(s.id, draft(s, { scalars: okScalars(s, { legalIdNo: '440300199001010091' }) }))
    expect(s.legalIdNo).toBe('440300199001010091')
    expect(s.idNo).toBe('440300199001010091')
    expect(s.logs.map((l) => l.field)).toEqual(['法人证件号码'])
  })

  it('个人档改法人证件号码 → 不写法人那一格', async () => {
    const s = rowOf('S-0030')
    s.logs.length = 0
    await saveSupplier(s.id, draft(s, { scalars: okScalars(s, { type: '个人', legalIdNo: '', legal: '', usci: '', licenseExp: '' }) }))
    expect(s.type).toBe('个人')
    expect(s.idNo).toBe('440300199001010016')
    await saveSupplier(s.id, draft(s, { scalars: okScalars(s, { type: '个人', idNo: '440300199001010032' }) }))
    expect(s.idNo).toBe('440300199001010032')
    expect(s.legalIdNo).toBe('440300199001010016')
  })
})

describe('隐藏字段不上送 (两轨同一句：键缺省 = 不改动，显式空串 = 清空)', () => {
  afterEach(() => {
    vi.unstubAllGlobals()
    vi.unstubAllEnvs()
    vi.resetModules()
  })

  /** 假后端：bootstrap 给一档企业 + 一档个人，写端点原样回读 */
  async function apiTrack(rows: Supplier[]): Promise<{ mod: typeof import('@/data/suppliers'), calls: Array<{ url: string, body: Record<string, unknown> }> }> {
    const calls: Array<{ url: string, body: Record<string, unknown> }> = []
    vi.resetModules()
    vi.stubEnv('VITE_API_DOMAINS', 'sup')
    vi.stubGlobal('fetch', vi.fn(async (url: string, init?: RequestInit) => {
      const body = init?.body ? JSON.parse(String(init.body)) as Record<string, unknown> : {}
      calls.push({ url: String(url), body })
      const id = String(body.id)
      // B8b 读端点壳: suppliers 走 GET /api/suppliers (bootstrap 轨退役)
      const data = String(url).endsWith('/api/suppliers')
        ? { rows, hiddenColumns: {} }
        : (rows.find((r) => r.id === id) ?? rows[0])
      return { ok: true, json: async () => ({ code: 'OK', message: 'ok', data }) }
    }))
    const mod = await import('@/data/suppliers')
    await mod.ensureSuppliersBoot()
    return { mod, calls }
  }

  const apiRow = (over: Partial<Supplier>): Supplier => ({
    ...rowOf('S-0030'), id: 'S-9001', name: '上送形状企业档', type: '企业',
    usci: 'MA5K0U3T9001MA5K0U', legalIdNo: '940300199001010014', idNo: '940300199001010014',
    contacts: [c('甲', '13911110001', '主对接人'), c('乙', '13911110002', '备用对接人')],
    accounts: acc(), changeReqs: [], logs: [], taxFiles: [], bases: [], licenseFiles: [],
    legalIdFrontFiles: [], legalIdBackFiles: [], creditFiles: [], otherFiles: [],
    ...over,
  })

  it('企业档 change-submit 不带 idNo；个人档不带 legal/usci/licenseExp/legalIdNo 但带 idNo', async () => {
    const corp = apiRow({})
    const { mod, calls } = await apiTrack([corp, apiRow({ id: 'S-9002', name: '上送形状个人档', type: '个人', usci: '', legal: '', legalIdNo: '', licenseExp: '', idNo: '940300199001010022' })])
    calls.length = 0
    await mod.submitChangeReq('S-9001', { scalars: scalarsOf(corp), contacts: corp.contacts, accounts: corp.accounts, files: { bases: [], licenseFiles: [], legalIdFrontFiles: [], legalIdBackFiles: [], creditFiles: [], taxFiles: [], otherFiles: [] } })
    const body = calls.at(-1)!.body
    expect(body.type).toBe('企业')
    expect('idNo' in body).toBe(false)
    expect('idExp' in body).toBe(false)
    expect(body.legalIdNo).toBe('940300199001010014')
    expect(typeof body.people).toBe('number') // 数字键照常上送，只是十进制数不是串

    const person = mod.SUPPLIERS.find((x: Supplier) => x.id === 'S-9002')!
    calls.length = 0
    await mod.saveSupplier('S-9002', { scalars: scalarsOf(person), contacts: person.contacts, accounts: person.accounts })
    const save = calls.at(-1)!.body
    expect(save.idNo).toBe('940300199001010022')
    for (const k of ['legal', 'usci', 'licenseExp', 'legalIdNo']) expect(k in save, `个人档不该上送 ${k}`).toBe(false)
  })
})

describe('抽屉接线 (源码扫描，缺一处即红)', () => {
  // F139: 抽屉本体已抽为 SupplierChangeDrawer.vue, 源码扫描跟过去 (断言内容不变)
  // 2026-11-01 巨页拆分: 收款账户区抽到 SupplierAccountFields.vue, 扫描面=抽屉+组件并集 (断言内容不变)
  const drawer = ['src/components/SupplierChangeDrawer.vue', 'src/components/SupplierAccountFields.vue']
    .map((f) => readFileSync(join(process.cwd(), f), 'utf8')).join('')

  it('星号/显隐/联系人五格/账户四格/双形态标题与按钮全在抽屉里（2026-11-02 提示文案精简：hint 与说明句已删）', () => {
    for (const needle of [
      'secRows(', 'SUP_SECTIONS', 'f.req', 'draftErrs(', 'fieldShown(',
      'v-model="c.title"', 'v-model="c.email"', '至少保留 2 位联系人',
      '完善供应商信息', '提交信息变更申请', '提交变更申请',
    ]) {
      expect(drawer, `抽屉缺少: ${needle}`).toContain(needle)
    }
  })

  it('校验文案不再在视图里写第二遍 (单源在数据层)', () => {
    expect(drawer).not.toContain('至少填写 2 位联系人')
    expect(drawer).not.toContain('团队类型为企业时，法人姓名')
    expect(drawer).not.toContain('收款银行与收款人账号必填')
  })

  it('移除钮不 disabled：上限那一支由点完给一句话，而不是把按钮焊死', () => {
    expect(drawer).not.toMatch(/:disabled="draftContacts\.length <= 2"/)
    expect(drawer).toContain('delContact(i)')
  })

  it('AP2: 供应商形态提交成功给一句 toast，商务直改分支不带任何提示', () => {
    // 顺序钉成功分支：submitChangeReq 之后 isSupplier 才 toast、且在关抽屉之前，
    // 全文仅此一处 —— saveSupplier（商务直改）那条路静默；文案改了这里先红
    const iSubmit = drawer.indexOf('if (isSupplier) await submitChangeReq(s.id, buildDraft(s))')
    const iSave = drawer.indexOf('else await saveSupplier(s.id, buildDraft(s))')
    const iToast = drawer.indexOf("if (isSupplier) toast('已提交，等待我方确认')")
    const iSaved = drawer.indexOf("emit('saved')")
    expect(iSubmit).toBeGreaterThan(-1)
    expect(iSave, '商务直改分支应在 submitChangeReq 之后').toBeGreaterThan(iSubmit)
    expect(iToast, '成功 toast 缺失或不在提交之后').toBeGreaterThan(iSave)
    expect(iToast, 'toast 应在 emit(saved)/close 之前').toBeLessThan(iSaved)
    expect(drawer.match(/已提交，等待我方确认/g), '成功文案全文仅一处').toHaveLength(1)
  })
})

describe('collect-all (T2): 一次点亮全部错误, 行级键点名单行', () => {
  const s = rowOf('S-0030')

  it('标量格式 + 联系人行级 + 账户行级并排出, 顺序照链 (必填→格式→联系人→账户)', () => {
    const errs = draftErrs(s.id, draft(s, {
      scalars: okScalars(s, { capital: '100.5', legalIdNo: '123' }),
      contacts: [c('甲', '0755-88886666'), c('乙', '13900000002', '主对接人')],
      accounts: acc({ bankNo: '308', acct: 'abc' }),
    }), true)
    expect(errs.map((e) => e.k)).toEqual(['capital', 'legalIdNo', 'contacts.0.phone', 'accounts.0.bankNo', 'accounts.0.acct'])
    // 段级键: 联系人/账户的全行共同前提落段标题下, 不再是 k=''
    expect(draftErrs(s.id, draft(s, { contacts: [] }), true).map((e) => e.k)).toEqual(['contacts'])
    expect(draftErrs(s.id, draft(s, { accounts: [] }), true).map((e) => e.k)).toEqual(['accounts'])
    // 首错语义不变: draftError/draftErrAt 仍取链上第一处
    expect(draftErrAt(s.id, draft(s, { scalars: okScalars(s, { name: ' ' }) }), true).k).toBe('name')
  })
})

describe('乙2 数字口径格式段 (整数 / 占比 / 税点)', () => {
  const s = rowOf('S-0030')

  it('整数字段拒小数与负数，点名到字段 (存量小数回显照旧、再提交须取整)', () => {
    expect(draftError(s.id, draft(s, { scalars: okScalars(s, { capital: '100.5' }) }), true))
      .toBe('注册资金（万）要填不小于 0 的整数')
    expect(draftError(s.id, draft(s, { scalars: okScalars(s, { capital: '-5' }) }), true))
      .toBe('注册资金（万）要填不小于 0 的整数')
    expect(draftErrAt(s.id, draft(s, { scalars: okScalars(s, { lastRevenue: '22.2' }) }), true).k).toBe('lastRevenue')
    expect(draftErrAt(s.id, draft(s, { scalars: okScalars(s, { people: '3.5' }) }), true).k).toBe('people')
    expect(draftError(s.id, draft(s, { scalars: okScalars(s, { people: '0' }) }), true)).toBe('')
  })

  it('revShare 非必填：空放行 (提交按 0 计)，填了才卡 0~100 整数；带 % 直出形态放行', () => {
    expect(draftError(s.id, draft(s, { scalars: okScalars(s, { revShare: '' }) }), true)).toBe('')
    expect(draftError(s.id, draft(s, { scalars: okScalars(s, { revShare: '35%' }) }), true)).toBe('')
    expect(draftError(s.id, draft(s, { scalars: okScalars(s, { revShare: '120' }) }), true))
      .toBe('近一年合作收入占比要填 0~100 的整数，留空按 0 计')
    expect(draftError(s.id, draft(s, { scalars: okScalars(s, { revShare: '3.5' }) }), true))
      .toBe('近一年合作收入占比要填 0~100 的整数，留空按 0 计')
  })

  it('taxRate 五值 (DB CHECK V9 同款)：五值外拒绝；空与 mock 空值占位「—」放行 (writeField 同款归一, 跨域回写不被脏展示值挡)', () => {
    expect(draftError(s.id, draft(s, { scalars: okScalars(s, { taxRate: '6%' }) }), true)).toBe('')
    expect(draftError(s.id, draft(s, { scalars: okScalars(s, { taxRate: '7%' }) }), true))
      .toBe('开票税点只能选 13% / 9% / 6% / 3% / 1%')
    expect(draftError(s.id, draft(s, { scalars: okScalars(s, { taxRate: '—' }) }), true)).toBe('')
    expect(draftErrAt(s.id, draft(s, { scalars: okScalars(s, { taxRate: '7%' }) }), true).k).toBe('taxRate')
  })

  it('saveBody：revShare 空 → 上送 0 (乙2 定案：空=0)；填了原样上送 (后端 parsePct 兼容)', async () => {
    // 「上送 0」是 API 轨请求体的形状 (saveBody 只在真轨写链上)；mock 轨空值无 diff 不落行
    vi.resetModules()
    vi.stubEnv('VITE_API_DOMAINS', 'sup')
    const calls: Array<{ url: string, body: Record<string, unknown> }> = []
    vi.stubGlobal('fetch', vi.fn(async (url: string, init?: RequestInit) => {
      calls.push({ url: String(url), body: init?.body ? JSON.parse(String(init.body)) as Record<string, unknown> : {} })
      const data = String(url).endsWith('/api/suppliers')
        ? { rows: [s], hiddenColumns: {} }
        : s
      return { ok: true, json: async () => ({ code: 'OK', message: 'ok', data }) }
    }))
    const mod = await import('@/data/suppliers')
    await mod.ensureSuppliersBoot()
    calls.length = 0
    const cur = mod.SUPPLIERS[0]!
    await mod.saveSupplier(cur.id, {
      scalars: okScalars(cur, { revShare: '' }),
      contacts: cur.contacts, accounts: cur.accounts,
    })
    expect(calls.at(-1)!.url).toBe('/api/supplier/save')
    expect(calls.at(-1)!.body.revShare).toBe('0')
    calls.length = 0
    await mod.saveSupplier(cur.id, {
      scalars: okScalars(cur, { revShare: '35' }),
      contacts: cur.contacts, accounts: cur.accounts,
    })
    expect(calls.at(-1)!.body.revShare).toBe('35')
    vi.unstubAllGlobals()
    vi.unstubAllEnvs()
    vi.resetModules()
  })

  it('hiddenColumns：门户隐藏 capital/lastRevenue/revShare 时 saveBody 整键省略且校验跳过（防误覆写为 0）', async () => {
    vi.resetModules()
    vi.stubEnv('VITE_API_DOMAINS', 'sup')
    const calls: Array<{ url: string, body: Record<string, unknown> }> = []
    const maskedRow = { ...s } as Record<string, unknown>
    delete maskedRow.capital
    delete maskedRow.lastRevenue
    delete maskedRow.revShare
    vi.stubGlobal('fetch', vi.fn(async (url: string, init?: RequestInit) => {
      calls.push({ url: String(url), body: init?.body ? JSON.parse(String(init.body)) as Record<string, unknown> : {} })
      const data = String(url).endsWith('/api/suppliers')
        ? { rows: [maskedRow], hiddenColumns: { suppliers: ['amount', 'capital', 'lastRevenue', 'revShare'] } }
        : maskedRow
      return { ok: true, json: async () => ({ code: 'OK', message: 'ok', data }) }
    }))
    const mod = await import('@/data/suppliers')
    await mod.ensureSuppliersBoot()
    calls.length = 0
    const cur = mod.SUPPLIERS[0]!
    // 即便旧草稿里带了空串/脏值，隐藏列也不拦截校验且提交体整键省略
    expect(mod.draftErrs(cur.id, {
      scalars: okScalars(cur, { capital: '', lastRevenue: '', revShare: '' }),
      contacts: cur.contacts, accounts: cur.accounts,
    }, true)).toEqual([])
    await mod.submitChangeReq(cur.id, {
      scalars: okScalars(cur, { capital: '', lastRevenue: '', revShare: '' }),
      contacts: cur.contacts, accounts: cur.accounts,
    })
    const sent = calls.at(-1)!
    expect(sent.url).toBe('/api/supplier/change-submit')
    expect(sent.body).not.toHaveProperty('capital')
    expect(sent.body).not.toHaveProperty('lastRevenue')
    expect(sent.body).not.toHaveProperty('revShare')
    vi.unstubAllGlobals()
    vi.unstubAllEnvs()
    vi.resetModules()
  })
})

describe('丙2 · 负责人证件类型五项与正反面联动', () => {
  it('ID_TYPE_OPTIONS 写死五项、顺序照 Q4 定稿，不进字典', async () => {
    const { ID_TYPE_OPTIONS } = await import('@/data/suppliers')
    expect(ID_TYPE_OPTIONS).toEqual([
      '身份证', '护照', '港澳居民来往内地通行证', '台湾居民来往大陆通行证', '其他',
    ])
  })

  it('idCardBackShown: 只认证件类型=身份证；空值占位与其它四类都只露正面单格', async () => {
    const { ID_TYPE_OPTIONS, idCardBackShown } = await import('@/data/suppliers')
    expect(idCardBackShown('身份证')).toBe(true)
    for (const t of ID_TYPE_OPTIONS.filter((x) => x !== '身份证')) expect(idCardBackShown(t)).toBe(false)
    expect(idCardBackShown('')).toBe(false)
  })

  it('抽屉接线 (源码扫描): idType 渲染五项下拉、反面格吃 idCardBackShown 联动', () => {
    const drawer = readFileSync(join(process.cwd(), 'src/components/SupplierChangeDrawer.vue'), 'utf8')
    expect(drawer).toContain("f.k === 'idType'")
    expect(drawer).toContain('ID_TYPE_OPTIONS')
    expect(drawer).toContain("g.k !== 'legalIdBackFiles' || idCardBackShown(draft.idType ?? '')")
  })
})
