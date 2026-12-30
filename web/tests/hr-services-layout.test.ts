// @vitest-environment jsdom
// 工单 18：招聘、社保公积金、电子合同与人事统计中心布局归位测试
import { readFileSync } from 'node:fs'
import { resolve } from 'node:path'
import { afterEach, describe, expect, it, vi } from 'vitest'
import { createApp, defineComponent, h, nextTick } from 'vue'
import { createPinia, setActivePinia } from 'pinia'
import { createMemoryHistory, createRouter } from 'vue-router'
import { resolveSubTabs } from '@/layouts/railLayout'
import { CENTER_META } from '@/router/centers'
import { provideTopbarActions } from '@/components/topbarActionsBridge'
import { provideFilterRail } from '@/components/filterRailBridge'
import { provideSubTabs } from '@/components/subTabsBridge'
import TopbarActionsBar from '@/components/TopbarActionsBar.vue'
import FilterRail from '@/components/FilterRail.vue'
import { useAuthStore } from '@/stores/auth'
import { flushPromises } from './helpers/flushPromises'

vi.hoisted(() => vi.stubEnv('VITE_API_DOMAINS', 'mock'))

const root = resolve(import.meta.dirname, '..')
const read = (rel: string): string => readFileSync(resolve(root, rel), 'utf8')

afterEach(() => {
  document.body.innerHTML = ''
  localStorage.clear()
})

function mountInShell(comp: object, routePath: string, routeName: string) {
  const host = document.createElement('div')
  document.body.appendChild(host)
  const pinia = createPinia()
  setActivePinia(pinia)
  const auth = useAuthStore()
  auth.adopt({ user: 'hr', name: '人事专员', role: '人事', menus: ['*'], can: [] })
  const router = createRouter({
    history: createMemoryHistory(),
    routes: [{ path: routePath, name: routeName, component: { render: () => null } }],
  })
  let railRef: ReturnType<typeof provideFilterRail> | null = null
  let topbarRef: ReturnType<typeof provideTopbarActions> | null = null
  let subTabsRef: ReturnType<typeof provideSubTabs> | null = null
  const Shell = defineComponent({
    setup() {
      topbarRef = provideTopbarActions()
      railRef = provideFilterRail()
      subTabsRef = provideSubTabs()
      return () => h('div', [
        h(TopbarActionsBar, { actions: topbarRef!.actions.value }),
        railRef!.config.value ? h(FilterRail, { config: railRef!.config.value }) : null,
        h(comp),
      ])
    },
  })
  return {
    mount: async () => {
      await router.push(routePath)
      await router.isReady()
      const app = createApp(Shell)
      app.use(pinia)
      app.use(router)
      app.mount(host)
      await flushPromises()
      await nextTick()
      return {
        host,
        getRail: () => railRef,
        getTopbar: () => topbarRef,
        getSubTabs: () => subTabsRef,
        unmount: () => {
          app.unmount()
          host.remove()
        },
      }
    },
  }
}

describe('工单 18：招聘、社保与人事统计布局归位', () => {
  it('railLayout.ts 已登记 stats 中心且 TabCenter 不再重复渲染横向页签', () => {
    const names = ['report', 'statsummary', 'statdistribution', 'stattrend', 'statannual', 'statreport']
    for (const name of names) {
      const tabs = resolveSubTabs(name)
      expect(tabs.map((t) => t.name)).toEqual(names)
      for (const t of tabs) {
        expect(t.shortLabel.length).toBeGreaterThan(0)
        expect(t.shortLabel.length).toBeLessThanOrEqual(4)
        expect(t.icon).toBeTruthy()
      }
    }
    expect(CENTER_META.stats.selfDrawn).toBe(true)
  })

  it('social 与 econtract 接入顶栏动作、左侧筛选栏与 ListPane hide-top-bar', async () => {
    const SocialPage = (await import('@/views/social/index.vue')).default
    const s = await mountInShell(SocialPage, '/social', 'social').mount()
    expect(s.getTopbar()?.actions.value.map((a) => a.label)).toEqual(['重新拉取', '登记缴纳记录'])
    expect(s.getRail()?.config.value?.searchEnabled).toBe(true)
    expect((s.getRail()?.config.value?.cols?.length ?? 0)).toBeGreaterThan(0)
    expect(read('src/views/social/index.vue')).toContain('hide-top-bar')
    s.unmount()

    const EcontractPage = (await import('@/views/econtract/index.vue')).default
    const e = await mountInShell(EcontractPage, '/econtract', 'econtract').mount()
    expect(e.getTopbar()?.actions.value.map((a) => a.label)).toEqual(['重新拉取', '登记合同'])
    expect(e.getRail()?.config.value?.searchEnabled).toBe(true)
    expect((e.getRail()?.config.value?.cols?.length ?? 0)).toBeGreaterThan(0)
    expect(read('src/views/econtract/index.vue')).toContain('hide-top-bar')
    e.unmount()
  })

  it('recruitment 接入 OptionalPageTabs + useSubTabs、顶栏动作随栏目更新', async () => {
    const src = read('src/views/recruitment/index.vue')
    expect(src).toContain('OptionalPageTabs')
    expect(src).toContain('useSubTabs')
    expect(src).toContain('hide-top-bar')

    const RecruitmentPage = (await import('@/views/recruitment/index.vue')).default
    const m = await mountInShell(RecruitmentPage, '/recruitment', 'recruitment').mount()
    const subItems = m.getSubTabs()?.items.value ?? []
    expect(subItems.map((i) => i.title)).toEqual(['候选人', '招聘职位', '面试安排', 'Offer', '人才库', '渠道'])
    expect(m.getTopbar()?.actions.value.map((a) => a.label)).toEqual(['候选人建档'])

    const pick = async (title: string) => {
      subItems.find((i) => i.title === title)?.onSelect?.()
      await nextTick()
      await flushPromises()
    }
    await pick('招聘职位')
    expect(m.getTopbar()?.actions.value.map((a) => a.label)).toEqual(['新增职位'])
    await pick('面试安排')
    expect(m.getTopbar()?.actions.value.map((a) => a.label)).toEqual(['新建面试'])
    await pick('Offer')
    expect(m.getTopbar()?.actions.value.map((a) => a.label)).toEqual(['签发 Offer'])
    await pick('人才库')
    expect(m.getTopbar()?.actions.value.map((a) => a.label)).toEqual(['候选人入池'])
    await pick('渠道')
    expect(m.getTopbar()?.actions.value.map((a) => a.label)).toEqual(['新建渠道'])
    m.unmount()
  })
})
