<script setup lang="ts">
// 基地详情 /bases/:id — 基地优化 A: 真详情壳 (页头 + 概览签 + 任务签)。
// 钦定样板 (仓根模板映射表引用): 详情页概览照此 —— 概览签内容抽 BaseOverviewTab 子件
// (三栏: 左 col-span-2 = KvGrid 基础信息卡 + KpiStrip 指标卡, 右栏 = 最近任务/状态摘要),
// 父页不再 KpiStrip 与表格壳共现; 禁把筛选条与数据表塞进右栏。
// 任务签 = 原任务清单 (tab=byBase) 原样降级 (ListPane 一卡两段)。V233 开支汇总页签已随任务域去金额化退役。
// 维护基础信息 = act:base.edit (含改挂接组织, 后端 BASE-1041/1003/1004 闸)。
import { computed, shallowRef } from 'vue'
import { useRoute, useRouter } from 'vue-router'
import { ClipboardList, Pencil, RefreshCw } from 'lucide-vue-next'
import PageHeader from '@/components/PageHeader.vue'
import PageTabs from '@/components/PageTabs.vue'
import DataLoadBanner from '@/components/DataLoadBanner.vue'
import ListPane from '@/components/ListPane.vue'
import type { KvRow } from '@/components/KvGrid.vue'
import type { KpiStripItem } from '@/components/KpiStrip.vue'
import type { OaCol } from '@/components/OaTable.vue'
import BaseEditModal from './BaseEditModal.vue'
import BaseOverviewTab from './BaseOverviewTab.vue'
import { useKeepAliveRefresh } from '@/composables/useKeepAliveRefresh'
import { deptPathText, ensureOrgBoot } from '@/data/org'
import {
  BASE_ROWS, BASE_TASK_ROWS, BASE_TASK_STATES, baseTaskStatusBadge,
  loadBaseTasks, loadBases, type BaseRow, type BaseTaskRow,
} from '@/data/base'
import { useAuthStore } from '@/stores/auth'
import { PT } from '@/permPoints'

const route = useRoute()
const router = useRouter()
const auth = useAuthStore()
const baseId = String(route.params.id ?? '')
const busy = shallowRef(false)
const taskLoading = shallowRef(false)

const TABS = [
  { key: 'overview', label: '概览' },
  { key: 'tasks', label: '任务' },
] as const
const tab = shallowRef<string>('overview')

const row = computed(() => BASE_ROWS.find((r) => r.id === baseId) ?? null)
const canEdit = computed(() => auth.hasPoint(PT['base.edit']))

// ──── 概览 (KvGrid + KpiStrip + 右栏最近任务) ────
const deptText = computed(() => (row.value?.deptId ? deptPathText(row.value.deptId) : ''))

const baseKv = computed<KvRow[]>(() => [
  { k: '基地编码', v: row.value?.code || '—' },
  { k: '挂接组织', v: deptText.value || '未挂接', wide: true },
  { k: '状态', v: row.value?.statusText || '—' },
  { k: '基地经营核算', v: row.value?.operatingEnabled ? '已启用' : '未启用' },
  { k: '进行中任务', v: String(row.value?.runningTasks ?? 0) },
  { k: '备注', v: row.value?.remark || '—', wide: true },
])

const members = computed(() => BASE_TASK_ROWS.reduce((n, t) => n + t.memberCount, 0))
const runningCount = computed(() => BASE_TASK_ROWS.filter((t) => t.status === BASE_TASK_STATES.running).length)
const settledMonths = computed(() => BASE_TASK_ROWS.reduce((n, t) => n + t.settledMonths, 0))

const recentTasks = computed(() => [...BASE_TASK_ROWS]
  .sort((a, b) => Number(b.status === BASE_TASK_STATES.running) - Number(a.status === BASE_TASK_STATES.running))
  .slice(0, 5))

/** 任务概况指标 (概览签 BaseOverviewTab 吃 props 渲染, 数字仍在父页单源现算) */
const overviewKpis = computed<KpiStripItem[]>(() => [
  { label: '任务总数', value: BASE_TASK_ROWS.length },
  { label: '进行中', value: runningCount.value, tone: 'accent' },
  { label: '在册成员', value: members.value },
  { label: '已点结月数', value: settledMonths.value },
])

// ──── 任务签 (前端全量切片 + 表头合并排序筛选) ────
const taskKeyword = shallowRef('')
const page = shallowRef(1)
const pageSize = shallowRef(20)
const filteredTasks = computed(() => {
  const q = taskKeyword.value.trim()
  if (!q) return BASE_TASK_ROWS
  return BASE_TASK_ROWS.filter((t) =>
    t.title.includes(q) || t.projectName.includes(q) || t.leaderName.includes(q) || t.comboText.includes(q))
})

const taskCols: OaCol<BaseTaskRow>[] = [
  { key: 'title', title: '任务', strong: true, filterType: 'text' },
  { key: 'projectName', title: '项目', width: 'w-[130px]', filterType: 'enum', tdClass: 'text-ink-2' },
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
  { key: 'leaderName', title: '负责人', width: 'w-[110px]', filterType: 'enum', filterValue: (t) => t.leaderName || '', tdClass: 'text-ink-2', text: (t) => t.leaderName || '—' },
  { key: 'comboText', title: '计价组合', width: 'w-[180px]', filterType: 'enum', filterValue: (t) => t.comboText || '', tdClass: 'text-ink-2', text: (t) => t.comboText || '—' },
  { key: 'floorQty', title: '保底量/日', width: 'w-[110px]', num: true, filterType: 'num', filterValue: (t) => t.floorQty, sortValue: (t) => t.floorQty, tdClass: 'text-ink-2' },
  { key: 'memberCount', title: '在册成员', width: 'w-[110px]', num: true, filterType: 'num', filterValue: (t) => t.memberCount, sortValue: (t) => t.memberCount, tdClass: 'text-ink-2' },
  {
    key: 'op',
    title: '操作',
    width: 'w-[86px]',
    type: 'actions',
    acts: () => [{ k: 'view', t: '查看', icon: 'eye' }],
  },
]

function onTaskAct(row: BaseTaskRow): void {
  openTask(row)
}

async function reload(): Promise<void> {
  if (busy.value) return
  busy.value = true
  await Promise.all([
    loadBases(),
    loadBaseTasks({ tab: 'byBase', projectCode: '', baseId, status: '' }),
  ])
  busy.value = false
}

/** 任务签单拉 (横幅重试与切签回访; 首拉含在 reload) */
async function reloadTasks(): Promise<void> {
  if (taskLoading.value) return
  taskLoading.value = true
  await loadBaseTasks({ tab: 'byBase', projectCode: '', baseId, status: '' })
  taskLoading.value = false
}

useKeepAliveRefresh(() => {
  void reload()
  void ensureOrgBoot().catch(() => {}) // 挂接组织路径 (概览 KvGrid) 吃组织树
})

function switchTab(next: string): void {
  if (tab.value === next) return
  tab.value = next
  if (next === 'tasks') void reloadTasks()
}

function openTask(row: { id: string }): void {
  void router.push(`/base-task/${row.id}`)
}

/** 概览签最近任务点击 (BaseOverviewTab emit 行 id 回跳任务详情) */
function openTaskById(id: string): void {
  openTask({ id })
}

// ──── 维护基础信息 (含改挂接) ────
const editOpen = shallowRef(false)
const editRow = computed<BaseRow | null>(() => row.value)
</script>

<template>
  <div class="page-bounded">
    <PageHeader
      :title="row?.baseName ?? '基地详情'"
      :subtitle="row ? `${row.code} · ${deptText || '未挂接组织'}` : undefined"
      back="/bases"
    >
      <!-- 页面级动作钉页头默认槽最右 (页面模板统一线刀3: ToolRow 退役, 显隐条件/词面/禁用语义原样) -->
      <button
        v-if="auth.hasPoint(PT['basetask.member'])"
        class="btn"
        @click="router.push('/base-fill')"
      >
        <ClipboardList class="h-4 w-4" />填报总览
      </button>
      <!-- 维护基础信息上提页头默认槽 (样式漏网清剿刀A: 原住概览签基础信息卡头) -->
      <button
        v-if="canEdit"
        class="btn"
        @click="editOpen = true"
      >
        <Pencil class="h-4 w-4" />维护基础信息
      </button>
      <button
        class="btn"
        :disabled="busy"
        @click="reload"
      >
        <RefreshCw
          class="h-4 w-4"
          :class="busy ? 'animate-spin' : ''"
        />刷新
      </button>
    </PageHeader>

    <PageTabs
      :tabs="TABS"
      :active="tab"
      bounded
      @select="switchTab"
    >
      <template v-if="tab === 'overview'">
        <DataLoadBanner
          tag="base"
          :retry="reload"
        />
        <DataLoadBanner
          tag="baseTask"
          :retry="reload"
        />

        <!-- 概览 = 看板形态 (抽子件 BaseOverviewTab, 消 KpiStrip 与表格壳同文件共现) -->
        <BaseOverviewTab
          :rec="row"
          :kv="baseKv"
          :kpis="overviewKpis"
          :recent-tasks="recentTasks"
          @open-task="openTaskById"
        />
      </template>

      <template v-else>
        <DataLoadBanner
          tag="baseTask"
          :retry="reloadTasks"
        />
        <!-- 任务签 (ListPane 一卡两段, 无筛选签从表格开始; 分页/行点击经 $attrs 透传 OaTable) -->
        <ListPane
          v-model:search="taskKeyword"
          v-model:page="page"
          v-model:page-size="pageSize"
          header-filter
          search-enabled
          search-placeholder="搜任务 / 项目 / 负责人…"
          :cols="taskCols"
          :rows="filteredTasks"
          :row-key="(t: BaseTaskRow) => t.id"
          :row-click="openTask"
          empty-text="该基地还没有任务"
          @reset="taskKeyword = ''"
          @act="onTaskAct"
        >
          <template #empty>
            <span v-if="!busy">该基地还没有任务</span>
          </template>
        </ListPane>
      </template>
    </PageTabs>

    <BaseEditModal
      v-model:open="editOpen"
      :edit-id="baseId"
      :row="editRow"
    />
  </div>
</template>
