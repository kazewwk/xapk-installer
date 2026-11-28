# XAPK 安装器

在 Android 手机上从文件管理器、浏览器或应用内文件选择器打开安装包。应用离线运行，安装前显示应用信息、推荐的拆分组合和兼容性检查，再交给 Android 完成安装。

[从 GitHub Releases 下载 APK](https://github.com/kazewwk/xapk-installer/releases)

## 功能

- 支持 Android 7.0（API 24）及以上。
- 支持 XAPK v1/v2、SAI 导出的 APKS、未加密的 ZIP 格式 APKM、只含一套 APK 的 ZIP 和普通 APK。
- 自动选择拆分 APK：保留全部语言和屏幕密度，只跳过不适用本机的架构，详情页可查看每个拆分。
- 预检系统版本、目标 SDK、架构、签名、应用版本和剩余空间。安装失败时可查看和复制系统错误详情。
- 离开系统确认窗口后回到应用，可以点「继续安装」接着装；安装进度在进程重建后也能恢复。
- APK 安装成功后单独处理 OBB。最近 10 条安装记录保存在本机。
- 提供简体中文和英文，跟随系统深浅色，Android 12 及以上可开启动态取色。

## 截图

| 首页 | 安装包详情 | 安装中 | 安装完成 |
| --- | --- | --- | --- |
| ![首页与权限提示](docs/screenshots/home-permission-light.png) | ![更新详情与 OBB](docs/screenshots/detail-update-obb-light.png) | ![写入进度](docs/screenshots/install-writing-45-light.png) | ![安装完成及数据包路径](docs/screenshots/result-success-light.png) |
| ![首页（深色）](docs/screenshots/home-ready-dark.png) | ![拆分明细（深色）](docs/screenshots/detail-splits-expanded-dark.png) | ![等待系统确认（深色）](docs/screenshots/install-confirm-dark.png) | ![读取失败（深色）](docs/screenshots/result-read-error-dark.png) |

## 权限

| 权限 | 用途 |
| --- | --- |
| `REQUEST_INSTALL_PACKAGES` | 调用 Android 安装器，需要用户在设置中允许安装未知应用。 |
| `QUERY_ALL_PACKAGES` | 预检时按目标包名读取已安装版本与签名。应用不枚举或上传安装列表。 |
| `REQUEST_DELETE_PACKAGES` | 系统报告安装冲突后，按用户选择打开系统卸载确认。 |
| `READ_EXTERNAL_STORAGE`、`WRITE_EXTERNAL_STORAGE` | Android 10 及以下复制 OBB。 |

应用不申请 `INTERNET`，不收集任何数据。

## 构建与测试

需要 JDK 17、Android SDK Platform 37.2 和 Build Tools 37.0.0。通过 `ANDROID_HOME` 或本地 `local.properties` 指定 SDK。

```sh
./gradlew :app:testDebugUnitTest -Pscreenshots=skip :app:lintDebug :app:assembleDebug
./gradlew :app:assembleRelease
```

JVM 截图测试使用 Roborazzi 和假数据，尺寸为 393 × 851 dp、440 dpi，语言为简体中文。基准 PNG 在 GitHub Actions 上录制（`Screenshots` workflow，推送 `ui-*` 分支或手动触发），CI 的普通单测命令会校验它们；不同机器的字体渲染可能有差异，本地开发可用 `-Pscreenshots=skip` 跳过。本地录制：

```sh
./gradlew :app:testDebugUnitTest --tests '*InstallerScreenshotTest' -PrecordScreenshots=true
```

端到端安装测试需要一台已启动的 x86_64 模拟器和 Python 3。API 24 测试单 APK，API 34 测试 XAPK、SAI APKS 和离开确认后继续安装，API 36 测试 XAPK。如果连接了多台设备，用 `ANDROID_SERIAL` 指定测试模拟器。

```sh
./scripts/build-install-fixtures.sh
./scripts/run-install-e2e.sh
```

脚本从 `sample` 构建单 APK，用固定版本的 bundletool 从 AAB 生成 XAPK 和 SAI 布局的 APKS，并把样例放入 instrumentation APK。各用例验证实际安装的拆分并启动样例应用。如果测试失败，`build/e2e/` 会保留 instrumentation 输出、logcat 和截图。

本地 Release 构建在缺少签名变量时生成未签名 APK。版本标签触发 GitHub Actions 的签名构建，生成 Release APK 和 SHA-256 校验文件。

## 已知限制

- Android 11、12 和 13 的早期版本通常无法直接写入其他应用的 `Android/obb/<package>/`。直写失败时，应用通过 MediaStore 将数据包导出到 `Download/XAPK-OBB/<package>/`，结果页提示手动移动。APK 安装和 OBB 复制分别显示状态。 [AOSP Android 11 安装器挂载规则](https://android.googlesource.com/platform/frameworks/base/+/android-11.0.0_r48/services/core/java/com/android/server/StorageManagerService.java#4320) · [AOSP Android 14 安装器挂载规则](https://android.googlesource.com/platform/frameworks/base/+/android-14.0.0_r1/services/core/java/com/android/server/StorageManagerService.java#4420)
- 含 `toc.pb` 的 bundletool APK Set、可识别的加密 APKM、混装多套 APK 的 ZIP 均不受支持。系统会裁定实际安装结果，包括签名冲突和降级。
- 来自 `file://` 的路径受 Android 存储策略限制。无法读取时，可通过应用内文件选择器获取访问授权。

MIT 许可见 [LICENSE](LICENSE)。
