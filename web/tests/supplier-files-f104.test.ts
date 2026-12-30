// F104 供应商抽屉附件 (diff-R16 §3) — 六组材料附件
// 钉三件事: ① 六组的措辞/必填/hint 与 SRC SupplierForm.vue 逐字，且 diff 标签与后端 SupplierDiffService 一致
// ② 附件走「主档不动、商务确认才落」那条路 (mock 轨用申请单快照兑现)
// ③ 六组必须全带上送 /change-submit (后端整组重写、缺键=抹组)，而 /save 一组都不带 (后端快照不列附件)
import { afterEach, describe, expect, it, vi } from 'vitest'
import { readFileSync } from 'node:fs'
import { join } from 'node:path'

vi.hoisted(() => vi.stubEnv('VITE_API_DOMAINS', 'mock'))
import {
  FIELD_LABELS,
  SUPPLIERS,
  SUP_API_ON,
  SUP_FILE_GROUPS,
  draftFromSupplier,
  fileNamesOf,
  reviewChangeReq,
  submitChangeReq,
  type SupEditDraft,
  type SupFileKey,
  type Supplier,
  type SupplierFile,
} from '@/data/suppliers'

/** 抽屉打开时那份六组草稿 (视图 seedFiles 同口径) */
function filesOf(s: Supplier): Record<SupFileKey, SupplierFile[]> {
  const out = {} as Record<SupFileKey, SupplierFile[]>
  for (const g of SUP_FILE_GROUPS) out[g.k] = s[g.k].map((f) => ({ ...f }))
  return out
}

function draftWith(s: Supplier, patch: (d: SupEditDraft) => void): SupEditDraft {
  const d = draftFromSupplier(s)
  d.files = filesOf(s)
  patch(d)
  return d
}

// 宿主档取 S-0030 而不是 S-0001：F105 起 change-submit 前要过「联系人手机号要填 11 位」，
// 而 S-0001 的联系人是抓包脏数据（9 位）—— 同一份规则在原站也提交不出去。
// 本组用例钉的是六组附件的「主档不动 → 确认才落」，换一档数据自洽的宿主，不改断言语义。
const row = (): Supplier => SUPPLIERS.find((s) => s.id === 'S-0030')!

describe('附件组的措辞单源', () => {
  it('组键/顺序/必填星号照 SRC SupplierForm.vue:148-181 (丙1: 法人身份证拆正/反两格；组旁 hint 已随 2026-11-02 提示文案精简刀摘除)', () => {
    expect(SUP_FILE_GROUPS.map((g) => g.k)).toEqual([
      'bases', 'licenseFiles', 'legalIdFrontFiles', 'legalIdBackFiles', 'creditFiles', 'taxFiles', 'otherFiles',
    ])
    const byKey = Object.fromEntries(SUP_FILE_GROUPS.map((g) => [g.k, g]))
    expect(byKey.bases).toMatchObject({ label: '基地展示', req: true })
    expect(byKey.creditFiles).toMatchObject({ label: '信用报告', req: true })
    expect(byKey.taxFiles).toMatchObject({ label: '完税凭证', req: false })
    expect(SUP_FILE_GROUPS.some((g) => 'hint' in g)).toBe(false)
    expect(byKey.otherFiles).toMatchObject({ label: '其他证件', req: false })
    // 正/反两格都必传
    expect(byKey.legalIdFrontFiles).toMatchObject({ label: '法人身份证·人像面', req: true })
    expect(byKey.legalIdBackFiles).toMatchObject({ label: '法人身份证·国徽面', req: true })
  })

  it('diff 标签与后端 SupplierDiffService 的「（附件）」措辞逐字一致 (历史键 legalIdFiles 走后端下发 label)', () => {
    // 后端 src/main/java/com/jc/oa/supplier/service/SupplierDiffService.java + SRC biz/supplier.js:97-99
    expect(Object.fromEntries(SUP_FILE_GROUPS.map((g) => [g.k, FIELD_LABELS[g.k]]))).toEqual({
      bases: '基地展示（附件）',
      licenseFiles: '营业执照（附件）',
      legalIdFrontFiles: '法人身份证正面（附件）',
      legalIdBackFiles: '法人身份证反面（附件）',
      creditFiles: '信用报告（附件）',
      taxFiles: '完税凭证（附件）',
      otherFiles: '其他证件（附件）',
    })
  })

  it('fileNamesOf: 文件名顿号串，空组与未给都印「无」', () => {
    expect(fileNamesOf([{ name: 'a.pdf' }, { name: 'b.jpg' }])).toBe('a.pdf、b.jpg')
    expect(fileNamesOf([])).toBe('无')
    expect(fileNamesOf(undefined)).toBe('无')
  })
})

describe('附件随变更申请走「主档不动 → 确认才落」(mock 轨)', () => {
  afterEach(() => {
    const s = row()
    s.taxFiles = []
    s.licenseFiles = [{ name: 'ui-test-license.png', size: 70 }]
    s.logs.length = 0
    s.changeReqs.length = 0
  })

  it("'mock' 显式开关为关", () => {
    expect(SUP_API_ON).toBe(false)
  })

  it('新上传一组 → 变更单出「无 → 文件名」一行，主档那一组仍空', async () => {
    const s = row()
    const req = await submitChangeReq(s.id, draftWith(s, (d) => {
      d.files!.taxFiles = [{ name: '2026Q1完税.pdf', size: 812 }]
    }))
    const q = req.changeReqs.at(-1)!
    expect(q.fields).toEqual([{ k: 'taxFiles', label: '完税凭证（附件）', from: '无', to: '2026Q1完税.pdf' }])
    expect(s.taxFiles).toEqual([]) // 确认之前不进主档
    expect(q.files?.taxFiles).toEqual([{ name: '2026Q1完税.pdf', size: 812 }])
  })

  it('附件行排在标量之后、联系人之前 (与后端 diff 顺序同构)', async () => {
    const s = row()
    const req = await submitChangeReq(s.id, draftWith(s, (d) => {
      d.scalars.taxRate = '9%'
      d.files!.taxFiles = [{ name: 'x.pdf', size: 1 }]
      d.contacts = [...d.contacts, { name: '丙', title: '', phone: '13900000099', email: '', wechat: '', role: '普通联系人', main: false }]
    }))
    // EP1 (2026-10-16): 新增联系人 = 一行汇总 (k=contacts.<phone>, 角色值域外归一「普通」)
    expect(req.changeReqs.at(-1)!.fields.map((f) => f.k)).toEqual(['taxRate', 'taxFiles', 'contacts.13900000099'])
    expect(req.changeReqs.at(-1)!.fields[2]).toEqual({
      k: 'contacts.13900000099', label: '联系人 · 丙', from: '—', to: '丙 13900000099 · 普通',
    })
  })

  it('六组原样提交 → 零附件 diff 行；整单没变化时抛「没有需要提交的改动」', async () => {
    const s = row()
    await expect(submitChangeReq(s.id, draftWith(s, () => {}))).rejects.toThrow('没有需要提交的改动')
    expect(s.changeReqs).toHaveLength(0)
  })

  it('商务确认 → 六组落主档 (含 size) 并逐组留痕；驳回那一路不落', async () => {
    const s = row()
    s.logs.length = 0
    await submitChangeReq(s.id, draftWith(s, (d) => {
      d.files!.licenseFiles = [{ name: '执照正本.jpg', size: 2048 }, { name: '补充页.jpg', size: 512 }]
    }))
    const code = s.changeReqs.at(-1)!.id
    const done = await reviewChangeReq(s.id, code, 'confirm')
    expect(done.licenseFiles).toEqual([{ name: '执照正本.jpg', size: 2048 }, { name: '补充页.jpg', size: 512 }])
    expect(done.logs.at(-1)).toMatchObject({ field: '营业执照（附件）', from: 'ui-test-license.png', to: '执照正本.jpg、补充页.jpg' })
    // 快照是拷贝：之后再动申请单不该回头改主档
    done.changeReqs.at(-1)!.files!.licenseFiles = [{ name: '脏了.jpg', size: 1 }]
    expect(row().licenseFiles.map((f) => f.name)).toEqual(['执照正本.jpg', '补充页.jpg'])
  })

  it('清空一组也走确认才落：变更单印「文件名 → 无」', async () => {
    const s = row()
    const req = await submitChangeReq(s.id, draftWith(s, (d) => {
      d.files!.licenseFiles = []
    }))
    const q = req.changeReqs.at(-1)!
    expect(q.fields[0]).toMatchObject({ k: 'licenseFiles', from: 'ui-test-license.png', to: '无' })
    await reviewChangeReq(s.id, q.id, 'confirm')
    expect(row().licenseFiles).toEqual([])
  })
})

describe('两轨上送形状 (API 轨假 fetch)', () => {
  afterEach(() => {
    vi.unstubAllGlobals()
    vi.unstubAllEnvs()
    vi.resetModules()
  })

  /** 契约 §1 聚合行 (S-0001 同源) */
  const apiRow = (): Supplier => ({
    id: 'S-0001',
    name: '数点科技有限公司',
    status: '启用',
    type: '企业',
    cat: '标注团队',
    overseas: false,
    legal: '肥嘟嘟',
    regAddr: '',
    addrDetail: '',
    capital: 555,
    foundedAt: '',
    firstCoop: '',
    lastRevenue: 222,
    revShare: '',
    people: 2,
    usci: '564564565464564564',
    licenseExp: '2031-05-12',
    special: true,
    taxRate: '6%',
    agreement: true,
    credit: '',
    agreementNo: '',
    agreementSignedOn: '',
    legalIdNo: '440300199001010024',
    legalIdExp: '',
    idType: '',
    idNo: '440300199001010024',
    idExp: '',
    creditExp: '',
    tags: [],
    contacts: [
      { name: '甲', title: '', phone: '13900000001', email: '', wechat: '', role: '主对接人', main: true },
      { name: '乙', title: '', phone: '13900000002', email: '', wechat: '', role: '备用对接人', main: false },
    ],
    accounts: [{ bank: '招商银行', bankNo: '308584000013', acct: '7559000000', holder: '数点', def: true }],
    bases: [],
    licenseFiles: [],
    legalIdFrontFiles: [],
    legalIdBackFiles: [],
    creditFiles: [],
    taxFiles: [],
    otherFiles: [],
    exp: [],
    changeReqs: [],
    logs: [],
    createdAt: '2026-09-17 10:12:01',
  })

  /** 换轨靠「先设 env 再动态 import」(suppliers-wiring.test.ts 同款) */
  async function apiTrack(): Promise<{ mod: typeof import('@/data/suppliers'), calls: Array<{ url: string, body: Record<string, unknown> }> }> {
    const calls: Array<{ url: string, body: Record<string, unknown> }> = []
    vi.resetModules()
    vi.stubEnv('VITE_API_DOMAINS', 'sup')
    vi.stubGlobal('fetch', vi.fn(async (url: string, init?: RequestInit) => {
      const body = init?.body ? JSON.parse(String(init.body)) as Record<string, unknown> : {}
      calls.push({ url: String(url), body })
      // B8b 读端点壳: suppliers 走 GET /api/suppliers (bootstrap 轨退役)
      const data = String(url).endsWith('/api/suppliers') ? { rows: [apiRow()], hiddenColumns: {} } : apiRow()
      return { ok: true, json: async () => ({ code: 'OK', message: 'ok', data }) }
    }))
    const mod = await import('@/data/suppliers')
    await mod.ensureSuppliersBoot()
    return { mod, calls }
  }

  /** 后端 rewriteFiles 是「整组删了重写」⇒ change-submit 少带一个键就是抹掉那一组 */
  it('/change-submit 带齐六组，/save 一组都不带', async () => {
    const { mod, calls } = await apiTrack()
    const s = mod.SUPPLIERS.find((x) => x.id === 'S-0001')!
    const files = filesOf(s)
    files.taxFiles = [{ name: '完税.pdf', size: 812 }]

    calls.length = 0
    await mod.submitChangeReq(s.id, { ...draftFromSupplier(s), contacts: s.contacts, accounts: s.accounts, files })
    const submit = calls.at(-1)!.body
    for (const g of SUP_FILE_GROUPS) expect(Array.isArray(submit[g.k])).toBe(true)
    expect((submit.taxFiles as SupplierFile[])[0]).toMatchObject({ name: '完税.pdf', size: 812 })

    calls.length = 0
    await mod.saveSupplier(s.id, draftFromSupplier(s))
    const save = calls.at(-1)!.body
    for (const g of SUP_FILE_GROUPS) expect(g.k in save).toBe(false)
  })

  /** 真库链实测出来的形状：后端是 @NotBlank String req，传 code 会被 COMMON-0001 挡下 */
  it('/change-review 线上键是 req（不是本地变量名 code）', async () => {
    const { mod, calls } = await apiTrack()
    const s = mod.SUPPLIERS.find((x) => x.id === 'S-0001')!
    calls.length = 0
    await mod.reviewChangeReq(s.id, 'SRpjd2nkfh', 'confirm')
    // reason 是 F106 加的第四键（confirm 传空串、后端不写 note 列）；本用例钉的仍是 req 那一枚键名
    expect(calls.at(-1)).toEqual({
      url: '/api/supplier/change-review',
      body: { id: 'S-0001', req: 'SRpjd2nkfh', action: 'confirm', reason: '' },
    })
  })
})

describe('抽屉接线 (源码扫描，缺一处即红)', () => {
  const read = (rel: string): string => readFileSync(join(process.cwd(), rel), 'utf8')
  // F139: 抽屉本体已抽为 SupplierChangeDrawer.vue, 源码扫描跟过去 (断言内容不变)
  const drawer = read('src/components/SupplierChangeDrawer.vue')

  it('六组附件接线都在抽屉里（2026-11-02 提示文案精简：首填警示句已删）', () => {
    for (const needle of [
      'SUP_FILE_GROUPS', 'pickSupFile(', 'draftFiles[',
    ]) {
      expect(drawer, `抽屉缺少: ${needle}`).toContain(needle)
    }
  })

  it('附件只挂门户那条路：商务直改不带六组 (后端 /save 忽略，给了就是假闸口)', () => {
    expect(drawer).toMatch(/\.\.\.\(isSupplier \? \{ files: \{ \.\.\.draftFiles\.value \} \} : \{\}\)/)
  })
})
