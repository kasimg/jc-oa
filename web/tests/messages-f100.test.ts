// @vitest-environment jsdom
// F100 · 消息中心（页面模板统一刀1 整页重写后的标准列表页）:
// ① 未读数落「已读」筛选选项词面（列表签禁上方统计卡）+ 行内状态徽标（未读 warn / 已读 mute）+ 类型徽标吃 biz MSG_TONE；
// ② 点行开右侧抽屉（标题 + 「类型 · 时间」副行 + 正文 + 关闭/去处理；死链行与死链抽屉都不出按钮）；
// ③ 筛选（类型 / 已读 / 关键字）本地即时生效；
// ④ 发布公告抽屉四字段与三条动作回显文案（toast）；
// ⑤ 推送渠道卡取 system 单源与空态。
// 锚: 每行恰好一个 [data-test="msg-row"]（在「标题」cell 槽内）。
import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest'
import { createPinia } from 'pinia'
import { createApp, type App as VueApp } from 'vue'

vi.hoisted(() => vi.stubEnv('VITE_API_DOMAINS', 'mock'))
import App from '@/App.vue'
import { router } from '@/router'
import { MSGS, markAllRead, seedMsgsIfEmpty, unreadCount } from '@/data/messages'
import { SYS_CHANNELS } from '@/data/system'
import { msgKindText, msgTone } from '@/biz/messages'
import { toasts } from '@/stores/toast'
import { injectSystemDemo } from './fixtures/system-demo'
import { flushPromises } from './helpers/flushPromises'
import { oaOptionsOf } from './helpers/oa-select'

// 2026-10-21 清零: 渠道行出厂恒空，本测自带演示渠道 (公告抽屉候选与渠道卡都吃它)
injectSystemDemo()

function stubSession(): void {
  vi.stubGlobal('localStorage', {
    getItem: () => JSON.stringify({ user: 'msg_smoke', name: '消息冒烟账号' }),
    setItem: () => undefined,
    removeItem: () => undefined,
  })
}

/** 抽屉里填控件: 原生 setter 的 prototype 要按标签取 (拿错那个直接抛 Illegal invocation) */
function fill(el: HTMLInputElement | HTMLTextAreaElement, value: string): void {
  const proto = el.tagName === 'TEXTAREA' ? window.HTMLTextAreaElement.prototype : window.HTMLInputElement.prototype
  Object.getOwnPropertyDescriptor(proto, 'value')?.set?.call(el, value)
  el.dispatchEvent(new Event('input', { bubbles: true }))
  el.dispatchEvent(new Event('change', { bubbles: true }))
}

/** router 是全局单例: 上一条用例点「去处理」会真的导航走, 不卸载不拨回就会污染下一条挂载 */
let mounted: { app: VueApp, host: HTMLElement } | null = null

function teardown(): void {
  mounted?.app.unmount()
  mounted?.host.remove()
  mounted = null
}

async function mountMessages(): Promise<HTMLElement> {
  teardown()
  const app = createApp(App)
  app.use(createPinia())
  app.use(router)
  const host = document.createElement('div')
  document.body.appendChild(host)
  await router.replace('/messages')
  await router.isReady()
  app.mount(host)
  mounted = { app, host }
  await flushPromises() // 等 onMounted 的换水与渠道快照 (宏任务排空 = 确定性等待)
  return host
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

/** 文本包含匹配的按钮 (页脚「发布」与页头「发布公告」会撞, 故另给精确版) */
function btn(el: ParentNode, text: string): HTMLButtonElement | undefined {
  return [...el.querySelectorAll('button')].find((b) => b.textContent?.includes(text))
}

function btnExact(el: ParentNode, text: string): HTMLButtonElement | undefined {
  return [...el.querySelectorAll('button')].find((b) => b.textContent?.trim() === text)
}

/** 行锚 (每行恰好一个, 在「标题」cell 槽内); 整行断言走它所在的 tr */
function rows(el: HTMLElement): HTMLElement[] {
  return [...el.querySelectorAll<HTMLElement>('[data-test="msg-row"]')]
}

function trOf(el: HTMLElement, text: string): HTMLElement | undefined {
  return rows(el).find((r) => r.textContent?.includes(text))?.closest('tr') ?? undefined
}

/** 状态列（已读/未读）表头浮层候选项文本列表（含实时交叉分面计数） */
async function readOptionTexts(el: HTMLElement): Promise<string[]> {
  const trigger = el.querySelector<HTMLButtonElement>('button[data-col-key="read"]')
  expect(trigger).toBeTruthy()
  click(trigger)
  await flush()
  const pop = document.body.querySelector<HTMLElement>('[data-testid="oa-hf-popover"]')
  expect(pop).toBeTruthy()
  const labels = [...pop!.querySelectorAll('label')].map((l) => l.textContent?.replace(/\s+/g, ' ').trim() ?? '')
  click(btnExact(pop!, '取消'))
  await flush()
  return labels
}

/** 选中指定表头列浮层内的一个或多个选项并确定 */
async function applyHeaderFilter(el: HTMLElement, colKey: string, optionLabel: string): Promise<void> {
  const trigger = el.querySelector<HTMLButtonElement>(`button[data-col-key="${colKey}"]`)
  expect(trigger).toBeTruthy()
  click(trigger)
  await flush()
  const pop = document.body.querySelector<HTMLElement>('[data-testid="oa-hf-popover"]')
  expect(pop).toBeTruthy()
  const target = [...pop!.querySelectorAll('label')].find((l) => l.textContent?.includes(optionLabel))
  expect(target, `找不到表头浮层候选项「${optionLabel}」`).toBeTruthy()
  const cb = target!.querySelector<HTMLInputElement>('input[type="checkbox"]')!
  cb.checked = true
  cb.dispatchEvent(new Event('change', { bubbles: true }))
  await flush()
  click(btnExact(pop!, '确定'))
  await flush()
}

/** OaSelect 助手壳面 (helpers/oa-select 的 Sel 吃 { element } 或选择器串, 裸 Element 不认) */
function oa(sel: Element): { element: Element } {
  return { element: sel }
}

/** 抽屉壳 (通用 Drawer: fixed inset-0) */
function drawerOf(el: HTMLElement): HTMLElement | null {
  return el.querySelector<HTMLElement>('.fixed.inset-0')
}

async function flush(): Promise<void> {
  await flushPromises()
}

beforeEach(() => {
  stubSession()
  MSGS.splice(0, MSGS.length)
  toasts.splice(0, toasts.length)
  teardown()
})

afterEach(() => {
  teardown()
})

describe('未读统计与行内徽标', () => {
  it('未读数随台账走「已读」筛选选项词面; 行内状态徽标 warn/mute, 类型徽标吃 MSG_TONE', async () => {
    seedMsgsIfEmpty()
    const el = await mountMessages()
    expect(unreadCount.value).toBeGreaterThan(0)

    // 未读/已读计数随台账走「状态」表头交叉分面浮层
    const opts = await readOptionTexts(el)
    expect(opts.some((t) => t.includes('未读') && t.includes(`(${unreadCount.value})`))).toBe(true)
    expect(opts.some((t) => t.includes('已读') && t.includes(`(${MSGS.length - unreadCount.value})`))).toBe(true)

    // 催收行: 类型徽标 down (坏消息), 状态徽标 warn (未读)
    const overdue = trOf(el, '应收已超期')
    expect(overdue).toBeDefined()
    expect(overdue?.querySelector(`.badge.${msgTone('催收')}`)).not.toBeNull()
    expect(overdue?.querySelector('.badge.warn')?.textContent?.trim()).toBe('未读')

    // 公告行 (seed 里已读): 类型 teal, 状态 mute
    const notice = trOf(el, '迁移前老消息')
    expect(notice?.querySelector(`.badge.${msgTone('公告')}`)).not.toBeNull()
    expect(notice?.querySelector('.badge.mute')?.textContent?.trim()).toBe('已读')

    // 认不出的类型 (本仓 seed 的「待办」) 落 mute 素色, 与 SRC msgTone 兜底一致;
    // 只看类型格本身 —— 同一行的状态格本来就是 warn (未读)
    const todo = trOf(el, '报销待财务审批')
    const kindCell = todo?.querySelectorAll('td')[1]
    expect(kindCell?.querySelector('.badge')?.className).toContain(msgTone('待办'))
    el.remove()
  })

  it('点行开抽屉: 标题 + 「类型 · 时间」副行 + 正文 + 关闭, 且这一行当场算已读', async () => {
    seedMsgsIfEmpty()
    const el = await mountMessages()
    const row = rows(el)[0]!
    const m = MSGS.find((x) => x.title === row.querySelector('.truncate')?.textContent?.trim())!
    expect(m).toBeDefined()
    const before = unreadCount.value
    click(row)
    await flush()
    const drawer = drawerOf(el)
    expect(drawer).toBeDefined()
    expect(drawer?.textContent).toContain(m.title)
    expect(drawer?.textContent).toContain(`${m.type} · ${m.at}`)
    if (m.body) expect(drawer?.textContent).toContain(m.body)
    expect(btn(drawer as HTMLElement, '关闭')).toBeDefined()
    expect(unreadCount.value).toBe(before - 1)
    el.remove()
  })

  it('抽屉里的「去处理」: 死链行与死链抽屉都不出按钮; 活链是按钮且跳目标实页', async () => {
    seedMsgsIfEmpty()
    const el = await mountMessages()
    const dead = trOf(el, '迁移前老消息')
    expect(dead).toBeDefined()
    expect(btn(dead as HTMLElement, '去处理')).toBeUndefined() // 行内已无动作钮, 抽屉里也不出
    click(dead)
    await flush()
    expect(btnExact(drawerOf(el) as HTMLElement, '去处理')).toBeUndefined()
    click(btn(drawerOf(el) as HTMLElement, '关闭'))
    await flush()

    // 找一条活链行 (seed 里报销待办 pointer /reim?doc=…): 点开抽屉, 页脚按钮跳目标实页
    const live = rows(el).find((r) => {
      const m = MSGS.find((x) => x.title === r.querySelector('.truncate')?.textContent?.trim())
      return !!m?.link && m.link.startsWith('reim')
    })
    expect(live).toBeDefined()
    click(live)
    await flush()
    const drawer = drawerOf(el) as HTMLElement
    const go = btnExact(drawer, '去处理')
    expect(go).toBeDefined()
    click(go)
    await goTo('/reim')
    expect(router.currentRoute.value.path).toBe('/reim')
    el.remove()
  })
})

describe('筛选（类型 / 已读 / 关键字）', () => {
  it('类型筛选: 选中「催收」后只剩催收类行, 计数随分页条走', async () => {
    seedMsgsIfEmpty()
    const el = await mountMessages()
    const expected = MSGS.filter((m) => msgKindText(m.type) === '催收').length
    expect(expected).toBeGreaterThan(0)

    await applyHeaderFilter(el, 'kind', '催收')
    expect(rows(el)).toHaveLength(expected)
    expect(el.textContent).toContain(`共 ${expected} 条`)

    // 清空回全集 (左侧筛选栏「清空」钮 / 回退模式极简顶栏「清空全部」钮)
    click(el.querySelector<HTMLButtonElement>('[data-test="filter-rail-clear"]') ?? btn(el, '清空全部'))
    await flush()
    expect(rows(el)).toHaveLength(MSGS.length)
    el.remove()
  })

  it('已读筛选: 选中「未读」后只剩未读行, 词面「已读」「未读」只出自状态徽标', async () => {
    seedMsgsIfEmpty()
    const el = await mountMessages()
    const expected = MSGS.filter((m) => !m.read).length
    expect(expected).toBeGreaterThan(0)

    await applyHeaderFilter(el, 'read', '未读')
    expect(rows(el)).toHaveLength(expected)
    for (const r of rows(el)) {
      expect(r.closest('tr')?.querySelector('.badge.warn')?.textContent?.trim()).toBe('未读')
    }
    el.remove()
  })
})

describe('发布公告', () => {
  it('受众五档、外部渠道只收启用项、正文 min-h 档逐字到位', async () => {
    const el = await mountMessages()
    click(btn(el, '发布公告'))
    await flush()
    const drawer = drawerOf(el) as HTMLElement
    expect(drawer).toBeDefined()
    // 抽屉里的两只下拉 (受众 / 外部渠道; 筛选条那两只不在射程)
    const oases = [...drawer.querySelectorAll('.oas')]
    expect(oases).toHaveLength(2)
    const [audience, channel] = oases
    await click(audience)
    await flush()
    expect(oaOptionsOf(oa(audience!), oa(audience!))).toEqual(['全员', '商务专员', '项目经理', '财务', '供应商'])
    await click(channel)
    await flush()
    const chanOpts = oaOptionsOf(oa(channel!), oa(channel!))
    expect(chanOpts[0]).toBe('不叠加')
    expect(chanOpts).toContain('企业微信') // 启用渠道才进候选
    expect(chanOpts).not.toContain('飞书') // 停用渠道不出现
    const ta = drawer.querySelector('textarea')
    // textarea 唯一档 (样式统一刀6): 高度走 min-h/max-h + 禁手拖
    expect(ta?.className).toContain('min-h-[72px]')
    expect(ta?.className).toContain('max-h-[160px]')
    expect(ta?.className).toContain('resize-none')
    expect(ta?.getAttribute('placeholder')).toBe('公告正文')
    el.remove()
  })

  it('正文必填挡一次, 补齐后发布成功并回显「公告已发布」', async () => {
    const el = await mountMessages()
    // 本页 onMounted 会播「去处理」演示种子 (mock 轨), 故按挂载后的行数起算而不是 0
    const before = MSGS.length
    click(btn(el, '发布公告'))
    await flush()
    const drawer = drawerOf(el) as HTMLElement
    fill(drawer.querySelector('input') as HTMLInputElement, '9 月全员大会')
    click(btnExact(drawer, '发布'))
    await flush()
    expect(drawer.textContent).toContain('内容必填 —— 一条没有正文的公告，收到的人不知道要做什么')
    expect(MSGS).toHaveLength(before) // 挡在数据层, 一行不落
    fill(drawer.querySelector('textarea') as HTMLTextAreaElement, '周五 15:00 一楼会议室')
    click(btnExact(drawer, '发布'))
    await flush()
    expect(MSGS).toHaveLength(before + 1)
    expect(MSGS[0]?.title).toBe('9 月全员大会')
    expect(toasts.some((t) => t.msg === '公告已发布')).toBe(true)
    el.remove()
  })
})

describe('全部已读与推送渠道卡', () => {
  it('无未读回显「没有未读消息」且未读格回素色; 有未读回显「已全部标记为已读」', async () => {
    seedMsgsIfEmpty()
    const el = await mountMessages()
    await markAllRead()
    toasts.splice(0, toasts.length)
    async function clickAllRead(): Promise<void> {
      let b = btnExact(el, '全部已读')
      if (!b) {
        const more = [...el.querySelectorAll('button')].find((x) => x.textContent?.trim().startsWith('更多'))
        click(more)
        await flush()
        b = [...document.body.querySelectorAll<HTMLButtonElement>('button')].find((x) => x.textContent?.trim() === '全部已读')
      }
      click(b)
      await flush()
    }
    await clickAllRead()
    expect(toasts.some((t) => t.msg === '没有未读消息')).toBe(true)
    const opts1 = await readOptionTexts(el)
    expect(opts1.some((t) => t.includes('未读') && t.includes('(0)'))).toBe(false)

    MSGS.push({
      id: 'new-1',
      type: '结算',
      title: '新到一条待办',
      body: '正文',
      link: 'settle',
      to: ['msg_smoke'],
      at: '刚刚',
      createdAt: '2026-09-29 10:00:00',
      read: false,
    })
    await flush()
    const opts2 = await readOptionTexts(el)
    expect(opts2.some((t) => t.includes('未读') && t.includes('(1)'))).toBe(true)
    await clickAllRead()
    expect(toasts.some((t) => t.msg === '已全部标记为已读')).toBe(true)
    expect(unreadCount.value).toBe(0)
    el.remove()
  })

  it('渠道卡取 SYS_CHANNELS 单源 (含 note), 清空后出空态句', async () => {
    const el = await mountMessages()
    const wecom = SYS_CHANNELS.find((c) => c.name === '企业微信')!
    expect(el.textContent).toContain('企业微信')
    expect(el.textContent).toContain(wecom.note)
    expect(el.textContent).not.toContain('还没有配置外部渠道')
    el.remove()

    const backup = [...SYS_CHANNELS]
    SYS_CHANNELS.splice(0, SYS_CHANNELS.length)
    const emptyEl = await mountMessages()
    expect(emptyEl.textContent).toContain('还没有配置外部渠道')
    emptyEl.remove()
    SYS_CHANNELS.splice(0, SYS_CHANNELS.length, ...backup)
  })
})
