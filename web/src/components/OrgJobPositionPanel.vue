<script setup lang="ts">
// 职位 · 职务页签 — 扁平职务字典: 列表 / 新增 / 合并 / 批量删除 / 显式排序 (表头合并排序筛选)
import { computed, onMounted, reactive, ref, shallowRef } from 'vue'
import { Plus, Trash2 } from 'lucide-vue-next'
import ConfirmBox from '@/components/ConfirmBox.vue'
import ListPane from '@/components/ListPane.vue'
import type { OaCol } from '@/components/OaTable.vue'
import OrgJobPositionModal from '@/components/OrgJobPositionModal.vue'
import OrgJobPositionMergeModal from '@/components/OrgJobPositionMergeModal.vue'
import {
  ORG_JOB_POSITIONS, ensureOrgBoot, removeJobPositions, sortJobPositions, type OrgJobPositionRow,
} from '@/data/org'
import { submitWithToast } from '@/stores/toast'

withDefaults(defineProps<{ hideCreate?: boolean }>(), { hideCreate: false })

onMounted(() => void ensureOrgBoot())

const keyword = shallowRef('')
const searchedRows = computed(() => {
  const kw = keyword.value.trim().toLowerCase()
  if (!kw) return ORG_JOB_POSITIONS
  return ORG_JOB_POSITIONS.filter((r) =>
    [r.name, r.serialNo, r.description, r.competence].some((v) => v.toLowerCase().includes(kw)))
})

const addOpen = ref(false)
function openCreate(): void {
  addOpen.value = true
}
defineExpose({ openCreate })

const selected = ref<string[]>([])

const mergeOpen = ref(false)
const mergeRow = ref<OrgJobPositionRow | null>(null)
function openMerge(row: OrgJobPositionRow): void {
  mergeRow.value = row
  mergeOpen.value = true
}
function onMerged(): void {
  mergeRow.value = null
  selected.value = selected.value.filter((id) => ORG_JOB_POSITIONS.some((r) => r.id === id))
}

const delOpen = ref(false)
const delBusy = ref(false)
async function confirmDelete(): Promise<void> {
  if (delBusy.value) return
  delBusy.value = true
  if (await submitWithToast(() => removeJobPositions([...selected.value]), '所选职务已删除')) {
    delOpen.value = false
    selected.value = []
  }
  delBusy.value = false
}

const sortMode = ref(false)
const sortDrafts = reactive<Record<string, number>>({})
const sortBusy = ref(false)
function startSort(): void {
  for (const r of ORG_JOB_POSITIONS) sortDrafts[r.id] = r.sort
  sortMode.value = true
}
function cancelSort(): void {
  sortMode.value = false
}
async function saveSort(): Promise<void> {
  if (sortBusy.value) return
  sortBusy.value = true
  const list = ORG_JOB_POSITIONS.map((r) => ({ id: r.id, sort: sortDrafts[r.id] ?? r.sort }))
  if (await submitWithToast(() => sortJobPositions(list), '职务排序已保存')) {
    sortMode.value = false
  }
  sortBusy.value = false
}

function rowIdOf(r: OrgJobPositionRow): string {
  return r.id
}

const jobPosCols: OaCol<OrgJobPositionRow>[] = [
  { key: 'sort', title: '排序', num: true, filterType: 'num', filterValue: (r) => r.sort },
  { key: 'name', title: '职务名称', strong: true, filterType: 'text' },
  { key: 'serialNo', title: '编号', filterType: 'text', text: (r) => r.serialNo || '—' },
  { key: 'description', title: '描述', filterType: 'text', text: (r) => r.description || '—', tdClass: 'max-w-[220px] truncate' },
  { key: 'competence', title: '胜任能力', filterType: 'text', text: (r) => r.competence || '—', tdClass: 'max-w-[220px] truncate' },
  { key: 'empCount', title: '使用数', num: true, filterType: 'num' },
  {
    key: 'op',
    title: '操作',
    type: 'actions',
    acts: () => [{ k: 'merge', t: '合并入…', icon: 'merge' }],
  },
]
const page = shallowRef(1)
const pageSize = shallowRef(20)

function onRowAct(row: OrgJobPositionRow, key: string): void {
  if (key === 'merge') openMerge(row)
}
</script>

<template>
  <div class="flex min-h-0 flex-1 flex-col gap-3">
    <ListPane
      v-model:page="page"
      v-model:page-size="pageSize"
      v-model:selected="selected"
      v-model:search="keyword"
      header-filter
      search-enabled
      search-placeholder="搜索名称 / 编号 / 描述…"
      :cols="jobPosCols"
      :rows="searchedRows"
      :row-key="rowIdOf"
      selectable
      min-width="min-w-[920px]"
      empty-text="还没有职务"
      @act="onRowAct"
    >
      <template #top-left>
        <span class="text-[12.5px] text-ink-3">
          共 {{ ORG_JOB_POSITIONS.length }} 个职务；已勾选 {{ selected.length }} 个
        </span>
      </template>
      <template #top-right>
        <div class="flex flex-wrap items-center gap-2">
          <template v-if="sortMode">
            <button
              class="btn ghost sm"
              :disabled="sortBusy"
              @click="cancelSort"
            >
              取消排序
            </button>
            <button
              class="btn primary sm"
              :disabled="sortBusy"
              @click="saveSort"
            >
              {{ sortBusy ? '保存中…' : '保存排序' }}
            </button>
          </template>
          <button
            v-else
            class="btn sm"
            @click="startSort"
          >
            调整排序
          </button>
          <button
            class="btn danger sm"
            :disabled="!selected.length"
            @click="delOpen = true"
          >
            <Trash2 class="mr-1 h-3.5 w-3.5" />删除所选
          </button>
          <button
            v-if="!hideCreate"
            class="btn primary sm"
            @click="openCreate"
          >
            <Plus class="mr-1 h-3.5 w-3.5" />新增职务
          </button>
        </div>
      </template>
      <template #cell-sort="{ row }">
        <input
          v-if="sortMode"
          v-model.number="sortDrafts[row.id]"
          class="inp h-7 iw-s text-[12.5px]"
          type="number"
        >
        <span
          v-else
          class="text-ink-2"
        >{{ row.sortText || row.sort }}</span>
      </template>
    </ListPane>

    <OrgJobPositionModal v-model:open="addOpen" />
    <OrgJobPositionMergeModal
      v-model:open="mergeOpen"
      :src-row="mergeRow"
      @merged="onMerged"
    />
    <ConfirmBox
      v-if="delOpen"
      title="批量删除职务"
      :consequence="`将删除已勾选的 ${selected.length} 个职务。此操作不可撤销。`"
      ok-text="确认删除"
      :busy="delBusy"
      @close="delOpen = false"
      @ok="confirmDelete"
    />
  </div>
</template>
