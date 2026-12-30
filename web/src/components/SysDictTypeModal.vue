<script setup lang="ts">
// 新建字典类型弹窗 (CT1②) — 后端此前无任何新建类型端点 (V5 的 system:dict:create 是死点), 现挂现成 dict 写点
// 名称+编码两栏: 编码=bootstrap DICT 键名 (字母开头, 存量 payWay/customer_industry 同式), 保存后进字典列表可维护
// 写路径统一走 data/system 的 saveDictType: mock 轨本地 push, API 轨 await /api/system/dictTypeSave
import { nextTick, reactive, ref, watch } from 'vue'
import { Check, X } from 'lucide-vue-next'
import Drawer from '@/components/Drawer.vue'
import { useFormDirty } from '@/composables/useFormDirty'
import { saveDictType } from '@/data/system'
import { toast } from '@/stores/toast'

const props = defineProps<{ open: boolean }>()
const emit = defineEmits<{ close: []; saved: [] }>()

const form = reactive({ name: '', code: '' })
const err = ref('')
const saving = ref(false)
const { isDirty } = useFormDirty(form, () => props.open)
const nameInp = ref<HTMLInputElement | null>(null)
const codeInp = ref<HTMLInputElement | null>(null)

watch(() => props.open, (o) => {
  if (o) {
    Object.assign(form, { name: '', code: '' })
    err.value = ''
  }
})

async function save(): Promise<void> {
  if (saving.value) return
  err.value = ''
  // 必填聚合: 行内红字保留 + 一句 toast err + 聚焦首错 (T2 样板; 编码格式/查重判定仍在数据层单源)
  const missing: string[] = []
  if (!form.name.trim()) missing.push('字典名称')
  if (!form.code.trim()) missing.push('字典编码')
  if (missing.length) {
    err.value = `请填写：${missing.join('、')}`
    toast(err.value, 'err')
    nextTick(() => (!form.name.trim() ? nameInp : codeInp).value?.focus())
    return
  }
  saving.value = true
  try {
    await saveDictType(form.name, form.code)
    toast('字典类型已创建')
    emit('saved')
  } catch (e) {
    err.value = e instanceof Error ? e.message : String(e)
    toast(err.value, 'err')
  } finally {
    saving.value = false
  }
}
</script>

<template>
  <Drawer
    :open="open"
    size="sm"
    title="新建字典类型"
    :dirty="isDirty"
    :busy="saving"
    @close="emit('close')"
  >
    <div class="mt-5 grid grid-cols-2 gap-4">
      <div>
        <label class="text-[12.5px] font-semibold text-ink-2">字典名称 <span class="text-down">*</span></label>
        <input
          ref="nameInp"
          v-model="form.name"
          class="inp mt-1.5 h-9 w-full text-[13px]"
          placeholder="如 教育程度"
          aria-label="字典名称"
        >
      </div>
      <div>
        <label class="text-[12.5px] font-semibold text-ink-2">字典编码 <span class="text-down">*</span></label>
        <input
          ref="codeInp"
          v-model="form.code"
          class="inp mt-1.5 h-9 w-full font-mono text-[13px]"
          placeholder="如 eduLevel"
          aria-label="字典编码"
        >
      </div>
    </div>
    <div
      v-if="err"
      class="mt-3 text-[12.5px] font-semibold text-down"
    >
      {{ err }}
    </div>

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
