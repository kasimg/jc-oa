<script setup lang="ts">
// 定时任务执行历史抽屉: 打开即拉该任务最近执行记录 (D4② 消费点即拉), OaTable 展示
// 开始时间 / 触发方式 / 结果 / 耗时 / 错误摘要; 读面失败 toast 后端原句 (readWithToast 门面)。
// 抽屉内表不挂视口帽 (cap=false, 滚动归抽屉壳); 枚举文案与色档单源在 data/jobs (红线 A3)。
import { shallowRef, watch } from 'vue'
import Drawer from '@/components/Drawer.vue'
import OaTable from '@/components/OaTable.vue'
import type { OaCol } from '@/components/OaTable.vue'
import {
  JOB_RUN_STATUS_LABELS, JOB_TRIGGER_LABELS, jobStatusTone, loadJobRuns, SYS_JOB_RUNS,
  type JobRow, type JobRunRow,
} from '@/data/jobs'
import { readWithToast } from '@/stores/toast'
import { shortTimeText } from '@/utils/format'

const props = defineProps<{ job: JobRow | null }>()
const open = defineModel<boolean>('open', { default: false })

const page = shallowRef(1)
const pageSize = shallowRef(20)
const loading = shallowRef(false)

const runCols: OaCol<JobRunRow>[] = [
  { key: 'startedAt', title: '开始时间', width: 'w-[160px]', text: (r) => shortTimeText(r.startedAt), tdClass: 'whitespace-nowrap' },
  { key: 'triggerType', title: '触发方式', width: 'w-[92px]', text: (r) => JOB_TRIGGER_LABELS[r.triggerType] ?? r.triggerType },
  {
    key: 'status', title: '结果', width: 'w-[80px]', type: 'badge',
    text: (r) => JOB_RUN_STATUS_LABELS[r.status] ?? r.status,
    tone: (r) => jobStatusTone(r.status),
  },
  { key: 'durationMs', title: '耗时(ms)', width: 'w-[92px]', num: true },
  { key: 'errorBrief', title: '错误摘要', text: (r) => r.errorBrief || '—', tdClass: 'max-w-[260px] truncate text-[12.5px] text-ink-2', tip: (r) => r.errorBrief ?? '' },
]

/** 打开/换任务即拉 (每次重拉, 不设空表守卫 —— 会话内多次执行后重进要见新记录) */
async function refresh(): Promise<void> {
  const job = props.job
  if (!job) return
  loading.value = true
  await readWithToast(() => loadJobRuns(job.id), '读取执行历史失败')
  loading.value = false
}

watch(() => [open.value, props.job?.id] as const, () => {
  if (!open.value) return
  page.value = 1
  void refresh()
})
</script>

<template>
  <Drawer
    :open="open"
    size="md"
    module="system"
    :title="job ? `执行历史 · ${job.name}` : '执行历史'"
    @close="open = false"
  >
    <template #subtitle>
      最近 100 条，按开始时间倒序。
    </template>

    <div>
      <div
        v-if="loading"
        class="mb-2 text-[12.5px] text-ink-3"
      >
        加载中…
      </div>
      <OaTable
        v-model:page="page"
        v-model:page-size="pageSize"
        :cols="runCols"
        :rows="SYS_JOB_RUNS"
        :row-key="(r: JobRunRow) => r.id"
        :cap="false"
        empty-text="暂无执行记录"
      />
    </div>
  </Drawer>
</template>
