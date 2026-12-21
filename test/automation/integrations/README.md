# 自动化测试的外部服务

这些服务属于 `ihomy-automation` Compose 项目。启动主环境时，`compose.yml` 会先用 FFmpeg 生成六秒彩色测试片、440 Hz 音轨、英文字幕和海报，再启动 Jellyfin。电影和电视剧放入分开的媒体库。媒体文件与引擎配置使用项目专用卷。

主环境已有 QA 家庭和账号后，从仓库根执行以下命令完成配置并回读结果。

```powershell
python -B test/automation/integrations/configure.py --check-mail
```

脚本从 `data/automation/accounts.json` 读取 QA 家长密码与验证码，确认当前账号是家庭 73001 的 OWNER 后，写入该家庭的媒体、AI 和智能家居配置。Jellyfin 首次初始化时生成随机登录密码并存入本机忽略目录的 `data/automation/media-account.json`。重复执行使用已有账号和资源。只需要启动媒体库时可用 `--media-only`。日常重跑可省略 `--check-mail` 以免消耗密码找回限流次数。

| 服务 | 容器地址 | 本机入口与可用资源 |
| --- | --- | --- |
| Jellyfin | `http://media:8096` | [媒体库](http://127.0.0.1:18096)。电影 Signal (2024)、剧集 Clock 及分集 S01E01。应用可读取详情、生成带签名播放地址和读取真实 MP4 流。 |
| 测试收件箱 | SMTP `mail:1025`，无加密、无认证 | [最近 200 封测试邮件](http://127.0.0.1:18025/messages)。可用 `?to=qa-owner%40automation.invalid` 按收件人筛选。邮件保存在内存中，容器重启后清空。找回密码的检查止于收件，账号密码保持可用于其他测试。 |
| Home Assistant 协议替身 | `http://integrations:8080/api/` | 固定灯 `light.qa_lamp` 支持开启、关闭、切换和亮度，温度传感器 `sensor.qa_temperature` 返回 23.5 °C。调用后端 IoT 控制接口可回查状态。 |
| AI 协议替身 | `http://integrations:8080/v1` | OpenAI 兼容的对话、图片和语音转写分别返回确定的短句、PNG 和识别文本。照片题注和组件升级评估返回结构化 JSON。找物与放物绑定项目内置本地模型。固定回复便于做精确断言，真实模型质量、供应商计费和故障切换需单独验证。 |

设备与 AI 替身的测试令牌均为 `fixture-only`，宿主检查端口为 `127.0.0.1:18080`。所有映射端口只绑定本机。专用收件箱只接收和显示投递，不向互联网转发。
