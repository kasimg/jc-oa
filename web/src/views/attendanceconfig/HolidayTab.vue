<script setup lang="ts">
// 考勤管理「节假日」页签 — 按年台账 + 年切换器 + 新建/编辑弹窗 + 删除确认
// 读 GET /api/attendance/holidays?year= (year 空 = 后端当年口径); 写经 AttendanceHolidayModal
// (POST /holiday/save, 日期行内唯一 ATT-1056 原句上屏) 与删除确认 (POST /holiday/delete)。
import { computed, onMounted, ref, shallowRef } from 'vue'
import ListPane from '@/components/ListPane.vue'
import OaSelect from '@/components/OaSelect.vue'
import type { OaCol } from '@/components/OaTable.vue'
import AttendanceHolidayModal from '@/components/AttendanceHolidayModal.vue'
import ConfirmBox from '@/components/ConfirmBox.vue'
import { useTableHeaderFilter } from '@/composables/useTableHeaderFilter'
import {
  ATT_HOLIDAYS, deleteAttendanceHoliday, holidayTypeBadge, loadAttendanceHolidays,
  type AttendanceHolidayRow,
} from '@/data/attendanceconfig'
import { readWithToast, submitWithToast } from '@/stores/toast'
import { todayText, yearCandidates } from '@/utils/format'

/** 默认年 = 今天年; 清空年下拉回落到今天年 (年度聚合语义要求 year 非空) */
const THIS_YEAR = todayText().slice(0, 4)
const year = ref(THIS_YEAR)
const yearOpts = yearCandidates(THIS_YEAR).map((y) => ({ v: y, t: y }))
const search = shallowRef('')
const busy = ref(false)

// ──── 列表 (ListPane 一卡两段, 按年台账前端切片区内滚) ────

function rowIdOf(r: AttendanceHolidayRow): string {
  return r.id
}

const holidayCols: OaCol<AttendanceHolidayRow>[] = [
  { key: 'holidayDate', title: '日期', strong: true, filterType: 'date' },
  { key: 'dayType', title: '类型', type: 'badge', filterType: 'enum', filterValue: (r) => r.dayTypeText, text: (r) => r.dayTypeText, tone: (r) => holidayTypeBadge(r.dayType) },
  { key: 'name', title: '名称', filterType: 'text', text: (r) => r.name || '—' },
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
const page = shallowRef(1)
const pageSize = shallowRef(20)

const holidayBaseRows = computed(() => {
  const kw = search.value.trim().toLowerCase()
  if (!kw) return ATT_HOLIDAYS.rows
  return ATT_HOLIDAYS.rows.filter((r) =>
    (r.name || '').toLowerCase().includes(kw) || r.holidayDate.toLowerCase().includes(kw))
})

const holidayFilter = useTableHeaderFilter<AttendanceHolidayRow>(
  () => holidayBaseRows.value,
  () => holidayCols,
  { topFilterKey: () => [year.value, search.value.trim()] },
)

function onHolidayAct(row: AttendanceHolidayRow, key: string): void {
  if (key === 'edit') openEdit(row)
  else if (key === 'del') delTarget.value = row
}

async function reload(): Promise<void> {
  if (busy.value) return
  busy.value = true
  await readWithToast(() => loadAttendanceHolidays(year.value), '读取节假日失败，请重试')
  busy.value = false
}

function onYearChange(v: string): void {
  year.value = v || THIS_YEAR
  page.value = 1
  void reload()
}

// ──── 新增/编辑弹窗 ────
const modalOpen = ref(false)
const editRow = ref<AttendanceHolidayRow | null>(null)
function openCreate(): void {
  editRow.value = null
  modalOpen.value = true
}
function openEdit(row: AttendanceHolidayRow): void {
  editRow.value = row
  modalOpen.value = true
}
/** 面板动作把手 (卡内钮行退役): 「新建节假日」钮住考勤页页头 #tab-actions, 直调本面板 openCreate */
defineExpose({ openCreate })

// ──── 删除确认 ────
const delTarget = ref<AttendanceHolidayRow | null>(null)
const delBusy = ref(false)
async function confirmDelete(): Promise<void> {
  const row = delTarget.value
  if (!row || delBusy.value) return
  delBusy.value = true
  if (await submitWithToast(() => deleteAttendanceHoliday(row.id), '节假日已删除')) {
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
      v-model:search="search"
      v-model:page="page"
      v-model:page-size="pageSize"
      v-model:col-filters="holidayFilter.colFilters.value"
      v-model:sort="holidayFilter.sort.value"
      header-filter
      search-enabled
      search-placeholder="搜索节假日名称 / 日期…"
      :cols="holidayCols"
      :rows="holidayFilter.filteredRows.value"
      :row-key="rowIdOf"
      :conflict-cols="holidayFilter.conflictCols.value"
      :facet-loader="holidayFilter.facetLoader"
      :filter-epoch="holidayFilter.filterEpoch.value"
      :empty-text="`${year} 年还没有节假日记录`"
      @act="onHolidayAct"
    >
      <template #top-left>
        <OaSelect
          class="iw-s"
          size="md"
          :options="yearOpts"
          :model-value="year"
          @update:model-value="onYearChange"
        />
      </template>
    </ListPane>

    <AttendanceHolidayModal
      v-model:open="modalOpen"
      :edit-row="editRow"
    />

    <ConfirmBox
      v-if="delTarget"
      title="删除节假日"
      :consequence="`将删除 ${delTarget.holidayDate} 的「${delTarget.name || delTarget.dayTypeText}」记录。`"
      ok-text="确认删除"
      :busy="delBusy"
      @close="delTarget = null"
      @ok="confirmDelete"
    />
  </div>
</template>
