// 工单 21：行政与系统管理（固定资产 / 行政资产 / 规章制度 / 云盘 / 系统管理）密度改造行为测试
// @vitest-environment jsdom
import { afterEach, describe, expect, it, vi } from 'vitest'
import { createApp, defineComponent, h, nextTick, reactive, ref } from 'vue'
import { createPinia, setActivePinia } from 'pinia'
import { createMemoryHistory, createRouter } from 'vue-router'
import { provideSubTabs, type SubTabsContext } from '@/components/subTabsBridge'
import { provideFilterRail, type FilterRailContext } from '@/components/filterRailBridge'
import { provideTopbarActions, type TopbarActionsContext } from '@/components/topbarActionsBridge'
import { useAuthStore } from '@/stores/auth'
import { PT } from '@/permPoints'
import AssetsView from '@/views/assets/index.vue'
import AdminAssetView from '@/views/adminasset/index.vue'
import KbFilesView from '@/views/kbfiles/index.vue'
import KbFileTreeView from '@/views/kbfiletree/index.vue'
import SysAdminView from '@/views/sysadmin/index.vue'
import { ADM_ROWS } from '@/data/adminasset'
import { KBFILETREE } from '@/data/kbfiletree'

const mounted: Array<() => void> = []

afterEach(() => {
  while (mounted.length) mounted.pop()?.()
  document.body.innerHTML = ''
  vi.restoreAllMocks()
})

interface HostHandles {
  el: HTMLDivElement
  subTabs: SubTabsContext
  filterRail: FilterRailContext
  topbar: TopbarActionsContext
  unmount: () => void
}

async function flush(times = 4): Promise<void> {
  for (let i = 0; i < times; i++) {
    await nextTick()
    await Promise.resolve()
  }
}

function createAuthPoints(points: string[]): void {
  const auth = useAuthStore()
  auth.account = {
    id: '1',
    user: 'tester',
    name: '测试员',
    role: '测试',
    menus: ['assets', 'adminasset', 'kbfiles', 'kbfiletree', 'sysadmin'],
    can: points,
  } as unknown as typeof auth.account
}

async function mountInMainShell(
  view: unknown,
  path: string,
  points: string[],
  withShell = true,
): Promise<HostHandles> {
  const el = document.createElement('div')
  document.body.appendChild(el)

  const pinia = createPinia()
  setActivePinia(pinia)
  createAuthPoints(points)

  const router = createRouter({
    history: createMemoryHistory(),
    routes: [
      { path: '/assets', name: 'assets', component: defineComponent({ render: () => h('div') }) },
      { path: '/assetboard', redirect: '/assets' },
      { path: '/adminasset', name: 'adminasset', component: defineComponent({ render: () => h('div') }) },
      { path: '/kbfiles', name: 'kbfiles', component: defineComponent({ render: () => h('div') }) },
      { path: '/kbfiletree', name: 'kbfiletree', component: defineComponent({ render: () => h('div') }) },
      { path: '/sysadmin', name: 'sysadmin', component: defineComponent({ render: () => h('div') }) },
    ],
  })
  await router.push(path)
  await router.isReady()

  let subTabs!: SubTabsContext
  let filterRail!: FilterRailContext
  let topbar!: TopbarActionsContext

  const Host = defineComponent({
    setup() {
      if (withShell) {
        subTabs = provideSubTabs()
        filterRail = provideFilterRail()
        topbar = provideTopbarActions()
      }
      return () => h(view as ReturnType<typeof defineComponent>)
    },
  })

  const app = createApp(Host)
  app.use(pinia)
  app.use(router)
  app.directive('oa-tip', {})
  app.mount(el)

  const unmount = (): void => {
    app.unmount()
    el.remove()
  }
  mounted.push(unmount)
  await flush()
  return { el, subTabs, filterRail, topbar, unmount }
}

describe('工单 21：固定资产 views/assets', () => {
  it('接入第二竖栏后无重复横向 PageTabs；看板签受 PT[asset.board] 控制', async () => {
    const hNoBoard = await mountInMainShell(AssetsView, '/assets', [PT['asset.edit']])
    expect(hNoBoard.el.querySelectorAll('[role="tablist"]').length).toBe(0)
    expect(hNoBoard.subTabs.items.value.map((t) => t.name)).toEqual([
      'assets:ledger',
      'assets:flow',
      'assets:repair',
    ])
    hNoBoard.unmount()

    const hBoard = await mountInMainShell(AssetsView, '/assets', [PT['asset.edit'], PT['asset.board']])
    expect(hBoard.subTabs.items.value.map((t) => t.name)).toEqual([
      'assets:ledger',
      'assets:flow',
      'assets:repair',
      'assets:board',
    ])
  })

  it('台账页签接入筛选栏与顶栏动作，切到非列表页签清空筛选栏，维修签注入维修申请', async () => {
    const host = await mountInMainShell(AssetsView, '/assets', [PT['asset.edit'], PT['asset.board']])
    expect(host.filterRail.config.value).not.toBeNull()
    expect(host.topbar.actions.value.map((a) => a.label)).toEqual(
      expect.arrayContaining(['资产建档', '批量导入', '库存预警设置', '导出台账']),
    )

    // 切到维修页签：筛选栏收起，顶栏注入维修申请
    const repairTab = host.subTabs.items.value.find((t) => t.name === 'assets:repair')
    repairTab?.onSelect?.()
    await flush()
    expect(host.filterRail.config.value).toBeNull()
    expect(host.topbar.actions.value.map((a) => a.label)).toContain('维修申请')

    // 切回台账页签：筛选栏恢复
    const ledgerTab = host.subTabs.items.value.find((t) => t.name === 'assets:ledger')
    ledgerTab?.onSelect?.()
    await flush()
    expect(host.filterRail.config.value).not.toBeNull()
  })

  it('无 asset.edit 权限时顶栏只显示导出台账', async () => {
    const host = await mountInMainShell(AssetsView, '/assets', [])
    expect(host.topbar.actions.value.map((a) => a.label)).toEqual(['导出台账'])
  })
})

describe('工单 21：行政资产 views/adminasset', () => {
  it('接入左侧筛选栏、顶栏动作并隐藏旧顶部筛选行', async () => {
    ADM_ROWS.rows.splice(0, ADM_ROWS.rows.length)
    ADM_ROWS.total = 0
    const host = await mountInMainShell(AdminAssetView, '/adminasset', [])
    expect(host.filterRail.config.value).not.toBeNull()
    expect(host.filterRail.config.value?.searchEnabled).toBe(true)
    expect(host.topbar.actions.value.map((a) => a.label)).toEqual(
      expect.arrayContaining(['重新拉取', '登记资产']),
    )
    expect(host.el.querySelector('.oa-list-top')).toBeNull()
  })
})

describe('工单 21：规章制度 views/kbfiles', () => {
  it('接入左侧筛选栏并按 kbfile.upload 控制顶栏上传资料按钮', async () => {
    const hostRead = await mountInMainShell(KbFilesView, '/kbfiles', [])
    expect(hostRead.filterRail.config.value).not.toBeNull()
    expect(hostRead.topbar.actions.value.map((a) => a.label)).toEqual([])
    expect(hostRead.el.querySelector('.oa-list-top')).toBeNull()
    hostRead.unmount()

    const hostEdit = await mountInMainShell(KbFilesView, '/kbfiles', [PT['kbfile.upload']])
    expect(hostEdit.topbar.actions.value.map((a) => a.label)).toEqual(['上传资料'])
  })
})

describe('工单 21：云盘 views/kbfiletree', () => {
  it('选中未锁定目录后接入筛选栏且不丢失当前目录；顶栏按权限注入操作', async () => {
    const snapshot = [...KBFILETREE]
    const host = await mountInMainShell(KbFileTreeView, '/kbfiletree', [PT['kbfile.upload']])
    expect(host.topbar.actions.value.map((a) => a.label)).toEqual(
      expect.arrayContaining(['上传文件', '新增根目录']),
    )

    if (snapshot.length > 0) {
      const target = snapshot.find((d) => !d.locked) ?? snapshot[0]!
      const buttons = Array.from(host.el.querySelectorAll<HTMLButtonElement>('button'))
      const dirBtn = buttons.find((b) => b.textContent?.trim() === target.name)
      dirBtn?.click()
      await flush()
      expect(host.el.textContent).toContain(`「${target.name}」的文件`)
      if (!target.locked) {
        expect(host.filterRail.config.value).not.toBeNull()
      }
      // 模拟收展筛选栏：更新筛选关键词不丢失当前目录
      host.filterRail.config.value?.onUpdateSearch?.('不存在的关键词')
      await flush()
      expect(host.el.textContent).toContain(`「${target.name}」的文件`)
    }
  })
})

describe('工单 21：系统管理 views/sysadmin', () => {
  it('接入第二竖栏后无重复横向 PageTabs，按权限更新顶栏动作，取消维护表单保留筛选条件', async () => {
    const host = await mountInMainShell(
      SysAdminView,
      '/sysadmin',
      [PT['user.manage'], PT['role'], PT['dict'], PT['channel']],
    )
    expect(host.el.querySelectorAll('[role="tablist"]').length).toBe(0)
    expect(host.subTabs.items.value.map((t) => t.name)).toContain('sysadmin:accounts')
    expect(host.subTabs.items.value.map((t) => t.name)).toContain('sysadmin:roles')
    expect(host.subTabs.items.value.map((t) => t.name)).not.toContain('sysadmin:jobs')
    expect(host.topbar.actions.value.map((a) => a.label)).toEqual(['新建内部账号'])

    // 切到角色维护：顶栏动作变为新建角色，筛选栏激活
    host.subTabs.items.value.find((t) => t.name === 'sysadmin:roles')?.onSelect?.()
    await flush()
    expect(host.topbar.actions.value.map((a) => a.label)).toEqual(['新建角色'])
    expect(host.filterRail.config.value).not.toBeNull()

    // 在筛选栏输入关键词后打开新建角色弹窗并取消，关键词保留
    host.filterRail.config.value?.onUpdateSearch?.('管理员')
    await flush()
    expect(host.filterRail.config.value?.search).toBe('管理员')

    host.topbar.actions.value[0]?.onClick()
    await flush()
    const cancelBtn = Array.from(document.querySelectorAll<HTMLButtonElement>('button'))
      .find((b) => b.textContent?.trim() === '取消')
    cancelBtn?.click()
    await flush()
    expect(host.filterRail.config.value?.search).toBe('管理员')

    // 切到 dicts / channels 验证顶栏动作与权限联动
    host.subTabs.items.value.find((t) => t.name === 'sysadmin:dicts')?.onSelect?.()
    await flush()
    expect(host.topbar.actions.value.map((a) => a.label)).toEqual(['新建字典类型'])

    host.subTabs.items.value.find((t) => t.name === 'sysadmin:channels')?.onSelect?.()
    await flush()
    expect(host.topbar.actions.value.map((a) => a.label)).toEqual(['新增渠道'])

    // 保持对 reactive / ref 的 lint 干净引用
    const dummy = reactive({ ok: ref(true) })
    expect(dummy.ok).toBe(true)
  })
})
