<div align="center">
  <img src="app/src/main/res/drawable/logo.png" alt="CV Toolkit" width="220"/>

  <h3>网络诊断、日常工具与开放数据，一个 Android 应用全搞定</h3>

  [![Android 7.0+](https://img.shields.io/badge/Android-7.0%2B-3DDC84.svg?logo=android&logoColor=white)](#自行构建)
  [![Kotlin](https://img.shields.io/badge/Kotlin-2.5.0-7F52FF.svg?logo=kotlin&logoColor=white)](https://kotlinlang.org)
  [![Jetpack Compose](https://img.shields.io/badge/Jetpack%20Compose-Material%203-4285F4.svg)](https://developer.android.com/jetpack/compose)

  **[下载 APK](https://github.com/osscv/CVToolkit/raw/refs/heads/main/app/release/files/CVToolkit-V11-release.apk)** · [自行构建](#自行构建) · [English](README.md)

  版权所有 © 2024-2026 [Khoo Lay Yang](https://www.dkly.net)，保留所有权利。<br>
  使用本仓库时，**必须**保留所有作者署名。详见[许可与署名](#许可与署名)。
</div>

<p align="center">
  <img src="docs/screenshots/home.png" width="24%" alt="首页：搜索、分类与连接状态"/>
  <img src="docs/screenshots/ping.png" width="24%" alt="Ping 测试：实时丢包与延迟统计"/>
  <img src="docs/screenshots/transit.png" width="24%" alt="马来西亚火车与巴士实时地图"/>
  <img src="docs/screenshots/data.png" width="24%" alt="开放数据页面：关键数字与图表"/>
</p>

CV Toolkit 把 132 个工具放在一个搜索框后面：测试网络、查询 IP、合并 PDF、转换照片，或者看看火车开到了哪里。无需注册账号，大多数工具离线也能用。

## 亮点

- **实时统计的 Ping 测试。** 每收到一个回复，已发送与丢失的数据包、丢包率，以及平均、最低和最高延迟都会即时更新。持续 Ping 可同时监测多个主机并绘制图表。
- **云与 CDN 延迟。** 对比 14 家服务商的 300 多个区域，包括 AWS、Google Cloud、Azure、Cloudflare 和阿里云。
- **一个主机，所有测试。** 找到设备或查到地址后，可以直接进行 Ping、路由追踪、端口、DNS 或 WHOIS 测试，不用重新输入。
- **实时交通地图。** KTMB 火车、Rapid KL、Rapid Penang、MRT 接驳巴士和 myBAS 巴士合并在一张地图上。火车会显示下一站和预计误点时间。
- **看得懂的开放数据。** 35 个页面把马来西亚、新加坡和爱尔兰的官方数据变成关键数字和图表，还可以在数据目录中搜索上千个数据集。
- **文件留在手机上。** PDF、图片、文本、密码和编码工具都在本机处理。
- **18 种语言**，支持浅色与深色主题。部分工具页面和法律文本目前只有英文。

## 界面截图

<p align="center">
  <img src="docs/screenshots/tools.png" width="24%" alt="按用途分组的全部工具"/>
  <img src="docs/screenshots/ip.png" width="24%" alt="IP 查询：网络与安全信息"/>
  <img src="docs/screenshots/open-data.png" width="24%" alt="按国家和主题浏览开放数据"/>
  <img src="docs/screenshots/dark.png" width="24%" alt="深色主题下的数据页面"/>
</p>

## 全部工具

<details open>
<summary><b>网络</b> (15)</summary>

| 工具 | 用途 |
| --- | --- |
| **连接测试** | |
| Ping 测试 | 测试主机连通性 |
| 持续 Ping | 多主机实时图表 |
| 速度测试 | 测试下载/上传速度 |
| 路由追踪 | 追踪网络路径 |
| DNS 基准测试 | 比较 DNS 提供商速度 |
| 云和 CDN 延迟 | 14 个提供商，310 个区域 |
| **本地网络** | |
| 设备发现 | 扫描网络设备 |
| WiFi 分析器 | 信号强度 & 频道 |
| 端口扫描 | 扫描开放端口 |
| 子网计算器 | CIDR、网络范围、主机数 |
| IP 计算器 | 转换 IP 格式 |
| **信息查询** | |
| IP 查询 | 详细 IP 信息 |
| DNS 查询 | A、AAAA、CNAME 记录 |
| Whois 查询 | 域名注册信息 |
| SSL/TLS 检查器 | 证书详情和证书链 |

</details>

<details>
<summary><b>设备</b> (11)</summary>

| 工具 | 用途 |
| --- | --- |
| **本机信息** | |
| 设备信息 | 系统信息 |
| 电池信息 | 健康、温度、电压 & 充电次数 |
| 存储分析 | 存储 & 内存详情 |
| 显示信息 | 分辨率、DPI、HDR & 刷新率 |
| 相机信息 | 相机规格和功能 |
| DRM 和编解码器 | DRM、解码器和格式 |
| 安全审计 | 设备安全检查 |
| **传感器与无线** | |
| 传感器仪表盘 | 实时传感器读数 |
| GPS / 位置 | 坐标、速度 & 卫星 |
| 蓝牙扫描 | 发现 BT & BLE 设备 |
| NFC 读取器 | 读取 & 显示 NFC 标签 |

</details>

<details>
<summary><b>PDF</b> (8)</summary>

| 工具 | 用途 |
| --- | --- |
| **阅读与整理** | |
| PDF 查看器 | 查看 & 浏览 PDF 文件 |
| PDF 合并 | 合并多个 PDF |
| PDF 拆分 | 将 PDF 拆分为多个文件 |
| 压缩 PDF | 减小 PDF 文件大小 |
| PDF 密码 | 添加或移除密码保护 |
| **转换** | |
| 图片转 PDF | 将图片转换为 PDF |
| 幻灯片转 PDF | 将幻灯片/PPT 转为 PDF |
| PDF 转图片 | 将页面导出为图片 |

</details>

<details>
<summary><b>图片</b> (18)</summary>

| 工具 | 用途 |
| --- | --- |
| **编辑** | |
| 图片裁剪 | 按宽高比裁剪 |
| 旋转翻转 | 旋转90/180/270°及翻转 |
| 图片滤镜 | 灰度、复古、模糊等 |
| 图片水印 | 添加文字/图片水印 |
| 背景去除 | 去除图片背景 |
| **尺寸与格式** | |
| 压缩图片 | 减小图片文件大小 |
| 调整图片尺寸 | 含社交媒体常用尺寸 |
| 图片格式转换 | JPEG、PNG、WebP、BMP 互转 |
| 网站图标生成器 | 一次生成多种尺寸 |
| **创作** | |
| 照片拼贴 | 将照片排列成布局 |
| 表情包生成器 | 给图片添加文字 |
| GIF 制作器 | 图片转 GIF & 视频转 GIF |
| 截图拼接 | 合并多张截图为一张 |
| **照片信息** | |
| EXIF 查看器 | 查看照片的 EXIF 信息 |
| EXIF 清除 | 清除照片中的隐私信息 |
| **颜色** | |
| 取色器 | 从图片中取色 |
| 颜色转换器 | HEX、RGB、HSL、CMYK |
| 调色板 | 生成调色板 |

</details>

<details>
<summary><b>转换</b> (9)</summary>

| 工具 | 用途 |
| --- | --- |
| **日常** | |
| 单位转换器 | 长度、重量、数据大小 |
| 汇率转换 | 实时汇率换算 |
| 日期计算器 | 天数差、年龄、加减日期 |
| 世界时间 | 全球时区 |
| 科学计算器 | 高级数学函数 |
| **技术** | |
| Unix 时间戳 | 转换时间戳 |
| 进制转换 | 2-36进制互转 |
| UUID 生成器 | 生成 UUID v1/v4/v5 |
| 宽高比 | 计算和缩放比例 |

</details>

<details>
<summary><b>文本与时间</b> (9)</summary>

| 工具 | 用途 |
| --- | --- |
| **文本** | |
| 文本计数器 | 字数、字符数、行数 |
| 大小写转换 | 大写、小写、驼峰、下划线 |
| 文本对比 | 比较两段文本 |
| Lorem Ipsum | 占位文本生成器 |
| 打字测试 | 练习并测试打字速度 |
| **笔记与时间** | |
| 记事本 | 快速笔记本地保存 |
| 番茄钟 | 专注计时器 |
| 秒表 | 计时器和分圈 |
| 随机生成器 | 数字、字符串、颜色、UUID |

</details>

<details>
<summary><b>编码</b> (8)</summary>

| 工具 | 用途 |
| --- | --- |
| JSON 格式化 | 格式化、压缩与校验 |
| Base64 工具 | Base64 编码/解码 |
| URL 编码器 | URL 编码/解码 |
| 进制转换器 | 文本转二进制/十六进制/八进制 |
| 十六进制编码器 | 文本与十六进制互转 |
| ASCII 转换器 | 文本转 ASCII 值 |
| JWT 解码器 | 解码 JWT 令牌 |
| 图片 Base64 | 图片与 Base64 互转 |

</details>

<details>
<summary><b>安全</b> (6)</summary>

| 工具 | 用途 |
| --- | --- |
| 哈希生成器 | MD5、SHA-1/256/512 |
| 凯撒/ROT 密码 | ROT13、凯撒、ROT47 |
| 摩尔斯电码 | 文本与摩尔斯电码互转 |
| 密码生成器 | 生成安全密码 |
| 密码检查器 | 分析密码强度 |
| 文件哈希 | MD5、SHA、CRC32 和元数据 |

</details>

<details>
<summary><b>网页</b> (6)</summary>

| 工具 | 用途 |
| --- | --- |
| **请求** | |
| API Tester | 保存 & 管理请求 |
| 自定义请求 | HTTP/CURL 请求构建器 |
| HTTP 头信息 | 查看响应头 |
| **网站** | |
| Robots.txt 分析器 | 获取并解析 robots.txt |
| 站点地图查看器 | 解析 XML 站点地图 |
| 用户代理解析器 | 解析浏览器 UA 字符串 |

</details>

<details>
<summary><b>编辑器</b> (4)</summary>

| 工具 | 用途 |
| --- | --- |
| 文本编辑器 | 创建 & 编辑文本文件 |
| Markdown 编辑器 | 编辑 Markdown 并预览 |
| Markdown 预览 | 实时渲染 Markdown |
| SVG 查看器 & 编辑器 | 查看、编辑 & 创建 SVG |

</details>

<details>
<summary><b>二维码与条码</b> (3)</summary>

| 工具 | 用途 |
| --- | --- |
| 二维码生成器 | 创建二维码 |
| 条形码生成器 | 生成各种条形码 |
| 二维码/条形码扫描 | 扫描二维码和条形码 |

</details>

### 开放数据

<details>
<summary><b>马来西亚</b> (23)</summary>

| 工具 | 用途 |
| --- | --- |
| **人口与社会** | |
| 人口 | 按州属与县查看 |
| 出生与死亡 | 人口变化走势 |
| 生日探索 | 按日期查看马来西亚出生数据 |
| 结婚统计 | 历年结婚走势 |
| 马来西亚入境 | 外国人入境数据 |
| **经济与金融** | |
| GDP 与 GNI | 经济增长走势 |
| 燃油价格 | RON95、RON97 与柴油 |
| 物价与通胀 | 消费价格走势 |
| 汇率 | 国家银行每月令吉汇率 |
| 家庭收入 | 各州收入 |
| 劳动力市场 | 就业与失业 |
| 公积金派息 | 历年派息率 |
| 利率 | 隔夜政策利率与银行利率 |
| **交通** | |
| 实时公交地图 | 火车与巴士实时位置 |
| 公共交通客流 | 公共交通使用情况 |
| 车辆注册 | 每月新注册车辆 |
| **健康** | |
| COVID-19 | 病例、康复与走势 |
| 捐血 | 每日捐血走势 |
| **环境与能源** | |
| 用电量 | 按行业查看用电 |
| 马来西亚天气 | 预报、警报与地震 |
| **治安** | |
| 犯罪统计 | 按类别与年份查看 |
| **数据目录** | |
| 马来西亚数据目录 | 360+ 个政府数据集 |
| 砂拉越数据 | 330+ 个政府数据集 |

</details>

<details>
<summary><b>新加坡</b> (11)</summary>

| 工具 | 用途 |
| --- | --- |
| **天气与环境** | |
| 新加坡天气 | 24 小时与 4 天预报 |
| 新加坡空气质量 | PSI、PM2.5 与紫外线指数 |
| 新加坡环境 | 气温、降雨与风 |
| 新加坡热应激 | 各站 WBGT 指数 |
| 新加坡闪电 | 实时落雷地图 |
| 新加坡水灾警报 | 实时水灾警报 |
| **交通** | |
| 新加坡德士 | 空车实时位置 |
| 新加坡停车场 | 实时空位 |
| 新加坡交通摄像头 | 实时路况图片 |
| **知识产权** | |
| 新加坡知识产权申请 | 查询外观设计与专利 |
| **数据目录** | |
| 新加坡数据目录 | 5,600+ 个政府数据集 |

</details>

<details>
<summary><b>爱尔兰</b> (1)</summary>

| 工具 | 用途 |
| --- | --- |
| **数据目录** | |
| 爱尔兰数据目录 | 23,000+ 个政府数据集 |

</details>

## 自行构建

所需环境：

| | |
| --- | --- |
| JDK | 17 或更新版本 |
| Android SDK | Platform 37.2（`compileSdk`），首次同步时由 Android Studio 安装 |
| Android Studio | 支持 Android Gradle Plugin 9.5 的版本 |
| 手机或模拟器 | Android 7.0（API 24）或更新版本 |

**使用 Android Studio**

1. 克隆仓库，打开 `CVToolkit` 文件夹。
2. 等待 Gradle 同步完成。
3. 选择设备，点击 **Run**。

**使用命令行**

```bash
git clone https://github.com/osscv/CVToolkit.git
cd CVToolkit
./gradlew assembleDebug
```

Windows 请使用 `gradlew.bat assembleDebug`。如果 Gradle 找不到 Android SDK，请在项目文件夹中新建 `local.properties`，写入 SDK 路径，例如 `sdk.dir=/home/you/Android/Sdk`。

生成的应用位于 `app/build/outputs/apk/debug/app-debug.apk`。安装到已连接的手机：

```bash
./gradlew installDebug
```

如果因为已安装正式版而无法安装，请先卸载正式版：两者的签名不同。

**发布你自己的版本**

- 使用自己的密钥签名：在 Android Studio 中选择 **Build > Generate Signed App Bundle or APK**。
- 将 `AndroidManifest.xml` 和 `ads` 包中的 AdMob ID 换成你自己的。
- 保留下文所述的作者署名。

## 项目结构

使用 Kotlin 与 Jetpack Compose（Material 3），单一模块：

| `app/src/main/java/cv/toolkit` 下的文件夹 | 内容 |
| --- | --- |
| `navigation/` | `ToolRegistry.kt` 是唯一的工具清单，首页、搜索和分类都由它生成 |
| `screens/` | 每个工具一个文件 |
| `ui/theme/`、`ui/components/` | 颜色、字体和共用组件：卡片、按钮、图表、主机输入框 |
| `network/`、`transit/`、`data/` | 网络协议、实时交通数据和开放数据客户端，不含界面代码 |
| `imaging/`、`device/` | 图片的读取、编辑与保存；电池、传感器、存储等设备信息 |
| `ads/` | 横幅与插页广告的位置 |

添加新工具：编写页面，在 `NavGraph.kt` 中添加路由，再在 `ToolRegistry.kt` 中添加一行。

**测试**

```bash
./gradlew testDebugUnitTest
```

`ScreensTest` 会打开每一个页面，若有崩溃则测试失败。加上 `-Dcvtoolkit.screenshots=<绝对路径>` 可保存每个页面的截图，加上 `-Dcvtoolkit.routes=ping_test,gdp` 可只测试部分页面。

**交通地图上的线路名称与走向**来自应用内置文件。如需更新，请按 `tools/build_transit_routes.py` 开头的说明下载 GTFS 文件并运行该脚本。

## 隐私

应用没有账号系统，也没有自己的统计分析。需要联网的工具只会把必要的信息发送给提供答案的服务：查询的 IP 会发送到 ipinfo.dkly.net，Ping 会发送到你输入的主机，地图会从 OpenStreetMap 加载图块。广告由 Google AdMob 提供，数据处理适用 [Google 隐私政策](https://policies.google.com/privacy)。

完整的隐私政策、使用条款、免责声明和数据来源可在应用的**设置**中查看。

<details>
<summary>权限及用途</summary>

| 权限 | 用途 |
| --- | --- |
| 互联网、网络状态 | 所有联网工具 |
| 相机 | 扫码、查看相机信息 |
| 位置 | GPS 工具、与站点和车辆的距离，以及 Wi-Fi 扫描（Android 要求位置权限） |
| 附近设备、本地网络 | 蓝牙扫描；在 Android 17 及以上访问本地网络设备 |
| Wi-Fi 状态 | Wi-Fi 分析器 |
| NFC | 读取标签 |
| 通知、前台服务、电池优化 | 让速度测试在后台继续运行 |

任何权限都可以拒绝，只有需要它的工具无法使用。
</details>

## 负责任地使用

请只扫描和测试你拥有或已获得明确授权的网络与设备。未经授权的扫描在你所在的地区可能违法。本应用按"原样"提供，不作任何保证，开发者不对滥用行为负责。

## 参与贡献

欢迎提交问题、建议和 Pull Request。报告问题时，请在 [Issue](https://github.com/osscv/CVToolkit/issues) 中写明工具名称、Android 版本和你预期的结果。

1. Fork 项目并新建分支。
2. 推送前运行 `./gradlew testDebugUnitTest`。
3. 提交 Pull Request，说明改了什么、为什么改。

参与贡献即表示你同意保留所有作者署名和版权声明，包括应用内的 "About Author" 部分。

## 许可与署名

版权所有 © 2024-2026 Khoo Lay Yang，保留所有权利。

本项目为专有软件。未经作者明确许可，禁止擅自复制、分发、修改或使用本软件。

如果你使用、Fork 或修改本仓库，**必须**：

1. **完整保留作者署名。** 不得删除或修改：
   - 版权声明 "Copyright © 2024-2026 Khoo Lay Yang"
   - 作者信息（姓名：Khoo Lay Yang，网站：www.dkly.net）
   - README 底部的 "Made with ❤️ by Khoo Lay Yang"
   - 应用内 "About Author" 部分的作者信息
2. **保留原作者信息**，包括文档、源代码头部或注释、应用界面与关于页面，以及衍生作品或 Fork。
3. **注明出处**，适用于分享或分发应用、创作衍生作品、使用代码片段或主要部分，以及发布修改版本。

**严禁删除或修改作者署名，否则构成侵权。**

商业使用、授权咨询或许可申请，请联系 [www.dkly.net](https://www.dkly.net)。

## 致谢

- **数据：** [ipinfo.dkly.net](https://ipinfo.dkly.net)、[data.gov.my](https://data.gov.my)、[OpenDOSM](https://open.dosm.gov.my)、[砂拉越数据](https://catalog.sarawak.gov.my)、[data.gov.sg](https://data.gov.sg)、[data.gov.ie](https://data.gov.ie)、[ExchangeRate-API](https://www.exchangerate-api.com)、© [OpenStreetMap](https://www.openstreetmap.org/copyright) 贡献者
- **开源库：** [OkHttp](https://square.github.io/okhttp/)、[Coil](https://coil-kt.github.io/coil/)、[ZXing](https://github.com/zxing/zxing)、[ML Kit](https://developers.google.com/ml-kit)、[CameraX](https://developer.android.com/training/camerax)、[PdfBox-Android](https://github.com/TomRoush/PdfBox-Android)、[Leaflet](https://leafletjs.com)、[GTFS Realtime bindings](https://github.com/MobilityData/gtfs-realtime-bindings)
- **字体：** [Plus Jakarta Sans](https://github.com/tokotype/PlusJakartaSans)

---

<div align="center">

**Made with ❤️ by Khoo Lay Yang** · [www.dkly.net](https://www.dkly.net)

</div>
