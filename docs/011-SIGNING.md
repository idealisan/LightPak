# APK 签名与 GitHub Secrets

GitHub Actions 在检测到签名 secrets 后，会额外构建并上传**已签名的 release APK**；没有配置 secrets 时仍会构建 debug APK，不影响日常 CI。

## 需要配置的 Repository Secrets

在 GitHub 仓库 `Settings → Secrets and variables → Actions → New repository secret` 中逐项添加：

| Secret 名 | 说明 |
| --- | --- |
| `LP_KEYSTORE_BASE64` | release keystore 的 Base64 单行文本 |
| `LP_KEYSTORE_PASSWORD` | keystore 存储密码 |
| `LP_KEY_ALIAS` | 密钥别名，当前为 `lightpak` |
| `LP_KEY_PASSWORD` | 密钥密码，当前与存储密码相同 |

四项都配置好才能启用签名构建；只配一部分会导致 release 构建失败。

## 本地生成的数据

签名相关的临时文件一律放在项目内 `TMP/`（**已 gitignore，不会提交**），不要使用系统临时目录。这些文件是**本机生成、按机器各自保存**的，不会随仓库分发；若当前机器上没有，按下面的「重新生成」步骤创建。

生成后待填入 GitHub 的值整理在 `TMP/github-secrets.txt`，文件里每行是 `NAME=value`，直接把 value 复制到 GitHub 对应 secret 即可。相关文件：

- `TMP/lightpak-release.jks` — keystore 本体
- `TMP/lightpak-release.jks.b64` — Base64 文本
- `TMP/.signing-pass` — 密码备份

建议证书参数：RSA 2048，SHA256withRSA，有效期 10000 天，别名 `lightpak`，DN 为 `CN=LightPeak, OU=LightPeak, O=LightPeak, L=Beijing, ST=Beijing, C=CN`。

## 安全提示

- 这是**自签名**证书，仅用于分发验证；如需上架应用商店或长期正式分发，请替换为你自己的正式 keystore。
- keystore 与密码一旦丢失，将无法用同一签名更新已安装应用。请保存在安全位置，不要提交到仓库。
- 修改本地 `TMP/` 里的文件前请备份；按仓库约定，任务结束前不要清理这些临时文件。

## 重新生成（可选）

```bash
date "+%Y-%m-%d %H:%M:%S"
# 在仓库根目录执行。keytool 来自 JDK 17；若不在 PATH 中，改用 "$JAVA_HOME/bin/keytool"。
KEYTOOL=keytool
PASS=$(openssl rand -base64 24 | tr -d '/+=' | cut -c1-24)
"$KEYTOOL" -genkeypair -v -keystore TMP/lightpak-release.jks -alias lightpak \
  -keyalg RSA -keysize 2048 -validity 10000 -storepass "$PASS" -keypass "$PASS" \
  -dname "CN=LightPeak, OU=LightPeak, O=LightPeak, L=Beijing, ST=Beijing, C=CN"
base64 < TMP/lightpak-release.jks | tr -d '\n' > TMP/lightpak-release.jks.b64
printf 'LP_KEYSTORE_BASE64=%s\nLP_KEYSTORE_PASSWORD=%s\nLP_KEY_ALIAS=lightpak\nLP_KEY_PASSWORD=%s\n' \
  "$(cat TMP/lightpak-release.jks.b64)" "$PASS" "$PASS" > TMP/github-secrets.txt
```

## CI 行为

- `push` 到 `master` / PR / 手动触发：跑单测 + 构建 arm64-v8a 与 x86_64 两个 debug APK，分别上传 artifact。
- 推送 `v*` tag：**必须**配置完整的四项签名 secrets，否则 CI 直接失败（不会静默跳过、也不会产出 Release）；配置齐全时构建两个 ABI 的已签名 release APK，校验签名后一起附加到 GitHub Release。
- APK 同时包含 `arm64-v8a` 与 `x86_64` 两个独立产物（分别构建、分别签名、分别命名）。
