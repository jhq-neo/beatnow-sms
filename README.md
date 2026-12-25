# beatnow · 别闹

**源码公开，非商业用途免费。** 自 v0.2.1 起，未经另行授权，不得将本项目用于商业目的。[查看许可全文](LICENSE)

一款安卓短信提醒工具。普通短信照常接收，符合你设置的号码和内容的短信会触发持续响铃和振动。希望你只在试响时听见它。

**[下载安卓安装包 beatnow.apk](https://jhq-neo.github.io/beatnow-sms/beatnow.apk)**　·　[GitHub 备用下载](https://github.com/jhq-neo/beatnow-sms/releases/latest/download/beatnow.apk)　·　[手机网页](https://jhq-neo.github.io/beatnow-sms/)　·　[版本说明与校验值](https://github.com/jhq-neo/beatnow-sms/releases/latest)

<img src="docs/beatnow-qr.png" alt="扫码打开 beatnow 下载页" width="150">

需要能接收短信的 Android 8.0 或更高版本手机。暂无 iOS 版。安装请选择 `beatnow.apk`，页面上的 Source code 是给开发者的源码。

## 第一次使用

1. 用手机浏览器打开上面的下载链接，确认来源后打开 APK，按系统提示安装。
2. 打开 beatnow，开启「监控新短信」，按提示允许接收短信和发送通知。首页应显示「监控中」。
3. 展开「12123 挪车提醒」，用自己收到过的挪车短信核对号码和措辞。各地短信可能不同，可以直接修改规则。
4. 点首页右上角设置，进入「铃声与振动」，手机远离耳边，点「完整试响」。确认声音和振动正常后点「停止响铃」。

试响用来检查声音和振动。想确认锁屏时能否触发，可以临时添加一条规则，填另一部手机的号码和「测试提醒」，锁屏后用那部手机发一条匹配的普通短信。测试后删除规则。

## 提醒怎么触发

发件号码和短信内容需要同时匹配。预设号码 `12123#` 可匹配 12123 和以它开头的更长号码。预设内容为 `请#驶离`、`请#挪车`、`请#移车`，符合任一行即可。比如「请立即驶离」就会匹配第一行。号码中的 `#` 代表任意长度的数字，内容中的 `#` 代表任意长度的文字。

也可点「＋」添加值班告警等自定义规则。收到匹配短信后，可在警报页或通知栏停止响铃。停铃后倒计时继续，点「关闭」结束显示。

**收到通知请及时处理。** 10 分钟从本机收到短信时开始计算，仅供参考。短信可能延迟，实际要求以当地通知为准。beatnow 是个人开发的提醒工具，不提供免罚申报，也无法保证免罚。

## 权限和隐私

- 新短信在本机匹配，不读取历史收件箱，不发送或上传短信。独立版未申请联网权限。本机保存最近一次匹配的短信和警报状态，首页可删除最近记录。
- 在「运行检查」里查看通知、后台运行和锁屏设置。全屏提醒可选。部分手机需要允许后台自启动，勿扰模式需要允许闹钟。系统拦截、强行停止、后台限制和通话都可能影响提醒。
- 重启后保留监控开关，平时由系统收到短信时唤起。请在自己的手机上验证。

## 从源码构建

使用 JDK 17、Android SDK Platform 35、Build Tools 35.0.0，配置 `JAVA_HOME` 和 `ANDROID_HOME`。Windows 使用 `.\gradlew.bat`，macOS 和 Linux 使用下列命令。

```sh
sh gradlew :sms-monitor:testReleaseUnitTest :sms-monitor:lintRelease :sms-monitor:assembleRelease
sh gradlew :sms-monitor:assembleDebug
```

输出在 `sms-monitor/build/outputs/apk/`。本地 release 默认未签名，安装前需要自行签名。调试包仅供开发测试。应用包名为 `com.jhq.smsmonitor`。

反馈问题时请提供手机型号、系统版本和应用版本。请勿公开真实手机号、车牌、地点、验证码或完整短信截图。

## 发行与许可

GitHub Releases 发布的 APK 使用独立发行密钥签名。签名证书 SHA-256 为 `0a5398e1bf664663c093b6fe886c712f6f1c016bdcc39a6ff675ffe5cd732d71`。如已安装同包名的调试版，请先保存自定义规则。调试版和正式版签名不同，不能直接覆盖安装。

自 v0.2.1 起，本项目的原创代码、应用和网站素材采用 [PolyForm Noncommercial License 1.0.0](LICENSE)。你可以按许可条款为非商业目的使用、研究、修改和分享。将本项目用于商业产品或服务须另获授权。分发时请附上许可全文或[官方许可链接](https://polyformproject.org/licenses/noncommercial/1.0.0)，并保留以下声明。

Required Notice: Copyright (c) 2026 jhq-neo

v0.2.0 已下架。此前按 MIT 许可获得的副本仍适用原许可。第三方组件仍遵循各自的条款，见 [Lucide 与 Feather 许可](sms-monitor/src/main/assets/ICON-LICENSE.txt) 和 [Gradle Wrapper 的 Apache License 2.0](gradle/wrapper/LICENSE-2.0.txt)。
