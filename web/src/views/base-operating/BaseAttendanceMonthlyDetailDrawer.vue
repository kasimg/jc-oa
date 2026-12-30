<script setup lang="ts">
import Drawer from '@/components/Drawer.vue'
import OaTable from '@/components/OaTable.vue'
import type { OaCol } from '@/components/OaTable.vue'
import type { AttendanceDailyRow } from '@/data/attendance'
import { dayMarkToneByMinutes } from '@/data/attendanceMonthlyView'
import type { BaseAttMonthlyDetail } from '@/data/baseOperatingAttendance'

defineProps<{
  open: boolean
  busy: boolean
  detail: BaseAttMonthlyDetail | null
}>()

defineEmits<{
  close: []
}>()

const dailyCols: OaCol<AttendanceDailyRow>[] = [
  { key: 'workDate', title: '日期', strong: true },
  { key: 'groupName', title: '考勤组' },
  { key: 'gridMark', title: '标识' },
  { key: 'statusText', title: '日状态' },
  { key: 'firstPunchAt', title: '上班卡' },
  { key: 'lastPunchAt', title: '下班卡' },
  { key: 'lateMinutes', title: '迟到分', num: true },
  { key: 'earlyMinutes', title: '早退分', num: true },
  { key: 'leaveMinutes', title: '请假分', num: true },
  { key: 'overtimeMinutes', title: '加班分', num: true },
]
</script>

<template>
  <Drawer
    :open="open"
    title="单人月报明细"
    size="lg"
    @close="$emit('close')"
  >
    <div
      v-if="busy"
      class="py-8 text-center text-[13px] text-ink-3"
    >
      加载明细中…
    </div>
    <div
      v-else-if="detail"
      class="space-y-4"
    >
      <div class="grid grid-cols-2 gap-3 rounded-[10px] border border-line bg-surface-2/60 p-3 text-[13px] sm:grid-cols-4">
        <div><span class="text-ink-3">姓名：</span><strong class="text-ink">{{ detail.monthly.employeeName }}</strong></div>
        <div><span class="text-ink-3">确认人：</span>{{ detail.monthly.confirmedByName || '—' }}</div>
        <div><span class="text-ink-3">确认时间：</span>{{ detail.monthly.confirmedAt || '—' }}</div>
        <div><span class="text-ink-3">缺日结天数：</span>{{ detail.missingDays }}</div>
      </div>
      <OaTable
        :cols="dailyCols"
        :rows="detail.days"
        :page="1"
        :page-size="50"
        :cap="false"
        :pager="false"
        :row-key="(d: AttendanceDailyRow) => d.id || d.workDate"
        empty-text="本月暂无日结明细"
      >
        <template #cell-gridMark="{ row }">
          <span
            class="font-medium"
            :class="dayMarkToneByMinutes(row.gridMark, row.lateMinutes, row.earlyMinutes)"
          >
            {{ row.gridMark || '—' }}
          </span>
        </template>
      </OaTable>
    </div>
    <template #footer>
      <button
        type="button"
        class="btn"
        @click="$emit('close')"
      >
        关闭
      </button>
    </template>
  </Drawer>
</template>
