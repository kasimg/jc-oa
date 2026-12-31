// 月报展示派生钉 (月报增强刀 B): ①假种 tip 词面口径 (事假恒小时/其余恒天, 含年假);
// ②迟到/早退口径 tip 与连击色档 (1–4min 连击中的一日 ≠ ≥5min 当日成记);
// ③data 层整组封账/解封参数与 nextActions 映射 (吃后端字段, 不重新聚合; V292 预演/财务落档下线)。
// 形状照 attendance-monthly-grid-mark.test.ts 先例: 纯函数直测 + 源码文本断言, 不挂载组件。
import { describe, expect, it } from 'vitest'
import { readFileSync } from 'node:fs'
import {
  dayMarkToneByMinutes, lateStreakTier, leaveBreakdownText,
  LATE_EARLY_COUNT_TIP, LATE_COUNT_MINUTES,
} from '@/data/attendanceMonthlyView'

const DATA_VIEW = readFileSync('src/data/attendanceMonthlyView.ts', 'utf8')
const DATA_MONTHLY = readFileSync('src/data/attendanceMonthly.ts', 'utf8')
const DATA_ATT = readFileSync('src/data/attendance.ts', 'utf8')
const PANEL = readFileSync('src/components/AttendanceMonthlyPanel.vue', 'utf8')
const DRAWER = readFileSync('src/components/AttendanceMonthlyDetailDrawer.vue', 'utf8')

describe('全假种 tip 词面 (leaveBreakdown → 人话)', () => {
  it('事假恒小时 (分÷60 一位小数), 其余假种恒天数 (0.5 粒度), 年假同样出', () => {
    // §3.1 例子表: 事假 210min + 年假 2 天 + 调休 0.5 天 + 病假 0.5 天
    const text = leaveBreakdownText([
      { type: 1, typeText: '事假', minutes: 210, days: 0 },
      { type: 5, typeText: '年假', minutes: 0, days: 2 },
      { type: 6, typeText: '调休假', minutes: 0, days: 0.5 },
      { type: 2, typeText: '病假', minutes: 0, days: 0.5 },
    ])
    expect(text).toBe('事假 3.5 小时 · 年假 2 天 · 调休假 0.5 天 · 病假 0.5 天')
  })

  it('空表 (该月未按新口径重算) → 空串, tip 不出', () => {
    expect(leaveBreakdownText([])).toBe('')
  })

  it('typeText 缺失时回落前端假种词表, 不显示空名', () => {
    expect(leaveBreakdownText([{ type: 5, typeText: '', minutes: 0, days: 1 }])).toBe('年假 1 天')
  })
})

describe('迟到/早退计次口径 tip 与连击色档', () => {
  it('口径词面钉住规则 (≥5min 记 1 次 / 1–4min 连续 3 日记 1 次 / 保密区迟到累计 3 次 / 断连击条件)', () => {
    expect(LATE_EARLY_COUNT_TIP).toContain('≥5 分钟')
    expect(LATE_EARLY_COUNT_TIP).toContain('1–4 分钟连续 3 个工作日')
    expect(LATE_EARLY_COUNT_TIP).toContain('保密区迟到累计 3 次')
    expect(LATE_EARLY_COUNT_TIP).toContain('请假')
    expect(LATE_EARLY_COUNT_TIP).toContain('缺对应侧卡')
    expect(LATE_EARLY_COUNT_TIP).toContain('休息日')
  })

  it('分钟 → 连击档: 0 无 / 1–4 连击中 / ≥5 当日成记', () => {
    expect(lateStreakTier(0)).toBe('')
    expect(lateStreakTier(1)).toBe('streak')
    expect(lateStreakTier(LATE_COUNT_MINUTES - 1)).toBe('streak')
    expect(lateStreakTier(LATE_COUNT_MINUTES)).toBe('counted')
    expect(lateStreakTier(16)).toBe('counted')
  })

  it('网格色档: 连击中的迟到日 ≠ 当日成记的迟到日 (成色不同)', () => {
    const streak = dayMarkToneByMinutes('迟到', 3, 0)
    const counted = dayMarkToneByMinutes('迟到', 16, 0)
    expect(streak).not.toBe(counted)
    expect(counted).toBe('text-warn')
  })

  it('非迟到/早退格不受分钟影响 (旷工/缺卡/正常/假种保持原档)', () => {
    expect(dayMarkToneByMinutes('旷工', 0, 0)).toBe('text-down')
    expect(dayMarkToneByMinutes('√', 0, 0)).toBe('text-up')
    expect(dayMarkToneByMinutes('年假', 0, 0)).toBe('text-ink-2')
  })
})

describe('data 层契约 (刀 B + V292 整组封账)', () => {
  it('月报行补 sealed/sealedAt/leaveBreakdown/nextActions, 明细补 missingDays (后端下发字段不丢)', () => {
    expect(DATA_ATT).toContain('sealed: r.sealed === true')
    expect(DATA_ATT).toContain('sealedAt: r.sealedAt === null')
    expect(DATA_ATT).toContain('leaveBreakdown: (listOf<Record<string, unknown>>(r.leaveBreakdown)')
    expect(DATA_ATT).toContain('nextActions: (listOf<string>(r.nextActions)')
    expect(DATA_ATT).toContain('missingDays: intOr(view.missingDays, 0)')
  })

  it('封账/解封只到考勤组×月维度; 预演/财务落档与 sealDigest 已删', () => {
    expect(DATA_MONTHLY).toContain('sealAttendanceGroupMonth')
    expect(DATA_MONTHLY).toContain('unsealAttendanceGroupMonth')
    expect(DATA_MONTHLY).toContain("'/attendance/monthly/seal'")
    expect(DATA_MONTHLY).toContain("'/attendance/monthly/unseal'")
    expect(DATA_MONTHLY).not.toContain('/attendance/monthly/seal/preview')
    expect(DATA_MONTHLY).not.toContain('finance-approve')
    expect(DATA_MONTHLY).not.toContain('sealDigest')
    // 判码单源: 本文件不出裸 code 判定 (红线 E11)
    expect(DATA_MONTHLY).not.toMatch(/\.code\s*[!=]==?\s*['"]OK['"]/)
  })

  it('组级重算收窄到当前组: 请求带 acknowledgeConfirmed, ATT-1115 已确认预检类型化', () => {
    expect(DATA_ATT).toContain('overrideAdjust')
    expect(DATA_MONTHLY).toContain('recalcAttendanceMonthlyGroup')
    expect(DATA_MONTHLY).toContain("'/attendance/monthly/recalc-group'")
    expect(DATA_MONTHLY).toContain('acknowledgeConfirmed: acknowledgeConfirmed || undefined')
    expect(DATA_MONTHLY).toContain("ATTENDANCE_RECALC_CONFIRMED_CODE = 'ATT-1115'")
    expect(DATA_MONTHLY).toContain('AttendanceGroupRecalcConfirmedError')
    expect(DATA_ATT).not.toContain('recalcAttendanceMonthlyAllGroups')
  })

  it('行级封账字段残留清零 (V292 封账态只看组×月 sealed)', () => {
    expect(DATA_ATT).not.toContain('archiveStatus')
    expect(DATA_MONTHLY).not.toContain('archiveBadge')
    expect(DATA_MONTHLY).not.toContain('ARCHIVE_STATES')
  })

  it('行按钮吃后端 nextActions, 不自推态 (态推仅作老后端回落)', () => {
    expect(PANEL).toContain('row.nextActions.length ? row.nextActions : actsFallback(row)')
  })

  it('面板与抽屉不重新聚合请假 (消费 leaveBreakdown)', () => {
    expect(PANEL).toContain('leaveBreakdownText(r.leaveBreakdown)')
    expect(DRAWER).toContain('leaveBreakdownText(detail.value?.monthly.leaveBreakdown ?? [])')
    // 展示派生文件内禁出现自算请假分钟求和的痕迹
    expect(DATA_VIEW).not.toMatch(/leaveMinutes\s*\[/)
  })

  it('抽屉缺日结只在 >0 时占位', () => {
    // 四轮定案 19 起指标卡走 KpiStrip chip 档, 占位条件移入 chips 拼装 —— 钉同一条件字面
    expect(DRAWER).toContain('detail.value.missingDays > 0')
  })

  it('明细抽屉封账态吃组×月 sealed/sealedAt (行级 archive_status 停用)', () => {
    expect(DRAWER).toContain("m.sealed ? '已封账' : '未封账'")
    expect(DRAWER).toContain('封账时间 ${m.sealedAt}')
    expect(DRAWER).not.toContain('archiveStatus')
  })
})
