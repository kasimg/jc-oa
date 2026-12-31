<script setup lang="ts">
// 验收评分弹窗 — 四维 1~5 星必填 (响应速度/专业质量/沟通配合/整体满意度) + 验收意见可选。
// 综合分由服务端算 (四维均值 1 位), 前端不预填也不另算; 星级控件域内私有单文件, 交付公共层待第二域复用。
// 评价只能由提交人在待验收期写一次: 强制完成/无评价结单不出本窗 (动作清单已按状态×角色筛过)。
import { computed, reactive, shallowRef } from 'vue'
import { Check, Star, X } from 'lucide-vue-next'
import Drawer from '@/components/Drawer.vue'
import OaFormField from '@/components/OaFormField.vue'
import OaModalCard from '@/components/OaModalCard.vue'
import OaTextarea from '@/components/OaTextarea.vue'
import { verifyDemand, DEMAND_TEXT_MAX, type DemandRow } from '@/data/demand'
import { useFormDirty } from '@/composables/useFormDirty'
import { useResetOnOpen } from '@/composables/useResetOnOpen'
import { submitWithToast } from '@/stores/toast'

const props = defineProps<{ row: DemandRow | null }>()
const emit = defineEmits<{ done: [] }>()
const open = defineModel<boolean>('open', { default: false })

type RatingKey = 'speed' | 'professional' | 'communication' | 'overall'

const DIMS: readonly { key: RatingKey, label: string }[] = [
  { key: 'speed', label: '响应速度' },
  { key: 'professional', label: '专业质量' },
  { key: 'communication', label: '沟通配合' },
  { key: 'overall', label: '整体满意度' },
]
const STARS = [1, 2, 3, 4, 5] as const

const form = reactive({ speed: 0, professional: 0, communication: 0, overall: 0, acceptNote: '' })
const err = shallowRef('')
const busy = shallowRef(false)
const { isDirty } = useFormDirty(form, open)

useResetOnOpen(open, () => {
  Object.assign(form, { speed: 0, professional: 0, communication: 0, overall: 0, acceptNote: '' })
  err.value = ''
})

/** 综合分预览 (与后端 BigDecimal HALF_UP 1 位同式; 全 0 不出分) */
const avgPreview = computed(() => {
  const values = [form.speed, form.professional, form.communication, form.overall]
  if (values.some((v) => v < 1)) return ''
  return (values.reduce((s, v) => s + v, 0) / 4).toFixed(1)
})

function setStar(key: RatingKey, n: number): void {
  form[key] = n
}

async function save(): Promise<void> {
  if (busy.value) return
  if (!props.row?.id) {
    err.value = '缺少需求 id'
    return
  }
  if ([form.speed, form.professional, form.communication, form.overall].some((v) => v < 1)) {
    err.value = '四维评分都要打星'
    return
  }
  err.value = ''
  busy.value = true
  const ok = await submitWithToast(() => verifyDemand(props.row?.id ?? '', {
    speed: form.speed,
    professional: form.professional,
    communication: form.communication,
    overall: form.overall,
    acceptNote: form.acceptNote,
  }), '需求已验收')
  busy.value = false
  if (ok) {
    emit('done')
    open.value = false
  }
}
</script>

<template>
  <Drawer
    :open="open"
    size="sm"
    module="personal"
    title="验收评价"
    :dirty="isDirty"
    :busy="busy"
    @close="open = false"
  >
    <template #subtitle>
      {{ row ? `${row.code} · ${row.title}` : '—' }}
    </template>
    <OaModalCard body-class="space-y-4">
      <div
        v-for="dim in DIMS"
        :key="dim.key"
        class="flex items-center justify-between gap-3"
      >
        <span class="text-[12.5px] font-semibold text-ink">{{ dim.label }}<span class="text-down">*</span></span>
        <div class="flex items-center gap-1">
          <button
            v-for="n in STARS"
            :key="n"
            v-oa-tip="`${n} 星`"
            type="button"
            :aria-label="`${dim.label} ${n} 星`"
            class="rounded-[6px] p-1 transition-colors"
            :class="n <= form[dim.key] ? 'text-warn' : 'text-ink-3 hover:text-warn'"
            @click="setStar(dim.key, n)"
          >
            <Star
              class="h-[18px] w-[18px]"
              :fill="n <= form[dim.key] ? 'currentColor' : 'none'"
            />
          </button>
        </div>
      </div>
      <div class="border-t border-line pt-3 text-[12.5px] text-ink-2">
        综合分预览：<span class="font-semibold text-ink">{{ avgPreview || '—' }}</span>
      </div>
      <OaFormField
        label="验收意见"
        span="full"
      >
        <OaTextarea
          v-model="form.acceptNote"
          :maxlength="DEMAND_TEXT_MAX"
          placeholder="可空；说清验收结论或后续注意点"
        />
      </OaFormField>
    </OaModalCard>
    <template
      v-if="err"
      #footer-hint
    >
      <span class="text-[12px] font-semibold text-down">{{ err }}</span>
    </template>
    <template #footer>
      <div class="flex justify-end gap-2">
        <button
          class="btn"
          @click="open = false"
        >
          <X class="mr-1 h-3.5 w-3.5" />取消
        </button>
        <button
          class="btn primary"
          :disabled="busy"
          @click="save"
        >
          <Check class="mr-1 h-3.5 w-3.5" />{{ busy ? '提交中…' : '确认验收' }}
        </button>
      </div>
    </template>
  </Drawer>
</template>