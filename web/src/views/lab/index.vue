<script setup lang="ts">
// 组件工作台 (样式审计线 切片 0 活基准, 计划档 §五): 全组件可交互样张页 —— 节组件住 components/lab/,
// mock 数据一律节内自持 (不引 data 层、不发请求、不吃种子)。本页只做编排: PageHeader + 锚导航 +
// 12 节纵排; 非菜单路由 (router 显式登记, 登录即可达)。锚 id 由本页 wrapper 单源持有, 节组件不背。
import PageHeader from '@/components/PageHeader.vue'
import LabButtons from '@/components/lab/LabButtons.vue'
import LabInputs from '@/components/lab/LabInputs.vue'
import LabSelects from '@/components/lab/LabSelects.vue'
import LabDates from '@/components/lab/LabDates.vue'
import LabBadges from '@/components/lab/LabBadges.vue'
import LabSkeleton from '@/components/lab/LabSkeleton.vue'
// 下半 6 节 (lab-b 并行在写, 文件名已定): 本页先行 import 保 12 节一次编译闭合
import LabFeedback from '@/components/lab/LabFeedback.vue'
import LabStats from '@/components/lab/LabStats.vue'
import LabCharts from '@/components/lab/LabCharts.vue'
import LabInfoTree from '@/components/lab/LabInfoTree.vue'
import LabTable from '@/components/lab/LabTable.vue'
import LabOverlays from '@/components/lab/LabOverlays.vue'

// 锚导航目录 (id 与下方 wrapper 一一对应; scroll-mt 留出跳转后视口顶部呼吸位)
const SECTIONS = [
  { id: 'buttons', label: '按钮' },
  { id: 'inputs', label: '输入' },
  { id: 'selects', label: '选择' },
  { id: 'dates', label: '日期' },
  { id: 'badges', label: '徽标' },
  { id: 'skeleton', label: '页骨架' },
  { id: 'feedback', label: '反馈' },
  { id: 'stats', label: '统计' },
  { id: 'charts', label: '图表' },
  { id: 'infotree', label: '信息与树' },
  { id: 'table', label: '表格' },
  { id: 'overlays', label: '浮层' },
] as const
</script>

<template>
  <div class="flex flex-col gap-5">
    <PageHeader title="组件工作台" />

    <nav class="flex flex-wrap gap-1.5">
      <a
        v-for="s in SECTIONS"
        :key="s.id"
        :href="`#lab-${s.id}`"
        class="tag-chip transition-colors hover:border-accent hover:text-accent"
      >{{ s.label }}</a>
    </nav>

    <div
      id="lab-buttons"
      class="scroll-mt-4"
    >
      <LabButtons />
    </div>
    <div
      id="lab-inputs"
      class="scroll-mt-4"
    >
      <LabInputs />
    </div>
    <div
      id="lab-selects"
      class="scroll-mt-4"
    >
      <LabSelects />
    </div>
    <div
      id="lab-dates"
      class="scroll-mt-4"
    >
      <LabDates />
    </div>
    <div
      id="lab-badges"
      class="scroll-mt-4"
    >
      <LabBadges />
    </div>
    <div
      id="lab-skeleton"
      class="scroll-mt-4"
    >
      <LabSkeleton />
    </div>
    <div
      id="lab-feedback"
      class="scroll-mt-4"
    >
      <LabFeedback />
    </div>
    <div
      id="lab-stats"
      class="scroll-mt-4"
    >
      <LabStats />
    </div>
    <div
      id="lab-charts"
      class="scroll-mt-4"
    >
      <LabCharts />
    </div>
    <div
      id="lab-infotree"
      class="scroll-mt-4"
    >
      <LabInfoTree />
    </div>
    <div
      id="lab-table"
      class="scroll-mt-4"
    >
      <LabTable />
    </div>
    <div
      id="lab-overlays"
      class="scroll-mt-4"
    >
      <LabOverlays />
    </div>
  </div>
</template>
