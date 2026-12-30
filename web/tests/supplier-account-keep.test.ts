// 供应商门户保存不得抹掉备用收款账户 (2026-11-27 供应商演示数据刀带出的既有丢数据路径)。
// 抽屉只编辑第一条账户 (SupplierAccountFields 四格)，但后端 rewriteAccounts 是整组重写：
// 请求只带一条 = 把载体 extraAccounts 清空。云标的「招商银行 7712…」就是这么丢的。
// 钉两件事: ① 供应商形态提交把 accounts[1..] 原样随行；② 第一条仍是表单里的编辑值 (def 沿用现档)。
// fetch 假后端必须建在 hoisted —— supStore 在模块加载时就发 bootstrap 预取，晚于 import 的桩会漏。
// @vitest-environment jsdom
import { afterEach, beforeAll, describe, expect, it, vi } from 'vitest'
import { createPinia } from 'pinia'
import { createApp, nextTick, type App as VueApp } from 'vue'

const h = vi.hoisted(() => {
  vi.stubEnv('VITE_API_DOMAINS', 'sup')
  const second = { bank: '招商银行成都分行', bankNo: '308651000123', acct: '7712000000003345', holder: '成都云标数据服务有限公司', def: false }
  /** 一条能原样通过 draftErrs 的启用档 (值取修复后的云标演示档) */
  const row = (): Record<string, unknown> => ({
    id: 'S-0004',
    name: '成都云标数据服务有限公司',
    status: '启用',
    type: '企业',
    cat: '标注团队',
    overseas: false,
    legal: '张云',
    regAddr: '中国/四川省/成都市',
    addrDetail: '高新区天府三街 88 号',
    capital: 500,
    foundedAt: '2016-03-11',
    firstCoop: '2021-04-02',
    lastRevenue: 0,
    revShare: '35',
    people: 120,
    usci: '91510100MA6C7T2X3B',
    licenseExp: '2031-05-12',
    special: true,
    taxRate: '6%',
    agreement: true,
    credit: 'A',
    agreementNo: 'KJ-2023-0412',
    agreementSignedOn: '2026-11-12',
    legalIdNo: '510124198203124525',
    legalIdExp: '',
    idType: '',
    idNo: '510124198203124525',
    idExp: '',
    creditExp: '',
    tags: [],
    contacts: [
      { name: '张云', title: '总经理', phone: '13800006677', email: 'zhang@ybdata.cn', wechat: 'zhangyun', role: '主对接人', main: true },
      { name: '刘珊', title: '商务', phone: '13900001122', email: 'liu@ybdata.cn', wechat: 'liushan', role: '备用对接人', main: false },
    ],
    accounts: [
      { bank: '工商银行成都分行', bankNo: '102651000123', acct: '4402200000009981', holder: '成都云标数据服务有限公司', def: true },
      { ...second },
    ],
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
    createdAt: '2026-05-18 15:02:00',
  })
  const calls: Array<{ url: string, body: Record<string, unknown> }> = []
  vi.stubGlobal('fetch', vi.fn(async (url: string, init?: RequestInit) => {
    const body = init?.body ? JSON.parse(String(init.body)) as Record<string, unknown> : {}
    calls.push({ url: String(url), body })
    const path = String(url)
    const data = path.endsWith('/api/suppliers')
      ? { rows: [row()], hiddenColumns: {} }
      : path.includes('/api/portal/draft') ? null : row()
    return { ok: true, json: async () => ({ code: 'OK', message: 'ok', data }) }
  }))
  return { row, second, calls }
})

import SupplierChangeDrawer from '@/components/SupplierChangeDrawer.vue'
import { ensureSuppliersBoot, SUPPLIERS } from '@/data/suppliers'

let mounted: { app: VueApp, host: HTMLElement } | null = null

function unmount(): void {
  mounted?.app.unmount()
  mounted?.host.remove()
  mounted = null
}

beforeAll(() => {
  // jsdom 没有布局, revealFirstErr 的滚动只能打桩 (真浏览器有)
  Element.prototype.scrollIntoView = (): void => {}
  localStorage.clear()
})

describe('供应商形态提交的收款账户集合', () => {
  afterEach(() => {
    unmount()
    vi.unstubAllGlobals()
  })

  it('只编辑第一条时, 备用账户原样随行 (不被整组重写抹掉)', async () => {
    await ensureSuppliersBoot()
    const s = SUPPLIERS.find((x) => x.id === 'S-0004')
    expect(s).toBeDefined()
    h.calls.length = 0

    const app = createApp(SupplierChangeDrawer, { s, forSupplier: true })
    app.use(createPinia())
    const host = document.createElement('div')
    document.body.appendChild(host)
    app.mount(host)
    mounted = { app, host }
    await nextTick()
    await nextTick()

    const submit = [...host.querySelectorAll('button')].find((b) => b.textContent?.includes('提交变更申请'))
    expect(submit).toBeDefined()
    submit!.click()
    await vi.waitFor(() => {
      expect(h.calls.some((c) => c.url.endsWith('/api/supplier/change-submit'))).toBe(true)
    }, { timeout: 5000 })
    const body = h.calls.find((c) => c.url.endsWith('/api/supplier/change-submit'))!.body
    expect(body.accounts).toEqual([
      { bank: '工商银行成都分行', bankNo: '102651000123', acct: '4402200000009981', holder: '成都云标数据服务有限公司', def: true, remark: '' },
      { ...h.second, remark: '' },
    ])
  })
})