// @vitest-environment jsdom
import { afterEach, describe, expect, it, vi } from 'vitest'
import { createApp, defineComponent, h, nextTick, ref } from 'vue'
import {
  computeViewportPopoverPosition,
  useViewportPopover,
} from '@/composables/useViewportPopover'
import Drawer from '@/components/Drawer.vue'
import OaSelect from '@/components/OaSelect.vue'
import MultiSelect from '@/components/MultiSelect.vue'

function rect(top: number, left: number, width: number, height: number): DOMRect {
  return {
    top,
    left,
    width,
    height,
    right: left + width,
    bottom: top + height,
    x: left,
    y: top,
    toJSON: () => ({}),
  } as DOMRect
}

describe('computeViewportPopoverPosition', () => {
  it('下方空间充足时向下展开并贴合触发框下缘', () => {
    const pos = computeViewportPopoverPosition(
      rect(100, 120, 180, 36),
      { width: 180, height: 240 },
      { width: 1280, height: 800 },
      { matchWidth: true, gap: 4, edge: 8, maxHeight: 240, zIndex: 80 },
    )
    expect(pos.up).toBe(false)
    expect(pos.style.position).toBe('fixed')
    expect(pos.style.top).toBe('140px')
    expect(pos.style.bottom).toBe('auto')
    expect(pos.style.left).toBe('120px')
    expect(pos.style.width).toBe('180px')
    expect(pos.style.zIndex).toBe(80)
  })

  it('下方空间不足且上方更充裕时自动向上翻转并紧贴触发框上缘', () => {
    const pos = computeViewportPopoverPosition(
      rect(680, 120, 200, 36),
      { width: 200, height: 240 },
      { width: 1280, height: 800 },
      { matchWidth: true, gap: 4, edge: 8, maxHeight: 240, zIndex: 80 },
    )
    expect(pos.up).toBe(true)
    expect(pos.style.position).toBe('fixed')
    expect(pos.style.bottom).toBe('124px') // 800 - 680 + 4
    expect(pos.style.top).toBe('auto')
    expect(pos.style.left).toBe('120px')
    expect(pos.style.width).toBe('200px')
  })

  it('右侧靠近视口边缘时自动左移防止溢出', () => {
    const pos = computeViewportPopoverPosition(
      rect(100, 1100, 160, 36),
      { width: 280, height: 200 },
      { width: 1280, height: 800 },
      { gap: 4, edge: 8 },
    )
    expect(pos.style.left).toBe('992px') // 1280 - 280 - 8
  })

  it('上下空间均小于 maxHeight 时按较大一侧限高防止超出视口', () => {
    const pos = computeViewportPopoverPosition(
      rect(180, 100, 160, 36),
      { width: 160, height: 240 },
      { width: 1280, height: 320 },
      { gap: 4, edge: 8, maxHeight: 240 },
    )
    // 上方可用 180 - 4 - 8 = 168，下方可用 320 - 216 - 4 - 8 = 92
    expect(pos.up).toBe(true)
    expect(pos.maxHeight).toBe(168)
    expect(pos.style.maxHeight).toBe('168px')
  })
})

describe('useViewportPopover 滚动与缩放跟随', () => {
  afterEach(() => {
    document.body.innerHTML = ''
    vi.restoreAllMocks()
  })

  it('展开态下祖先滚动或窗口 resize 实时重算定位；弹层内部滚动不误触发', async () => {
    const host = document.createElement('div')
    document.body.appendChild(host)
    let currentTop = 100
    const anchor = document.createElement('div')
    const pop = document.createElement('div')
    const scroller = document.createElement('div')
    scroller.appendChild(anchor)
    document.body.appendChild(scroller)
    document.body.appendChild(pop)

    vi.spyOn(anchor, 'getBoundingClientRect').mockImplementation(() => rect(currentTop, 50, 160, 36))
    Object.defineProperty(window, 'innerWidth', { configurable: true, value: 1280 })
    Object.defineProperty(window, 'innerHeight', { configurable: true, value: 800 })

    const open = ref(false)
    let popoverApi!: ReturnType<typeof useViewportPopover>
    const App = defineComponent(() => {
      popoverApi = useViewportPopover(() => anchor, open, {
        popoverEl: () => pop,
        matchWidth: true,
      })
      return () => h('div')
    })
    const app = createApp(App)
    app.mount(host)

    open.value = true
    await nextTick()
    expect(popoverApi.up.value).toBe(false)
    expect(popoverApi.style.value.top).toBe('140px')

    // 模拟弹窗主体滚动导致触发框接近底部
    currentTop = 680
    scroller.dispatchEvent(new Event('scroll'))
    await nextTick()
    expect(popoverApi.up.value).toBe(true)
    expect(popoverApi.style.value.bottom).toBe('124px')

    // 模拟弹层内部滚动：不应触发重算
    currentTop = 100
    pop.dispatchEvent(new Event('scroll'))
    await nextTick()
    expect(popoverApi.up.value).toBe(true)

    // 模拟窗口缩放：应重新跟随
    Object.defineProperty(window, 'innerHeight', { configurable: true, value: 900 })
    window.dispatchEvent(new Event('resize'))
    await nextTick()
    expect(popoverApi.up.value).toBe(false)
    expect(popoverApi.style.value.top).toBe('140px')

    app.unmount()
  })
})

describe('Drawer 内下拉弹层 Teleport 与自动上翻', () => {
  afterEach(() => {
    document.body.innerHTML = ''
    vi.restoreAllMocks()
  })

  it('Drawer 短弹窗具备最小高度兜底 (min-h-[min(360px,92vh)])', () => {
    const host = document.createElement('div')
    document.body.appendChild(host)
    const app = createApp(defineComponent(() => () => h(Drawer, {
      open: true,
      title: '短表单弹窗',
      size: 'sm',
      onClose: () => {},
    }, {
      default: () => h('div', '仅一行内容'),
    })))
    app.mount(host)

    const surface = host.querySelector<HTMLElement>('.sd-print-surface')!
    expect(surface).not.toBeNull()
    expect(surface.className).toContain('min-h-[min(360px,92vh)]')
    app.unmount()
  })

  it('OaSelect 在 Drawer 底部展开时 Teleport 到 body、fixed 定位并自动上翻', async () => {
    const host = document.createElement('div')
    document.body.appendChild(host)
    Object.defineProperty(window, 'innerWidth', { configurable: true, value: 1280 })
    Object.defineProperty(window, 'innerHeight', { configurable: true, value: 800 })

    const picked = ref('')
    const app = createApp(defineComponent(() => () => h(Drawer, {
      open: true,
      title: '测试弹窗',
      size: 'sm',
      onClose: () => {},
    }, {
      default: () => h(OaSelect, {
        options: ['选项一', '选项二', '选项三'],
        modelValue: picked.value,
        'onUpdate:modelValue': (v: string) => { picked.value = v },
      }),
    })))
    app.mount(host)

    const shell = host.querySelector<HTMLElement>('.oas')!
    const surface = host.querySelector<HTMLElement>('.sd-print-surface')!
    vi.spyOn(shell, 'getBoundingClientRect').mockReturnValue(rect(680, 300, 160, 36))

    shell.querySelector<HTMLInputElement>('.oas-inp')!.dispatchEvent(new FocusEvent('focus'))
    await nextTick()

    const pop = document.body.querySelector<HTMLElement>('.oa-pop')!
    expect(pop).not.toBeNull()
    expect(pop.parentElement).toBe(document.body)
    expect(surface.contains(pop)).toBe(false)
    expect(pop.style.position).toBe('fixed')
    expect(pop.style.bottom).toBe('124px')
    expect(shell.classList.contains('up')).toBe(true)
    expect(pop.classList.contains('up')).toBe(true)

    // 点弹层空白处 mousedown 应 preventDefault 防误失焦关闭
    const md = new MouseEvent('mousedown', { bubbles: true, cancelable: true })
    pop.dispatchEvent(md)
    expect(md.defaultPrevented).toBe(true)

    app.unmount()
  })

  it('MultiSelect 在 Drawer 底部展开时 Teleport 到 body、fixed 定位并自动上翻', async () => {
    const host = document.createElement('div')
    document.body.appendChild(host)
    Object.defineProperty(window, 'innerWidth', { configurable: true, value: 1280 })
    Object.defineProperty(window, 'innerHeight', { configurable: true, value: 800 })

    const picked = ref<string[]>([])
    const app = createApp(defineComponent(() => () => h(Drawer, {
      open: true,
      title: '测试多选弹窗',
      size: 'sm',
      onClose: () => {},
    }, {
      default: () => h(MultiSelect, {
        options: ['张三', '李四', '王五'],
        modelValue: picked.value,
        'onUpdate:modelValue': (v: string[]) => { picked.value = v },
      }),
    })))
    app.directive('oaTip', () => {})
    app.mount(host)

    const shell = host.querySelector<HTMLElement>('.ppk')!
    const surface = host.querySelector<HTMLElement>('.sd-print-surface')!
    vi.spyOn(shell, 'getBoundingClientRect').mockReturnValue(rect(680, 300, 160, 36))

    shell.querySelector<HTMLInputElement>('.ppk-inp')!.dispatchEvent(new FocusEvent('focus'))
    await nextTick()

    const pop = document.body.querySelector<HTMLElement>('.oa-pop')!
    expect(pop).not.toBeNull()
    expect(pop.parentElement).toBe(document.body)
    expect(surface.contains(pop)).toBe(false)
    expect(pop.style.position).toBe('fixed')
    expect(pop.style.bottom).toBe('124px')
    expect(shell.classList.contains('up')).toBe(true)
    expect(pop.classList.contains('up')).toBe(true)

    // 弹层内 mousedown 必须 preventDefault，避免点工具栏/显示方式切换时失焦收起面板
    const modeBtn = pop.querySelector<HTMLButtonElement>('.oa-mode-btn')!
    const md = new MouseEvent('mousedown', { bubbles: true, cancelable: true })
    modeBtn.dispatchEvent(md)
    expect(md.defaultPrevented).toBe(true)

    app.unmount()
  })
})
