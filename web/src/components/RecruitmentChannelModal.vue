<script setup lang="ts">
// 招聘渠道新增/编辑弹窗 — 照 coding-write-modal 钦定模板 (Drawer 壳 + data 只抛异常 + submitWithToast 收口)
// 字段面照 RecruitmentChannelSaveRequest 实有键 (名称 + 启停 + 排序; 颜色列/外部站点对接一期不做)。
// 名称未删行内唯一 (REC-1002)、排序值域 0~9999 (REC-1003) 以后端原句为准, 前端只做必填薄预检。
import { reactive, ref, watch } from 'vue'
import { Save, X } from 'lucide-vue-next'
import Drawer from '@/components/Drawer.vue'
import OaFormField from '@/components/OaFormField.vue'
import OaModalCard from '@/components/OaModalCard.vue'
import { useFormDirty } from '@/composables/useFormDirty'
import { saveRecruitmentChannel, type RecruitmentChannelForm, type RecruitmentChannelRow } from '@/data/recruitment'
import { submitWithToast } from '@/stores/toast'

const props = defineProps<{
  /** 打开时的编辑对象行 (列表行回传); null = 新增 */
  editRow?: RecruitmentChannelRow | null
}>()
const emit = defineEmits<{ saved: [] }>()
const open = defineModel<boolean>('open', { default: false })
const busy = ref(false)

const EMPTY: RecruitmentChannelForm = { id: '', name: '', enabled: true, sortOrder: 0 }
const form = reactive<RecruitmentChannelForm>({ ...EMPTY })
const { isDirty } = useFormDirty(form, open)

watch(() => props.editRow, (row) => {
  if (row) Object.assign(form, { id: row.id, name: row.name, enabled: row.enabled, sortOrder: row.sortOrder })
  else Object.assign(form, EMPTY)
}, { immediate: true })

async function save(): Promise<void> {
  if (busy.value) return
  busy.value = true
  const okMsg = form.id ? '招聘渠道已保存' : '招聘渠道已新建'
  if (await submitWithToast(() => saveRecruitmentChannel({ ...form }), okMsg)) {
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
    :title="form.id ? '编辑招聘渠道' : '新建招聘渠道'"
    :dirty="isDirty"
    :busy="busy"
    @close="open = false"
  >
    <OaModalCard>
      <div class="space-y-3.5">
        <OaFormField
          label="渠道名称"
          required
        >
          <input
            v-model="form.name"
            class="inp h-9 w-full text-[13px]"
            maxlength="100"
            placeholder="如 内推"
          >
        </OaFormField>
        <OaFormField label="排序值">
          <input
            v-model.number="form.sortOrder"
            class="inp h-9 iw-s text-[13px]"
            type="number"
            min="0"
            max="9999"
          >
        </OaFormField>
        <label class="flex cursor-pointer items-center gap-2 text-[13px] text-ink">
          <input
            v-model="form.enabled"
            type="checkbox"
            class="h-4 w-4 accent-accent"
          >
          启用该渠道
        </label>
      </div>
    </OaModalCard>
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
