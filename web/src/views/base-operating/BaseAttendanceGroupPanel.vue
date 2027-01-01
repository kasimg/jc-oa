<script setup lang="ts">
// 基地考勤组管理面板 (V453 ticket 02):
// 单基地支持建多个纯净考勤组; 成员挂入只显示当前基地在职花名册, 服务端同步拦截跨基地/总部/保密区混组。
import { computed, reactive, ref, shallowRef, watch } from 'vue'
import { Plus, Save, X } from 'lucide-vue-next'
import ConfirmBox from '@/components/ConfirmBox.vue'
import Drawer from '@/components/Drawer.vue'
import ListPane from '@/components/ListPane.vue'
import { useFilterRail, type FilterRailConfig } from '@/components/filterRailBridge'
import { useTopbarActions, type TopbarActionItem } from '@/components/topbarActionsBridge'
import MultiSelect from '@/components/MultiSelect.vue'
import OaFormField from '@/components/OaFormField.vue'
import OaModalCard from '@/components/OaModalCard.vue'
import OaSelect from '@/components/OaSelect.vue'
import type { OaCol } from '@/components/OaTable.vue'
import { useFormDirty } from '@/composables/useFormDirty'
import { useResetOnOpen } from '@/composables/useResetOnOpen'
import { useServerTableFilter } from '@/composables/useServerTableFilter'
import { WORKDAY_OPTIONS } from '@/data/attendanceVocab'
import { workdaysText, type AttendanceGroupForm, type AttendanceGroupRow, type AttendanceMemberRow } from '@/data/attendance'
import { personDetail } from '@/biz/people'
import { ATTENDANCE_GROUP_TYPES, attendanceTypeDegraded } from '@/data/attendanceconfig'
import { AttendanceDetachUnsettledError } from '@/data/attendanceDetach'
import {
  enabledLabel,
  groupTypeLabel,
  queryBaseAttGroupFacets,
  workdayLabels,
} from '@/data/attendanceHeaderFilter'
import { loadOperatingRoster, OPERATING_ROSTER } from '@/data/baseOperating'
import {
  BASE_GROUPS, BASE_SHIFTS, bindBaseAttMembers, deleteBaseAttGroup,
  fetchBaseAttGroupDetail, loadBaseAttGroups, loadBaseAttShifts,
  saveBaseAttGroup, unbindBaseAttMember,
} from '@/data/baseOperatingAttendance'
import { attendanceGroupTypeOpts } from '@/data/filters/attendance'
import { toggleBadge } from '@/data/leave'
import { reqSeq } from '@/utils/reqSeq'
import { submitWithToast, toast } from '@/stores/toast'

const props = defineProps<{ baseId: string; canWrite: boolean }>()

const keyword = shallowRef('')

const groupCols = computed<OaCol<AttendanceGroupRow>[]>(() => [
  { key: 'name', title: '考勤组名称', strong: true, filterType: 'text' },
  { key: 'attType', title: '组类型', filterType: 'enum', filterValue: (r) => String(r.attendanceType), filterLabel: groupTypeLabel },
  { key: 'shift', title: '班次', filterType: 'enum', filterValue: (r) => r.shiftId },
  { key: 'workdays', title: '工作日', filterType: 'multi', filterValues: (r) => workdayLabels(r.workdays) },
  { key: 'memberCount', title: '成员数', num: true, filterType: 'num' },
  { key: 'enabled', title: '状态', type: 'badge', filterType: 'enum', filterValue: (r) => String(Boolean(r.enabled)), filterLabel: enabledLabel, text: (r) => (r.enabled ? '启用' : '停用'), tone: (r) => toggleBadge(r.enabled) },
  ...(props.canWrite
    ? [{
        key: 'op',
        title: '操作',
        type: 'actions' as const,
        acts: () => [
          { k: 'members', t: '成员', icon: 'users' as const },
          { k: 'edit', t: '编辑', icon: 'pencil' as const },
          { k: 'del', t: '删除', icon: 'trash' as const, danger: true },
        ],
      }]
    : [{
        key: 'op',
        title: '操作',
        type: 'actions' as const,
        acts: () => [{ k: 'members', t: '查看成员', icon: 'users' as const }],
      }]),
])

const groupFilter = useServerTableFilter<AttendanceGroupRow>({
  cols: () => groupCols.value,
  total: () => BASE_GROUPS.total,
  topFilterKey: () => [props.baseId, keyword.value.trim()],
  immediate: true,
  loadPage: async (q) => {
    if (!props.baseId) return
    await loadBaseAttGroups(props.baseId, {
      keyword: keyword.value.trim(),
      page: q.page,
      size: q.pageSize,
      colFilters: q.colFilters,
      sort: q.sort,
    })
    groupFilter.seedLabels(
      'shift',
      BASE_GROUPS.rows
        .filter((r) => r.shiftId && r.shiftName)
        .map((r) => [r.shiftId, r.shiftName] as const),
    )
  },
  loadFacets: (colKey, kw, activeFilters) => {
    if (!props.baseId) return Promise.resolve({ items: [], totalDistinct: 0, truncated: false })
    return queryBaseAttGroupFacets(props.baseId, { keyword: keyword.value.trim() }, colKey, kw, activeFilters)
  },
  onError: (e) => {
    toast(e instanceof Error && e.message ? e.message : '读取基地考勤组失败，请重试', 'err')
  },
})

// ──── 新增/编辑考勤组抽屉 ────
const modalOpen = shallowRef(false)
const editRow = ref<AttendanceGroupRow | null>(null)
const saveBusy = shallowRef(false)

const EMPTY_FORM: AttendanceGroupForm = {
  id: '', name: '', shiftId: '', attendanceType: ATTENDANCE_GROUP_TYPES.fixed,
  workdays: [1, 2, 3, 4, 5], workdays2: [], biweekly: false, enabled: true,
  patchCardMonthlyLimit: '', patchCardDays: '',
  departmentIds: [], employeeIds: [], cardPointIds: [], selfShiftIds: [],
}
const form = reactive<AttendanceGroupForm>({ ...EMPTY_FORM, workdays: [...EMPTY_FORM.workdays], workdays2: [] })
const { isDirty } = useFormDirty(form, modalOpen)

useResetOnOpen(modalOpen, () => {
  void loadBaseAttShifts(props.baseId).catch(() => {})
  Object.assign(form, { ...EMPTY_FORM, workdays: [...EMPTY_FORM.workdays], workdays2: [] })
  const r = editRow.value
  if (r) {
    Object.assign(form, {
      id: r.id,
      name: r.name,
      shiftId: r.shiftId,
      attendanceType: r.attendanceType,
      workdays: [...r.workdays],
      workdays2: [...(r.workdays2 ?? [])],
      biweekly: r.biweekly,
      enabled: r.enabled,
      patchCardMonthlyLimit: r.patchCardMonthlyLimit === null ? '' : r.patchCardMonthlyLimit,
      patchCardDays: r.patchCardDays === null ? '' : r.patchCardDays,
      departmentIds: [...r.scopeDepartmentIds],
      employeeIds: [...r.scopeEmployeeIds],
      cardPointIds: [...r.cardPointIds],
      selfShiftIds: [...r.selfShiftIds],
    })
  }
})

const shiftSelectOpts = computed(() => [
  { v: '', t: '（请选择班次）' },
  ...BASE_SHIFTS.map((s) => ({ v: s.id, t: `${s.name}（${s.span || '时刻见班次'}）` })),
])

const baseWorkShiftOptions = computed(() => BASE_SHIFTS.filter((s) => s.shiftType === 1))

function toggleWorkday(list: number[], code: number): void {
  const i = list.indexOf(code)
  if (i >= 0) list.splice(i, 1)
  else list.push(code)
}

function toggleSelfShift(id: string): void {
  const i = form.selfShiftIds.indexOf(id)
  if (i >= 0) form.selfShiftIds.splice(i, 1)
  else form.selfShiftIds.push(id)
}

const detachTarget = shallowRef('')
let detachResolve: ((ok: boolean) => void) | null = null
function askDetach(msg: string): Promise<boolean> {
  detachTarget.value = msg
  return new Promise((resolve) => { detachResolve = resolve })
}
function settleDetach(ok: boolean): void {
  detachResolve?.(ok)
  detachResolve = null
  detachTarget.value = ''
}

async function saveGroup(): Promise<void> {
  if (saveBusy.value) return
  saveBusy.value = true
  const okMsg = form.id ? '基地考勤组已保存' : '基地考勤组已新建'
  const run = (confirmDetach: boolean): Promise<void> => saveBaseAttGroup(props.baseId, {
    ...form,
    workdays: [...form.workdays],
    workdays2: [...form.workdays2],
    confirmDetach: confirmDetach || undefined,
  })
  const gate = { hit: false }
  let gateMsg = ''
  const firstOk = await submitWithToast(async () => {
    try {
      await run(false)
    } catch (e) {
      if (e instanceof AttendanceDetachUnsettledError) {
        gate.hit = true
        gateMsg = e.message
      }
      throw e
    }
  }, okMsg)
  let ok = firstOk
  if (!firstOk && gate.hit && await askDetach(gateMsg)) {
    ok = await submitWithToast(() => run(true), okMsg)
  }
  if (ok) modalOpen.value = false
  saveBusy.value = false
}

// ──── 成员抽屉 (仅显示本基地在职花名册, 严禁跨基地选人) ────
const memberOpen = shallowRef(false)
const memberGroup = ref<AttendanceGroupRow | null>(null)
const members = ref<AttendanceMemberRow[]>([])
const picked = ref<string[]>([])
const memberLoading = shallowRef(false)
const bindBusy = shallowRef(false)
const unbindBusy = shallowRef('')
const { isDirty: memberDirty } = useFormDirty(() => picked.value, memberOpen)
const memberSeq = reqSeq()

async function loadMembers(): Promise<void> {
  const g = memberGroup.value
  if (!g) {
    members.value = []
    return
  }
  const my = memberSeq.next()
  memberLoading.value = true
  try {
    const detail = await fetchBaseAttGroupDetail(props.baseId, g.id)
    if (memberSeq.isLatest(my)) members.value = detail.members
  } finally {
    if (memberSeq.isLatest(my)) memberLoading.value = false
  }
}

watch([memberOpen, () => memberGroup.value?.id] as const, ([isOpen]) => {
  if (!isOpen) return
  picked.value = []
  void loadMembers()
  void loadOperatingRoster(props.baseId).catch(() => {})
})

const rosterPickerOpts = computed(() => {
  const bound = new Set(members.value.map((m) => m.employeeId))
  return OPERATING_ROSTER.filter((e) => !bound.has(e.empId))
    .map((e) => ({
      v: e.empId,
      t: `${e.empName}（${e.deptName || '本基地'}）`,
      name: e.empName,
      detail: personDetail(e.empName, [e.deptName, e.positionName]),
    }))
})

async function bindMembers(): Promise<void> {
  const g = memberGroup.value
  if (!g || bindBusy.value) return
  bindBusy.value = true
  if (await submitWithToast(async () => {
    const skipped = await bindBaseAttMembers(props.baseId, g.id, picked.value, true)
    const bound = picked.value.length - skipped.length
    if (skipped.length) {
      const names = skipped.slice(0, 3).map((s) => `${s.employeeName}（${s.boundGroupName || '原组'}）`).join('、')
      toast(`已挂 ${bound} 人；${skipped.length} 人已在他组未动：${names}${skipped.length > 3 ? '等' : ''}`, 'ok')
    } else {
      toast(`已挂 ${bound} 人`, 'ok')
    }
  }, '')) {
    picked.value = []
    await loadMembers()
  }
  bindBusy.value = false
}

async function unbindMember(employeeId: string): Promise<void> {
  const g = memberGroup.value
  if (!g || unbindBusy.value) return
  unbindBusy.value = employeeId
  const gate = { hit: false }
  let gateMsg = ''
  const firstOk = await submitWithToast(async () => {
    try {
      await unbindBaseAttMember(props.baseId, g.id, employeeId, false)
    } catch (e) {
      if (e instanceof AttendanceDetachUnsettledError) {
        gate.hit = true
        gateMsg = e.message
      }
      throw e
    }
  }, '成员已摘除')
  let ok = firstOk
  if (!firstOk && gate.hit && await askDetach(gateMsg)) {
    ok = await submitWithToast(() => unbindBaseAttMember(props.baseId, g.id, employeeId, true), '成员已摘除')
  }
  if (ok) await loadMembers()
  unbindBusy.value = ''
}

// ──── 删除考勤组 ────
const delTarget = ref<AttendanceGroupRow | null>(null)
const delBusy = shallowRef(false)
async function confirmDelete(): Promise<void> {
  const row = delTarget.value
  if (!row || delBusy.value) return
  delBusy.value = true
  if (await submitWithToast(() => deleteBaseAttGroup(props.baseId, row.id), '考勤组已删除')) {
    delTarget.value = null
  }
  delBusy.value = false
}

function onAct(row: AttendanceGroupRow, key: string): void {
  if (key === 'members') {
    memberGroup.value = row
    memberOpen.value = true
  } else if (key === 'edit') {
    editRow.value = row
    modalOpen.value = true
  } else if (key === 'del') {
    delTarget.value = row
  }
}

function openCreate(): void {
  editRow.value = null
  modalOpen.value = true
}

watch(() => props.baseId, () => {
  modalOpen.value = false
  editRow.value = null
  memberOpen.value = false
  memberGroup.value = null
  members.value = []
  picked.value = []
  delTarget.value = null
})

const hasFilterRail = useFilterRail(computed<FilterRailConfig>(() => ({
  searchEnabled: true,
  search: keyword.value,
  searchPlaceholder: '搜索基地考勤组名称…',
  onUpdateSearch: (v) => { keyword.value = v },
  cols: groupFilter.visibleCols.value,
  colFilters: groupFilter.colFilters.value,
  conflictCols: groupFilter.conflictCols.value,
  facetLoader: groupFilter.facetLoader,
  onUpdateColFilters: (next) => { groupFilter.colFilters.value = next },
  onClearAll: () => {
    keyword.value = ''
    groupFilter.resetAll()
  },
})))

const hasTopbarActions = useTopbarActions(computed<TopbarActionItem[]>(() => (
  props.canWrite
    ? [{
      id: 'bo-att-group-create',
      label: '新建基地考勤组',
      icon: Plus,
      primary: true,
      onClick: openCreate,
    }]
    : []
)))
</script>

<template>
  <div class="flex min-h-0 flex-1 flex-col gap-3">
    <ListPane
      v-model:search="keyword"
      v-model:page="groupFilter.page.value"
      v-model:page-size="groupFilter.pageSize.value"
      v-model:col-filters="groupFilter.colFilters.value"
      v-model:sort="groupFilter.sort.value"
      header-filter
      :search-enabled="!hasFilterRail"
      :hide-top-bar="hasFilterRail"
      search-placeholder="搜索基地考勤组名称…"
      :cols="groupFilter.visibleCols.value"
      :rows="BASE_GROUPS.rows"
      :total="BASE_GROUPS.total"
      :row-key="(r: AttendanceGroupRow) => r.id"
      :conflict-cols="groupFilter.conflictCols.value"
      :facet-loader="groupFilter.facetLoader"
      :filter-epoch="groupFilter.filterEpoch.value"
      empty-text="当前基地尚未创建考勤组"
      @act="onAct"
    >
      <template
        v-if="!hasTopbarActions && canWrite"
        #top-right
      >
        <button
          class="btn primary sm"
          data-test="bo-att-group-create"
          @click="openCreate"
        >
          <Plus class="h-3.5 w-3.5" />新建基地考勤组
        </button>
      </template>

      <template #cell-attType="{ row }">
        {{ row.attendanceTypeText || '—' }}
        <span
          v-if="attendanceTypeDegraded(row.attendanceType)"
          class="ml-1 text-[11px] text-ink-3"
        >（按固定班降级）</span>
      </template>
      <template #cell-shift="{ row }">
        <span class="font-semibold text-ink">{{ row.shiftName || '—' }}</span>
        <span
          v-if="row.shiftSpan"
          class="block text-[11.5px] text-ink-3"
        >{{ row.shiftSpan }}</span>
      </template>
      <template #cell-workdays="{ row }">
        {{ workdaysText(row.workdays) }}
        <span
          v-if="row.biweekly && row.workdays2?.length"
          class="block text-[11.5px] text-ink-3"
        >下周 {{ workdaysText(row.workdays2) }}</span>
      </template>
    </ListPane>

    <Drawer
      :open="modalOpen"
      size="sm"
      :title="form.id ? '编辑基地考勤组' : '新建基地考勤组'"
      :dirty="isDirty"
      :busy="saveBusy"
      @close="modalOpen = false"
    >
      <OaModalCard>
        <div class="grid grid-cols-1 gap-x-4 gap-y-3 sm:grid-cols-2">
          <OaFormField
            label="考勤组名称"
            required
            span="full"
          >
            <input
              v-model="form.name"
              class="inp h-9 w-full text-[13px]"
              maxlength="100"
              placeholder="如 基地标注早班"
            >
          </OaFormField>
          <OaFormField
            label="班次"
            required
          >
            <OaSelect
              v-model="form.shiftId"
              class="w-full"
              size="md"
              :options="shiftSelectOpts"
            />
          </OaFormField>
          <OaFormField label="组类型">
            <OaSelect
              class="w-full"
              size="md"
              :options="attendanceGroupTypeOpts"
              :model-value="String(form.attendanceType)"
              @update:model-value="(v: string) => { form.attendanceType = Number(v) }"
            />
          </OaFormField>
          <OaFormField
            v-if="form.attendanceType === ATTENDANCE_GROUP_TYPES.scheduled"
            label="可自选班次"
            span="full"
            hint="留空 = 全部工作班可选；仅限制 App 空排班日自助选班，休息班不可选"
          >
            <div class="flex flex-wrap gap-2">
              <button
                v-for="s in baseWorkShiftOptions"
                :key="s.id"
                class="btn sm"
                :class="form.selfShiftIds.includes(s.id) ? 'primary' : 'ghost'"
                @click="toggleSelfShift(s.id)"
              >
                {{ s.name }}
              </button>
            </div>
          </OaFormField>
          <OaFormField
            label="本周工作日"
            required
            span="full"
          >
            <div class="flex flex-wrap gap-2">
              <button
                v-for="d in WORKDAY_OPTIONS"
                :key="d.code"
                class="btn sm"
                :class="form.workdays.includes(d.code) ? 'primary' : 'ghost'"
                @click="toggleWorkday(form.workdays, d.code)"
              >
                {{ d.label }}
              </button>
            </div>
          </OaFormField>
          <label class="flex cursor-pointer items-center gap-2 text-[13px] text-ink sm:col-span-2">
            <input
              v-model="form.enabled"
              type="checkbox"
              class="h-4 w-4 accent-accent"
            >
            启用该考勤组
          </label>
        </div>
      </OaModalCard>
      <template #footer>
        <div class="flex justify-end gap-2">
          <button
            class="btn"
            @click="modalOpen = false"
          >
            <X class="h-3.5 w-3.5" /> 取消
          </button>
          <button
            class="btn primary"
            :disabled="saveBusy"
            @click="saveGroup"
          >
            <Save class="h-3.5 w-3.5" /> {{ saveBusy ? '保存中…' : '保存' }}
          </button>
        </div>
      </template>
    </Drawer>

    <Drawer
      :open="memberOpen"
      size="sm"
      :title="`基地考勤组成员 · ${memberGroup?.name ?? ''}`"
      :dirty="memberDirty"
      :busy="bindBusy"
      @close="memberOpen = false"
    >
      <OaModalCard
        v-if="canWrite"
        title="挂入本基地人员"
        desc="仅本基地在职员工"
      >
        <OaFormField label="选择人员">
          <MultiSelect
            v-model="picked"
            class="w-full"
            :options="rosterPickerOpts"
            empty-text="暂无可挂入的本基地在职人员"
          />
        </OaFormField>
        <div class="mt-2.5 flex justify-end">
          <button
            class="btn primary sm"
            :disabled="bindBusy || !picked.length"
            @click="bindMembers"
          >
            {{ bindBusy ? '挂组中…' : '挂入本组' }}
          </button>
        </div>
      </OaModalCard>

      <OaModalCard :title="`在册成员（${members.length}）`">
        <p
          v-if="memberLoading"
          class="rounded-[10px] border border-dashed border-line px-4 py-6 text-center text-[12.5px] text-ink-3"
        >
          加载中…
        </p>
        <p
          v-else-if="!members.length"
          class="rounded-[10px] border border-dashed border-line px-4 py-6 text-center text-[12.5px] text-ink-3"
        >
          本组暂无成员
        </p>
        <ul
          v-else
          class="divide-y divide-line"
        >
          <li
            v-for="m in members"
            :key="m.employeeId"
            class="flex items-center justify-between py-2 text-[13px]"
          >
            <span class="text-ink">{{ m.employeeName || m.employeeId }}</span>
            <button
              v-if="canWrite"
              class="btn xs danger"
              :disabled="unbindBusy === m.employeeId"
              @click="unbindMember(m.employeeId)"
            >
              摘除
            </button>
          </li>
        </ul>
      </OaModalCard>
      <template #footer>
        <div class="flex justify-end">
          <button
            class="btn"
            @click="memberOpen = false"
          >
            <X class="h-3.5 w-3.5" /> 关闭
          </button>
        </div>
      </template>
    </Drawer>

    <ConfirmBox
      v-if="delTarget"
      title="删除基地考勤组"
      :consequence="`将删除考勤组「${delTarget.name}」。`"
      ok-text="确认删除"
      :busy="delBusy"
      @close="delTarget = null"
      @ok="confirmDelete"
    />

    <ConfirmBox
      v-if="detachTarget"
      title="确认摘出成员"
      :consequence="`${detachTarget}。`"
      ok-text="确认摘出"
      @close="settleDetach(false)"
      @ok="settleDetach(true)"
    />
  </div>
</template>
