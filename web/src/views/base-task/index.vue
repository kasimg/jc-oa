<script setup lang="ts">
// 基地任务详情 /base-task/:id — 概览(基础信息 KvGrid + 量结留痕) / 成员 / 日报 / 月度量结 四页签。
// 刀3切片4: ToolRow 动作迁页头 (刷新/换负责人/完成终止住默认槽, 填写日报住 #tab-actions 经面板
// fill 把手), 概览签留痕表 ListPane 化 (表格卡无卡头, 口径说明并进空态词面)。
// 基地优化 A: 原元信息卡带搬进概览签, 与基地详情同构 (lg:grid-cols-3: 左 KvGrid 基础信息 +
// 量结留痕表, 右量结概要); 保底量后设钮落基础信息卡头。
// 职责分界 (任务计划 D9): 项目侧 (act:basetask.manage) 管 完成/终止/换负责人;
// 任务负责人 (act:basetask.member) 管 成员/量结/代改日报; 日报自填 = 在册成员当事人闸。
// 写反馈全走 submitWithToast; 域读面四支端点各自拉取 (本页非台账页, 局部状态)。
import { computed, reactive, ref, shallowRef, watch } from 'vue'
import { useRoute } from 'vue-router'
import { CalendarDays, Check, FileSpreadsheet, LayoutDashboard, NotebookPen, Plus, RefreshCw, Save, Users, X } from 'lucide-vue-next'
import PageHeader from '@/components/PageHeader.vue'
import OptionalPageTabs from '@/components/OptionalPageTabs.vue'
import { useDetailHeader, useDetailRail, type DetailHeaderBadge } from '@/components/detailRailBridge'
import { useTopbarActions, type TopbarActionItem } from '@/components/topbarActionsBridge'
import ListPane from '@/components/ListPane.vue'
import Drawer from '@/components/Drawer.vue'
import DataLoadBanner from '@/components/DataLoadBanner.vue'
import KvGrid from '@/components/KvGrid.vue'
import type { KvRow } from '@/components/KvGrid.vue'
import OaFormField from '@/components/OaFormField.vue'
import OaModalCard from '@/components/OaModalCard.vue'
import OaSelect from '@/components/OaSelect.vue'
import type { OaCol } from '@/components/OaTable.vue'
import { useFormDirty } from '@/composables/useFormDirty'
import { useKeepAliveRefresh } from '@/composables/useKeepAliveRefresh'
import BaseMembersPanel from './BaseMembersPanel.vue'
import type { BaseMembersHandle } from './BaseMembersPanel.vue'
import BaseDailiesPanel from './BaseDailiesPanel.vue'
import type { BaseDailiesHandle } from './BaseDailiesPanel.vue'
import BaseSettlesPanel from './BaseSettlesPanel.vue'
import { submitWithToast } from '@/stores/toast'
import { useAuthStore } from '@/stores/auth'
import {
  BASE_TASK_STATES, baseTaskStatusBadge, closeBaseTask, fetchBaseTaskDetail, reassignBaseTaskLeader,
  saveBaseTaskFloorQty,
  type BaseSettleLogRow, type BaseTaskDetail,
} from '@/data/base'
import { ATT_EMPLOYEES, ensureAttendanceBoot } from '@/data/attendance'
import { PT } from '@/permPoints'

const route = useRoute()
const auth = useAuthStore()
const taskId = String(route.params.id ?? '')
const busy = shallowRef(false)
const failed = shallowRef(false)

/** 按进入来源解析返回路径（白名单校验，防止开放跳转） */
const backTo = computed(() => {
  const from = String(route.query.from ?? '')
  const projectCode = String(route.query.projectCode ?? '').trim()
  const baseId = String(route.query.baseId ?? '').trim()
  if (from === 'project' && projectCode) return `/project/${encodeURIComponent(projectCode)}`
  if (from === 'base' && baseId) return `/bases/${encodeURIComponent(baseId)}`
  return '/bases'
})

const TABS = [
  { key: 'overview', label: '概览' },
  { key: 'members', label: '成员' },
  { key: 'dailies', label: '日报' },
  { key: 'settles', label: '月度量结' },
] as const
type BaseTaskTabKey = (typeof TABS)[number]['key']
const tab = shallowRef<BaseTaskTabKey>('overview')

const detail = shallowRef<BaseTaskDetail | null>(null)
const loading = shallowRef(false)

async function reload(): Promise<void> {
  if (loading.value) return
  loading.value = true
  try {
    detail.value = await fetchBaseTaskDetail(taskId)
    failed.value = detail.value == null
  } catch {
    failed.value = true
  }
  loading.value = false
}

// 露面重拉 (KeepAlive 缓存页签; 四页签各自内部再拉, 概览随 reload)
useKeepAliveRefresh(() => void reload())

function switchTab(next: BaseTaskTabKey): void {
  if (tab.value === next) return
  tab.value = next
}

const task = computed(() => detail.value?.task ?? null)
const running = computed(() => task.value?.status === BASE_TASK_STATES.running)
const canManage = computed(() => auth.hasPoint(PT['basetask.manage']))
const canMember = computed(() => auth.hasPoint(PT['basetask.member']))

/** 日报签面板把手 (刀3切片4): 「填写日报」钮住本页页头 #tab-actions, 直调面板内 openEdit 不经 emit */
const dailiesRef = shallowRef<BaseDailiesHandle | null>(null)
/** 成员签面板把手 (刀3切片4 补): 「绑定成员」钮同规上提, 直调面板内开抽屉不经 emit */
const membersRef = shallowRef<BaseMembersHandle | null>(null)

/** 概览基础信息 (原元信息卡带; 保底量空 = 无保底全量计件) */
const baseKv = computed<KvRow[]>(() => {
  const t = task.value
  if (!t) return []
  return [
    { k: '项目', v: t.projectName },
    { k: '基地', v: t.baseName },
    { k: '负责人', v: t.leaderName || '—' },
    { k: '计价组合', v: t.comboText || '—' },
    { k: '预估量', v: `${t.estQty || '—'}${t.estQty ? '（仅参考）' : ''}` },
    { k: '单日每人保底量', v: t.floorQty === '0' || !t.floorQty ? '无保底' : t.floorQty },
    { k: '备注', v: t.remark || '—', wide: true },
  ]
})

// ──── 完成/终止 (项目侧) ────
const closeOpen = shallowRef(false)
const closeStatus = ref<number>(BASE_TASK_STATES.done)
const { isDirty: closeDirty } = useFormDirty(() => ({ status: closeStatus.value }), closeOpen)
// 结束方式下拉 (OaSelect 换装): 终态值域是数字 code, 桥接 = String 入 / Number 出
const closeStatusOpts = [
  { v: String(BASE_TASK_STATES.done), t: '已完成 (正常交付收尾)' },
  { v: String(BASE_TASK_STATES.terminated), t: '已终止 (中途作废)' },
]
function onCloseStatus(v: string): void { closeStatus.value = Number(v) }

watch(closeOpen, (v) => {
  if (v) closeStatus.value = BASE_TASK_STATES.done
})

async function doClose(): Promise<void> {
  const label = closeStatus.value === BASE_TASK_STATES.done ? '任务已标完成' : '任务已终止'
  if (await submitWithToast(
    () => closeBaseTask(taskId, closeStatus.value),
    label,
  )) {
    closeOpen.value = false
    await reload()
  }
}

// ──── 换负责人 (项目侧; 候选 = 在册员工下拉, 与下发表单同控件) ────
const leaderOpen = shallowRef(false)
const leaderForm = reactive({ empId: '' })
const leaderSubmitting = shallowRef(false)
const { isDirty: leaderDirty } = useFormDirty(leaderForm, leaderOpen)

const leaderOpts = computed(() => [
  { v: '', t: '请选择新负责人…' },
  ...ATT_EMPLOYEES.map((e) => ({ v: e.id, t: e.name })),
])

function openLeader(): void {
  leaderForm.empId = ''
  void ensureAttendanceBoot().catch(() => {}) // 员工候选台账打开即拉 (D4②)
  leaderOpen.value = true
}

async function doLeader(): Promise<void> {
  if (leaderSubmitting.value) return
  leaderSubmitting.value = true
  if (await submitWithToast(
    () => reassignBaseTaskLeader(taskId, leaderForm.empId),
    '任务负责人已更换',
  )) {
    leaderOpen.value = false
    await reload()
  }
  leaderSubmitting.value = false
}

// ──── 保底量后设 (V238 定案 20②: 负责人在任务详情后设, 点结前随时可改; 0 = 无保底全量计件;
//      当月已点结后端拒 BASE-1040 原句上屏) ────
const floorOpen = shallowRef(false)
const floorBusy = shallowRef(false)
const floorForm = reactive({ qty: '' })
const { isDirty: floorDirty } = useFormDirty(floorForm, floorOpen)

function openFloor(): void {
  floorForm.qty = task.value?.floorQty ?? '0'
  floorOpen.value = true
}

async function doFloor(): Promise<void> {
  if (floorBusy.value) return
  floorBusy.value = true
  if (await submitWithToast(
    () => saveBaseTaskFloorQty(taskId, Number(floorForm.qty || 0)),
    '保底量已保存',
  )) {
    floorOpen.value = false
    await reload()
  }
  floorBusy.value = false
}

// ──── 量结留痕表 (OaTable 刀3批1: 详情子表无分页迁后带统一分页) ────
const logPage = shallowRef(1)
const logPageSize = shallowRef(20)

function logText(l: BaseSettleLogRow): string {
  return l.rows.map((r) => `${r.empName} 超量 ${r.overQty}`).join('；')
}

const logCols: OaCol<BaseSettleLogRow>[] = [
  { key: 'settledAt', title: '点结时间', width: 'w-[140px]', filterType: 'date', filterValue: (l) => l.settledAt || '', tdClass: 'whitespace-nowrap text-ink-2' },
  { key: 'operatorName', title: '点结人', width: 'w-[140px]', filterType: 'enum', filterValue: (l) => l.operatorName || '', tdClass: 'text-ink-2', text: (l) => l.operatorName || '—' },
  { key: 'rows', title: '结的内容 (人 × 当月超量值)', filterType: 'text', filterValue: logText, tdClass: 'max-w-[520px] break-all text-[12.5px] text-ink-2', text: logText },
]

useDetailHeader(computed(() => {
  const t = task.value
  const badges: DetailHeaderBadge[] = t
    ? [{ label: t.statusText, tone: baseTaskStatusBadge(t.status) }]
    : []
  return {
    title: t?.title ?? '基地任务详情',
    backTo: backTo.value,
    badges,
  }
}))

const hasDetailRail = useDetailRail(computed(() => ({
  items: [
    { name: 'base-task:overview', title: '概览', shortLabel: '概览', icon: LayoutDashboard },
    { name: 'base-task:members', title: '成员', shortLabel: '成员', icon: Users },
    { name: 'base-task:dailies', title: '日报', shortLabel: '日报', icon: NotebookPen },
    { name: 'base-task:settles', title: '月度量结', shortLabel: '量结', icon: FileSpreadsheet },
  ],
  activeKey: tab.value,
  onSelect: (k: string) => {
    const matched = TABS.find((t) => t.key === k)
    if (matched) switchTab(matched.key)
  },
})))

useTopbarActions(computed<TopbarActionItem[]>(() => {
  const items: TopbarActionItem[] = []
  if (tab.value === 'dailies' && running.value) {
    items.push({
      id: 'base-task-fill-daily',
      label: '填写日报',
      icon: Plus,
      primary: true,
      onClick: () => dailiesRef.value?.fill(),
    })
  }
  if (tab.value === 'members' && canMember.value && running.value) {
    items.push({
      id: 'base-task-bind-member',
      label: '绑定成员',
      icon: Plus,
      primary: true,
      onClick: () => membersRef.value?.bind(),
    })
  }
  items.push({
    id: 'base-task-refresh',
    label: '刷新',
    icon: RefreshCw,
    disabled: loading.value,
    loading: loading.value,
    onClick: () => { void reload() },
  })
  if (canManage.value && running.value && task.value) {
    items.push({
      id: 'base-task-leader',
      label: '换负责人',
      icon: Users,
      onClick: openLeader,
    })
    items.push({
      id: 'base-task-close',
      label: '完成任务 / 终止',
      icon: CalendarDays,
      primary: !(tab.value === 'dailies' || tab.value === 'members'),
      onClick: () => { closeOpen.value = true },
    })
  }
  return items
}))
</script>

<template>
  <div class="page-bounded">
    <PageHeader
      v-if="!hasDetailRail"
      :title="task?.title ?? '基地任务详情'"
      :back="backTo"
    >
      <!-- 签级动作: 日报签「填写日报」/成员签「绑定成员」走面板把手 (照刀2c ProjDailyTab 先例) -->
      <template #tab-actions>
        <button
          v-if="tab === 'dailies' && running"
          class="btn primary"
          @click="dailiesRef?.fill()"
        >
          <Plus class="h-4 w-4" />填写日报
        </button>
        <button
          v-if="tab === 'members' && canMember && running"
          class="btn primary"
          @click="membersRef?.bind()"
        >
          <Plus class="h-4 w-4" />绑定成员
        </button>
      </template>
      <!-- 页面级动作钉页头默认槽最右 (刀3切片4: ToolRow 退役, 显隐条件/词面/禁用语义原样) -->
      <button
        class="btn"
        :disabled="loading"
        @click="reload"
      >
        <RefreshCw class="h-4 w-4" />刷新
      </button>
      <template v-if="canManage && running && task">
        <button
          class="btn"
          @click="openLeader"
        >
          <Users class="h-4 w-4" />换负责人
        </button>
        <button
          class="btn primary"
          @click="closeOpen = true"
        >
          <CalendarDays class="h-4 w-4" />完成任务 / 终止
        </button>
      </template>
    </PageHeader>

    <DataLoadBanner
      tag="baseTask"
      :retry="reload"
    />

    <OptionalPageTabs
      :enabled="!hasDetailRail"
      wrapper-class="flex min-h-0 flex-1 flex-col gap-4"
      :tabs="TABS"
      :active="tab"
      bounded
      @select="switchTab"
    >
      <div
        v-if="tab === 'overview'"
        class="grid grid-cols-1 items-start gap-4 lg:grid-cols-3"
      >
        <div class="space-y-4 lg:col-span-2">
          <div class="card card-pad flex min-h-0 flex-col">
            <div class="mb-3 flex items-center justify-between">
              <div class="text-[13.5px] font-bold text-ink">
                基础信息
              </div>
              <button
                v-if="canMember && running && task"
                class="btn sm"
                @click="openFloor"
              >
                设置保底量
              </button>
            </div>
            <KvGrid
              v-if="task"
              :rows="baseKv"
            />
          </div>

          <!-- 量结留痕 (表格卡无卡头, 列头自明; 原卡头口径说明并进空态词面) -->
          <ListPane
            v-model:page="logPage"
            v-model:page-size="logPageSize"
            header-filter
            :cols="logCols"
            :rows="detail?.settleLogs ?? []"
            :row-key="(l: BaseSettleLogRow) => l.id"
            empty-text="还没有点结记录; 每次点结/重结一行快照, 重结不覆盖"
          >
            <template #empty>
              <span v-if="detail && !detail.settleLogs.length">还没有点结记录; 每次点结/重结一行快照, 重结不覆盖</span>
            </template>
          </ListPane>
        </div>

        <!-- 右栏: 量结概要 (各月合计超量值) -->
        <div class="space-y-4">
          <div class="card card-pad flex min-h-0 flex-col">
            <div class="mb-3 text-[13.5px] font-bold text-ink">
              量结概要
            </div>
            <div class="space-y-2.5 text-[13px]">
              <div class="flex items-center justify-between">
                <span class="text-ink-3">已点结月数</span>
                <span class="font-semibold text-ink">{{ detail?.settles.length ?? 0 }}</span>
              </div>
              <div class="flex items-center justify-between">
                <span class="text-ink-3">留痕条数</span>
                <span class="font-semibold text-ink">{{ detail?.settleLogs.length ?? 0 }}</span>
              </div>
              <div class="flex items-center justify-between border-t border-line pt-2.5">
                <span class="text-ink-3">在册成员</span>
                <span class="font-semibold text-ink">{{ task?.memberCount ?? 0 }}</span>
              </div>
            </div>
          </div>
        </div>
      </div>

      <BaseMembersPanel
        v-else-if="tab === 'members'"
        ref="membersRef"
        :task-id="taskId"
        :detail="detail"
        :can-member="canMember"
        :running="running"
        @changed="reload"
      />

      <BaseDailiesPanel
        v-else-if="tab === 'dailies'"
        ref="dailiesRef"
        :task-id="taskId"
        :detail="detail"
        :can-member="canMember"
        :running="running"
        @changed="reload"
      />

      <BaseSettlesPanel
        v-else-if="tab === 'settles'"
        :task-id="taskId"
        :can-member="canMember"
        @changed="reload"
      />
    </OptionalPageTabs>

    <!-- 完成/终止确认 (项目侧; 终态停填日报) -->
    <Drawer
      :open="closeOpen"
      size="sm"
      title="结束基地任务"
      :dirty="closeDirty"
      :busy="busy"
      @close="closeOpen = false"
    >
      <template #subtitle>
        终态后停填日报; 已产生的量与量结照算入账
      </template>
      <OaModalCard>
        <OaFormField
          label="结束方式"
          required
        >
          <OaSelect
            class="w-full"
            size="md"
            :options="closeStatusOpts"
            :model-value="String(closeStatus)"
            @update:model-value="onCloseStatus"
          />
        </OaFormField>
      </OaModalCard>
      <template #footer>
        <div class="flex justify-end gap-2">
          <button
            class="btn"
            @click="closeOpen = false"
          >
            <X class="mr-1 h-3.5 w-3.5" />取消
          </button>
          <button
            class="btn primary"
            :disabled="busy"
            @click="doClose"
          >
            <Check class="mr-1 h-3.5 w-3.5" />{{ busy ? '处理中…' : '确认结束' }}
          </button>
        </div>
      </template>
    </Drawer>

    <!-- 换负责人 (项目侧; 负责人只管基地侧业务) -->
    <Drawer
      :open="leaderOpen"
      size="sm"
      title="更换任务负责人"
      :dirty="leaderDirty"
      :busy="leaderSubmitting"
      @close="leaderOpen = false"
    >
      <template #subtitle>
        负责人负责绑定成员、代改日报与月度量结
      </template>
      <OaModalCard>
        <OaFormField
          label="新负责人"
          required
        >
          <OaSelect
            v-model="leaderForm.empId"
            class="w-full"
            size="md"
            :options="leaderOpts"
          />
        </OaFormField>
      </OaModalCard>
      <template #footer>
        <div class="flex justify-end gap-2">
          <button
            class="btn"
            @click="leaderOpen = false"
          >
            <X class="mr-1 h-3.5 w-3.5" />取消
          </button>
          <button
            class="btn primary"
            :disabled="leaderSubmitting || !leaderForm.empId"
            @click="doLeader"
          >
            <Save class="mr-1 h-3.5 w-3.5" />{{ leaderSubmitting ? '保存中…' : '保存' }}
          </button>
        </div>
      </template>
    </Drawer>

    <!-- 保底量后设 (负责人侧; 超量永远按点结时刻保底现算冻结) -->
    <Drawer
      :open="floorOpen"
      size="sm"
      title="设置保底量"
      :dirty="floorDirty"
      :busy="floorBusy"
      @close="floorOpen = false"
    >
      <template #subtitle>
        单日每人保底量, 点结前随时可改; 0 = 无保底全量计件 (当月已点结后端会拒)
      </template>
      <OaModalCard>
        <OaFormField
          label="单日每人保底量"
          required
        >
          <input
            v-model="floorForm.qty"
            type="number"
            min="0"
            class="inp h-9 w-full text-[13px]"
          >
        </OaFormField>
      </OaModalCard>
      <template #footer>
        <div class="flex justify-end gap-2">
          <button
            class="btn"
            @click="floorOpen = false"
          >
            <X class="mr-1 h-3.5 w-3.5" />取消
          </button>
          <button
            class="btn primary"
            :disabled="floorBusy"
            @click="doFloor"
          >
            <Save class="mr-1 h-3.5 w-3.5" />{{ floorBusy ? '保存中…' : '保存' }}
          </button>
        </div>
      </template>
    </Drawer>
  </div>
</template>
