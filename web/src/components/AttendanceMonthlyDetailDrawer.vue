<script setup lang="ts">
// 单人月明细抽屉 — 吃 GET /api/attendance/monthly (月汇总行 + 当月日结行 + missingDays)
// 读面失败 (含 ATT-1037「该员工当月无月汇总记录，请先执行月重算」) 原地显式提示、初始空,
// 绝不回落种子 (红线 D2); 写动作在父面板, 抽屉只读。文案与色档一律吃后端 statusText + data 层单源。
// 工资考勤全链刀②: 加 min 契约卡 (请假/加班/公差/折钱) + 封账态 + 人×日网格条带 (日格文案与 xlsx 导出同源, 吃后端 gridMark)。
// 月报增强刀 B: 头部指标统一走 KpiStrip chip 档 (口径 tip 同壳, 语义图标); 缺日结指标 (0 不占位); 「请假」标签 tip 消费后端
// leaveBreakdown (事假小时/其余天, 含年假, 不重新聚合); 网格色档分「≥5min 当日成记」与「1–4min 连击中的一日」;
// 日结表补请假类型/分钟/加班/公差四列。
import { computed, ref, shallowRef, watch } from 'vue'
import {
  CalendarCheck, CalendarMinus, Clock, Clock3, Coins, FileWarning, Fingerprint, Lock, Route, Split,
  Timer, UserCheck, UserX, X,
} from 'lucide-vue-next'
import Drawer from '@/components/Drawer.vue'
import KpiStrip from '@/components/KpiStrip.vue'
import type { KpiStripItem } from '@/components/KpiStrip.vue'
import OaTable from '@/components/OaTable.vue'
import type { OaCol } from '@/components/OaTable.vue'
import {
  dailyStatusBadge, fetchAttendanceMonthly,
  type AttendanceDailyRow, type AttendanceMonthlyDetail,
} from '@/data/attendance'
import {
  dayMarkToneByMinutes, lateStreakTier, LEAVE_MINUTES_TIP, leaveBreakdownText,
} from '@/data/attendanceMonthlyView'
import { reqSeq } from '@/utils/reqSeq'

const props = defineProps<{
  /** 目标员工 id (列表行「明细」带入); 空 = 未选中 */
  employeeId?: string
  /** 年月 (读侧严闸 ATT-1035/1036; 由父面板按筛选年月传入) */
  year?: string
  month?: string
}>()
const open = defineModel<boolean>('open', { default: false })

const detail = ref<AttendanceMonthlyDetail | null>(null)
const loading = ref(false)
const errorText = ref('')

// ──── 当月日结表 (OaTable 刀4): 弹窗抽屉内表不挂视口帽, 滚动归抽屉壳; 原无分页迁后带统一分页 20/页
// (日结行最多 31 行, 默认档两页属退化口径点名), 换单回第一页; 原自绘轻量表随壳统一 .tbl 形态
// (批5 board 先例); 首末卡列原 text-right → num 归位; 空态走外置分支照原保留 ────
const dayPage = shallowRef(1)
const dayPageSize = shallowRef(20)
watch(detail, () => { dayPage.value = 1 })

/** 假种词面 (日结表请假列; 后端日结行只带 leaveType 码, 词面走后端假种字典同源兜底) */
function leaveTypeTextOf(d: AttendanceDailyRow): string {
  if (d.leaveType === null) return ''
  const hit = detail.value?.monthly.leaveBreakdown.find((r) => r.type === d.leaveType)
  return hit?.typeText ?? ''
}

const dayCols: OaCol<AttendanceDailyRow>[] = [
  { key: 'workDate', title: '归属日', tdClass: 'text-ink-2', text: (d) => d.workDate },
  { key: 'status', title: '状态', type: 'badge', text: (d) => d.statusText, tone: (d) => dailyStatusBadge(d.status) },
  { key: 'late', title: '迟到/早退', tdClass: 'text-ink-2', text: (d) => (d.lateMinutes > 0 ? `迟到 ${d.lateMinutes} 分` : '') + (d.earlyMinutes > 0 ? ` 早退 ${d.earlyMinutes} 分` : '') + (d.lateMinutes === 0 && d.earlyMinutes === 0 ? '—' : ''), tip: (d) => countTierTip(d) },
  { key: 'leave', title: '请假', tdClass: 'text-ink-2', text: (d) => (d.leaveMinutes > 0 ? `${leaveTypeTextOf(d) || '请假'} ${d.leaveMinutes} 分` : '—') },
  { key: 'overtimeMinutes', title: '加班/min', num: true, tdClass: 'text-ink-2', text: (d) => (d.overtimeMinutes ? String(d.overtimeMinutes) : '—') },
  { key: 'tripMinutes', title: '公差/min', num: true, tdClass: 'text-ink-2', text: (d) => (d.tripMinutes ? String(d.tripMinutes) : '—') },
  { key: 'punch', title: '首末卡', num: true, tdClass: 'text-ink-2', text: (d) => `${d.firstPunchAt || '—'} / ${d.lastPunchAt || '—'}` },
]

/** 迟到/早退格 tip: 当日成记 or 连击中的一日 (色档同源) */
function countTierTip(d: AttendanceDailyRow): string {
  const minutes = Math.max(d.lateMinutes, d.earlyMinutes)
  const tier = lateStreakTier(minutes)
  if (tier === 'counted') return `${minutes} 分 ≥ 5 分：当日计 1 次`
  if (tier === 'streak') return `${minutes} 分：1–4 分连击中的一日，连续 3 个工作日才计 1 次`
  return ''
}
const loadSeq = reqSeq()

async function load(): Promise<void> {
  if (!props.employeeId || !props.year || !props.month) {
    detail.value = null
    return
  }
  const my = loadSeq.next()
  loading.value = true
  errorText.value = ''
  try {
    const d = await fetchAttendanceMonthly(props.employeeId, props.year, props.month)
    if (!loadSeq.isLatest(my)) return // 竞态守卫: 晚到响应丢弃, 不覆盖新选中人月
    detail.value = d
  } catch (e) {
    if (!loadSeq.isLatest(my)) return // 竞态守卫: 晚到失败不挂新请求已清的错误横幅
    // 单人明细是读调用 (门面 submitWithToast 只服务写), 拒因原地留字供「先重算」引导
    detail.value = null
    errorText.value = e instanceof Error && e.message ? e.message : '读取单人月明细失败，请重试'
  } finally {
    if (loadSeq.isLatest(my)) loading.value = false // 晚到不关新请求的 loading
  }
}

watch(() => [open.value, props.employeeId, props.year, props.month] as const, ([isOpen]) => {
  if (isOpen) void load()
}, { immediate: true })

function periodText(): string {
  return props.year && props.month ? `${props.year} 年 ${Number(props.month)} 月` : ''
}

/** 全假种 tip 词面 (空表 = 该月未按新口径重算) */
const leaveTip = computed(() => leaveBreakdownText(detail.value?.monthly.leaveBreakdown ?? []))

/** 请假标签主值: 只显天数, tip 里给假种明细; 空表时 tip 不出 */
const leaveChipValue = computed(() => detail.value?.monthly.leaveDays ?? 0)

/** 头部指标卡 (KpiStrip chip 档): 语义图标 + 口径 tip 同壳; 缺日结 0 不占位 */
const chips = computed<KpiStripItem[]>(() => {
  const m = detail.value?.monthly
  if (!m) return []
  const items: KpiStripItem[] = [
    { label: '应出勤', value: m.shouldDays, unit: '天', icon: CalendarCheck },
    { label: '实出勤', value: m.attendDays, unit: '天', icon: UserCheck },
    { label: '旷工', value: m.absentDays, unit: '天', tone: m.absentDays ? 'down' : '', icon: UserX },
    { label: '请假', value: leaveChipValue.value, unit: '天', tip: leaveTip.value, icon: CalendarMinus },
    { label: '缺卡', value: m.missCardCount, unit: '次', icon: Fingerprint },
    { label: '加班', value: m.overtimeCount, unit: '单', icon: Clock },
    { label: '请假/min', value: m.leaveMinutes, tip: LEAVE_MINUTES_TIP, icon: Timer },
    { label: '加班/min', value: m.overtimeMinutes, tip: '入账加班分钟（1:1 转调休）', icon: Clock3 },
    { label: '公差/min', value: m.tripMinutes, icon: Route },
    {
      label: '加班补助/min', value: m.overtimePayMinutes,
      tip: '封账时调休余额折为加班补助的分钟（算薪 ÷60 × 加班时薪）', icon: Coins,
    },
    {
      label: '事假 / 病假', value: `${m.personalLeaveDays} / ${m.sickLeaveDays}`, unit: '天',
      icon: Split,
    },
    {
      label: '封账', value: m.sealed ? '已封账' : '未封账',
      tone: m.sealed ? 'up' : 'mute',
      tip: m.sealedAt ? `封账时间 ${m.sealedAt}` : undefined,
      icon: Lock,
    },
  ]
  if (detail.value && detail.value.missingDays > 0) {
    items.push({
      label: '缺日结', value: detail.value.missingDays, unit: '天', tone: 'warn', icon: FileWarning,
      tip: '日历应出勤天数 − 本月日结行数；封账前重算会补齐，此处仅提示盲区',
    })
  }
  return items
})

/** 人×日网格条带: 1..月末每天一格 (无日结行 = 休息日/未重算, 空格); 文案与导出 xlsx 同源 */
const gridCells = computed<{ day: number; mark: string; title: string; tone: string }[]>(() => {
  if (!detail.value || !props.year || !props.month) return []
  const byDay = new Map<number, AttendanceDailyRow>()
  for (const d of detail.value.days) byDay.set(Number(d.workDate.slice(8, 10)), d)
  const days = new Date(Number(props.year), Number(props.month), 0).getDate()
  const cells: { day: number; mark: string; title: string; tone: string }[] = []
  for (let day = 1; day <= days; day++) {
    const d = byDay.get(day)
    const tier = d ? lateStreakTier(Math.max(d.lateMinutes, d.earlyMinutes)) : ''
    cells.push({
      day,
      mark: d ? d.gridMark : '',
      title: d
        ? `${d.workDate} ${d.statusText}${d.overtimeMinutes ? ` · 加班 ${d.overtimeMinutes} 分` : ''}`
          + (tier === 'streak' ? ` · 迟到/早退连击中的一日（连续 3 个工作日才计 1 次）` : '')
        : '非出勤日/未重算',
      tone: d ? dayMarkToneByMinutes(d.gridMark, d.lateMinutes, d.earlyMinutes) : '',
    })
  }
  return cells
})
</script>

<template>
  <Drawer
    :open="open"
    size="md"
    :title="`单人月明细 · ${periodText()}`"
    @close="open = false"
  >
    <div class="mt-4 space-y-4">
      <p
        v-if="loading"
        class="rounded-[10px] border border-dashed border-line px-4 py-6 text-center text-[12.5px] text-ink-3"
      >
        加载中…
      </p>
      <p
        v-else-if="errorText"
        class="rounded-[10px] border border-line bg-down-soft px-4 py-4 text-[12.5px] text-down"
      >
        {{ errorText }}
      </p>
      <template v-else-if="detail">
        <!-- 缺日结 0 不占位 (条件在 chips 拼装处, 见 computed) -->
        <KpiStrip
          layout="chip"
          :items="chips"
        />

        <section>
          <div class="mb-1.5 text-[12.5px] font-semibold text-ink">
            人×日网格
          </div>
          <div class="flex flex-wrap gap-1">
            <div
              v-for="c in gridCells"
              :key="c.day"
              v-oa-tip="c.title"
              class="flex w-8 flex-col items-center rounded border border-line py-1 text-[11px]"
            >
              <span class="text-ink-3">{{ c.day }}</span>
              <span
                class="font-semibold"
                :class="c.tone"
              >{{ c.mark || '·' }}</span>
            </div>
          </div>
        </section>

        <section>
          <div class="mb-1.5 text-[12.5px] font-semibold text-ink">
            当月日结（{{ detail.days.length }} 天）
          </div>
          <p
            v-if="!detail.days.length"
            class="rounded-[10px] border border-dashed border-line px-4 py-6 text-center text-[12.5px] text-ink-3"
          >
            本月暂无日结行
          </p>
          <OaTable
            v-else
            v-model:page="dayPage"
            v-model:page-size="dayPageSize"
            :cap="false"
            :cols="dayCols"
            :rows="detail.days"
            :row-key="(d: AttendanceDailyRow) => d.id"
          />
        </section>
      </template>
    </div>
    <template #footer>
      <div class="flex justify-end">
        <button
          class="btn"
          @click="open = false"
        >
          <X class="h-3.5 w-3.5" /> 关闭
        </button>
      </div>
    </template>
  </Drawer>
</template>
