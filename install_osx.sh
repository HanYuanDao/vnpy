#!/usr/bin/env bash
set -euo pipefail

cd "$(dirname "$0")"
interpreter=${1:-python3}
index_url=${2:-https://pypi.org/simple}
requirements=requirements_xinqi_450.txt

"$interpreter" -c '
import sys
from pathlib import Path
prefix = Path(sys.prefix)
if sys.version_info[:2] != (3, 13) or prefix.name == "vnpymaster_313" or (
    sys.prefix == sys.base_prefix and not (prefix / "conda-meta").is_dir()
):
    sys.exit("请先激活新版 Python 3.13 环境，如 conda activate vnpy4xinqi_450。")
'

if command -v brew >/dev/null && ta_prefix=$(brew --prefix ta-lib 2>/dev/null) && [[ -d "$ta_prefix/lib" ]]; then
    export TA_INCLUDE_PATH="$ta_prefix/include"
    export TA_LIBRARY_PATH="$ta_prefix/lib"
elif ! "$interpreter" -c 'import talib' 2>/dev/null; then
    echo "请先安装 TA-Lib C 库（brew install ta-lib）。" >&2
    exit 1
fi

while read -r flag path marker branch revision extra; do
    [[ "$flag" == "-e" && "$path" != "." ]] || continue
    if [[ ! "$path" =~ ^\./src/vnpy-([a-z]+)$ || "$marker" != "#" || "$branch" != codex/* || ! "$revision" =~ ^[0-9a-f]{40}$ || -n "$extra" ]]; then
        echo "无效的组件清单行：$path" >&2
        exit 1
    fi
    repo="vnpy_${path#./src/vnpy-}"
    if [[ ! -e "$path" ]]; then
        git clone --no-tags --single-branch --branch "$branch" "git@github.com:HanYuanDao/$repo.git" "$path"
        if [[ $(git -C "$path" rev-parse HEAD) != "$revision" ]]; then
            git -C "$path" switch --detach "$revision"
        fi
        if [[ "$repo" != vnpy_vtp ]]; then
            git -C "$path" remote add upstream "git@github.com:vnpy/$repo.git"
        fi
    fi
    if [[ ! -e "$path/.git" || $(git -C "$path" rev-parse HEAD) != "$revision" || -n $(git -C "$path" status --porcelain) ]]; then
        echo "$path 存在改动或提交不匹配，请手动检查。脚本不会覆盖已有源码。" >&2
        exit 1
    fi
done < "$requirements"

"$interpreter" -m pip install --use-pep517 --index-url "$index_url" -r "$requirements"
"$interpreter" -m pip check
"$interpreter" -c 'import vnpy, talib; print("vn.py", vnpy.__version__, "TA-Lib", talib.__version__)'
