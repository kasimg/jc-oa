<script setup lang="ts">
// 员工标签页 /org/labels — 扁平单层标签台账。
// 原站三写口: 新建 (重名拦) / 删除 (DELETE 动词带 body) / 合并 (旧标签消失); 无编辑口, 改名 = 合并 + 新建。
// 契约照 server com.jc.oa.hros.org.controller.OrgEmployeeLabelController。
import { computed, ref, shallowRef } from 'vue'
import { Merge, Plus, Save, X } from 'lucide-vue-next'
import Drawer from '@/components/Drawer.vue'
import ConfirmBox from '@/components/ConfirmBox.vue'
import ListPane from '@/components/ListPane.vue'
import MultiSelect from '@/components/MultiSelect.vue'
import OaFormField from '@/components/OaFormField.vue'
import OaModalCard from '@/components/OaModalCard.vue'
import OaSelect from '@/components/OaSelect.vue'
import type { OaCol } from '@/components/OaTable.vue'
import PageHeader from '@/components/PageHeader.vue'
import { useFilterRail } from '@/components/filterRailBridge'
import { useTopbarActions, type TopbarActionItem } from '@/components/topbarActionsBridge'
import { useFormDirty } from '@/composables/useFormDirty'
import { useKeepAliveRefresh } from '@/composables/useKeepAliveRefresh'
import { useTableHeaderFilter } from '@/composables/useTableHeaderFilter'
import { mergeLabelPicks } from '@/biz/orgLabelBind'
import { personArchiveName, personRowDetail } from '@/biz/people'
import {
  ORG_DEPT_TREE, ORG_EMPLOYEE_LABELS, addEmployeeLabel, bindEmployeeLabel, deptSubtreeIds,
  ensureOrgBoot, findDept, loadEmployeeLabelEmployees, loadEmployeeLabels, mergeEmployeeLabels,
  removeEmployeeLabel, type OrgDeptNode, type OrgEmployeeLabelRow,
} from '@/data/org'
import { ORG_JOB_POSITIONS, fetchJobPositions } from '@/data/orgPosition'
import { PERSON_ARCHIVE, ensurePersonBoot } from '@/data/personSource'
import { submitWithToast, toast } from '@/stores/toast'
import { timeText } from '@/utils/format'

const loading = ref(false)
const loadError = ref('')
const keyword = shallowRef('')
const searchedLabels = computed(() => {
  const kw = keyword.value.trim().toLowerCase()
  if (!kw) return ORG_EMPLOYEE_LABELS
  return ORG_EMPLOYEE_LABELS.filter((r) => r.labelName.toLowerCase().includes(kw))
})

async function load(): Promise<void> {
  loading.value = true
  loadError.value = ''
  try {
    await loadEmployeeLabels()
  } catch (e) {
    loadError.value = e instanceof Error ? e.message : '读取员工标签失败'
  }
  loading.value = false
}
// KeepAlive 露面真重拉 (进页即拉治理刀 2026-11-11, 含首挂): 标签台账每次露面现拉
// (原 onMounted 挪 activated, KeepAlive 下首挂双触发不双请求)
useKeepAliveRefresh(() => void load())

// ──── 标签列表 (OaTable 统一壳, 列表控件统一刀2: 前端切片区内滚、上方钮钉住) ────
function rowIdOf(r: OrgEmployeeLabelRow): string {
  return r.id
}

const labelCols: OaCol<OrgEmployeeLabelRow>[] = [
  { key: 'labelName', title: '标签名称', strong: true, filterType: 'text' },
  { key: 'employeeNumber', title: '在职员工数', num: true, filterType: 'num' },
  { key: 'disabled', title: '状态', type: 'badge', filterType: 'enum', text: (r) => (r.disabled ? '已停用' : '启用'), tone: (r) => (r.disabled ? 'mute' : 'up') },
  { key: 'addDt', title: '创建时间', filterType: 'date', text: (r) => timeText(r.addDt) || '—', filterValue: (r) => timeText(r.addDt) },
  {
    key: 'op',
    title: '操作',
    type: 'actions',
    acts: () => [
      { k: 'bind', t: '挂人', icon: 'userPlus' },
      { k: 'merge', t: '合并到…', icon: 'merge', disabled: ORG_EMPLOYEE_LABELS.length < 2 },
      { k: 'del', t: '删除', icon: 'trash', danger: true },
    ],
  },
]
const page = shallowRef(1)
const pageSize = shallowRef(20)

function onRowAct(row: OrgEmployeeLabelRow, key: string): void {
  if (key === 'bind') void openBind(row)
  else if (key === 'merge') openMerge(row)
  else if (key === 'del') delRow.value = row
}

const createOpen = ref(false)
const createName = ref('')
const createBusy = ref(false)
const { isDirty: createDirty } = useFormDirty(() => ({ name: createName.value }), createOpen)

async function createLabel(): Promise<void> {
  if (createBusy.value) return
  createBusy.value = true
  if (await submitWithToast(() => addEmployeeLabel(createName.value), '标签已新建')) {
    createOpen.value = false
  }
  createBusy.value = false
}

const delRow = ref<OrgEmployeeLabelRow | null>(null)
const delBusy = ref(false)
async function confirmDelete(): Promise<void> {
  const row = delRow.value
  if (!row || delBusy.value) return
  delBusy.value = true
  if (await submitWithToast(() => removeEmployeeLabel(row.id), '标签已删除')) {
    delRow.value = null
  }
  delBusy.value = false
}

const mergeOpen = ref(false)
const mergeSource = ref<OrgEmployeeLabelRow | null>(null)
const mergeTarget = ref('')
const mergeBusy = ref(false)
const { isDirty: mergeDirty } = useFormDirty(() => ({ target: mergeTarget.value }), mergeOpen)
const mergeOptions = computed(() => ORG_EMPLOYEE_LABELS.filter(
  (r) => r.id !== mergeSource.value?.id,
))
// 合并目标挂 OaSelect (2026-11-05 统一刀): 空值槽照原 option 词面 (mergeTarget 判据仍 !mergeTarget)
const mergeTargetOpts = computed(() => [
  { v: '', t: '请选择目标标签' },
  ...mergeOptions.value.map((opt) => ({ v: opt.id, t: opt.labelName })),
])

function openMerge(row: OrgEmployeeLabelRow): void {
  mergeSource.value = row
  mergeTarget.value = ''
  mergeOpen.value = true
}

async function confirmMerge(): Promise<void> {
  const src = mergeSource.value
  if (!src || !mergeTarget.value || mergeBusy.value) return
  mergeBusy.value = true
  if (await submitWithToast(
    () => mergeEmployeeLabels(src.id, mergeTarget.value),
    '标签已合并',
  )) {
    mergeOpen.value = false
  }
  mergeBusy.value = false
}

// ──── 标签挂人 (V158: 审批路由「指定标签」选人源; 一标签一份全量名单整批覆盖写) ────
const bindOpen = ref(false)
const bindTarget = ref<OrgEmployeeLabelRow | null>(null)
const bindIds = ref<string[]>([])
const deptPicked = ref<string[]>([])
const jobPicked = ref<string[]>([])
const bindBusy = ref(false)
const bindLoading = ref(false)
const { isDirty: bindDirty, refill: bindRefill } = useFormDirty(
  () => ({ bindIds: [...bindIds.value], deptPicked: [...deptPicked.value], jobPicked: [...jobPicked.value] }),
  bindOpen,
)

async function openBind(row: OrgEmployeeLabelRow): Promise<void> {
  bindTarget.value = row
  bindIds.value = []
  deptPicked.value = []
  jobPicked.value = []
  bindOpen.value = true
  void ensurePersonBoot() // 在册候选 (personSource 单源, 失败静默留旧名单)
  // D4② 部门树/职务字典打开即拉: 别处改完组织切来批量圈选, 候选即时见新; 失败静默留旧
  void ensureOrgBoot()
  void fetchJobPositions().catch(() => {})
  // 预勾选已挂名单: 失败静默 = 空白名单起步 (保存仍整批覆盖, 用户可再挑)
  bindLoading.value = true
  try {
    const ids = await loadEmployeeLabelEmployees(row.id)
    if (bindTarget.value.id === row.id) bindRefill(() => { bindIds.value = ids }) // 竞态守卫: 换标签后晚到丢弃
  } catch {
    // 静默: 预勾选失败不阻塞挂人 (保存整批覆盖, 空集起挑不会误清)
  } finally {
    bindLoading.value = false
  }
}

/** 候选 (在册全集; 词面「姓名 · 部门」, 多选框自带打字筛选与工具栏全选/取消/清空) */
const bindOptions = computed(() => PERSON_ARCHIVE.map((r) => {
  const name = personArchiveName(r)
  return {
    v: r.employeeId,
    t: r.departmentName ? `${r.empName} · ${r.departmentName}` : r.empName,
    name,
    detail: personRowDetail(r, name),
  }
}))

/** 批量部门选项: 仅启用节点 (status 2 = 部门启用, 编号与岗位相反), 词面 = 全路径「父 / 子」 */
const bindDeptOptions = computed(() => {
  const out: { v: string, t: string }[] = []
  const walk = (nodes: readonly OrgDeptNode[], prefix: string): void => {
    for (const n of nodes) {
      const path = prefix ? `${prefix} / ${n.name}` : n.name
      if (n.status === 2) out.push({ v: n.id, t: path })
      walk(n.children, path)
    }
  }
  walk(ORG_DEPT_TREE, '')
  return out
})

/** 批量职务选项 (职务字典扁平全量) */
const bindJobOptions = computed(() => ORG_JOB_POSITIONS.map((r) => ({ v: r.id, t: r.name })))

/** 批量加入名单: 部门 (含下级) ∪ 职务命中, 与已选去重后尾部追加; 两项都空不动作 */
function addBatch(): void {
  if (!deptPicked.value.length && !jobPicked.value.length) return
  const deptScope = new Set<string>()
  for (const id of deptPicked.value) {
    const node = findDept(id)
    if (node) deptSubtreeIds(node).forEach((sub) => deptScope.add(sub))
    else deptScope.add(id) // 树里查无 (未加载/已删) 按字面算
  }
  const result = mergeLabelPicks(PERSON_ARCHIVE, bindIds.value, deptScope, new Set(jobPicked.value))
  bindIds.value = result.ids
  toast(`新增 ${result.added} 人，跳过 ${result.skipped} 人（已在名单）`, 'ok')
}

async function confirmBind(): Promise<void> {
  const src = bindTarget.value
  if (!src || bindBusy.value) return
  bindBusy.value = true
  if (await submitWithToast(
    () => bindEmployeeLabel(src.id, [...bindIds.value]),
    `「${src.labelName}」已挂 ${bindIds.value.length} 人`,
  )) {
    bindOpen.value = false
  }
  bindBusy.value = false
}

const {
  colFilters: labelColFilters,
  sort: labelSort,
  filteredRows: labelFilteredRows,
  conflictCols: labelConflictCols,
  facetLoader: labelFacetLoader,
  filterEpoch: labelFilterEpoch,
  clearColFilters: clearLabelColFilters,
} = useTableHeaderFilter(() => searchedLabels.value, () => labelCols, {
  topFilterKey: () => [keyword.value],
})

function clearLabelFilters(): void {
  keyword.value = ''
  clearLabelColFilters()
}

useTopbarActions(computed<TopbarActionItem[]>(() => [
  {
    id: 'orglabels-create',
    label: '新增标签',
    icon: Plus,
    primary: true,
    onClick: () => {
      createOpen.value = true
      createName.value = ''
    },
  },
]))

useFilterRail(computed(() => ({
  searchEnabled: true,
  search: keyword.value,
  searchPlaceholder: '搜索标签名称…',
  onUpdateSearch: (v: string) => { keyword.value = v },
  cols: labelCols,
  priorityCols: ['labelName', 'disabled', 'employeeNumber', 'addDt'],
  colFilters: labelColFilters.value,
  conflictCols: labelConflictCols.value,
  facetLoader: labelFacetLoader,
  onUpdateColFilters: (next) => { labelColFilters.value = next },
  onClearAll: clearLabelFilters,
})))
</script>

<template>
  <div class="page-bounded">
    <!-- 中心子页自绘骨架 (刀3: TabCenter 对 org 退役): 标题 + 中心签 + 页级动作 -->
    <PageHeader title="组织架构" />

    <div
      v-if="loadError"
      class="rounded-[10px] border border-down/30 bg-down-soft px-3.5 py-2.5 text-[12.5px] text-down"
      role="alert"
    >
      加载失败：{{ loadError }}
      <button
        class="btn xs ml-2"
        @click="load"
      >
        重试
      </button>
    </div>

    <p
      v-if="loading"
      class="rounded-[10px] border border-dashed border-line px-4 py-8 text-center text-[12.5px] text-ink-3"
    >
      加载中…
    </p>
    <!-- 列表签 (ListPane 无筛选一卡): 表格从卡顶开始; 加载态占位在 ListPane 外 -->
    <ListPane
      v-else
      v-model:page="page"
      v-model:page-size="pageSize"
      v-model:search="keyword"
      v-model:col-filters="labelColFilters"
      v-model:sort="labelSort"
      header-filter
      hide-top-bar
      search-enabled
      search-placeholder="搜索标签名称…"
      :cols="labelCols"
      :rows="labelFilteredRows"
      :facet-loader="labelFacetLoader"
      :conflict-cols="labelConflictCols"
      :filter-epoch="labelFilterEpoch"
      :row-key="rowIdOf"
      empty-text="还没有员工标签"
      @reset="clearLabelFilters"
      @act="onRowAct"
    />

    <Drawer
      v-model:open="createOpen"
      size="sm"
      module="hr"
      title="新增员工标签"
      :dirty="createDirty"
      :busy="createBusy"
      @close="createOpen = false"
    >
      <OaModalCard>
        <OaFormField
          label="标签名称"
          required
        >
          <input
            v-model="createName"
            class="inp h-9 w-full text-[13px]"
            maxlength="50"
            placeholder="如 核心骨干"
          >
        </OaFormField>
      </OaModalCard>
      <template #footer>
        <div class="flex justify-end gap-2">
          <button
            class="btn"
            @click="createOpen = false"
          >
            <X class="mr-1 h-3.5 w-3.5" />取消
          </button>
          <button
            class="btn primary"
            :disabled="createBusy"
            @click="createLabel"
          >
            <Save class="mr-1 h-3.5 w-3.5" />{{ createBusy ? '保存中…' : '保存' }}
          </button>
        </div>
      </template>
    </Drawer>

    <Drawer
      v-model:open="mergeOpen"
      size="sm"
      module="hr"
      title="合并员工标签"
      :dirty="mergeDirty"
      :busy="mergeBusy"
      @close="mergeOpen = false"
    >
      <template #subtitle>
        合并后源标签消失、目标标签保留；此动作不写变更记录，也无法一键撤回。
      </template>
      <div class="space-y-2.5">
        <OaModalCard tone="accent">
          <div class="text-[12.5px]">
            源标签：<span class="font-semibold text-ink">{{ mergeSource?.labelName }}</span>
          </div>
        </OaModalCard>
        <OaModalCard>
          <OaFormField
            label="合并到"
            required
          >
            <OaSelect
              v-model="mergeTarget"
              class="w-full"
              size="md"
              :options="mergeTargetOpts"
            />
          </OaFormField>
        </OaModalCard>
      </div>
      <template #footer>
        <div class="flex justify-end gap-2">
          <button
            class="btn"
            @click="mergeOpen = false"
          >
            <X class="mr-1 h-3.5 w-3.5" />取消
          </button>
          <button
            class="btn primary"
            :disabled="mergeBusy || !mergeTarget"
            @click="confirmMerge"
          >
            <Merge class="mr-1 h-3.5 w-3.5" />{{ mergeBusy ? '合并中…' : '确认合并' }}
          </button>
        </div>
      </template>
    </Drawer>

    <Drawer
      :open="bindOpen"
      size="sm"
      module="hr"
      :title="bindTarget ? `「${bindTarget.labelName}」挂人` : '标签挂人'"
      :dirty="bindDirty"
      :busy="bindBusy"
      @close="bindOpen = false"
    >
      <div class="space-y-2.5">
        <p
          v-if="bindLoading"
          class="text-center text-[12.5px] text-ink-3"
        >
          已挂名单读取中…
        </p>
        <template v-else>
          <!-- 批量工具条: 按部门 (含下级) / 按职务圈选候选并入下方名单 -->
          <OaModalCard
            title="批量圈选"
            :palette-index="0"
          >
            <div class="space-y-3">
              <OaFormField label="按部门批量加入（含下级）">
                <MultiSelect
                  v-model="deptPicked"
                  class="w-full"
                  :options="bindDeptOptions"
                  placeholder="打字搜索部门，可多选"
                  empty-text="组织树暂无启用部门"
                />
              </OaFormField>
              <OaFormField label="按职务批量加入">
                <MultiSelect
                  v-model="jobPicked"
                  class="w-full"
                  :options="bindJobOptions"
                  placeholder="打字搜索职务，可多选"
                  empty-text="职务字典加载中或为空"
                />
              </OaFormField>
              <div class="flex justify-end">
                <button
                  class="btn sm"
                  @click="addBatch"
                >
                  加入名单
                </button>
              </div>
            </div>
          </OaModalCard>
          <OaModalCard>
            <OaFormField label="已选名单">
              <MultiSelect
                v-model="bindIds"
                class="w-full"
                :options="bindOptions"
                placeholder="搜索姓名或部门"
                empty-text="员工候选加载中或为空"
              />
            </OaFormField>
            <p class="mt-2 text-[11.5px] text-ink-3">
              已选 {{ bindIds.length }} 人；保存即整批覆盖该标签的挂人名单。
            </p>
          </OaModalCard>
        </template>
      </div>
      <template #footer>
        <div class="flex justify-end gap-2">
          <button
            class="btn"
            @click="bindOpen = false"
          >
            <X class="mr-1 h-3.5 w-3.5" />取消
          </button>
          <button
            class="btn primary"
            :disabled="bindBusy"
            @click="confirmBind"
          >
            <Save class="mr-1 h-3.5 w-3.5" />{{ bindBusy ? '保存中…' : '保存名单' }}
          </button>
        </div>
      </template>
    </Drawer>

    <ConfirmBox
      v-if="delRow"
      title="删除员工标签"
      :consequence="`将删除标签「${delRow.labelName}」。`"
      ok-text="确认删除"
      :busy="delBusy"
      @close="delRow = null"
      @ok="confirmDelete"
    />
  </div>
</template>
