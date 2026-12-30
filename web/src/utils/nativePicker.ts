// 原生日期/时间选择面板的单点弹出锚 (OaDateField/OaDateTimeField/OaTimeField 三件共用):
// 桌面 Chromium 只有点右侧小日历/时钟图标才弹面板, 点字段本体只分段聚焦 —— 这里在点击事件里
// 统一替用户调 showPicker(), 「点控件任何地方都弹出」(2026-11-05 拍板)。
// 不支持 showPicker 的引擎 (旧 Safari) 或不可弹时机: 静默回退, 点击仍照常聚焦分段编辑, 无害。
export function openNativePicker(e: Event): void {
  const inp = e.target as HTMLInputElement
  try {
    inp.showPicker()
  } catch {
    // showPicker 在无用户手势/跨域 iframe 等场景抛 InvalidStateError, 旧引擎直接 undefined 调用
    // 抛 TypeError —— 两类都吞掉, 回退原生分段聚焦
  }
}
