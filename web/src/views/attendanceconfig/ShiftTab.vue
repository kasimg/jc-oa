<script setup lang="ts">
// 考勤管理「班次管理」页签 — 班次分页表 + 新建/编辑弹窗 + 删除确认
// 读 GET /api/attendance/shifts?page&size (V144 刀1); 写经 AttendanceShiftModal (POST /shift/save)
// 与删除确认 (POST /shift/delete, 仍被考勤组挂接整次拒 ATT-1046 原句上屏)。
// 工时/连写词面 (span) 由后端折算带出, 本页不现算。
import { onMounted, ref, shallowRef } from 'vue'
import ListPane from '@/components/ListPane.vue'
import type { OaCol } from '@/components/OaTable.vue'
import AttendanceShiftModal from '@/components/AttendanceShiftModal.vue'
import ConfirmBox from '@/components/ConfirmBox.vue'
import { useServerTableFilter } from '@/composables/useServerTableFilter'
import {
  ATT_SHIFTS, deleteAttendanceShift, loadAttendanceShifts, shiftTypeBadge,
  type AttendanceShiftRow,
} from '@/data/attendanceconfig'
import {
  defaultShiftLabel,
  queryAttendanceShiftFacets,
  shiftTypeLabel,
} from '@/data/attendanceHeaderFilter'
import { submitWithToast, toast } from '@/stores/toast'

const keyword = shallowRef('')

// ──── 列表 (ListPane 一卡, 服务端分页区内滚; 名称带色词与默认徽标走 cell 槽) ────

function rowIdOf(r: AttendanceShiftRow): string {
  return r.id
}

const shiftCols: OaCol<AttendanceShiftRow>[] = [
  { key: 'shiftName', title: '名称', filterType: 'text', filterValue: (r) => r.name },
  { key: 'shiftType', title: '类型', type: 'badge', filterType: 'enum', filterValue: (r) => String(r.shiftType), filterLabel: shiftTypeLabel, text: (r) => r.shiftTypeText, tone: (r) => shiftTypeBadge(r.shiftType) },
  { key: 'span', title: '上下班', filterType: 'text', text: (r) => r.span || '—' },
  { key: 'rest', title: '休息段', filterType: 'text', filterValue: (r) => (r.restStart && r.restEnd ? `${r.restStart} ~ ${r.restEnd}` : ''), text: (r) => (r.restStart && r.restEnd ? `${r.restStart} ~ ${r.restEnd}` : '—') },
  { key: 'card', title: '可打卡时段', filterType: 'text', text: (r) => `${r.cardStart || '—'} ~ ${r.cardEnd || '—'}` },
  { key: 'grace', title: '迟到宽限', num: true, filterType: 'num', filterValue: (r) => r.graceMinutes, text: (r) => `${r.graceMinutes} 分` },
  { key: 'hours', title: '工时', num: true, filterType: 'num', filterValue: (r) => r.workHours, text: (r) => `${r.workHours} 小时` },
  { key: 'isDefault', title: '默认', filterType: 'enum', filterValue: (r) => String(Boolean(r.isDefault)), filterLabel: defaultShiftLabel },
  {
    key: 'op',
    title: '操作',
    type: 'actions',
    acts: () => [
      { k: 'edit', t: '编辑', icon: 'pencil' },
      { k: 'del', t: '删除', icon: 'trash', danger: true },
    ],
  },
]

const shiftFilter = useServerTableFilter<AttendanceShiftRow>({
  cols: () => shiftCols,
  total: () => ATT_SHIFTS.total,
  topFilterKey: () => keyword.value.trim(),
  immediate: false,
  loadPage: (q) => loadAttendanceShifts({
    keyword: keyword.value.trim(),
    page: q.page,
    size: q.pageSize,
    colFilters: q.colFilters,
    sort: q.sort,
  }),
  loadFacets: (colKey, kw, activeFilters) =>
    queryAttendanceShiftFacets({ keyword: keyword.value.trim() }, colKey, kw, activeFilters),
  onError: (e) => {
    toast(e instanceof Error && e.message ? e.message : '读取班次失败，请重试', 'err')
  },
})

function onShiftAct(row: AttendanceShiftRow, key: string): void {
  if (key === 'edit') openEdit(row)
  else if (key === 'del') delTarget.value = row
}

async function reload(): Promise<void> {
  await shiftFilter.reload()
}

// ──── 新增/编辑弹窗 ────
const modalOpen = ref(false)
const editRow = ref<AttendanceShiftRow | null>(null)
function openCreate(): void {
  editRow.value = null
  modalOpen.value = true
}
function openEdit(row: AttendanceShiftRow): void {
  editRow.value = row
  modalOpen.value = true
}
/** 面板动作把手 (卡内钮行退役): 「新建班次」钮住考勤页页头 #tab-actions, 直调本面板 openCreate */
defineExpose({ openCreate })

// ──── 删除确认 ────
const delTarget = ref<AttendanceShiftRow | null>(null)
const delBusy = ref(false)
async function confirmDelete(): Promise<void> {
  const row = delTarget.value
  if (!row || delBusy.value) return
  delBusy.value = true
  if (await submitWithToast(() => deleteAttendanceShift(row.id), '班次已删除')) {
    delTarget.value = null
  }
  delBusy.value = false
}

onMounted(() => {
  void reload()
})
</script>

<template>
  <div class="flex min-h-0 flex-1 flex-col gap-4">
    <ListPane
      v-model:search="keyword"
      v-model:page="shiftFilter.page.value"
      v-model:page-size="shiftFilter.pageSize.value"
      v-model:col-filters="shiftFilter.colFilters.value"
      v-model:sort="shiftFilter.sort.value"
      header-filter
      search-enabled
      search-placeholder="搜索班次名称…"
      :cols="shiftFilter.visibleCols.value"
      :rows="ATT_SHIFTS.rows"
      :total="ATT_SHIFTS.total"
      :row-key="rowIdOf"
      :conflict-cols="shiftFilter.conflictCols.value"
      :facet-loader="shiftFilter.facetLoader"
      :filter-epoch="shiftFilter.filterEpoch.value"
      empty-text="还没有班次"
      @act="onShiftAct"
    >
      <template #cell-shiftName="{ row }">
        <span class="font-semibold text-ink">{{ row.name }}</span>
        <span
          v-if="row.color"
          class="ml-1.5 text-[11px] text-ink-3"
        >{{ row.color }}</span>
      </template>
      <template #cell-isDefault="{ row }">
        <span
          v-if="row.isDefault"
          class="badge up"
        >默认</span>
        <span
          v-else
          class="text-ink-3"
        >—</span>
      </template>
    </ListPane>

    <AttendanceShiftModal
      v-model:open="modalOpen"
      :edit-row="editRow"
    />

    <ConfirmBox
      v-if="delTarget"
      title="删除班次"
      :consequence="`将删除班次「${delTarget.name}」。`"
      ok-text="确认删除"
      :busy="delBusy"
      @close="delTarget = null"
      @ok="confirmDelete"
    />
  </div>
</template>
