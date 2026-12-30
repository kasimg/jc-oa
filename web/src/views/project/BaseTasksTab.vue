<script setup lang="ts">
// 项目详情「基地任务」页签 — 本项目 × 各基地的任务行集 (tab=byProject) + 项目侧下发入口。
// 项目侧 (act:basetask.manage) 管 下发/编辑/完成/终止/换负责人; 任务内执行进任务详情页。
// 2026-11-18 刀2c: 手拼筛选行退役 —— 状态筛选迁 ListPane 筛选签 (选择即拉语义原样), 手写计数删
// (归分页条单源), 「下发任务给基地」经 defineExpose 把手进父页页头, 表格卡去内距归 ListPane 壳。
import { computed, shallowRef, watch } from 'vue'
import { useRouter } from 'vue-router'
import DataLoadBanner from '@/components/DataLoadBanner.vue'
import ListPane from '@/components/ListPane.vue'
import type { OaCol } from '@/components/OaTable.vue'
import BaseTaskCreateModal from '@/components/BaseTaskCreateModal.vue'
import BaseOperatingTaskPanel from '@/components/BaseOperatingTaskPanel.vue'
import { useKeepAliveRefresh } from '@/composables/useKeepAliveRefresh'
import {
  BASE_TASK_ROWS, baseTaskStatusBadge,
  isBaseTaskRunning, loadBaseTasks,
  type BaseTaskRow,
} from '@/data/base'

const props = withDefaults(defineProps<{
  projectCode: string
  hideInlineActions?: boolean
}>(), {
  hideInlineActions: false,
})
const router = useRouter()
const busy = shallowRef(false)
const taskMode = defineModel<'operating' | 'legacy'>('mode', { default: 'operating' })
const operatingPanelRef = shallowRef<{ openCreate: () => void } | null>(null)

// ──── 列表 (OaTable 刀3批1: 行点击进详情走 rowClick; 无分页台账迁后带统一分页, 刀1 口径) ────
const page = shallowRef(1)
const pageSize = shallowRef(20)

const taskCols: OaCol<BaseTaskRow>[] = [
  { key: 'title', title: '任务', strong: true, filterType: 'text' },
  { key: 'baseName', title: '执行基地', width: 'w-[150px]', filterType: 'enum', tdClass: 'text-ink-2' },
  { key: 'leaderName', title: '负责人', width: 'w-[110px]', filterType: 'enum', filterValue: (t) => t.leaderName || '', tdClass: 'text-ink-2', text: (t) => t.leaderName || '—' },
  { key: 'comboText', title: '计价组合', width: 'w-[180px]', filterType: 'enum', filterValue: (t) => t.comboText || '', tdClass: 'text-ink-2', text: (t) => t.comboText || '—' },
  { key: 'estQty', title: '预估量', width: 'w-[110px]', filterType: 'text', filterValue: (t) => t.estQty || '', tdClass: 'text-ink-2', text: (t) => t.estQty || '—' },
  { key: 'memberCount', title: '在册成员', width: 'w-[100px]', num: true, filterType: 'num', tdClass: 'text-ink-2' },
  {
    key: 'status',
    title: '状态',
    width: 'w-[90px]',
    type: 'badge',
    filterType: 'enum',
    filterValue: (t) => t.statusText,
    text: (t) => t.statusText,
    tone: (t) => baseTaskStatusBadge(t.status),
  },
  {
    key: 'op',
    title: '操作',
    width: 'w-[86px]',
    type: 'actions',
    acts: (t) => [{ k: 'go', t: isBaseTaskRunning(t) ? '去执行' : '查看', icon: 'flag' }],
  },
]

function onTaskAct(row: BaseTaskRow): void {
  openDetail(row)
}

const keyword = shallowRef('')
const baseRows = computed(() => {
  const q = keyword.value.trim().toLowerCase()
  if (!q) return [...BASE_TASK_ROWS]
  return BASE_TASK_ROWS.filter((t) =>
    [t.title, t.baseName, t.leaderName, t.comboText, t.statusText].some((v) => v.toLowerCase().includes(q)))
})

async function reload(): Promise<void> {
  if (busy.value) return
  busy.value = true
  await loadBaseTasks({ tab: 'byProject', projectCode: props.projectCode, baseId: '', status: '' })
  busy.value = false
}

useKeepAliveRefresh(() => void reload())
watch(() => props.projectCode, () => void reload(), { immediate: true })

const createOpen = shallowRef(false)

/** 面板动作把手 (刀2c): 基地经营任务新建与老任务下发统一由父页顶栏触发 */
export interface BaseTasksHandle {
  handOut(): void
  openOperatingCreate(): void
}
function handOut(): void {
  createOpen.value = true
}
function openOperatingCreate(): void {
  operatingPanelRef.value?.openCreate()
}
defineExpose<BaseTasksHandle>({ handOut, openOperatingCreate })

function openDetail(row: { id: string }): void {
  void router.push({
    path: `/base-task/${row.id}`,
    query: { from: 'project', projectCode: props.projectCode },
  })
}
</script>

<template>
  <div class="flex min-h-0 flex-1 flex-col gap-4">
    <div class="flex items-center gap-2">
      <button
        class="btn sm"
        :class="taskMode === 'operating' ? 'primary' : ''"
        @click="taskMode = 'operating'"
      >
        基地经营任务
      </button>
      <button
        class="btn sm"
        :class="taskMode === 'legacy' ? 'primary' : ''"
        @click="taskMode = 'legacy'"
      >
        老基地任务
      </button>
    </div>

    <BaseOperatingTaskPanel
      v-if="taskMode === 'operating'"
      ref="operatingPanelRef"
      :project-code="projectCode"
      :hide-inline-action="hideInlineActions"
    />

    <template v-else>
      <DataLoadBanner
        tag="baseTask"
        :retry="reload"
      />

      <ListPane
        v-model:search="keyword"
        v-model:page="page"
        v-model:page-size="pageSize"
        header-filter
        search-enabled
        search-placeholder="搜索任务 / 基地 / 负责人…"
        :cols="taskCols"
        :rows="baseRows"
        :row-key="(t: BaseTaskRow) => t.id"
        :row-click="onTaskAct"
        empty-text="还没有给基地下发任务; 同基地同项目按计价组合一任务一条, 不同组合可并存"
        @act="onTaskAct"
      >
        <!-- 拉取中不显空态词面 (原 v-if !busy 抑制) -->
        <template #empty>
          <span v-if="!busy">还没有给基地下发任务; 同基地同项目按计价组合一任务一条, 不同组合可并存</span>
        </template>
      </ListPane>
    </template>

    <BaseTaskCreateModal
      v-model:open="createOpen"
      :project-code="projectCode"
      @saved="reload"
    />
  </div>
</template>
