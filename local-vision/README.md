# OpenAI 照片复核助手

这是一个可选的电脑端小程序。拍照后的初步分类在手机执行，不需要电脑。仅当用户希望进一步分析混合菜、杯子容量、含糖量或实吃比例时才考虑在线复核。

## 使用方式

1. 先完成本机密钥的安全配置。当前交付包不含任何 API 密钥。密钥仅留在电脑的私有环境中。
2. 连接一台已授权 USB 调试的小米 13。在 Mac 上双击同目录的「启动手机复核.command」。它只识别 USB 真机，忽略后台模拟器。
3. 在手机「拍照识别」中选择或拍摄一张餐图。检查照片没有人脸、地址或其他个人信息。点「补充信息，用 OpenAI 复核」，可补充“500 毫升，半糖，只喝了一半”等信息。点「发送并估算」才会发送。取消不会调用 API。
4. 返回的估计先供核对。点「采用估算」才替换当前项目，再按实际份量调整或填包装热量。最终「保存到本机」不会把记录写入华为云。
5. 在助手窗口按 Ctrl+C 停止。助手不注册开机启动，不开启云端端口。断开后手机仍可使用原有的本机分类与记餐。

当前课程版只在电脑和手机以 USB 配对时支持在线复核。未运行助手、没有可用密钥、平台账号不可用或网络不可达时，不能调用 OpenAI。线上调用可能产生费用。交付验收只用离线固定回复，没有发生真实外部 API 请求。

## 管理员说明

电脑运行 Python 3，仅使用标准库。密钥从已确认的私有环境变量 `OPENAI_API_KEY` 或私有环境文件读取。支持指定 `--env-file`，文件应仅允许所有者读写。使用现有的 Android 平台工具，启动器会在项目工作区和常见 SDK 目录查找。也可在安全环境已配置后执行下面命令。

```sh
python3 -B relay.py --serial <手机设备号> --adb <adb路径>
python3 -B -m unittest -v
```

电脑端绑定 127.0.0.1 的 18764 端口，通过 `adb reverse` 将调试版应用连接到电脑。每次启动只配对指定手机，双方先确认配对再传送 JPEG。调试用临时配对信息不是 OpenAI 密钥。手机向助手发送重新编码的单张 JPEG 与本次补充文字，无学号、令牌、档案或历史。助手将图片和文字通过 HTTPS 发送到 OpenAI，使用 Responses API，指定 `store: false`。这项设置不等于服务商没有安全审查留存，详见[平台数据说明](https://developers.openai.com/api/docs/guides/your-data/)。代码不打印密钥、补充内容、图片或第三方响应体。助手默认拒绝未配对请求和重放，串行处理请求。

采用官方文档所列支持图像输入和结构化输出的 [GPT-6 Luna](https://developers.openai.com/api/docs/models/gpt-6-luna)，以[图像输入](https://developers.openai.com/api/docs/guides/images-vision/)和[结构化输出](https://developers.openai.com/api/docs/guides/structured-outputs/)格式请求。按 [OpenAI 密钥安全建议](https://help.openai.com/en/articles/5112595-best-practices-for-api-key-safety) 将平台密钥留在电脑。请求只接受完整、范围合理的估算结果。无法认出食物时返回补充提示，不能视作精确称重或医学判断。
