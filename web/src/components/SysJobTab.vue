<script setup lang="ts">
// 系统管理 · 定时任务页签 (定时任务刀 2026-11-14): 任务列表 (任务名/描述/cron/开关/上次与下次执行) +
// 行操作 (编辑 / 执行历史 / 立即执行)。照 SysCheckinSimTab 形状自包含, 零 props/emit;
// 数据读 data/jobs 的 reactive 台账 (写后回灌原地见新, D4①), 写反馈唯一出口 submitWithToast (A10);
// 开关走 OaSelect (禁原生 select), 时间走 utils/format 单源, 列表走 OaTable (禁手写 table)。
import { onMounted, shallowRef } from 'vue'
import { RefreshCw } from 'lucide-vue-next'
import OaTable from '@/components/OaTable.vue'
import type { OaCol, OaRowAct } from '@/components/OaTable.vue'
import OaSelect from '@/components/OaSelect.vue'
import SysJobDrawer from '@/components/SysJobDrawer.vue'
import SysJobRunsDrawer from '@/components/SysJobRunsDrawer.vue'
import { jobStatusText, loadJobs, runJobNow, saveJob, SYS_JOBS, type JobRow } from '@/data/jobs'
import { readWithToast, submitWithToast } from '@/stores/toast'
import { shortTimeText } from '@/utils/format'

const page = shallowRef(1)
const pageSize = shallowRef(20)
/** 行内写动作防重入 (开关/立即执行进行中的任务 id) */
const toggleBusyId = shallowRef<number | null>(null)
const runBusyId = shallowRef<number | null>(null)

const editTarget = shallowRef<JobRow | null>(null)
const editOpen = shallowRef(false)
const runsTarget = shallowRef<JobRow | null>(null)
const runsOpen = shallowRef(false)

const enabledOpts = [
  { v: 'true', t: '启用' },
  { v: 'false', t: '停用' },
]

const jobActs = (r: JobRow): OaRowAct[] => [
  { k: 'edit', t: '编辑', icon: 'pencil' },
  { k: 'runs', t: '执行历史', icon: 'list' },
  { k: 'run', t: '立即执行', icon: 'play', disabled: runBusyId.value === r.id },
]

const jobCols: OaCol<JobRow>[] = [
  { key: 'name', title: '任务名', strong: true, width: 'w-[150px]', filterType: 'text' },
  { key: 'desc', title: '描述', filterType: 'text', filterValue: (r) => r.description || '', text: (r) => r.description || '—', tdClass: 'max-w-[320px] truncate text-[12.5px] text-ink-2', tip: (r) => r.description },
  { key: 'cron', title: 'cron', width: 'w-[120px]', filterType: 'text', tdClass: 'font-mono text-[12px]' },
  { key: 'enabled', title: '开关', width: 'w-[92px]', filterType: 'enum', filterValue: (r) => (r.enabled ? '启用' : '停用') },
  { key: 'last', title: '上次执行', width: 'w-[160px]', filterType: 'date', filterValue: (r) => shortTimeText(r.lastFireTime), sortValue: (r) => r.lastFireTime || '', text: (r) => shortTimeText(r.lastFireTime), tdClass: 'whitespace-nowrap' },
  { key: 'next', title: '下次执行', width: 'w-[140px]', filterType: 'date', filterValue: (r) => shortTimeText(r.nextFireTime), sortValue: (r) => r.nextFireTime || '', text: (r) => shortTimeText(r.nextFireTime), tdClass: 'whitespace-nowrap' },
  { key: 'acts', title: '操作', type: 'actions', width: 'w-[104px]', acts: jobActs },
]

/** 读面失败提示门面: 失败 toast 后端原句, 台账保持旧值 */
async function refresh(): Promise<void> {
  await readWithToast(() => loadJobs(), '读取定时任务失败')
}

onMounted(() => { void refresh() })

function onAct(row: JobRow, key: string): void {
  if (key === 'edit') openEdit(row)
  else if (key === 'runs') openRuns(row)
  else if (key === 'run') void runNow(row)
}

function openEdit(row: JobRow): void {
  editTarget.value = row
  editOpen.value = true
}

function openRuns(row: JobRow): void {
  runsTarget.value = row
  runsOpen.value = true
}

/** 开关启停: 行内徽标即时回显类动作, 成功回执刻意静默 (F2 空串例外); 失败照常响。
 *  值受控 (model-value 绑 row.enabled), 写失败即回落到行上的真实态, 无须本地回滚。 */
async function onToggle(row: JobRow, v: string): Promise<void> {
  if (toggleBusyId.value !== null || (v !== 'true' && v !== 'false')) return
  toggleBusyId.value = row.id
  await submitWithToast(() => saveJob(row.id, { enabled: v === 'true' }), '')
  toggleBusyId.value = null
}

async function runNow(row: JobRow): Promise<void> {
  if (runBusyId.value !== null) return
  runBusyId.value = row.id
  // 立即执行 = 写动作: 成功回执 + 重载列表 (上次/下次执行与状态随执行变化)
  const ok = await submitWithToast(() => runJobNow(row.id), `已触发「${row.name}」`)
  runBusyId.value = null
  if (ok) await refresh()
}
</script>

<template>
  <div class="page-bounded mt-4">
    <div class="card flex min-h-0 flex-col p-4">
      <div class="mb-3 flex flex-none items-center justify-between">
        <div class="text-[15px] font-bold">
          定时任务
        </div>
        <button
          class="btn"
          @click="refresh()"
        >
          <RefreshCw class="h-3.5 w-3.5" /> 刷新
        </button>
      </div>
      <OaTable
        v-model:page="page"
        v-model:page-size="pageSize"
        header-filter
        class="min-h-0 flex-1"
        :cols="jobCols"
        :rows="SYS_JOBS"
        :row-key="(r: JobRow) => r.id"
        empty-text="暂无定时任务"
        @act="onAct"
      >
        <template #cell-name="{ row }">
          <div class="font-semibold text-ink">
            {{ row.name }}
          </div>
          <div class="text-[11.5px] text-ink-3">
            {{ row.jobKey }}
          </div>
        </template>
        <template #cell-enabled="{ row }">
          <OaSelect
            class="iw-s"
            size="sm"
            :options="enabledOpts"
            :model-value="String(row.enabled)"
            :disabled="toggleBusyId === row.id"
            @update:model-value="(v: string) => onToggle(row, v)"
          />
        </template>
        <template #cell-last="{ row }">
          <div>{{ shortTimeText(row.lastFireTime) }}</div>
          <div
            v-if="row.lastStatus"
            class="text-[11.5px] text-ink-3"
          >
            {{ jobStatusText(row.lastStatus) }}
          </div>
        </template>
      </OaTable>
    </div>

    <SysJobDrawer
      v-model:open="editOpen"
      :job="editTarget"
      @saved="refresh()"
    />
    <SysJobRunsDrawer
      v-model:open="runsOpen"
      :job="runsTarget"
    />
  </div>
</template>
