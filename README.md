# XAPK 安装器

在 Android 手机上从文件管理器、浏览器或应用内文件选择器打开安装包。应用离线运行，安装前显示应用信息、推荐的拆分组合和兼容性检查，再交给 Android 完成安装。

[从 GitHub Releases 下载 APK](https://github.com/kazewwk/xapk-installer/releases)

## 功能

- 支持 Android 7.0（API 24）及以上。
- 支持 XAPK v1/v2、APKS、未加密的 APKM、含 APK 的 ZIP 和普通 APK。
- 按本机架构、屏幕密度和语言推荐拆分 APK，可手动调整和恢复推荐选择。
- 预检系统版本、架构、签名、应用版本和剩余空间。安装失败时可查看和复制系统错误详情。
- APK 安装成功后单独处理 OBB。最近 10 条安装记录保存在本机。
- 提供简体中文和英文，跟随系统深浅色，Android 12 及以上可开启动态取色。

## 截图

| 首页 | 更新与 OBB | 写入安装包 | 安装结果 |
| --- | --- | --- | --- |
| ![首页与权限提示](docs/screenshots/home-permission-light.png) | ![更新详情与 OBB](docs/screenshots/detail-update-obb-light.png) | ![写入进度](docs/screenshots/install-writing-45-light.png) | ![安装完成及数据包路径](docs/screenshots/result-success-light.png) |

## 权限

| 权限 | 用途 |
| --- | --- |
| `REQUEST_INSTALL_PACKAGES` | 调用 Android 安装器，需要用户在设置中允许安装未知应用。 |
| `QUERY_ALL_PACKAGES` | 预检时按目标包名读取已安装版本与签名。应用不枚举或上传安装列表。 |
| `REQUEST_DELETE_PACKAGES` | 签名冲突时按用户选择打开系统卸载确认。 |
| `READ_EXTERNAL_STORAGE`、`WRITE_EXTERNAL_STORAGE` | Android 10 及以下复制 OBB。 |
| `MANAGE_EXTERNAL_STORAGE` | Android 11 及以上仅在含 OBB 的安装成功且首次写入失败后，引导用户授权重试。 |

应用不申请 `INTERNET`，不收集任何数据。

## 构建与测试

需要 JDK 17、Android SDK Platform 37.2 和 Build Tools 37.0.0。通过 `ANDROID_HOME` 或本地 `local.properties` 指定 SDK。

```sh
./gradlew :app:testDebugUnitTest -Pscreenshots=skip :app:lintDebug :app:assembleDebug
./gradlew :app:assembleRelease
```

CI 的构建命令暂用 `-Pscreenshots=skip` 跳过截图套件。

JVM 截图测试使用 Roborazzi 和假数据，尺寸为 393 × 851 dp、440 dpi，语言为简体中文。普通单测命令同时验证截图。更新基准 PNG 时运行：

```sh
./gradlew :app:testDebugUnitTest --tests '*InstallerScreenshotTest' -PrecordScreenshots=true
```

端到端安装测试需要一台已启动的 Android 14 x86_64 模拟器和 Python 3。如果连接了多台设备，用 `ANDROID_SERIAL` 指定测试模拟器。

```sh
./scripts/build-install-fixtures.sh
./scripts/run-install-e2e.sh
```

脚本用固定版本的 bundletool 从 `sample` 的 AAB 生成 XAPK 和 APKS，并把样例放入 instrumentation APK。两项测试分别安装并启动样例应用。如果测试失败，`build/e2e/` 会保留 instrumentation 输出、logcat 和截图。

本地 Release 构建在缺少签名变量时生成未签名 APK。版本标签触发 GitHub Actions 的签名构建，生成 Release APK 和 SHA-256 校验文件。

## 已知限制

- Android 11 及以上，写入其他应用的 `Android/obb/<package>/` 取决于系统版本、安装器 AppOp、存储策略和厂商实现。「所有文件访问权限」也可能写入失败，系统文件选择器不能授予该目录访问。应用会尝试回退到 `Download/XAPK-OBB/<package>/` 并显示路径。如果 Download 也不可写，会提示从原包手动提取。OBB 复制结果独立于 APK 安装结果。[Android 11 存储规则](https://developer.android.com/about/versions/11/privacy/storage)、[AOSP Android 11 安装器挂载规则](https://android.googlesource.com/platform/frameworks/base/+/android-11.0.0_r48/services/core/java/com/android/server/StorageManagerService.java#4320)、[AOSP 当前挂载规则](https://android.googlesource.com/platform/frameworks/base/+/refs/heads/main/services/core/java/com/android/server/StorageManagerService.java#4626)
- 加密 APKM、无法确定基础 APK 的归档、多个设备变体混装的 APKS 不受支持。拆分不完整、降级和系统策略限制由 Android 安装器最终裁定。
- 来自 `file://` 的路径受 Android 存储策略限制。无法读取时，可通过应用内文件选择器获取访问授权。

MIT 许可见 [LICENSE](LICENSE)。
