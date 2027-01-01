<script setup lang="ts">
// 基地任务页（02 号工单端到端切片）：
// - 彻底去班组化：围绕「任务负责人 × 执行人」展示与筛选（无班组/一组/二组/任务组长文案）。
// - 左侧可收起 FilterRail 承载视角裁剪、关键词、所属项目、状态与任务负责人筛选。
// - 内容区复用 BasePortalGrid 公共网格（纯底色区分任务/领取状态，无状态胶囊）。
// - 顶栏全局动作槽挂载「批量领取任务」与（仅管理者）「新建任务」居中弹窗（Preset 1 白卡）。
import { computed, onBeforeUnmount, onMounted, reactive, ref, watch } from 'vue'
import BasePortalFilterRail from '../../components/BasePortalFilterRail.vue'
import BasePortalGrid from '../../components/BasePortalGrid.vue'
import { activeBaseId, portalContext } from '../../context'
import { useAuthStore } from '@/stores/auth'
import { batchClaimPortalTasks, createPortalTask, loadPortalTasks } from './tasksApi'
import {
  TASK_PROJECT_STATUS_LABELS,
  TASK_VIEW_SCOPE_LABELS,
  allowedViewsForRole,
  applyTaskFilters,
  buildTaskColumns,
  canCreateTask,
  filterTasksByRoleAndScope,
  getClaimableTasks,
  resolveAllowedScope,
  validateTaskDraft,
  type BasePortalTaskRow,
  type ProjectSyncStatus,
  type TaskDraftInput,
  type TaskFilterState,
  type TaskViewScope,
} from './tasksModel'
import OaSelect from '@/components/OaSelect.vue'
import Drawer from '@/components/Drawer.vue'
import OaModalCard from '@/components/OaModalCard.vue'
import OaFormField from '@/components/OaFormField.vue'
import { useFormDirty } from '@/composables/useFormDirty'
import { useResetOnOpen } from '@/composables/useResetOnOpen'
import { toast } from '@/stores/toast'

const auth = useAuthStore()
const topbarMounted = ref(false)
const loading = ref(false)
const errorMessage = ref('')
const tasks = ref<BasePortalTaskRow[]>([])

const currentRole = computed(() => portalContext.value?.portalRole ?? 'employee')
const currentUserId = computed(() => {
  const acc = auth.account as Record<string, unknown> | null
  if (!acc) return ''
  return String(acc.empId ?? acc.id ?? acc.userId ?? '')
})
const currentBaseName = computed(() => {
  const hit = portalContext.value?.bases.find((b) => b.id === activeBaseId.value)
  return hit?.baseName ?? ''
})

const allowedScopes = computed(() => allowedViewsForRole(currentRole.value))
const activeScope = ref<TaskViewScope>(resolveAllowedScope(currentRole.value, 'all'))

watch(currentRole, (nextRole) => {
  activeScope.value = resolveAllowedScope(nextRole, activeScope.value)
})

const filter = reactive<TaskFilterState>({
  keyword: '',
  projectId: '',
  status: 'all',
  ownerName: '',
})

const taskColumns = computed(() => buildTaskColumns())

const scopedTasks = computed(() =>
  filterTasksByRoleAndScope(tasks.value, currentRole.value, activeScope.value, currentUserId.value),
)

const filteredRows = computed(() => applyTaskFilters(scopedTasks.value, filter))

const projectOptions = computed(() => {
  const map = new Map<string, string>()
  for (const row of tasks.value) {
    if (row.projectId && !map.has(row.projectId)) {
      map.set(row.projectId, row.projectCode ? `${row.projectCode} · ${row.projectName}` : row.projectName)
    }
  }
  return Array.from(map.entries()).map(([id, label]) => ({ id, label }))
})

const ownerOptions = computed(() => {
  const set = new Set<string>()
  for (const row of scopedTasks.value) {
    if (row.ownerName) set.add(row.ownerName)
  }
  return Array.from(set).sort()
})

const activeFilterCount = computed(() => {
  let count = 0
  if (filter.keyword.trim()) count += 1
  if (filter.projectId) count += 1
  if (filter.status !== 'all') count += 1
  if (filter.ownerName) count += 1
  return count
})

const claimableTasks = computed(() => getClaimableTasks(tasks.value))
const showCreateButton = computed(() => canCreateTask(currentRole.value))

// ===== 批量领取弹窗状态 =====
const claimModalOpen = ref(false)
const claimSelectedIds = ref<string[]>([])
const claimSubmitting = ref(false)
const claimError = ref('')

function openClaimModal(): void {
  claimModalOpen.value = true
}

function closeClaimModal(): void {
  if (claimSubmitting.value) return
  claimModalOpen.value = false
}

function toggleClaimSelection(taskId: string): void {
  const idx = claimSelectedIds.value.indexOf(taskId)
  if (idx >= 0) claimSelectedIds.value.splice(idx, 1)
  else claimSelectedIds.value.push(taskId)
}

function toggleSelectAllClaimable(): void {
  if (claimSelectedIds.value.length === claimableTasks.value.length) {
    claimSelectedIds.value = []
  } else {
    claimSelectedIds.value = claimableTasks.value.map((t) => t.id)
  }
}

async function submitBatchClaim(): Promise<void> {
  if (!activeBaseId.value) {
    claimError.value = '请先选择基地'
    return
  }
  if (claimSelectedIds.value.length === 0) {
    claimError.value = '请至少勾选一条进行中的可领取任务'
    return
  }
  claimSubmitting.value = true
  claimError.value = ''
  try {
    const res = await batchClaimPortalTasks(activeBaseId.value, claimSelectedIds.value)
    claimModalOpen.value = false
    toast(
      res.skippedIds.length > 0
        ? `已提交领取 ${res.claimedIds.length} 条任务（跳过 ${res.skippedIds.length} 条不可领取/已领取任务）`
        : `已成功提交领取 ${res.claimedIds.length} 条任务，领取日期 ${res.claimDate || '今日'}`,
    )
    await reload()
  } catch (err) {
    toast(err instanceof Error ? err.message : '批量领取失败', 'err')
  } finally {
    claimSubmitting.value = false
  }
}

// ===== 新建任务弹窗状态（仅管理者） =====
const createModalOpen = ref(false)
const createSubmitting = ref(false)
const draft = reactive<TaskDraftInput>({
  projectId: '',
  pricingDetailId: '',
  ownerUserId: '',
  title: '',
  perfRuleId: '',
})
const draftErrors = reactive<Partial<Record<keyof TaskDraftInput, string>>>({})

function resetDraft(): void {
  draft.projectId = ''
  draft.pricingDetailId = ''
  draft.ownerUserId = ''
  draft.title = ''
  draft.perfRuleId = ''
  draftErrors.projectId = ''
  draftErrors.pricingDetailId = ''
  draftErrors.ownerUserId = ''
  draftErrors.title = ''
  draftErrors.perfRuleId = ''
}

const claimDirty = useFormDirty(() => claimSelectedIds.value, claimModalOpen)
const createDirty = useFormDirty(draft, createModalOpen)
useResetOnOpen(claimModalOpen, () => {
  claimSelectedIds.value = []
  claimError.value = ''
})
useResetOnOpen(createModalOpen, resetDraft)

function openCreateModal(): void {
  createModalOpen.value = true
}

function closeCreateModal(): void {
  if (createSubmitting.value) return
  createModalOpen.value = false
}

async function submitCreateTask(): Promise<void> {
  if (!activeBaseId.value) {
    toast('请先选择基地', 'err')
    return
  }
  const check = validateTaskDraft(draft)
  draftErrors.projectId = check.errors.projectId ?? ''
  draftErrors.pricingDetailId = check.errors.pricingDetailId ?? ''
  draftErrors.ownerUserId = check.errors.ownerUserId ?? ''
  if (!check.valid) return

  createSubmitting.value = true
  try {
    await createPortalTask(activeBaseId.value, draft)
    createModalOpen.value = false
    toast('基地任务已创建，状态将随所属项目实时同步')
    await reload()
  } catch (err) {
    toast(err instanceof Error ? err.message : '新建基地任务失败', 'err')
  } finally {
    createSubmitting.value = false
  }
}

function clearFilters(): void {
  filter.keyword = ''
  filter.projectId = ''
  filter.status = 'all'
  filter.ownerName = ''
}

async function reload(): Promise<void> {
  if (!activeBaseId.value) {
    tasks.value = []
    errorMessage.value = '请先选择基地'
    return
  }
  loading.value = true
  errorMessage.value = ''
  try {
    tasks.value = await loadPortalTasks(activeBaseId.value, {
      scope: activeScope.value,
      status: filter.status,
      kw: filter.keyword,
    })
  } catch (err) {
    tasks.value = []
    errorMessage.value = err instanceof Error ? err.message : '加载基地任务失败'
  } finally {
    loading.value = false
  }
}

watch(
  () => [activeBaseId.value, activeScope.value] as const,
  ([nextBase]) => {
    if (nextBase) void reload()
  },
  { immediate: true },
)

function onGlobalRefresh(): void {
  void reload()
}

onMounted(() => {
  topbarMounted.value = true
  window.addEventListener('base-portal:refresh', onGlobalRefresh)
})

onBeforeUnmount(() => {
  window.removeEventListener('base-portal:refresh', onGlobalRefresh)
})

const STATUS_OPTIONS: readonly { v: 'all' | ProjectSyncStatus; t: string }[] = [
  { v: 'all', t: '全部状态' },
  { v: 'in_progress', t: TASK_PROJECT_STATUS_LABELS.in_progress },
  { v: 'paused', t: TASK_PROJECT_STATUS_LABELS.paused },
  { v: 'ended', t: TASK_PROJECT_STATUS_LABELS.ended },
]
</script>

<template>
  <div class="flex h-full min-h-0 w-full overflow-hidden">
    <!-- 顶栏动作槽按钮（Preset 1 居中弹窗触发器） -->
    <Teleport
      v-if="topbarMounted"
      to="#bp-topbar-page-actions"
    >
      <button
        type="button"
        class="flex h-8 items-center gap-1.5 rounded-lg border border-accent bg-accent-soft px-3 text-[12px] font-medium text-accent hover:bg-accent hover:text-white"
        @click="openClaimModal"
      >
        <span>批量领取任务</span>
        <span
          v-if="claimableTasks.length > 0"
          class="font-mono text-[11px]"
        >({{ claimableTasks.length }})</span>
      </button>
      <button
        v-if="showCreateButton"
        type="button"
        class="flex h-8 items-center gap-1.5 rounded-lg bg-accent px-3 text-[12px] font-medium text-white hover:opacity-90"
        @click="openCreateModal"
      >
        <span>新建任务</span>
      </button>
    </Teleport>

    <BasePortalFilterRail
      title="任务筛选"
      :active-count="activeFilterCount"
      @clear="clearFilters"
    >
      <div class="border-b border-line p-2.5">
        <div class="mb-1.5 px-0.5 text-[11.5px] font-semibold text-ink-3">
          任务视角
        </div>
        <div class="flex flex-col gap-1">
          <button
            v-for="sc in allowedScopes"
            :key="sc"
            type="button"
            class="flex w-full items-center justify-between rounded-md px-2 py-1 text-left text-[12px]"
            :class="
              activeScope === sc
                ? 'bg-accent-soft font-semibold text-accent'
                : 'text-ink-2 hover:bg-panel-2 hover:text-ink'
            "
            @click="activeScope = sc"
          >
            <span>{{ TASK_VIEW_SCOPE_LABELS[sc] }}</span>
          </button>
        </div>
      </div>

      <div class="border-b border-line p-2.5">
        <div class="mb-1.5 px-0.5 text-[11.5px] font-semibold text-ink-3">
          关键词
        </div>
        <input
          v-model="filter.keyword"
          type="text"
          placeholder="任务 / 项目 / 计价 / 负责人"
          class="h-9 w-full rounded-md border border-line-2 bg-bg px-2 text-[12px] text-ink outline-none focus:border-accent"
        >
      </div>

      <div class="border-b border-line p-2.5">
        <div class="mb-1.5 px-0.5 text-[11.5px] font-semibold text-ink-3">
          所属项目
        </div>
        <OaSelect
          :model-value="filter.projectId"
          size="md"
          :options="[{ v: '', t: '全部项目' }, ...(projectOptions).map(opt => ({ v: opt.id, t: opt.label }))]"
          placeholder="全部项目"
          @update:model-value="(v) => { filter.projectId = v as never }"
        />
      </div>

      <div class="border-b border-line p-2.5">
        <div class="mb-1.5 px-0.5 text-[11.5px] font-semibold text-ink-3">
          任务负责人
        </div>
        <OaSelect
          :model-value="filter.ownerName"
          size="md"
          :options="[{ v: '', t: '全部负责人' }, ...(ownerOptions).map(name => ({ v: name, t: name }))]"
          placeholder="全部负责人"
          @update:model-value="(v) => { filter.ownerName = v as never }"
        />
      </div>

      <div class="p-2.5">
        <div class="mb-1.5 px-0.5 text-[11.5px] font-semibold text-ink-3">
          项目/任务状态
        </div>
        <div class="flex flex-col gap-1">
          <button
            v-for="opt in STATUS_OPTIONS"
            :key="opt.v"
            type="button"
            class="flex w-full items-center justify-between rounded-md px-2 py-1 text-left text-[12px]"
            :class="
              filter.status === opt.v
                ? 'bg-accent-soft font-semibold text-accent'
                : 'text-ink-2 hover:bg-panel-2 hover:text-ink'
            "
            @click="filter.status = opt.v"
          >
            <span>{{ opt.t }}</span>
          </button>
        </div>
      </div>
    </BasePortalFilterRail>

    <section class="flex min-w-0 flex-1 flex-col gap-2.5 overflow-hidden p-3.5">
      <div class="flex items-center justify-between">
        <div>
          <h1 class="text-[15px] font-semibold text-ink">
            基地任务
            <span
              v-if="currentBaseName"
              class="ml-1.5 text-[12.5px] font-normal text-ink-3"
            >
              · {{ currentBaseName }}
            </span>
          </h1>
          <p class="text-[11.5px] text-ink-3">
            以「任务负责人 × 执行人」管理，状态与所属项目实时同步；项目暂停或已结束后禁新领取与新增录入，仍可审批在途记录。
          </p>
        </div>
        <div class="font-mono text-[12px] text-ink-3">
          共 {{ filteredRows.length }} 项
        </div>
      </div>

      <div
        v-if="errorMessage"
        class="rounded-lg border border-down/30 bg-down-soft px-3 py-2 text-[12.5px] text-down"
      >
        {{ errorMessage }}
      </div>

      <BasePortalGrid
        :columns="taskColumns"
        :rows="filteredRows"
        :row-key="(row) => row.id"
        :loading="loading"
        show-footer
        empty-text="当前视角下暂无符合条件的基地任务"
        class="min-h-0 flex-1"
      />
    </section>

    <!-- 居中弹窗 1：批量领取任务 -->
    <Drawer
      v-if="claimModalOpen"
      :open="claimModalOpen"
      title="批量领取任务"
      size="md"
      :dirty="claimDirty.isDirty"
      :busy="claimSubmitting"
      @close="closeClaimModal"
    >
      <template #subtitle>
        仅展示当前基地「进行中」且本人尚未领取的任务；提交后幂等记录领取日期，任务期间持续有效。
      </template>

      <div
        v-if="claimError"
        class="mb-3 rounded-lg border border-down/30 bg-down-soft px-3 py-2 text-[12px] text-down"
      >
        {{ claimError }}
      </div>

      <div
        v-if="claimableTasks.length === 0"
        class="py-10 text-center text-[13px] text-ink-3"
      >
        当前暂无可领取的进行中任务
      </div>

      <div
        v-else
        class="space-y-2"
      >
        <div class="flex items-center justify-between pb-1 text-[12px] text-ink-2">
          <label class="flex cursor-pointer items-center gap-2">
            <input
              type="checkbox"
              :checked="claimSelectedIds.length === claimableTasks.length && claimableTasks.length > 0"
              @change="toggleSelectAllClaimable"
            >
            <span>全选可领取任务（{{ claimableTasks.length }}）</span>
          </label>
          <span class="font-mono text-ink-3">已选 {{ claimSelectedIds.length }} 项</span>
        </div>

        <label
          v-for="item in claimableTasks"
          :key="item.id"
          class="flex cursor-pointer items-start gap-3 rounded-lg border border-line bg-panel/40 px-3 py-2.5 hover:border-accent"
        >
          <input
            type="checkbox"
            class="mt-1"
            :checked="claimSelectedIds.includes(item.id)"
            @change="toggleClaimSelection(item.id)"
          >
          <div class="min-w-0 flex-1">
            <div class="flex items-center justify-between gap-2">
              <span class="truncate text-[13px] font-medium text-ink">{{ item.title }}</span>
              <span class="shrink-0 font-mono text-[11px] text-ink-3">{{ item.projectCode }}</span>
            </div>
            <div class="mt-0.5 flex flex-wrap gap-x-3 gap-y-0.5 text-[11.5px] text-ink-3">
              <span>项目：{{ item.projectName }}</span>
              <span>计价：{{ item.pricingDetailLabel }}</span>
              <span>负责人：{{ item.ownerName || '未指定' }}</span>
            </div>
          </div>
        </label>
      </div>

      <template #footer>
        <div class="flex justify-end gap-2">
          <button
            type="button"
            class="h-8 rounded-lg border border-line-2 bg-bg px-3.5 text-[12.5px] text-ink hover:bg-panel-2"
            :disabled="claimSubmitting"
            @click="closeClaimModal"
          >
            关闭
          </button>
          <button
            type="button"
            class="h-8 rounded-lg bg-accent px-4 text-[12.5px] font-medium text-white disabled:opacity-50"
            :disabled="claimSubmitting || claimSelectedIds.length === 0"
            @click="submitBatchClaim"
          >
            {{ claimSubmitting ? '提交中…' : `确认领取 (${claimSelectedIds.length})` }}
          </button>
        </div>
      </template>
    </Drawer>

    <!-- 居中弹窗 2：新建基地任务（仅管理者） -->
    <Drawer
      v-if="createModalOpen"
      :open="createModalOpen"
      title="新建基地任务"
      size="sm"
      :dirty="createDirty.isDirty"
      :busy="createSubmitting"
      @close="closeCreateModal"
    >
      <template #subtitle>
        强制绑定唯一所属项目、一条执行计价明细与任务负责人；绩效规则可先留空后补。
      </template>

      <OaModalCard
        tone="section"
        title="任务信息"
        desc="填写所属项目 ID、执行计价明细 ID 与负责人 ID。"
      >
        <form
          id="bp-create-task-form"
          class="space-y-3"
          @submit.prevent="submitCreateTask"
        >
          <OaFormField
            label="所属项目"
            required
            :error="draftErrors.projectId"
          >
            <input
              v-model="draft.projectId"
              type="text"
              placeholder="填写项目 ID"
              class="h-9 w-full rounded-md border border-line-2 bg-bg px-3 text-[12.5px] text-ink outline-none focus:border-accent"
            >
          </OaFormField>

          <OaFormField
            label="执行计价明细 ID"
            required
            :error="draftErrors.pricingDetailId"
          >
            <input
              v-model="draft.pricingDetailId"
              type="text"
              placeholder="填写唯一执行计价明细 ID"
              class="h-9 w-full rounded-md border border-line-2 bg-bg px-3 text-[12.5px] text-ink outline-none focus:border-accent"
            >
          </OaFormField>

          <OaFormField
            label="任务负责人 ID"
            required
            :error="draftErrors.ownerUserId"
          >
            <input
              v-model="draft.ownerUserId"
              type="text"
              placeholder="填写任务负责人员工/用户 ID"
              class="h-9 w-full rounded-md border border-line-2 bg-bg px-3 text-[12.5px] text-ink outline-none focus:border-accent"
            >
          </OaFormField>

          <OaFormField
            label="任务名称"
            :error="draftErrors.title"
          >
            <input
              v-model="draft.title"
              type="text"
              placeholder="可留空，服务端默认回落「项目名×计价明细」"
              class="h-9 w-full rounded-lg border border-line-2 bg-bg px-3 text-[12.5px] text-ink outline-none focus:border-accent"
            >
          </OaFormField>

          <OaFormField
            label="绩效规则 ID（可选，可推迟补入）"
            :error="draftErrors.perfRuleId"
          >
            <input
              v-model="draft.perfRuleId"
              type="text"
              placeholder="留空则标记为「待补入」"
              class="h-9 w-full rounded-lg border border-line-2 bg-bg px-3 text-[12.5px] text-ink outline-none focus:border-accent"
            >
          </OaFormField>
        </form>
      </OaModalCard>

      <template #footer>
        <div class="flex justify-end gap-2">
          <button
            type="button"
            class="h-8 rounded-lg border border-line-2 bg-bg px-3.5 text-[12.5px] text-ink hover:bg-panel-2"
            :disabled="createSubmitting"
            @click="closeCreateModal"
          >
            取消
          </button>
          <button
            type="submit"
            form="bp-create-task-form"
            class="h-8 rounded-lg bg-accent px-4 text-[12.5px] font-medium text-white disabled:opacity-50"
            :disabled="createSubmitting"
          >
            {{ createSubmitting ? '创建中…' : '创建任务' }}
          </button>
        </div>
      </template>
    </Drawer>
  </div>
</template>
