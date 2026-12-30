<script setup lang="ts">
// 打款公司 新增/编辑弹窗 — 对照 docs/shots/sync/sync-ref-system-payer-new.png / -payer-edit.png
// 简称=标识符: 新增必填+查重, 编辑态 disabled 不可改; 全称必填; 地址/电话可空
// 纯 mock 单源 (data/system 的 createPayCompany / updatePayCompany), 无后端写端点 → S 线
import { nextTick, reactive, ref, watch } from 'vue'
import { Check, X } from 'lucide-vue-next'
import Drawer from '@/components/Drawer.vue'
import { useFormDirty } from '@/composables/useFormDirty'
import { createPayCompany, updatePayCompany, type PayCompany } from '@/data/system'
import { toast } from '@/stores/toast'

const props = defineProps<{ open: boolean; company: PayCompany | null }>()
const emit = defineEmits<{ close: []; saved: [] }>()

const isEdit = (): boolean => !!props.company
const form = reactive({ short: '', full: '', addr: '', tel: '' })
const err = ref('')
const { isDirty } = useFormDirty(form, () => props.open)
const shortInp = ref<HTMLInputElement | null>(null)
const fullInp = ref<HTMLInputElement | null>(null)

watch(() => props.open, (o) => {
  if (!o) return
  const c = props.company
  Object.assign(form, c ? { short: c.short, full: c.full, addr: c.addr, tel: c.tel } : { short: '', full: '', addr: '', tel: '' })
  err.value = ''
})

async function save(): Promise<void> {
  err.value = ''
  // 必填聚合: 行内红字保留 + 一句 toast err + 聚焦首错 (T2 样板; 查重/标识符判定仍在数据层 payerNext 单源)
  const missing: string[] = []
  if (!form.short.trim()) missing.push('简称')
  if (!form.full.trim()) missing.push('全称')
  if (missing.length) {
    err.value = `请填写：${missing.join('、')}`
    toast(err.value, 'err')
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
    title="{{ company ? `编辑打款公司：${company.short}` : '新增打款公司' }}"
    :dirty="isDirty"
    @close="emit('close')"
  >
    <div class="mt-5 grid grid-cols-2 gap-4">
      <div>
        <label class="text-[12.5px] font-semibold text-ink-2">简称（标识符） <span class="text-down">*</span></label>
        <input
          ref="shortInp"
          v-model="form.short"
          class="inp mt-1.5 h-9 w-full text-[13px]"
          :disabled="isEdit()"
          placeholder="如 镇江嘉创"
        >
      </div>
      <div>
        <label class="text-[12.5px] font-semibold text-ink-2">全称 <span class="text-down">*</span></label>
        <input
          ref="fullInp"
          v-model="form.full"
          class="inp mt-1.5 h-9 w-full text-[13px]"
          placeholder="营业执照上的名称"
        >
      </div>
    </div>
    <div class="mt-4">
      <label class="text-[12.5px] font-semibold text-ink-2">地址</label>
      <input
        v-model="form.addr"
        class="inp mt-1.5 h-9 w-full text-[13px]"
      >
    </div>
    <div class="mt-4 iw-l">
      <label class="text-[12.5px] font-semibold text-ink-2">电话</label>
      <input
        v-model="form.tel"
        class="inp mt-1.5 h-9 w-full text-[13px]"
      >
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
          @click="save"
        >
          <Check class="h-3.5 w-3.5" /> 确定
        </button>
      </div>
    </template>
  </Drawer>
</template>
