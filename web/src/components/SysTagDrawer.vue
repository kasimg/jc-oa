<script setup lang="ts">
// 标签维护抽屉 (右侧 drawer) — 照 SRC pages/System.vue:593-620 + biz/dict.js 标签段 (F117, diff-R16 §7)
// 每个标签 = 标识符 (必填、唯一、一经保存不能改) + 名称 (随时能改); 改名保存后立刻生效 ——
// 挂着旧名字的项目与供应商一起换过来; 已挂上的标签不能删 (行尾「N 处在用」badge + 删除拦截)。
// 写路径走 data/system 的 saveTagVals (L04① 起接 /system/tagSave: 名称与标识符一并落库, 刷新后不再退回序号占位)
import { computed, ref, watch } from 'vue'
import { Plus, Save, X } from 'lucide-vue-next'
import Drawer from '@/components/Drawer.vue'
import OaModalCard from '@/components/OaModalCard.vue'
import { useFormDirty } from '@/composables/useFormDirty'
import { PROJECTS } from '@/data/projects'
import { SUPPLIERS } from '@/data/suppliers'
import { SYS_TAG_GROUPS, saveTagVals } from '@/data/system'
import { toast } from '@/stores/toast'
import {
  renameTagsOn,
  tagEditRows,
  tagRemoveWhy,
  tagRenames,
  tagUsage,
  tagsNext,
  type TagEditRow,
} from '@/biz/tags'

const props = defineProps<{ open: boolean; cat: string | null }>()
const emit = defineEmits<{ close: []; saved: [msg: string] }>()

const trows = ref<TagEditRow[]>([])
const err = ref('')
const { isDirty } = useFormDirty(
  () => ({ rows: trows.value.map((r) => ({ v: r.v, t: r.t })) }),
  () => props.open && !!props.cat,
)
const usage = computed(() => tagUsage(PROJECTS, SUPPLIERS))

watch(() => [props.open, props.cat] as const, () => {
  if (!props.open || !props.cat) return
  err.value = ''
  trows.value = tagEditRows(SYS_TAG_GROUPS.find((g) => g.name === props.cat)?.values ?? [])
})

/** 新增一行给一个还没被占用的数字标识符，与历史数据「用序号代替」同一个口径 */
function addTag(): void {
  const used = new Set(trows.value.map((x) => String(x.v).toLowerCase()))
  let n = trows.value.length + 1
  while (used.has(String(n))) n++
  trows.value.push({ v: String(n), t: '', was: '', wasV: '' })
}
function dropTag(i: number): void {
  const r = trows.value[i]
  if (!r) return
  const why = tagRemoveWhy(r.was, usage.value)
  if (why) {
    err.value = why
    return
  }
  trows.value.splice(i, 1)
}
async function save(): Promise<void> {
  if (!props.cat) return
  err.value = ''
  const next = tagsNext(trows.value)
  if (typeof next === 'string') {
    err.value = next
    return
  }
  const renames = tagRenames(trows.value)
  try {
    await saveTagVals(props.cat, next)
  } catch (e) {
    err.value = e instanceof Error ? e.message : String(e)
    toast(err.value, 'err')
    return
  }
  // 改名立刻生效: 项目与供应商身上存的是名称, 挂着旧名字的一起换过来
  let np = 0
  let ns = 0
  for (const p of PROJECTS) {
    const tags = renameTagsOn(p, renames)
    if (tags) {
      p.tags = tags
      np++
    }
  }
  for (const s of SUPPLIERS) {
    const tags = renameTagsOn(s, renames)
    if (tags) {
      s.tags = tags
      ns++
    }
  }
  // 成败双落: toast 即时回执, msg 仍经 saved 交父页提示条留存 (T2 样板)
  const msg = `「${props.cat}」已保存${np || ns ? `，改名已同步到 ${np} 个项目、${ns} 个供应商` : ''}`
  toast(msg)
  emit('saved', msg)
}
</script>

<template>
  <!-- 壳收编通用高密居中弹窗 (ADR 0023): 宽 sm / z-50 缺省 / 滚动统一归壳 -->
  <Drawer
    v-if="open && cat"
    :open="open"
    module="system"
    :title="`维护标签：${cat}`"
    size="sm"
    :dirty="isDirty"
    @close="emit('close')"
  >
    <OaModalCard>
      <div class="mb-1.5 flex items-center gap-2.5">
        <span class="w-[140px] shrink-0 text-[12.5px] font-semibold text-ink-2">标识符</span>
        <span class="flex-1 text-[12.5px] font-semibold text-ink-2">名称</span>
        <span class="w-[74px] shrink-0" />
      </div>

      <div
        v-for="(r, i) in trows"
        :key="i"
        class="mb-2.5 flex items-center gap-2.5"
      >
        <input
          v-model="r.v"
          class="inp h-9 iw-s shrink-0 font-mono text-[13px] disabled:cursor-not-allowed disabled:opacity-55"
          maxlength="32"
          placeholder="如 IMG"
          :disabled="!!r.wasV"
          :aria-label="`第 ${i + 1} 个标签的标识符`"
        >
        <input
          v-model="r.t"
          class="inp h-9 flex-1 text-[13px]"
          placeholder="名称"
          :aria-label="`第 ${i + 1} 个标签的名称`"
        >
        <span
          v-if="r.was && usage.get(r.was)"
          class="badge plain w-[74px] shrink-0 text-center text-ink-3"
        >{{ usage.get(r.was) }} 处在用</span>
        <button
          v-else
          class="btn sm danger w-[74px] shrink-0"
          @click="dropTag(i)"
        >
          删除
        </button>
      </div>
      <button
        class="btn sm mt-1"
        @click="addTag"
      >
        <Plus class="h-[14px] w-[14px]" /> 新增标签
      </button>
    </OaModalCard>

    <template
      v-if="err"
      #footer-hint
    >
      <span class="text-[12px] font-semibold text-down">{{ err }}</span>
    </template>

    <template #footer>
      <div class="flex items-center justify-end gap-2">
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
          <Save class="h-3.5 w-3.5" /> 保存
        </button>
      </div>
    </template>
  </Drawer>
</template>
