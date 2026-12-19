# Windows 安装包与数据安全（LM-1）

**旧版风险仍在。** 旧 jpackage 卸载器可能递归清空所选目录。请先把旧目录内的个人文件备份到目录之外并确认备份可读。若当时选过盘符根目录或文档目录，切勿直接卸载旧版。新包使用独立的升级标识，不会调用或修复旧版卸载器。

## 构建

在 Windows x64 上准备 JDK 21、Visual Studio C++ x64 构建工具和 Windows SDK。首次构建会下载 WiX 3.14.1 并校验 SHA-256。

仅在全新检出的工作区中先运行以下命令准备 VLC。该任务会替换目标目录中的 DLL，已有资源时请跳过此步。打包任务会检查运行库与 HTTP、HTTPS 和内存访问插件，缺失时停止构建。

~~~powershell
if (Test-Path -LiteralPath 'lplayer/src/jvmMain/assets/windows/vlc') { throw 'VLC directory already exists' }
.\gradlew.bat :composeApp:vlcSetup --no-configuration-cache '-Plalilu.disable.ios.targets=true'
~~~

准备好资源后构建安装包。

~~~powershell
.\gradlew.bat :composeApp:packageLMusicMsi '-Plalilu.disable.ios.targets=true'
~~~

插件从 Compose 的 Release 应用镜像生成清单，输出到 `composeApp/build/compose/binaries/main-release/msi/LMusic-<版本>.msi`。每个文件对应一个组件，组件标识按相对路径生成。重新打包同版本时生成新的 ProductCode，沿用同一个 UpgradeCode。

同版本覆盖需要包含当前版本的升级上界，因此链接时仅排除要求严格小于当前版本的 ICE61。验收脚本直接检查 MSI 升级表和启动条件，确保只替换同一系列的旧版和同版，检测到更新版本时禁止降级。

## 安装与卸载

- 默认安装到 Program Files 下的 LMusic 子目录。自选位置应为本地固定磁盘上的空目录或尚不存在的目录。实际文件始终在所选目录下的 LMusic 子目录中。
- 静默安装和图形安装都在移除旧产品之前检查目标路径。拒绝盘符根目录、非空自选目录和重解析点。升级沿用 Windows Installer 登记的原位置。
- 对仍有登记的已知旧版 jpackage 产品，安装前会核对其实际路径。新版目录与旧版相同、互相包含或无法核实时会停止安装。旧版登记已丢失或使用其他标识时无法自动识别，请始终避开旧版目录。
- 仅由 Windows Installer 根据文件清单卸载。没有递归清理动作。额外文件会保留。不要用个人文件覆盖清单中的同名程序文件，升级或卸载会处理这些路径。

## 验收

本地仅检查 MSI 数据库，不执行安装动作。

~~~powershell
.\scripts\test-windows-msi.ps1 -MsiPath '完整的 MSI 路径' -InspectOnly
~~~

可在 GitHub Actions 单独运行 **Verify Windows MSI**，不会发布 Snapshot。Snapshot 构建也会调用同一工作流。

工作流在 GitHub 托管的临时 Windows 虚拟机中构建两个同版本的包。检查两份清单与动作顺序后，依次验证已有文件和仅有子目录的路径被拒绝、空目录安装、自动恢复路径的同版本升级、卸载及注册表清理。最后再验证不指定路径时的默认安装和卸载。每一步都核对测试文件内容。失败时停止上传安装包，保留安装日志七天，不尝试递归清理。

另检查升级时指定其他目录会被拒绝且原安装保持完整。旧版共存测试使用仅写入测试注册信息的模拟包，验证旧目录内的空子目录被拒绝，其他位置可正常安装、卸载且旧登记不变。测试不运行旧版安装器或卸载器。
