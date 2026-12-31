<script setup lang="ts">
// 新建字典类型弹窗 (CT1②) — 后端此前无任何新建类型端点 (V5 的 system:dict:create 是死点), 现挂现成 dict 写点
// 名称+编码两栏: 编码=bootstrap DICT 键名 (字母开头, 存量 payWay/customer_industry 同式), 保存后进字典列表可维护
// 写路径统一走 data/system 的 saveDictType: mock 轨本地 push, API 轨 await /api/system/dictTypeSave
import { nextTick, reactive, ref, watch } from 'vue'
import { Check, X } from 'lucide-vue-next'
import Drawer from '@/components/Drawer.vue'
import OaFormField from '@/components/OaFormField.vue'
import OaModalCard from '@/components/OaModalCard.vue'
import { useDialogForm } from '@/composables/useDialogForm'
import { useFormDirty } from '@/composables/useFormDirty'
import { saveDictType } from '@/data/system'
import { toast } from '@/stores/toast'

const props = defineProps<{ open: boolean }>()
const emit = defineEmits<{ close: []; saved: [] }>()

const form = reactive({ name: '', code: '' })
const { isDirty } = useFormDirty(form, () => props.open)
const nameInp = ref<HTMLInputElement | null>(null)
const codeInp = ref<HTMLInputElement | null>(null)

const { err, saving, reset: resetErr, run: save } = useDialogForm({
  // 前端校验落字段下方 + footer-hint, 不弹 toast (ADR 0025)
  validate: () => {
    const missing: string[] = []
    if (!form.name.trim()) missing.push('字典名称')
    if (!form.code.trim()) missing.push('字典编码')
    return missing.length ? `请填写：${missing.join('、')}` : ''
  },
  onInvalid: () => nextTick(() => (!form.name.trim() ? nameInp : codeInp).value?.focus()),
  act: () => saveDictType(form.name, form.code),
  after: () => {
    toast('字典类型已创建')
    emit('saved')
  },
  onError: (msg) => toast(msg, 'err'),
})

watch(() => props.open, (o) => {
  if (o) {
    Object.assign(form, { name: '', code: '' })
    resetErr()
  }
})
</script>

<template>
  <Drawer
    :open="open"
    size="sm"
    module="system"
    title="新建字典类型"
    :dirty="isDirty"
    :busy="saving"
    @close="emit('close')"
  >
    <OaModalCard body-class="grid grid-cols-2 gap-4">
      <OaFormField
        label="字典名称"
        required
        :error="err.includes('字典名称') ? '请填写字典名称' : ''"
      >
        <input
          ref="nameInp"
          v-model="form.name"
          class="inp h-9 w-full text-[13px]"
          placeholder="如 教育程度"
          aria-label="字典名称"
        >
      </OaFormField>
      <OaFormField
        label="字典编码"
        required
        :error="err.includes('字典编码') ? '请填写字典编码' : ''"
      >
        <input
          ref="codeInp"
          v-model="form.code"
          class="inp h-9 w-full font-mono text-[13px]"
          placeholder="如 eduLevel"
          aria-label="字典编码"
        >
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
          @click="emit('close')"
        >
          <X class="h-3.5 w-3.5" /> 取消
        </button>
        <button
          class="btn primary"
          :disabled="saving"
          @click="save"
        >
          <Check class="h-3.5 w-3.5" /> {{ saving ? '提交中…' : '确定' }}
        </button>
      </div>
    </template>
  </Drawer>
</template>
