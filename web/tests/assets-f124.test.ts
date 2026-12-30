// 固定资产删除护栏与终态流转保真单测 (F124, diff-R16-fallback-sweep §9 · SRC biz/assets.js:45-49,76-83,214-224 / Assets.vue:263-301,508-513)
// 覆盖: assetCanDelete 拦截文案逐字 (有流转记录; 已审核腿 AS5 已下线) / 删除弹窗标题·正文·ok 文案逐字 (扫描钉) /
//       行按钮走 askDel 拦截。领用护栏 assetCanIssue 与 FLOW_ACTIONS 动作面已随 2026-10-20
//       手工流转弹窗退役删除 (流转登记一律走申请单钩子, 状态守卫在服务端 AssetKindEnum.allowedFrom)。
import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest'

vi.hoisted(() => vi.stubEnv('VITE_API_DOMAINS', 'mock'))
import { readFileSync } from 'node:fs'
import {
  ASSET_ITEMS,
  ASSET_LOGS,
  assetCanDelete,
  removeAsset,
  type AssetItem,
} from '@/data/assets'

const VIEW = readFileSync('src/views/assets/index.vue', 'utf8')

/** 会话存根: sessionName() 读 localStorage, node 环境没有, 统一 stub */
function stubSession(): void {
  vi.stubGlobal('localStorage', {
    getItem: () => JSON.stringify({ user: 'admin', name: '管理员' }),
    setItem: () => undefined,
    removeItem: () => undefined,
  })
}

const byId = (id: string): AssetItem => ASSET_ITEMS.find((x) => x.id === id) as AssetItem

// 原始种子在模块加载时固化一次; afterEach 整体还原 (mock 写函数原地 mutate 共享数组)
const PRISTINE_ITEMS: AssetItem[] = JSON.parse(JSON.stringify(ASSET_ITEMS))
const PRISTINE_LOGS = JSON.parse(JSON.stringify(ASSET_LOGS))

beforeEach(() => {
  stubSession()
})
afterEach(() => {
  ASSET_ITEMS.splice(0, ASSET_ITEMS.length, ...JSON.parse(JSON.stringify(PRISTINE_ITEMS)))
  ASSET_LOGS.splice(0, ASSET_LOGS.length, ...JSON.parse(JSON.stringify(PRISTINE_LOGS)))
  vi.unstubAllGlobals()
})

describe('删除护栏 assetCanDelete (SRC biz/assets.js:214-224 文案逐字)', () => {
  it('有流转记录: 「有 N 条流转记录，删掉之后这些记录会指向一件不存在的资产 —— 报废请走「资产报废申请」，不要删台账」', () => {
    const c = assetCanDelete(byId('AS0001')) // 4 条流转
    expect(c.ok).toBe(false)
    expect(c.why).toBe('「荣耀笔记本电脑」有 4 条流转记录，删掉之后这些记录会指向一件不存在的资产 —— 报废请走「资产报废申请」，不要删台账')
  })
  it('无流转记录: 放行 (AS5 后只剩流转一条硬闸, 种子已审核档也照删)', () => {
    expect(assetCanDelete(byId('01-04-2026-00001')).ok).toBe(true)
  })
})

describe('删除台账不级联流转日志 (SRC Assets.vue:263-264 只增不改)', () => {
  it('removeAsset 后日志保留 (页面上有日志的档已被 assetCanDelete 拦下)', () => {
    removeAsset('AS0001')
    expect(byId('AS0001')).toBeUndefined()
    expect(ASSET_LOGS.filter((l) => l.assetId === 'AS0001')).toHaveLength(4)
  })
})

describe('删除弹窗与拦截接线 (SRC Assets.vue:266-279,295-301,508-513 扫描钉)', () => {
  it('弹窗标题「删除这条台账」+ ok「确认删除」走 ConfirmBox (K2: 危险钮 danger 样式归壳)', () => {
    expect(VIEW).toContain('删除这条台账')
    expect(VIEW).toContain('确认删除')
    expect(VIEW).toContain('<ConfirmBox')
    expect(VIEW).toContain('@ok="confirmDelete"')
  })
  it('正文只留一句后果「台账删掉之后不可恢复」(2026-11-02 提示文案精简: 编号不重发/报废指引解释分句退役)', () => {
    expect(VIEW).toContain('台账删掉之后不可恢复')
  })
  it('行删除按钮走 askDel 拦截 (err toast 不开窗), 不再直开弹窗', () => {
    // 刀3批3 迁 OaTable: 行钮收编 actions 列, askDel 经 act 分派 (词面 @click 随壳退役)
    expect(VIEW).toContain('askDel(a)')
    expect(VIEW).not.toContain('@click="delFor = a"')
    expect(VIEW).toContain("toast(c.why ?? '', 'err')")
  })
  it('删除成功 toast「已删除「{名}」」', () => {
    expect(VIEW).toContain('toast(`已删除「${name}」`)')
  })
  it('手工流转入口已退役: 行内无「流转」钮、抽屉无「登记流转」', () => {
    expect(VIEW).not.toContain('>流转<')
    expect(VIEW).not.toContain('登记流转')
    expect(VIEW).not.toContain('AssetFlowModal')
  })
})
