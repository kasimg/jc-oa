<script setup lang="ts">
// 日报结算面板 (V287 / V487 按考勤组独立): 考勤组×年/月 → 重算 / 确认 (整组一键) / 取消确认;
// 一人一行汇总, 迟交/漏交格点开 tip 看日期、次数、金额与历次微调, 并在 tip 里加减次数 + 填原因 (留痕)。
// 当前周期只预览 (不能确认/微调); 已确认周期冻结 (要改先取消确认, 月度单锁定则拒)。
// 契约照 server ReportSettle*View; 写动作全走 submitWithToast, 业务拒因原句上屏。
import { computed, onMounted, ref, shallowRef } from 'vue'
import { RefreshCw, RotateCcw, CheckCheck } from 'lucide-vue-next'
import ConfirmBox from '@/components/ConfirmBox.vue'
import Drawer from '@/components/Drawer.vue'
import ListPane from '@/components/ListPane.vue'
import OaFormField from '@/components/OaFormField.vue'
import OaModalCard from '@/components/OaModalCard.vue'
import OaSelect from '@/components/OaSelect.vue'
import type { OaCol } from '@/components/OaTable.vue'
import { useTopbarActions, type TopbarActionItem } from '@/components/topbarActionsBridge'
import { useFormDirty } from '@/composables/useFormDirty'
import { ATT_GROUP_OPTIONS, loadAttendanceGroupOptions } from '@/data/attendance'
import {
  adjustReportSettle, cancelConfirmReportSettle, clampDefaultMonth, confirmReportSettle,
  isBeforeStart, loadReportSettle, recalcReportSettle,
  type ReportSettleConfirmResult, type ReportSettleMonth, type ReportSettleRow,
} from '@/data/reportSettle'
import { PT } from '@/permPoints'
import { useAuthStore } from '@/stores/auth'
import { submitWithToast } from '@/stores/toast'
import { todayText, yearCandidates } from '@/utils/format'

const auth = useAuthStore()
const now = new Date()
const prev = new Date(now.getFullYear(), now.getMonth() - 1, 1)
const groupId = ref('')
const year = shallowRef(String(prev.getFullYear()))
const month = shallowRef(String(prev.getMonth() + 1))
const yearOptions = yearCandidates(todayText().slice(0, 4), 3, 0)
  .map((y) => ({ v: y, t: `${y} 年` }))
const monthOptions = Array.from({ length: 12 }, (_, i) => ({
  v: String(i + 1), t: `${i + 1} 月`,
}))
const groupOptions = computed(() => ATT_GROUP_OPTIONS.map((g) => ({
  v: g.id, t: g.name + (g.enabled ? '' : '（停用）'),
})))

const view = shallowRef<ReportSettleMonth | null>(null)
const periodText = computed(() => (view.value?.periodStart && view.value.periodEnd
  ? `${view.value.periodStart} ~ ${view.value.periodEnd}` : ''))
const loading = shallowRef(false)
const busy = shallowRef(false)
const keyword = shallowRef('')
const page = ref(1)
const pageSize = ref(20)

const COLS: OaCol<ReportSettleRow>[] = [
  { key: 'employeeName', title: '员工', strong: true, filterType: 'enum' },
  { key: 'shouldDays', title: '应交', num: true, width: 'w-14', filterType: 'num' },
  { key: 'onTimeDays', title: '按时', num: true, width: 'w-14', filterType: 'num' },
  { key: 'late', title: '迟交', num: true, width: 'w-24', filterType: 'num', filterValue: (r) => r.settleLateCount, sortValue: (r) => r.settleLateCount },
  { key: 'miss', title: '漏交', num: true, width: 'w-24', filterType: 'num', filterValue: (r) => r.settleMissCount, sortValue: (r) => r.settleMissCount },
  { key: 'pendingCount', title: '未到截止', num: true, width: 'w-20', filterType: 'num' },
  { key: 'unscheduledCount', title: '待排班', num: true, width: 'w-20', filterType: 'num' },
  { key: 'adj', title: '调整(迟/漏)', width: 'w-24', filterType: 'enum', text: adjustTextOf },
  { key: 'totalAmount', title: '合计扣款', num: true, width: 'w-24', filterType: 'num' },
]

const searchedRows = computed(() => {
  const rows = view.value?.rows ?? []
  const kw = keyword.value.trim().toLowerCase()
  if (!kw) return rows
  return rows.filter((r) => r.employeeName.toLowerCase().includes(kw))
})

const rowKeyOf = (row: ReportSettleRow): string => row.rowId

const canRecalc = computed(() => auth.hasPoint(PT['report.settle.recalc']))
const canConfirm = computed(() => auth.hasPoint(PT['report.settle.confirm']))
const canAdjust = computed(() => auth.hasPoint(PT['report.settle.adjust']))
/** 早于起算月 = 只读: 说明 + 操作禁用, 不再让服务端 REPORT-1012 弹红错 */
const beforeStart = computed(() => !!view.value
  && isBeforeStart(Number(year.value), Number(month.value), view.value.startMonth))
const editable = computed(() => !!view.value && !view.value.currentMonth && !view.value.confirmed
  && !beforeStart.value)

/** 首次加载夹取默认月 (起算月已到才跳; 未到保持上月 + 未起算说明); 切人组不改年月 */
let firstLoad = true

async function refreshMonth(): Promise<void> {
  if (!groupId.value) {
    view.value = null
    return
  }
  loading.value = true
  try {
    const initial = firstLoad
    firstLoad = false
    const reqYear = Number(year.value)
    const reqMonth = Number(month.value)
    const loaded = await loadReportSettle(reqYear, reqMonth, groupId.value)
    view.value = loaded
    if (!initial || !loaded) return
    const target = clampDefaultMonth(reqYear, reqMonth, loaded.startMonth,
      now.getFullYear(), now.getMonth() + 1)
    if (target.year === reqYear && target.month === reqMonth) return
    if (Number(year.value) !== reqYear || Number(month.value) !== reqMonth) return
    year.value = String(target.year)
    month.value = String(target.month)
    view.value = await loadReportSettle(target.year, target.month, groupId.value)
  } catch {
    view.value = null
  } finally {
    loading.value = false
  }
}

async function initSettle(): Promise<void> {
  try {
    await loadAttendanceGroupOptions()
  } catch {
    // 候选拉取失败: 组下拉空, 页面空态
  }
  if (!groupId.value) {
    groupId.value = ATT_GROUP_OPTIONS.find((g) => g.enabled)?.id ?? ATT_GROUP_OPTIONS[0]?.id ?? ''
  }
  await refreshMonth()
}

onMounted(() => { void initSettle() })

function onChange(): void {
  page.value = 1
  void refreshMonth()
}

function onGroupChange(): void {
  page.value = 1
  tip.value = null
  void refreshMonth()
}

async function recalc(): Promise<void> {
  if (busy.value || beforeStart.value) return
  busy.value = true
  const ok = await submitWithToast(async () => {
    view.value = await recalcReportSettle(Number(year.value), Number(month.value), groupId.value)
  }, '日报结算已重算')
  busy.value = false
  if (ok) await refreshMonth()
}

// ──── 确认: 兜底重算后有名单前列示 → 先给用户看, 再点一次带 ack ────
const ack = shallowRef<ReportSettleConfirmResult | null>(null)
const ackBusy = shallowRef(false)

async function confirm(): Promise<void> {
  if (busy.value || beforeStart.value) return
  busy.value = true
  const result = shallowRef<ReportSettleConfirmResult | null>(null)
  const ok = await submitWithToast(async () => {
    result.value = await confirmReportSettle(Number(year.value), Number(month.value), groupId.value)
  }, '日报结算已确认')
  busy.value = false
  if (!ok) return
  const got = result.value
  if (got && !got.confirmed) {
    ack.value = got
    return
  }
  await refreshMonth()
}

async function confirmAck(): Promise<void> {
  if (ackBusy.value) return
  ackBusy.value = true
  const ok = await submitWithToast(
    () => confirmReportSettle(Number(year.value), Number(month.value), groupId.value,
      { ackLeaveMiss: true, ackChanged: true }),
    '日报结算已确认')
  ackBusy.value = false
  if (ok) {
    ack.value = null
    await refreshMonth()
  }
}

const ackText = computed(() => {
  const data = ack.value
  if (!data) return ''
  const parts: string[] = [data.message]
  if (data.leaveMissNames.length > 0) {
    parts.push(`还在放假、将按漏交记：${data.leaveMissNames.slice(0, 10).join('、')}`)
  }
  if (data.changedNames.length > 0) {
    parts.push(`兜底重算后数字变了：${data.changedNames.slice(0, 10).join('、')}`)
  }
  return `${parts.join('；')}。再点一次「确认」即生效。`
})

async function cancelConfirm(): Promise<void> {
  if (busy.value || beforeStart.value) return
  busy.value = true
  const ok = await submitWithToast(async () => {
    view.value = await cancelConfirmReportSettle(Number(year.value), Number(month.value), groupId.value)
  }, '已取消确认，可重算/微调后再确认')
  busy.value = false
  if (ok) await refreshMonth()
}

// ──── 迟交/漏交明细抽屉: 日期清单 + 次数/金额 + 微调输入 + 历次留痕 ────
type TipKind = 'late' | 'miss'
const tip = shallowRef<{ row: ReportSettleRow, kind: TipKind } | null>(null)
const adjLate = ref(0)
const adjMiss = ref(0)
const adjReason = shallowRef('')
const { isDirty: tipDirty } = useFormDirty(
  () => ({ adjLate: adjLate.value, adjMiss: adjMiss.value, adjReason: adjReason.value }),
  () => !!tip.value,
)

function openTip(row: ReportSettleRow, kind: TipKind): void {
  tip.value = { row, kind }
  adjLate.value = 0
  adjMiss.value = 0
  adjReason.value = ''
}

const tipDates = computed(() => {
  const data = tip.value
  if (!data) return []
  return data.kind === 'late' ? data.row.lateDates : data.row.missDates
})
const tipSystem = computed(() => {
  const data = tip.value
  if (!data) return 0
  return data.kind === 'late' ? data.row.lateCount : data.row.missCount
})
const tipAdjust = computed(() => {
  const data = tip.value
  if (!data) return 0
  return data.kind === 'late' ? data.row.adjLate : data.row.adjMiss
})
const tipSettled = computed(() => {
  const data = tip.value
  if (!data) return 0
  return data.kind === 'late' ? data.row.settleLateCount : data.row.settleMissCount
})
const tipAmount = computed(() => {
  const data = tip.value
  if (!data) return '0'
  return data.kind === 'late' ? data.row.lateAmount : data.row.missAmount
})

async function saveAdjust(): Promise<void> {
  const data = tip.value
  if (!data || busy.value) return
  busy.value = true
  const late = data.kind === 'late' ? Number(adjLate.value) || 0 : 0
  const miss = data.kind === 'miss' ? Number(adjMiss.value) || 0 : 0
  const ok = await submitWithToast(async () => {
    if (!adjReason.value.trim()) throw new Error('请填写微调原因')
    view.value = await adjustReportSettle(data.row.rowId, late, miss, adjReason.value)
  }, '微调已保存')
  busy.value = false
  if (ok) tip.value = null
}

function adjustTextOf(row: ReportSettleRow): string {
  if (row.adjLate === 0 && row.adjMiss === 0) return '—'
  return `${row.adjLate > 0 ? '+' : ''}${row.adjLate} / ${row.adjMiss > 0 ? '+' : ''}${row.adjMiss}`
}

const hasTopbarActions = useTopbarActions(computed<TopbarActionItem[]>(() => {
  const items: TopbarActionItem[] = []
  if (canRecalc.value) {
    items.push({ id: 'report-settle-recalc', label: '重算', icon: RefreshCw, disabled: busy.value || loading.value || beforeStart.value, onClick: () => { void recalc() } })
  }
  if (canConfirm.value && editable.value) {
    items.push({ id: 'report-settle-confirm', label: '确认', icon: CheckCheck, primary: true, disabled: busy.value || loading.value, onClick: () => { void confirm() } })
  }
  if (canConfirm.value && view.value?.confirmed && !beforeStart.value) {
    items.push({ id: 'report-settle-cancel', label: '取消确认', icon: RotateCcw, disabled: busy.value || loading.value, onClick: () => { void cancelConfirm() } })
  }
  return items
}))
</script>

<template>
  <div class="flex min-h-0 flex-col gap-3">
    <!-- 工具行: 考勤组/年/月 + 周期窗口 + 重算/确认/取消 + 状态徽标 -->
    <div class="flex flex-none flex-wrap items-center gap-2">
      <OaSelect
        :model-value="groupId"
        size="md"
        :options="groupOptions"
        class="iw-m"
        @update:model-value="(v: string) => { groupId = v; onGroupChange() }"
      />
      <OaSelect
        v-model="year"
        size="md"
        :options="yearOptions"
        class="iw-s"
        @update:model-value="onChange"
      />
      <OaSelect
        v-model="month"
        size="md"
        :options="monthOptions"
        class="iw-s"
        @update:model-value="onChange"
      />
      <span
        v-if="periodText"
        class="text-[12.5px] text-ink-3"
      >周期：{{ periodText }}</span>
      <span
        v-if="view"
        class="badge"
        :class="beforeStart ? 'mute' : view.confirmed ? 'up' : view.currentMonth ? 'mute' : 'warn'"
      >{{ beforeStart ? '未起算' : view.currentMonth ? '当前周期预览' : view.statusText }}</span>
      <span
        v-if="loading"
        class="text-[12.5px] text-ink-3"
      >加载中…</span>
      <div
        v-if="!hasTopbarActions"
        class="ml-auto flex items-center gap-2"
      >
        <button
          v-if="canRecalc"
          class="btn sm"
          :disabled="busy || loading || beforeStart"
          @click="recalc"
        >
          <RefreshCw class="mr-1 h-3.5 w-3.5" />重算
        </button>
        <button
          v-if="canConfirm && editable"
          class="btn sm primary"
          :disabled="busy || loading"
          @click="confirm"
        >
          <CheckCheck class="mr-1 h-3.5 w-3.5" />确认
        </button>
        <button
          v-if="canConfirm && view?.confirmed && !beforeStart"
          class="btn sm"
          :disabled="busy || loading"
          @click="cancelConfirm"
        >
          <RotateCcw class="mr-1 h-3.5 w-3.5" />取消确认
        </button>
      </div>
    </div>

    <div
      v-if="beforeStart && view"
      class="flex-none text-[12.5px] text-ink-3"
    >
      日报结算自 {{ view.startMonth }} 起，该月不结算。
    </div>

    <ListPane
      v-model:page="page"
      v-model:page-size="pageSize"
      v-model:search="keyword"
      header-filter
      search-enabled
      search-placeholder="搜索员工姓名…"
      :cols="COLS"
      :rows="searchedRows"
      :row-key="rowKeyOf"
      :empty-text="beforeStart ? '该月早于起算月，不结算' : '该月还没有重算结果'"
    >
      <template #cell-late="{ row }">
        <button
          class="text-left underline decoration-dotted underline-offset-2"
          type="button"
          @click.stop="openTip(row, 'late')"
        >
          {{ row.settleLateCount }}
          <span class="text-ink-3">/{{ row.lateAmount }}元</span>
        </button>
      </template>
      <template #cell-miss="{ row }">
        <button
          class="text-left underline decoration-dotted underline-offset-2"
          type="button"
          @click.stop="openTip(row, 'miss')"
        >
          {{ row.settleMissCount }}
          <span class="text-ink-3">/{{ row.missAmount }}元</span>
        </button>
      </template>
      <template #cell-adj="{ row }">
        <span class="text-ink-3">{{ adjustTextOf(row) }}</span>
      </template>
      <template #cell-pendingCount="{ row }">
        <span class="text-ink-3">{{ row.pendingCount }}</span>
      </template>
      <template #cell-unscheduledCount="{ row }">
        <span class="text-ink-3">{{ row.unscheduledCount }}</span>
      </template>
    </ListPane>

    <!-- 明细抽屉: 日期清单 / 次数 / 金额 / 微调 / 历次留痕 (共享 Drawer 壳, 不自绘浮层) -->
    <Drawer
      v-if="tip"
      :open="true"
      size="sm"
      module="personal"
      :title="`${tip.row.employeeName} · ${tip.kind === 'late' ? '迟交' : '漏交'}`"
      :dirty="tipDirty"
      :busy="busy"
      @close="tip = null"
    >
      <OaModalCard
        tone="accent"
        body-class="space-y-1 px-3.5 py-2.5 text-[12.5px] text-ink-2"
      >
        <div>
          <span class="text-ink-3">日期：</span>
          <span v-if="tipDates.length === 0">无</span>
          <span v-else>
            <span
              v-for="d in tipDates"
              :key="d.date + d.time"
              class="mr-2 inline-block"
            >{{ d.date }}<template v-if="d.time"> {{ d.time }}</template></span>
          </span>
        </div>
        <div class="text-ink-3">
          系统 {{ tipSystem }} 次 + 人事调整 {{ tipAdjust > 0 ? '+' : '' }}{{ tipAdjust }} = 结算 {{ tipSettled }} 次，
          扣 <span class="font-semibold text-ink">{{ tipAmount }} 元</span>
        </div>
      </OaModalCard>

      <OaModalCard
        v-if="canAdjust && editable"
        title="微调（加减几次，最少 0）"
      >
        <div class="space-y-3">
          <div class="flex items-center gap-3">
            <label class="flex items-center gap-1.5 text-[12px] text-ink-3">
              迟交
              <input
                v-if="tip.kind === 'late'"
                v-model.number="adjLate"
                class="inp w-16 text-right"
                type="number"
                step="1"
              >
              <span v-else>—</span>
            </label>
            <label class="flex items-center gap-1.5 text-[12px] text-ink-3">
              漏交
              <input
                v-if="tip.kind === 'miss'"
                v-model.number="adjMiss"
                class="inp w-16 text-right"
                type="number"
                step="1"
              >
              <span v-else>—</span>
            </label>
          </div>
          <OaFormField
            label="原因"
            required
          >
            <input
              v-model="adjReason"
              class="inp h-9 w-full text-[13px]"
              placeholder="原因（必填）"
              maxlength="500"
            >
          </OaFormField>
          <div class="flex justify-end gap-2">
            <button
              class="btn xs"
              type="button"
              @click="tip = null"
            >
              取消
            </button>
            <button
              class="btn xs blue"
              type="button"
              :disabled="busy"
              @click="saveAdjust"
            >
              保存微调
            </button>
          </div>
        </div>
      </OaModalCard>

      <OaModalCard title="历次调整">
        <div
          v-if="tip.row.adjusts.length > 0"
          class="space-y-1 text-[12px] text-ink-3"
        >
          <div
            v-for="(a, i) in tip.row.adjusts"
            :key="`${a.at}-${i}`"
          >
            {{ a.at }} · 迟交 {{ a.lateDelta > 0 ? '+' : '' }}{{ a.lateDelta }} / 漏交
            {{ a.missDelta > 0 ? '+' : '' }}{{ a.missDelta }} · {{ a.reason }}
          </div>
        </div>
        <div
          v-else
          class="text-[12px] text-ink-3"
        >
          无历次调整
        </div>
      </OaModalCard>
    </Drawer>

    <ConfirmBox
      v-if="ack"
      title="确认日报结算"
      :consequence="ackText"
      ok-text="确认"
      :busy="ackBusy"
      @close="ack = null"
      @ok="confirmAck"
    />
  </div>
</template>