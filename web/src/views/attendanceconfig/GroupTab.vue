<script setup lang="ts">
// 考勤管理「考勤组管理」页签 — 组分页表 (V144 新形: 组类型/班次/双周工作日) + 成员抽屉 + 特殊日期抽屉
// 读 GET /api/attendance/groups (keyword/enabled 筛选); 写经 AttendanceGroupModal (POST /group/save
// 新形挂 shiftId)、删除确认 (POST /group/delete, 仍有在册成员拒 ATT-1013)、成员挂/摘抽屉与特殊日期抽屉。
import { onMounted, ref, shallowRef } from 'vue'
import ListPane from '@/components/ListPane.vue'
import type { OaCol } from '@/components/OaTable.vue'
import AttendanceGroupModal from '@/components/AttendanceGroupModal.vue'
import AttendanceMemberDrawer from '@/components/AttendanceMemberDrawer.vue'
import AttendanceSpecialDayDrawer from '@/components/AttendanceSpecialDayDrawer.vue'
import AttendanceGroupCardPointsDrawer from '@/components/AttendanceGroupCardPointsDrawer.vue'
import ConfirmBox from '@/components/ConfirmBox.vue'
import { useServerTableFilter } from '@/composables/useServerTableFilter'
import {
  ATT_GROUPS, deleteAttendanceGroup, loadAttendanceGroups, workdaysText,
  type AttendanceGroupRow,
} from '@/data/attendance'
import { attendanceTypeDegraded } from '@/data/attendanceconfig'
import {
  enabledLabel,
  groupTypeLabel,
  queryAttendanceGroupFacets,
  workdayLabels,
} from '@/data/attendanceHeaderFilter'
import { toggleBadge } from '@/data/leave'
import { submitWithToast, toast } from '@/stores/toast'

const keyword = shallowRef('')

// ──── 列表 (ListPane 一卡两段, 服务端分页区内滚; 组类型/班次/工作日复合格走 cell 槽) ────

function rowIdOf(r: AttendanceGroupRow): string {
  return r.id
}

const groupCols: OaCol<AttendanceGroupRow>[] = [
  { key: 'name', title: '名称', strong: true, filterType: 'text' },
  { key: 'attType', title: '组类型', filterType: 'enum', filterValue: (r) => String(r.attendanceType), filterLabel: groupTypeLabel },
  { key: 'shift', title: '班次', filterType: 'enum', filterValue: (r) => r.shiftId },
  { key: 'workdays', title: '工作日', filterType: 'multi', filterValues: (r) => workdayLabels(r.workdays) },
  { key: 'memberCount', title: '成员数', num: true, filterType: 'num' },
  { key: 'enabled', title: '状态', type: 'badge', filterType: 'enum', filterValue: (r) => String(Boolean(r.enabled)), filterLabel: enabledLabel, text: (r) => (r.enabled ? '启用' : '停用'), tone: (r) => toggleBadge(r.enabled) },
  { key: 'createdAt', title: '创建时间', filterType: 'date', text: (r) => r.createdAt || '—' },
  {
    key: 'op',
    title: '操作',
    type: 'actions',
    acts: () => [
      { k: 'members', t: '成员', icon: 'users' },
      { k: 'special', t: '特殊日期', icon: 'calendar' },
      { k: 'cardPoints', t: '打卡点', icon: 'key' },
      { k: 'edit', t: '编辑', icon: 'pencil' },
      { k: 'del', t: '删除', icon: 'trash', danger: true },
    ],
  },
]

const groupFilter = useServerTableFilter<AttendanceGroupRow>({
  cols: () => groupCols,
  total: () => ATT_GROUPS.total,
  topFilterKey: () => keyword.value.trim(),
  immediate: false,
  loadPage: async (q) => {
    await loadAttendanceGroups({
      keyword: keyword.value.trim(),
      page: q.page,
      size: q.pageSize,
      colFilters: q.colFilters,
      sort: q.sort,
    })
    groupFilter.seedLabels(
      'shift',
      ATT_GROUPS.rows
        .filter((r) => r.shiftId && r.shiftName)
        .map((r) => [r.shiftId, r.shiftName] as const),
    )
  },
  loadFacets: (colKey, kw, activeFilters) =>
    queryAttendanceGroupFacets({ keyword: keyword.value.trim() }, colKey, kw, activeFilters),
  onError: (e) => {
    toast(e instanceof Error && e.message ? e.message : '读取考勤组失败，请重试', 'err')
  },
})

function onGroupAct(row: AttendanceGroupRow, key: string): void {
  if (key === 'members') openMembers(row)
  else if (key === 'special') openSpecial(row)
  else if (key === 'cardPoints') openCardPoints(row)
  else if (key === 'edit') openEdit(row)
  else if (key === 'del') delTarget.value = row
}

async function reload(): Promise<void> {
  await groupFilter.reload()
}

// ──── 新增/编辑弹窗 / 成员抽屉 / 特殊日期抽屉 ────
const modalOpen = ref(false)
const editGroup = ref<AttendanceGroupRow | null>(null)
function openCreate(): void {
  editGroup.value = null
  modalOpen.value = true
}
function openEdit(row: AttendanceGroupRow): void {
  editGroup.value = row
  modalOpen.value = true
}
/** 面板动作把手 (卡内钮行退役): 「新建考勤组」钮住考勤页页头 #tab-actions, 直调本面板 openCreate */
defineExpose({ openCreate })

const memberOpen = ref(false)
const memberGroup = ref<AttendanceGroupRow | null>(null)
function openMembers(row: AttendanceGroupRow): void {
  memberGroup.value = row
  memberOpen.value = true
}

const specialOpen = ref(false)
const specialGroup = ref<AttendanceGroupRow | null>(null)
function openSpecial(row: AttendanceGroupRow): void {
  specialGroup.value = row
  specialOpen.value = true
}

const cardPointsOpen = ref(false)
const cardPointsGroup = ref<AttendanceGroupRow | null>(null)
function openCardPoints(row: AttendanceGroupRow): void {
  cardPointsGroup.value = row
  cardPointsOpen.value = true
}

// ──── 删除确认 ────
const delTarget = ref<AttendanceGroupRow | null>(null)
const delBusy = ref(false)
async function confirmDelete(): Promise<void> {
  const row = delTarget.value
  if (!row || delBusy.value) return
  delBusy.value = true
  if (await submitWithToast(() => deleteAttendanceGroup(row.id), '考勤组已删除')) {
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
      v-model:page="groupFilter.page.value"
      v-model:page-size="groupFilter.pageSize.value"
      v-model:col-filters="groupFilter.colFilters.value"
      v-model:sort="groupFilter.sort.value"
      header-filter
      search-enabled
      search-placeholder="搜索考勤组名称…"
      :cols="groupFilter.visibleCols.value"
      :rows="ATT_GROUPS.rows"
      :total="ATT_GROUPS.total"
      :row-key="rowIdOf"
      :conflict-cols="groupFilter.conflictCols.value"
      :facet-loader="groupFilter.facetLoader"
      :filter-epoch="groupFilter.filterEpoch.value"
      empty-text="还没有考勤组"
      @act="onGroupAct"
    >
      <template #cell-attType="{ row }">
        {{ row.attendanceTypeText || '—' }}
        <span
          v-if="attendanceTypeDegraded(row.attendanceType)"
          class="ml-1 text-[11px] text-ink-3"
        >（按固定班降级）</span>
      </template>
      <template #cell-shift="{ row }">
        <span class="font-semibold text-ink">{{ row.shiftName || '—' }}</span>
        <span
          v-if="row.shiftSpan"
          class="block text-[11.5px] text-ink-3"
        >{{ row.shiftSpan }}</span>
      </template>
      <template #cell-workdays="{ row }">
        {{ workdaysText(row.workdays) }}
        <span
          v-if="row.biweekly && row.workdays2?.length"
          class="block text-[11.5px] text-ink-3"
        >下周 {{ workdaysText(row.workdays2) }}</span>
      </template>
    </ListPane>

    <AttendanceGroupModal
      v-model:open="modalOpen"
      :edit-row="editGroup"
    />
    <AttendanceMemberDrawer
      v-model:open="memberOpen"
      :group="memberGroup"
    />
    <AttendanceSpecialDayDrawer
      v-model:open="specialOpen"
      :group="specialGroup"
    />
    <AttendanceGroupCardPointsDrawer
      v-model:open="cardPointsOpen"
      :group="cardPointsGroup"
      @saved="reload"
    />

    <ConfirmBox
      v-if="delTarget"
      title="删除考勤组"
      :consequence="`将删除考勤组「${delTarget.name}」。`"
      ok-text="确认删除"
      :busy="delBusy"
      @close="delTarget = null"
      @ok="confirmDelete"
    />
  </div>
</template>
