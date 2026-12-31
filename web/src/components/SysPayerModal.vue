<script setup lang="ts">
// 打款公司 新增/编辑弹窗 — 对照 docs/shots/sync/sync-ref-system-payer-new.png / -payer-edit.png
// 简称=标识符: 新增必填+查重, 编辑态 disabled 不可改; 全称必填; 地址/电话可空
// 纯 mock 单源 (data/system 的 createPayCompany / updatePayCompany), 无后端写端点 → S 线
import { nextTick, reactive, ref, watch } from 'vue'
import { Check, X } from 'lucide-vue-next'
import Drawer from '@/components/Drawer.vue'
import OaFormField from '@/components/OaFormField.vue'
import OaModalCard from '@/components/OaModalCard.vue'
import { useFormDirty } from '@/composables/useFormDirty'
import { createPayCompany, updatePayCompany, type PayCompany } from '@/data/system'
import { toast } from '@/stores/toast'

const props = defineProps<{ open: boolean; company: PayCompany | null }>()
const emit = defineEmits<{ close: []; saved: [] }>()

const isEdit = (): boolean => !!props.company
const form = reactive({ short: '', full: '', addr: '', tel: '' })
const err = ref('')
const fErr = reactive({ short: '', full: '' })
const { isDirty } = useFormDirty(form, () => props.open)
const shortInp = ref<HTMLInputElement | null>(null)
const fullInp = ref<HTMLInputElement | null>(null)

watch(() => props.open, (o) => {
  if (!o) return
  const c = props.company
  Object.assign(form, c ? { short: c.short, full: c.full, addr: c.addr, tel: c.tel } : { short: '', full: '', addr: '', tel: '' })
  err.value = ''
  fErr.short = ''
  fErr.full = ''
})

async function save(): Promise<void> {
  err.value = ''
  fErr.short = ''
  fErr.full = ''
  // 必填聚合: 字段下方红字 + #footer-hint + 聚焦首错 (查重/标识符判定仍在数据层 payerNext 单源)
  const missing: string[] = []
  if (!form.short.trim()) { missing.push('简称'); fErr.short = '请填写简称' }
  if (!form.full.trim()) { missing.push('全称'); fErr.full = '请填写全称' }
  if (missing.length) {
    err.value = `请填写：${missing.join('、')}`
    nextTick(() => (!form.short.trim() ? shortInp : fullInp).value?.focus())
    return
  }
  try {
    if (props.company) await updatePayCompany(props.company.short, form)
    else await createPayCompany(form)
    toast(isEdit() ? '打款公司已保存' : '打款公司已创建')
    emit('saved')
  } catch (e) {
    err.value = e instanceof Error ? e.message : String(e)
    toast(err.value, 'err')
  }
}
</script>

<template>
  <Drawer
    :open="open"
    size="sm"
    :title="company ? `编辑打款公司：${company.short}` : '新增打款公司'"
    module="finance"
    :dirty="isDirty"
    @close="emit('close')"
  >
    <OaModalCard>
      <div class="grid grid-cols-1 gap-x-4 gap-y-3 sm:grid-cols-2">
        <OaFormField
          label="简称（标识符）"
          required
          :error="fErr.short"
        >
          <input
            ref="shortInp"
            v-model="form.short"
            class="inp h-9 w-full text-[13px]"
            :disabled="isEdit()"
            placeholder="如 镇江嘉创"
          >
        </OaFormField>
        <OaFormField
          label="全称"
          required
          :error="fErr.full"
        >
          <input
            ref="fullInp"
            v-model="form.full"
            class="inp h-9 w-full text-[13px]"
            placeholder="营业执照上的名称"
          >
        </OaFormField>
        <OaFormField
          label="地址"
          span="full"
        >
          <input
            v-model="form.addr"
            class="inp h-9 w-full text-[13px]"
          >
        </OaFormField>
        <OaFormField
          label="电话"
          span="full"
        >
          <input
            v-model="form.tel"
            class="inp h-9 w-full text-[13px]"
          >
        </OaFormField>
      </div>
    </OaModalCard>

    <template #footer>
      <div class="flex justify-end gap-2">
        <button
          class="btn"
          @click="emit('close')"
        >
          <X class="h-3.5 w-3.5" /> 取消
        </button>
        <button
          class="btn primary"
          @click="save"
        >
          <Check class="h-3.5 w-3.5" /> 确定
        </button>
      </div>
    </template>
    <template
      v-if="err"
      #footer-hint
    >
      <span class="text-down">{{ err }}</span>
    </template>
  </Drawer>
</template>
