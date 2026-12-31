<script setup lang="ts">
// Offer 签发/编辑弹窗 — 照 coding-write-modal 钦定模板
// 字段面照 RecruitmentOfferSaveRequest 实有键 (候选人/薪资文案/薪资金额/预计入职日/有效期/备注)。
// 新建的候选人下拉默认只列 50 录用档 (REC-1071 的展示侧预判, 少点一次死钮);
// 另留「直接填候选人 id」入口 —— 列表可能已过期或要故意试挂其它档位, 被拒时后端原句经 submitWithToast 上屏。
// 编辑只许待发草稿 (REC-1075 展示侧同口径由列表出钮兜底), 且后端不换候选人挂靠 —— 候选人定格不可改;
// 薪资金额送字符串词面 (值域/小数位闸 REC-1074 以后端为准), 日期吃 type=date 的 yyyy-MM-dd (REC-1073 同)。
import { computed, reactive, ref, watch } from 'vue'
import { Save, X } from 'lucide-vue-next'
import Drawer from '@/components/Drawer.vue'
import OaDateField from '@/components/OaDateField.vue'
import OaFormField from '@/components/OaFormField.vue'
import OaModalCard from '@/components/OaModalCard.vue'
import OaSelect from '@/components/OaSelect.vue'
import OaTextarea from '@/components/OaTextarea.vue'
import { useFormDirty } from '@/composables/useFormDirty'
import {
  loadStageCandidateOptions, REC_STAGE_CANDIDATE_OPTIONS, saveRecruitmentOffer, STAGES,
  type RecruitmentCandidateRow, type RecruitmentOfferRow,
} from '@/data/recruitment'
import { reqSeq } from '@/utils/reqSeq'
import { submitWithToast, toast } from '@/stores/toast'

const props = defineProps<{
  /** 打开时的编辑对象行 (Offer 列表「编辑」传入); null = 新建 */
  editRow?: RecruitmentOfferRow | null
  /** 候选人行快捷入口预带 (候选人页签「Offer」钮传入); null = 未预选 */
  presetCandidate?: RecruitmentCandidateRow | null
}>()
const emit = defineEmits<{ saved: [] }>()
const open = defineModel<boolean>('open', { default: false })
const busy = ref(false)

const form = reactive({
  id: '', candidateId: '', salaryText: '', salaryAmount: '', entryDate: '', validUntil: '', remark: '',
})

/** 直填 id 模式 (下拉里没有想要的候选人时勾选; 档位不符被 REC-1071 拒就原句上屏) */
const manualId = ref(false)
const manualCandidateId = ref('')
const { isDirty } = useFormDirty(() => ({
  ...form,
  manualId: manualId.value,
  manualCandidateId: manualCandidateId.value,
}), open)

// 可签发候选人 (50 录用档一页; 读失败出空列表 + toast, 不拦手动直填)
// 录用档候选人 (数据源单源刀: 候选端点全阶段一次下发, 前端过滤录用档)
const hiredOptions = computed(() =>
  REC_STAGE_CANDIDATE_OPTIONS.filter((c) => c.status === STAGES.hired))
const optionsBusy = ref(false)
const optionsSeq = reqSeq()

/** 下拉值: 直填模式不参与; 预带/编辑的候选人不在已加载列表里时合成一枚选项, 免得选中值显示空白 */
const candidateSelectValue = computed({
  get: () => (manualId.value ? '' : form.candidateId),
  set: (v: string) => { if (!manualId.value) form.candidateId = v },
})
const candidateOptions = computed(() => {
  const currentId = manualId.value ? '' : form.candidateId
  const currentName = props.editRow?.candidateName ?? props.presetCandidate?.name ?? ''
  if (currentId && !hiredOptions.value.some((c) => c.id === currentId)) {
    return [{ id: currentId, name: currentName || `id ${currentId}` },
      ...hiredOptions.value.map((c) => ({ id: c.id, name: `${c.name} · ${c.mobile}` }))]
  }
  return hiredOptions.value.map((c) => ({ id: c.id, name: `${c.name} · ${c.mobile}` }))
})

// 下拉换装 OaSelect (2026-11-05 统一刀): 空值槽词面照原首项 (含加载中), 候选来自接口保持默认可搜索,
// 模型 string 直挂原 computed
const candidateSelectOptions = computed(() => [
  { v: '', t: optionsBusy.value ? '候选人加载中…' : '请选择候选人（仅录用档）' },
  ...candidateOptions.value.map((c) => ({ v: c.id, t: c.name })),
])

async function loadHiredCandidates(): Promise<void> {
  const my = optionsSeq.next()
  optionsBusy.value = true
  try {
    await loadStageCandidateOptions()
  } catch (e) {
    if (!optionsSeq.isLatest(my)) return // 竞态守卫: 晚到失败不再弹错
    toast(e instanceof Error && e.message ? e.message : '读取录用档候选人失败，可改用直填候选人 id', 'err')
  } finally {
    if (optionsSeq.isLatest(my)) optionsBusy.value = false // 晚到不关新请求的 loading
  }
}

watch(() => [open.value, props.editRow?.id, props.presetCandidate?.id] as const, ([isOpen]) => {
  if (!isOpen) return
  manualId.value = false
  manualCandidateId.value = ''
  const row = props.editRow
  if (row) {
    // 编辑: 候选人定格 (DTO 必填照原值带上, 界面上不可改)
    Object.assign(form, {
      id: row.id,
      candidateId: row.candidateId,
      salaryText: row.salaryText,
      salaryAmount: row.salaryAmount,
      entryDate: row.entryDate,
      validUntil: row.validUntil,
      remark: row.remark,
    })
    return
  }
  Object.assign(form, {
    id: '', candidateId: props.presetCandidate?.id ?? '', salaryText: '', salaryAmount: '',
    entryDate: '', validUntil: '', remark: '',
  })
  void loadHiredCandidates()
}, { immediate: true })

async function save(): Promise<void> {
  if (busy.value) return
  busy.value = true
  const candidateId = manualId.value ? manualCandidateId.value.trim() : form.candidateId
  const okMsg = form.id ? 'Offer 草稿已保存' : 'Offer 草稿已建好'
  const passed = await submitWithToast(
    () => saveRecruitmentOffer({
      id: form.id,
      candidateId,
      salaryText: form.salaryText,
      salaryAmount: form.salaryAmount,
      entryDate: form.entryDate,
      validUntil: form.validUntil,
      remark: form.remark,
    }),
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
    :title="form.id ? '编辑 Offer 草稿' : '签发 Offer'"
    :dirty="isDirty"
    :busy="busy"
    @close="open = false"
  >
    <template #subtitle>
      发送后内容不可再改（需撤回重签）。
    </template>
    <div class="space-y-3">
      <OaModalCard
        title="候选人与薪资"
        :palette-index="0"
      >
        <div class="space-y-3.5">
          <OaFormField
            label="候选人"
            required
          >
            <input
              v-if="editRow"
              class="inp h-9 w-full text-[13px]"
              :value="`${editRow.candidateName}（编辑不换人，换人须撤回重签）`"
              disabled
            >
            <template v-else>
              <OaSelect
                v-if="!manualId"
                v-model="candidateSelectValue"
                class="w-full"
                size="md"
                :options="candidateSelectOptions"
              />
              <input
                v-else
                v-model="manualCandidateId"
                class="inp h-9 w-full text-[13px]"
                maxlength="20"
                placeholder="候选人 id（数字）"
              >
              <label class="mt-1.5 flex cursor-pointer items-center gap-1.5 text-[12px] text-ink-3">
                <input
                  v-model="manualId"
                  type="checkbox"
                  class="h-4 w-4 accent-accent"
                >
                直接填候选人 id
              </label>
            </template>
          </OaFormField>
          <OaFormField
            label="薪资文案"
            required
          >
            <input
              v-model="form.salaryText"
              class="inp h-9 w-full text-[13px]"
              maxlength="100"
              placeholder="给候选人看的一句话，如 月薪 12000 × 13 薪"
            >
          </OaFormField>
          <OaFormField
            label="薪资金额（月）"
            required
          >
            <input
              v-model="form.salaryAmount"
              class="inp h-9 w-full text-[13px]"
              maxlength="20"
              inputmode="decimal"
              placeholder="数字，0~999999.99，最多两位小数"
            >
          </OaFormField>
        </div>
      </OaModalCard>
      <OaModalCard
        title="日期与备注"
        :palette-index="1"
      >
        <div class="space-y-3.5">
          <div class="grid grid-cols-2 gap-3">
            <OaFormField
              label="预计入职日"
              required
            >
              <OaDateField
                v-model="form.entryDate"
                class="h-9 w-full text-[13px]"
              />
            </OaFormField>
            <OaFormField
              label="Offer 有效期"
              required
            >
              <OaDateField
                v-model="form.validUntil"
                class="h-9 w-full text-[13px]"
              />
            </OaFormField>
          </div>
          <OaFormField label="备注">
            <OaTextarea
              v-model="form.remark"
              maxlength="500"
              placeholder="发放说明、审批口径等（可空）"
            />
          </OaFormField>
        </div>
      </OaModalCard>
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
          <Save class="h-3.5 w-3.5" /> {{ busy ? '提交中…' : '保存' }}
        </button>
      </div>
    </template>
  </Drawer>
</template>
