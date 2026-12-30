// @vitest-environment jsdom
// 定时任务页签守卫 (定时任务刀 2026-11-14): 三个新组件 + data/jobs 的形状与行为钉。
// ① 列表与历史一律走 OaTable (裸表等式钉 web/tests/oa-table-unify.test.ts 同族, 这里钉新文件零裸表);
// ② 新代码禁 any (这里钉三件新增面);
// ③ 参数区按 jobKey 分支的机器半边: op-log-cleanup 出「保留天数」, 提交形状 { retainDays };
// ④ 判码单源: data/jobs 走 helpers 四件套, 无裸 env.code !== 'OK' (红线 E11);
// ⑤ 挂载冒烟 (I2 测行为): 页签空态词面、抽屉参数分支按 job 真渲染。
import { readFileSync } from 'node:fs'
import { join } from 'node:path'
import { describe, expect, it, vi } from 'vitest'
import { createApp, defineComponent, h, nextTick, shallowRef, type App } from 'vue'

// mock 轨显式降轨 (data/jobs 模块求值时读 AUTH_API_ON, 同 sysadmin 测试惯例)
vi.hoisted(() => vi.stubEnv('VITE_API_DOMAINS', 'mock'))

import {
  JOB_RUN_STATUS, jobStatusText, jobStatusTone, loadJobs, opLogCleanupParamsOf, runJobNow, saveJob, SYS_JOBS,
  type JobRow,
} from '@/data/jobs'
import { vOaTip } from '@/components/oaTip'

const WEB = join(import.meta.dirname, '..') // jsdom 下 import.meta.url 是 http 形, 取 dirname (list-guard 先例)
const read = (p: string): string => readFileSync(join(WEB, p), 'utf8')

const TAB = read('src/components/SysJobTab.vue')
const DRAWER = read('src/components/SysJobDrawer.vue')
const RUNS = read('src/components/SysJobRunsDrawer.vue')
const DATA = read('src/data/jobs.ts')
const VIEW = read('src/views/sysadmin/index.vue')

describe('定时任务 · 列表壳与禁项', () => {
  it('SysJobTab / SysJobRunsDrawer 用 OaTable 且零手写 <table', () => {
    for (const [name, src] of [['SysJobTab.vue', TAB], ['SysJobRunsDrawer.vue', RUNS]] as const) {
      expect(src, name).toMatch(/<OaTable\b/)
      expect(src.match(/<table[\s>]/g) ?? [], name).toEqual([])
    }
  })

  it('三件新增面零 any', () => {
    for (const [name, src] of [['SysJobTab.vue', TAB], ['SysJobDrawer.vue', DRAWER], ['SysJobRunsDrawer.vue', RUNS], ['jobs.ts', DATA]] as const) {
      expect(src.match(/:\s*any\b|\bas\s+any\b/g) ?? [], name).toEqual([])
    }
  })

  it('开关与下拉走 OaSelect, 零原生 <select', () => {
    for (const [name, src] of [['SysJobTab.vue', TAB], ['SysJobDrawer.vue', DRAWER]] as const) {
      expect(src, name).toMatch(/<OaSelect\b/)
      expect(src.match(/<select[\s>]/g) ?? [], name).toEqual([])
    }
  })

  it('时间显示走 utils/format 单源, 零 toLocaleString/toISOString', () => {
    for (const [name, src] of [['SysJobTab.vue', TAB], ['SysJobRunsDrawer.vue', RUNS]] as const) {
      expect(src, name).toContain("from '@/utils/format'")
      expect(src.match(/toLocaleString\(|toISOString\(/g) ?? [], name).toEqual([])
    }
  })
})

describe('定时任务 · 写反馈与参数分支', () => {
  it('立即执行走 submitWithToast 且成功后重载列表', () => {
    expect(TAB).toMatch(/import\s*\{[^}]*submitWithToast[^}]*\}\s*from\s*'@\/stores\/toast'/)
    expect(TAB).toContain('await submitWithToast(() => runJobNow(row.id)')
    expect(TAB).toContain('if (ok) await refresh()')
  })

  it('编辑抽屉照 coding-write-modal: useResetOnOpen + submitWithToast, 不写 catch 弹 err toast', () => {
    expect(DRAWER).toContain("from '@/composables/useResetOnOpen'")
    expect(DRAWER).toContain('useResetOnOpen(open,')
    expect(DRAWER).toMatch(/submitWithToast\(/)
    expect(DRAWER.match(/catch\s*\([^)]*\)\s*\{[^}]*toast\([^}]*'err'/gs) ?? []).toEqual([])
  })

  it('参数区按 jobKey 分支: op-log-cleanup 出 retainDays 数字框, 提交形状走 data 层单源', () => {
    expect(DRAWER).toContain("const PARAM_KEY = 'op-log-cleanup'")
    expect(DRAWER).toContain('hasParams(job.jobKey)')
    expect(DRAWER).toContain('retainDays')
    expect(DRAWER).toContain('opLogCleanupParamsOf(form.retainDays)')
    expect(DRAWER).toContain('该任务无参数。')
    expect(DATA).toContain('JSON.stringify({ retainDays: Math.floor(retainDays) })')
  })

  it('cron 常用预设五档齐备 (与 server CronExpression 6 位同格式)', () => {
    for (const preset of ['0 * * * * *', '0 0 8 * * *', '0 30 3 * * *', '0 0 1 * * *', '0 40 0 1 1 *']) {
      expect(DRAWER, preset).toContain(`v: '${preset}'`)
    }
  })
})

describe('定时任务 · data 层行为 (mock 轨显式报错不回落, 枚举文案色档单源)', () => {
  it('mock 轨四个调用都抛「需要连接后端」人话, 不静默返回空', async () => {
    for (const act of [() => loadJobs(), () => saveJob(1, { enabled: false }), () => runJobNow(1)]) {
      await expect(act()).rejects.toThrow('定时任务管理需要连接后端（mock 轨未提供）')
    }
    expect(SYS_JOBS).toEqual([])
  })

  it('opLogCleanupParamsOf: 正整数序列化 { retainDays }, 0/负数/NaN 拒', () => {
    expect(opLogCleanupParamsOf(180)).toBe('{"retainDays":180}')
    expect(opLogCleanupParamsOf(7.9)).toBe('{"retainDays":7}')
    for (const bad of [0, -1, Number.NaN]) {
      expect(() => opLogCleanupParamsOf(bad), String(bad)).toThrow('保留天数必须是大于 0 的整数')
    }
  })

  it('jobStatusText / jobStatusTone: 四枚举中文与色档一一对应, 未知码原样回, 空折 — ', () => {
    expect(JOB_RUN_STATUS).toEqual({ success: 'success', fail: 'fail', skipped: 'skipped', missed: 'missed' })
    expect([jobStatusText('success'), jobStatusText('fail'), jobStatusText('skipped'), jobStatusText('missed')])
      .toEqual(['成功', '失败', '跳过', '错过'])
    expect([jobStatusTone('success'), jobStatusTone('fail'), jobStatusTone('skipped'), jobStatusTone('missed')])
      .toEqual(['up', 'down', 'mute', 'warn'])
    expect(jobStatusText('weird')).toBe('weird') // 不替后端编词
    expect(jobStatusText(null)).toBe('—')
    expect(jobStatusTone(null)).toBe('')
  })
})

describe('定时任务 · 挂载冒烟 (mock 轨空态 / 参数分支按 jobKey 真渲染)', () => {
  function jobRow(over: Partial<JobRow>): JobRow {
    return {
      id: 1, jobKey: 'task-reminder', name: '任务提醒', description: '扫到期计划行', cron: '0 * * * * *',
      enabled: true, params: '{}', nextFireTime: '2026-11-14 09:00:00', lastFireTime: null, lastStatus: null,
      ...over,
    }
  }

  async function mount(node: () => ReturnType<typeof h>, props: Record<string, unknown>): Promise<{ app: App, el: HTMLDivElement }> {
    const app = createApp(node, props)
    // main.ts 全局注册的 v-oa-tip 指令, 裸 app 挂载须补挂 (oa-tip.test 同款)
    app.directive('oa-tip', vOaTip)
    const el = document.createElement('div')
    document.body.appendChild(el)
    app.mount(el)
    await nextTick()
    return { app, el }
  }

  it('SysJobTab 空台账渲空态词面, 读失败走 toast err (不静默)', async () => {
    const { default: SysJobTab } = await import('@/components/SysJobTab.vue')
    const { toasts } = await import('@/stores/toast')
    toasts.splice(0, toasts.length)
    const { app, el } = await mount(() => h(SysJobTab), {})
    await vi.waitFor(() => {
      expect(el.textContent).toContain('暂无定时任务')
      expect(toasts.some((t) => t.kind === 'err' && t.msg.includes('定时任务管理需要连接后端'))).toBe(true)
    })
    app.unmount()
    el.remove()
  })

  it('SysJobDrawer 打开即回填: op-log-cleanup 出「保留天数」, 其余任务出「该任务无参数。」', async () => {
    const { default: SysJobDrawer } = await import('@/components/SysJobDrawer.vue')
    const open = shallowRef(false)
    const target = shallowRef<JobRow | null>(null)
    const Host = defineComponent({
      setup: () => () => h(SysJobDrawer, {
        open: open.value,
        'onUpdate:open': (v: boolean) => { open.value = v },
        job: target.value,
      }),
    })
    const app = createApp(Host)
    const el = document.createElement('div')
    document.body.appendChild(el)
    app.mount(el)
    await nextTick()

    target.value = jobRow({ id: 5, jobKey: 'op-log-cleanup', name: '操作日志清理', params: '{"retainDays":30}' })
    open.value = true
    await nextTick()
    expect(el.textContent).toContain('保留天数')
    expect(el.textContent).not.toContain('该任务无参数。')
    const num = el.querySelector('input[type="number"]') as HTMLInputElement | null
    expect(num?.value).toBe('30') // 打开即按行 params 回填 (useResetOnOpen 生效)
    const cron = [...el.querySelectorAll('input')].find((i) => (i as HTMLInputElement).value === '0 * * * * *')
    expect(cron, 'cron 输入框回填任务表达式').toBeTruthy()

    // 同一抽屉换一个无参任务: 二次打开不残留上一个任务的参数区
    open.value = false
    await nextTick()
    target.value = jobRow({ id: 6, jobKey: 'task-reminder', name: '任务提醒' })
    open.value = true
    await nextTick()
    expect(el.textContent).toContain('该任务无参数。')
    expect(el.textContent).not.toContain('保留天数')

    app.unmount()
    el.remove()
  })
})

describe('定时任务 · data 层与页签挂接', () => {
  it('jobs.ts 判码走 helpers 四件套, 零裸 env.code 判定 (红线 E11)', () => {
    expect(DATA).toMatch(/import\s*\{[^}]*unwrap[^}]*\}\s*from\s*'@\/data\/helpers'/)
    expect(DATA).toContain('unwrapRow(env,')
    expect(DATA).toContain('unwrapVoid(env,')
    expect(DATA.match(/\.code\s*(?:!==|!=|===|==)\s*['"](?:OK|FAIL)['"]/g) ?? []).toEqual([])
  })

  it('四个端点路径逐字 (server JobAdminController 同形)', () => {
    expect(DATA).toContain("'/sysadmin/jobs'")
    expect(DATA).toContain('/sysadmin/job-runs?jobId=')
    expect(DATA).toContain("'/sysadmin/job-update'")
    expect(DATA).toContain("'/sysadmin/job-run'")
  })

  it('页签挂接第 9 位 (索引 8): TABS 尾项 + v-else-if 分支', () => {
    expect(VIEW).toContain("{ key: 'jobs', label: '定时任务' },")
    expect(VIEW).toContain("from '@/components/SysJobTab.vue'")
    // 页签挂接 + 权限点闸 (sysadmin.job 无点 = 不渲染, 与同页其余页签同口径)
    expect(VIEW).toMatch(/<SysJobTab v-else-if="active === 'jobs' && auth\.hasPoint\(PT\['sysadmin\.job'\]\)" \/>/)
    expect(VIEW).not.toMatch(/active === \d/)
  })
})
