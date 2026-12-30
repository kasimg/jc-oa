// @vitest-environment jsdom
// 填报总览页 (刀A-2, 2026-11-12) 关键行为渲染契约:
// ① 组头=任务段 (名/态/已报·预估·保底副行) + 行=人×任务 (四列汇总);
// ② 点行展开迷你矩阵 (区间逐日 OaEditableCell, 格级保存走 /task/daily 传 empId 代改);
// ③ 已点结月锁灰 (locked 格不进编辑);
// ④ 点结 = 定稿核对弹窗 (settle-recon 全员×日矩阵 + Σ量/超量 + 考勤未落档警示 + 确认点结)。
// 挂法照 workreport-view.test: KeepAlive 宿主壳 (onActivated 首挂即触发进页拉数据) +
// vue-router 桩 (页吃 useRoute/useRouter); 日期夹具随当前月动态生成 (默认筛选区间 = 当月全月)。
import { describe, expect, it, vi, beforeAll, afterAll } from 'vitest'
vi.hoisted(() => vi.stubEnv('VITE_API_DOMAINS', ''))
vi.mock('@/api/http', () => ({
  get: vi.fn(),
  post: vi.fn(),
}))

/** vue-router 桩的参数位 (hoisted 共享; 用例改 params 模拟预警条带 taskId 跳转) */
const state = vi.hoisted(() => ({ params: {} as Record<string, string | string[]> }))
vi.mock('vue-router', () => ({
  useRoute: () => ({ params: state.params, name: 'base-fill-overview', fullPath: '/base-fill' }),
  useRouter: () => ({ replace: () => {}, push: () => {} }),
  RouterLink: { template: '<a><slot /></a>' },
}))

import { createApp, h, KeepAlive, nextTick } from 'vue'
import type { App } from 'vue'
import { flushPromises } from './helpers/flushPromises'
import BaseFillOverview from '@/views/base-fill/index.vue'
import { createPinia } from 'pinia'
import { get, post } from '@/api/http'

const getMock = vi.mocked(get)
const postMock = vi.mocked(post)
const ok = <T,>(data: T): { code: string, message: string, data: T } => ({ code: 'OK', message: 'ok', data })

const SESSION = { user: 'wangleader', name: '王 leader', role: '任务负责人', can: ['basetask.member'] }
beforeAll(() => {
  localStorage.setItem('oa-copy.session', JSON.stringify(SESSION))
})
afterAll(() => {
  localStorage.removeItem('oa-copy.session')
})

/** 当前月夹具 (默认筛选区间 = 当月月初~月末) */
const NOW = new Date()
const YM = `${NOW.getFullYear()}-${String(NOW.getMonth() + 1).padStart(2, '0')}`
const DIM = new Date(NOW.getFullYear(), NOW.getMonth() + 1, 0).getDate()
const D_FILLED = `${YM}-02`
const D_LOCKED = `${YM}-03`

/** 真实进页链路: KeepAlive 宿主壳挂页 (onActivated 首挂即触发 → 进页拉数据) */
async function mountPage(taskId = ''): Promise<{ app: App, el: HTMLDivElement }> {
  state.params = taskId ? { taskId } : {}
  const app = createApp({ render: () => h(KeepAlive, null, { default: () => h(BaseFillOverview as never) }) })
  app.use(createPinia())
  const el = document.createElement('div')
  document.body.appendChild(el)
  app.mount(el)
  await nextTick()
  return { app, el }
}
function teardown(m: { app: App, el: HTMLDivElement }): void {
  m.app.unmount()
  m.el.remove()
  document.body.innerHTML = ''
}
async function tick(): Promise<void> {
  await flushPromises()
  await nextTick()
}

const OVERVIEW_ROW = {
  task: {
    id: 7, projectCode: 'P1', projectName: '项目甲', baseId: 3, baseName: '基地甲',
    title: '项目甲×基地甲 语音转写', status: 1, statusText: '进行中', comboText: '语音转写/条',
    floorQty: '10', estQty: '500', leaderName: '王 leader', memberCount: 2, settledMonths: 0, remark: '',
  },
  totalQty: '135',
  members: [
    {
      empId: 101, empName: '张三', filledDays: 2, missingDays: 1, totalQty: '80', editCount: 3,
      dailies: [
        { date: D_FILLED, qty: '45', locked: false },
        { date: D_LOCKED, qty: '35', locked: true },
      ],
    },
    { empId: 102, empName: '李四', filledDays: 1, missingDays: 2, totalQty: '55', editCount: 0, dailies: [] },
  ],
}

const RECON_ROW = {
  empId: 101, empName: '张三', filledDays: 2, missingDays: 0, totalQty: '80', editCount: 3,
  overQty: '60', attendDays: null,
  dailies: OVERVIEW_ROW.members[0]?.dailies ?? [],
}

function stubReads(): void {
  getMock.mockImplementation(async (url: string) => {
    if (String(url).startsWith('/base/fill-overview')) return ok({ rows: [OVERVIEW_ROW], hiddenColumns: {} })
    if (String(url).startsWith('/base/settle-recon')) {
      return ok({ rows: [RECON_ROW], task: OVERVIEW_ROW.task, ym: YM, settled: false, floorQty: '10' })
    }
    return ok({ rows: [], hiddenColumns: {} })
  })
  postMock.mockResolvedValue(ok({ id: 1 }))
}

async function click(m: { el: HTMLDivElement }, t: string, nth = 0): Promise<void> {
  // 行钮是图标方钮 (列表优化刀 2026-11-12): 全称文案落 aria-label, 与文字钮双通道匹配
  const hits = [...m.el.querySelectorAll('button')].filter((b) => b.textContent?.trim() === t || b.getAttribute('aria-label') === t)
  const b = hits.at(nth)
  if (!b) throw new Error(`找不到按钮「${t}」; 实有: ${[...m.el.querySelectorAll('button')].map((x) => x.textContent?.trim() || x.getAttribute('aria-label')).join(' / ')}`)
  b.click()
  await tick()
}

describe('填报总览页', () => {
  it('组头=任务段 (名/态/已报·预估·保底副行), 行=人×任务四列汇总', async () => {
    getMock.mockReset()
    stubReads()
    const m = await mountPage()
    await tick()

    expect(m.el.textContent).toContain('项目甲×基地甲 语音转写')
    expect(m.el.textContent).toContain('进行中')
    expect(m.el.textContent).toContain('已报 135 · 预估 500 · 保底 10/日')
    expect(m.el.textContent).toContain('张三')
    expect(m.el.textContent).toContain('李四')
    const numCells = [...m.el.querySelectorAll('td.num')].map((c) => c.textContent?.trim())
    expect(numCells).toContain('2') // 张三填报天数
    expect(numCells).toContain('1') // 张三缺填天数
    expect(numCells).toContain('80') // 张三合计量
    expect(numCells).toContain('3') // 张三修改次数
    teardown(m)
  })

  it('点「展开」出区间逐日迷你矩阵; 已点结格锁灰; 改格保存走 /task/daily 传 empId 代改', async () => {
    getMock.mockReset()
    stubReads()
    const m = await mountPage()
    await tick()
    postMock.mockClear()

    await click(m, '展开') // 第一行 = 张三 (组头行无展开钮, 成员行才有)
    const matrix = m.el.querySelector('.oa-scroll .flex.min-w-max')
    expect(matrix).not.toBeNull()
    // 区间逐日铺 (默认当月月初~月末), 有量格显值
    const dayCells = matrix?.querySelectorAll('.oa-ecell') ?? []
    expect(dayCells.length).toBe(DIM)
    expect(dayCells[1]?.textContent).toContain('45') // 当月 2 日
    // 已点结格锁灰 (当月 3 日 locked)
    expect(dayCells[2]?.classList.toString()).toContain('locked')
    // 锁格不进编辑: 点击不出 input
    ;(dayCells[2] as HTMLElement).click()
    await nextTick()
    expect(dayCells[2]?.querySelector('input')).toBeNull()
    // 未锁格点开就地 input, 改值回车保存
    ;(dayCells[1] as HTMLElement).click()
    await nextTick()
    const input = dayCells[1]?.querySelector<HTMLInputElement>('input')
    expect(input).not.toBeNull()
    input!.value = '50'
    input!.dispatchEvent(new Event('input'))
    input!.dispatchEvent(new KeyboardEvent('keydown', { key: 'Enter' }))
    await tick()

    const [path, body] = postMock.mock.calls.find((c) => c[0] === '/base/task/daily') ?? []
    expect(path).toBe('/base/task/daily')
    expect(body).toMatchObject({ taskId: 7, empId: 101, reportDate: D_FILLED, qty: 50 })
    teardown(m)
  })

  it('点结弹窗 = 定稿核对: 全员×日矩阵 + Σ量/超量列 + 考勤未落档警示 + 确认点结走既有端点', async () => {
    getMock.mockReset()
    stubReads()
    const m = await mountPage()
    await tick()

    await click(m, '点结')
    expect(m.el.textContent).toContain('当月Σ量')
    expect(m.el.textContent).toContain('超量')
    expect(m.el.textContent).toContain('考勤对账')
    expect(m.el.textContent).toContain('考勤未落档') // attendDays null 显式警示
    expect(m.el.textContent).toContain('80')
    expect(m.el.textContent).toContain('60')
    postMock.mockClear()
    await click(m, '确认点结')

    const [path, body] = postMock.mock.calls.at(0) ?? []
    expect(path).toBe('/base/task/settle')
    expect(body).toEqual({ taskId: 7, ym: YM })
    teardown(m)
  })

  it('任务筛选来自路由参数 (:taskId 预选), 查询带 taskId', async () => {
    getMock.mockReset()
    stubReads()
    const m = await mountPage('7')
    await tick()

    expect(String(getMock.mock.calls.at(0)?.[0])).toContain('taskId=7')
    teardown(m)
  })
})
