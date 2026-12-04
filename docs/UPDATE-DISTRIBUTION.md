# AuraMinis 更新与下载 / Updates and downloads

## 用户入口 / For users

应用进入前台后可在后台检查 AuraMinis 正式版。不在启动流程里等待网络，也不自动下载或安装 APK。发现新版本后，从应用内的更新入口自行打开 GitHub Releases；如果该版本提供中国移动云盘镜像，也可手动选择云盘。

AuraMinis can check for stable AuraMinis releases in the background after entering the foreground. It does not wait for the network during startup or automatically download or install an APK. Open GitHub Releases from the update entry, or choose the China Mobile Cloud Drive mirror if the release provides one.

## 发布核对 / Maintainer checklist

- GitHub 和镜像使用同一个已签名的 APK，不重新打包。发布前核对包名、递增的 `versionCode`、签名证书及 SHA-256；在 GitHub Release 公布 APK 的 SHA-256。
- 云盘不提供镜像时，只显示 GitHub 下载入口。需要为某一版本启用镜像时，在该版 Release 正文中另起一行写 `<!-- auraminis-139-share: https://yun.139.com/shareweb/#/w/i/SHARE_ID -->`。替换为实际公开分享网址，保留网址内的 `#/w/i/`；不要附上云盘口令或其他分享文案。配置前请确认分享中能找到同版本的签名 APK。
- 社区网站可以聚合下载、更新日志、使用指南、Issue 与 PR；它不是应用检查更新的必要依赖。

- Use the same signed APK on GitHub and the mirror. Before release, check the package ID, increased `versionCode`, signing certificate, and SHA-256; publish the APK's SHA-256 in the GitHub Release.
- If no mirror is provided, offer GitHub only. To add one, put `<!-- auraminis-139-share: https://yun.139.com/shareweb/#/w/i/SHARE_ID -->` on its own line in that release's notes. Use the public share URL, including its `#/w/i/` route, without copying the share message or app code. Check that the share contains the same signed APK as the GitHub release.
- A community website may aggregate downloads, changelogs, guides, issues and pull requests. It is not required for in-app update checks.
