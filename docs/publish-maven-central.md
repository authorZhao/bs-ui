# 发布到 Maven Central（操作手册）

> 维护者看的文档。使用者只需要知道坐标：`cn.pingyuanren:bs-ui-core` 等。
> 端点和规则是 2026-12-16 照着 central.sonatype.org 的官方文档核对过的。

- [0. 现状](#0-现状)
- [1. 一次性的准备（账号、签名钥匙）](#1-一次性的准备账号签名钥匙)
- [2. 哪些模块发、哪些不发](#2-哪些模块发哪些不发)
- [3. 版本号](#3-版本号)
- [4. 发之前过一遍](#4-发之前过一遍)
- [5. 两条路](#5-两条路)
- [6. 快照（可选）](#6-快照可选)
- [7. 这套东西验过什么、没验过什么](#7-这套东西验过什么没验过什么)
- [8. 排错](#8-排错)
- [9. 相关文件](#9-相关文件)

---

## 0. 现状（2026-12-16）

| | |
|---|---|
| 中央仓库上已有的 | `bs-ui-common`（0.3.1、0.3.2）、`bs-ui-core` / `bs-ui-res` / `bs-assets-skin` / `bs-assets-icons` / `bs-assets-emoji` / `bs-ui-core-all`（都是 0.3.2） |
| 仓库里现在的版本 | `0.4.16`（`gradle.properties` 的 `projectVersion`），**还没发**。得比 `0.4.15` 大——那是 gdx-md 在用的号；中央仓库上从 `0.3.2` 直接跳到 `0.4.16`，中间的号不补（2026-12-16 定的） |
| namespace | `cn.pingyuanren` 已经验证过了（对应域名 `pingyuanren.cn` 的 DNS TXT 记录） |
| 发布配置、脚本 | 就绪：`gradle/publish.gradle`（签名 + 两条路）、`deploy/publish-central.sh`（一键） |
| 账号和签名钥匙 | 只在放了钥匙的那台机器上有（`GRADLE_USER_HOME/gradle.properties`）；没放的那台只能 `publishToMavenLocal` |

## 1. 一次性的准备（账号、签名钥匙）

每个账号 / 每台发布机只做一回。

1. **Central Portal 账号**：<https://central.sonatype.com>。
2. **namespace**：已经有 `cn.pingyuanren` 了，不用再验。
3. **GPG 钥匙**：公钥要发布到一个 keyserver（`keyserver.ubuntu.com`），Central 用它核对签名。已经有一把在用的就不用再建。
4. **用户令牌**：Portal 里 Account → *Generate User Token*，得到一对用户名 / 口令（不是登录密码）。
5. **写进 Gradle 的属性文件**：`${GRADLE_USER_HOME}/gradle.properties`（没设这个环境变量就是 `~/.gradle/gradle.properties`）。**这个文件不进仓库。**

```properties
centralUser=<令牌的用户名>
centralToken=<令牌的口令>
signingKey=<GPG 私钥，armor 导出，换行写成 \n>
signingPassword=<私钥的口令>
```

`signingKey` 那一行这么生成（`sed -z` 把换行换成 `\n` 两个字符；macOS 自带的 sed 没有 `-z`，换 gsed）：

```bash
gpg --armor --export-secret-keys <钥匙号> | sed -z 's/\n/\\n/g'
```

> ⚠️ 只有写在 properties 文件里的时候 `\n` 才会被解成换行。用环境变量 `ORG_GRADLE_PROJECT_signingKey` 或者 `-PsigningKey=`
> 传的话，要给带真换行的原文；给一行 `\n` 的话 Gradle 报 `Could not read PGP secret key … secret key ring doesn't start
> with secret key tag: tag 0xffffffff`。

配没配好，不用联网就能验（能签名、能打出 zip 就对了）：

```bash
./gradlew centralBundle -PcentralRelease=true
```

## 2. 哪些模块发、哪些不发

| 模块 | 坐标 | 0.4.16 这一回 | 为什么 |
|------|------|:----:|------|
| `common` | `bs-ui-common` | 发 | 代码 |
| `core` | `bs-ui-core` | 发 | 代码 |
| `bs-res` | `bs-ui-res` | 发 | 代码 |
| `assets-skin` | `bs-assets-skin` | 发 | 纯资源，但 0.3.2 以后 13 个烘焙皮肤文件变过（TTF 和字符表没变） |
| `core-all` | `bs-ui-core-all` | 发 | 聚合包，POM 跟着上面几个走 |
| `assets-icons` | `bs-assets-icons` | **不发** | 纯资源；中央仓库上的 0.3.2 和仓库里的 4 个文件逐个 CRC 相同（2026-12-16 比的） |
| `assets-emoji` | `bs-assets-emoji` | **不发** | 同上，8 个文件逐个相同 |
| `demo` / `lwjgl3` / `teavm` | — | 不发 | 演示和启动器，没有坐标 |

icon / emoji 不重新发是 2026-12-16 定的（"毕竟都是资源，旧的就能用"）。两处配置跟着它走，**要一致**：

- **bundle 那条路**（打 zip）：各模块 `build.gradle` 里的 `ext.publishToCentral = true` 决定进不进包。要发的五个模块有这一行，
  `assets-icons` / `assets-emoji` 没有。
- **staging 那条路**（直接 PUT）：`deploy/publish-central.sh` 顶上的 `MODULES`（模块名）和 `ARTIFACTS`（坐标名）。
- **`core-all` 的依赖**：平时用工程依赖；带 `-PcentralRelease` 的时候 icon / emoji 两项换成中央仓库上已有的那一版
  （`gradle.properties` 的 `assetsPublishedVersion=0.3.2`），不然它的 POM 会去引一个不存在的 `bs-assets-icons:0.4.16`。

**以后资源改了要重发**：给 `assets-icons` / `assets-emoji` 的 `build.gradle` 加上 `ext.publishToCentral = true`，
把两个模块名加进脚本的 `MODULES` / `ARTIFACTS`，把 `assetsPublishedVersion` 改成新版本号，`core-all/build.gradle` 里那段
`if (project.hasProperty('centralRelease'))` 就可以删了。

## 3. 版本号

- 版本号在 `gradle.properties` 的 `projectVersion`。
- **不能带 `-SNAPSHOT`**：bundle 那条路直接不收；staging 那条路快照会去 snapshot 仓库（见第 6 节）。
- **一个版本号在 Central 上只能用一次**：发出去就改不了、删不掉。发错了只能换一个号重发。
- 发完打标签（`git tag v0.4.16`），再把 `projectVersion` 升到下一个号；README 里「引入」那一节的版本号也跟上。
- 不想改文件、只想临时换个号：`VERSION=0.4.16 deploy/publish-central.sh bundle`（脚本会把它当 `-PprojectVersion` 传给 Gradle）。

## 4. 发之前过一遍

- [ ] `projectVersion` 是正式版本号（不带 `-SNAPSHOT`）
- [ ] README / README.en 里「引入」那一节的版本号对得上
- [ ] 根目录有 `LICENSE` 和 `NOTICE`，NOTICE 里的依赖版本没过时
- [ ] `./gradlew build` 过（各个模块的测试、`:lwjgl3` 的 pak 打包都在里面）
- [ ] 第 2 节的三处配置（`publishToCentral` / 脚本的 `MODULES` / `assetsPublishedVersion`）是一致的
- [ ] `deploy/publish-central.sh pack` 打出来的包里，artifact 就是要发的那几个

## 5. 两条路

Central 没有官方的 Gradle 插件（见 [官方的 Gradle 页](https://central.sonatype.org/publish/publish-portal-gradle/)）。这里用 Gradle 自带的
`maven-publish` + `signing`，两条路都支持，账号和签名是同一套：

| | ① bundle（推荐） | ② staging |
|---|---|---|
| 走的接口 | Portal Publisher API（Portal 自己的接口） | OSSRH Staging API（给"只会 PUT"的工具留的兼容层） |
| 怎么传 | 签名后发到本地目录，打成一个 zip，上传这一个文件 | Gradle 一个文件一个文件地 PUT 上去 |
| 传完以后 | Portal 里直接有一个部署 | 还得再调一次 `manual/upload` 才在 Portal 里出现（脚本接着做） |
| 0.3.2 是怎么发的 | — | 就是这条 |

两条路**缺省都停在"通过校验、等人发布"**：包传上去了，外面还下载不到。到 <https://central.sonatype.com/publishing> 里点 Publish，
或者跑 `deploy/publish-central.sh release <部署号>`，才真发出去。**发布以后收不回。**

### 5.1 ① bundle

```bash
deploy/publish-central.sh bundle          # 打包 + 上传，停在"通过校验"
deploy/publish-central.sh release <部署号>   # 看一眼没问题，再发布
```

`bundle` 分开就是两步，中间可以检查、可以换机器：

```bash
deploy/publish-central.sh pack            # 只打包，不联网：build/central-bundle/bs-ui-<版本>.zip
deploy/publish-central.sh upload build/central-bundle/bs-ui-0.4.16.zip
```

zip 的根就是 Maven 仓库的目录布局：`cn/pingyuanren/<artifactId>/<版本>/`，每个模块 10 个文件
（主 jar、sources jar、javadoc jar、pom、Gradle 的 module 元数据，各带 `.asc` 和四种校验和）。纯资源模块的 sources / javadoc jar 是空的，Central 允许。
不想要了：`deploy/publish-central.sh drop <部署号>`。

包偏大（0.4.16 这一版带 javadoc 和皮肤里的 TTF，约 70 MB），上传要等一会儿；Central 的上限是 1 GB。

### 5.2 ② staging

```bash
deploy/publish-central.sh staging         # PUT + 转到 Portal，停在"通过校验"
deploy/publish-central.sh release <部署号>
```

PUT 完 Portal 里却看不到的时候（脚本没拿到部署号），看还停在兼容层里的仓库：

```bash
deploy/publish-central.sh repos           # 列出 key 和状态
```

### 5.3 不用脚本的时候：手工的几条 curl

令牌的用法是 `Authorization: Bearer <base64(用户名:口令)>`：

```bash
TOKEN=$(printf '%s:%s' "$CENTRAL_USER" "$CENTRAL_TOKEN" | base64 | tr -d '\n')

# 上传 bundle
curl -X POST -H "Authorization: Bearer $TOKEN" \
     --form bundle=@build/central-bundle/bs-ui-0.4.16.zip \
     "https://central.sonatype.com/api/v1/publisher/upload?name=bs-ui-0.4.16&publishingType=USER_MANAGED"
# 回话就是一个部署号

# 查状态
curl -X POST -H "Authorization: Bearer $TOKEN" \
     "https://central.sonatype.com/api/v1/publisher/status?id=<部署号>"

# 发布 / 丢弃
curl -X POST   -H "Authorization: Bearer $TOKEN" "https://central.sonatype.com/api/v1/publisher/deployment/<部署号>"
curl -X DELETE -H "Authorization: Bearer $TOKEN" "https://central.sonatype.com/api/v1/publisher/deployment/<部署号>"
```

Gradle 往 Staging API 的 PUT 走的是 HTTP Basic（同一对用户名 / 口令）。

## 6. 快照（可选）

快照不走 bundle，也没有校验那一套，直接 PUT 到 Central 的 snapshot 仓库：

- **先在 Portal 里给这个 namespace 开快照**：Namespaces 页 → `cn.pingyuanren` 那一行的下拉菜单 → *Enable SNAPSHOTs*（一次性）。
- 快照不校验、会被覆盖，而且大约 90 天以后会被清掉——它是给测试的人试用的，不是正式版本。

```properties
projectVersion=0.4.16-SNAPSHOT
```

```bash
deploy/publish-central.sh staging
# -> https://central.sonatype.com/repository/maven-snapshots/cn/pingyuanren/bs-ui-core/0.4.16-SNAPSHOT/
```

平时开发用 mavenLocal 就够了（`./gradlew publishToMavenLocal`），不一定需要往 Central 发快照。

## 7. 这套东西验过什么、没验过什么

**2026-12-16 在本机验过的**（没碰真的 Central——这台机器上没有账号和钥匙，而且发布要等人发话）：

- 用一把临时生成的、带口令的 GPG 钥匙按 `0.4.16` 走了一遍 `centralBundle`：包里正好是要发的五个 artifact
  （`bs-ui-common` / `bs-ui-core` / `bs-ui-res` / `bs-assets-skin` / `bs-ui-core-all`，各 50 个文件），没有 icon / emoji，没有 `maven-metadata.xml`。
- `core-all` 的 POM：`bs-ui-core:0.4.16`、`bs-assets-skin:0.4.16`、`bs-assets-emoji:0.3.2`、`bs-assets-icons:0.3.2`。
- 脚本对着本机的假服务器（imitation Portal Publisher API 和 OSSRH Staging API 的几个端点，会核对令牌）跑了 16 项，全过：
  `bundle` / `status` / `release` / `drop` / `staging`，以及该拦住的（快照版本打包、没账号、令牌不对）。

**没验过的**（第一次真发的时候留意）：

- 真 Central 的行为：校验规则怎么判、`manual/upload` 的回话里有没有 `deploymentId`（没有的话脚本会提示到 Portal 页面里看）、
  发布以后多久能在 `repo1.maven.org` 上下载到。
- 0.4.16 这一版在真 Central 上能不能过校验（0.3.2 那次是过的；之后 POM 元数据的规则没变）。
- 快照那条路一次没跑过。

## 8. 排错

| 现象 | 多半是 |
|------|--------|
| `Could not read PGP secret key` | `signingKey` 的格式不对，见第 1 节的提醒；或者口令不对 |
| 没有中央仓库的账号……（脚本退出来） | `gradle.properties` 里没有 `centralUser` / `centralToken`，或者环境变量没设 |
| HTTP 401 | 令牌不对，或者用的是 OSSRH 时代的旧令牌（要 Portal 里生成的） |
| HTTP 403 | namespace 不是你的：`cn.pingyuanren` 已经验证过，别改 group |
| 部署的状态是 `FAILED` | `status <部署号>` 看 `errors`：少签名、少 sources / javadoc、POM 缺必填项、版本号已经发过，都是常见的 |
| staging 传完了，Portal 里什么都没有 | 没调 `manual/upload`。`deploy/publish-central.sh repos` 列出仓库，再按提示转过去 |
| staging 里有一个坏掉的仓库，后面的发布都进不去 | 上一次传到一半失败了。`repos` 找到它的 key，`curl -X DELETE …/manual/drop/repository/<key>` 丢掉 |
| `Could not PUT …` 连不上 | 网络 / 代理。端点能用 `-PcentralStagingUrl=` 换（脚本认环境变量 `CENTRAL_STAGING_URL`） |
| 包里多了 / 少了模块 | 看第 2 节：`ext.publishToCentral`、脚本的 `MODULES`、`assetsPublishedVersion` 三处对不对 |
| `core-all` 解析不了 `bs-assets-icons:0.3.2` | 这台机器连不上中央仓库。这两个坐标只在那儿有 |
| 发完了想改 | 改不了。Central 上的东西不可变，换一个版本号重发 |

Central 按月限制发布的文件数、发布次数和总大小（见 [Maven Central Publishing Limits](https://central.sonatype.org/publish/maven-central-publishing-limits/)），平时发版本碰不到。

## 9. 相关文件

| 文件 | 干什么 |
|------|--------|
| `gradle/publish.gradle` | 各库模块的发布配置：sources / javadoc jar、POM 元数据、签名、两个仓库（`centralPortal` / `centralBundle`）、根工程上的 `centralBundle` 任务 |
| 各模块 `build.gradle` | `ext.publishArtifactId` / `publishDescription` / `publishToCentral` + `apply from: gradle/publish.gradle` |
| `core-all/build.gradle` | 往外发的时候 icon / emoji 两项依赖钉在中央仓库已有的版本上 |
| `gradle.properties` | `projectVersion`、`assetsPublishedVersion` |
| `deploy/publish-central.sh` | 一键脚本：`staging` / `pack` / `upload` / `bundle` / `status` / `release` / `drop` / `repos`。Windows 上在 Git Bash 里跑 |

官方文档：[要求](https://central.sonatype.org/publish/requirements/) · [上传 bundle](https://central.sonatype.org/publish/publish-portal-upload/) ·
[Publisher API](https://central.sonatype.org/publish/publish-portal-api/) · [OSSRH Staging API](https://central.sonatype.org/publish/publish-portal-ossrh-staging-api/) ·
[快照](https://central.sonatype.org/publish/publish-portal-snapshots/)。同一套配置在 gdx-backend 仓库里也有一份。
