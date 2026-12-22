#!/usr/bin/env bash
set -euo pipefail

# ====== 配置区：只改这里 ======
UPSTREAM_REPO="vnpy"
ORIGIN_REPO="vnpy"      # 你 fork 的仓库名如果不同，就改这里
ORIGIN_OWNER="HanYuanDao"
UPSTREAM_OWNER="vnpy"
# =============================

ORIGIN_URL="git@github.com:${ORIGIN_OWNER}/${ORIGIN_REPO}.git"
UPSTREAM_URL="git@github.com:${UPSTREAM_OWNER}/${UPSTREAM_REPO}.git"

# 0) 确认远端
git remote set-url origin "$ORIGIN_URL"

if git remote get-url upstream >/dev/null 2>&1; then
  git remote set-url upstream "$UPSTREAM_URL"
else
  git remote add upstream "$UPSTREAM_URL"
fi
# git remote set-url 的语义：修改指定 remote 的 URL。 [oai_citation:1‡Git](https://git-scm.com/docs/git-remote?utm_source=chatgpt.com)

# 1) 拉齐 tags（推荐加 --prune；如果你要同步删除远端已删的 tag，可用 --prune-tags）
git fetch upstream --prune --tags
# --prune-tags 会在开启 --prune 时额外清理本地“远端已不存在”的 tags，注意它会删本地 tag。 [oai_citation:2‡Git](https://git-scm.com/docs/git-fetch?utm_source=chatgpt.com)

# 2) 取“最近的 tag”（按 creatordate 倒序，取第 1 个）
latest_tag="$(git for-each-ref --sort=-creatordate --count=1 --format='%(refname:short)' refs/tags)"
echo "Latest (most recently created) tag: $latest_tag"
# for-each-ref 支持按 key 排序并按 format 输出字段。 [oai_citation:3‡Git](https://git-scm.com/docs/git-for-each-ref?utm_source=chatgpt.com)

# 3) 基于该 tag 创建新分支并切换
branch="tag${latest_tag}"
git switch -c "$branch" "$latest_tag"

# 4) （可选）推到 fork
git push -u origin "$branch"
