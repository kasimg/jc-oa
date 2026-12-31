<script setup lang="ts">
// 组织架构右栏 · 部门岗位列表 —— 只查直属部门 (GET /org/positions?departmentId=), 含停用岗位。
// 局部状态不写全局 ORG_POSITIONS; 接入表头合并排序筛选与交叉分面 (ADR 0018 / Ticket 09)。
import { ref, shallowRef, watch } from 'vue'
import { Unlock, X } from 'lucide-vue-next'
import ConfirmBox from '@/components/ConfirmBox.vue'
import Drawer from '@/components/Drawer.vue'
import ListPane from '@/components/ListPane.vue'
import OaFormField from '@/components/OaFormField.vue'
import OaModalCard from '@/components/OaModalCard.vue'
import type { OaCol, OaRowAct } from '@/components/OaTable.vue'
import OrgPositionModal from '@/components/OrgPositionModal.vue'
import OrgPositionMergeModal from '@/components/OrgPositionMergeModal.vue'
import OrgPositionRelationDrawer from '@/components/OrgPositionRelationDrawer.vue'
import OrgPositionLevelDrawer from '@/components/OrgPositionLevelDrawer.vue'
import OrgPositionHistoryDrawer from '@/components/OrgPositionHistoryDrawer.vue'
import { useFormDirty } from '@/composables/useFormDirty'
import { useServerTableFilter } from '@/composables/useServerTableFilter'
import {
  ORG_JOB_LEVELS, POSITION_STATUSES, disablePosition, fetchPositionsPage,
  positionStatusBadge, positionStatusLabel, positionStatusText, queryOrgPositionFacets,
  reEnablePosition, removePosition, type OrgPositionRow,
} from '@/data/org'
import { submitWithToast } from '@/stores/toast'

const props = defineProps<{ departmentId: string }>()

const rows = ref<OrgPositionRow[]>([])
const total = ref(0)
const hiddenColumns = ref<string[]>([])
const keyword = shallowRef('')

const rowMenuActs: OaRowAct[] = [
  { k: 'relation', t: '汇报关系', icon: 'users' },
  { k: 'level', t: '职级范围', icon: 'scale' },
  { k: 'history', t: '变更记录', icon: 'eye' },
  { k: 'merge', t: '合并', icon: 'merge' },
  { k: 'delete', t: '删除', icon: 'trash', danger: true },
]

function rowIdOf(r: OrgPositionRow): string {
  return r.id
}

function levelName(id: string): string {
  return id ? (ORG_JOB_LEVELS.find((r) => r.id === id)?.name ?? id) : ''
}

/** 职级范围压成一行 (空档跳过) */
function levelRangeText(row: OrgPositionRow): string {
  const parts: string[] = []
  const d = levelName(row.defaultJobLevelId)
  const t = levelName(row.jobLevelTopId)
  const f = levelName(row.jobLevelFloorId)
  if (d) parts.push(`默认 ${d}`)
  if (t) parts.push(`最高 ${t}`)
  if (f) parts.push(`最低 ${f}`)
  return parts.join(' · ')
}

const posCols: OaCol<OrgPositionRow>[] = [
  { key: 'posName', title: '岗位', filterType: 'text', text: (r) => r.name || '—', aclFields: ['posName', 'name'] },
  { key: 'jobTitleGroupFullname', title: '类别', filterType: 'enum', text: (r) => r.jobTitleGroupFullname || r.categoryName || '—', aclFields: ['jobTitleGroupFullname', 'jobTitleGroupId', 'categoryName'] },
  { key: 'levelRange', title: '职级范围', filterType: 'enum', text: (r) => levelRangeText(r) || '未设', aclFields: ['levelRange', 'defaultJobLevelId', 'jobLevelTopId', 'jobLevelFloorId'] },
  { key: 'currentEmpCount', title: '在职', num: true, filterType: 'num', aclFields: ['currentEmpCount'] },
  { key: 'status', title: '状态', type: 'badge', filterType: 'enum', text: (r) => positionStatusText(r.status), tone: (r) => positionStatusBadge(r.status), filterLabel: positionStatusLabel, aclFields: ['status'] },
  {
    key: 'op',
    title: '操作',
    type: 'actions',
    acts: (r): OaRowAct[] => [
      { k: 'edit', t: '编辑', icon: 'pencil' },
      r.status === POSITION_STATUSES.disabled
        ? { k: 'enable', t: '启用', icon: 'play' }
        : { k: 'disable', t: '停用', icon: 'lock' },
      ...rowMenuActs,
    ],
  },
]

const {
  page,
  pageSize: size,
  colFilters,
  sort,
  filterEpoch,
  loading,
  loadError: error,
  visibleCols,
  conflictCols,
  facetLoader,
  reload: runQuery,
  resetAll,
  seedLabels,
} = useServerTableFilter<OrgPositionRow>({
  cols: () => posCols,
  total: () => total.value,
  hiddenColumns: () => hiddenColumns.value,
  topFilterKey: () => [props.departmentId, keyword.value],
  initialPageSize: 20,
  immediate: true,
  loadPage: async (q) => {
    const deptId = props.departmentId
    if (!deptId) {
      rows.value = []
      total.value = 0
      return
    }
    const res = await fetchPositionsPage({
      keyword: keyword.value.trim(),
      categoryId: '',
      departmentId: deptId,
      page: q.page,
      size: q.pageSize,
      colFilters: q.colFilters,
      sort: q.sort,
    })
    if (props.departmentId !== deptId) return
    rows.value = res.rows
    total.value = res.total
    hiddenColumns.value = res.hiddenColumns
    seedLabels(
      'jobTitleGroupFullname',
      res.rows
        .filter((r) => r.jobTitleGroupId && r.jobTitleGroupFullname)
        .map((r) => [r.jobTitleGroupId, r.jobTitleGroupFullname] as const),
    )
  },
  loadFacets: (colKey, kw, activeFilters) =>
    queryOrgPositionFacets(
      { departmentId: props.departmentId, keyword: keyword.value },
      colKey,
      kw,
      activeFilters,
    ),
})

watch(() => props.departmentId, () => {
  keyword.value = ''
  rows.value = []
  total.value = 0
  resetAll()
}, { flush: 'sync' })

function onResetAll(): void {
  keyword.value = ''
  resetAll()
}

/** 停用行整行降透明 (原裸表行类透传 rowClass) */
function posRowClass(r: OrgPositionRow): string {
  return r.status === POSITION_STATUSES.disabled ? 'opacity-60' : ''
}

function onRowAction(row: OrgPositionRow, key: string): void {
  if (key === 'edit') openEdit(row)
  else if (key === 'enable') openEnable(row)
  else if (key === 'disable') disableRow.value = row
  else if (key === 'relation') {
    relationRow.value = row
    relationOpen.value = true
  } else if (key === 'level') {
    levelRow.value = row
    levelOpen.value = true
  } else if (key === 'history') {
    historyRow.value = row
    historyOpen.value = true
  } else if (key === 'merge') {
    mergeRow.value = row
    mergeOpen.value = true
  } else if (key === 'delete') {
    delRow.value = row
  }
}

function positionSubText(row: OrgPositionRow): string {
  return [row.jobTitleNumber, row.alias].filter(Boolean).join(' · ')
}

const modalOpen = ref(false)
const editRow = ref<OrgPositionRow | null>(null)

function openCreate(): void {
  editRow.value = null
  modalOpen.value = true
}
/** 页头「新增岗位」把手 (刀3 动作上提): 弹窗与预挂部门仍在本件 */
defineExpose({ openCreate })

function openEdit(row: OrgPositionRow): void {
  editRow.value = row
  modalOpen.value = true
}

const mergeOpen = ref(false)
const mergeRow = ref<OrgPositionRow | null>(null)
const relationOpen = ref(false)
const relationRow = ref<OrgPositionRow | null>(null)
const levelOpen = ref(false)
const levelRow = ref<OrgPositionRow | null>(null)
const historyOpen = ref(false)
const historyRow = ref<OrgPositionRow | null>(null)

const delRow = ref<OrgPositionRow | null>(null)
const delBusy = ref(false)
async function confirmDelete(): Promise<void> {
  const row = delRow.value
  if (!row || delBusy.value) return
  delBusy.value = true
  if (await submitWithToast(() => removePosition(row.id), '岗位已删除')) {
    delRow.value = null
    void runQuery()
  }
  delBusy.value = false
}

const disableRow = ref<OrgPositionRow | null>(null)
const disableBusy = ref(false)
async function confirmDisable(): Promise<void> {
  const row = disableRow.value
  if (!row || disableBusy.value) return
  disableBusy.value = true
  if (await submitWithToast(() => disablePosition(row.id), '岗位已停用')) {
    disableRow.value = null
    void runQuery()
  }
  disableBusy.value = false
}

const enableRow = ref<OrgPositionRow | null>(null)
const enableName = ref('')
const enableBusy = ref(false)
const { isDirty: enableDirty } = useFormDirty(
  () => ({ enableName: enableName.value }),
  () => !!enableRow.value,
)
function openEnable(row: OrgPositionRow): void {
  enableRow.value = row
  enableName.value = row.name
}
async function confirmEnable(): Promise<void> {
  const row = enableRow.value
  if (!row || enableBusy.value) return
  enableBusy.value = true
  if (await submitWithToast(() => reEnablePosition(row.id, enableName.value), '岗位已启用')) {
    enableRow.value = null
    void runQuery()
  }
  enableBusy.value = false
}
</script>

<template>
  <div class="flex min-h-0 flex-1 flex-col gap-2">
    <div class="px-list-pad text-[13.5px] font-bold text-ink">
      直属岗位（{{ total }}）
    </div>

    <div
      v-if="error"
      class="rounded-[10px] border border-down/30 bg-down-soft px-3.5 py-2.5 text-[12.5px] text-down"
      role="alert"
    >
      岗位列表加载失败：{{ error }}
      <button
        class="btn xs ml-2"
        type="button"
        @click="runQuery"
      >
        重试
      </button>
    </div>

    <ListPane
      v-model:page="page"
      v-model:page-size="size"
      v-model:search="keyword"
      v-model:col-filters="colFilters"
      v-model:sort="sort"
      header-filter
      search-enabled
      search-placeholder="名称 / 编号 / 别名"
      :cols="visibleCols"
      :rows="rows"
      :total="total"
      :conflict-cols="conflictCols"
      :facet-loader="facetLoader"
      :filter-epoch="filterEpoch"
      :has-extra-active="keyword.trim() !== ''"
      :row-key="rowIdOf"
      :row-class="posRowClass"
      min-width="min-w-[560px]"
      empty-text="该部门下暂无岗位"
      @reset="onResetAll"
      @act="onRowAction"
    >
      <template #empty>
        <span v-if="loading">加载中…</span>
        <template v-else-if="!error">
          该部门下暂无岗位
          <button
            class="ml-1 text-accent hover:underline"
            type="button"
            @click="openCreate"
          >
            新增岗位
          </button>
        </template>
      </template>
      <template #cell-posName="{ row }">
        <span class="font-semibold text-ink">{{ row.name }}</span>
        <div
          v-if="row.jobTitleNumber || row.alias"
          class="text-[11.5px] text-ink-3"
        >
          {{ positionSubText(row) }}
        </div>
      </template>
      <template #cell-levelRange="{ row }">
        <span
          v-if="levelRangeText(row)"
          class="text-[11.5px]"
        >{{ levelRangeText(row) }}</span>
        <span
          v-else
          class="text-ink-3"
        >未设</span>
      </template>
    </ListPane>

    <OrgPositionModal
      v-model:open="modalOpen"
      :edit-row="editRow"
      :preset-department-id="departmentId"
      @saved="runQuery"
    />
    <OrgPositionMergeModal
      v-model:open="mergeOpen"
      :src-row="mergeRow"
      @merged="mergeRow = null; runQuery()"
    />
    <OrgPositionRelationDrawer
      v-model:open="relationOpen"
      :row="relationRow"
    />
    <OrgPositionLevelDrawer
      v-model:open="levelOpen"
      :row="levelRow"
    />
    <OrgPositionHistoryDrawer
      v-model:open="historyOpen"
      :row="historyRow"
    />

    <ConfirmBox
      v-if="disableRow"
      title="停用岗位"
      :consequence="`将停用岗位「${disableRow.name}」（编号 ${disableRow.jobTitleNumber || '—'}）。停用后岗位仍在列表可查，可随时用原名称启用。`"
      ok-text="确认停用"
      :busy="disableBusy"
      @close="disableRow = null"
      @ok="confirmDisable"
    />
    <Drawer
      v-if="enableRow"
      :open="true"
      size="sm"
      module="hr"
      title="启用岗位"
      :dirty="enableDirty"
      :busy="enableBusy"
      @close="enableRow = null"
    >
      <OaModalCard>
        <div class="space-y-3">
          <p class="text-[12.5px] leading-[1.7] text-ink-2">
            启用时岗位名称须与停用前一致。
          </p>
          <OaFormField
            label="岗位名称"
            required
          >
            <input
              v-model="enableName"
              class="inp h-9 w-full text-[13px]"
              maxlength="100"
              placeholder="岗位名称"
            >
          </OaFormField>
        </div>
      </OaModalCard>
      <template #footer>
        <div class="flex justify-end gap-2">
          <button
            class="btn"
            @click="enableRow = null"
          >
            <X class="h-3.5 w-3.5" /> 取消
          </button>
          <button
            class="btn danger"
            :disabled="enableBusy"
            @click="confirmEnable"
          >
            <Unlock class="h-3.5 w-3.5" /> 确认启用
          </button>
        </div>
      </template>
    </Drawer>
    <ConfirmBox
      v-if="delRow"
      title="删除岗位"
      :consequence="`将删除岗位「${delRow.name}」（编号 ${delRow.jobTitleNumber || '—'}，类别 ${delRow.jobTitleGroupFullname || '—'}）。`"
      ok-text="确认删除"
      :busy="delBusy"
      @close="delRow = null"
      @ok="confirmDelete"
    />
  </div>
</template>
