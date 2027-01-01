// @vitest-environment jsdom
// 工单 16：考勤中心双竖栏、顶栏动作与左侧筛选栏归位测试
import { readFileSync } from 'node:fs'
import { resolve } from 'node:path'
import { afterEach, describe, expect, it, vi } from 'vitest'
import { createApp, defineComponent, h, nextTick } from 'vue'
import { createPinia, setActivePinia } from 'pinia'
import { createMemoryHistory, createRouter } from 'vue-router'
import { resolveSubTabs } from '@/layouts/railLayout'
import { provideTopbarActions } from '@/components/topbarActionsBridge'
import { provideFilterRail } from '@/components/filterRailBridge'
import TopbarActionsBar from '@/components/TopbarActionsBar.vue'
import FilterRail from '@/components/FilterRail.vue'
import { useAuthStore } from '@/stores/auth'
import { PT } from '@/permPoints'
import { flushPromises } from './helpers/flushPromises'

vi.hoisted(() => vi.stubEnv('VITE_API_DOMAINS', 'mock'))

const root = resolve(import.meta.dirname, '..')
const read = (rel: string): string => readFileSync(resolve(root, rel), 'utf8')

afterEach(() => {
  document.body.innerHTML = ''
  localStorage.clear()
})

function mountInShell(
  comp: object,
  can: string[],
  routePath: string,
) {
  const host = document.createElement('div')
  document.body.appendChild(host)
  const pinia = createPinia()
  setActivePinia(pinia)
  const auth = useAuthStore()
  auth.adopt({ user: 'hr', name: '考勤员', role: '人事', menus: ['attendance'], can })
  const router = createRouter({
    history: createMemoryHistory(),
    routes: [
      { path: '/attendance', name: 'attendance', component: { render: () => null } },
      { path: '/attendance/config', name: 'attendanceconfig', component: { render: () => null } },
      { path: '/attendance/leave', name: 'attendanceleave', component: { render: () => null } },
    ],
  })
  let railRef: ReturnType<typeof provideFilterRail> | null = null
  let topbarRef: ReturnType<typeof provideTopbarActions> | null = null
  const Shell = defineComponent({
    setup() {
      topbarRef = provideTopbarActions()
      railRef = provideFilterRail()
      return () => h('div', [
        h(TopbarActionsBar, { actions: topbarRef!.actions.value }),
        railRef!.config.value ? h(FilterRail, { config: railRef!.config.value }) : null,
        h(comp),
      ])
    },
  })
  return {
    host,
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
        unmount: () => {
          app.unmount()
          host.remove()
        },
      }
    },
  }
}

describe('工单 16：考勤中心布局归位', () => {
  it('railLayout.ts 已登记 attendance 中心，三个子路由均解析出第二竖栏短名与图标', () => {
    for (const name of ['attendance', 'attendanceconfig', 'attendanceleave']) {
      const tabs = resolveSubTabs(name)
      expect(tabs.map((t) => t.name)).toEqual(['attendance', 'attendanceconfig', 'attendanceleave'])
      for (const t of tabs) {
        expect(t.shortLabel.length).toBeGreaterThan(0)
        expect(t.shortLabel.length).toBeLessThanOrEqual(4)
        expect(t.icon).toBeTruthy()
      }
    }
  })

  it('attendance 中心三个入口均移除重复 CenterTabs 与横向 PageTabs', () => {
    for (const rel of [
      'src/views/attendance/index.vue',
      'src/views/attendanceconfig/index.vue',
      'src/views/attendanceleave/index.vue',
    ]) {
      const src = read(rel)
      expect(src).not.toContain('CenterTabs')
      expect(src).not.toContain('<PageTabs')
      expect(src).toContain('useTopbarActions')
      expect(src).toContain('useFilterRail')
    }
    expect(read('src/views/attendance/index.vue')).toContain('hide-top-bar')
    expect(read('src/views/attendanceleave/index.vue')).toContain('hide-top-bar')
  })

  it('考勤统计：顶栏动作随视角更新，日报结算视角按 PT.report.settle.view 显隐', async () => {
    const AttendancePage = (await import('@/views/attendance/index.vue')).default
    const noSettle = await mountInShell(AttendancePage, [], '/attendance').mount()
    const scopesNoSettle = noSettle.getRail()?.config.value?.scopes?.map((s) => s.label) ?? []
    expect(scopesNoSettle).toEqual(['打卡与日结', '月报', '人×日矩阵'])
    const punchLabels = noSettle.getTopbar()?.actions.value.map((a) => a.label) ?? []
    expect(punchLabels).toEqual(['单人日结重算', '模拟补卡'])

    // 切到月报：打卡签动作退出顶栏，替换为月报栏目操作
    const monthlyBtn = [...noSettle.host.querySelectorAll<HTMLButtonElement>('[data-test="filter-rail-scope"]')]
      .find((b) => b.textContent?.includes('月报'))
    monthlyBtn?.click()
    await nextTick()
    expect(noSettle.getTopbar()?.actions.value.map((a) => a.label) ?? []).toEqual(['导出 xlsx', '重算当前组'])
    noSettle.unmount()

    const withSettle = await mountInShell(AttendancePage, [PT['report.settle.view']], '/attendance').mount()
    const scopesWithSettle = withSettle.getRail()?.config.value?.scopes?.map((s) => s.label) ?? []
    expect(scopesWithSettle).toEqual(['打卡与日结', '月报', '人×日矩阵', '日报结算'])
    withSettle.unmount()
  })

  it('考勤管理：左侧筛选栏承载 5 个配置视角，顶栏动作随当前视角切换', async () => {
    const ConfigPage = (await import('@/views/attendanceconfig/index.vue')).default
    const m = await mountInShell(ConfigPage, [], '/attendance/config').mount()
    expect(m.getRail()?.config.value?.scopes?.map((s) => s.label))
      .toEqual(['班次管理', '考勤组管理', '排班', '打卡方式', '节假日'])
    expect(m.getTopbar()?.actions.value.map((a) => a.label)).toEqual(['新建班次'])

    const clickScope = async (label: string) => {
      const btn = [...m.host.querySelectorAll<HTMLButtonElement>('[data-test="filter-rail-scope"]')]
        .find((b) => b.textContent?.includes(label))
      btn?.click()
      await nextTick()
    }
    await clickScope('考勤组管理')
    expect(m.getTopbar()?.actions.value.map((a) => a.label)).toEqual(['新建考勤组'])
    await clickScope('排班')
    expect(m.getTopbar()?.actions.value.map((a) => a.label)).toEqual(['导入', '新建计划'])
    await clickScope('打卡方式')
    expect(m.getTopbar()?.actions.value.map((a) => a.label)).toEqual(['新建地点', '新建 WiFi'])
    await clickScope('节假日')
    expect(m.getTopbar()?.actions.value.map((a) => a.label)).toEqual(['新建节假日'])
    m.unmount()
  })

  it('假期管理：顶栏动作按 PT.attendance.leave.manage 显隐并随视角切换', async () => {
    const LeavePage = (await import('@/views/attendanceleave/index.vue')).default
    const noPerm = await mountInShell(LeavePage, [], '/attendance/leave').mount()
    expect(noPerm.getTopbar()?.actions.value ?? []).toEqual([])
    noPerm.unmount()

    const withPerm = await mountInShell(LeavePage, [PT['attendance.leave.manage']], '/attendance/leave').mount()
    expect(withPerm.getRail()?.config.value?.scopes?.map((s) => s.label))
      .toEqual(['休假设置', '假期方案', '假期余额', '余额流水'])
    expect(withPerm.getTopbar()?.actions.value.map((a) => a.label)).toEqual(['新增假种'])

    const schemaBtn = [...withPerm.host.querySelectorAll<HTMLButtonElement>('[data-test="filter-rail-scope"]')]
      .find((b) => b.textContent?.includes('假期方案'))
    schemaBtn?.click()
    await nextTick()
    expect(withPerm.getTopbar()?.actions.value.map((a) => a.label)).toEqual(['立即配当年', '新增方案'])
    withPerm.unmount()
  })
})
