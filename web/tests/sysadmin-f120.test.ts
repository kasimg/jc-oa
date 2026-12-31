// @vitest-environment jsdom
// F120 系统管理账号页签: 表底分页 12/页 + 状态 badge 停用优先灰牌 + KPI 角色数只计启用 +
// 停/启用 ConfirmBox 后果文案 + users 页签尾注 + 新建角色下拉排除 supplier —— 全部 mock 轨纯前端
import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest'
import { createPinia, setActivePinia } from 'pinia'
import { createApp, nextTick, type App } from 'vue'

vi.hoisted(() => vi.stubEnv('VITE_API_DOMAINS', 'mock'))
// 页壳 setup 期吃 useRoute (useKeepAliveRefresh 取 KeepAlive 缓存键, 进页即拉治理刀 2026-11-11 起),
// 不装真 router —— 桩一个路由位 (workreport-view 同款)
vi.mock('vue-router', () => ({
  useRoute: () => ({ params: {}, name: 'sysadmin', fullPath: '/sysadmin' }),
}))
import { SYS_ACCOUNTS, SYS_ROLES, toggleAccount } from '@/data/sysadmin'
import { injectSystemBaseline } from './fixtures/system-baseline'

async function mountView(): Promise<{ app: App, el: HTMLDivElement }> {
  const SysAdminView = (await import('@/views/sysadmin/index.vue')).default
  // 刀5-F2 起视图 setup 期取 auth store (按钮点闸), 裸 app 挂载先备 pinia (drawer-migrate 同批先例)
  setActivePinia(createPinia())
  const app = createApp(SysAdminView)
  app.use(createPinia())
  const el = document.createElement('div')
  document.body.appendChild(el)
  app.mount(el)
  await nextTick()
  return { app, el }
}

function rowOf(el: HTMLElement, text: string): HTMLElement {
  const row = [...el.querySelectorAll('tbody tr')].find((r) => r.textContent?.includes(text))
  expect(row, `找不到含 ${text} 的行`).toBeTruthy()
  return row as HTMLElement
}

function btn(el: HTMLElement, text: string): HTMLButtonElement {
  // 行钮是图标方钮 (列表优化刀 2026-11-12): 全称文案落 aria-label, 与文字钮双通道匹配
  const hit = [...el.querySelectorAll('button')].find((b) => b.textContent?.trim() === text || b.getAttribute('aria-label') === text)
  expect(hit, `找不到「${text}」钮`).toBeTruthy()
  return hit as HTMLButtonElement
}

/** 工单 01 起每行最多常驻 2 枚操作钮，第 3 枚起收进「更多操作」下拉菜单 */
async function menuBtn(row: HTMLElement, text: string): Promise<HTMLButtonElement> {
  const direct = [...row.querySelectorAll('button')].find((b) => b.textContent?.trim() === text || b.getAttribute('aria-label') === text)
  if (direct) return direct as HTMLButtonElement
  const more = row.querySelector<HTMLButtonElement>('button[aria-label="更多操作"]')
  expect(more, `行内找不到「${text}」或「更多操作」钮`).toBeTruthy()
  more!.click()
  await nextTick()
  const hit = [...document.body.querySelectorAll<HTMLButtonElement>('[role="menuitem"]')].find((b) => b.textContent?.trim() === text)
  expect(hit, `更多操作菜单中找不到「${text}」`).toBeTruthy()
  return hit!
}

describe('F120 系统管理账号页签', () => {
  // 四张表出厂恒空 (2026-10-21 演示行清出 src): 本测钉分页/badge/下拉等页签行为, 用例前注入夹具基线
  let restoreBaseline = (): void => undefined
  beforeEach(() => {
    restoreBaseline = injectSystemBaseline()
  })
  afterEach(() => restoreBaseline())

  it('表底分页 20/页: 首屏 20 行, 翻页换行 (12/页非标准档随壳退役; 尾注说明段 2026-11-02 提示文案精简退役)', async () => {
    expect(SYS_ACCOUNTS.length).toBeGreaterThan(20) // 种子 35 行, 分页才有意义
    const { app, el } = await mountView()
    expect(el.querySelectorAll('tbody tr')).toHaveLength(20)
    expect(el.textContent).toContain('共 35 条')
    // 翻第 2 页: 首行换档
    const first = el.querySelector('tbody tr td')!.textContent
    btn(el, '2').click()
    await nextTick()
    expect(el.querySelector('tbody tr td')!.textContent).not.toBe(first)
    app.unmount()
    el.remove()
  })

  it('状态 badge 停用优先于已锁定, 停用灰牌不打红; 纯锁定显已锁定 warn plain', async () => {
    const acc = SYS_ACCOUNTS[0] // s0030, 首页首行
    acc.enabled = false
    acc.locked = true
    const { app, el } = await mountView()
    let badge = rowOf(el, 's0030').querySelector('.badge')!
    expect(badge.textContent).toBe('停用')
    expect(badge.className).toContain('mute')
    expect(badge.className).not.toContain('down')
    acc.enabled = true
    await nextTick()
    badge = rowOf(el, 's0030').querySelector('.badge')!
    expect(badge.textContent).toBe('已锁定')
    expect(badge.className).toContain('warn')
    expect(badge.className).toContain('plain')
    acc.locked = false
    app.unmount()
    el.remove()
  })

  it('KPI 角色数只计启用 (SRC liveRoles :196)', async () => {
    const r = SYS_ROLES.find((x) => x.enabled && !x.preset) // pa, 自定义档可动
    expect(r).toBeTruthy()
    r!.enabled = false
    const { app, el } = await mountView()
    const nums = [...el.querySelectorAll('.num')].map((n) => n.textContent?.trim())
    expect(nums[3]).toBe(String(SYS_ROLES.filter((x) => x.enabled).length))
    expect(nums[3]).toBe(String(SYS_ROLES.length - 1))
    r!.enabled = true
    app.unmount()
    el.remove()
  })

  it('停用走 ConfirmBox: 标题/后果文案逐字, 再想想不动, 确认生效可还原', async () => {
    const acc = SYS_ACCOUNTS.find((a) => a.user === 's0030')!
    const logsBefore = acc.logs.length
    const { app, el } = await mountView()
    ;(await menuBtn(rowOf(el, 's0030'), '停用')).click()
    await nextTick()
    const dlg = document.querySelector('[role="alertdialog"]')
    expect(dlg).toBeTruthy()
    expect(dlg!.textContent).toContain('停用账号 s0030？')
    // 一句后果 (2026-11-02 提示文案精简: 解释分句「历史数据与留痕不受影响/离职处理就走这一步」退役)
    expect(dlg!.textContent).toContain(
      '停用后 [UI测试]邀约侦察供应商 立即无法登录，已有会话在下次请求时失效。',
    )
    // 再想想: 不翻转
    btn(dlg as HTMLElement, '再想想').click()
    await nextTick()
    expect(document.querySelector('[role="alertdialog"]')).toBeNull()
    expect(acc.enabled).toBe(true)
    // 确认: 走 toggleAccount 翻转 + 留痕, 弹窗关
    ;(await menuBtn(rowOf(el, 's0030'), '停用')).click()
    await nextTick()
    btn(document.querySelector('[role="alertdialog"]') as HTMLElement, '停用').click()
    await nextTick()
    await vi.waitFor(() => {
      expect(acc.enabled).toBe(false)
      expect(document.querySelector('[role="alertdialog"]')).toBeNull()
    })
    // 还原种子
    await toggleAccount(acc.id)
    acc.logs.length = logsBefore
    app.unmount()
    el.remove()
  })

  it('新建内部账号角色下拉排除 supplier, 编辑态不排除 (SRC :777)', async () => {
    SYS_ROLES.push({ code: 'supplier', name: '供应商门户', base: 'self', parent: null, desc: '', preset: false, enabled: true, users: 0, points: [] })
    try {
      const Drawer = (await import('@/components/SysAccountDrawer.vue')).default
      const mk = async (account: unknown): Promise<{ app: App, el: HTMLDivElement }> => {
        const app = createApp(Drawer, { open: true, account })
        const el = document.createElement('div')
        document.body.appendChild(el)
        app.mount(el)
        await nextTick()
        return { app, el }
      }
      const created = await mk(null)
      // 角色下拉挂 OaSelect (ADR 0028 Teleport 至 body 并经 aria-controls 关联): 候选在打开面板的词面里
      const roleNames = async (el: HTMLDivElement): Promise<string[]> => {
        const shell = el.querySelector<HTMLElement>('.oas')!
        shell.click()
        await nextTick()
        const popId = shell.getAttribute('aria-controls')
        const pop = popId ? document.getElementById(popId) : document.body.querySelector('.oa-pop')
        return [...(pop?.querySelectorAll('.oa-opt') ?? [])].map((o) => o.textContent?.trim() ?? '')
      }
      let opts = await roleNames(created.el)
      expect(opts).not.toContain('供应商门户')
      created.app.unmount()
      created.el.remove()
      const editing = await mk(SYS_ACCOUNTS.find((a) => a.user === 'linchuan'))
      opts = await roleNames(editing.el)
      expect(opts).toContain('供应商门户')
      editing.app.unmount()
      editing.el.remove()
    } finally {
      SYS_ROLES.pop()
    }
  })
})
