<script setup lang="ts">
// 基地花名册页（01 号工单首个端到端垂直切片）：
// - 左侧可收起 FilterRail 统一承载关键词、部门、在职状态筛选（无页内悬浮/吸顶筛选条）
// - 内容区复用 BasePortalGrid 公共网格（多级表头、首尾粘性冻结列、合计尾行、状态纯底色）
// - 复用主站 GET /api/base-operating/roster 并强制携带当前 baseId
import { computed, onBeforeUnmount, onMounted, reactive, watch } from 'vue'
import BasePortalFilterRail from '../../components/BasePortalFilterRail.vue'
import BasePortalGrid from '../../components/BasePortalGrid.vue'
import {
  activeBaseId,
  loadPortalRoster,
  portalContext,
  portalRoster,
  portalRosterError,
  portalRosterLoading,
} from '../../context'
import { ROSTER_COLUMNS, filterRosterRows } from './rosterModel'
import OaSelect from '@/components/OaSelect.vue'

const filter = reactive({
  keyword: '',
  dept: '',
  status: 'all',
})

const deptOptions = computed(() => {
  const set = new Set<string>()
  for (const row of portalRoster) {
    if (row.deptName) set.add(row.deptName)
  }
  return Array.from(set).sort()
})

const filteredRows = computed(() => filterRosterRows(portalRoster, filter))

const activeFilterCount = computed(() => {
  let count = 0
  if (filter.keyword.trim()) count += 1
  if (filter.dept) count += 1
  if (filter.status !== 'all') count += 1
  return count
})

const currentBaseName = computed(() => {
  const hit = portalContext.value?.bases.find((b) => b.id === activeBaseId.value)
  return hit?.baseName ?? ''
})

function clearFilters(): void {
  filter.keyword = ''
  filter.dept = ''
  filter.status = 'all'
}

function reload(): void {
  if (!activeBaseId.value) return
  void loadPortalRoster(activeBaseId.value).catch(() => {
    // 错误已写入 portalRosterError 并上屏展示
  })
}

watch(
  () => activeBaseId.value,
  (nextId) => {
    if (nextId) reload()
  },
  { immediate: true },
)

function onGlobalRefresh(): void {
  reload()
}

onMounted(() => {
  window.addEventListener('base-portal:refresh', onGlobalRefresh)
})

onBeforeUnmount(() => {
  window.removeEventListener('base-portal:refresh', onGlobalRefresh)
})
</script>

<template>
  <div class="flex h-full min-h-0 w-full overflow-hidden">
    <BasePortalFilterRail
      title="花名册筛选"
      :active-count="activeFilterCount"
      @clear="clearFilters"
    >
      <div class="border-b border-line p-2.5">
        <div class="mb-1.5 px-0.5 text-[11.5px] font-semibold text-ink-3">
          关键词
        </div>
        <input
          v-model="filter.keyword"
          type="text"
          placeholder="姓名 / 工号 / 岗位"
          class="h-9 w-full rounded-md border border-line-2 bg-bg px-2.5 text-[12px] text-ink outline-none focus:border-accent"
        >
      </div>

      <div class="border-b border-line p-2.5">
        <div class="mb-1.5 px-0.5 text-[11.5px] font-semibold text-ink-3">
          所属部门
        </div>
        <OaSelect
          :model-value="filter.dept"
          size="md"
          :options="[{ v: '', t: '全部部门' }, ...(deptOptions).map(dept => ({ v: dept, t: dept }))]"
          placeholder="全部部门"
          @update:model-value="(v) => { filter.dept = v as never }"
        />
      </div>

      <div class="p-2.5">
        <div class="mb-1.5 px-0.5 text-[11.5px] font-semibold text-ink-3">
          在职状态
        </div>
        <div class="flex flex-col gap-1">
          <button
            v-for="opt in [
              { v: 'all', t: '全部' },
              { v: '正式', t: '正式' },
              { v: '试用', t: '试用' },
              { v: '待离职', t: '待离职' },
            ]"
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
            基地花名册
            <span
              v-if="currentBaseName"
              class="ml-1.5 text-[12.5px] font-normal text-ink-3"
            >
              · {{ currentBaseName }}
            </span>
          </h1>
          <p class="text-[11.5px] text-ink-3">
            实时读取所选基地组织节点及下级在职人员（不含逐人工资），数据按 (zone=2, base_id) 隔离。
          </p>
        </div>
        <div class="font-mono text-[12px] text-ink-3">
          共 {{ filteredRows.length }} 人
        </div>
      </div>

      <div
        v-if="portalRosterError"
        class="rounded-lg border border-down/30 bg-down-soft px-3 py-2 text-[12.5px] text-down"
      >
        {{ portalRosterError }}
      </div>

      <BasePortalGrid
        :columns="ROSTER_COLUMNS"
        :rows="filteredRows"
        :row-key="(row) => row.empId"
        :loading="portalRosterLoading"
        show-footer
        empty-text="当前基地暂无符合条件的在职人员"
        class="min-h-0 flex-1"
      />
    </section>
  </div>
</template>
