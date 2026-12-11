# 这顿吃啥

《基于 Android 的校园用餐决策助手》第一版。场景为西北民族大学榆中校区。Android 用 Kotlin、原生 Material 3、Retrofit 和 Room。服务端用 Spring Boot、Java 21 和 MySQL。店铺菜单里的用餐记录和照片存入服务端 MySQL。1.1.0 新增的「拍照识别」和「手动记录」存入独立的本机 Room 数据库，店铺缓存与本机日记分开。

## 当前版本

手机已安装 [Android 1.2.0](交付/这顿吃啥-1.2.0.apk)。当前本地后端为 [1.5.0](交付/campus-meals-1.5.0.jar)，其邀请注册、整餐同步、摄入报告、报价比较和恢复步骤见 [接口手册](server/后端运行与接口.md)。[开发进度](开发进度.md) 标明已上线和仍需联调的功能。

### Android 1.9.1 份数换算

在手动、单品照片或整餐校正的份量输入旁点「按包装或份数换算」。例如每盒 250 毫升、喝了 1.5 盒，采用后为 375 毫升。在整餐中填照片里总共有几份，返回后再调食用比例。份量换算可取消，最后确认才记入日记。当前后端与 1.9.0 相同。

[1.9.1 模拟器 APK](交付/这顿吃啥-1.9.1-模拟器联调版.apk) · [源码与文档](交付/这顿吃啥-Android1.9.1-模拟器联调版-源码与文档.zip) · [实称餐图逐项结果](android/tools/catalog/实称餐盘复测.md)

### Android 1.9.0 对话建档

首次进入首页可以点「和搭子建立营养档案」。已有档案从「我的 → 营养档案 → 和搭子聊聊」进入。例如输入「我今年21岁，身高165厘米，体重120斤，我是女生，活动量轻度」，也可以分几次补充，或再说「体重改为61公斤」。核对页列出采用的原话和换算值，点「确认保存」才更新档案。偏好和预算单独管理。

ARM64 模拟器包内置 Qwen3-0.6B 和 llama.cpp。首次使用对话会在应用私有目录写入约 499 MiB 的模型。游客建档、查看本机资料和已确认记忆可断网使用。账号同步使用本机 1.5.0 服务，当前映射为 `adb -s <模拟器序列号> reverse tcp:18092 tcp:18094`。本版需独立验证真机性能、剩余空间及正式服务连接。

[联调 APK](交付/这顿吃啥-1.9.0-模拟器联调版.apk) · [完整源码与文档](交付/这顿吃啥-Android1.9.0-模拟器联调版-源码与文档.zip) · [测试记录](测试与验收记录.md)

### Android 1.8.0 饮食记忆

打开「我的 → 饮食记忆」，可以写「这周多吃蔬菜」或「我平时喜欢吃番茄」，核对类型、内容和期限后保存。遇到「这顿想吃面」可以直接把这句话带到首页，确认后仅用于本餐。已登记的喜好影响菜品顺序，阶段目标出现在首页，到期后自动停止使用。过敏原需再次确认，菜单仍需向店家核实。可逐条修改或忘记。

游客入口可独立断网使用。账号记忆在 Android 和项目服务之间同步，已缓存内容可离线查看。当前文字理解使用设备上的中文句式规则。开源语言模型对话建档与伙伴性格定制仍在开发范围内。

[Android 1.8.0 ARM64 模拟器 APK](交付/这顿吃啥-1.8.0-模拟器联调版.apk) · [本地后端 1.4.0](交付/campus-meals-1.4.0.jar) · [源码与文档](交付/这顿吃啥-Android1.8.0-模拟器联调版-源码与文档.zip)

本次模拟器应用内服务地址为 `http://127.0.0.1:18092/`。本机的 1.4.0 进程监听 18093，执行 `adb -s <模拟器序列号> reverse tcp:18092 tcp:18093` 即可联调。若服务器也监听 18092，则两侧均填 18092。

### Android 1.7.0 游客离线使用

登录页点「免登录，在本机使用」。首页可直接拍照识别或手动记食物、饮品。刚安装时会按当前餐次提供带份量和热量的搭配。点「加入我常吃的店」可以录入自己的店和菜单。游客的日记、餐图、菜单和档案只保存在当前设备。进入「我的 → 切换到账号登录」后，随时可以从免登录入口回到原来的游客日记。

游客使用无需电脑服务。账号登录与同步使用本地后端 1.3.0 和下文的端口转发。安装包为 ARM64 模拟器联调版本。[Android 1.7.0 安装包](交付/这顿吃啥-1.7.0-模拟器联调版.apk) · [完整源码和文档](交付/这顿吃啥-Android1.7.0-模拟器联调版-源码与文档.zip) · [验收记录](测试与验收记录.md)

### Android 1.6.0 本餐条件与同步冲突

打开「今天 → 加条件」，输入“想吃面，预算十五元，步行五分钟”，或点「用语音说」。中文识别在设备上运行，可先改字再点「应用到这顿」。条件出现在推荐卡片上方，点 × 可逐项撤回。再次添加预算或想吃的菜会替换同类条件，多个忌口可以并存。餐次、日期、用餐方式或账号变化时，文字条件重新开始。如果一句话含暂时不能理解的片段，界面会标出需要改写的文字。

两台设备修正同一餐的热量时，较晚提交的一端会保留已填数字并展示另一端的新值，可选择采用自己的修正或保留另一端的值。重新刷新后两端显示同一条日记。

[1.6.0 ARM64 模拟器安装包](交付/这顿吃啥-1.6.0-模拟器联调版.apk) · [源码和文档](交付/这顿吃啥-Android1.6.0-模拟器联调版-源码与文档.zip) · [测试与验收记录](测试与验收记录.md)

安装和端口转发沿用下节，本地服务继续使用 1.3.0。离线语音模型随安装包提供，首次使用会解包。麦克风只在用户主动开启后录音，最多 15 秒，转写文字可再次编辑。拒绝权限仍可打字。模型和实现来源见 [Vosk 中文移动端模型](https://alphacephei.com/vosk/models) 和 [Vosk Android 示例](https://github.com/alphacep/vosk-android-demo)。

### Android 1.5.0 菜单导入模拟器版

进入「找吃的」，打开一家店铺并点「导入菜单」。可选一张菜单截图，在本机识别中文，或粘贴文字、读取 UTF-8 文本 / CSV 文件。每行填写菜名、规格、单价，例如 `原味酸奶,200ml,4.00`。在「核对菜单」点菜品可修改，补上实际看到菜单的日期再保存。首页推荐会使用符合当前筛选的菜品，显示本次菜单来源和日期。保存菜单不会计入摄入。遇到多列排版或模糊单价，可逐项补录。三处可选食堂位置来自校方指南，窗口和现行售价仍需本人核对。

[Android 1.5.0 模拟器 APK](交付/这顿吃啥-1.5.0-模拟器联调版.apk) · [本地后端 1.3.0](交付/campus-meals-1.3.0.jar) · [完整源码](交付/这顿吃啥-Android1.5.0-模拟器联调版-源码与文档.zip)

本包运行于 ARM64 Android 模拟器，包名 `com.fandian.mobile.lab`。启动本地后端 1.3.0，设置端口 18092，再执行 `adb -s <模拟器序列号> reverse tcp:18092 tcp:18092`。截图文字识别随 APK 离线运行，保存菜单需连上该服务。[后端启动与备份](server/后端运行与接口.md)

### Android 1.4.0 混合餐盘模拟器版

本版支持在「拍照识别」选取一张照片后，点「识别照片里的多种食物」。按编号核对各项，可点图补识别，也可手动添加食物并填写包装热量。确认后日记按一餐保存。用户再次确认同步后，后端 1.2.0 保存各项克数、毫升及食用比例。模拟器构建参数和端口转发与下节相同，将服务换为 1.2.0。日常真机版本以对应的真机验收记录为准。

[Android 1.4.0 模拟器 APK](交付/这顿吃啥-1.4.0-模拟器联调版.apk) · [本地后端 1.2.0](交付/campus-meals-1.2.0.jar) · [餐盘模型和误差说明](android/tools/catalog/README.md)

### Android 1.3.0 模拟器联调

模拟器已安装独立测试包 `com.fandian.mobile.lab`，记餐、首页推荐、手动同款比价和邀请入口接到本地测试服务。测试版使用本机回环地址，在当前 Mac 上运行服务并转发端口后可登录。首次启动需要已有测试账号或有效邀请码。

1. 按 [后端运行与接口](server/后端运行与接口.md) 配置独立数据库和课程账号，以本机 18092 端口运行后端 1.1.0。
2. 对目标 Android ARM64 模拟器执行 `adb -s <模拟器序列号> reverse tcp:18092 tcp:18092`。
3. 安装 [联调 APK](交付/这顿吃啥-1.3.0-模拟器联调版.apk)，或在 android 目录执行 `./gradlew -PisolatedTestApp=true -PmealsUrl=http://127.0.0.1:18092/ -Parm64Only=true :app:assembleDebug` 构建。使用当前校园演示档口可复现首页推荐与比价。照片识别及已登录账号的手动记餐可在离线时使用。

## 历史交付与使用

- [Android 1.1.0 安装包](交付/这顿吃啥-1.1.0.apk) 为 ARM64 课程调试版，已覆盖安装到小米 13，默认访问 `http://1.92.94.118:8080/`。[服务端程序](交付/campus-meals-1.0.0.jar) 由 Java 21 运行。[部署环境模板](server/deploy/service.env.example) 不含密码或密钥。
- [设计开发文档草稿](交付/这顿吃啥-设计开发文档-云端验收版.docx) 与 [A4 打印版](交付/这顿吃啥-设计开发文档-云端验收版.pdf) 已按云端测试更新。封面四栏留空。
- 使用独立课程测试学号登录，凭据向管理员索取。当前公网接口使用 HTTP，传输未加密。演示限用测试账号、虚构档案和测试餐图。请勿使用学校密码、真实健康资料或私人照片。
- 打开「今天」，选择堂食或外卖。点击推荐卡片选菜，拍照后核对克重、餐次和实付金额，点击「确认记录」。打开「日记」可切换 7 天和 30 天，点一条记录可看照片。若没有合适的店，可在「店铺」里添加经核实的店铺与常点菜。每种方式最多展示三家，有几家符合条件就展示几家。
- 测试学号中只有标有「仅测试」的堂食、外卖样本和测试记录。测试档案例子为 20 岁、165 cm、60 kg、女性、轻度活动、每日预算 50 元，与实际使用者无关。

## 直接记食物或饮品

- 已登录后，在首页点「拍照识别」，或从底栏「记餐」进入。拍一份食物或一杯饮品，先看手机给出的三个候选。点击可更正，也可以自行输入。低把握时由用户决定。拍照不会自动把照片发送给 OpenAI。
- 在首页点「手动记录」可跳过店铺和照片。选食物或饮品，填写名称、克数或毫升数。勾选类别推荐项后，初始值可改。按包装标注可直接填整份千卡。库外食物可保留未知热量，日记单列未填项目。
- 奶量计入总容量，加糖和额外用油可单独补充。页面会重新计算能量、蛋白质、碳水化合物、脂肪和膳食纤维。首次给出的份量为参考值。拍摄食物并填写称重结果后，可勾选「这是秤上净重」，供下次同类食物、同款餐具的照片比较。普通估计不会自动变成称重依据。
- 「保存到本机」即使断网也可用，日记里标有「仅本机」，计入当前账号的今日摄入、预算与推荐。在本机退出再登录同一账号后仍可读取。切换手机或卸载后不会从云端恢复。首次使用及登录过期后需要联网登录。
- 若要按照片和额外描述复核，可在安全配置后使用[可选电脑端助手](local-vision/README.md)。只有在手机明确选择「发送并估算」时才经 USB 相连的电脑提交当前照片和补充信息。未在手机内放入平台密钥。尚未创建新密钥或完成在线识别验收。
- 识别目录包含 69 类食物与饮品。详见[模型、成分来源和误差说明](android/tools/catalog/README.md)。图片类别、份量和摄入数据都需核对，不用于诊断。

## 本地运行

1. 在本机的 MySQL 中创建 UTF-8 数据库 `campus_meals`，给独立的应用账号该数据库的权限。建表脚本在 [schema.sql](server/src/main/resources/schema.sql)，默认会在应用重启时通过 `CREATE TABLE IF NOT EXISTS` 补齐缺失的表。
2. 在本机私有环境中设置 `MEALS_DB_URL`、`MEALS_DB_USER`、`MEALS_DB_PASSWORD` 和至少 32 字节的随机 `MEALS_JWT_SECRET`。第一次启动时，可通过 `MEALS_INITIAL_STUDENT` 和 `MEALS_INITIAL_PASSWORD` 创建一个测试账号。凭据向管理员索取。
3. 进入 `server` 后执行 `mvn spring-boot:run`。本地默认监听 `127.0.0.1:8080`。访问 `http://localhost:8080/api/health` 可核对服务和数据库连接。
4. Android Studio 打开 `android`，使用 JDK 21 或 17、Android SDK 34。本地模拟器构建使用 `./gradlew -PmealsUrl=http://10.0.2.2:8080/ :app:assembleDebug`。公网安装包使用默认公网地址。交付版本用 `./gradlew -Parm64Only=true :app:assembleDebug :app:assembleDebugAndroidTest :app:testDebugUnitTest` 构建。去掉 ARM64 限定即可构建其他架构。若以后切换到有证书的域名，用 `-PmealsUrl=https://实际域名/` 构建。
5. 登录后选择堂食或外卖。在店铺页添加本人确认过的店铺和常点菜。选择菜品，拍照或从相册选图，确认用餐份量和费用。收到服务端响应后，记录才出现在历史页。

## 数据和看图估量

- 校方公开资料能确认榆中校区的留香食府、馨香食府和清香食府。菜名、参考价格、步行时长以及个人是否到访由用户确认。[西北民族大学迎新指南](https://www.xbmu.edu.cn/glxy/info/1631/25801.htm)
- 本版可手动录入堂食店和美团外卖店。美团公开文档中的附近商家接口面向企业合作场景，自动采集尚无可用授权和实时列表。本次经授权只读手机列表时未得到可核实条目，已停止并保留手动录入。[美团企业版外卖 API](https://h5.dianping.com/app/bep-docs/sky-doc/canyinopenapi/waimai_api.html)
- 提前选定菜品，再用同款餐具拍摄不同净重的参考照。估量比较餐具和食物像素区域。视角或餐具差异过大时请手动确认，用户调整后的克重才计入记录。登录页配图为 AI 生成的示意图。独立的公开实称试样放在 Android 测试源集，许可和原始文件编号见对应说明。
- 营养值以用户录入的标准份资料换算。没有资料时，须核对并录入估算能量。个人每日参考采用成人 DRI 能量公式，静息值采用 Mifflin–St Jeor。历史页仅呈现已记录摄入。[成人能量方程](https://www.nationalacademies.org/read/26818/chapter/7) · [营养参考值](https://www.canada.ca/en/health-canada/services/food-nutrition/healthy-eating/dietary-reference-intakes/tables/reference-values-macronutrients.html)

## 华为云部署

部署于华为云华北北京四 Flexus L，Ubuntu 24.04.4 LTS，2 核、2 GiB 内存、40 GiB 系统盘。公网 IP 为 `1.92.94.118`，使用独立的 Spring Boot 服务和同机 MySQL 8.0.46。以下命令以项目根目录为起点，供管理员复现。当前实例已经完成部署。

### 1. 安装依赖并准备数据库

```sh
sudo apt-get update
sudo apt-get install -y openjdk-21-jdk-headless maven mysql-server
sudo systemctl enable --now mysql
sudo mysql -e 'CREATE DATABASE IF NOT EXISTS campus_meals CHARACTER SET utf8mb4'
sudo mysql --default-character-set=utf8mb4 campus_meals < server/src/main/resources/schema.sql
sudo mysql campus_meals -e 'SHOW TABLES'
```

在 MySQL 中使用独立本机账号，仅授予 `campus_meals` 库所需权限。账号、密码及 JWT 签名密钥向管理员索取。MySQL 仅监听 `127.0.0.1:3306`，安全组不开放 3306。检查应有 `users`、`login_sessions`、`stores`、`dishes`、`meals` 五张表。

### 2. 放置程序和配置

```sh
mvn -f server/pom.xml package
sudo install -d -m 0755 /opt/campus-meals
sudo install -d -m 0700 /etc/campus-meals
sudo install -m 0644 server/target/campus-meals-1.0.0.jar /opt/campus-meals/campus-meals.jar
sudo install -m 0644 server/src/main/resources/schema.sql /opt/campus-meals/schema.sql
sudo install -m 0644 server/deploy/campus-meals.service /etc/systemd/system/campus-meals.service
```

也可将交付目录里的 JAR 放在同一位置。首次部署时参照 [配置模板](server/deploy/service.env.example) 创建 `/etc/campus-meals/service.env`，由 root 持有，权限为 0600。更新时保留已有的私有配置。先用 `MEALS_BIND=127.0.0.1`、`MEALS_PORT=8080` 验证本机。云端明确设置 `SPRING_SQL_INIT_SCHEMA_LOCATIONS=file:/opt/campus-meals/schema.sql`，让启动检查使用随程序交付的建表文件。新建测试学号后可将两项初始账号变量留空。

### 3. 启动、检查与重启

```sh
sudo systemctl daemon-reload
sudo systemctl enable --now campus-meals
sudo systemctl is-enabled mysql campus-meals
sudo systemctl status campus-meals --no-pager
sudo journalctl -u campus-meals -n 80 --no-pager
curl -fsS http://127.0.0.1:8080/api/health
sudo ss -lnt | grep -E ':(3306|8080) '
```

健康检查返回 HTTP 200 和 `{"status":"ok"}` 表示五张表齐全，缺表返回 503。登录后，用当前会话令牌请求 `GET /api/meals?days=7` 和 `GET /api/meals/{id}/photo`。重启服务用 `sudo systemctl restart campus-meals`。待健康检查恢复后用新会话再次核对记录编号和照片内容。运维时请勿记录令牌或将其截入文档。

### 4. 公网访问与截图位置

华为云控制台进入「Flexus L → 北京四 → 实例详情 → 安全组 → sg-default-smb → 入方向规则」。截图取描述为 `Campus Meals Android API` 的一行，显示优先级 10、允许、IPv4、TCP 8080、来源 `0.0.0.0/0`。第二张截图取云主机终端中不含凭据的健康检查和监听端口结果。两张图均可放在设计开发文档第七节。截图前遮挡无关的账号和其他服务信息。

经授权开放这一条规则后，设置 `MEALS_BIND=0.0.0.0` 并重启服务。公网从 [健康检查](http://1.92.94.118:8080/api/health) 验证。未登录读取用餐历史、照片应返回 401。已核验应用和 MySQL 均设置为开机自启，测试重启范围为应用服务。

## 界面与来源

首页把「拍照识别」和「手动记录」置于店铺筛选之前，绿色实心按钮主推拍照，描边按钮保留同层级的手动入口。参考 [Material 3 的选择芯片](https://developer.android.com/develop/ui/compose/components/chip) 让用户更正候选和切换饮品类别，参考 [Vercel 表单与交互指南](https://vercel.com/design/guidelines) 保留输入标签、数字键盘和可操作的错误提示。小米 13 真机截图见设计文档附录二。

## 项目许可与参考

- Android 官方 [Jetsnack 导航壳](https://github.com/android/compose-samples/blob/main/Jetsnack/app/src/main/java/com/example/jetsnack/ui/home/Home.kt) 的选中态和安全区组织用于底栏，适配为 Material 3。上游采用 Apache-2.0。
- [Food-Volume-Estimation](https://github.com/caleb-cooper2/Food-Volume-Estimation/blob/main/volume_to_mass.py) 的按份量换算营养思路和代码改写用于摄入量计算。上游采用 MIT。测试公开餐图来自 CC BY 4.0 的 [GT_Mensa_2025](https://github.com/Metabolic-Intelligence-Lab/vlm-food-benchmark)。
- [MacroChef](https://github.com/EliMeed/nutrition-ai-agent/blob/main/app/nutrition.py) 用作个人目标计算参考。[Cook](https://github.com/YunYouJun/cook/blob/main/apps/android/core/src/main/kotlin/cn/yunyoujun/cook/core/recommend/Recommender.kt) 用作按口味和忌口筛选的参考。

## 验收记录

2026 年 12 月 11 日的测试使用独立测试学号。详细范围见 [验收记录](交付/验收记录.md)。

- 本地 MySQL 8.4 已通过建表、登录、堂食和外卖写入、重复请求去重、统计、历史与照片读回、退出失效及服务重启验证。`server/src/test/smoke.py` 会写入带「仅测试」标记的样本，只在隔离测试库运行。
- 模拟器完成登录、选店、相机与相册、确认记录和历史读回。对同一家测试店追加两餐后，首页将其往后排。已验证键盘打开时保存档案、旋转后保留手动克重。Android 单元测试和设备估量测试均通过。
- 华为云保存了堂食与外卖记录，重启服务后原有两条记录与照片仍可读取。小米 13 在 Wi-Fi 关闭时通过蜂窝网络直接调用接口，登录、查询菜单、提交一餐与照片、重试去重、统计和退出验收通过。模拟器断网重启仍有 2 餐、26 元，恢复联网后自动更新为 3 餐、38 元，并打开新照片。
- 小米 13 在应用内通过流量提交第 5 餐后，模拟器重新登录，读到 5 餐、62 元及对应照片。1.1.0 的本机识别、饮品与食物重算在真机上通过。真机另在隔离数据库中验证保存与重开。模拟器用完整界面验证断网保存两类本机记录及重启读回。
- 第二部实体手机、个人到访的真实店铺、榆中校区同款餐具实称数据、美团实时列表和 OpenAI 的真实在线识别仍待核实。
