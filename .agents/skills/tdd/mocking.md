# 什么时候用 Mock

只在**系统边界（system boundaries）**做 Mock：

- 外部 API（支付、邮件、第三方服务等）
- 数据库（视情况——优先使用真实测试库）
- 时间 / 随机数
- 文件系统（视情况）

**不要 Mock：**

- 你自己写的类或模块
- 内部协作者
- 任何你完全掌控的代码

## 为可测性设计边界接口

在系统边界处，把接口设计成容易 Mock 的形态：

**1. 使用依赖注入（Dependency Injection）**

把外部依赖作为参数传入，而不是在内部硬编码创建：

```typescript
// 易 Mock
function processPayment(order, paymentClient) {
  return paymentClient.charge(order.total);
}

// 难 Mock
function processPayment(order) {
  const client = new StripeClient(process.env.STRIPE_KEY);
  return client.charge(order.total);
}
```

**2. 优先用 SDK 风格接口，而非通用 fetcher**

为每个外部操作提供语义明确的函数，而不是用一个带条件分支的泛化 `fetch`：

```typescript
// 好：每个函数可独立 Mock
const api = {
  getUser: (id) => fetch(`/users/${id}`),
  getOrders: (userId) => fetch(`/users/${userId}/orders`),
  createOrder: (data) => fetch('/orders', { method: 'POST', body: data }),
};

// 差：Mock 时不得不在内部写一堆 URL 条件判断
const api = {
  fetch: (endpoint, options) => fetch(endpoint, options),
};
```

SDK 风格的好处：
- 每个 Mock 只返回一种确定结构
- 测试准备阶段不需要写条件分支
- 一眼看出测试覆盖了哪些端点
- 每个端点各自具备完整类型安全
