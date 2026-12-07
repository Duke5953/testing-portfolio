# Order Lab：本地订单 API 与测试作品

一个仅依赖 JDK 21 的小型 Java HTTP 服务和可执行集成测试。服务监听随机端口的 `127.0.0.1`，测试通过 Java `HttpClient` 实际发送 HTTP 请求；断言由项目内的轻量检查实现，不是 JUnit 或 RESTAssured。无需 Maven、Gradle、外部服务或网络下载。

## 环境和运行（Windows PowerShell）

安装 JDK 21，并在 PowerShell 中确认 `java -version`、`javac -version` 可用。若新安装后尚未更新 PATH，可在当前窗口临时设置（按实际安装目录调整）：

```powershell
$env:JAVA_HOME = 'C:\Program Files\Microsoft\jdk-21.0.13.103-hotspot'
$env:Path = "$env:JAVA_HOME\bin;$env:Path"
```

从本目录逐条运行：

```powershell
New-Item -ItemType Directory -Force build | Out-Null
javac -d build OrderLab.java OrderLabTest.java
java -cp build OrderLabTest
```

成功时输出逐项 PASS 和通过数，并生成 `results/results.json`（机器可读）与 `results/summary.txt`（文本摘要）。每次运行重写结果文件；时间戳和 Java 版本取自实际测试运行。`build/` 是编译产物，已由本目录 `.gitignore` 忽略。

## HTTP 契约

| 方法 | 路径 | 说明 |
| --- | --- | --- |
| GET | `/health` | 返回服务健康状态 |
| GET | `/products` | 返回示例商品、单价（1990 分）和当前库存 |
| POST | `/orders` | 请求体严格为 `{"quantity":正整数}`；成功创建订单并扣减库存 |
| GET | `/orders/{id}` | 查询订单 |
| POST | `/orders/{id}/cancel` | 取消订单并恢复一次库存 |

订单创建成功为 201；无效请求为 400；订单不存在为 404；库存不足或重复取消为 409。数量接受 JSON 整数且只接受 `quantity` 字段；空请求、负数、零、小数、额外字段与不符合格式的 JSON 均为 400。金额用整数分计算。

每个测试服务实例从指定初始库存开始，关闭后停止服务；默认库存 5。测试覆盖成功下单/金额/扣库存、库存不足无副作用、查询、取消与重复取消、输入及路由边界、连续订单和 8 个请求并发争抢 1 件库存。同步只保证单个进程内线程安全；这不是数据库事务或分布式并发保证。项目不接真实支付、不做认证、使用内存数据，适用于本机演示而非生产部署。

## 结果说明

提交的结果文件是最近一次本机执行生成的实际记录，而非预先填写的通过数字。可重新运行上述命令复现。测试结果不等同于代码覆盖率。
