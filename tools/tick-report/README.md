# 新期行情条数报表（独立 Linux 服务）

只读 MongoDB，无需启动 vn.py，也不创建 MongoDB 索引。**一条文档计一条行情**，不是成交量之和，不按报价或时间去重。合约键为去除首尾空白的 `instrumentID`，保留大小写；默认用 `tradingDay`（交易日，非入库日）。不依赖可能为空的 `exchangeID`。日期无法按有效的 yyyyMMdd 解析或合约为空/含控制字符时，不猜测归属，另计入日志及本地数据库的 `invalid_total`（表中为 `progress.invalid`）。

## 使用

运行机需要 Java 8 或更高版本、能连到公司 MongoDB，并有可写的本地磁盘。将打好的 `target/tick-report.jar` 和本目录的 `tick-report.service` 复制到 Linux；如从源码构建，在含 `pom.xml` 的本目录运行 `mvn package`（构建机需要 JDK 和 Maven）。JAR 已包含 MongoDB 和 SQLite 驱动。

### MongoDB 配置

报表读取 vn.py 的 `vt_setting.json`。若工作目录存在 `.vntrader`，使用该目录下的文件；否则使用当前用户主目录下的 `.vntrader/vt_setting.json`。也可通过 `VNPY_SETTING_FILE` 指定文件路径。以下为虚构示例，请在本机替换为实际主机、端口（整数）、库名和集合名：

```json
{
  "database.host": "mongo.example.org",
  "database.port": 28017,
  "tick_report.database": "sample_db",
  "tick_report.collection": "sample_quotes"
}
```

库名、集合名均必填，无默认值，与回测的数据源相互独立。有认证需求时可使用 `database.user` 和 `database.password`（认证库为 `admin`）。不要把包含真实配置的文件提交到 Git，也不要把桌面交易账号、邮件等无关设置复制到报表服务器。更换主机、库或集合时请使用全新数据目录。

### 试跑与部署

先试跑，查看目录和文件；最多读 100 条 Tick 参与统计，另有两次轻量索引端点类型检查，不创建正式统计断点：

```sh
preview_dir=$(mktemp -d)
java -jar tick-report.jar preview "$preview_dir"
find "$preview_dir/preview-reports" -name '*.txt' | sort
```

三种运行模式：

| 模式 | 用途 |
| --- | --- |
| `preview DIR` | 最多一批、最多 100 条，生成在 `DIR/preview-reports`。每次用新目录，样本不能充当正式报表。 |
| `once DIR` | 从本地断点读到本轮上界，发布正式报表后退出；空目录意味着**首次全量**，不是试跑。 |
| `run DIR` | 同 `once`，但追平发布后继续轮询；配合 systemd 可在退出 SSH 后继续运行、故障重启、开机启动。 |

在确认可以开始全量读库之后，在**目标 Linux 机**安装并启动（需有 systemd，支持 `DynamicUser` 及 `StateDirectory`，并确认 `/usr/bin/java` 可用）。动态用户没有桌面环境的主目录。可将只包含上述必要字段的配置保存到 `/etc/xinqi-tick-report/vt_setting.json`，限制为 root 可读，通过 `sudo systemctl edit tick-report.service` 添加以下配置（systemd 247+，安装 service 文件后、启动前操作）：

```ini
[Service]
LoadCredential=vt_setting.json:/etc/xinqi-tick-report/vt_setting.json
Environment=VNPY_SETTING_FILE=%d/vt_setting.json
```

```sh
sudo install -d /opt/xinqi-tick-report
sudo install -m 0644 tick-report.jar /opt/xinqi-tick-report/
sudo install -m 0644 tick-report.service /etc/systemd/system/
sudo systemctl edit tick-report.service
sudo systemctl daemon-reload
sudo systemctl enable --now tick-report.service
sudo journalctl -u tick-report.service -f
```

报表在 `/var/lib/xinqi-tick-report/reports/`；需有对应系统权限才能读取。暂停：`sudo systemctl stop tick-report`；续跑：`sudo systemctl start tick-report`。同一数据目录有进程锁，不要让其他进程直接修改 SQLite 或输出。备份时先停服务并复制**整个**数据目录。

## 报表目录与口径

下例用 2026-11-30 和 2026-12-01：两天同属 ISO 第 49 周，分属不同自然月。

```text
reports/
├── 2026/
│   ├── year.txt
│   ├── 2026-11/
│   │   ├── month.txt
│   │   └── 2026-W49/
│   │       ├── 2026-11-30.txt
│   │       └── week-in-month.txt
│   └── 2026-12/
│       ├── month.txt
│       └── 2026-W49/
│           ├── 2026-12-01.txt
│           └── week-in-month.txt
└── iso-weeks/2026/2026-W49.txt
```

每个 TXT 文件都是 UTF-8，列出日期范围、行情总条数，以及按合约名排序的“合约 → 条数”。周一至周日为一个完整 ISO 周；月内的周小计只算落在该月的天。**逐合约**都有：日报之和 = 月内周小计；月内周小计之和 = 月报；月报之和 = 年报。完整周报放在 `iso-weeks`，不可再加进月报。跨年周用 ISO 周年命名，年报仍按交易日所在的自然年。只为有有效行情的日期建日报；没有文件不等于已证明当天没有行情。当天、本周、本月、本年的文件会随新数据更新，并不表示该周期已结束。

## 全量、增量与正确性边界

- **首次读取成本。** 程序按 `_id` 索引分批范围读取，每次只返回三个字段；首次仍需访问实际文档，并非只扫索引。默认每万条休息 250 ms，另外还要加上数据库读取、网络、计算和写入耗时。建议在低峰或运维认可的只读副本上运行，先观察数据库 I/O。**首批正式报表要等首轮追平才发布**；扫描中每约一分钟在批次边界输出进度。
- **断点。** 本地 `counts.sqlite` 只保存“日期 × 合约”计数、待刷新日期、异常条数和最后一个已消费的 ObjectId，不保存原始 Tick。每批在一个事务中提交，崩溃后从上批断点继续。报表从本地计数重新计算；逐文件原子替换，所有文件写完才清理待刷新标记。失败可重发，不重复累加；一组文件更新的瞬间不是整体原子快照，需对账时等日志出现 `published=` 后再复制。
- **适用前提。** 增量针对只追加、使用正常新 ObjectId 的集合。扫描上界固定为本轮开始时间减安全滞后（默认 5 分钟），避开多写入端同秒到达顺序的常见问题；这是缓冲，不是数据库变更订阅。旧交易日用**新** ObjectId 补录，会自动重算相关日周月年。若补写的 `_id` 已落在断点之前、原文档被修改/删除、集合被替换、或从落后副本切回，程序不能保证自动发现差异。**对账重建：** 停服务，在一致的数据源上用全新空目录运行 `once`，核对报表后再切换目录；不要只删断点或混用新旧报表。若业务频繁原地改历史，应另行采用变更订阅或定期全量对账。
- **一致性。** 这是分批读取，不是长时间快照事务。程序不在源库建索引、不加写锁、不为每个合约对远程库重复做 count。建议给独立账号最小只读权限。

## 参数与核对

可在启动前设置环境变量；systemd 使用可选文件 `/etc/xinqi-tick-report.env`（每行 `KEY=value`，如含凭证请限制为 root 可读，修改后重启服务）。

| 变量 | 默认 | 含义 |
| --- | --- | --- |
| `VNPY_SETTING_FILE` | 自动查找 | 显式指定时文件必须可读 |
| `TICK_MONGO_URI` | 不设置 | 仅覆盖连接参数（包括认证），仍须在配置文件中提供 `tick_report.database` 和 `tick_report.collection`；原来只设置 URI 的部署请在升级前补齐这两项 |
| `TICK_DAY_FIELD` | `tradingDay` | 可显式改为 `actionDay`；变更日期口径或数据源请使用新数据目录 |
| `TICK_BATCH_SIZE` | 10000 | 每批文档数，1–100000；preview 始终不超过 100 条 |
| `TICK_BATCH_PAUSE_MS` | 250 | 满批之间的休眠毫秒数，0–60000；生产负载高可先加大 |
| `TICK_POLL_SECONDS` | 300 | 追平后下轮扫描前等待秒数，1–86400 |
| `TICK_LAG_SECONDS` | 300 | ObjectId 入库顺序安全滞后秒数，1–86400 |

可在 `published=` 之后用 SQLite 命令行按日期在**本地**对账（可选工具，程序运行不需要安装 sqlite3）：

```sh
sudo sqlite3 -readonly /var/lib/xinqi-tick-report/counts.sqlite \
  "SELECT contract,n FROM counts WHERE day='2026-11-27' ORDER BY contract;"
sudo sqlite3 -readonly /var/lib/xinqi-tick-report/counts.sqlite \
  "SELECT cursor, invalid FROM progress;"
```
