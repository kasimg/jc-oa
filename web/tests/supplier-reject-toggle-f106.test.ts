// F106 供应商变更驳回必填原因 + 启用/停用要确认 (diff-R16 §3)
// 钉四件事: ① 三句措辞单源在数据层, 与 SRC 逐字 (驳回必填那句同时是后端 SUP-0010 的 message)
// ② 驳回**没原因就驳不掉**, 且拦下来时什么都没发生 (申请单仍在待商务确认、主档未动、库里没留痕)
// ③ 留痕串两轨同格式「已驳回 (单号) · 原因：xxx」; 原因另存申请单 rejectNote (后端 = sup_change_req.note)
// ④ 停/启用那一句确认按「下一个状态」给词与后果 —— 「不动已有历史、不顺手停门户账号」是商务的判据
import { afterEach, describe, expect, it, vi } from 'vitest'
import { readFileSync } from 'node:fs'
import { join } from 'node:path'

vi.hoisted(() => vi.stubEnv('VITE_API_DOMAINS', 'mock'))
import {
  REJECT_NOTE_FALLBACK,
  REJECT_REASON_MSG,
  SUPPLIERS,
  SUP_STATUS_CONSEQUENCE,
  reviewChangeReq,
  supStatusConfirm,
  type ChangeReq,
  type Supplier,
} from '@/data/suppliers'

// 宿主档 S-0030 (F104/F105 同一档: 联系人是合规 11 位号，改动前后都过得去校验)
const host = (): Supplier => SUPPLIERS.find((s) => s.id === 'S-0030')!
const seedReqs = JSON.parse(JSON.stringify(host().changeReqs)) as ChangeReq[]
const seedLogLen = host().logs.length

/** 摆一张待商务确认的合成申请单 (单号固定，判留痕串时才不用正则捞) */
function pendingReq(): Supplier {
  const s = host()
  s.changeReqs.push({
    id: 'SRf106test',
    at: '2026-09-30 10:00:00',
    by: s.name,
    state: '待商务确认',
    fields: [],
  })
  return s
}

function reqOf(s: Supplier): ChangeReq {
  return s.changeReqs.find((q) => q.id === 'SRf106test')!
}

afterEach(() => {
  const s = host()
  s.changeReqs.splice(0, s.changeReqs.length, ...JSON.parse(JSON.stringify(seedReqs)))
  s.logs.splice(seedLogLen)
})

describe('措辞单源', () => {
  it('驳回必填那句与后端 SUP-0010 的 message 逐字同句', () => {
    // SRC SupplierDetail.vue:270 `aerr.value = '驳回要写明原因，让供应商知道该改什么'`
    expect(REJECT_REASON_MSG).toBe('驳回要写明原因，让供应商知道该改什么')
    // 兜底话只在历史单上出现 (SRC biz/supplier.js:85)
    expect(REJECT_NOTE_FALLBACK).toBe('商务驳回，变更不生效')
  })

  it('停/启用两句后果文案各只留一句动作后果（2026-11-02 提示文案精简）', () => {
    expect(SUP_STATUS_CONSEQUENCE['停用']).toBe('停用后这家不再出现在新项目、结算的候选里；已有的项目、结算与历史记录不受影响。')
    expect(SUP_STATUS_CONSEQUENCE['启用']).toBe('启用后这家会重新出现在候选里，可以被加进新项目并参与结算。')
  })

  it('supStatusConfirm 按「下一个状态」给词与后果 (当前停用 ⇒ 问的是启用)', () => {
    expect(supStatusConfirm('启用')).toEqual({ word: '停用', consequence: SUP_STATUS_CONSEQUENCE['停用'] })
    expect(supStatusConfirm('停用')).toEqual({ word: '启用', consequence: SUP_STATUS_CONSEQUENCE['启用'] })
  })
})

describe('mock 轨驳回动作', () => {
  it('不带原因驳不掉, 且拦下来时什么都没发生', async () => {
    const s = pendingReq()
    const nameBefore = s.name
    await expect(reviewChangeReq(s.id, 'SRf106test', 'reject')).rejects.toThrow(REJECT_REASON_MSG)
    // 纯空格同样拦: 前端 trim 与后端 SUP-0010 同口径
    await expect(reviewChangeReq(s.id, 'SRf106test', 'reject', '   ')).rejects.toThrow(REJECT_REASON_MSG)
    expect(reqOf(s)).toMatchObject({ state: '待商务确认' })
    expect(reqOf(s).rejectNote).toBeUndefined()
    expect(s.name).toBe(nameBefore)
    expect(s.logs).toHaveLength(seedLogLen)
  })

  it('带原因才放行: 申请单出 rejectNote、留痕与后端同格式', async () => {
    const s = pendingReq()
    await reviewChangeReq(s.id, 'SRf106test', 'reject', '营业执照已过期，请补一季度新的材料')
    expect(reqOf(s)).toMatchObject({ state: '已驳回', rejectNote: '营业执照已过期，请补一季度新的材料' })
    expect(s.logs.at(-1)).toMatchObject({
      field: '变更申请',
      to: '已驳回 (SRf106test) · 原因：营业执照已过期，请补一季度新的材料',
    })
  })

  it('原因首尾空格收掉再落 (留痕里不出现「原因： 　」这种)', async () => {
    const s = pendingReq()
    await reviewChangeReq(s.id, 'SRf106test', 'reject', '  号码少一位  ')
    expect(reqOf(s).rejectNote).toBe('号码少一位')
    expect(s.logs.at(-1)?.to).toBe('已驳回 (SRf106test) · 原因：号码少一位')
  })

  it('confirm 不收原因也不写 rejectNote (后端 confirm 分支同样不碰 note 列)', async () => {
    const s = pendingReq()
    await reviewChangeReq(s.id, 'SRf106test', 'confirm', '确认时带一句也不该落')
    expect(reqOf(s)).toMatchObject({ state: '已生效' })
    expect(reqOf(s).rejectNote).toBeUndefined()
  })
})

describe('API 轨线上形状', () => {
  const calls: Array<{ url: string, body?: unknown }> = []

  function fakeFetch(rows: Supplier[]): ReturnType<typeof vi.fn> {
    return vi.fn(async (url: string, init?: RequestInit) => {
      calls.push({ url, body: init?.body ? JSON.parse(String(init.body)) : undefined })
      // B8b 读端点壳: suppliers 走 GET /api/suppliers (bootstrap 轨退役)
      if (url.endsWith('/api/suppliers')) {
        return { ok: true, json: async () => ({ code: 'OK', message: 'ok', data: { rows, hiddenColumns: {} } }) }
      }
      return { ok: true, json: async () => ({ code: 'OK', message: 'ok', data: rows[0] }) }
    })
  }

  async function importApiTrack(): Promise<typeof import('@/data/suppliers')> {
    vi.resetModules()
    vi.stubEnv('VITE_API_DOMAINS', 'sup')
    vi.stubGlobal('fetch', fakeFetch([{ id: 'S-0001', name: '数点科技有限公司', changeReqs: [], logs: [] } as unknown as Supplier]))
    const mod = await import('@/data/suppliers')
    await mod.ensureSuppliersBoot()
    calls.length = 0
    return mod
  }

  afterEach(() => {
    vi.unstubAllGlobals()
    vi.unstubAllEnvs()
    vi.resetModules()
  })

  it('reject 上送 {id, req, action, reason} —— 线上键是 req 不是 code, 原因随 reason 走', async () => {
    const mod = await importApiTrack()
    await mod.reviewChangeReq('S-0001', 'SRf106api', 'reject', '  换一张近的执照  ')
    const sent = calls.find((c) => c.url.endsWith('/api/supplier/change-review'))?.body
    expect(sent).toEqual({ id: 'S-0001', req: 'SRf106api', action: 'reject', reason: '换一张近的执照' })
  })

  it('API 轨同样在前端就拦空原因 (不发请求: 后端 SUP-0010 是最后那道不是唯一那道)', async () => {
    const mod = await importApiTrack()
    await expect(mod.reviewChangeReq('S-0001', 'SRf106api', 'reject', ' ')).rejects.toThrow(REJECT_REASON_MSG)
    expect(calls.some((c) => c.url.endsWith('/api/supplier/change-review'))).toBe(false)
  })
})

describe('视图不自拟第二遍 (源码扫描)', () => {
  // 2026-10-14 巨页拆分: 信息变更页签抽到 SupplierChangeTab, 扫描面=view+组件并集 (文案单源钉照旧)
  const view = ['src/views/supplier/index.vue', 'src/components/SupplierChangeTab.vue']
    .map((f) => readFileSync(join(process.cwd(), f), 'utf8')).join('')

  it('必填句与后果句都从数据层导入, 视图里没有第二份', () => {
    expect(view).toContain('REJECT_REASON_MSG')
    expect(view).toContain('supStatusConfirm')
    expect(view).toContain('REJECT_NOTE_FALLBACK')
    // 流转节点 note 与抽屉基础信息区读 rejectNote 并兜底, 不印空白 (2026-10-16 改版后同一口径)
    expect(view).toMatch(/rejectNote \|\| REJECT_NOTE_FALLBACK/)
  })

  it('点一下直接驳回那条路已废 (原 rejectReq 与单形态 confirmTarget 都不在场)', () => {
    expect(view).not.toMatch(/function rejectReq/)
    expect(view).not.toMatch(/confirmTarget/)
    // 2026-10-16 改版: 驳回钮迁抽屉 footer, 挂在 cur 上仍必须经 F106 弹窗收原因
    expect(view).toMatch(/openReqAct\(cur, false\)/)
  })

  it('停/启用要点开确认才翻, 取消那句是「再想想」不是「取消」', () => {
    expect(view).toMatch(/@click="openStatusConfirm"/)
    expect(view).toMatch(/再想想/)
  })

  it('详情抽屉收编通用壳与统一审批流 (2026-10-16 改版): Drawer + ApprovalFlow 在场, 自绘时间线不在场', () => {
    const tab = readFileSync(join(process.cwd(), 'src/components/SupplierChangeTab.vue'), 'utf8')
    expect(tab).toContain('import Drawer from \'@/components/Drawer.vue\'')
    expect(tab).toContain('import ApprovalFlow from \'@/components/ApprovalFlow.vue\'')
    // 缩水时间线已删: 那套自绘节点结构只许活在 ApprovalFlow 一份渲染里
    expect(tab).not.toContain('class="afl"')
    expect(tab).not.toMatch(/afl-/)
  })

  it('详情抽屉的 × 必须能关: 壳只 emit close, v-model:open 接不到 —— @close 漏挂 = 死钮 (2026-10-19 走查实撞)', () => {
    const tab = readFileSync(join(process.cwd(), 'src/components/SupplierChangeTab.vue'), 'utf8')
    expect(tab).toMatch(/<Drawer[\s\S]{0,200}@close="detailOpen = false"/)
  })

  it('审批人账号喂进流程流转 (V61): acct 从 reviewedByAcct 来, 「（—）」占位不在场', () => {
    const tab = readFileSync(join(process.cwd(), 'src/components/SupplierChangeTab.vue'), 'utf8')
    expect(tab).toMatch(/acct: reviewed \? q\.reviewedByAcct \|\| undefined : undefined/)
    // 顶部信息卡纯姓名保持不动 (最小面): 审批人那格不许带账号括号
    // 供应商形态该格显「我方」(不输内部审批人账号)，主站形态仍为纯姓名
    expect(view).toMatch(/审批人<\/span>\s*<span class="text-ink">\{\{ isSupplier \? '我方' : cur\.reviewedBy \}\}/)
  })

  it('空原因的红字在人开始补字时让路 (否则写着写着还挂着一句「要写明原因」)', () => {
    // 证据图 local-f106-reject-required.png 首轮拍到的正是「已填了原因、红字还在」
    expect(view).toMatch(/<OaTextarea[\s\S]{0,300}@input="reqErr = ''"/)
  })
})
