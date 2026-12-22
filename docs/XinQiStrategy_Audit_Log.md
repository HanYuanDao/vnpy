# XinQi 策略意图与交易状态审计日志

> 更新日期：2026-11-10  
> 适用模板：`XinQiCtaTemplate`

## 1. 目的

审计日志独立于主窗口普通日志，用于按时间还原：

```text
策略想做什么 → 意图是否被执行层接受 → 实际交易状态如何变化
```

日志采用 JSON Lines 格式，每行是一个完整 JSON 事件，适合 Python、数据库和
大模型逐行读取。

## 2. 文件位置

```text
.vntrader/xinqi_strategy_audit/
└── <安全化后的策略实例名>--<原始名称短哈希>/
    └── <交易日>.jsonl
```

例如：

```text
.vntrader/xinqi_strategy_audit/demo_strategy--<12位短哈希>/20261110.jsonl
```

短哈希用于避免 `a/b` 与 `a_b` 这类安全化后名称相同的策略共用目录。文件按策略
实例和交易日隔离。夜盘优先使用行情的 `tradDay`；没有该字段时，
才使用行情日期。程序重启后继续追加，由每条记录的 `run_id` 区分运行批次。

## 3. 事件类型

### 3.1 `trade_intent_changed`

记录首次有效意图、意图语义变化，以及新交易日的首个意图快照。

意图是否变化只比较：

```text
intent_type + volume + reason
```

不比较 `signal_time` 和 `reference_price`，因此相同 `HOLD` 或相同开仓信号不会
因为每个 Tick 的时间和价格变化而重复写入。

### 3.2 `trade_intent_evaluated`

记录该意图是否被公共执行层接受。相同意图、相同接受结果和相同最终状态不会
逐 Tick 重复写入；报单失败后重试成功则会产生新的结果事件。

关键字段：

- `accepted`：是否被执行层接受；
- `outcome`：`accepted` 或 `rejected`；
- `dispatch_reason`：处理结果的机器可读原因，例如 `entry_order_sent`、
  `order_send_failed`、`duplicate_active_intent` 或
  `exit_state_or_position_not_allowed`；
- `state_before`、`state_after`：处理意图前后的状态；
- `active_order_count`：当前活动委托数量。

`accepted=true` 表示意图通过执行层处理，并不等同于“新委托已经成交”，也不总是
等同于“新委托已经发出”：`HOLD` 和活动期间重复出现的同一意图也会被安全接受。
应结合 `dispatch_reason`、`state_before/state_after`、`active_order_count` 和后续状态
事件判断实际执行。

### 3.3 `trade_state_changed`

记录真实发生的状态迁移。传入相同状态不会产生事件。记录点位于状态入队之后、
该状态对应的报单或撤单副作用之前。

- `related_active_intent_revision`：状态变化发生时仍在执行中的意图版本；没有关联
  意图时为 `0`；它表示关联关系，不单独证明直接因果；
- `latest_intent_revision`：状态变化发生时，策略最近生成的语义意图版本。

这两个字段有意分开。例如开仓委托发出后策略产生了新的 `HOLD`，随后开仓成交，
`OPENING → HOLDING` 仍关联原开仓意图，而不是较新的 `HOLD`。状态切换的直接触发
来源仍需结合 `memo` 判断，例如收盘规则也可能在某个意图执行期间切换状态。

## 4. 公共字段

每条记录都包含：

- `schema_version`：当前为 `1`；
- `recorded_at`：实际写入时间；
- `market_time`：触发事件的行情时间；
- `trade_day`：交易日；
- `run_id`：审计记录器对象生命周期标识；
- `sequence`：同一 `run_id` 内严格递增的事件序号；文件内存在多个 `run_id` 时，
  它不是文件级全局序号；
- `strategy_name`、`strategy_class`、`vt_symbol`；
- `position`、`trade_state`；
- `active_intent`、目标手数和累计成交手数；
- 最新价、买一价和卖一价。

框架不主动采集用户名、密码、期货账号、VTP/CTP地址、傀儡机地址或账户资金。
但 `reason`、`memo` 和策略实例名属于调用方可控文本，不应写入凭据、账号或个人
信息；JSONL 当前是明文文件，没有内建加密和访问控制。

## 5. 示例

```json
{"schema_version":1,"event_type":"trade_intent_changed","trade_day":"20261110","run_id":"...","sequence":1,"strategy_name":"demo","vt_symbol":"IC2611.CFFEX","position":0,"trade_state":{"code":0,"name":"INACTIVE","description":"不进行任何活动"},"intent_revision":1,"change_kind":"initial","previous_intent":null,"current_intent":{"type":"enter_long","volume":1,"reason":"breakout","signal_time":"2026-11-10T09:31:00.000","reference_price":6123.4}}
```

下一行通常是 `INACTIVE → OPENING` 的状态事件，随后是
`trade_intent_evaluated`。意图与结果使用 `intent_revision` 关联；状态事件使用
`related_active_intent_revision` 关联到当时正在执行的意图。

## 6. 失败策略

日志采用同步追加、UTF-8写入，并在每个事件后关闭文件。写入或序列化失败时：

1. 不抛出到交易回调；
2. 不阻断报单和状态迁移；
3. 只在主窗口普通日志中提示一次。

这是“交易优先、审计降级”的取舍。磁盘空间、目录权限和审计日志完整性仍应由
外部监控负责。

## 7. AI分析能力与边界

仅凭本日志，可以分析：

- 语义意图的变化频率、持续区间和方向偏好；
- 多空冲突、意图被拒绝的频率；
- 从意图到开仓、持仓、退出的状态路径；
- 信号价格以及状态停留时间的近似值。

相同语义、相同调度结果会被去重，因此本日志不能统计原始逐 Tick 信号次数或每次
相同结果的重试次数。`market_time` 是触发记录时最近一笔行情的时间，订单/成交回调
发生时可能早于实际回调时间；事件排序应使用 `(run_id, sequence)`，耗时分析可结合
`recorded_at`，但不应把它当作交易所时间戳。当前也没有代码版本、参数快照，因此
不同版本或参数的归因需要另行保存运行元数据。

但仅凭意图和状态不能可靠评价最终收益、滑点、手续费、最大回撤或风险调整收益。
要判断策略经济表现，还需要按 `strategy_name`、`vt_symbol` 和时间关联成交记录、
账户权益及回测统计。这部分不在本次改动范围内。
