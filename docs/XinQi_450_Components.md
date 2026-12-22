# 新期 vn.py 4.5.0 组件升级记录（2026-12-17）

## 当前基线：官方 GitHub 标签

主框架 [4.5.0](https://github.com/vnpy/vnpy/tree/4.5.0)（`c6e231caf3`）已合入新期分支。VTP 使用私有仓库 `HanYuanDao/vnpy_vtp` 的 `5f39d73aa4`（不携带旧分支历史的独立快照）。未引入 CTP、Mini。下表的原版本指第一轮 PyPI 升级后的版本。标签列按解引用后的提交核验，16 个目标均为相应本地分支的祖先或顶端。

| 组件 / 官方代码 | 原版 → 标签 | 标签提交 | 本地 HEAD | 合并方式 |
|---|---|---|---|---|
| [algotrading](https://github.com/vnpy/vnpy_algotrading/tree/1.1.1) | 1.1.0 → 1.1.1 | `bee959dc46` | `bee959dc46` | 快进 |
| [chartwizard](https://github.com/vnpy/vnpy_chartwizard/tree/1.1.1) | 1.1.0 → 1.1.1 | `9c7c5b54aa` | `9c7c5b54aa` | 快进 |
| [ctabacktester](https://github.com/vnpy/vnpy_ctabacktester/tree/1.4.0) | 1.3.0 → 1.4.0 | `a374dc65d5` | `f30e3cf0a5` | 配置隔离和迁移测试 |
| [ctastrategy](https://github.com/vnpy/vnpy_ctastrategy/tree/1.5.0) | 1.4.1 → 1.5.0 | `7a8768de97` | `eaaedf1458` | 官方标签 + 新期定制 |
| [datamanager](https://github.com/vnpy/vnpy_datamanager/tree/1.2.1) | 1.2.0 → 1.2.1 | `b77d5ed854` | `b77d5ed854` | 快进 |
| [mongodb](https://github.com/vnpy/vnpy_mongodb/tree/1.1.1) | 1.1.0 → 1.1.1 | `e48c9e516e` | `3c0c1d3c7f` | 官方标签 + 新期定制 |
| [optionmaster](https://github.com/vnpy/vnpy_optionmaster/tree/1.3.1) | 1.3.0 → 1.3.1 | `5246d94a18` | `5246d94a18` | 快进 |
| [paperaccount](https://github.com/vnpy/vnpy_paperaccount/tree/1.1.1) | 1.0.6 → 1.1.1 | `1167dec502` | `1167dec502` | 快进 |
| [portfoliomanager](https://github.com/vnpy/vnpy_portfoliomanager/tree/1.1.1) | 1.1.0 → 1.1.1 | `6a16078b0d` | `6a16078b0d` | 快进 |
| [portfoliostrategy](https://github.com/vnpy/vnpy_portfoliostrategy/tree/1.3.1) | 1.3.0 → 1.3.1 | `326ad694ac` | `326ad694ac` | 快进 |
| [riskmanager](https://github.com/vnpy/vnpy_riskmanager/tree/2.0.1) | 1.0.4 → 2.0.1 | `6af7bd9801` | `6af7bd9801` | 单独检出，不启用 |
| [rpcservice](https://github.com/vnpy/vnpy_rpcservice/tree/1.1.1) | 1.1.0 → 1.1.1 | `a1cbb83f04` | `a1cbb83f04` | 快进 |
| [scripttrader](https://github.com/vnpy/vnpy_scripttrader/tree/1.2.1) | 1.2.0 → 1.2.1 | `bcdd9ba84f` | `bcdd9ba84f` | 快进 |
| [spreadtrading](https://github.com/vnpy/vnpy_spreadtrading/tree/1.4.1) | 1.4.0 → 1.4.1 | `51c9fdfb50` | `51c9fdfb50` | 快进 |
| [sqlite](https://github.com/vnpy/vnpy_sqlite/tree/1.1.4) | 1.1.3 → 1.1.4 | `23e4932810` | `23e4932810` | 快进 |
| [webtrader](https://github.com/vnpy/vnpy_webtrader/tree/1.1.1) | 1.1.0 → 1.1.1 | `8a540ba35e` | `8a540ba35e` | 快进 |

- 15 个组件已在 `vnpy4xinqi_450` 以可编辑源码运行。独立的 [RiskManager 2.0.1](https://github.com/vnpy/vnpy_riskmanager/tree/2.0.1) 在 `codex/xinqi-risk-2.0.1` 分支，工作树为 `vnpy4xinqi_450_risk/vnpy-riskmanager`。旧配置开关、流速、反向交叉保护不等价，运行目录仍为 1.0.4（`5e1ff6f0`）。
- CTA 合并统一通知接口并保留旧邮件语义、意图与状态审计、报单备注和 tickX 夜盘回放；MongoDB 仍只读本机配置的行情集合。回测器改为按策略保存参数；首次启动只在 `cta_backtester_setting_v140.json` 副本上迁移，旧文件不变。
- 组合策略按完整分钟切片；数据管理修复下载窗口关闭按钮；SQLite 查询会转换带时区的时间边界。其余更新以接口文档、类型标注和离线测试为主。

## 使用与复核

新机需要 Apple Silicon macOS、Conda、Git、Homebrew 和可读取私有仓库 `HanYuanDao/vnpy_vtp` 的 GitHub SSH 权限。以下命令用于在空目录复建：

```sh
git clone --branch codex/vnpy4xinqi-450 --single-branch git@github.com:HanYuanDao/vnpy.git
cd vnpy
conda create -n vnpy4xinqi_450 python=3.13 pip
conda activate vnpy4xinqi_450
brew install ta-lib
bash install_osx.sh python
python run.py
```

已有环境无需重复创建。PyCharm 也需同时选择新解释器、脚本和工作目录；不使用旧的 `requirements_mac.txt`。
[安装脚本](../install_osx.sh)从[清单](../requirements_xinqi_450.txt)读取 17 个独立仓库的分支和完整提交号。空目录会自动克隆，已有源码版本不同或有本地修改时停止，不覆盖文件。清单锁定直接依赖，不锁定全部传递依赖。官方组件的 `origin` 是 HanYuanDao，`upstream` 是 vnpy；仅 VTP 无官方上游。

个人配置仅保存在本机。工作目录有 `.vntrader` 时优先使用该目录，否则使用用户主目录的 `.vntrader`。编辑 `vt_setting.json` 后重启程序：

- VTP：填写 `vtp.http_base`（含协议及所需端口）、`vtp.client_version`，可用 `vtp.mac_address` 指定本机 MAC，留空自动检测。账号、密码仍在连接窗口输入或从本机 `connect_vtp.json` 读取，不填入全局设置。
- 历史行情：全新安装默认 SQLite。使用 MongoDB 时配置 `database.name=mongodb`、`database.host`、`database.port` 及必要的认证信息；`tickx.database` 和 `tickx.collection` 指定只读历史行情库和集合。
- [Tick 报表](../tools/tick-report/README.md)：复用数据库连接参数，使用独立的 `tick_report.database` 和 `tick_report.collection`。

测试使用独立 pytest 依赖，逐仓以 `python -m pytest -q -p no:cacheprovider <仓库绝对路径>/tests` 运行；macOS 测试时将临时目录解析为真实路径，避免 SQLite 对 /var 和 /private/var 做字面比较。

本轮 228 项通过：主框架选定测试 50、VTP 24、16 个官方组件 154（含风控 2.0.1 纯 Python 规则 4 项和回测配置隔离测试 1 项）。另验证 12 个启用窗口离屏首开、旧风控模拟及 tickX 乱序回放。未连接公司 MongoDB、Lingze 或 Puppet，未实盘报单。

---

## 历史：第一轮 PyPI 基线（已由上述标签合并结果取代）

环境 `vnpy4xinqi_450`，macOS arm64，Python 3.13.11。标准组件以核验当日 PyPI 正式发布包为准，不跟随 GitHub 主分支。与[原环境基线](XinQi_430_Baseline.md)相比，17 个组件中 11 个升级、6 个保持版本；不安装本地 CTP、Mini。

### 升级的 11 个组件

| 组件（链接为官方更新记录） | 原版 → 新版 | 本次相关变化 |
|---|---|---|
| [chartwizard](https://github.com/vnpy/vnpy_chartwizard/blob/1.1.0/CHANGELOG.md) | 1.0.4 → 1.1.0 | 适配 vn.py 4 和 Qt Signal |
| [algotrading](https://github.com/vnpy/vnpy_algotrading/blob/1.1.0/CHANGELOG.md) | 1.0.7 → 1.1.0 | 适配 vn.py 4 和 Qt Signal |
| [datamanager](https://github.com/vnpy/vnpy_datamanager/blob/1.2.0/CHANGELOG.md) | 1.1.1 → 1.2.0 | 适配 vn.py 4；不改变 tickX 只读约束 |
| [portfoliomanager](https://github.com/vnpy/vnpy_portfoliomanager/blob/1.1.0/CHANGELOG.md) | 1.0.3 → 1.1.0 | 适配 vn.py 4 和 Qt Signal |
| [portfoliostrategy](https://github.com/vnpy/vnpy_portfoliostrategy/blob/1.3.0/CHANGELOG.md) | 1.1.1 → 1.3.0 | 接入统一通知，修正遗传优化参数 |
| [scripttrader](https://github.com/vnpy/vnpy_scripttrader/blob/1.2.0/CHANGELOG.md) | 1.0.2 → 1.2.0 | 接入统一通知，保留 send_email 别名 |
| [spreadtrading](https://github.com/vnpy/vnpy_spreadtrading/blob/1.4.0/CHANGELOG.md) | 1.2.5 → 1.4.0 | 修正成交判断的舍入误差、遗传优化传参和回测日志 |
| [optionmaster](https://github.com/vnpy/vnpy_optionmaster/blob/1.3.0/CHANGELOG.md) | 1.1.0 → 1.3.0 | 调整 Black-76 Theta 计算及深度虚值期权隐波求解 |
| [rpcservice](https://github.com/vnpy/vnpy_rpcservice/blob/1.1.0/CHANGELOG.md) | 1.0.6 → 1.1.0 | 适配 vn.py 4；入口仍未启用 RPC |
| [webtrader](https://github.com/vnpy/vnpy_webtrader/blob/1.1.0/CHANGELOG.md) | 1.0.5 → 1.1.0 | 适配 vn.py 4；不要和 RPC 同时注册，二者共用 RpcService 名称 |
| [sqlite](https://github.com/vnpy/vnpy_sqlite/blob/1.1.3/CHANGELOG.md) | 1.1.0 → 1.1.3 | 支持配置数据文件名，处理 extra 字段；不替换 MongoDB |

### 保持版本的 6 个组件

- 独立源码：VTP 0.0.1（本地基线）、CTA 策略 1.4.1（`d8118994`）、MongoDB 1.1.0（`9c659b07`），保留登录选账号、Lingze、Puppet、策略意图和审计、交易时段排序与只读 tickX。
- 风控 1.0.4（`5e1ff6f0`）也使用独立源码。[2.0.0 规则集](https://github.com/vnpy/vnpy_riskmanager/tree/2.0.0/vnpy_riskmanager/rules)不等价于原风控，不能直接沿用旧配置。切换前应先验证配置迁移、流速、自成交、撤单和按手数累计的成交上限。
- [CTA 回测器 1.3.0](https://pypi.org/project/vnpy-ctabacktester/1.3.0/)与模拟账户 1.0.6 改用同版发布包，逐文件核对 Python 源码一致。模拟账户保持未启用。
- [CTA 1.5.0](https://github.com/vnpy/vnpy_ctastrategy/compare/1.4.1...1.5.0) 和[回测器 1.4.0](https://github.com/vnpy/vnpy_ctabacktester/compare/1.3.0...1.4.0) 有 Git 标签，核验时尚无对应 PyPI 发布包。后者会迁移回测配置格式，试用前须隔离配置。
