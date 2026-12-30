// 宏任务排空 = 确定性等待: setTimeout(0) 前微任务队列(含 Vue nextTick 调度与整条 promise 链)全部跑完,
// 替代赌 N ms 的定长 sleep; 链路深处(动态 import→换水→reactive 表→渲染)按需 await 多次
export function flushPromises(): Promise<void> {
  return new Promise((resolve) => setTimeout(resolve, 0))
}
