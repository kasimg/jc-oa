<script setup lang="ts">
// 填写/修改日报弹窗 — 对照 diff-R12 §1.6 (F73, 0924-01 / 0924-2 起)
// 日报汇总单轨 (2026-10-18 定案): 只能「汇总填写」(DAILY_ALL) —— 填项目当天总量, 不进任何供应商的
// done、不进结算默认量 (口径在 biz/daily); 按供应商填报停用。同一天再填是**覆盖它** (dfExist 带出原值+备注)。
// 供应商明细等信息 → 备注 (自由文本、不强制)。写路径统一走 data/projects 的 addDaily (请求无 sup 字段)。
import { computed, reactive, ref, watch } from 'vue'
import { Save, X } from 'lucide-vue-next'
import Drawer from '@/components/Drawer.vue'
import OaModalCard from '@/components/OaModalCard.vue'
import OaFormField from '@/components/OaFormField.vue'
import OaDateField from '@/components/OaDateField.vue'
import { useFormDirty } from '@/composables/useFormDirty'
import { DAILY_ALL, dailyAllCombos, fillStages } from '@/biz/daily'
import { addDaily, type Project } from '@/data/projects'
import { submitWithToast } from '@/stores/toast'

const props = defineProps<{ open: boolean; project: Project | null; date?: string }>()
const emit = defineEmits<{ close: []; saved: [] }>()

const today = new Date().toISOString().slice(0, 10)
const state = reactive({ date: today, quality: '', remark: '', qtys: [] as string[], heads: {} as Record<string, string> })
const saving = ref(false)
const { isDirty } = useFormDirty(state, () => props.open && !!props.project)

/** 明细行组合: 全部供应商计价明细并集 (类型|单位 去重) */
const combos = computed(() => (props.project ? dailyAllCombos(props.project) : []))
const stages = computed(() => (props.project ? fillStages(props.project, DAILY_ALL) : []))
/** 同一天已有日报 —— 再填是覆盖 */
const dfExist = computed(() => (props.project?.daily ?? []).find((x) => x.date === state.date) ?? null)

/** 按当前日期把表单摆成那天已有的数 (SRC loadDailyForm 同口径) ——
 *  想把 300 改成 350 的人不该被迫整天重填; 组合是全供应商并集, 日报 items 按下标对不上, 按 类型+单位 归并带出 */
function reload(): void {
  const cur = dfExist.value
  state.qtys = combos.value.map((c) => {
    if (!cur) return ''
    return String(cur.items.filter((i) => i.type === c.type && i.unit === c.unit)
      .reduce((s, i) => s + (Number(i.qty) || 0), 0))
  })
  state.heads = Object.fromEntries(stages.value.map((s) => [s, String(cur?.heads[s] ?? '')]))
  state.quality = cur && cur.quality !== '' ? String(cur.quality) : ''
  state.remark = cur?.remark ?? ''
}

// 从父层打开: 按 props 重置 (补填/修改带日期进来); 弹窗内改日期: 重摆表单
watch(() => [props.open, props.date] as const, () => {
  if (!props.open || !props.project) return
  state.date = props.date || today
  reload()
}, { immediate: true })
watch(() => state.date, () => { if (props.open) reload() })

async function save(): Promise<void> {
  const p = props.project
  if (!p || saving.value) return
  saving.value = true
  const pid = p.id
  const quality = state.quality === '' ? '' : Number(state.quality)
  const items = combos.value.map((c, n) => ({ type: c.type, unit: c.unit, qty: Number(state.qtys[n] || 0) || 0 }))
  const heads = Object.fromEntries(Object.entries(state.heads).map(([s, v]) => [s, Number(v || 0) || 0]))
  const remark = state.remark.trim()
  // 成败回显由门面收口 (校验在 data 层, 失败弹 err)
  if (await submitWithToast(() => addDaily(pid, state.date, quality, items, heads, remark), '日报已提交')) emit('saved')
  saving.value = false
}
</script>

<template>
  <Drawer
    :open="open && !!project"
    size="md"
    :title="dfExist ? '修改日报' : '填写日报'"
    :dirty="isDirty"
    :busy="saving"
    @close="emit('close')"
  >
    <template
      v-if="project?.name"
      #subtitle
    >
      {{ project.name }}
    </template>

    <OaModalCard v-if="!project?.parties.length">
      <div class="text-[13px] text-ink-3">
        这个项目还没有供应商。
      </div>
    </OaModalCard>
    <div
      v-else
      class="space-y-2.5"
    >
      <div
        v-if="dfExist"
        class="rounded-[9px] border border-accent/25 bg-accent-soft px-4 py-2.5 text-[12.5px] leading-[1.6] text-ink-2"
      >
        这一天已经有一条日报，下面带出的是原值（含备注），<b>保存即覆盖</b>。
      </div>

      <OaModalCard title="基础信息">
        <div class="grid grid-cols-1 gap-x-4 gap-y-3 sm:grid-cols-2">
          <OaFormField
            label="日期"
            required
          >
            <OaDateField
              v-model="state.date"
              :max="today"
              class="h-9 w-full text-[13px]"
            />
          </OaFormField>
          <OaFormField label="合格率 %">
            <input
              v-model="state.quality"
              class="inp h-9 w-full text-[13px]"
            >
          </OaFormField>
          <OaFormField
            label="备注"
            span="full"
          >
            <input
              v-model="state.remark"
              class="inp h-9 w-full text-[13px]"
            >
          </OaFormField>
        </div>
      </OaModalCard>

      <OaModalCard title="产量明细">
        <div
          v-if="!combos.length"
          class="rounded-[9px] border border-line bg-page/55 px-4 py-3 text-[12.5px] leading-[1.7] text-ink-2"
        >
          本项目的供应商都还没有计价明细，配好之前填不了产量。
        </div>
        <template v-else>
          <div class="grid grid-cols-[1fr_120px_120px_180px] gap-3 border-b border-line pb-2 text-[12px] font-semibold text-ink-3">
            <span>数据类型</span>
            <span>计价单位</span>
            <span>验收环节</span>
            <span class="text-right">当日产量</span>
          </div>
          <div
            v-for="(i, n) in combos"
            :key="n"
            class="mt-2.5 grid grid-cols-[1fr_120px_120px_180px] items-center gap-3 text-[13px]"
          >
            <span class="text-ink">{{ i.type }}</span>
            <span class="text-ink-2">{{ i.unit }}</span>
            <span class="text-ink-2">{{ i.stage || '—' }}</span>
            <input
              v-model="state.qtys[n]"
              class="inp h-9 w-full text-right text-[13px]"
              placeholder="0"
            >
          </div>
        </template>
      </OaModalCard>

      <OaModalCard
        v-if="stages.length"
        title="投产人力（按验收环节）"
      >
        <div class="flex flex-wrap gap-x-6 gap-y-3">
          <OaFormField
            v-for="s in stages"
            :key="s"
            :label="s"
          >
            <input
              v-model="state.heads[s]"
              class="inp h-9 iw-s text-[13px]"
              placeholder="0"
            >
          </OaFormField>
        </div>
      </OaModalCard>
    </div>

    <template #footer>
      <div class="flex justify-end gap-2">
        <button
          class="btn"
          :disabled="saving"
          @click="!saving && emit('close')"
        >
          <X class="h-3.5 w-3.5" /> 取消
        </button>
        <button
          class="btn primary"
          :disabled="!project?.parties.length || !combos.length || saving"
          @click="save"
        >
          <Save class="h-3.5 w-3.5" /> {{ dfExist ? '保存（覆盖这一天）' : '保存' }}
        </button>
      </div>
    </template>
  </Drawer>
</template>
