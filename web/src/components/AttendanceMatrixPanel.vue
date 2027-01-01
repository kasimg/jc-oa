<script setup lang="ts">
// 考勤管理「人×日矩阵」页签 (刀 E 2026-11-12; 定案 21): 行 = 在职员工 (frozen 首列),
// 列 = 当月逐日 editable select 编辑器 (值域四档下拉; 请假类不进值域)。
// 格 = 状态色底 (dailyStatusCellBg) + ▲调整标记 (marked, historyLoader 懒加载留痕) +
// 排班制班次缩写徽标 (cell-editable 槽, 排班制可点换班); 点状态格 → select 选值 → 理由弹窗
// (ATT-1097) → daily-adjust/set; 封账/已确认月全格锁灰 (row.locked)。
// 月报九档行 (AttendanceMonthlyPanel) 保留聚合视图与封账入口不动 —— 矩阵是日结输入修正面。
// 行走平铺 (照 PayrollMonthlyGrid FlatRow): 列键 d-<date> 摊进行, 格值 = 贴片值/派生状态文案。
import { computed, onMounted, reactive, shallowRef } from 'vue'
import ListPane from '@/components/ListPane.vue'
import OaSelect from '@/components/OaSelect.vue'
import type { OaCol } from '@/components/OaTable.vue'
import type { OaCellHistoryItem } from '@/components/OaEditableCell.vue'
import AttendanceAdjustReasonModal from '@/components/AttendanceAdjustReasonModal.vue'
import AttendanceScheduleCellModal from '@/components/AttendanceScheduleCellModal.vue'
import { useTableHeaderFilter } from '@/composables/useTableHeaderFilter'
import { ATT_GROUP_OPTIONS, dailyStatusCellBg, loadAttendanceGroupOptions } from '@/data/attendance'
import { attendanceAdjustValueOpts as adjustOptions, attendanceMonthOpts as MONTH_OPTIONS } from '@/data/filters/attendance'
import {
  ATT_MATRIX, fetchAttendanceAdjustLogs, loadAttendanceMatrix,
  type AttendanceMatrixDayCell, type AttendanceMatrixRow,
} from '@/data/attendanceMatrix'
import { ADJUST_VALUE_OPTIONS, ADJUST_VALUES } from '@/data/attendanceVocab'
import { useKeepAliveRefresh } from '@/composables/useKeepAliveRefresh'
import { reqSeq } from '@/utils/reqSeq'
import { todayText, yearCandidates } from '@/utils/format'

// 年月+考勤组筛选 (缺省当月/第一个启用组; 像月报一样必须选具体组; 选保密区排班制组时
// 后端按 21~20 周期窗口返回 days, 列头跨月用 M/D)
const now = todayText()
const query = reactive({ groupId: '', year: now.slice(0, 4), month: String(Number(now.slice(5, 7))) })
const YEAR_OPTIONS = yearCandidates(now.slice(0, 4)).map((y) => ({ v: y, t: `${y} 年` }))
const groupOptions = computed(() => ATT_GROUP_OPTIONS.map((g) => ({
  v: g.id, t: g.name + (g.enabled ? '' : '（停用）'),
})))

// 竞态守卫 (连续改年月两发筛选, 晚到 reload 早返回不覆写; data 层另有 matrixSeq 双保险)
const panelSeq = reqSeq()

async function reload(): Promise<void> {
  if (!query.groupId) return
  const my = panelSeq.next()
  await loadAttendanceMatrix({ year: query.year, month: query.month, groupId: query.groupId })
  if (!panelSeq.isLatest(my)) return
}
// 露面重拉用 length 守卫跳过首启 (D4③): 首启由 onMounted 负责, 防双发
useKeepAliveRefresh(() => {
  if (ATT_MATRIX.length) void reload().catch(() => {})
})

function onFilterChange(): void {
  page.value = 1
  void reload().catch(() => {})
}

// ──── 行平铺 + 动态日期列 (当月 1~31; 列集 = 首行 days 快照, 空表折空) ────

/** 平铺行: 日期格键 d-<date> 摊进行, 格值 = 贴片值 (String 码) / 派生状态文案 / '' */
type MatrixFlatRow = AttendanceMatrixRow & Record<string, unknown>

const flatRows = computed<MatrixFlatRow[]>(() => ATT_MATRIX.map((r) => {
  const flat: MatrixFlatRow = { ...r }
  for (const d of r.days) {
    flat[`d-${d.date}`] = d.adjustValue != null ? String(d.adjustValue) : d.statusText
  }
  return flat
}))

const days = computed<AttendanceMatrixDayCell[]>(() => ATT_MATRIX[0]?.days ?? [])
/** 特殊 21~20 周期列轴 (首日 21 号且末日 20 号 → 跨月周期; 自然月为 1 号~月末) */
const isCycleAxis = computed(() => {
  const list = days.value
  if (list.length < 2) return false
  return list[0]!.date.slice(8, 10) === '21'
    && list[list.length - 1]!.date.slice(8, 10) === '20'
})
/** 当前窗口提示 (YYYY-MM-DD ~ YYYY-MM-DD) */
const periodRangeText = computed(() => (days.value.length > 0
  ? `${days.value[0]!.date} ~ ${days.value[days.value.length - 1]!.date}`
  : ''))

function dayTitleOf(date: string): string {
  const day = String(Number(date.slice(8, 10)))
  return isCycleAxis.value ? `${Number(date.slice(5, 7))}/${day}` : day
}

/** 行内取格 (列闭包捕日期) */
function cellOf(row: AttendanceMatrixRow, date: string): AttendanceMatrixDayCell | undefined {
  return row.days.find((d) => d.date === date)
}

/** 值域下拉 (码走 String 键; 文案照后端 adjustValueText 同词; 选项在 data/filters) */
const cols = computed<OaCol<MatrixFlatRow>[]>(() => {
  const base: OaCol<MatrixFlatRow>[] = [
    {
      key: 'empName', title: '员工', strong: true, frozen: true, width: 'w-28',
      filterType: 'enum',
      tip: (r) => (r.groupName ? `考勤组：${r.groupName}` : '未挂考勤组'),
    },
  ]
  const dayCols: OaCol<MatrixFlatRow>[] = days.value.map((d) => ({
    key: `d-${d.date}`,
    title: dayTitleOf(d.date),
    type: 'editable',
    width: isCycleAxis.value ? 'w-14' : 'w-12',
    filterType: 'enum',
    filterValue: (row) => {
      const cell = cellOf(row, d.date)
      return cell?.adjustValueText || cell?.statusText || ''
    },
    options: () => adjustOptions,
    onSave: (row, _col, v) => openAdjustReason(row, d.date, v),
    locked: (row) => row.locked,
    marked: (row) => cellOf(row, d.date)?.adjustValue != null,
    // ▲ 只挂贴片格 (留痕与贴片同源 = adjust 行; 无贴片格无痕可查)
    historyLoader: (row) => (cellOf(row, d.date)?.adjustValue != null
      ? loadAdjustHistory(row, d.date)
      : null),
    cellStyle: (row) => {
      const bg = dailyStatusCellBg(cellOf(row, d.date)?.status ?? null)
      return bg ? { background: bg } : undefined
    },
    tip: (row) => {
      const cell = cellOf(row, d.date)
      if (cell?.adjustValueText) return `已调整：${cell.adjustValueText}`
      return cell?.statusText ? `派生状态：${cell.statusText}` : ''
    },
  }))
  return [...base, ...dayCols]
})

// ──── 点状态格 → 理由弹窗 (resolve/reject 桥接格组件 Promise; 提交值恒来自 options 四档) ────

interface PendingAdjust {
  row: AttendanceMatrixRow
  date: string
  code: number
  valueText: string
  resolve: () => void
  reject: (e: Error) => void
}
const pending = shallowRef<PendingAdjust | null>(null)
const reasonOpen = shallowRef(false)

function openAdjustReason(row: AttendanceMatrixRow, date: string, v: string | number): Promise<void> {
  return new Promise((resolve, reject) => {
    const code = Number(v)
    pending.value = {
      row, date, code, resolve, reject,
      valueText: ADJUST_VALUE_OPTIONS.find((o) => o.code === code)?.label ?? String(v),
    }
    reasonOpen.value = true
  })
}

/** 弹窗保存成功 (写后 data 层已重拉台账, 格随 ATT_MATRIX 换水回灌) */
function onAdjusted(): void {
  pending.value?.resolve()
  pending.value = null
}

/** 取消 = 不调整, 格静默回原值 (不染红) */
function onCancelAdjust(): void {
  pending.value?.resolve()
  pending.value = null
}

// ──── 点班次徽标 → 换班弹窗 (排班制组格内才有可点徽标; adjustGate 通道带封账闸) ────

/** 班次缩写 (班次名前两字; 全站班次名短词口径, 列宽 w-12 放两字徽标) */
function shiftAbbr(name: string): string {
  return name.slice(0, 2)
}

const page = shallowRef(1)
const pageSize = shallowRef(20)
const shiftOpen = shallowRef(false)
const shiftRow = shallowRef<AttendanceMatrixRow | null>(null)
const shiftDate = shallowRef('')
const shiftId = shallowRef('')

function openShiftModal(row: AttendanceMatrixRow, date: string): void {
  if (row.locked) return
  shiftRow.value = row
  shiftDate.value = date
  shiftId.value = cellOf(row, date)?.shiftId ?? ''
  shiftOpen.value = true
}

function onShiftSaved(): void {
  shiftOpen.value = false
}

// ──── ▲留痕 (懒加载; 词面面板拼装, 倒序最新在前) ────

async function loadAdjustHistory(row: AttendanceMatrixRow, date: string): Promise<OaCellHistoryItem[]> {
  const logs = await fetchAttendanceAdjustLogs(row.employeeId, date)
  return logs.map((l) => ({
    time: l.createdAt,
    text: `${l.sourceText} · ${l.adjustValueText} ← ${l.derivedStatusText || '无日结'} · ${l.reason}`,
  }))
}

const matrixFilter = useTableHeaderFilter<MatrixFlatRow>(
  () => flatRows.value,
  () => cols.value,
  { topFilterKey: () => [query.groupId, query.year, query.month] },
)

onMounted(async () => {
  try {
    await loadAttendanceGroupOptions()
  } catch {
    // 候选拉取失败: 组下拉空, 不阻塞空态
  }
  if (!query.groupId) {
    query.groupId = ATT_GROUP_OPTIONS.find((g) => g.enabled)?.id ?? ATT_GROUP_OPTIONS[0]?.id ?? ''
  }
  await reload().catch(() => {})
})
</script>

<template>
  <div class="flex min-h-0 flex-1 flex-col">
    <ListPane
      v-model:page="page"
      v-model:page-size="pageSize"
      v-model:col-filters="matrixFilter.colFilters.value"
      v-model:sort="matrixFilter.sort.value"
      header-filter
      :cols="cols"
      :rows="matrixFilter.filteredRows.value"
      :row-key="(r: MatrixFlatRow) => r.employeeId"
      :conflict-cols="matrixFilter.conflictCols.value"
      :facet-loader="matrixFilter.facetLoader"
      :filter-epoch="matrixFilter.filterEpoch.value"
      min-width="min-w-[1100px]"
      empty-text="该月暂无在职员工"
    >
      <template #top-left>
        <div class="flex flex-wrap items-center gap-2">
          <OaSelect
            :model-value="query.groupId"
            size="md"
            :options="groupOptions"
            class="iw-m"
            @update:model-value="(v: string) => { query.groupId = v; onFilterChange() }"
          />
          <OaSelect
            :model-value="query.year"
            size="md"
            :options="YEAR_OPTIONS"
            class="iw-s"
            @update:model-value="(v: string) => { query.year = v; onFilterChange() }"
          />
          <OaSelect
            :model-value="query.month"
            size="md"
            :options="MONTH_OPTIONS"
            class="iw-s"
            @update:model-value="(v: string) => { query.month = v; onFilterChange() }"
          />
          <span
            v-if="periodRangeText"
            class="text-[12.5px] text-ink-3"
          >周期：{{ periodRangeText }}</span>
        </div>
      </template>

      <template #cell-editable="{ row, col }">
        <template v-if="String(col.key).startsWith('d-')">
          <button
            v-if="row.attendanceType === 2 && cellOf(row, String(col.key).slice(2))?.shiftName"
            type="button"
            class="badge plain mx-0.5 !px-1.5 !py-0 text-[10.5px]"
            :title="`班次：${cellOf(row, String(col.key).slice(2))?.shiftName}`"
            @click.stop="openShiftModal(row, String(col.key).slice(2))"
          >
            {{ shiftAbbr(cellOf(row, String(col.key).slice(2))?.shiftName ?? '') }}
          </button>
          <span
            v-else-if="cellOf(row, String(col.key).slice(2))?.shiftName"
            class="mx-0.5 text-[10.5px] text-ink-3"
            :title="`班次：${cellOf(row, String(col.key).slice(2))?.shiftName}`"
          >
            {{ shiftAbbr(cellOf(row, String(col.key).slice(2))?.shiftName ?? '') }}
          </span>
        </template>
      </template>
    </ListPane>

    <AttendanceAdjustReasonModal
      v-model:open="reasonOpen"
      :employee-id="pending?.row.employeeId ?? ''"
      :employee-name="pending?.row.empName ?? ''"
      :date="pending?.date ?? ''"
      :value-text="pending?.valueText ?? ''"
      :value-code="pending?.code ?? ADJUST_VALUES.exemptNormal"
      @saved="onAdjusted"
      @cancel="onCancelAdjust"
    />
    <AttendanceScheduleCellModal
      v-model:open="shiftOpen"
      adjust-gate
      :employee-id="shiftRow?.employeeId ?? ''"
      :employee-name="shiftRow?.empName ?? ''"
      :work-date="shiftDate"
      :shift-id="shiftId"
      @saved="onShiftSaved"
    />
  </div>
</template>
