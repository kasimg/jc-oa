<script setup lang="ts">
// 候选人建档/编辑弹窗 — 照 coding-write-modal 钦定模板
// 字段面照 RecruitmentCandidateSaveRequest 实有键 (姓名/手机/意向职位/挂靠职位/渠道/备注/投递日期)。
// 建档恒 30 待初筛 + 编辑不碰状态列 (档位只经「流转状态」动作改, 表单里没有状态字段);
// 手机 11 位闸 (REC-1011)、同渠道同手机撞档 (REC-1012)、停用渠道拒挂 (REC-1004)、
// 投递日期格式 (REC-1040)、职位挂靠闸 (无扩展档 REC-1057 / 停招拒新挂 REC-1055)
// 以后端原句为准, 前端只做必填薄预检。职位下拉吃 REC_JOB_OPTIONS (本域职位读面的窄派生)。
import { computed, reactive, ref, watch } from 'vue'
import { Save, X } from 'lucide-vue-next'
import Drawer from '@/components/Drawer.vue'
import OaDateField from '@/components/OaDateField.vue'
import OaSelect from '@/components/OaSelect.vue'
import OaTextarea from '@/components/OaTextarea.vue'
import { useFormDirty } from '@/composables/useFormDirty'
import {
  REC_CHANNELS, REC_JOB_OPTIONS, saveRecruitmentCandidate,
  type RecruitmentCandidateForm, type RecruitmentCandidateRow,
} from '@/data/recruitment'
import { submitWithToast } from '@/stores/toast'

const props = defineProps<{
  /** 打开时的编辑对象行 (列表行回传); null = 建档 */
  editRow?: RecruitmentCandidateRow | null
}>()
const emit = defineEmits<{ saved: [] }>()
const open = defineModel<boolean>('open', { default: false })
const busy = ref(false)

const EMPTY: RecruitmentCandidateForm = {
  id: '', name: '', mobile: '', intentPosition: '', positionId: '', channelId: '', remark: '', applyDate: '',
}
const form = reactive<RecruitmentCandidateForm>({ ...EMPTY })
const { isDirty } = useFormDirty(form, open)

watch(() => props.editRow, (row) => {
  if (row) {
    Object.assign(form, {
      id: row.id,
      name: row.name,
      mobile: row.mobile,
      intentPosition: row.intentPosition,
      positionId: row.positionId,
      channelId: row.channelId,
      remark: row.remark,
      applyDate: row.applyDate,
    })
  } else {
    Object.assign(form, EMPTY)
  }
}, { immediate: true })

/**
 * 渠道候选 = 启用渠道; 编辑时若原渠道已停用, 把原渠道也留在选项里 ——
 * 不换挂它时后端不拦 (REC-1004 只拦新挂/换挂), 从选项里抹掉反而没法原样保存。
 */
const channelOptions = computed(() => {
  const currentId = form.id ? form.channelId : ''
  return REC_CHANNELS
    .filter((c) => c.enabled || c.id === currentId)
    .map((c) => ({ id: c.id, name: c.name, enabled: c.enabled }))
})

/** 职位候选同口径: 在招职位 + 编辑时保留原挂靠 (停招职位续编辑不拦, REC-1055 只拒新挂/换挂) */
const jobOptions = computed(() => {
  const currentId = form.id ? form.positionId : ''
  return REC_JOB_OPTIONS
    .filter((j) => j.recruiting || j.positionId === currentId)
    .map((j) => ({
      positionId: j.positionId,
      label: `${j.title || j.positionName}（${j.positionName}）${j.recruiting ? '' : ' 已停招'}`,
    }))
})

// 两下拉换装 OaSelect (2026-11-05 全仓统一刀): 头部空值槽词面照原 option
// (「不挂靠（仅意向职位文本）」= 不挂靠语义存 '' 真值; 渠道停用标注照搬)
const positionSelectOpts = computed(() => [
  { v: '', t: '不挂靠（仅意向职位文本）' },
  ...jobOptions.value.map((j) => ({ v: j.positionId, t: j.label })),
])
const channelSelectOpts = computed(() => [
  { v: '', t: '请选择渠道' },
  ...channelOptions.value.map((c) => ({ v: c.id, t: c.enabled ? c.name : `${c.name}（已停用）` })),
])

async function save(): Promise<void> {
  if (busy.value) return
  busy.value = true
  const okMsg = form.id ? '候选人已保存' : '候选人已建档'
  if (await submitWithToast(() => saveRecruitmentCandidate({ ...form }), okMsg)) {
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
    :title="form.id ? '编辑候选人' : '候选人建档'"
    :dirty="isDirty"
    :busy="busy"
    @close="open = false"
  >
    <div class="mt-4 space-y-3.5">
      <div>
        <label class="mb-1.5 block text-[12.5px] font-semibold text-ink">姓名<span class="text-down">*</span></label>
        <input
          v-model="form.name"
          class="inp h-9 w-full text-[13px]"
          maxlength="100"
          placeholder="候选人姓名"
        >
      </div>
      <div>
        <label class="mb-1.5 block text-[12.5px] font-semibold text-ink">手机号<span class="text-down">*</span></label>
        <input
          v-model="form.mobile"
          class="inp h-9 w-full text-[13px]"
          maxlength="20"
          placeholder="11 位手机号"
        >
      </div>
      <div>
        <label class="mb-1.5 block text-[12.5px] font-semibold text-ink">意向职位<span class="text-down">*</span></label>
        <input
          v-model="form.intentPosition"
          class="inp h-9 w-full text-[13px]"
          maxlength="100"
          placeholder="如 实施工程师"
        >
      </div>
      <div>
        <label class="mb-1.5 block text-[12.5px] font-semibold text-ink">挂靠招聘职位</label>
        <OaSelect
          v-model="form.positionId"
          class="w-full"
          size="md"
          :options="positionSelectOpts"
        />
      </div>
      <div>
        <label class="mb-1.5 block text-[12.5px] font-semibold text-ink">投递渠道<span class="text-down">*</span></label>
        <OaSelect
          v-model="form.channelId"
          class="w-full"
          size="md"
          :options="channelSelectOpts"
        />
      </div>
      <div>
        <label class="mb-1.5 block text-[12.5px] font-semibold text-ink">投递日期</label>
        <OaDateField
          v-model="form.applyDate"
          class="h-9 iw-m text-[13px]"
        />
      </div>
      <div>
        <label class="mb-1.5 block text-[12.5px] font-semibold text-ink">备注</label>
        <OaTextarea
          v-model="form.remark"
          maxlength="500"
          placeholder="来源沟通要点等（可空）"
        />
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
