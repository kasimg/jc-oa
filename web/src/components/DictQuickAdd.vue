<script setup lang="ts">
// 就地新增字典条目 (CT4 统一快捷入口; CT5 二期 T2): 挂在所有选字典的地方, 缺值不用跑去系统配置补。
// 服务面: 普通字典 (标识留空自动取两位号); keyed 型 (assetOrg/assetCat) 由 isKeyedDict 自动切必填模式
// (资产编号前两段直接取它, 照原站); coded 型 (payWay) 不可增删不挂。
// tag_project 三期翻案 F117: 二期「项目标签走标签管理轨 (标识符必填) 不挂本组件」判例已废 —— 标识可选,
// 行账锚标签分类组 (data/system TAG_CODE_CATS), 挂点 ProjNewModal/ProjEditDrawer 标签区。
// 权限闸 (T2): 后端 dict.add 独立点 ∨ 字典管理 dict 点任一 (前端纯映射 auth 判定, 不做推理);
// 校验/取号单源 biz/dict; 写路径 data/system appendDictValue (T2 起走 /system/dictAppend 独立点)。
import { computed, ref } from 'vue'
import { getActivePinia } from 'pinia'
import { Plus } from 'lucide-vue-next'
import { isKeyedDict } from '@/biz/dict'
import { appendDictValue } from '@/data/system'
import { useAuthStore } from '@/stores/auth'
import { submitWithToast, toast } from '@/stores/toast'
import { PT } from '@/permPoints'

const props = defineProps<{ code: string }>()
// 二参 = 最终落库的英文标识 (plain 留空自动取号后回带真实号); 三消费方只吃 name, 兼容不变
const emit = defineEmits<{ added: [name: string, code?: string] }>()

// 门户 main.ts 刻意不装 pinia (架构不变量); 无 active pinia 即门户形态, 快捷入口整体隐藏 —— 供应商本就无字典权限
const auth = getActivePinia() ? useAuthStore() : null
const keyed = computed(() => isKeyedDict(props.code))

const open = ref(false)
const name = ref('')
const key = ref('')
const err = ref('')
const saving = ref(false)

function cancel(): void {
  open.value = false
  name.value = ''
  key.value = ''
  err.value = ''
}

async function save(): Promise<void> {
  if (saving.value) return
  err.value = ''
  const t = name.value.trim()
  const k = key.value.trim()
  // 必填类前置校验行内红字 + toast 双落; 服务端拒因 (重名/撞码/取满) 走 submitWithToast 门面
  if (!t) err.value = '名称不能为空'
  else if (keyed.value && !k) err.value = '标识必填 —— 资产编号要用'
  if (err.value) {
    toast(err.value, 'err')
    return
  }
  saving.value = true
  let finalCode = k
  const ok = await submitWithToast(async () => {
    const row = await appendDictValue(props.code, t, k)
    finalCode = keyed.value ? k : (row.keys?.[row.values.length - 1] ?? k)
  }, `已添加「${t}」`)
  saving.value = false
  if (!ok) return
  emit('added', t, finalCode)
  cancel()
}
</script>

<template>
  <span
    v-if="auth?.hasAnyPoint([PT['dict.add'], PT['dict']])"
    class="inline-flex flex-wrap items-center gap-1.5"
  >
    <button
      v-if="!open"
      type="button"
      class="tag-chip cursor-pointer border-dashed text-ink-3 transition-colors hover:border-accent hover:text-accent"
      @click="open = true"
    >
      <Plus class="h-3 w-3" /> 新增
    </button>
    <template v-else>
      <input
        v-model="key"
        class="inp h-7 iw-s px-2 font-mono text-[12px]"
        maxlength="32"
        :placeholder="keyed ? '标识（必填）' : '标识（留空自动取号）'"
        aria-label="新条目的标识"
      >
      <input
        v-model="name"
        class="inp h-7 iw-s px-2 text-[12.5px]"
        placeholder="名称"
        aria-label="新条目的名称"
      >
      <button
        type="button"
        class="btn sm primary"
        :disabled="saving"
        @click="save"
      >
        {{ saving ? '保存中…' : '存' }}
      </button>
      <button
        type="button"
        class="btn sm"
        @click="cancel"
      >
        取消
      </button>
      <span
        v-if="err"
        class="text-[11.5px] font-semibold text-down"
      >{{ err }}</span>
    </template>
  </span>
</template>
