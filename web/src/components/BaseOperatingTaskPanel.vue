<script setup lang="ts">
// 基地经营 · 基地任务页签 (V457 ticket 04):
// - 展示当前所选基地（或项目侧指定项目）下的基地经营任务
// - 支持同项目×同基地×同执行计价明细建多条任务
// - 行点击打开考勤日报并排核对、成员与按月独立解锁量结详情抽屉
import { computed, shallowRef, watch } from 'vue'
import { Plus } from 'lucide-vue-next'
import ListPane from '@/components/ListPane.vue'
import type { OaCol, OaRowAct } from '@/components/OaTable.vue'
import { useTopbarActions, type TopbarActionItem } from '@/components/topbarActionsBridge'
import BaseOperatingTaskCreateDrawer from '@/components/BaseOperatingTaskCreateDrawer.vue'
import BaseOperatingTaskDetailDrawer from '@/components/BaseOperatingTaskDetailDrawer.vue'
import {
  OPERATING_TASKS,
  loadOperatingTasks,
  opTaskStatusBadge,
  type OperatingTaskRow,
} from '@/data/baseOperatingTasks'
import { PT } from '@/permPoints'
import { useAuthStore } from '@/stores/auth'
import { reqSeq } from '@/utils/reqSeq'

const props = defineProps<{
  baseId?: string
  projectCode?: string
  /** 由父页统一接管顶栏动作（如项目详情页）时隐藏内容区新建按钮 */
  hideInlineAction?: boolean
}>()

const auth = useAuthStore()
const canCreate = computed(() =>
  auth.hasAnyPoint([
    PT['baseoperating.task'],
    PT['project.party'],
    PT['project.price'],
    PT['basetask.manage'],
  ]),
)

const fKw = shallowRef('')
const busy = shallowRef(false)
const page = shallowRef(1)
const pageSize = shallowRef(20)
const reloadSeq = reqSeq()

const createOpen = shallowRef(false)
const editRow = shallowRef<OperatingTaskRow | null>(null)
const detailOpen = shallowRef(false)
const detailTaskId = shallowRef('')

const baseTasks = computed(() => {
  const q = fKw.value.trim()
  if (!q) return OPERATING_TASKS
  return OPERATING_TASKS.filter((r) =>
    r.title.includes(q) || r.projectName.includes(q) || r.baseName.includes(q)
    || r.comboText.includes(q) || r.leaderName.includes(q))
})

const cols = computed<OaCol<OperatingTaskRow>[]>(() => [
  { key: 'title', title: '任务名称', strong: true, filterType: 'text' },
  ...(props.projectCode
    ? [{ key: 'baseName', title: '执行基地', width: 'w-[130px]', filterType: 'enum', tdClass: 'text-ink-2' } as OaCol<OperatingTaskRow>]
    : [{ key: 'projectName', title: '所属项目', width: 'w-[160px]', filterType: 'enum', tdClass: 'text-ink-2' } as OaCol<OperatingTaskRow>]),
  { key: 'comboText', title: '执行计价明细', width: 'w-[180px]', filterType: 'enum', filterValue: (r) => r.comboText || '', tdClass: 'text-ink-2', text: (r) => r.comboText || '—' },
  {
    key: 'calcPerf',
    title: '绩效口径',
    width: 'w-[100px]',
    type: 'badge',
    filterType: 'enum',
    filterValue: (r) => r.calcPerfText,
    text: (r) => r.calcPerfText,
    tone: (r) => (r.calcPerf ? 'up' : 'mute'),
  },
  { key: 'leaderName', title: '负责人', width: 'w-[100px]', filterType: 'enum', filterValue: (r) => r.leaderName || '', tdClass: 'text-ink-2', text: (r) => r.leaderName || '—' },
  { key: 'memberCount', title: '在册人数', num: true, width: 'w-[90px]', filterType: 'num', filterValue: (r) => r.memberCount, sortValue: (r) => r.memberCount },
  { key: 'activeSettleMonths', title: '已量结月', num: true, width: 'w-[90px]', filterType: 'num', filterValue: (r) => r.activeSettleMonths, sortValue: (r) => r.activeSettleMonths },
  {
    key: 'status',
    title: '状态',
    width: 'w-[90px]',
    type: 'badge',
    filterType: 'enum',
    filterValue: (r) => r.statusText,
    text: (r) => r.statusText,
    tone: (r) => opTaskStatusBadge(r.status),
  },
  {
    key: 'op',
    title: '操作',
    width: 'w-[140px]',
    type: 'actions',
    acts: () => [
      { k: 'detail', t: '核对与量结', icon: 'flag' },
      ...(canCreate.value ? ([{ k: 'edit', t: '编辑', icon: 'pencil' }] as OaRowAct[]) : []),
    ],
  },
])

async function reload(): Promise<void> {
  if (!props.baseId && !props.projectCode) {
    OPERATING_TASKS.splice(0, OPERATING_TASKS.length)
    return
  }
  const my = reloadSeq.next()
  busy.value = true
  await loadOperatingTasks({
    baseId: props.baseId,
    projectCode: props.projectCode,
  }).catch(() => {})
  if (reloadSeq.isLatest(my)) busy.value = false
}

watch([() => props.baseId, () => props.projectCode], () => {
  page.value = 1
  void reload()
}, { immediate: true })

function clearFilters(): void {
  fKw.value = ''
}

function openCreate(): void {
  editRow.value = null
  createOpen.value = true
}

function openDetail(row: OperatingTaskRow): void {
  detailTaskId.value = row.id
  detailOpen.value = true
}

function onRowAct(row: OperatingTaskRow, key: string): void {
  if (key === 'edit') {
    editRow.value = row
    createOpen.value = true
    return
  }
  openDetail(row)
}

const ownTopbar = !props.projectCode && !props.hideInlineAction
const hasTopbarActions = ownTopbar
  ? useTopbarActions(computed<TopbarActionItem[]>(() => (
    canCreate.value
      ? [{
        id: 'bo-task-create',
        label: '新建基地经营任务',
        icon: Plus,
        primary: true,
        onClick: openCreate,
      }]
      : []
  )))
  : false

defineExpose({ reload, openCreate })
</script>

<template>
  <div class="flex min-h-0 flex-1 flex-col gap-3">
    <div
      v-if="canCreate && !hideInlineAction && !hasTopbarActions"
      class="flex justify-end"
    >
      <button
        class="btn primary sm"
        @click="openCreate"
      >
        <Plus class="h-3.5 w-3.5" /> 新建基地经营任务
      </button>
    </div>

    <ListPane
      v-model:search="fKw"
      v-model:page="page"
      v-model:page-size="pageSize"
      header-filter
      search-enabled
      search-placeholder="搜任务 / 项目 / 负责人…"
      :cols="cols"
      :rows="baseTasks"
      :row-key="(r: OperatingTaskRow) => r.id"
      :row-click="openDetail"
      empty-text="暂无基地经营任务"
      @reset="clearFilters"
      @act="onRowAct"
    >
      <template #empty>
        <span v-if="!busy">暂无基地经营任务（可按项目执行计价明细建多条任务，支持考勤日报并排核对与按月独立解锁量结）</span>
      </template>
    </ListPane>

    <BaseOperatingTaskCreateDrawer
      v-model:open="createOpen"
      :base-id="baseId"
      :project-code="projectCode"
      :edit-row="editRow"
      @saved="reload"
    />

    <BaseOperatingTaskDetailDrawer
      v-model:open="detailOpen"
      :task-id="detailTaskId"
      @changed="reload"
    />
  </div>
</template>
