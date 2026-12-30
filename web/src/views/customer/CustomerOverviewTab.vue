<script setup lang="ts">
// 客户详情 · 概览签 (页面模板统一刀2a 抽子件, 照 views/project/ProjOverviewTab 先例):
// 概览 = 看板形态 —— KpiStrip (格可点跳签) + 开票趋势图 + KvGrid 信息卡。
// 抽出动因: 页面文件 KpiStrip 与数据签表格共现会触发 page.kanban-tab 误咬; 概览独立成件后
// 页面骨架与数据签各自干净。内容逐字搬自 customer/index.vue, 零视觉改动。
import PaneRow from '@/components/PaneRow.vue'
import KpiStrip from '@/components/KpiStrip.vue'
import type { KpiStripItem } from '@/components/KpiStrip.vue'
import KvGrid from '@/components/KvGrid.vue'
import type { KvSectionData } from '@/components/KvGrid.vue'
import ChartCard from '@/components/ChartCard.vue'
import ColChart from '@/components/ColChart.vue'
import type { PaneJump } from '@/composables/usePaneJump'
import type { BucketRow } from '@/biz/chart'

defineProps<{
  /** 指标格 (页面按客户现算; 带 jump 的格可点跳签) */
  kpis: KpiStripItem[]
  /** 开票趋势 (按月分桶, 含税) */
  trend: BucketRow[]
  /** 基础信息分节 (KvGrid V2) */
  sections: KvSectionData[]
}>()

const emit = defineEmits<{ pick: [jump: PaneJump] }>()
</script>

<template>
  <PaneRow>
    <KpiStrip
      :items="kpis"
      @pick="emit('pick', $event)"
    />
  </PaneRow>
  <PaneRow template="split">
    <ChartCard
      title="开票趋势"
      note="按月 · 含税"
    >
      <ColChart
        :rows="trend"
        empty="暂无开票记录"
      />
    </ChartCard>
    <div class="card card-pad">
      <KvGrid :sections="sections" />
    </div>
  </PaneRow>
</template>