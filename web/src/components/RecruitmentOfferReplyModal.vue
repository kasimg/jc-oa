<script setup lang="ts">
// Offer 候选人回执弹窗 — 照 coding-write-modal 钦定模板 (accept / decline 两钮共用一份壳)
// 只从「已发待接受」态发起 (列表按状态出钮); 源态过期时被拒 REC-1076, 后端原句经 submitWithToast 上屏。
// opinion = 候选人回复意见/拒绝动因留痕位 (DTO 可空, 前端不拦);
// 接受成功后该 offer 即候选人「录用 → 已入职」跃迁的前置证据 (闸在 transition 侧, REC-1077)。
import { computed, reactive, ref, watch } from 'vue'
import { ArrowLeft, Check } from 'lucide-vue-next'
import Drawer from '@/components/Drawer.vue'
import OaFormField from '@/components/OaFormField.vue'
import OaModalCard from '@/components/OaModalCard.vue'
import OaTextarea from '@/components/OaTextarea.vue'
import { useFormDirty } from '@/composables/useFormDirty'
import { replyRecruitmentOffer, type RecruitmentOfferRow } from '@/data/recruitment'
import { submitWithToast } from '@/stores/toast'

const props = defineProps<{
  /** 目标 Offer 行 (只应是已发待接受态; 其余态提交由后端拒) */
  offer?: RecruitmentOfferRow | null
  /** true = 登记接受, false = 登记拒绝 */
  accept: boolean
}>()
const emit = defineEmits<{ saved: [] }>()
const open = defineModel<boolean>('open', { default: false })
const busy = ref(false)

const form = reactive<{ opinion: string }>({ opinion: '' })
const { isDirty } = useFormDirty(form, open)

const title = computed(() => (props.accept ? '登记接受 Offer' : '登记拒绝 Offer'))

watch(() => [open.value, props.offer?.id] as const, ([isOpen]) => {
  if (isOpen) form.opinion = ''
}, { immediate: true })

async function save(): Promise<void> {
  const row = props.offer
  if (!row || busy.value) return
  busy.value = true
  const okMsg = props.accept ? 'Offer 已登记为接受' : 'Offer 已登记为拒绝'
  const passed = await submitWithToast(
    () => replyRecruitmentOffer({ id: row.id, accept: props.accept, opinion: form.opinion }),
    okMsg,
  )
  if (passed) {
    emit('saved')
    open.value = false
  }
  busy.value = false
}
</script>

<template>
  <Drawer
    :open="open"
    size="sm"
    module="hr"
    :title="`${title} · ${offer?.candidateName ?? ''}`"
    :dirty="isDirty"
    :busy="busy"
    @close="open = false"
  >
    <template #subtitle>
      候选人 {{ offer?.candidateName || '—' }} · 薪资「{{ offer?.salaryText || '—' }}」· 发出时间 {{ offer?.sentAt || '—' }}。登记后该 Offer 即定格，不可再改。
    </template>
    <OaModalCard>
      <div class="space-y-3.5">
        <OaFormField :label="accept ? '接受意见' : '拒绝动因'">
          <OaTextarea
            v-model="form.opinion"
            maxlength="500"
            :placeholder="accept ? '候选人回复留痕（可空）' : '拒绝原因留痕（可空）'"
          />
        </OaFormField>
      </div>
    </OaModalCard>
    <template #footer>
      <div class="flex justify-end gap-2">
        <button
          class="btn"
          @click="open = false"
        >
          <ArrowLeft class="h-3.5 w-3.5" /> 返回
        </button>
        <button
          class="btn primary"
          :disabled="busy"
          @click="save"
        >
          <Check class="h-3.5 w-3.5" /> {{ busy ? '提交中…' : '确认登记' }}
        </button>
      </div>
    </template>
  </Drawer>
</template>
