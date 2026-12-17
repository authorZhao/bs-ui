# Plan: deploy/ 发布脚本（bat + sh）+ publish.gradle 启用远程

## 目标

无参 → 7 个模块（bs-res, common, assets-skin, assets-emoji, assets-icons, core, core-all）`publish` 到 mavenLocal。
`remote` 参数 → 同时发布到 gradle.properties 里预填的远程仓库（snapshot/release 二选一）。

## 关键事实（确认）
- `:module:publish` 自动触发 `sourcesJar` + `javadocJar`（publish.gradle 里 javadocJar dependsOn javadoc，publication 把 sourcesJar/javadocJar attach 到主产物；gradle 的 publish task 会把它们一起生成 + 推送）。所以**不需要显式跑 sourcesJar**。
- core-all 依赖 core + 3 assets，gradle 跨项目 publish 按依赖 DAG 排序，把 7 个 publish 一起列上即可，core-all 自动在最后。
- `publishing.repositories` 列表里的每个 repo 都会被推送。所以本地模式只列 `mavenLocal`，远程模式追加远程 repo（两个都推，无害）。

## 改动

### 1. `gradle.properties` 加远程仓库字段（留空占位，用户自填）
```properties
# === Maven 远程发布（可选，留空=禁用）===
# deploy/publish.sh remote  /  publish.bat remote 时读取这三项。
# bsUiRepoUrl 留空则远程模式直接报错退出。
bsUiRepoUrl=
bsUiRepoUser=
bsUiRepoPass=
# 发布到 snapshots 仓库还是 releases 仓库（snapshot 通常是 -SNAPSHOT 版本）
# 也可以直接在 url 里区分，这里仅用作脚本提示
```

### 2. `gradle/publish.gradle` 解注释远程块 + 改为条件启用
当前 92-117 行 `repositories {}` 里远程 maven 块全部注释。改为：

```groovy
repositories {
    // 本地：无参默认始终推 ~/.m2
    mavenLocal()

    // 远程：仅当 -PbsUiPublishRemote=true 且 gradle.properties 配了 bsUiRepoUrl 时启用
    if (project.hasProperty('bsUiPublishRemote')
            && project.findProperty('bsUiRepoUrl')) {
        maven {
            name = 'remote'
            url = project.findProperty('bsUiRepoUrl')
            credentials {
                username = findProperty('bsUiRepoUser') ?: ''
                password = findProperty('bsUiRepoPass') ?: ''
            }
        }
    }
}
```

（删掉原来那一大段注释示例，注释保留一行说明如何在 gradle.properties 里填）

### 3. `deploy/publish.sh`（新建，bash）

```bash
#!/usr/bin/env bash
# bs-ui 一键发布 7 个库模块（bs-res/common/assets-skin/assets-emoji/assets-icons/core/core-all）。
#   ./deploy/publish.sh           → 仅发布到 mavenLocal（~/.m2）
#   ./deploy/publish.sh remote    → 同时发布到 gradle.properties 里的远程仓库
#
# 依赖：publishing 配置见 gradle/publish.gradle；远程 URL/凭证见 gradle.properties 的
# bsUiRepoUrl / bsUiRepoUser / bsUiRepoPass。
set -euo pipefail

# 切到项目根（脚本可从任意目录调用）
cd "$(dirname "$0")/.."

MODE="${1:-local}"
GRADLE="./gradlew"

# 要发布的模块（依赖顺序无所谓，gradle 按 DAG 自动排序）
MODULES=(
  :bs-res:publish
  :common:publish
  :assets-skin:publish
  :assets-emoji:publish
  :assets-icons:publish
  :core:publish
  :core-all:publish
)

case "$MODE" in
  local)
    echo "==> 发布到 mavenLocal"
    "$GRADLE" "${MODULES[@]}" --console=plain
    ;;
  remote)
    # 预检：gradle.properties 必须填了 bsUiRepoUrl
    URL=$(grep -E "^bsUiRepoUrl=" gradle.properties | cut -d= -f2- | tr -d ' \r')
    if [ -z "$URL" ]; then
      echo "ERROR: remote 模式需要在 gradle.properties 里配置 bsUiRepoUrl" >&2
      exit 1
    fi
    echo "==> 发布到 mavenLocal + 远程：$URL"
    "$GRADLE" "${MODULES[@]}" -PbsUiPublishRemote=true --console=plain
    ;;
  *)
    echo "用法: $0 [local|remote]" >&2
    echo "  无参/local → mavenLocal" >&2
    echo "  remote     → mavenLocal + 远程仓库（需 gradle.properties 配置）" >&2
    exit 2
    ;;
esac
```

### 4. `deploy/publish.bat`（新建，Windows 批处理）

等效逻辑，用 bat 语法。`findstr` 解析 gradle.properties。

```bat
@echo off
REM bs-ui 一键发布 7 个库模块
REM   publish.bat           REM → mavenLocal
REM   publish.bat remote    REM → mavenLocal + 远程
setlocal enabledelayedexpansion

REM 切到项目根
cd /d "%~dp0\.."

set "MODE=%~1"
if "%MODE%"=="" set "MODE=local"

set "MODULES=:bs-res:publish :common:publish :assets-skin:publish :assets-emoji:publish :assets-icons:publish :core:publish :core-all:publish"

if /i "%MODE%"=="local" (
    echo ==^> 发布到 mavenLocal
    call gradlew.bat %MODULES% --console=plain
    exit /b !errorlevel!
)

if /i "%MODE%"=="remote" (
    REM 预检 bsUiRepoUrl
    set "REPO_URL="
    for /f "tokens=1,* delims==" %%a in ('findstr /b /c:"bsUiRepoUrl=" gradle.properties') do (
        set "REPO_URL=%%b"
    )
    REM 去空格
    set "REPO_URL=!REPO_URL: =!"
    if "!REPO_URL!"=="" (
        echo ERROR: remote 模式需要在 gradle.properties 里配置 bsUiRepoUrl 1>&2
        exit /b 1
    )
    echo ==^> 发布到 mavenLocal + 远程：!REPO_URL!
    call gradlew.bat %MODULES% -PbsUiPublishRemote=true --console=plain
    exit /b !errorlevel!
)

echo 用法: %0 [local^|remote] 1>&2
echo   无参/local -^> mavenLocal 1>&2
echo   remote     -^> mavenLocal + 远程仓库 1>&2
exit /b 2
```

## 关键文件清单
- `gradle.properties`（追加 3 个字段）
- `gradle/publish.gradle`（解注释远程块，改条件启用）
- `deploy/publish.sh`（新建）
- `deploy/publish.bat`（新建）

## 验证步骤
1. `./deploy/publish.sh`（或 .bat）—— 7 模块进 `~/.m2`，看 BUILD SUCCESSFUL
2. 检查 `~/.m2/repository/com/git/bs/` 下出现 7 个目录（bs-ui-res, bs-ui-common, bs-assets-skin, bs-assets-emoji, bs-assets-icons, bs-ui-core, bs-ui-core-all），每个含主 jar + sources + javadoc + .pom
3. `./deploy/publish.sh` 不配 bsUiRepoUrl 跑 `remote` —— 报预检错误退出（不调 gradle）
4. 临时在 gradle.properties 填一个假 url（如 https://example.invalid/repo）跑 remote —— gradle 会连不上、报清晰错误（证明远程 repo 被启用）
