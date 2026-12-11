# 本机食物库和识别模型

安装包已包含推理所需文件。重新构建 Android 时无需下载原始数据，也不用训练模型。

## 文件用途

- [catalog.tsv](catalog.tsv) 每行依次是中文显示名、FDC 食物编号、参考份量、别名和用于比较图片的英文描述。参考份量是方便修改的初值。“其他”对应非食物等情况。当前另有 71 个食物或饮品类别。
- [catalog.json](../../app/src/main/assets/food/catalog.json) 保留每类的原始食物描述和编号。成分取自美国农业部 [FoodData Central 的 SR Legacy 下载包](https://fdc.nal.usda.gov/download-datasets/)，按每 100 克记录。营养素编号 1008、1003、1005、1004、1079 依次为能量、蛋白质、碳水化合物、脂肪和膳食纤维。参考数据由 USDA 公开提供。
- 图片编码器取自 [Xenova 的量化 CLIP ViT-B/32](https://huggingface.co/Xenova/clip-vit-base-patch32/tree/6b7c523703ae26e39be4b03774966f8571c7f523/onnx)。原文件为 `vision_model_quantized.onnx`，安装包内名称为 `clip-int8.onnx`。SHA-256 为 `583fd1110a514667812fee7d684952aaf82a99b959760c8d7dca7e0ab9839299`。应用随附 [CLIP 许可](../../app/src/main/assets/licenses/CLIP-MIT.txt) 与 [ONNX Runtime 许可](../../app/src/main/assets/licenses/ONNXRuntime-MIT.txt)。
- `categories.bin` 来自同一修订版的文本编码器。每条保存一个小端 32 位类别索引和 512 个单精度浮点数，共 90 条。手机比较图片和描述的向量相似度。得分低于 0.270、首两名差值小于 0.010 或非食物排第一时，要求用户自己再选。阈值仅用于控制是否预填，不代表统计准确率。

## 营养换算

食物按确认克数乘每百克数值再除以 100。液体近似按每毫升 1 克处理。拿铁默认牛奶占总容量的 75%，奶茶为 30%，均可手动覆盖。奶量从咖啡或茶基底中扣除。白糖和油只算额外添加的量。奶茶默认不含珍珠等小料。面条按熟主食换算，水饺采用冷冻猪肉饺参考值。店家配方、品牌、烹饪失水、汤底和小料会影响估算。标签填写的整份能量优先于自动值，其他营养素仍为参考。

同一份量的不同菜图可能相似。曾用示意图试跑，饺子图首选为豆腐，番茄炒蛋图首选为炒饭，均需人工确认。实称米饭图和公开咖啡图只用于检验具体流程。没有通用准确率或精确称重结论。

## 重新生成候选库

在本目录准备 USDA SR Legacy 的 `food.csv`、`food_nutrient.csv`，分别命名为 `sr-food.csv`、`sr-nutrient.csv`。从上面同一模型修订版获取 `tokenizer.json` 和 `onnx/text_model_quantized.onnx`，后者在此命名为 `mirror-text.onnx`。在安装 numpy、onnxruntime、tokenizers 的 Python 环境中执行 `python3 make_catalog.py`。脚本重建两个数据文件，图像模型保持原样。


## 混合餐盘与区域校正

混合餐盘沿用 CLIP，并在手机上运行 OpenCV Zoo 的量化 YOLOX 检测餐具及部分食物。模型按官方 RGB 预处理、三组步长解码和重叠框过滤实现。区域候选另做分块识别。检测框表示识别范围。候选类别仍需结合照片核对。检测器依照 Apache 2.0 分发。[OpenCV Zoo 模型与示例](https://github.com/opencv/opencv_zoo/tree/main/models/object_detection_yolox) · [随包许可证](../../app/src/main/assets/licenses/YOLOX-Apache-2.0.txt)

模型文件为 `object_detection_yolox_2022nov_int8.onnx`。安装包内名为 `tray-yolox-int8.onnx`，SHA-256 为 `01a3b0f400b30bc1e45230e991b2e499ab42622485a330021947333fbaf03935`。胡萝卜和菜花的营养数据分别使用 USDA 条目 170394 和 170397。用户可点图指定漏检区域，人工修改名称、克数或毫升与食用比例。可信的秤重记录只在同账号、本机、同类别和相同裁切方式之间作为估量参考。

本版采用材料设计的照片标号与可修改选项，类别待核对的项目需要点开采用后才计入整餐。[Material 3 Compose 芯片](https://developer.android.com/develop/ui/compose/components/chip)
