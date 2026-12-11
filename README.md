<p align="center">
  <picture>
    <source media="(prefers-color-scheme: dark)" srcset="assets/brand/icon-dark.png">
    <img src="assets/brand/icon-light.png" alt="AuraMinis 图标" width="88" height="88">
  </picture>
</p>

<h1 align="center">AuraMinis</h1>

<p align="center">An unofficial enhanced Android AI assistant fork of OpenMinis.<br>Controllable memory, a customizable look, and comfortable reading.</p>

![AuraMinis 横版海报 留住记忆 重塑界面](assets/brand/poster-landscape.jpg)


**AuraMinis** 是基于 [OpenMinis](https://github.com/OpenMinis/OpenMinis) 的非官方 Android AI 助手增强分支。在保留上游 Agent 架构与本地工具底座的基础上，围绕日常使用打磨，提供**更可控的长期记忆、更自由的聊天外观，以及更舒适的阅读与交互体验**。

## 不止于聊天

从对话到执行，AuraMinis 延续了 OpenMinis 的移动端 Agent 与工具能力：

- **多模型与多提供商接入**：使用自己的模型配置与凭据，按需接入和切换不同模型。
- **设备上的 Linux 工作区**：无需获取手机 Root 权限的 Alpine Linux / PRoot 沙箱，支持安装软件包、运行脚本与处理文件，在 Android 系统及应用权限边界内运行。
- **浏览器与自动化交互**：访问网页、读取资料，借助工具完成操作。
- **Android 系统工具集成**：按授权使用日历、剪贴板、媒体等设备能力，衔接日常工作流。
- **Agent 生态**：延续上游的技能扩展（Skills）、文件工作区、持久记忆、MCP、子代理和定时任务能力。

## 为日常使用打磨

### 可控的长期记忆

在原版 `GLOBAL.md` 与每日日志之外，新增独立、可管理的结构化高级记忆：

- **分层保存与混合检索**：核心记忆保存长期信息，场景记忆记录经历与进展；结合关键词与向量检索，按相关性召回已保存的记忆。
- **召回由你控制**：分别选择总结模型与向量模型，调整相关性阈值和最多召回数量，没有合适结果时不强塞无关记忆。
- **查看本次召回**：回复带入自动召回的记忆时，可点开回复旁的卡片，查看本次带入的场景记忆和核心记忆。
- **管理与测试可视化**：查看、搜索、新增、编辑或删除记录，通过阈值测试观察候选分数及接受原因。高级记忆设置与记忆记录可分别收起，记录列表支持整组展开或收起。
- **按需开启**：自动整理默认关闭；关闭高级记忆时收起相关入口，重新开启恢复，不清空配置与记录。

> 高级记忆检索已保存的记录，不会自动导入标准记忆或扫描全部历史聊天。[了解更多](docs/ADVANCED-MEMORY.md)。

### 自由定制的聊天外观

- **聊天与主页壁纸**：聊天和主页可分别设置亮暗壁纸，主页也可跟随普通聊天壁纸。聊天背景支持调节遮罩并预览，既可固定，也可随键盘与输入框高度自动适配。
- **模型专属壁纸与登场动效**：DeepSeek、ChatGPT、Gemini、Claude 各有亮暗两版立绘，仅作用于聊天，不影响主页。壁纸与动效可分别开关；两项都开启时，新建对话会按所选主模型播放一次登场动画。未匹配的模型沿用普通聊天壁纸。
- **实时玻璃效果**：顶栏、输入区与浮动工具状态栏呈现通透的背景模糊与界面层次。
- **可调消息底色**：使用背景图片时，可统一调整用户消息、助手正文与展开思考区域的底色不透明度，文字本身保持不透明。

背景图片仅用于本地界面，不会作为附件发送给模型。

![AuraMinis 四款模型的八张亮暗壁纸](assets/brand/model-wallpapers.jpg)

上排亮色，下排暗色；从左到右依次为 DeepSeek、ChatGPT、Gemini、Claude。

### 语音输入与朗读

- **直连语音服务**：Breeze 和商汤 TokenPlan 均支持消息朗读，商汤 TokenPlan 还支持录音转文字。使用自己的 API Key 直连服务商；在线朗读失败时，从失败的段落起回退到系统朗读。

### 更舒适的阅读与交互

- **原生聊天与公式优化**：保留原生聊天列表，改善行内公式的多余空白、块级公式的重复留白和超宽公式的裁切，并修复部分列表内公式和流式输出的解析问题。
- **更清爽的设置**：记忆模型支持按名称、ID 或提供商搜索；说明按需查看，保留必要的隐私、费用及危险操作确认。
- **减少重复开销**：优化界面渲染和状态观察，改善启动与键盘升降的交互体验。

## 典型使用场景

- **资料研究与整理**：访问网页收集资料，在 Linux 工作区中分析并生成结构化文件。
- **借助工具处理任务**：结合系统工具、脚本和 MCP 扩展处理文件转换、日程安排等实际操作，而不只给出文字步骤。
- **积累项目上下文**：保存长期偏好与阶段进展，随时检索、修正记忆或测试召回效果，减少重复交代背景。
- **阅读技术内容**：在喜欢的背景和界面风格中，阅读包含列表、表格与数学公式的长回答。

## 获取、文档与构建

[**下载 AuraMinis 最新版**](https://github.com/Steven-king123/AuraMinis/releases/latest) · Android 8.0+ / ARM64。同签名的 AuraMinis 新版可覆盖安装；AuraMinis 与 OpenMinis 可并存，不会自动继承 OpenMinis 的本地数据。安装与迁移说明见 [正式版指南](docs/RELEASE.md)。也可获取源码自行构建。

| 资源 | 说明 |
|---|---|
| [高级记忆使用指南](docs/ADVANCED-MEMORY.md) | 记忆类型、模型配置、召回与整理 |
| [正式版安装与构建](docs/RELEASE.md) | 独立包身份、数据迁移与 Release 构建 |
| [完整构建说明](BUILDING.md) | Android 工具链与编译步骤 |
| [问题反馈](https://github.com/Steven-king123/AuraMinis/issues) | 提交问题或改进建议 |
| [二维码分享海报](assets/brand/poster-landscape-qr.jpg) | 扫码访问本仓库 |
| [MinisSkills](https://github.com/OpenMinis/MinisSkills) · [AwesomeMinis](https://github.com/OpenMinis/AwesomeMinis) | 上游技能与社区资源 |

## 隐私、致谢与许可证

**隐私与费用**：记忆记录与背景图片可保存在本机；聊天、总结和嵌入操作会按配置将相应文本发送至模型服务，可能产生费用。在设备上运行，不代表所有处理离线。

**上游归属**：感谢 [OpenMinis](https://github.com/OpenMinis/OpenMinis) 提供核心 Agent 架构与工具体系。官方网站：[openminis.app](https://openminis.app)。部分界面与交互设计参考了 [LastChat](https://github.com/Cocolalilal/LastChat)；相关增强在 OpenMinis 代码基础上实现，并使用相应开源组件，第三方代码及依赖的授权以各自许可证为准。

**许可证**：本项目沿用 [GNU GPL v3.0](LICENSE)。上游及第三方组件的版权与授权信息见 [THIRD_PARTY_LICENSES.md](THIRD_PARTY_LICENSES.md)。

![AuraMinis 品牌横幅](assets/brand/banner.png)
