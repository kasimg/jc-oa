// @vitest-environment jsdom
// OPT-04「去处理」直达契约 (借鉴 SRC/pages/Messages.vue:26-60,139-176 + biz/notify.js link 生产者):
// ① 数据层 mock 轨播种子 (只播一次/不覆盖已有行), 种子 link 与真实路由和演示档案对齐;
// ② hasRoute 认路兜底 (裸路径可解析、占位页/通配兜底/未注册路径判死链);
// ③ 视图渲染: 活链出「去处理」按钮、死链不出按钮 (2026-11-02 提示文案精简: 死链兜底句已删), 点击先标已读再跳。
import { beforeEach, describe, expect, it, vi } from 'vitest'
import { createPinia } from 'pinia'
import { createApp } from 'vue'

vi.hoisted(() => vi.stubEnv('VITE_API_DOMAINS', 'mock'))
import App from '@/App.vue'
import { router } from '@/router'
import { MSGS, markRead, publishNotice, seedMsgsIfEmpty, unreadCount } from '@/data/messages'
import { REIMBURSEMENTS } from '@/data/reimbursements'
import { hasRoute } from '@/utils/routes'
import { flushPromises } from './helpers/flushPromises'

function stubSession(): void {
  vi.stubGlobal('localStorage', {
    getItem: () => JSON.stringify({ user: 'msg_smoke', name: '消息冒烟账号' }),
    setItem: () => undefined,
    removeItem: () => undefined,
  })
}

beforeEach(() => {
  stubSession()
  MSGS.splice(0, MSGS.length)
})

describe('hasRoute 路由存在性兜底', () => {
  it('裸路径 (SRC link 约定) 与带 query 的实页判活; 占位页/通配兜底/未注册路径判死', () => {
    const reim = REIMBURSEMENTS.find((r) => r.state === '待财务审批')
    expect(reim).toBeDefined()
    expect(hasRoute('messages')).toBe(true)
    expect(hasRoute(`reim?doc=${reim?.id}`)).toBe(true)
    expect(hasRoute('/settle')).toBe(true)
    expect(hasRoute('')).toBe(false)
    expect(hasRoute('hr')).toBe(false) // 人事域已剪切: 命中通配 redirect, 不算实页
    expect(hasRoute('rd')).toBe(false) // 菜单在、页是占位: 点了进占位页不算直达
    expect(hasRoute('no-such-page')).toBe(false)
  })
})

describe('mock 轨演示种子', () => {
  it('播一次填 MSGS, 再播不覆盖已有行; 发布动作与种子共存', async () => {
    seedMsgsIfEmpty()
    const n = MSGS.length
    expect(n).toBeGreaterThan(3)
    expect(unreadCount.value).toBeGreaterThan(0)
    seedMsgsIfEmpty()
    expect(MSGS).toHaveLength(n)
    await publishNotice('全员大会', '周五 15:00')
    expect(MSGS).toHaveLength(n + 1)
  })

  it('已有行 (如刚发布的公告) 时不播种子', () => {
    MSGS.push({ id: 'x1', type: 'notice_broadcast', title: '甲', body: '', link: '', to: ['msg_smoke'], at: '刚刚', createdAt: '2026-09-26 10:00:00', read: false })
    seedMsgsIfEmpty()
    expect(MSGS).toHaveLength(1)
  })

  it('种子逐条对齐生产者: 报销行 link 携真实单号, 死链只保留刻意的那一条', () => {
    const reim = REIMBURSEMENTS.find((r) => r.state === '待财务审批')!
    seedMsgsIfEmpty()
    const reimRow = MSGS.find((m) => m.link.startsWith('reim'))
    expect(reimRow?.link).toBe(`reim?doc=${reim.id}`)
    expect(reimRow?.body).toContain(reim.id)
    expect(MSGS.some((m) => m.link === 'ap')).toBe(true) // 付款待办行 (SRC paidNotices 两类之一)
    const dead = MSGS.filter((m) => m.link && !hasRoute(m.link))
    expect(dead).toHaveLength(1) // 只允许那条刻意保留的死链
    expect(dead[0]?.link).toBe('hr')
    for (const m of MSGS) {
      expect(m.at).toBeTruthy()
      expect(m.to).toEqual(['消息冒烟账号'])
    }
  })

  it('markRead 只置对应一行, 未知 id 不炸 (async 接真后 mock 轨仍是本地置态)', async () => {
    seedMsgsIfEmpty()
    const row = MSGS.find((m) => !m.read)!
    const before = unreadCount.value
    await markRead(row.id)
    expect(row.read).toBe(true)
    expect(unreadCount.value).toBe(before - 1)
    await expect(markRead('nope')).resolves.toBeUndefined()
  })
})

describe('消息中心视图「去处理」', () => {
  async function mountMessages(): Promise<HTMLElement> {
    const app = createApp(App)
    app.use(createPinia())
    app.use(router)
    const el = document.createElement('div')
    document.body.appendChild(el)
    await router.push('/messages')
    await router.isReady()
    app.mount(el)
    await flushPromises() // 等 onMounted 的 ensureMsgsBoot().then(seed)
    return el
  }

  it('列表行不再挂行内动作钮 (动作归抽屉); 死链行与活链行都可点开抽屉', async () => {
    const el = await mountMessages()
    // 页面模板统一刀1: 行级动作收进抽屉, 列表行内零 button (整行 rowClick 开详情)
    expect([...el.querySelectorAll('[data-test="msg-row"] button')]).toHaveLength(0)
    const dead = [...el.querySelectorAll('[data-test="msg-row"]')].find((d) => d.textContent?.includes('迁移前老消息'))
    expect(dead).toBeDefined()
    el.remove()
  })

  it('点行开抽屉, 抽屉「去处理」先标已读再跳目标实页', async () => {
    const el = await mountMessages()
    const reim = REIMBURSEMENTS.find((r) => r.state === '待财务审批')!
    const row = MSGS.find((m) => m.link === `reim?doc=${reim.id}`)!
    expect(row.read).toBe(false)
    const host = [...el.querySelectorAll('[data-test="msg-row"]')].find((d) => d.textContent?.includes(reim.id))
    host!.dispatchEvent(new MouseEvent('click', { bubbles: true }))
    await flushPromises()
    const drawer = el.querySelector('.fixed.inset-0') as HTMLElement
    const btn = [...drawer.querySelectorAll('button')].find((b) => b.textContent?.includes('去处理'))
    expect(btn).toBeDefined()
    btn!.dispatchEvent(new MouseEvent('click', { bubbles: true }))
    // 懒加载路由 chunk 的模块 I/O 不在微任务链上, flushPromises 排空等不到 —— 落地断言走 vi.waitFor 轮询
    await vi.waitFor(() => {
      expect(router.currentRoute.value.path).toBe('/reim')
      // 深链语义: /reim 页 onMounted 消费 ?doc= 开抽屉后即清 query (reim/index.vue:311-316)
      expect(router.currentRoute.value.query).toEqual({})
    }, { timeout: 5000, interval: 20 })
    expect(row.read).toBe(true)
    el.remove()
  })
})
