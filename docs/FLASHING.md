# Redmi 小爱触屏音箱 8（X08C）傻瓜刷机教程

> **重要说明：本项目不是“不刷机”项目。**
> Redmi 小爱触屏音箱 8 原厂零售系统默认不允许自由安装第三方 APK，也缺少可用的 ADB 调试入口。
> 本项目实际走的是 **路线 B：用 mtkclient 走 BROM 刷入小米官方 2.10.61 测试版（Android 9）**，刷完后再安装飞牛终端 APK、设为桌面。
> **不刷 LineageOS 18.1 GSI**（那是另一条实验路线，1GB 内存和原装 8GB 存储风险更高，也不是本项目使用的系统）。

> 适用机型：仅 **Redmi 小爱触屏音箱 8，型号 X08C**（MT8167、1GB RAM + 8GB eMMC、8 英寸 1280×800、32 位用户空间 + A/B 双分区）。
> **绝对不要**把 X08A / X08E（小爱触屏音箱 Pro 8）的镜像刷到 X08C，也不要把 X08C 的镜像刷给别的型号。

---

## 0. 风险提示（先看再动手）

- 刷机有**变砖风险**：解锁 `seccfg`、写 `boot/system/vendor` 都可能失败；请接受风险后再操作，闲置机练手更合适。
- 全程遵守：**先备份、后写入；不碰 `nvram` / `proinfo` / `preloader` / `seccfg` 的内容（解锁命令除外）；不重新锁 bootloader；不随便装系统 OTA**。
- `nvram`、`proinfo`、`seccfg` 备份包含设备身份信息，**只留自己电脑，不要发人、不要上传网盘、不要提交到 GitHub**。
- 文中命令以 Windows 为例；所有工具建议放在**纯英文、无空格的短路径**（例如 `D:\x08c-flash\`），路径带中文时个别工具容易报错。
- 刷机前请先确认底部铭牌是 **X08C**；如果你的是 Pro 8（X08E）不要照做。

---

## 1. 准备清单

### 硬件
- Redmi 小爱触屏音箱 8（X08C）一台、12V 原装电源
- **能传数据的 Micro-USB 数据线**（只能充电的线不行）
- 小撬片或镊子：撬开底部灰色硅胶脚垫，露出 Micro-USB 接口
- Windows 10/11 电脑（优先用 **USB 2.0 黑色接口**，USB 3.0 口有时进不了 BROM）

### 软件与固件

| 工具 / 文件 | 用途 | 获取地址 |
|---|---|---|
| 官方 2.10.61 测试版固件 `payload_2.10.61_5373b.bin`（716,207,962 字节） | 要刷入的系统 | https://cdn.cnbj1.fds.api.mi-img.com/xiaoqiang/rom/x08c/payload_2.10.61_5373b.bin |
| mtkclient | 联发科 BROM 读写 / 解锁 | https://github.com/bkerler/mtkclient |
| UsbDk 1.0.22 x64 | Windows 下 mtkclient 需要的 USB 驱动 | mtkclient 文档 / 官方发布页提供的 `UsbDk_1.0.22_x64.msi` |
| payload_dumper | 把官方 `payload.bin` 解成各分区镜像 | https://github.com/vm03/payload_dumper |
| Android platform-tools | 刷完后的 `adb` | https://developer.android.com/tools/releases/platform-tools |
| Python 3.12 + 依赖 | 运行 mtkclient / payload_dumper | 建议单独建虚拟环境安装依赖 |

> 校验值（务必核对，避免下到坏包）：
> - `payload_2.10.61_5373b.bin`：`26536ef06542f5d0c33340f5770554f6951d1ef865d11d2ef35c61cc45d1a24c`
> - 解包后 `boot.img`：`f69b9b5beb3d80156b54f9b4388740b4ba840607b5921aada544f3c194f47527`
> - `system.img`：`ea4f1525f6d592b7a66d26b57303ab12ee0e40960d2284839969707bd481d355`
> - `vendor.img`：`545e4d8be0af3d4d30d8211a8e5742f8cd98c910433904115b07063115f739f5`

在 PowerShell 里核对固件哈希：
```powershell
Get-FileHash .\payload_2.10.61_5373b.bin -Algorithm SHA256
```

---

## 2. 安装驱动与解包固件（只做一次）

1. 安装 **UsbDk**：右键 `UsbDk_1.0.22_x64.msi` → 以管理员身份安装；提示重启就重启。
2. 安装 mtkclient 依赖（在 mtkclient 目录）：
   ```powershell
   py -3.12 -m pip install -r requirements.txt
   ```
3. 解包官方固件得到分区镜像：
   ```powershell
   python payload_dumper.py payload_2.10.61_5373b.bin --out .\2.10.61_extracted
   ```
   目录里应得到至少：`boot.img`、`system.img`、`vendor.img`、`dtbo.img`、`tee.img`、`lk.img`、`preloader.img`。
   - 本项目路线 B **不需要写 preloader**；刷写只用前 6 个：`boot / system / vendor / dtbo / tee / lk`。
   - 如果 `payload_dumper` 在你的 Python 版本上装不起来，可单独建一个 Python 3.8 虚拟环境运行它。

---

## 3. 进入 BROM（最关键的一步）

1. 音箱**长按屏幕开关键关机**，拔掉 12V 电源线和 USB 线，等 10 秒。
2. 撬开底部脚垫，露出 Micro-USB 口。
3. **按住【屏幕开关键】+【右侧音量+】不放**（不同批次也可只按音量键多试几次）。
4. **只插 Micro-USB 数据线到电脑**（先不要接 12V 电源），继续按住 10～15 秒后松手。
5. 验证连接（在 mtkclient 目录执行）：
   ```powershell
   python mtk.py printgpt
   ```
   能打印出分区表（能看到 `boot_a / boot_b / system_a / system_b / vendor_a / vendor_b` 等）就成功了。

**进不去 BROM 的排查顺序**
- 换 USB 2.0 黑色接口、换一根确定能传数据的 Micro-USB 线
- 重新安装 UsbDk；设备管理器里应出现 `MediaTek USB Port` 或 `MTK USB Port`（无黄色感叹号）
- 音箱必须彻底断电再按键插入；松手过早会跳过 BROM
- 多试几次按键组合与插线时机；**不要连续刷写**

---

## 4. 先备份（绝对不能跳过）

在 BROM 状态下，至少备份：
`boot_a`、`boot_b`、`system_a`、`system_b`、`vendor_a`、`vendor_b`、`dtbo_a`、`dtbo_b`、`tee_a`、`tee_b`、`lk_a`、`lk_b`、`seccfg`、`preloader`、`nvram`、`proinfo`

图形界面（推荐）：
```powershell
python mtk_gui.py
```
→ 点 **Read partitions** → 选中上面的分区 → 保存到一个单独文件夹 → 复制一份到其他磁盘/U 盘。

命令行示例（也可用脚本批量备份）：
```powershell
python mtk.py r boot_a backup\boot_a.img
python mtk.py r boot_b backup\boot_b.img
python mtk.py r seccfg backup\seccfg.img
python mtk.py r nvram backup\nvram.img
# 其他分区同理；大分区读取慢，中断就重试到完整
```
- 每个备份建议核对文件大小与 SHA-256；备份不完整就不要写入任何分区。
- `nvram` / `proinfo` / `seccfg` **只留本地**，不要发给别人。

---

## 5. 解锁 Bootloader（会清数据）

备份完成后，在 BROM 状态下执行：
```powershell
python mtk.py da seccfg unlock
python mtk.py reset
```
- 如果提示 `already unlocked`，说明之前已解锁，直接继续。
- 解锁后首次开机会出现 orange state 警告，数据可能被清空，属于正常现象。
- **之后不要再执行 lock**，也尽量不要安装系统 OTA 更新（可能覆盖测试版权限）。

---

## 6. 刷入官方 2.10.61 测试版（A/B 两个槽位一起写）

要写 6 个分区 × 2 个槽位：
`boot_a`、`system_a`、`vendor_a`、`dtbo_a`、`tee_a`、`lk_a`、`boot_b`、`system_b`、`vendor_b`、`dtbo_b`、`tee_b`、`lk_b`

对应文件：`boot.img`、`system.img`、`vendor.img`、`dtbo.img`、`tee.img`、`lk.img`（两个槽位复用同一份官方镜像）。

图形界面做法（与 B 站教程一致）：
- `python mtk_gui.py` → **Write partitions** → 先只选 `_a` 槽位的 6 个分区写入 → 再写 `_b` 槽位的 6 个分区；**不要勾选 preloader / seccfg / nvram / userdata**。

命令行一次写入（mtkclient 的 `w` 语法，**先确认镜像目录与文件名**）：
```powershell
python mtk.py --debugmode w boot_a,boot_b,system_a,system_b,vendor_a,vendor_b,dtbo_a,dtbo_b,tee_a,tee_b,lk_a,lk_b boot.img,boot.img,system.img,system.img,vendor.img,vendor.img,dtbo.img,dtbo.img,tee.img,tee.img,lk.img,lk.img
```
> 注意：上面是 `分区列表,分区列表` 与 `文件列表,文件列表` 一一对应；如果你的 mtkclient 版本或命令写法不兼容，直接用 **mtk_gui** 的 Write partitions 最稳妥。
> 本项目实际刷写时使用的等价脚本是“A 槽 6 个 + B 槽 6 个”的高速写入，总数据约 5.1GB，耗时约 10～16 分钟；进度慢或中途卡住时不要拔线。

刷写过程中：
- 电脑不要休眠、不要拔 USB/断电；建议插稳 USB 2.0 口。
- 等命令结束并看到退出码 `0`，再拔掉 USB，插上 12V 电源长按开机。
- 首次开机可能停在 logo/向导几分钟，耐心等待；若反复重启/黑屏，先记录现象，不要连续断电。

刷完后的系统信息应为：**Android 9 / 版本 2.10.61 测试版**；可在「设置 → 关于」确认。

---

## 7. 开启 ADB 并安装飞牛终端

1. 开机进入 2.10.61 测试版桌面，连接 Wi-Fi。
2. 打开开发者选项：设置 → 关于 → 连续点击版本号；打开 **USB 调试**。
3. 电脑连接音箱（此时是正常开机状态，不是 BROM），确认：
   ```powershell
   adb devices
   ```
   首次会弹出「允许 USB 调试」授权框，在音箱屏幕上点允许；列表显示 `device` 即可。
4. 安装本项目 APK：
   ```powershell
   adb install -r x08c-fn-terminal-v2.5.6.apk
   ```
5. 授权和设为默认桌面：
   ```powershell
   adb shell appops set com.x08c.fnterminal SYSTEM_ALERT_WINDOW allow
   adb shell cmd package set-home-activity com.x08c.fnterminal/.MainActivity
   adb shell settings put global stay_on_while_plugged_in 7
   adb shell svc power stayon true
   ```
   如果 `set-home-activity` 不生效，可先停用原厂桌面（确认飞牛终端已能正常显示后再做）：
   ```powershell
   adb shell pm disable-user --user 0 com.xiaomi.micolauncher
   ```
6. 启动飞牛终端：
   ```powershell
   adb shell am start -n com.x08c.fnterminal/.MainActivity
   ```

之后按 [README](../README.md) 配置 NAS 上的 `market_bridge.py`、`home_bridge.py`、网易云桥接和 Glances，即可使用完整功能。

---

## 8. 救砖 / 还原

- 只要 BROM 还能进、备份完整，就有救。
- 恢复顺序：重新进入 BROM → 先写回备份的 `boot_a` / `boot_b` → 再写回匹配的 `vendor_a/b`、`system_a/b` → 最后才考虑 `userdata`。
- 不要用别的机器的 `nvram` / `proinfo`；不要刷其他型号镜像。
- 如果连 BROM 都进不去：检查数据线、USB 2.0 口、UsbDk 驱动、按键时机；换一台电脑再试。

---

## 9. 刷机成功后

- 打开飞牛终端 → 设置里填写 NAS 地址 → 部署 NAS 桥接（见 [DEPLOY.md](DEPLOY.md)）。
- 米家真实控制需额外在 NAS 上部署 Home Assistant + Xiaomi Home 集成，再填 `home_bridge` 的 `config.json`（见 DEPLOY.md）。

祝刷机顺利。刷机有风险，动手前请确认已完整备份。
