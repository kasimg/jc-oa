<script setup lang="ts">
// 基地经营·考勤管理标签页容器 (V453 ticket 02):
// 收拢考勤组/成员、排班、人×日调班改判、月报/代确认/整组封账 4 个子面板，
// 数据与写操作全部经 /api/base-operating/attendance/* 按选定基地隔离校验。
import { shallowRef } from 'vue'
import BaseAttendanceGroupPanel from './BaseAttendanceGroupPanel.vue'
import BaseAttendanceMatrixPanel from './BaseAttendanceMatrixPanel.vue'
import BaseAttendanceMonthlyPanel from './BaseAttendanceMonthlyPanel.vue'
import BaseAttendanceSchedulePanel from './BaseAttendanceSchedulePanel.vue'

defineProps<{ baseId: string; canWrite: boolean }>()

type SubTabKey = 'group' | 'schedule' | 'matrix' | 'monthly'

const SUB_TABS: readonly { key: SubTabKey; label: string }[] = [
  { key: 'group', label: '考勤组与成员' },
  { key: 'schedule', label: '排班管理' },
  { key: 'matrix', label: '调班与改判' },
  { key: 'monthly', label: '月报与封账' },
]

const subTab = shallowRef<SubTabKey>('group')
</script>

<template>
  <div class="flex min-h-0 flex-1 flex-col gap-3">
    <div
      v-if="!baseId"
      class="rounded-[10px] border border-line bg-panel px-4 py-8 text-center text-[13px] text-ink-3"
    >
      当前未选择启用中的基地
    </div>
    <template v-else>
      <div class="flex flex-wrap items-center justify-between gap-2">
        <div
          class="inline-flex rounded-[10px] border border-line bg-panel-2 p-1"
          role="tablist"
          aria-label="基地考勤子功能"
        >
          <button
            v-for="t in SUB_TABS"
            :key="t.key"
            type="button"
            role="tab"
            :aria-selected="subTab === t.key"
            class="rounded-[8px] px-3 py-1.5 text-[12.5px] font-medium transition-colors"
            :class="subTab === t.key
              ? 'bg-panel text-accent shadow-xs'
              : 'text-ink-2 hover:text-ink'"
            @click="subTab = t.key"
          >
            {{ t.label }}
          </button>
        </div>
        <span
          v-if="!canWrite"
          class="text-[12px] text-ink-3"
        >当前为只读查看权限（需 baseoperating.payroll 才可编辑或封账）</span>
      </div>

      <BaseAttendanceGroupPanel
        v-if="subTab === 'group'"
        :base-id="baseId"
        :can-write="canWrite"
      />
      <BaseAttendanceSchedulePanel
        v-else-if="subTab === 'schedule'"
        :base-id="baseId"
        :can-write="canWrite"
      />
      <BaseAttendanceMatrixPanel
        v-else-if="subTab === 'matrix'"
        :base-id="baseId"
        :can-write="canWrite"
      />
      <BaseAttendanceMonthlyPanel
        v-else
        :base-id="baseId"
        :can-write="canWrite"
      />
    </template>
  </div>
</template>
