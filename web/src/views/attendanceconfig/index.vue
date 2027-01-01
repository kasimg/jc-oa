<script setup lang="ts">
// 考勤管理 /attendanceconfig — 配置面五页签壳 (契约照 server com.jc.oa.hros.attendance; 排班 V148 刀4)
// 「班次管理」吃 GET /api/attendance/shifts 分页 + save/delete (在用拒删 ATT-1046);
// 「考勤组管理」吃 GET /api/attendance/groups 分页 (V144 新形: 组挂班次) + 成员/特殊日期抽屉;
// 「排班」吃 /schedules + /schedule/set + /schedule-plans (仅排班班制组, 组闸 ATT-1077);
// 「打卡方式」两段台账吃 /card-points|/card-wifis + save/delete;
// 「节假日」按年台账吃 /holidays?year= + save/delete。
// 各页签拆在 Tab 子组件 (照 recruitment 先例), 壳只管页签与换水; 写反馈统一 submitWithToast。
import { computed, onMounted, ref, shallowRef } from 'vue'
import { Plus } from 'lucide-vue-next'
import PageHeader from '@/components/PageHeader.vue'
import { useTopbarActions, type TopbarActionItem } from '@/components/topbarActionsBridge'
import { useFilterRail, type FilterRailConfig } from '@/components/filterRailBridge'
import DataLoadBanner from '@/components/DataLoadBanner.vue'
import ShiftTab from './ShiftTab.vue'
import GroupTab from './GroupTab.vue'
import ScheduleTab from './ScheduleTab.vue'
import CardTab from './CardTab.vue'
import HolidayTab from './HolidayTab.vue'
import { useKeepAliveRefresh } from '@/composables/useKeepAliveRefresh'
import { ensureAttendanceConfigBoot } from '@/data/attendanceconfig'

const TABS = [
  { key: 'shift', label: '班次管理' },
  { key: 'group', label: '考勤组管理' },
  { key: 'schedule', label: '排班' },
  { key: 'card', label: '打卡方式' },
  { key: 'holiday', label: '节假日' },
] as const
type TabKey = typeof TABS[number]['key']
const tab = ref<TabKey>('shift')

onMounted(() => {
  void ensureAttendanceConfigBoot()
})

/** 页签面板重挂键: 露面刷新时翻一位, 活动签面板随 :key 重挂 → onMounted 现拉 (考勤月报 epoch 同款) */
const panelEpoch = ref(0)

/** 各签面板把手 (卡内钮行退役): 「新建X」钮住顶栏动作, 直调面板开窗 (照 recruitment 池签先例) */
interface ShiftHandle { openCreate(): void }
interface GroupHandle { openCreate(): void }
interface ScheduleHandle { openCreatePlan(): void; canCreatePlan: boolean; openImport(): void; canImport: boolean }
interface CardHandle { openPointCreate(): void; openWifiCreate(): void }
interface HolidayHandle { openCreate(): void }
const shiftTab = shallowRef<ShiftHandle | null>(null)
const groupTab = shallowRef<GroupHandle | null>(null)
const scheduleTab = shallowRef<ScheduleHandle | null>(null)
const cardTab = shallowRef<CardHandle | null>(null)
const holidayTab = shallowRef<HolidayHandle | null>(null)

// KeepAlive 露面真重拉 (进页即拉治理刀 2026-11-11): 首挂数据拉取走 onMounted + 子面板自身
// onMounted 原路, 这里跳过首挂 (防 epoch 首挂双拉); 再露面翻 epoch 重挂活动签面板 → 子面板
// 现拉最新 (五签数据各归各的 Tab 子组件, 壳只管换水与重挂, 照 recruitment 面板签口径)
let cfgSeen = false
useKeepAliveRefresh(() => {
  if (!cfgSeen) {
    cfgSeen = true
    return
  }
  void ensureAttendanceConfigBoot()
  panelEpoch.value++
})

function switchTab(next: TabKey): void {
  tab.value = next
}

useTopbarActions(computed<TopbarActionItem[]>(() => {
  if (tab.value === 'shift') {
    return [{ id: 'create-shift', label: '新建班次', icon: Plus, primary: true, onClick: () => shiftTab.value?.openCreate() }]
  }
  if (tab.value === 'group') {
    return [{ id: 'create-group', label: '新建考勤组', icon: Plus, primary: true, onClick: () => groupTab.value?.openCreate() }]
  }
  if (tab.value === 'schedule') {
    return [
      {
        id: 'import-schedule',
        label: '导入',
        disabled: !scheduleTab.value?.canImport,
        onClick: () => scheduleTab.value?.openImport(),
      },
      {
        id: 'create-plan',
        label: '新建计划',
        icon: Plus,
        primary: true,
        disabled: !scheduleTab.value?.canCreatePlan,
        onClick: () => scheduleTab.value?.openCreatePlan(),
      },
    ]
  }
  if (tab.value === 'card') {
    return [
      { id: 'create-point', label: '新建地点', icon: Plus, primary: true, onClick: () => cardTab.value?.openPointCreate() },
      { id: 'create-wifi', label: '新建 WiFi', icon: Plus, primary: true, onClick: () => cardTab.value?.openWifiCreate() },
    ]
  }
  if (tab.value === 'holiday') {
    return [{ id: 'create-holiday', label: '新建节假日', icon: Plus, primary: true, onClick: () => holidayTab.value?.openCreate() }]
  }
  return []
}))

useFilterRail(computed<FilterRailConfig>(() => ({
  scopes: TABS.map((t) => ({ key: t.key, label: t.label })),
  activeScope: tab.value,
  onSelectScope: (key) => { switchTab(key as TabKey) },
  searchEnabled: false,
  cols: [],
})))
</script>

<template>
  <div class="page-bounded">
    <PageHeader title="考勤" />

    <DataLoadBanner
      tag="attendance"
      :retry="ensureAttendanceConfigBoot"
    />

    <ShiftTab
      v-if="tab === 'shift'"
      ref="shiftTab"
      :key="`shift-${panelEpoch}`"
    />
    <GroupTab
      v-else-if="tab === 'group'"
      ref="groupTab"
      :key="`group-${panelEpoch}`"
    />
    <ScheduleTab
      v-else-if="tab === 'schedule'"
      ref="scheduleTab"
      :key="`schedule-${panelEpoch}`"
    />
    <CardTab
      v-else-if="tab === 'card'"
      ref="cardTab"
      :key="`card-${panelEpoch}`"
    />
    <HolidayTab
      v-else-if="tab === 'holiday'"
      ref="holidayTab"
      :key="`holiday-${panelEpoch}`"
    />
  </div>
</template>
