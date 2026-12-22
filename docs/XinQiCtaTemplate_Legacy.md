# XinQiCtaTemplate 旧版设计归档

> **禁止把本文作为新策略生成依据。** 本文保留升级前的历史分析，其中大量
> 命令式描述已经过期。当前实现请阅读
> [`XinQiCtaTemplate.md`](./XinQiCtaTemplate.md)，DeepSeek 生成规则请只使用
> [`XinQiStrategy_Generation_Guide.md`](./XinQiStrategy_Generation_Guide.md)。

# 文档目的

本文档用于保存 `TradeIntent` 引入前的设计脉络，便于回溯兼容路径。

本文档保留了升级前的状态机分析，并在前部补充当前实现摘要。新策略的可执行规范以 `XinQiStrategy_Generation_Guide.md` 为准。

> [!important]
> 2026-11-02 起，`XinQiCtaTemplate` 已增加独立的 `TradeIntent` 层。新策略应实现
> `update_strategy_data()` 和 `generate_trade_intent()`，旧的 `x_judge_*`、
> `x_insert_*` 流程仅作为兼容路径保留。本文后续关于旧状态机的章节用于解释历史
> 行为；新策略生成规范请以
> [`XinQiStrategy_Generation_Guide.md`](./XinQiStrategy_Generation_Guide.md) 为准。

---

# 旧版状态机分析档案

> 以下“一”至“二十”记录升级前设计，用于理解兼容路径，不作为新策略生成规范。
> 其中“子类必须实现所有抽象方法”“不支持多手部分成交”以及
> `Produce.get_product(vt_symbol)` 等描述已经不再代表当前代码。

# 代码位置

- 模板基类：`src/vnpy-ctastrategy/vnpy_ctastrategy/template.py`
- 测试子类：`src/vnpy-ctastrategy/vnpy_ctastrategy/strategies/test_xinqi_cta.py`
- 交易状态枚举：`vnpy/trader/constant.py`

---

# 一、类的定位

`XinQiCtaTemplate` 是建立在 `CtaTemplate` 之上的一层业务模板。

它不直接定义具体的交易信号，而是定义一套固定的交易回合流程：

1. 等待开仓
2. 开仓报单
3. 开仓成交后进入持仓
4. 根据盈亏情况进入止盈或止损
5. 止盈/止损成交后回到空闲
6. 收盘前进入强制平仓流程

它的核心目标不是“支持任意复杂的持仓管理”，而是支持一种更收敛的交易回合模型：

- 一次开仓完成后，不再追加持仓
- 一个回合结束后，才允许开启下一回合
- 当前版本优先追求链路跑通，而不是完整覆盖复杂成交场景

---

# 二、当前设计目标

`XinQiCtaTemplate` 当前更适合被理解为：

> [!summary]
> 一个基于 `TickData` 驱动的、单回合、单方向、轻量状态机 CTA 模板。

它解决的问题是：

- 把 `on_tick`、`on_order`、`on_trade` 三类事件串成一个固定流程
- 给具体策略子类提供统一的实现插槽
- 把“状态变迁”和“实际下单”从代码结构上区分开

它当前**不适合**直接承担这些职责：

- 多次分批加仓
- 复杂的多笔部分成交处理
- 完整的交易时段模型
- 收盘后保证账户侧绝对无双边锁仓残留

---

# 三、继承关系

```text
CtaTemplate
└── XinQiCtaTemplate
    └── 具体策略子类（例如 TestXinQiCtaStrategy）
```

`XinQiCtaTemplate` 继承了 `CtaTemplate` 的基础能力：

- `buy`
- `sell`
- `short`
- `cover`
- `cancel_all`
- `write_log`
- `put_event`
- `get_pricetick`

`XinQiCtaTemplate` 在此基础上，额外定义了自己的状态机和抽象方法。

---

# 四、核心状态枚举

当前使用 `vnpy/trader/constant.py` 中的 `CtaTradeState`：

| 状态 | code | 含义 |
| --- | ---: | --- |
| `INACTIVE` | 0 | 不进行任何活动 |
| `OPENING` | 1 | 开始开仓 |
| `HOLDING` | 10 | 已持仓 |
| `STOP_LOSSING` | 60 | 开始止损 |
| `STOP_PROFITING` | 70 | 开始止盈 |
| `SLEEPING` | 91 | 转为休眠 |
| `CLEANING_TRADING_SESSION` | 92 | 跨交易时间前清理持仓 |

当前 `XinQiCtaTemplate` 实际使用最频繁的是：

- `INACTIVE`
- `OPENING`
- `HOLDING`
- `STOP_LOSSING`
- `STOP_PROFITING`
- `CLEANING_TRADING_SESSION`

`SLEEPING` 目前在状态枚举里保留，但当前实现中没有形成完整流程闭环。

---

# 五、核心成员变量

## 1. 行情与成交相关

| 字段 | 类型 | 说明 |
| --- | --- | --- |
| `tick_now` | `TickData \| None` | 当前 tick |
| `tick_pre` | `TickData \| None` | 上一个 tick |
| `trade_date_open` | `TradeData \| None` | 当前回合的开仓成交记录 |
| `is_profit` | `bool` | 当前持仓是否处于盈利状态 |

## 2. 策略状态相关

| 字段 | 类型 | 说明 |
| --- | --- | --- |
| `strategy_trade_state_deque` | `deque[CtaTradeState]` | 状态变更历史，最大长度 5 |
| `trade_direction` | `int` | 交易方向辅助变量，当前仍是整型约定 |

## 3. 配置相关

| 字段 | 类型 | 说明 |
| --- | --- | --- |
| `const_flag_close_mode` | `str` | 当前为 `"lock"` |
| `const_close_round_mode` | `str` | 当前为 `"lock"` |
| `price_coefficient_4_force_close` | `int` | 强平价格偏移倍数，默认 100 |
| `relax_tick_num` | `int` | 预留的放松 tick 数参数，默认 `5 * 60 * 4` |

> [!note]
> 当前版本的核心状态字段不再是单个 `strategy_trade_state`，而是 `strategy_trade_state_deque`。  
> 最近状态始终取 `deque[-1]`。

---

# 六、回调入口

## 1. `on_tick`

`on_tick` 是整个模板的主入口。

它当前主要做 4 件事：

1. 更新 `tick_now`
2. 过滤硬编码的非交易时段
3. 判断是否跨交易日
4. 根据开仓成交和最新价格计算 `is_profit`
5. 调用 `handle_trade_process()`

## 2. `on_order`

`on_order` 当前只做两件事：

1. 调用 `build_order_parameter(order)`
2. 调用 `put_event()`

当前实现里，`on_order` **不直接推进状态机**。

## 3. `on_trade`

`on_trade` 是状态推进的关键入口。

它根据当前状态做这些事：

- 当前是 `OPENING`：转到 `HOLDING`，并记录 `trade_date_open`
- 当前是 `STOP_LOSSING` 或 `STOP_PROFITING`：转到 `INACTIVE`
- 当前已经是 `HOLDING`：触发一次强制平仓
- 其他异常状态：记录日志并触发强制平仓

---

# 七、主流程总览

```mermaid
flowchart TD
    A[on_tick] --> B[过滤非交易时间]
    B --> C[判断是否跨天]
    C --> D[更新 is_profit]
    D --> E[handle_trade_process]
    E --> F{是否接近收盘}
    F -- 是 --> G[close_market]
    F -- 否 --> H[build_quot_parameter]
    G --> H
    H --> I{is_running_logic}
    I -- 否 --> Z[结束]
    I -- 是 --> J[handle_state_4_tick]
    J --> K{当前状态}
    K -- INACTIVE/OPENING --> L[judge_4_open]
    K -- HOLDING/STOP_* --> M{is_profit}
    M -- true --> N[judge_4_stop_profit]
    M -- false --> O[judge_4_stop_loss]
```

---

# 八、状态机说明

## 1. 初始状态

策略初始化时会执行：

```python
self.strategy_trade_state_deque.append(CtaTradeState.INACTIVE)
```

所以默认初始状态是 `INACTIVE`。

## 2. 常规状态迁移

当前主迁移链路如下：

```mermaid
stateDiagram-v2
    [*] --> INACTIVE
    INACTIVE --> OPENING: judge_4_open()
    OPENING --> HOLDING: on_trade()
    HOLDING --> STOP_PROFITING: judge_4_stop_profit()
    HOLDING --> STOP_LOSSING: judge_4_stop_loss()
    STOP_PROFITING --> INACTIVE: on_trade()
    STOP_LOSSING --> INACTIVE: on_trade()
    HOLDING --> CLEANING_TRADING_SESSION: close_market()
    OPENING --> CLEANING_TRADING_SESSION: close_market()
    INACTIVE --> CLEANING_TRADING_SESSION: close_market()
```

## 3. `handle_state(new_state, memo)`

这是统一的状态切换入口。

它的职责有两层：

1. 更新状态 deque，并记录日志
2. 根据新状态立即触发关联动作

当前触发逻辑如下：

| 新状态 | 动作 |
| --- | --- |
| `INACTIVE` | `reset_round_variable()` |
| `OPENING` | 如果前一个状态是 `INACTIVE`，调用 `insert_order_4_open()` |
| `HOLDING` | 如果前一个状态是止盈/止损，先 `cancel_all()` |
| `STOP_LOSSING` | 必要时 `cancel_all()`，然后 `insert_order_4_stop_loss()` |
| `STOP_PROFITING` | 必要时 `cancel_all()`，然后 `insert_order_4_stop_profit()` |
| `CLEANING_TRADING_SESSION` | `force_close_4_normal()` |

> [!warning]
> 当前 `handle_state()` 里“进入某状态即立刻触发动作”的设计是整个模板的重要约束。  
> 也就是说，状态切换不只是记状态，还会直接触发下单或重置。

---

# 九、`is_profit` 的作用

`is_profit` 当前不是由订单或持仓结构直接算出来，而是由：

- 当前开仓成交 `trade_date_open`
- 当前 `tick_now.last_price`

进行比较得到。

逻辑是：

- 开仓方向为 `LONG` 且现价大于开仓价：`is_profit = True`
- 开仓方向为 `SHORT` 且现价小于开仓价：`is_profit = True`
- 否则：`False`

然后 `handle_state_4_tick()` 根据它决定：

- `True` -> 进入止盈判断
- `False` -> 进入止损判断

这意味着当前模板把“是否盈利”视为止盈和止损判断的大分叉条件。

---

# 十、方法分层

`XinQiCtaTemplate` 当前的方法可以分成 4 层。

## 1. 事件入口层

- `on_tick`
- `on_order`
- `on_trade`

## 2. 流程控制层

- `handle_trade_process`
- `handle_state`
- `handle_state_4_tick`
- `close_market`
- `force_close_4_normal`

## 3. 包装方法层

这些方法负责把“公共流程”与“子类实现”衔接起来：

- `is_running_logic`
- `judge_4_open`
- `judge_4_stop_loss`
- `judge_4_stop_profit`
- `insert_order_4_open`
- `insert_order_4_stop_loss`
- `insert_order_4_stop_profit`

## 4. 子类实现层

这些方法必须由子类提供：

- `build_quot_parameter`
- `build_order_parameter`
- `build_trade_parameter`
- `x_is_running_logic`
- `x_judge_4_open`
- `x_judge_4_stop_loss`
- `x_judge_4_stop_profit`
- `x_insert_order_4_open`
- `x_insert_order_4_stop_loss`
- `x_insert_order_4_stop_profit`
- `reset_round_variable`
- `reset_tmp_variable`

---

# 十一、子类必须实现的抽象方法

下面按职责说明每个抽象方法应该做什么。

## 1. 参数更新类

### `build_quot_parameter(self) -> None`

用途：

- 当 `on_tick` 进入时，更新子类自己的行情派生变量

建议做的事：

- 计算信号所需的价格、均线、统计值
- 更新当前 tick 相关缓存

不建议做的事：

- 直接发单
- 直接改状态

### `build_order_parameter(self, order: OrderData) -> None`

用途：

- 当 `on_order` 进入时，更新子类自己的订单相关变量

典型用途：

- 记录最近订单状态
- 保存订单备注

### `build_trade_parameter(self, trade: TradeData) -> None`

用途：

- 当 `on_trade` 进入时，更新子类自己的成交相关变量

典型用途：

- 记录最近成交价格
- 记录成交备注
- 更新回合统计

> [!warning]
> 当前模板里，某些状态切换会在 `build_trade_parameter()` 之前调用 `handle_state(INACTIVE, ...)`，而 `handle_state(INACTIVE, ...)` 会执行 `reset_round_variable()`。  
> 所以如果你的子类想在 `build_trade_parameter()` 中读取“回合结束前还未清空的变量”，当前实现要格外小心。

## 2. 运行开关类

### `x_is_running_logic(self) -> bool`

用途：

- 让子类决定当前是否允许进入“开仓/止盈/止损判断”

可用于：

- 人工暂停
- 某些时间窗口关闭策略
- 风控开关

## 3. 状态判断类

### `x_judge_4_open(self) -> bool`

返回 `True` 表示：

- 满足开仓条件
- 模板应切到 `OPENING`

该方法应当：

- 只负责判断
- 不直接修改模板主状态
- 不直接下单

### `x_judge_4_stop_loss(self) -> bool`

返回 `True` 表示：

- 满足止损条件
- 模板应切到 `STOP_LOSSING`

### `x_judge_4_stop_profit(self) -> bool`

返回 `True` 表示：

- 满足止盈条件
- 模板应切到 `STOP_PROFITING`

## 4. 实际报单类

### `x_insert_order_4_open(self) -> None`

用于真正发出开仓单。

### `x_insert_order_4_stop_loss(self) -> None`

用于真正发出止损单。

### `x_insert_order_4_stop_profit(self) -> None`

用于真正发出止盈单。

> [!important]
> 这三个 `x_insert_order_*` 才是子类里真正下单的位置。  
> 模板负责决定什么时候进入某个动作，子类负责决定具体怎么下单。

## 5. 重置类

### `reset_round_variable(self) -> None`

用于：

- 一个交易回合结束后，重置单回合内的变量

### `reset_tmp_variable(self) -> None`

用于：

- 跨交易日时，重置临时变量

---

# 十二、统一下单接口

模板内部定义了统一下单方法：

```python
insert_order(direction, offset, volume, price, trade_memo)
```

当前支持的动作映射如下：

| `direction` | `offset` | 实际调用 |
| --- | --- | --- |
| `LONG` | `OPEN` | `buy()` |
| `SHORT` | `OPEN` | `short()` |
| `SHORT` | `CLOSE` | `sell()` |
| `LONG` | `CLOSE` | `cover()` |

当前所有动作统一使用：

```python
lock=True
```

这意味着当前模板默认使用锁仓模式。

---

# 十三、强制平仓逻辑

## 1. 设计意图

当前版本的强制平仓不是“严格意义上的交易所平仓逻辑”，而是：

> [!note]
> 使用 vn.py 的锁仓模式，通过反向开仓尽快让当前回合结束。

`insert_order_4_force_close()` 当前做法：

- `pos < 0`：发 `Direction.LONG + Offset.OPEN`
- `pos > 0`：发 `Direction.SHORT + Offset.OPEN`

## 2. 当前语义

这套逻辑的目标是：

- 优先完成策略回合
- 不优先保证账户侧绝对不存在双边锁仓残留

换句话说，当前实现更偏向：

- “让策略侧认为回合结束”

而不是：

- “保证账户侧只留下真正净平后的单边持仓为 0”

## 3. `force_close_4_normal()`

当前实现：

1. 先 `cancel_all()`
2. `while self.pos != 0`
3. 重复发强平单
4. `sleep(1)`
5. 再 `cancel_all()`

> [!warning]
> 这里用了 `while` + `sleep(1)`。  
> 这是一种“先跑通链路”的实现，不是一个优雅的事件驱动实现。

这会带来两个后果：

1. 强平逻辑比较激进
2. 会阻塞当前策略执行路径

---

# 十四、测试子类 `TestXinQiCtaStrategy`

当前仓库中已经有一个最小测试策略：

- `src/vnpy-ctastrategy/vnpy_ctastrategy/strategies/test_xinqi_cta.py`

这个类的用途不是实盘，而是：

- 验证 `XinQiCtaTemplate` 的基础链路可以走通

测试类当前实现了全部抽象方法，并采用非常收敛的策略逻辑：

- 第一次满足条件就开一手多单
- 持仓后根据 `profit_target` / `loss_target` 做止盈止损
- 记录最近一次 tick / order / trade 的结果

## 当前测试类的关键参数

| 参数 | 默认值 | 说明 |
| --- | ---: | --- |
| `fixed_size` | 1 | 每次固定开仓一手 |
| `profit_target` | 2.0 | 止盈价差 |
| `loss_target` | 2.0 | 止损价差 |

---

# 十五、当前已经明确的限制

下面这些限制不是偶然现象，而是当前版本明确接受的约束。

## 1. 每次报单手数按 1 手模型优先设计

这是当前最重要的约束之一。

虽然模板方法签名里 `volume` 是通用整数，但当前链路默认按下面的假设设计：

- 每次只报单一手
- 一次成交即可代表当前阶段完成

这意味着：

- `on_trade()` 当前没有严格区分“部分成交”和“完全成交”
- 当前模板更适合单手、单回合验证

> [!important]
> 如果未来要支持多手、分批成交、部分成交保持状态不变，那么 `on_trade()` 的状态推进逻辑必须重写。

## 2. 当前强平依赖锁仓模式

当前强平不是传统意义上的“平多/平空”，而是：

- 用反向开仓的方式完成回合

这意味着：

- 当前更关注“策略流程走通”
- 不保证“账户侧完全无双边仓位残留”

## 3. 交易时间是硬编码的

当前 `on_tick()` 会过滤：

- `00:00 ~ 08:59`
- `16:00 ~ 20:59`

当前 `is_closing_time()` 固定使用：

- `14:59:55`
- `22:59:55`

这说明当前版本：

- 没有完全接入 `Produce` 中定义的细分品种交易时段
- 夜盘品种的边界时刻是简化处理

## 4. `Produce.get_product(vt_symbol)` 必须能解析成功

当前构造函数会直接执行：

```python
Produce.get_product(vt_symbol).exchange
```

所以：

- `vt_symbol` 必须能被 `Produce` 正确识别
- 否则策略初始化会直接报错

## 5. 状态切换会立即触发动作

当前 `handle_state()` 不只是记录状态变化，还会立即：

- 重置变量
- 下单
- 撤单
- 强平

这意味着：

- 状态切换是有副作用的
- 子类如果错误地频繁触发状态变化，很容易带来重复动作

## 6. `trade_direction` 仍然是整型约定

当前注释约定：

- `0`：初始状态
- `1`：多
- `2`：空

但这个字段还没有枚举化，也没有形成统一约束。  
当前它更像一个保留的辅助变量。

---

# 十六、当前版本适合做什么

当前版本适合：

- 跑通一条完整的 CTA 回调链路
- 做最小可用测试
- 作为后续重构的过渡版本
- 验证 `on_tick -> on_order -> on_trade` 是否能串起来

当前版本不适合直接作为：

- 完整生产级多品种策略模板
- 复杂分批成交模板
- 严格交易所时段模型模板
- 严格持仓对冲和清仓模型模板

---

# 十七、推荐的子类编写规范

如果继续基于 `XinQiCtaTemplate` 写策略，建议遵守下面这些规则。

## 1. `x_judge_*` 只做判断

不要在 `x_judge_4_open()`、`x_judge_4_stop_loss()`、`x_judge_4_stop_profit()` 中：

- 直接下单
- 直接重置变量
- 直接写状态 deque

这些方法应该只返回 `True` 或 `False`。

## 2. `x_insert_order_*` 只做报单

报单方法里应专注于：

- 方向
- 开平
- 手数
- 价格
- 备注

不要把复杂的状态推进塞进这些方法。

## 3. `build_*_parameter` 只做参数同步

这些方法最好只负责：

- 把回调参数同步进子类变量

不要在这里额外触发复杂状态机逻辑。

## 4. `reset_round_variable` 与 `reset_tmp_variable` 分工清晰

- `reset_round_variable`：回合结束时清理
- `reset_tmp_variable`：跨交易日时清理

不要把两者混用。

---

# 十八、一个最小使用思路

如果要基于这个模板快速写一个能跑的策略，最简单的思路是：

1. `x_is_running_logic()` 先直接返回 `True`
2. `x_judge_4_open()` 只判断是否第一次开仓
3. `x_insert_order_4_open()` 固定发一手开仓单
4. `x_judge_4_stop_profit()` / `x_judge_4_stop_loss()` 用固定价差
5. `x_insert_order_4_stop_profit()` / `x_insert_order_4_stop_loss()` 按持仓方向平仓
6. 通过 `build_order_parameter()` / `build_trade_parameter()` 观察链路

当前测试子类 `TestXinQiCtaStrategy` 就是在按这个思路实现。

---

# 十九、后续演进建议

如果后面要从“能用版本”继续往前走，建议按下面顺序推进：

1. 先保持当前链路稳定，完成基础测试
2. 再处理多手与部分成交
3. 再把交易时段接回 `Produce`
4. 再处理强平逻辑的锁仓与净头寸语义
5. 最后再考虑 `trade_direction` 和更多策略辅助字段的枚举化

当前阶段不建议同时大改所有层次，否则容易把“能跑通的链路”重新打散。

---

# 二十、结论

`XinQiCtaTemplate` 当前不是一个“完善的通用 CTA 模板”，而是一个：

- 以回合为中心
- 以单手假设为主
- 以流程跑通为优先
- 允许后续继续演进的过渡型模板

如果你的目标是：

- 先把 `on_tick`
- `on_order`
- `on_trade`
- 开仓
- 持仓
- 止盈止损
- 收盘强平

这一整条链路打通，那么它当前是够用的。

如果目标进一步提高到：

- 多手
- 部分成交
- 严格交易时段
- 严格强平语义

那么当前版本还需要继续收敛和重构。
