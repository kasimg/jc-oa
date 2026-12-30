<script setup lang="ts">
// 组件工作台 · 按钮节 — 两形态铁律 (ADR 0021):
//   ① 标准钮 = 高 34 (表单档: Drawer / 卡片内) 图标+文字 + min-w 76 (文案长的自然延展, 不钉像素等宽);
//      高 36 = 筛选条档 (OaSelect md / 筛选行同排), 属筛选行输入族 —— 按钮本身用 34。
//   ② 行级操作钮 = 紧凑纯文字 .oa-row-act (去厚重外框、悬停显轻底、蓝/主/红语义字色), 默认同显 ≤2 项, 超出进「更多 ▾」。
// busy = 状态非形态: 图标不变、词面翻转、disabled, 不改尺寸不做转圈。
import { shallowRef } from 'vue'
import { ChevronDown, Download, Eraser, Eye, Plus, Save, Trash2 } from 'lucide-vue-next'
import { toast } from '@/stores/toast'

function ping(label: string): void {
  toast(`已点击「${label}」`, 'info')
}

// busy 忙态: 点击 → 「保存中…」 2s 后复原 —— 仓内唯一忙态形态 = disabled + 词面切换
const busy = shallowRef(false)
function fakeSave(): void {
  if (busy.value) return
  busy.value = true
  setTimeout(() => {
    busy.value = false
    toast('已保存（演示数据）')
  }, 2000)
}
</script>

<template>
  <section>
    <h3 class="text-[15px] font-bold text-ink">
      按钮
    </h3>
    <p class="mt-1 text-[12.5px] text-ink-3">
      标准钮 = 高 34 + 图标 + 文字 + min-w 76（文案长的自然延展）; 高 36 = 筛选条档（OaSelect md / 筛选行同排, 属筛选行输入族）。行级操作钮统一 = 紧凑纯文字 .oa-row-act（默认同显 ≤2 项，超出收进「更多 ▾」）。busy 是状态不是形态。
    </p>
    <div class="card card-pad mt-3 flex flex-col gap-4">
      <div>
        <div class="text-[11.5px] font-semibold text-ink-3">
          标准钮 · 语义六档（高 34 · 表单档；形态完全一致，只换色）
        </div>
        <div class="mt-2 flex flex-wrap items-center gap-2.5">
          <button
            class="btn primary"
            @click="ping('新增')"
          >
            <Plus class="h-[15px] w-[15px]" /> 新增
          </button>
          <button
            class="btn"
            @click="ping('导出全部')"
          >
            <Download class="h-4 w-4" /> 导出全部
          </button>
          <button
            class="btn blue"
            @click="ping('查看')"
          >
            <Eye class="h-4 w-4" /> 查看
          </button>
          <button
            class="btn warn"
            @click="ping('清空筛选')"
          >
            <Eraser class="h-4 w-4" /> 清空筛选
          </button>
          <button
            class="btn danger"
            @click="ping('删除')"
          >
            <Trash2 class="h-4 w-4" /> 删除
          </button>
          <button
            class="btn ghost"
            @click="ping('取消')"
          >
            取消
          </button>
        </div>
        <div class="mt-2 text-[11.5px] text-ink-3">
          「新增」两字 = 76（min 兜底）, 「导出全部」四字自然宽 —— 同排高度/圆角/内距一致才是对齐，等宽不是。ghost 只用于抽屉/弹窗「取消」位。
        </div>
        <div class="mt-1 text-[11.5px] text-ink-3">
          高 34 = 表单档（Drawer / 卡片内）；高 36 = 筛选条档（OaSelect md / 筛选行同排）—— 两者不是两个钮形态，只是高度档位；按钮本身用 34，36 档属筛选行输入族。
        </div>
      </div>
      <div>
        <div class="text-[11.5px] font-semibold text-ink-3">
          行级操作钮 · 紧凑纯文字（.oa-row-act，默认同显 ≤2 项）
        </div>
        <div class="mt-2 flex flex-wrap items-center gap-2.5">
          <button
            type="button"
            class="oa-row-act"
            @click="ping('行内 · 查看')"
          >
            查看
          </button>
          <button
            type="button"
            class="oa-row-act primary"
            @click="ping('行内 · 编辑')"
          >
            编辑
          </button>
          <button
            type="button"
            class="oa-row-act danger"
            @click="ping('行内 · 删除')"
          >
            删除
          </button>
          <button
            v-oa-tip="'已封账不可重算'"
            type="button"
            class="oa-row-act"
            disabled
          >
            重算
          </button>
          <button
            type="button"
            class="oa-row-act more"
            @click="ping('行内 · 更多')"
          >
            更多<ChevronDown
              class="h-3 w-3 shrink-0"
              aria-hidden="true"
            />
          </button>
          <span class="text-[11.5px] text-ink-3">表格行内默认 ≤2 常驻，超出进「更多 ▾」；禁用原因经 v-oa-tip 展示</span>
        </div>
      </div>
      <div>
        <div class="text-[11.5px] font-semibold text-ink-3">
          busy 忙态（点击演示：图标不变，只翻词面）
        </div>
        <div class="mt-2">
          <button
            class="btn primary"
            :disabled="busy"
            @click="fakeSave"
          >
            <Save class="h-4 w-4" /> {{ busy ? '保存中…' : '保存' }}
          </button>
        </div>
      </div>
      <div>
        <div class="text-[11.5px] font-semibold text-ink-3">
          横幅内嵌动作 = 唯一例外档（.btn.xs，不许用于页面/签级）
        </div>
        <div class="mt-2 flex flex-wrap items-center gap-2 rounded-[10px] border border-warn/30 bg-warn-soft px-3 py-2">
          <span class="text-[12.5px] font-semibold text-warn">有 3 份合同 30 天内到期</span>
          <button
            class="btn warn xs ml-auto"
            @click="ping('去处理')"
          >
            去处理
          </button>
        </div>
      </div>
    </div>
  </section>
</template>
