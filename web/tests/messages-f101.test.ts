// @vitest-environment jsdom
// F101 · 顶栏铃铛由裸按钮改 BellPop 下拉 (照 SRC components/BellPop.vue:20-64)，主站壳与门户壳共用这一个组件。
// ① 浮层在任意页都拉得到数（壳子 onMounted 兜一次换水/播种子，不等人选进消息中心）；
// ② 头「消息」+ 最近 8 条 + 脚「查看全部消息」（2026-11-02 提示文案精简: 头部「按时间倒序」说明已删）；
// ③ 点条目＝先标已读再跳它的处理页，认不出的死链去消息中心；
// ④ 点外面关掉、点浮层内部不关；空表出「没有消息」；
// ⑤ 门户那份行形（PortalMsg）不用改组件就能喂进来 —— 共用的口径钉子。
import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest'
import { createPinia } from 'pinia'
import { createApp, h, type App as VueApp } from 'vue'

vi.hoisted(() => vi.stubEnv('VITE_API_DOMAINS', 'mock'))
import App from '@/App.vue'
import { router } from '@/router'
import BellPop from '@/components/BellPop.vue'
import { MSGS, seedMsgsIfEmpty, unreadCount, type Msg } from '@/data/messages'
import { hasRoute } from '@/utils/routes'
import { BELL_MAX, bellRows } from '@/biz/messages'
import { flushPromises } from './helpers/flushPromises'

function stubSession(): void {
  vi.stubGlobal('localStorage', {
    getItem: () => JSON.stringify({ user: 'bell_smoke', name: '铃铛冒烟账号' }),
    setItem: () => undefined,
    removeItem: () => undefined,
  })
}

let mounted: { app: VueApp, host: HTMLElement } | null = null

/** 'YYYY-MM-DD HH:mm:ss' 形式的「此刻减 mins 分钟」，与 relAt 的显示刻度同源 */
function minutesAgo(mins: number): string {
  const d = new Date(Date.now() - mins * 60_000)
  const p = (n: number): string => String(n).padStart(2, '0')
  return `${d.getFullYear()}-${p(d.getMonth() + 1)}-${p(d.getDate())} ${p(d.getHours())}:${p(d.getMinutes())}:${p(d.getSeconds())}`
}

function teardown(): void {
  mounted?.app.unmount()
  mounted?.host.remove()
  mounted = null
}

/** 挂主站壳并停在指定页 —— 默认工作台, 正因为不是消息中心, 才验得出「铃铛自己拉得到数」 */
async function mountShell(path = '/'): Promise<HTMLElement> {
  teardown()
  const app = createApp(App)
  app.use(createPinia())
  app.use(router)
  const host = document.createElement('div')
  document.body.appendChild(host)
  await router.replace(path)
  await router.isReady()
  app.mount(host)
  mounted = { app, host }
  // 壳子的消息数据层是延迟 import 的 (登录页不能被它拖累, 见 MainLayout 注释), 换水+播种子都在那条链上;
  // 模块 I/O 不在微任务链上, 轮询到 mock 种子真的落进 MSGS 才算挂好
  await vi.waitFor(() => {
    expect(MSGS.length).toBeGreaterThan(0)
  }, { timeout: 5000, interval: 20 })
  return host
}

async function flush(): Promise<void> {
  await flushPromises()
}

/** 等异步导航落地 (懒加载视图的模块 I/O 不在微任务链上, 宏任务排空赌不到 —— 轮询走 vi.waitFor) */
async function goTo(path: string): Promise<void> {
  await vi.waitFor(() => {
    expect(router.currentRoute.value.path).toBe(path)
  }, { timeout: 5000, interval: 20 })
}

function click(el: Element | undefined | null): void {
  el?.dispatchEvent(new MouseEvent('click', { bubbles: true }))
}

function pop(el: HTMLElement): HTMLElement | null {
  return el.querySelector('[data-test="bell-pop"]')
}

function items(el: HTMLElement): HTMLElement[] {
  return [...pop(el)?.querySelectorAll<HTMLElement>('[data-test="bell-item"]') ?? []]
}

const bellBtn = (el: HTMLElement): Element | null => el.querySelector('[data-test="bell-btn"]')

/** 直接喂组件一份门户行形 (PortalMsg 的字段集), 不挂门户 App —— 共用一个组件的最小证明 */
async function mountBellWith(rows: unknown[], onPick: (row: Msg) => void): Promise<HTMLElement> {
  teardown()
  const app = createApp({
    render: () => h(BellPop, { rows: rows as never, allPath: '/portal/messages', onPick: onPick as never, onClose: () => undefined }),
  })
  app.use(router)
  const host = document.createElement('div')
  document.body.appendChild(host)
  app.mount(host)
  mounted = { app, host }
  await flush()
  return host
}

beforeEach(() => {
  stubSession()
  MSGS.splice(0, MSGS.length)
  teardown()
})

afterEach(() => {
  teardown()
})

describe('铃铛与浮层形态', () => {
  it('未读点在任意页都亮；点开浮层出头、脚、条目，且取数与消息中心同一份排序（2026-11-02 提示文案精简：头部「按时间倒序」说明已删）', async () => {
    const el = await mountShell('/')
    expect(unreadCount.value).toBeGreaterThan(0)
    expect(pop(el)).toBeNull()
    click(bellBtn(el))
    await flush()
    const panel = pop(el)
    expect(panel).not.toBeNull()
    expect(panel?.textContent).toContain('消息')
    expect(panel?.textContent).toContain('查看全部消息')
    const got = items(el).map((i) => i.querySelector('div')?.textContent?.trim())
    expect(got[0]).toBe(bellRows(MSGS)[0]!.title)
    // 「{类型} · {时间}」副行逐字照 SRC .bs
    expect(items(el)[0]?.textContent).toContain(`${bellRows(MSGS)[0]!.type} · `)
    el.remove()
  })

  it('超过 8 条只出最近 8 条，且第 8 条之后不进浮层', async () => {
    seedMsgsIfEmpty()
    const extra: Msg[] = Array.from({ length: BELL_MAX + 4 }, (_, i) => ({
      id: 2_000_000_000_000 + i,
      type: '结算',
      title: `溢出条目 ${i}`,
      body: `正文 ${i}`,
      link: 'settle',
      to: ['bell_smoke'],
      at: `${BELL_MAX + 3 - i} 分钟前`,
      // 锚在「此刻减 N 分钟」而不是写死 10:0i —— 种子里最新一条是 2 小时前，
      // 合成行必须比它更新才排得到第一；写死时刻会让本例在每天中午后翻车。
      // i 越大越新（i=11 = 此刻），与下面「溢出条目 11 排第一、溢出条目 3 掉出前 8」同向。
      createdAt: minutesAgo(BELL_MAX + 3 - i),
      read: false,
    }))
    MSGS.push(...extra)
    const el = await mountShell('/')
    click(bellBtn(el))
    await flush()
    expect(items(el)).toHaveLength(BELL_MAX)
    expect(items(el)[0]?.textContent).toContain('溢出条目 11') // 最新那条 (此刻) 排第一
    expect(el.querySelector('[data-test="bell-pop"]')?.textContent).not.toContain('溢出条目 3')
    el.remove()
  })

  it('空表不崩，出「没有消息」', async () => {
    const el = await mountShell('/')
    MSGS.splice(0, MSGS.length)
    click(bellBtn(el))
    await flush()
    expect(items(el)).toHaveLength(0)
    expect(pop(el)?.textContent).toContain('没有消息')
    el.remove()
  })
})

describe('点条目：已读 + 跳转', () => {
  it('活链行点下去先转已读再跳目标实页，浮层同时收掉', async () => {
    const el = await mountShell('/')
    // 按数据分支挑行 (F100 探针纪律): 活链/死链各取当下真实存在的那条, 不钉死单号
    const target = MSGS.find((m) => m.link && hasRoute(m.link))!
    expect(target).toBeDefined()
    target.read = false
    const dest = (target.link.startsWith('/') ? target.link : `/${target.link}`).split('?')[0]
    click(bellBtn(el))
    await flush()
    const item = items(el).find((i) => i.textContent?.includes(target.title))!
    expect(item).toBeDefined()
    click(item)
    await goTo(dest)
    expect(router.currentRoute.value.path).toBe(dest)
    expect(target.read).toBe(true)
    expect(pop(el)).toBeNull()
    el.remove()
  })

  it('死链行（迁移前老消息）点下去去消息中心，不去白屏页', async () => {
    const el = await mountShell('/')
    const dead = MSGS.find((m) => m.link && !hasRoute(m.link))!
    expect(dead).toBeDefined()
    click(bellBtn(el))
    await flush()
    click(items(el).find((i) => i.textContent?.includes(dead.title)))
    await goTo('/messages')
    expect(router.currentRoute.value.path).toBe('/messages')
    el.remove()
  })

  it('脚「查看全部消息」跳消息中心', async () => {
    const el = await mountShell('/')
    click(bellBtn(el))
    await flush()
    click(pop(el)?.querySelector('[data-test="bell-all"]'))
    await goTo('/messages')
    expect(router.currentRoute.value.path).toBe('/messages')
    el.remove()
  })
})

describe('开合', () => {
  it('点外面关掉；点浮层里的空白处不关', async () => {
    const el = await mountShell('/')
    click(bellBtn(el))
    await flush()
    expect(pop(el)).not.toBeNull()

    const head = pop(el)?.querySelector('div') // 浮层标题条, 不是条目也不是脚钮
    click(head)
    await flush()
    expect(pop(el)).not.toBeNull()

    click(document.body)
    await flush()
    expect(pop(el)).toBeNull()

    click(bellBtn(el))
    await flush()
    expect(pop(el)).not.toBeNull()
    el.remove()
  })
})

describe('门户共用同一组件 (PortalMsg 行形直喂)', () => {
  it('门户那份行（type/body/createdAt）喂进来照渲染，点条目把该行交回壳子', async () => {
    const portalRows = [
      {
        id: 1,
        type: '公告',
        title: '信息变更已生效',
        body: 'SRmuawappa：主档已更新',
        link: '/portal/profile',
        at: '刚刚',
        createdAt: '2026-09-28 09:30:00',
        read: false,
      },
      {
        id: 2,
        type: '结算',
        title: '结算单已生成',
        body: 'B202609-01 待你上传盖章件与发票',
        link: '/portal/settle',
        at: '3 小时前',
        createdAt: '2026-09-28 12:30:00',
        read: true,
      },
    ]
    const picked: Array<{ id: number }> = []
    const el = await mountBellWith(portalRows, (row) => picked.push(row as unknown as { id: number }))
    expect(items(el).map((i) => i.querySelector('div')?.textContent?.trim())).toEqual(['结算单已生成', '信息变更已生效'])
    expect(items(el)[1]?.textContent).toContain('公告 · 刚刚')
    expect(items(el)[0]?.innerHTML).not.toContain('bg-down') // 已读行不给未读点
    click(items(el)[1])
    expect(picked.map((r) => r.id)).toEqual([1])
    el.remove()
  })
})
