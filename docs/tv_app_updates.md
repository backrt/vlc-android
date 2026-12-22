# VLC 社区版 Android TV 应用更新

## 生成发布包

使用现有正式签名构建提供的 APK。签名证书必须与用户当前安装的 VLC 社区版相同。更新器比较实际安装包的 `versionCode`，VLC 各 ABI 的版本代码可能不同。

```sh
python3 tools/package_app_update.py --sdk "$ANDROID_HOME" \
  --abi arm64-v8a=/path/to/arm64-v8a.apk \
  --abi armeabi-v7a=/path/to/armeabi-v7a.apk \
  --notes '改善电视端播放体验' --out work/vlc-tv/release
```

可用 `--apk /path/to/universal.apk` 提供通用包，也可与 `--abi ABI=APK` 同时使用。脚本通过 `aapt` 和 `apksigner verify` 读取实际包名、版本、minSdk、ABI 与证书，并计算大小和 SHA-256。可用 `--signer-sha256` 对照已发布 APK 的证书指纹。只发布分架构包时，清单不含顶层下载字段。设备依照 `Build.SUPPORTED_ABIS` 选择适用项，配置了通用包时可回退。

## 发布与生效

1. 在仓库 Actions Variables 中设置 `VLC_TV_SIGNER_SHA256` 为正式签名证书的 SHA-256。
2. 以脚本输出的 `release-assets/<tag>/` 目录名为标签。把其中的 APK、`asset.json`，以及 `update-manifest/vlc-tv/config.json` 一并暂存至 `codex/tv-app-upload/<tag>` 分支的 `tv-app-upload/`。先推送对应标签，再推送暂存分支。工作流重新验签并从 APK 重建清单，核对一致后创建 Release。
3. 验证 Release 的每个附件可公开下载且 SHA-256 一致，然后把清单发布到 `update-manifest` 分支的 `vlc-tv/config.json`。完成后可以删除暂存分支。
4. 逐个检查 GitHub Raw、Fastly jsDelivr、jsDelivr CDN 与 GitHub Contents API 返回的版本。jsDelivr 的分支缓存可能延迟。客户端记录 GitHub 源站已确认的版本，并拒绝旧清单或同版本的不同附件。发布修正包须提高版本代码。

`forceUpdate` 和 `minSupportedVersionCode` 可通过脚本参数设置。升级建议仅出现在用户主动打开的更新页，返回键始终可用。首次静默检查约在电视首页启动 3 秒后开始，成功后节流 6 小时，失败后节流 15 分钟。用户仍可手动检查。

## 国内镜像与真机验收

- 可传入 `-PappUpdateMirrorBase=https://cdn.example.com/vlc-tv/`。将 Release 中相同字节的已签名 APK 放在镜像的 `<tag>/<filename>`。清单始终使用本仓库的 GitHub Release URL。镜像失败时自动回退 GitHub。
- 断点续传要求镜像提供强 ETag、`Range` 支持和匹配的 `Content-Range`。验收时测试下载中断续传、手动取消、错误哈希、已验证下载重新打开以及授权返回后续装。
- Debug 回环测试可使用 `-PappUpdateTestBase=http://127.0.0.1:18769/`。用 `--debug` 打包同一 Debug 签名、版本代码更高的 APK。将 `update-manifest/vlc-tv/config.json` 和 `release-assets/<tag>/<filename>` 分别映射到 HTTP 根目录下的 `vlc-tv/config.json` 和 `<tag>/<filename>`。在连接的电视使用 `adb reverse tcp:18769 tcp:18769` 指向开发机。内部 Debug Intent 也可传 `org.videolan.television.update.TEST_BASE`，空字符串切回线上源。正式包仅使用 HTTPS，旧版 Nightly 手动安装入口仅在 Debug 可用。
- Android 8 及以上首次安装时，在系统设置允许 VLC 社区版安装未知来源应用。返回后更新器重新验证 APK，并打开系统安装确认界面。
