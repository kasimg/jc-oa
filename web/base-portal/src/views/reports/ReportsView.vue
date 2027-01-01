<script setup lang="ts">
// 基地门户「月报统计」双签容器（05 号工单 / ADR 0031）：
// 侧边子签支持在「出勤时间月报」与「完成量月报」之间无缝切换，保持 AttendanceMonthlyView 完整可用。
import { ref } from 'vue'
import { BarChart3, CalendarCheck } from 'lucide-vue-next'
import AttendanceMonthlyView from '../attendance-monthly/AttendanceMonthlyView.vue'
import YieldMonthlyView from './YieldMonthlyView.vue'

type ReportTabKey = 'attendance' | 'yield'

const activeTab = ref<ReportTabKey>('attendance')
</script>

<template>
  <div class="flex h-full min-h-0 flex-1 overflow-hidden bg-panel">
    <aside
      class="flex w-[164px] shrink-0 flex-col border-r border-line bg-bg p-2.5"
      aria-label="月报统计分类切换"
    >
      <div class="mb-2 px-2 text-[11px] font-semibold uppercase tracking-wide text-ink-3">
        月报统计
      </div>
      <nav class="space-y-1">
        <button
          type="button"
          class="flex w-full items-center gap-2 rounded-lg px-2.5 py-2 text-left text-[12.5px] font-medium transition-colors"
          :class="activeTab === 'attendance' ? 'bg-accent-soft text-accent' : 'text-ink-2 hover:bg-panel-2'"
          @click="activeTab = 'attendance'"
        >
          <CalendarCheck class="h-4 w-4 shrink-0" />
          <span>出勤时间月报</span>
        </button>
        <button
          type="button"
          class="flex w-full items-center gap-2 rounded-lg px-2.5 py-2 text-left text-[12.5px] font-medium transition-colors"
          :class="activeTab === 'yield' ? 'bg-accent-soft text-accent' : 'text-ink-2 hover:bg-panel-2'"
          @click="activeTab = 'yield'"
        >
          <BarChart3 class="h-4 w-4 shrink-0" />
          <span>完成量月报</span>
        </button>
      </nav>
    </aside>

    <div class="flex min-w-0 flex-1 overflow-hidden">
      <AttendanceMonthlyView v-if="activeTab === 'attendance'" />
      <YieldMonthlyView v-else />
    </div>
  </div>
</template>
