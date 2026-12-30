// @vitest-environment jsdom
// 基地三页界面改版（清爽日历色块风）单元测试：
// 1) baseAttMatrixStyle 纯函数（色档归一、单行 2 字短名、异常判定、改判缺勤标红）
// 2) 八文件零失效样式令牌（bg-surface-2 / --color-surface-2 / --oa-warn-soft / --oa-surface-2 / v-oatip / btn-primary / field-lbl）
// 3) 关键交互契约（连续刷班、单抽屉周期计划、仅看异常快筛、统一处置抽屉、差异跳转与一步改考勤）
// 4) 真实挂载冒烟（防 watch({ immediate: true }) TDZ ReferenceError 回归）
import { afterEach, describe, expect, it, vi } from 'vitest'
import { readFileSync } from 'node:fs'
import { resolve } from 'node:path'
import { createPinia } from 'pinia'
import { createApp, h, nextTick } from 'vue'
import BaseAttendanceSchedulePanel from '@/views/base-operating/BaseAttendanceSchedulePanel.vue'
import BaseAttendanceMatrixPanel from '@/views/base-operating/BaseAttendanceMatrixPanel.vue'
import BaseOperatingTaskReconTab from '@/components/BaseOperatingTaskReconTab.vue'
import BaseOperatingTaskDetailDrawer from '@/components/BaseOperatingTaskDetailDrawer.vue'
import { vOaTip } from '@/components/oaTip'
import {
  isDailyAnomaly,
  matrixCellClass,
  resolveShiftTone,
  shiftChipClass,
  shiftShortLabel,
} from '@/data/baseAttMatrixStyle'
import { ADJUST_VALUES, DAILY_STATES } from '@/data/attendanceVocab'

vi.hoisted(() => {
  vi.stubEnv('VITE_API_DOMAINS', 'baseOperating,attendance')
})

const src = (f: string): string => readFileSync(resolve(import.meta.dirname, '../src', f), 'utf8')

afterEach(() => {
  document.body.innerHTML = ''
  vi.unstubAllGlobals()
})

describe('baseAttMatrixStyle 纯样式映射', () => {
  it('班次色档支持已登记词、teal 归 accent、未知词按索引轮换', () => {
    expect(resolveShiftTone('up')).toBe('up')
    expect(resolveShiftTone('teal')).toBe('accent')
    expect(resolveShiftTone('unknown', 0)).toBe('accent')
    expect(resolveShiftTone('unknown', 1)).toBe('up')
    expect(resolveShiftTone('unknown', 2)).toBe('info')
    expect(resolveShiftTone('unknown', 3)).toBe('warn')
    expect(shiftChipClass('up')).toBe('bg-up-soft text-up')
    expect(shiftChipClass('down')).toBe('bg-down-soft text-down')
  })

  it('排班格短名最多保留 2 个字符，空值兜底 —', () => {
    expect(shiftShortLabel('白班')).toBe('白班')
    expect(shiftShortLabel('标准白班')).toBe('标准')
    expect(shiftShortLabel('   ')).toBe('—')
  })

  it('异常判定与矩阵色块：迟到/早退/缺卡/旷工为异常，改判免计正常非异常，改判缺勤仍标红', () => {
    expect(isDailyAnomaly(DAILY_STATES.normal, null)).toBe(false)
    expect(isDailyAnomaly(DAILY_STATES.leave, null)).toBe(false)
    expect(isDailyAnomaly(DAILY_STATES.late, null)).toBe(true)
    expect(isDailyAnomaly(DAILY_STATES.missCard, null)).toBe(true)
    expect(isDailyAnomaly(DAILY_STATES.absent, null)).toBe(true)
    expect(isDailyAnomaly(DAILY_STATES.absent, ADJUST_VALUES.exemptNormal)).toBe(false)
    expect(isDailyAnomaly(DAILY_STATES.normal, ADJUST_VALUES.absent)).toBe(true)

    expect(matrixCellClass(DAILY_STATES.normal, null)).toBe('bg-up-soft text-up')
    expect(matrixCellClass(DAILY_STATES.late, null)).toBe('bg-warn-soft text-warn')
    expect(matrixCellClass(DAILY_STATES.missCard, null)).toBe('bg-down-soft text-down')
    expect(matrixCellClass(DAILY_STATES.absent, ADJUST_VALUES.exemptNormal)).toBe('bg-info-soft text-info')
    expect(matrixCellClass(DAILY_STATES.normal, ADJUST_VALUES.absent)).toBe('bg-down-soft text-down')
  })
})

describe('基地三页改版 · 失效令牌清零与设计契约', () => {
  const FILES = [
    'components/MonthStepper.vue',
    'views/base-operating/BaseAttendanceTab.vue',
    'views/base-operating/BaseAttendanceSchedulePanel.vue',
    'views/base-operating/BaseAttendancePlanDrawer.vue',
    'views/base-operating/BaseAttendanceMatrixPanel.vue',
    'components/BaseOperatingTaskDetailDrawer.vue',
    'components/BaseOperatingTaskReconTab.vue',
    'components/BaseOperatingTaskReconSidePane.vue',
  ]

  it('全部目标文件零失效样式令牌与指令拼错', () => {
    const forbidden = [
      'bg-surface-2',
      '--color-surface-2',
      '--oa-surface-2',
      '--oa-warn-soft',
      'v-oatip',
      'btn-primary',
      'field-lbl',
    ]
    for (const file of FILES) {
      const code = src(file)
      for (const bad of forbidden) {
        expect(code, `${file} 不应包含失效类/令牌 ${bad}`).not.toContain(bad)
      }
    }
  })

  it('三页统一复用 MonthStepper，且不含多余嵌套抽屉与边框', () => {
    const sched = src('views/base-operating/BaseAttendanceSchedulePanel.vue')
    const matrix = src('views/base-operating/BaseAttendanceMatrixPanel.vue')
    const recon = src('components/BaseOperatingTaskReconTab.vue')
    const planDrawer = src('views/base-operating/BaseAttendancePlanDrawer.vue')
    const sidePane = src('components/BaseOperatingTaskReconSidePane.vue')
    const detail = src('components/BaseOperatingTaskDetailDrawer.vue')

    expect(sched).toContain('<MonthStepper')
    expect(matrix).toContain('<MonthStepper')
    expect(recon).toContain('<MonthStepper')
    expect(detail).toContain('<Tabs')
    expect(planDrawer.match(/<Drawer\b/g)?.length).toBe(1)
    expect(sched).toContain('连续刷班')
    expect(matrix).toContain('仅看异常人员')
    expect(matrix).toContain('单日考勤处置')
    expect(recon).not.toContain('border border-warn/35')
    expect(sidePane).toContain('上一处')
    expect(sidePane).toContain('下一处')
    expect(sidePane).toContain('一步改考勤')
  })
})

describe('基地三页改版 · 真实挂载冒烟（防 TDZ ReferenceError）', () => {
  it('挂载排班管理、调班改判、核对量结与任务详情工作台均无同步初始化报错', async () => {
    vi.stubGlobal('fetch', vi.fn(async () => new Response(JSON.stringify({
      code: 'OK',
      data: { rows: [] },
    }))))

    const cases = [
      () => h(BaseAttendanceSchedulePanel, { baseId: '10', canWrite: true }),
      () => h(BaseAttendanceMatrixPanel, { baseId: '10', canWrite: true }),
      () => h(BaseOperatingTaskReconTab, { taskId: '501' }),
      () => h(BaseOperatingTaskDetailDrawer, { taskId: '501', open: false }),
    ]

    for (const renderFn of cases) {
      const el = document.createElement('div')
      document.body.appendChild(el)
      const app = createApp({ render: renderFn })
      app.directive('oa-tip', vOaTip)
      app.use(createPinia())
      expect(() => app.mount(el)).not.toThrow()
      await nextTick()
      app.unmount()
      el.remove()
    }
  })
})
