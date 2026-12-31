<script setup lang="ts">
// 基地经营任务详情工作台（近满屏 Drawer，兼容基地经营与项目详情双入口）:
// 三页签：考勤日报核对与量结 (recon) / 成员与临时支援 (members) / 量结版本与快照 (settles)
// - 收紧顶栏为单行任务摘要 + 页签栏，释放大屏矩阵视野并消除双重竖滚与抽屉叠抽屉
// - 显式保留外部支援警示「非本基地人员不计入本基地绩效与薪酬」
import { computed, ref, shallowRef, watch } from 'vue'
import { Flag, Unlock, UserCheck, UserPlus } from 'lucide-vue-next'
import Banner from '@/components/Banner.vue'
import ConfirmBox from '@/components/ConfirmBox.vue'
import Drawer from '@/components/Drawer.vue'
import ListPane from '@/components/ListPane.vue'
import OaDateField from '@/components/OaDateField.vue'
import OaModalCard from '@/components/OaModalCard.vue'
import OaSelect from '@/components/OaSelect.vue'
import OaTable from '@/components/OaTable.vue'
import type { OaCol, OaRowAct } from '@/components/OaTable.vue'
import Tabs from '@/components/Tabs.vue'
import BaseOperatingTaskReconTab from '@/components/BaseOperatingTaskReconTab.vue'
import { useFormDirty } from '@/composables/useFormDirty'
import {
  OP_TASK_STATES,
  closeOperatingTask,
  fetchOperatingTaskDetail,
  fetchOperatingTaskOptions,
  opTaskStatusBadge,
  reassignOperatingTaskLeader,
  saveOperatingTaskMember,
  unlockOperatingTask,
  type OpEmployeeOption,
  type OpSettleDailySnapshot,
  type OpSettleVersion,
  type OpTaskMember,
  type OperatingTaskDetail,
} from '@/data/baseOperatingTasks'
import { submitWithToast, toast } from '@/stores/toast'
import { reqSeq } from '@/utils/reqSeq'

const props = defineProps<{
  taskId: string
}>()
const emit = defineEmits<{ changed: [] }>()
const open = defineModel<boolean>('open', { default: false })

const loading = shallowRef(false)
const loadErr = shallowRef('')
const detail = shallowRef<OperatingTaskDetail | null>(null)
const employees = ref<OpEmployeeOption[]>([])
const activeTab = shallowRef<'recon' | 'members' | 'settles'>('recon')
const detailSeq = reqSeq()

const TABS = computed(() => [
  { key: 'recon' as const, label: '考勤日报核对与量结' },
  { key: 'members' as const, label: `成员与临时支援${detail.value ? ` (${detail.value.members.length})` : ''}` },
  { key: 'settles' as const, label: `量结版本与快照${detail.value ? ` (${detail.value.settles.length})` : ''}` },
])

const tabLabels = computed(() => TABS.value.map((t) => t.label))
const tabIdx = computed({
  get: () => Math.max(0, TABS.value.findIndex((t) => t.key === activeTab.value)),
  set: (i: number) => {
    const hit = TABS.value[i]
    if (hit) activeTab.value = hit.key
  },
})

const pickedEmpId = shallowRef('')
const joinDate = shallowRef('')
const memberBusy = shallowRef(false)
const memberPage = shallowRef(1)
const memberPageSize = shallowRef(20)
const { isDirty: memberDirty } = useFormDirty(
  () => ({ empId: pickedEmpId.value, joinDate: joinDate.value }),
  open,
)

async function reload(): Promise<void> {
  if (!props.taskId) return
  loading.value = true
  loadErr.value = ''
  const my = detailSeq.next()
  try {
    const d = await fetchOperatingTaskDetail(props.taskId)
    if (!detailSeq.isLatest(my)) return
    detail.value = d
    const opts = await fetchOperatingTaskOptions({
      baseId: d.task.baseId,
      projectCode: d.task.projectCode,
    })
    if (detailSeq.isLatest(my)) employees.value = opts.employees
  } catch (e) {
    if (detailSeq.isLatest(my)) {
      detail.value = null
      loadErr.value = e instanceof Error && e.message ? e.message : '读取任务详情失败'
    }
  }
  loading.value = false
}

watch([open, () => props.taskId] as const, ([isOpen]) => {
  if (isOpen) {
    activeTab.value = 'recon'
    memberPage.value = 1
    pickedEmpId.value = ''
    joinDate.value = ''
    void reload()
  }
})

const task = computed(() => detail.value?.task ?? null)
const running = computed(() => task.value?.status === OP_TASK_STATES.running)
const canManage = computed(() => detail.value?.canManageTask ?? false)
const canOperate = computed(() => detail.value?.canOperateTask ?? false)

const memberCols = computed<OaCol<OpTaskMember>[]>(() => [
  { key: 'empName', title: '员工', strong: true },
  { key: 'empNo', title: '工号', width: 'w-[100px]', tdClass: 'font-mono text-[12px] text-ink-2', text: (m) => m.empNo || '—' },
  { key: 'deptName', title: '所属部门 / 基地', text: (m) => `${m.deptName || '—'} / ${m.ownBaseName || '总部或未启用基地'}` },
  { key: 'joinDate', title: '加入日', width: 'w-[110px]', tdClass: 'tabular-nums text-ink-2' },
  { key: 'quitDate', title: '退出日', width: 'w-[110px]', tdClass: 'tabular-nums text-ink-2', text: (m) => m.quitDate || '—' },
  {
    key: 'active',
    title: '状态',
    width: 'w-[160px]',
    type: 'badge',
    text: (m) => (m.active ? '在册' : '已退出（保留历史日报）'),
    tone: (m) => (m.active ? 'up' : 'mute'),
  },
  {
    key: 'op',
    title: '操作',
    width: 'w-[86px]',
    type: 'actions',
    acts: (m) => (canOperate.value && running.value && m.active
      ? ([{ k: 'quit', t: '退出', icon: 'userMinus' }] as OaRowAct[])
      : []),
  },
])

const snapshotCols: OaCol<OpSettleDailySnapshot>[] = [
  { key: 'empName', title: '员工', strong: true },
  { key: 'reportDate', title: '日期', width: 'w-[130px]', tdClass: 'tabular-nums text-ink-2' },
  { key: 'qty', title: '原始产量快照', num: true, width: 'w-[140px]', strong: true },
]

// ──── 成员加退（含总部/他基地临时支援警示） ────
const memberCandidateOpts = computed(() => {
  const activeIds = new Set((detail.value?.members ?? []).filter((m) => m.active).map((m) => m.empId))
  return [
    { v: '', t: '选择员工加入任务…' },
    ...employees.value
      .filter((e) => !activeIds.has(e.empId))
      .map((e) => ({
        v: e.empId,
        t: e.externalSupport
          ? `${e.empName}${e.deptName ? `（${e.deptName}）` : ''} [外部支援]`
          : `${e.empName}${e.deptName ? `（${e.deptName}）` : ''}`,
      })),
  ]
})

const selectedCandidate = computed(() =>
  employees.value.find((e) => e.empId === pickedEmpId.value) ?? null,
)

async function addMember(): Promise<void> {
  if (memberBusy.value || !pickedEmpId.value) return
  memberBusy.value = true
  try {
    const res = await saveOperatingTaskMember(props.taskId, pickedEmpId.value, 1, joinDate.value)
    toast(res.externalSupport ? `成员已加入（${res.supportWarning}）` : '成员已加入', 'ok')
    pickedEmpId.value = ''
    joinDate.value = ''
    await reload()
    emit('changed')
  } catch (e) {
    toast(e instanceof Error && e.message ? e.message : '加入成员失败', 'err')
  }
  memberBusy.value = false
}

const quitTarget = shallowRef<OpTaskMember | null>(null)
const quitBusy = shallowRef(false)

function onMemberAct(row: OpTaskMember): void {
  quitTarget.value = row
}

async function confirmQuit(): Promise<void> {
  if (!quitTarget.value || quitBusy.value) return
  quitBusy.value = true
  const empId = quitTarget.value.empId
  if (await submitWithToast(() => saveOperatingTaskMember(props.taskId, empId, 2), '成员已退出')) {
    quitTarget.value = null
    await reload()
    emit('changed')
  }
  quitBusy.value = false
}

// ──── 换负责人 / 结束任务 ────
const leaderOpen = shallowRef(false)
const newLeaderId = shallowRef('')
const leaderBusy = shallowRef(false)
const leaderOpts = computed(() => [
  { v: '', t: '选择新负责人…' },
  ...employees.value.map((e) => ({ v: e.empId, t: e.empName })),
])

async function doReassignLeader(): Promise<void> {
  if (leaderBusy.value || !newLeaderId.value) return
  leaderBusy.value = true
  if (await submitWithToast(() => reassignOperatingTaskLeader(props.taskId, newLeaderId.value), '任务负责人已更换')) {
    leaderOpen.value = false
    await reload()
    emit('changed')
  }
  leaderBusy.value = false
}

const closeTargetStatus = shallowRef<2 | 3 | null>(null)
const closeBusy = shallowRef(false)

async function doClose(): Promise<void> {
  if (!closeTargetStatus.value || closeBusy.value) return
  closeBusy.value = true
  const st = closeTargetStatus.value
  if (await submitWithToast(() => closeOperatingTask(props.taskId, st), st === 2 ? '任务已完成' : '任务已终止')) {
    closeTargetStatus.value = null
    await reload()
    emit('changed')
  }
  closeBusy.value = false
}

// ──── 历史版本 tab 内快速解锁 ────
const unlockTargetYm = shallowRef('')
const unlockReason = shallowRef('')
const unlockBusy = shallowRef(false)

async function doUnlockVersion(): Promise<void> {
  if (!unlockTargetYm.value || unlockBusy.value) return
  unlockBusy.value = true
  const targetYm = unlockTargetYm.value
  if (await submitWithToast(
    () => unlockOperatingTask(props.taskId, targetYm, unlockReason.value),
    `${targetYm} 已解锁`,
  )) {
    unlockTargetYm.value = ''
    unlockReason.value = ''
    await reload()
    emit('changed')
  }
  unlockBusy.value = false
}

const expandedVersionId = shallowRef('')
function toggleVersion(v: OpSettleVersion): void {
  expandedVersionId.value = expandedVersionId.value === v.id ? '' : v.id
}

async function onChildChanged(): Promise<void> {
  await reload()
  emit('changed')
}
</script>

<template>
  <Drawer
    :open="open"
    size="xl"
    :title="task?.title ?? '基地经营任务详情'"
    :dirty="memberDirty"
    @close="open = false"
  >
    <template #subtitle>
      <div
        v-if="task"
        class="flex items-center gap-2 overflow-x-auto whitespace-nowrap text-[12px] text-ink-2"
      >
        <span>{{ task.projectName }}（{{ task.projectCode }}）</span>
        <span>·</span>
        <span>{{ task.baseName }}</span>
        <span>·</span>
        <span>{{ task.comboText || '—' }}</span>
        <span
          class="badge"
          :class="task.calcPerf ? 'up' : 'mute'"
        >{{ task.calcPerfText }}</span>
        <span
          class="badge"
          :class="opTaskStatusBadge(task.status)"
        >{{ task.statusText }}</span>
        <span>· 负责人：{{ task.leaderName || '未指定' }}</span>
      </div>
    </template>

    <div
      v-if="loading && !detail"
      class="py-12 text-center text-[13px] text-ink-3"
    >
      任务详情加载中…
    </div>

    <Banner
      v-else-if="loadErr"
      tone="down"
      :text="loadErr"
    />

    <div
      v-else-if="detail && task"
      class="flex h-full min-h-[520px] flex-col gap-3"
    >
      <!-- 单行页签与管理动作栏 -->
      <div class="flex flex-wrap items-center justify-between gap-2">
        <Tabs
          v-model="tabIdx"
          :tabs="tabLabels"
        />

        <div
          v-if="canManage && running"
          class="flex flex-wrap items-center gap-2"
        >
          <button
            type="button"
            class="btn ghost sm"
            @click="newLeaderId = task.leaderEmpId || ''; leaderOpen = true"
          >
            <UserCheck class="h-3.5 w-3.5" />换负责人
          </button>
          <button
            type="button"
            class="btn ghost sm"
            @click="closeTargetStatus = 2"
          >
            <Flag class="h-3.5 w-3.5" />标为已完成
          </button>
          <button
            type="button"
            class="btn danger sm"
            @click="closeTargetStatus = 3"
          >
            终止任务
          </button>
        </div>
      </div>

      <!-- 1. 考勤日报核对与量结 -->
      <BaseOperatingTaskReconTab
        v-if="activeTab === 'recon'"
        :task-id="taskId"
        @changed="onChildChanged"
      />

      <!-- 2. 成员与临时支援 -->
      <div
        v-else-if="activeTab === 'members'"
        class="flex min-h-0 flex-1 flex-col gap-3"
      >
        <OaModalCard v-if="canOperate && running">
          <div class="space-y-2">
            <div class="flex flex-wrap items-center gap-2">
              <OaSelect
                v-model="pickedEmpId"
                class="min-w-[260px] flex-1"
                size="md"
                :options="memberCandidateOpts"
              />
              <OaDateField
                v-model="joinDate"
                class="h-9 w-[150px] text-[12.5px]"
              />
              <button
                class="btn primary"
                :disabled="!pickedEmpId || memberBusy"
                @click="addMember"
              >
                <UserPlus class="h-4 w-4" /> 添加成员
              </button>
            </div>
            <Banner
              v-if="selectedCandidate?.externalSupport"
              tone="warn"
              :text="`${selectedCandidate.empName} 属于${selectedCandidate.ownBaseName || '总部/其他组织'}：${selectedCandidate.supportWarning}`"
            />
          </div>
        </OaModalCard>

        <ListPane
          v-model:page="memberPage"
          v-model:page-size="memberPageSize"
          :header-filter="false"
          :cols="memberCols"
          :rows="detail.members"
          :row-key="(m: OpTaskMember) => m.id"
          empty-text="暂无任务成员（支持添加总部或他基地员工临时支援）"
          @act="onMemberAct"
        >
          <template #cell-empName="{ row: m }">
            <span class="font-semibold text-ink">{{ m.empName }}</span>
            <span
              v-if="m.externalSupport"
              v-oa-tip="m.supportWarning"
              class="ml-1 inline-block rounded bg-warn-soft px-1.5 py-0.5 text-[11.5px] font-medium text-warn"
            >
              {{ m.supportWarning }}
            </span>
          </template>
        </ListPane>
      </div>

      <!-- 3. 历次量结版本与逐人逐日原始产量快照 -->
      <div
        v-else
        class="min-h-0 flex-1 space-y-3"
      >
        <div
          v-if="!detail.settles.length"
          class="rounded-[10px] border border-line-2 bg-bg py-10 text-center text-[13px] text-ink-3"
        >
          暂无量结记录；各月可独立量结与随时解锁重结，零产量任务免量结默认按 0 计
        </div>

        <section
          v-for="sv in detail.settles"
          :key="sv.id"
          class="rounded-[10px] border border-line-2 bg-bg"
        >
          <div class="flex flex-wrap items-center justify-between gap-2 border-b border-line px-4 py-2.5">
            <div class="flex items-center gap-2 text-[13px]">
              <span class="font-semibold text-ink">{{ sv.ym }} · 第 {{ sv.versionNo }} 版</span>
              <span
                class="badge"
                :class="sv.status === 'ACTIVE' ? 'up' : 'mute'"
              >{{ sv.statusText }}</span>
              <span class="text-[12px] text-ink-3">
                {{ sv.settledName }} 量结于 {{ sv.settledAt }}
              </span>
            </div>
            <div class="flex items-center gap-2 text-[12.5px]">
              <span class="font-semibold text-ink">原始产量合计 {{ sv.totalQty }}</span>
              <button
                class="btn xs"
                @click="toggleVersion(sv)"
              >
                {{ expandedVersionId === sv.id ? '收起逐日快照' : `查看逐日快照 (${sv.dailies.length})` }}
              </button>
              <button
                v-if="sv.status === 'ACTIVE' && canOperate"
                class="btn xs"
                @click="unlockReason = ''; unlockTargetYm = sv.ym"
              >
                <Unlock class="h-3 w-3" /> 解锁
              </button>
            </div>
          </div>

          <div
            v-if="sv.status === 'UNLOCKED'"
            class="bg-panel-2 px-4 py-1.5 text-[12px] text-ink-3"
          >
            已由 {{ sv.unlockedName }} 于 {{ sv.unlockedAt }} 解锁{{ sv.unlockReason ? `（原因：${sv.unlockReason}）` : '' }}
          </div>

          <div class="px-4 py-2">
            <div class="flex flex-wrap gap-3 text-[12.5px]">
              <span
                v-for="et in sv.empTotals"
                :key="et.empId"
                class="rounded bg-panel-2 px-2 py-0.5 text-ink-2"
              >
                {{ et.empName }}：<strong class="text-ink">{{ et.totalQty }}</strong>
              </span>
            </div>

            <div
              v-if="expandedVersionId === sv.id"
              class="mt-3"
            >
              <OaTable
                :cols="snapshotCols"
                :rows="sv.dailies"
                :page="1"
                :page-size="Math.max(1, sv.dailies.length)"
                :row-key="(d: OpSettleDailySnapshot) => `${d.empId}-${d.reportDate}`"
                empty-text="该版本暂无日报快照"
              />
            </div>
          </div>
        </section>
      </div>
    </div>

    <!-- 退出确认 -->
    <ConfirmBox
      v-if="quitTarget"
      :title="`将「${quitTarget.empName}」退出本任务？`"
      ok-text="确认退出"
      consequence="退出后其历史日报产量将完整保留，不再对今日之后产生新填报资格；如有需要可重新加入。"
      :busy="quitBusy"
      @close="quitTarget = null"
      @ok="confirmQuit"
    />

    <!-- 换负责人确认 -->
    <ConfirmBox
      v-if="leaderOpen"
      title="更换任务负责人"
      ok-text="确认更换"
      ok-variant="primary"
      :busy="leaderBusy"
      @close="leaderOpen = false"
      @ok="doReassignLeader"
    >
      <div class="mt-3">
        <OaSelect
          v-model="newLeaderId"
          class="w-full"
          size="md"
          :options="leaderOpts"
        />
      </div>
    </ConfirmBox>

    <!-- 完成/终止确认 -->
    <ConfirmBox
      v-if="closeTargetStatus"
      :title="closeTargetStatus === 2 ? '标记任务为已完成？' : '确认终止该任务？'"
      :ok-text="closeTargetStatus === 2 ? '标记完成' : '确认终止'"
      :ok-variant="closeTargetStatus === 2 ? 'primary' : 'danger'"
      consequence="任务结束后不可再新填日报；已有日报与各月量结快照仍可查阅、解锁或重结。"
      :busy="closeBusy"
      @close="closeTargetStatus = null"
      @ok="doClose"
    />

    <!-- 历史版本 tab 内解锁确认 -->
    <ConfirmBox
      v-if="unlockTargetYm"
      :title="`解锁 ${unlockTargetYm} 量结？`"
      ok-text="确认解锁"
      ok-variant="danger"
      consequence="解锁后可修改该月日报并重结生成新版本，历史版本与快照保留不删。"
      :busy="unlockBusy"
      @close="unlockTargetYm = ''"
      @ok="doUnlockVersion"
    >
      <div class="mt-3">
        <input
          v-model="unlockReason"
          class="inp h-8 w-full text-[12.5px]"
          placeholder="解锁原因（选填）"
        >
      </div>
    </ConfirmBox>
  </Drawer>
</template>
