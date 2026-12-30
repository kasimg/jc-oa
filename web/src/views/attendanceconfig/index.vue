<script setup lang="ts">
// 考勤管理 /attendanceconfig — 配置面五页签壳 (契约照 server com.jc.oa.hros.attendance; 排班 V148 刀4)
// 「班次管理」吃 GET /api/attendance/shifts 分页 + save/delete (在用拒删 ATT-1046);
// 「考勤组管理」吃 GET /api/attendance/groups 分页 (V144 新形: 组挂班次) + 成员/特殊日期抽屉;
// 「排班」吃 /schedules + /schedule/set + /schedule-plans (仅排班班制组, 组闸 ATT-1077);
// 「打卡方式」两段台账吃 /card-points|/card-wifis + save/delete;
// 「节假日」按年台账吃 /holidays?year= + save/delete。
// 各页签拆在 Tab 子组件 (照 recruitment 先例), 壳只管页签与换水; 写反馈统一 submitWithToast。
import { onMounted, ref, shallowRef } from 'vue'
import { Plus } from 'lucide-vue-next'
import PageHeader from '@/components/PageHeader.vue'
import PageTabs from '@/components/PageTabs.vue'
import CenterTabs from '@/components/CenterTabs.vue'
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

/** 各签面板把手 (卡内钮行退役): 「新建X」钮住页头 #tab-actions, 直调面板开窗 (照 recruitment 池签先例) */
interface ShiftHandle { openCreate(): void }
interface GroupHandle { openCreate(): void }
interface ScheduleHandle { openCreatePlan(): void; canCreatePlan: boolean }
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
</script>

<template>
  <div class="page-bounded">
    <!-- 中心子页自绘骨架 (两中心退役: TabCenter 对 attendance 退役): 标题 + 中心签 + 签级动作 -->
    <PageHeader title="考勤">
      <template #tab-actions>
        <button
          v-if="tab === 'shift'"
          class="btn primary"
          @click="shiftTab?.openCreate()"
        >
          <Plus class="h-4 w-4" />新建班次
        </button>
        <button
          v-else-if="tab === 'group'"
          class="btn primary"
          @click="groupTab?.openCreate()"
        >
          <Plus class="h-4 w-4" />新建考勤组
        </button>
        <button
          v-else-if="tab === 'schedule'"
          class="btn primary"
          :disabled="!scheduleTab?.canCreatePlan"
          @click="scheduleTab?.openCreatePlan()"
        >
          <Plus class="h-4 w-4" />新建计划
        </button>
        <template v-else-if="tab === 'card'">
          <button
            class="btn primary"
            @click="cardTab?.openPointCreate()"
          >
            <Plus class="h-4 w-4" />新建地点
          </button>
          <button
            class="btn primary"
            @click="cardTab?.openWifiCreate()"
          >
            <Plus class="h-4 w-4" />新建 WiFi
          </button>
        </template>
        <button
          v-else-if="tab === 'holiday'"
          class="btn primary"
          @click="holidayTab?.openCreate()"
        >
          <Plus class="h-4 w-4" />新建节假日
        </button>
      </template>
    </PageHeader>

    <CenterTabs center="attendance" />

    <DataLoadBanner
      tag="attendance"
      :retry="ensureAttendanceConfigBoot"
    />

    <!-- 页签 + 面板槽 (分段签视觉单源 Tabs.vue); bounded 让视口帽收缩链穿透到各页签列表 (列表控件统一刀2) -->
    <PageTabs
      :tabs="TABS"
      :active="tab"
      bounded
      @select="switchTab"
    >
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
    </PageTabs>
  </div>
</template>
