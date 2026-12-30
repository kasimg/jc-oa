<script setup lang="ts">
// 定时任务编辑抽屉 (抄 web/.agents/skills/coding-write-modal 模板): 任务名只读 + cron 文本 + 常用预设下拉 +
// 开关 + 参数区 (按 jobKey 分支: op-log-cleanup 出「保留天数」数字框, 其余任务显示无参数)。
// 保存只走 submitWithToast (组件内不写 try/catch 弹 toast); 遮罩不挂关闭 (Drawer 壳自带 ×)。
// params 提交形状 = JSON.stringify({ retainDays: n }) —— 后端 OpLogCleanupParams record 的同形 jsonb。
import { reactive, shallowRef } from 'vue'
import { Save, X } from 'lucide-vue-next'
import Drawer from '@/components/Drawer.vue'
import OaSelect from '@/components/OaSelect.vue'
import { useFormDirty } from '@/composables/useFormDirty'
import { useResetOnOpen } from '@/composables/useResetOnOpen'
import { saveJob, opLogCleanupParamsOf, type JobRow } from '@/data/jobs'
import { submitWithToast } from '@/stores/toast'
import { trimText } from '@/data/helpers'

const props = defineProps<{ job: JobRow | null }>()
const emit = defineEmits<{ saved: [] }>()
const open = defineModel<boolean>('open', { default: false })

const busy = shallowRef(false)

/** 任务参数的界面形态 (按 jobKey 分支, 方案 A: 每任务固定字段, 不做通用 schema 渲染器) */
interface JobForm {
  cron: string
  enabled: boolean
  /** 保留天数 (op-log-cleanup 专用; 其余任务不读) */
  retainDays: number
}

const form = reactive<JobForm>({ cron: '', enabled: true, retainDays: 180 })
const { isDirty } = useFormDirty(form, open)

/** 常用 cron 预设 (6 位含秒, 与 server CronExpression 同格式); 词面即频度说明 */
const CRON_PRESETS: { v: string; t: string }[] = [
  { v: '0 * * * * *', t: '每分钟' },
  { v: '0 0 8 * * *', t: '每天 8 点' },
  { v: '0 30 3 * * *', t: '每天 3:30' },
  { v: '0 0 1 * * *', t: '每天 1 点' },
  { v: '0 40 0 1 1 *', t: '每年 1 月 1 日' },
]

const enabledOpts = [
  { v: 'true', t: '启用' },
  { v: 'false', t: '停用' },
]

/** 有参数模板的任务 key (目前仅日志清理; 新任务加 Handler 时在此登记) */
const PARAM_KEY = 'op-log-cleanup'

const hasParams = (key: string): boolean => key === PARAM_KEY

/** row.params (jsonb 线上原文) → 保留天数; 认不出/越界回落缺省 180 (后端 Handler 同兜底) */
function retainDaysOf(raw: string): number {
  const parsed: unknown = (() => {
    try {
      return JSON.parse(raw) as unknown
    } catch {
      return null
    }
  })()
  if (parsed === null || typeof parsed !== 'object') return 180
  const v = (parsed as Record<string, unknown>).retainDays
  const n = Number(v)
  return Number.isFinite(n) && n > 0 ? Math.floor(n) : 180
}

// 打开即重置: 先抹回初值, 再按当前 job 回填 (二次打开不残留上一个任务的字)
useResetOnOpen(open, () => {
  const job = props.job
  Object.assign(form, {
    cron: job?.cron ?? '',
    enabled: job?.enabled ?? true,
    retainDays: job ? retainDaysOf(job.params) : 180,
  })
})

function onEnabled(v: string): void { form.enabled = v === 'true' }
function onPreset(v: string): void { form.cron = v }
function onRetainDays(e: Event): void {
  // v-model 对 type=number 输入框已自动转数字, 这里统一 String() 收一道防 NaN 串
  form.retainDays = Number(trimText((e.target as HTMLInputElement).value)) || 0
}

async function save(): Promise<void> {
  const job = props.job
  if (!job || busy.value) return
  busy.value = true
  // params 构造单源在 data 层 (opLogCleanupParamsOf 先校验再序列化); 无参任务不传 params (undefined 键被丢弃)
  const ok = await submitWithToast(async () => {
    const patch = {
      cron: form.cron.trim(),
      enabled: form.enabled,
      params: hasParams(job.jobKey) ? opLogCleanupParamsOf(form.retainDays) : undefined,
    }
    await saveJob(job.id, patch)
  }, `${job.name} 已保存`)
  if (ok) {
    emit('saved')
    open.value = false
  }
  busy.value = false
}
</script>

<template>
  <Drawer
    v-if="job"
    :open="open"
    size="sm"
    :title="`编辑任务 · ${job.name}`"
    :dirty="isDirty"
    :busy="busy"
    @close="open = false"
  >
    <template #subtitle>
      {{ job.jobKey }} —— 改 cron 后下次触发按新表达式重算，开关停用期间不再触发。
    </template>

    <div class="mt-4 space-y-3.5">
      <div>
        <label class="mb-1.5 block text-[12.5px] font-semibold text-ink">任务名</label>
        <div class="text-[13px] text-ink-2">
          {{ job.name }}
        </div>
      </div>

      <div>
        <label class="mb-1.5 block text-[12.5px] font-semibold text-ink">常用频率<span class="text-down">*</span></label>
        <OaSelect
          class="w-full"
          size="md"
          :options="CRON_PRESETS"
          :model-value="CRON_PRESETS.some((p) => p.v === form.cron) ? form.cron : ''"
          placeholder="选一个常用频率"
          @update:model-value="onPreset"
        />
      </div>

      <div>
        <label class="mb-1.5 block text-[12.5px] font-semibold text-ink">cron 表达式<span class="text-down">*</span></label>
        <input
          v-model="form.cron"
          class="inp h-9 w-full font-mono text-[13px]"
          placeholder="秒 分 时 日 月 周，如 0 30 3 * * *"
        >
      </div>

      <div>
        <label class="mb-1.5 block text-[12.5px] font-semibold text-ink">开关</label>
        <OaSelect
          class="w-full"
          size="md"
          :options="enabledOpts"
          :model-value="String(form.enabled)"
          @update:model-value="onEnabled"
        />
      </div>

      <div v-if="hasParams(job.jobKey)">
        <label class="mb-1.5 block text-[12.5px] font-semibold text-ink">保留天数<span class="text-down">*</span></label>
        <input
          :value="form.retainDays"
          type="number"
          min="1"
          class="inp h-9 w-full text-[13px]"
          @input="onRetainDays"
        >
        <div class="mt-1 text-[11.5px] text-ink-3">
          保留天数：早于该天数的操作日志在每次执行时删除。
        </div>
      </div>
      <div
        v-else
        class="text-[12.5px] text-ink-3"
      >
        该任务无参数。
      </div>
    </div>

    <template #footer>
      <div class="flex justify-end gap-2">
        <button
          class="btn"
          @click="open = false"
        >
          <X class="h-3.5 w-3.5" /> 取消
        </button>
        <button
          class="btn primary"
          :disabled="busy"
          @click="save"
        >
          <Save class="h-3.5 w-3.5" /> {{ busy ? '保存中…' : '保存' }}
        </button>
      </div>
    </template>
  </Drawer>
</template>
