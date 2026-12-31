<script setup lang="ts">
// 成员页签 (含绑定/退出弹窗): 区间行 (joinDate/quitDate), 退出后再加入 = 恢复行。
// 任务负责人 (act:basetask.member) 才出操作钮; 闸在后端 BASE-1012。
// 基地优化 A: 绑定换全站统一 MultiSelect 多选 (一次绑多人, 每人一行), 候选按任务所属基地的
// 挂接组织子树收窄 (base_info.dept_id → 子树 → 在册员工); 基地未挂接/组织树未就绪 = 不过滤。
// 刀3切片4: 成员表归 ListPane 壳 (无筛选从表格开始), 空表头补「操作」; 「绑定成员」钮留原位。
import { computed, shallowRef, watch } from 'vue'
import { Check, Link, X } from 'lucide-vue-next'
import Drawer from '@/components/Drawer.vue'
import ListPane from '@/components/ListPane.vue'
import OaDateField from '@/components/OaDateField.vue'
import OaFormField from '@/components/OaFormField.vue'
import OaModalCard from '@/components/OaModalCard.vue'
import type { OaCol, OaRowAct } from '@/components/OaTable.vue'
import MultiSelect from '@/components/MultiSelect.vue'
import { useFilterRail, type FilterRailConfig } from '@/components/filterRailBridge'
import { useFormDirty } from '@/composables/useFormDirty'
import { useTableHeaderFilter } from '@/composables/useTableHeaderFilter'
import { baseDeptSubtree, loadBases, saveBaseTaskMember, type BaseMemberRow, type BaseTaskDetail } from '@/data/base'
import { ensureOrgBoot } from '@/data/org'
import { BOOT_ERRORS } from '@/data/helpers'
import { loadPersonCandidates, PERSON_ARCHIVE } from '@/data/personSource'
import { personArchiveName, personRowDetail } from '@/biz/people'
import { submitWithToast } from '@/stores/toast'

const props = defineProps<{
  taskId: string
  detail: BaseTaskDetail | null
  canMember: boolean
  running: boolean
}>()
const emit = defineEmits<{ changed: [] }>()

/** 成员行从详情壳读 (随任务 reload 刷新; 本面板不再单拉) */
function membersOf(): BaseMemberRow[] {
  return props.detail?.members ?? []
}

// ──── 绑定弹窗 (MultiSelect 多选: 值 = 员工档案 id 同后端 empId; 打开即拉 D4②) ────
// 候选收窄 = 任务所属基地挂接组织的子树内在册员工; 基地未挂接 (存量脏行) / 组织树未就绪 = 不过滤。
const joinOpen = shallowRef(false)
const joinBusy = shallowRef(false)
const joinDate = shallowRef('')
const picked = shallowRef<string[]>([])
const { isDirty: joinDirty } = useFormDirty(() => ({ joinDate: joinDate.value, picked: picked.value }), joinOpen)

watch(joinOpen, (v) => {
  if (!v) return
  joinDate.value = ''
  picked.value = []
  void loadBases().catch(() => {}) // 基地行反查挂接 (失败静默: 无挂接行 = 子树 null = 不过滤)
  void ensureOrgBoot().catch(() => {})
  void loadPersonCandidates().catch(() => {}) // 失败静默留旧名单 (D4②)
})

/** 任务所属基地的挂接子树 (null = 不过滤); detail 未就绪时退化为全量 */
const subtree = computed(() => {
  const baseId = props.detail?.task.baseId ?? ''
  return baseId ? baseDeptSubtree(baseId) : null
})

const peopleOptions = computed(() => {
  const inTask = new Set(membersOf().filter((m) => m.active).map((m) => m.empId))
  const sub = subtree.value
  return PERSON_ARCHIVE
    .filter((r) => !inTask.has(r.employeeId))
    .filter((r) => !sub || sub.has(r.departmentId))
    .map((r) => {
      const name = personArchiveName(r)
      return {
        v: r.employeeId,
        t: r.departmentName ? `${r.empName}（${r.departmentName}）` : r.empName,
        name,
        detail: personRowDetail(r, name),
      }
    })
})

const peopleEmpty = computed(() => BOOT_ERRORS.personCandidates
  || (subtree.value ? '该基地组织范围内没有可选员工' : '通讯录还没有可选的人'))

async function join(): Promise<void> {
  if (joinBusy.value || !picked.value.length) return
  joinBusy.value = true
  let done = 0
  for (const empId of picked.value) {
    // 逐个绑定 (后端口单人行); 一人失败即停, 已绑定的照实回执
    if (!await submitWithToast(
      () => saveBaseTaskMember(props.taskId, empId, 1, joinDate.value),
      '成员已加入',
    )) break
    done += 1
  }
  joinBusy.value = false
  if (done === picked.value.length) {
    joinOpen.value = false
    emit('changed')
  } else if (done > 0) {
    picked.value = picked.value.slice(done) // 剩下的重试, 已绑的不重复提交
    emit('changed')
  }
}

// ──── 退出 (行内确认抽屉) ────
const quitTarget = shallowRef<BaseMemberRow | null>(null)
const quitBusy = shallowRef(false)

async function quit(): Promise<void> {
  if (!quitTarget.value || quitBusy.value) return
  quitBusy.value = true
  const target = quitTarget.value
  if (await submitWithToast(
    () => saveBaseTaskMember(props.taskId, target.empId, 2),
    '成员已退出',
  )) {
    quitTarget.value = null
    emit('changed')
  }
  quitBusy.value = false
}

// ──── 列表 (OaTable 刀3批1: 退出钮走 acts (原 ghost 灰钮随统一口径退役转蓝); 无分页迁后带统一分页) ────
const page = shallowRef(1)
const pageSize = shallowRef(20)
const keyword = shallowRef('')
const memberRows = computed(() => {
  const rows = membersOf()
  const q = keyword.value.trim()
  if (!q) return rows
  return rows.filter((m) => m.empName.includes(q))
})

const memberCols: OaCol<BaseMemberRow>[] = [
  { key: 'empName', title: '成员', strong: true, filterType: 'enum' },
  { key: 'joinDate', title: '加入日', width: 'w-[150px]', filterType: 'date', tdClass: 'text-ink-2' },
  { key: 'quitDate', title: '退出日', width: 'w-[150px]', filterType: 'date', filterValue: (m) => m.quitDate || '', tdClass: 'text-ink-2', text: (m) => m.quitDate || '—' },
  {
    key: 'active',
    title: '状态',
    width: 'w-[90px]',
    type: 'badge',
    filterType: 'enum',
    filterValue: (m) => (m.active ? '在册' : '已退出'),
    text: (m) => (m.active ? '在册' : '已退出'),
    tone: (m) => (m.active ? 'up' : 'mute'),
  },
  {
    key: 'op',
    title: '操作',
    width: 'w-[110px]',
    type: 'actions',
    acts: (m) => (props.canMember && props.running && m.active ? ([{ k: 'quit', t: '退出', icon: 'userMinus' }] as OaRowAct[])  : []),
  },
]

const {
  colFilters,
  sort,
  filteredRows,
  conflictCols,
  facetLoader,
  filterEpoch,
  clearColFilters,
} = useTableHeaderFilter(() => memberRows.value, () => memberCols, {
  topFilterKey: () => keyword.value,
})

function resetFilters(): void {
  keyword.value = ''
  clearColFilters()
}

const hasFilterRail = useFilterRail(computed<FilterRailConfig>(() => ({
  searchEnabled: true,
  search: keyword.value,
  searchPlaceholder: '搜成员姓名…',
  onUpdateSearch: (v: string) => { keyword.value = v },
  cols: memberCols,
  colFilters: colFilters.value,
  conflictCols: conflictCols.value,
  facetLoader,
  onUpdateColFilters: (next) => { colFilters.value = next },
  onClearAll: resetFilters,
})))

function onMemberAct(row: BaseMemberRow): void {
  quitTarget.value = row
}

/** 面板动作把手 (刀3切片4 补): 「绑定成员」钮住父页页头 #tab-actions, 开抽屉逻辑本就住本面板, 直调不经 emit */
export interface BaseMembersHandle { bind(): void }
function bind(): void {
  joinOpen.value = true
}
defineExpose({ membersOf, bind })
</script>

<template>
  <div>
    <!-- 成员表 (ListPane 表头合并排序筛选) -->
    <ListPane
      v-model:search="keyword"
      v-model:col-filters="colFilters"
      v-model:sort="sort"
      v-model:page="page"
      v-model:page-size="pageSize"
      :hide-top-bar="hasFilterRail"
      header-filter
      :search-enabled="!hasFilterRail"
      search-placeholder="搜成员姓名…"
      :cols="memberCols"
      :rows="filteredRows"
      :conflict-cols="conflictCols"
      :facet-loader="facetLoader"
      :filter-epoch="filterEpoch"
      :row-key="(m: BaseMemberRow) => m.id"
      empty-text="还没有成员, 由任务负责人绑定 (一人可同时挂多个任务)"
      @reset="resetFilters"
      @act="onMemberAct"
    />

    <!-- 绑定成员 (MultiSelect 多选; 候选 = 基地挂接组织子树内在册员工) -->
    <Drawer
      :open="joinOpen"
      size="sm"
      title="绑定任务成员"
      :dirty="joinDirty"
      :busy="joinBusy"
      @close="joinOpen = false"
    >
      <template #subtitle>
        加入日决定固定绩效的折算起点; 一人一任务一行, 退出后可再次加入 (恢复行)
      </template>
      <OaModalCard>
        <div class="space-y-3">
          <OaFormField
            label="加入日"
            hint="留空 = 今天"
          >
            <OaDateField
              v-model="joinDate"
              class="w-full"
            />
          </OaFormField>
          <OaFormField
            label="选员工"
            required
            :hint="subtree ? '候选限定在本基地挂接组织范围内' : '本基地未挂接组织，候选为全部在册员工'"
          >
            <MultiSelect
              v-model="picked"
              class="w-full"
              :options="peopleOptions"
              :empty-text="peopleEmpty"
              placeholder="搜姓名，可多选"
            />
          </OaFormField>
        </div>
      </OaModalCard>
      <template #footer>
        <div class="flex justify-end gap-2">
          <button
            class="btn"
            @click="joinOpen = false"
          >
            <X class="mr-1 h-3.5 w-3.5" />取消
          </button>
          <button
            class="btn primary"
            :disabled="joinBusy || !picked.length"
            @click="join"
          >
            <Link class="mr-1 h-3.5 w-3.5" />{{ joinBusy ? '绑定中…' : `绑定所选（${picked.length}）` }}
          </button>
        </div>
      </template>
    </Drawer>

    <!-- 退出确认 -->
    <Drawer
      :open="!!quitTarget"
      size="sm"
      title="成员退出"
      @close="quitTarget = null"
    >
      <template #subtitle>
        退出日 = 今天; 已产生的日报与绩效照算入账, 之后不再计酬
      </template>
      <OaModalCard tone="accent">
        <p class="text-[13px] text-ink">
          确认让 <span class="font-semibold">{{ quitTarget?.empName }}</span> 退出本任务?
        </p>
      </OaModalCard>
      <template #footer>
        <div class="flex justify-end gap-2">
          <button
            class="btn"
            @click="quitTarget = null"
          >
            <X class="mr-1 h-3.5 w-3.5" />取消
          </button>
          <button
            class="btn primary"
            :disabled="quitBusy"
            @click="quit"
          >
            <Check class="mr-1 h-3.5 w-3.5" />{{ quitBusy ? '处理中…' : '确认退出' }}
          </button>
        </div>
      </template>
    </Drawer>
  </div>
</template>
