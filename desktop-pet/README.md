# ihomy 桌面宠物

团子是一只暖居画风的 Windows 桌面小猫。它住在独立的透明置顶窗口里，关闭浏览器后也能继续活动。只有点击快捷入口时才需要访问 ihomy。

横走时可以看到侧脸，斜向上走时能看到后脑和一小部分侧脸，斜向下走时会朝你偏过头。停下来时它会面向你坐好。开启自由行走后，编辑器的窗台会轮流预览这几种姿态。

## 启动

在 Windows 10 或 11 上，从仓库根目录用 PowerShell 编译。使用系统自带的 .NET Framework 4.8 和 WPF，无需安装 npm 包或运行后端。

```powershell
powershell.exe -NoProfile -ExecutionPolicy Bypass -File .\desktop-pet\build.ps1
```

双击 `desktop-pet\bin\ihomy-pet.exe` 启动。也可以单独复制这个 exe 到其他电脑。更新前请先从托盘退出旧版，再重新编译。

## 和团子相处

| 操作 | 效果 |
| --- | --- |
| 鼠标移到小猫身上 | 停步、抬爪。移开后继续散步，休息时会眨眼、摆尾、打盹。 |
| 按住左键拖动 | 移动到指定位置，也能换到另一块显示器。松手后在这块屏幕的工作区活动。 |
| 左键单击 | 弹出快捷菜单。点空白处或按 Esc 收起。 |
| 选择「停在这里」 | 只保留待机动作。选择「自由行走」继续散步。 |
| 右键单击或选择「编辑宠物」 | 预览毛色、配饰和大小，修改名字、步速、行走开关、站点和快捷菜单。保存后生效，取消或按 Esc 放弃本次修改。 |
| 单击系统托盘的 ihomy 窗扇图标 | 回到主屏。右键托盘图标也能编辑或退出。 |

首次使用的站点为 `https://ihomy.top`，私有部署请在编辑器中填写自己的 HTTP 或 HTTPS 根地址，可包含端口，例如 `http://localhost:5173`。快捷菜单从 12 个现有模块中选择 1 至 6 个。取消某个入口再选中，它会排到最后。

快捷入口通过系统默认浏览器打开。登录、家庭权限和功能开关由 ihomy 网页处理。桌宠不读取账号和令牌。偏好只保存在本机 `%LOCALAPPDATA%\ihomy\DesktopPet\preferences.json`，重启后从主屏开始活动。退出后删除该文件即可恢复默认设置。

## 验证

```powershell
powershell.exe -NoProfile -ExecutionPolicy Bypass -File .\desktop-pet\build.ps1 -Test
```

测试独立编译，无需退出运行中的桌宠。覆盖行走与边界、配置校验和读写、菜单和编辑器操作、窗口初始化。动作图、浅深色界面预览输出在 `desktop-pet\bin\`。
