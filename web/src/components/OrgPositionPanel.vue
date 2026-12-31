<script setup lang="ts">
// 职位 · 岗位页签 — 列表 + 全字段增改 + 停启用 + 合并 + 汇报关系 + 职级范围 + 变更记录
// 列表吃 GET /api/org/positions 服务端分页与 /api/org/positions/facets 交叉分面 (ADR 0018 / Ticket 09)。
import { computed, onMounted, ref, shallowRef } from 'vue'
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
import OrgPositionRoleModal from '@/components/OrgPositionRoleModal.vue'
import { useFormDirty } from '@/composables/useFormDirty'
import { useServerTableFilter } from '@/composables/useServerTableFilter'
import {
  ORG_JOB_LEVELS, ORG_POSITIONS, POSITION_STATUSES, disablePosition, ensureOrgBoot,
  loadOrgPositionsPage, positionStatusBadge, positionStatusLabel, positionStatusText,
  queryOrgPositionFacets, reEnablePosition, removePosition, type OrgPositionRow,
} from '@/data/org'
import { useAuthStore } from '@/stores/auth'
import { submitWithToast } from '@/stores/toast'
import { PT } from '@/permPoints'

onMounted(() => {
  void ensureOrgBoot()
})

const keyword = shallowRef('')

const modalOpen = ref(false)
const editRow = ref<OrgPositionRow | null>(null)
function openCreate(): void {
  editRow.value = null
  modalOpen.value = true
}
function openEdit(row: OrgPositionRow): void {
  editRow.value = row
  modalOpen.value = true
}
defineExpose({ openCreate })

const mergeOpen = ref(false)
const mergeRow = ref<OrgPositionRow | null>(null)
function openMerge(row: OrgPositionRow): void {
  mergeRow.value = row
  mergeOpen.value = true
}

const relationOpen = ref(false)
const relationRow = ref<OrgPositionRow | null>(null)
function openRelation(row: OrgPositionRow): void {
  relationRow.value = row
  relationOpen.value = true
}

const levelOpen = ref(false)
const levelRow = ref<OrgPositionRow | null>(null)
function openLevel(row: OrgPositionRow): void {
  levelRow.value = row
  levelOpen.value = true
}

const historyOpen = ref(false)
const historyRow = ref<OrgPositionRow | null>(null)
function openHistory(row: OrgPositionRow): void {
  historyRow.value = row
  historyOpen.value = true
}

// 刀2 岗位对应角色 (2026-11-01): 按钮显隐按写闸点 org.position.role (仅管理员+总经办)
const auth = useAuthStore()
const canMaintainPostRole = computed(() => auth.hasPoint(PT['org.position.role']))
const postRoleOpen = shallowRef(false)
const postRoleRow = shallowRef<OrgPositionRow | null>(null)
function openPostRole(row: OrgPositionRow): void {
  postRoleRow.value = row
  postRoleOpen.value = true
}

const delRow = ref<OrgPositionRow | null>(null)
const delBusy = ref(false)
async function confirmDelete(): Promise<void> {
  const row = delRow.value
  if (!row || delBusy.value) return
  delBusy.value = true
  if (await submitWithToast(() => removePosition(row.id), '岗位已删除')) {
    delRow.value = null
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
  }
  enableBusy.value = false
}

function levelName(id: string): string {
  return id ? (ORG_JOB_LEVELS.find((r) => r.id === id)?.name ?? id) : ''
}
/** 职级范围展示行 (空档不占行) */
function levelRangeParts(row: OrgPositionRow): string[] {
  const parts: string[] = []
  const d = levelName(row.defaultJobLevelId)
  const t = levelName(row.jobLevelTopId)
  const f = levelName(row.jobLevelFloorId)
  if (d) parts.push(`默认 ${d}`)
  if (t) parts.push(`最高 ${t}`)
  if (f) parts.push(`最低 ${f}`)
  return parts
}
function markTags(row: OrgPositionRow): string[] {
  const tags: string[] = []
  if (row.isManagement) tags.push('管理岗')
  if (row.isKeyRole) tags.push('关键岗')
  if (row.isDeveloper) tags.push('研发岗')
  return tags
}

// ──── 列表 (OaTable 统一壳, 列表控件统一刀2): 服务端分页; 行按钮 8~9 个收编 actions 列超三收更多 ────

function rowIdOf(r: OrgPositionRow): string {
  return r.id
}

const posCols: OaCol<OrgPositionRow>[] = [
  { key: 'posName', title: '岗位名称', filterType: 'text', text: (r) => r.name || '—', aclFields: ['posName', 'name'] },
  { key: 'jobTitleNumber', title: '编号', filterType: 'text', text: (r) => r.jobTitleNumber || '—', aclFields: ['jobTitleNumber'] },
  { key: 'alias', title: '别名', filterType: 'text', text: (r) => r.alias || '—', aclFields: ['alias'] },
  { key: 'jobTitleGroupFullname', title: '类别', filterType: 'enum', text: (r) => r.jobTitleGroupFullname || r.categoryName || '—', aclFields: ['jobTitleGroupFullname', 'jobTitleGroupId', 'categoryName'] },
  { key: 'departmentName', title: '部门', filterType: 'enum', text: (r) => r.departmentName || '未挂组织', aclFields: ['departmentName', 'departmentId'] },
  { key: 'marks', title: '标记', filterType: 'multi', filterValues: markTags, aclFields: ['marks', 'isManagement', 'isKeyRole', 'isDeveloper'] },
  { key: 'levelRange', title: '职级范围', filterType: 'enum', text: (r) => levelRangeParts(r).join(' · ') || '未设', aclFields: ['levelRange', 'defaultJobLevelId', 'jobLevelTopId', 'jobLevelFloorId'] },
  { key: 'status', title: '状态', type: 'badge', filterType: 'enum', text: (r) => positionStatusText(r.status), tone: (r) => positionStatusBadge(r.status), filterLabel: positionStatusLabel, aclFields: ['status'] },
  { key: 'postRoleName', title: '对应角色', filterType: 'enum', text: (r) => r.postRoleName || '—', aclFields: ['postRoleName'] },
  { key: 'currentEmpCount', title: '在职', num: true, filterType: 'num', aclFields: ['currentEmpCount'] },
  {
    key: 'op',
    title: '操作',
    type: 'actions',
    acts: (r) => [
      { k: 'edit', t: '编辑', icon: 'pencil' },
      { k: 'relation', t: '汇报', icon: 'users' },
      { k: 'level', t: '职级', icon: 'scale' },
      { k: 'history', t: '历史', icon: 'eye' },
      ...(canMaintainPostRole.value ? ([{ k: 'postRole', t: '对应角色', icon: 'key' }] as OaRowAct[]) : []),
      { k: 'merge', t: '合并', icon: 'merge' },
      r.status === POSITION_STATUSES.disabled
        ? { k: 'enable', t: '启用', icon: 'play' }
        : { k: 'disable', t: '停用', icon: 'lock' },
      { k: 'del', t: '删除', icon: 'trash', danger: true },
    ],
  },
]

const {
  page: posPage,
  pageSize: posSize,
  colFilters,
  sort,
  filterEpoch,
  loadError: listError,
  visibleCols,
  conflictCols,
  facetLoader,
  reload: runPosQuery,
  resetAll,
  seedLabels,
} = useServerTableFilter<OrgPositionRow>({
  cols: () => posCols,
  total: () => ORG_POSITIONS.total,
  hiddenColumns: () => ORG_POSITIONS.hiddenColumns,
  topFilterKey: () => [keyword.value],
  initialPageSize: 20,
  immediate: true,
  loadPage: async (q) => {
    await loadOrgPositionsPage({
      keyword: keyword.value,
      categoryId: '',
      departmentId: '',
      page: q.page,
      size: q.pageSize,
      colFilters: q.colFilters,
      sort: q.sort,
    })
    seedLabels(
      'jobTitleGroupFullname',
      ORG_POSITIONS.rows
        .filter((r) => r.jobTitleGroupId && r.jobTitleGroupFullname)
        .map((r) => [r.jobTitleGroupId, r.jobTitleGroupFullname] as const),
    )
    seedLabels(
      'departmentName',
      ORG_POSITIONS.rows
        .filter((r) => r.departmentId && r.departmentName)
        .map((r) => [r.departmentId, r.departmentName] as const),
    )
  },
  loadFacets: (colKey, kw, activeFilters) =>
    queryOrgPositionFacets({ keyword: keyword.value }, colKey, kw, activeFilters),
})

function onResetAll(): void {
  keyword.value = ''
  resetAll()
}

function onPosAct(row: OrgPositionRow, key: string): void {
  if (key === 'edit') openEdit(row)
  else if (key === 'relation') openRelation(row)
  else if (key === 'level') openLevel(row)
  else if (key === 'history') openHistory(row)
  else if (key === 'postRole') openPostRole(row)
  else if (key === 'merge') openMerge(row)
  else if (key === 'enable') openEnable(row)
  else if (key === 'disable') disableRow.value = row
  else if (key === 'del') delRow.value = row
}
</script>

<template>
  <div class="flex min-h-0 flex-1 flex-col gap-3">
    <div
      v-if="listError"
      class="rounded-[10px] border border-down/30 bg-down-soft px-3.5 py-2.5 text-[12.5px] text-down"
      role="alert"
    >
      岗位列表加载失败：{{ listError }}
      <button
        class="btn xs ml-2"
        type="button"
        @click="runPosQuery"
      >
        重试
      </button>
    </div>

    <ListPane
      v-model:page="posPage"
      v-model:page-size="posSize"
      v-model:search="keyword"
      v-model:col-filters="colFilters"
      v-model:sort="sort"
      header-filter
      search-enabled
      search-placeholder="名称 / 编号 / 别名"
      :cols="visibleCols"
      :rows="ORG_POSITIONS.rows"
      :total="ORG_POSITIONS.total"
      :conflict-cols="conflictCols"
      :facet-loader="facetLoader"
      :filter-epoch="filterEpoch"
      :has-extra-active="keyword.trim() !== ''"
      :row-key="rowIdOf"
      min-width="min-w-[1180px]"
      empty-text="该筛选下暂无岗位"
      @reset="onResetAll"
      @act="onPosAct"
    >
      <template #cell-posName="{ row }">
        <span class="font-semibold text-ink">{{ row.name }}</span>
        <div
          v-if="row.alias"
          class="text-[11.5px] text-ink-3"
        >
          {{ row.alias }}
        </div>
      </template>
      <template #cell-marks="{ row }">
        <div
          v-if="markTags(row).length"
          class="flex flex-wrap gap-1"
        >
          <span
            v-for="tag in markTags(row)"
            :key="tag"
            class="badge info"
          >{{ tag }}</span>
        </div>
        <span
          v-else
          class="text-ink-3"
        >—</span>
      </template>
      <template #cell-levelRange="{ row }">
        <div
          v-if="levelRangeParts(row).length"
          class="space-y-0.5"
        >
          <div
            v-for="part in levelRangeParts(row)"
            :key="part"
          >
            {{ part }}
          </div>
        </div>
        <span
          v-else
          class="text-ink-3"
        >未设</span>
      </template>
    </ListPane>

    <OrgPositionModal
      v-model:open="modalOpen"
      :edit-row="editRow"
    />
    <OrgPositionMergeModal
      v-model:open="mergeOpen"
      :src-row="mergeRow"
      @merged="mergeRow = null"
    />
    <OrgPositionRoleModal
      v-model:open="postRoleOpen"
      :row="postRoleRow"
      @saved="void runPosQuery()"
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
        <p class="mb-3 text-[13px] leading-[1.7] text-ink-2">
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
      </OaModalCard>
      <template #footer>
        <div class="flex justify-end gap-2">
          <button
            class="btn"
            @click="enableRow = null"
          >
            <X class="h-4 w-4" /> 取消
          </button>
          <button
            class="btn danger"
            :disabled="enableBusy"
            @click="confirmEnable"
          >
            <Unlock class="h-4 w-4" /> 确认启用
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
