# 新期 vn.py 升级前基线（2026-12-17，macOS arm64）

原环境 `vnpymaster_313`，Python 3.13.11。原工程从根目录运行 `run.py`，优先加载下列本地 4.3.0 定制源码。
版本号不能替代 Git 提交号；子仓库独立管理，未发布的本地提交不列出编号。快照不包含凭据、个人配置或未跟踪文件。

## 本地仓库

| 目录 | 分支 | 提交 |
|---|---|---|
| `.` | `tag4.3.0` | 仅限本机，未发布 |
| `src/vnpy-algotrading` | `tag107` | `f3f078cc939d3520640b17807c39d41fa4303ada` |
| `src/vnpy-chartwizard` | `tag104` | `26d5a17cc7cb7e63a53636ed79067bd26576c46f` |
| `src/vnpy-ctabacktester` | `tag1.3.0` | `d2c31ffd4d52a34f678751f20afc403a8f48011d` |
| `src/vnpy-ctastrategy` | `tag1.4.1` | `d81189947f048bdf37845017cae08cc4468f66b9` |
| `src/vnpy-ctp` | `tag6770` | `a2e4220ee7a0aeefb3a759288c20180ff4b0db42` |
| `src/vnpy-datamanager` | `tag111` | `927951906189c5124da85cae8792ef6ee810d754` |
| `src/vnpy-mini` | `tag1.6.3.3` | `3cce993dd6a9cf56943bc60d9900fbb945cc2105` |
| `src/vnpy-mongodb` | `tag1.1.0` | `9c659b076361fcbccd82930e1735437d177d4866` |
| `src/vnpy-optionmaster` | `tag110` | `d1055e2f6473c6191027436bea4db1a54727c7df` |
| `src/vnpy-paperaccount` | `tag106` | `1400609307039e0652f975125751dbe80fe61bc0` |
| `src/vnpy-portfoliomanager` | `tag103` | `5ff88330cc601405c66abdaa2882b7fa80cb2035` |
| `src/vnpy-portfoliostrategy` | `tag111` | `97a0a3a08e8e7d255af59a9ebd7387796aaa00bc` |
| `src/vnpy-riskmanager` | `tag104` | `5e1ff6f039395e6799ae1341cbceddacbb8225db` |
| `src/vnpy-rpcservice` | `tag106` | `01a0d1384d19471c1b49270a77e09c00a60921b4` |
| `src/vnpy-scripttrader` | `tag102` | `7dd7df13f6b635d867086800d121dfa9db51951b` |
| `src/vnpy-spreadtrading` | `tag125` | `72dec46c14f919d03207e9e2707150e6b5a95667` |
| `src/vnpy-sqlite` | `main` | `f56c76c9abb083985803150f1177fe4ab8517577` |
| `src/vnpy-vtp` | `tag0.0.1` | 仅限本机，未发布 |
| `src/vnpy-webtrader` | `tag105` | `93c85e9c6c9857708cfa2b0e30d559c8fbf90791` |

## Conda 包（原环境，osx-arm64 / noarch）

```text
bzip2-1.0.8-h80987f9_6.conda
ca-certificates-2026.3.19-hca03da5_0.conda
libcxx-21.1.8-hb4ce287_0.conda
libffi-3.4.4-hca03da5_1.conda
libmpdec-4.0.0-h80987f9_0.conda
libzlib-1.3.1-h5f15de7_0.conda
ncurses-6.5-hee39554_0.conda
python_abi-3.13-3_cp313.conda
tzdata-2025c-he532380_0.conda
xz-5.6.4-h80987f9_1.conda
libexpat-2.7.4-h50f4ffc_0.conda
openssl-3.5.6-ha0b305a_0.conda
readline-8.3-h0b18652_0.conda
zlib-1.3.1-h5f15de7_0.conda
sqlite-3.51.1-hab6afd1_0.conda
tk-8.6.15-hcd8a7d5_0.conda
python-3.13.11-hc7d8306_100_cp313.conda
packaging-25.0-py313hca03da5_1.conda
pysocks-1.7.1-py313hca03da5_1.conda
pytz-2026.1.post1-py313hca03da5_0.conda
setuptools-80.10.1-py313hca03da5_0.conda
wheel-0.46.3-py313hca03da5_0.conda
```

## Python 包（从原环境、在项目外读取的已安装版本）

这是清单，不是 pip 安装脚本；新期组件需按上面的 Git 提交使用本地源码。

```text
annotated-doc==0.0.4
annotated-types==0.7.0
anyio==4.12.1
attrs==25.4.0
click==8.3.1
colorama==0.4.6
contourpy==1.3.3
cycler==0.12.1
deap==1.4.3
dnspython==2.8.0
ecdsa==0.19.1
exchange_calendars==4.13.1
fastapi==0.134.0
fastjsonschema==2.21.2
fonttools==4.61.1
h11==0.16.0
idna==3.11
importlib_metadata==8.7.1
jsonschema==4.26.0
jsonschema-specifications==2025.9.1
jupyter_core==5.9.1
kiwisolver==1.4.9
korean-lunar-calendar==0.3.1
loguru==0.7.3
matplotlib==3.10.8
narwhals==2.16.0
nbformat==5.10.4
numpy==2.2.3
packaging==25.0
pandas==3.0.0
passlib==1.7.4
peewee==4.0.0
pillow==12.1.1
pip==24.3.1
platformdirs==4.5.1
plotly==6.5.2
pyasn1==0.6.2
pybind11==3.0.2
pydantic==2.12.5
pydantic_core==2.41.5
pyluach==2.3.0
pymongo==4.16.0
PyMySQL==1.1.2
pyparsing==3.3.2
pyqtgraph==0.14.0
PySide6==6.8.2.1
PySide6_Addons==6.8.2.1
PySide6_Essentials==6.8.2.1
PySocks==1.7.1
python-dateutil==2.9.0.post0
python-jose==3.5.0
python-multipart==0.0.22
pytz==2026.1.post1
pyzmq==27.1.0
QDarkStyle==3.2.3
QtPy==2.4.3
referencing==0.37.0
rpds-py==0.30.0
rsa==4.9.1
scipy==1.17.1
setuptools==80.10.1
shiboken6==6.8.2.1
six==1.17.0
starlette==0.52.1
ta-lib==0.6.4
toolz==1.1.0
tqdm==4.67.2
traitlets==5.14.3
typing_extensions==4.15.0
typing-inspection==0.4.2
tzdata==2025.3
tzlocal==5.3.1
uvicorn==0.41.0
vnpy==4.3.0
vnpy_algotrading==1.0.7
vnpy_chartwizard==1.0.4
vnpy_ctabacktester==1.3.0
vnpy_ctastrategy==1.4.1
vnpy_ctp==6.7.7.0
vnpy_datamanager==1.1.1
vnpy_mini==1.6.3.1
vnpy_mongodb==1.1.0
vnpy_optionmaster==1.1.0
vnpy_paperaccount==1.0.6
vnpy_portfoliomanager==1.0.3
vnpy_portfoliostrategy==1.1.1
vnpy_riskmanager==1.0.4
vnpy_rpcservice==1.0.6
vnpy_scripttrader==1.0.2
vnpy_spreadtrading==1.2.5
vnpy_sqlite==1.1.0
vnpy_vtp==0.0.1
vnpy_webtrader==1.0.5
websockets==16.0
wheel==0.46.3
zipp==3.23.0
```
