<script setup lang="ts">
// 控件库弹层 (刀2 表单画布「＋添加控件」): 两页签 —— 通用控件九件 (点选即加; 多实例刀:
// 同型可重复加, 仅金额/假期类型恒单例已加即禁, 组件自带同键禁用) 与业务组件 19 个分组 (一模板仅一组件: 预设行恒定不可换, 自定义行未绑可
// 绑 / 已绑须先解绑)。只出候选与动作, 草稿状态在父级 ApprovalFormCanvas。
import { computed, ref } from 'vue'
import { Check, X } from 'lucide-vue-next'
import Drawer from '@/components/Drawer.vue'
import {
  APPROVAL_COMPONENTS, APPROVAL_COMPONENT_GROUPS, APPROVAL_CTRL_POOL, APPROVAL_TEMPLATES,
  ctrlPoolFor, ctrlTypeId, ctrlRepeatable,
  type ApprovalComponentField,
} from '@/data/approval'

const props = defineProps<{
  open: boolean
  /** 草稿态生效组件键 (null = 无; 决定业务页签可用态与通用页签自带键禁用) */
  component: string | null
  /** 预设行组件恒定 (业务页签只读) */
  preset: boolean
  /** 模板类型码 (内置型候选减四件, 见 ctrlPoolFor) */
  formType: number
  /** 草稿已加通用控件 */
  controls: string[]
  /** 生效组件字段能力表 (自带同键判定: leaveType/note) */
  fields: ApprovalComponentField[]
}>()

const emit = defineEmits<{
  'update:open': [v: boolean]
  /** 点选通用控件 (父级去重入清单) */
  'add-control': [key: string]
  /** 点选业务组件 (可用态已在本层闸, 父级落草稿) */
  attach: [key: string]
}>()

const tab = ref<'ctrl' | 'comp'>('ctrl')

const fieldKeys = computed(() => new Set(props.fields.map((f) => f.key)))

/** 通用页签条目态: added 已加 (可重复型仍可再加, 显示已加个数) / builtin 组件自带同键 /
 *  idle 可加; 单例型已加即禁。biz 条目 (project/coAccount) 归业务页签 (段 B) */
const poolItems = computed(() => ctrlPoolFor(props.formType).filter((c) => !c.biz).map((c) => {
  const used = props.controls.filter((k) => ctrlTypeId(k) === c.key).length
  return { ...c, added: used > 0, used, repeatable: ctrlRepeatable(c.key),
    builtin: fieldKeys.value.has(c.key) }
}))

/** 业务页签「选择控件」组 (段 B 业务组件控件: project/coAccount —— 进控件池但 UI 归
 *  业务页签; 点选即加走 add-control, 一模板各一处) */
const bizPoolItems = computed(() => APPROVAL_CTRL_POOL.filter((c) => c.biz).map((c) => {
  const used = props.controls.filter((k) => ctrlTypeId(k) === c.key).length
  return { ...c, added: used > 0, used, repeatable: ctrlRepeatable(c.key),
    builtin: fieldKeys.value.has(c.key) }
}))

/** 业务页签条目态: bound 已绑 / locked 不可选 (预设行恒锁; 自定义已绑须先解绑) / idle 可绑;
 *  退役组件隐藏 (V279 只影响可见候选; 模板行未拉到 = 不隐藏, 避免首屏误藏) */
const compItems = computed(() => APPROVAL_COMPONENTS
  .filter((c) => APPROVAL_TEMPLATES[String(c.code)]?.retired !== true)
  .map((c) => ({
    ...c,
    bound: props.component === c.key,
    locked: props.preset || (!!props.component && props.component !== c.key),
  })))

/** 业务组件按组挂载 (compItems 只过滤一次, 模板不再按组 filter) */
const compGroups = computed(() => APPROVAL_COMPONENT_GROUPS.map((g) => ({
  ...g,
  items: compItems.value.filter((x) => x.group === g.key),
})))

function onPoolClick(key: string, added: boolean, builtin: boolean, repeatable: boolean): void {
  if (builtin || (added && !repeatable)) return
  emit('add-control', key)
}

function onCompClick(key: string, locked: boolean, bound: boolean): void {
  if (locked || bound) return
  emit('attach', key)
}
</script>

<template>
  <Drawer
    :open="props.open"
    size="sm"
    title="添加控件"
    @close="emit('update:open', false)"
  >
    <div class="mt-4">
      <div class="flex items-center gap-2">
        <button
          class="rounded-[8px] px-2.5 py-1 text-[12px] transition"
          :class="tab === 'ctrl' ? 'bg-accent-soft font-semibold text-accent' : 'text-ink-2 hover:text-ink'"
          @click="tab = 'ctrl'"
        >
          通用控件
        </button>
        <button
          class="rounded-[8px] px-2.5 py-1 text-[12px] transition"
          :class="tab === 'comp' ? 'bg-accent-soft font-semibold text-accent' : 'text-ink-2 hover:text-ink'"
          @click="tab = 'comp'"
        >
          业务组件
        </button>
      </div>

      <!-- 通用控件页签 (九件; 点选即加) -->
      <div
        v-if="tab === 'ctrl'"
        class="mt-3 grid grid-cols-2 gap-2"
      >
        <button
          v-for="c in poolItems"
          :key="c.key"
          class="flex items-center justify-between rounded-[10px] border px-3 py-2.5 text-left text-[12.5px] transition"
          :class="c.builtin || (c.added && !c.repeatable)
            ? 'cursor-not-allowed border-line bg-panel-2/60 text-ink-3'
            : 'border-line text-ink hover:border-accent hover:bg-accent-soft'"
          @click="onPoolClick(c.key, c.added, c.builtin, c.repeatable)"
        >
          <span>
            {{ c.defaultName }}
            <span
              v-if="c.builtin || c.added"
              class="ml-1 text-[10.5px]"
            >{{ c.builtin ? '已随组件自带' : c.added && !c.repeatable ? '已添加' : `已加 ${c.used} 个` }}</span>
          </span>
          <Check
            v-if="c.builtin || c.added"
            class="h-3.5 w-3.5 text-ink-3"
          />
        </button>
      </div>

      <!-- 业务组件页签 (段 B 业务控件组 + 19 组件分组; 组件一模板仅一, 控件点选即加) -->
      <div
        v-else
        class="mt-3 space-y-3"
      >
        <div>
          <p class="mb-1.5 text-[11.5px] font-semibold text-ink-2">
            选择控件（绑业务实体，点选即加）
          </p>
          <div class="grid grid-cols-2 gap-2">
            <button
              v-for="c in bizPoolItems"
              :key="c.key"
              class="flex items-center justify-between rounded-[10px] border px-3 py-2.5 text-left text-[12.5px] transition"
              :class="c.builtin || (c.added && !c.repeatable)
                ? 'cursor-not-allowed border-line bg-panel-2/60 text-ink-3'
                : 'border-line text-ink hover:border-accent hover:bg-accent-soft'"
              @click="onPoolClick(c.key, c.added, c.builtin, c.repeatable)"
            >
              <span>
                {{ c.defaultName }}
                <span
                  v-if="c.builtin || c.added"
                  class="ml-1 text-[10.5px]"
                >{{ c.builtin ? '已随组件自带' : c.added ? '已添加' : '' }}</span>
              </span>
              <Check
                v-if="c.builtin || c.added"
                class="h-3.5 w-3.5 text-ink-3"
              />
            </button>
          </div>
        </div>
        <div
          v-for="g in compGroups"
          :key="g.key"
        >
          <p class="mb-1.5 text-[11.5px] font-semibold text-ink-2">
            {{ g.label }}
          </p>
          <div class="grid grid-cols-2 gap-2">
            <button
              v-for="c in g.items"
              :key="c.key"
              class="flex items-center justify-between rounded-[10px] border px-3 py-2.5 text-left text-[12.5px] transition"
              :class="c.bound
                ? 'border-accent bg-accent-soft font-semibold text-accent'
                : c.locked
                  ? 'cursor-not-allowed border-line bg-panel-2/60 text-ink-3'
                  : 'border-line text-ink hover:border-accent hover:bg-accent-soft'"
              :title="c.entryNote"
              @click="onCompClick(c.key, c.locked, c.bound)"
            >
              <span>
                {{ c.name }}
                <span
                  v-if="c.bound"
                  class="ml-1 text-[10.5px]"
                >已绑定</span>
                <span
                  v-else-if="c.locked"
                  class="ml-1 text-[10.5px]"
                >先解绑再换</span>
              </span>
              <Check
                v-if="c.bound"
                class="h-3.5 w-3.5"
              />
            </button>
          </div>
        </div>
      </div>
    </div>
    <template #footer>
      <div class="flex justify-end">
        <button
          class="btn"
          @click="emit('update:open', false)"
        >
          <X class="h-3.5 w-3.5" /> 关闭
        </button>
      </div>
    </template>
  </Drawer>
</template>
