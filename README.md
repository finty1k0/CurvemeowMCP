# CurveMeowMCP 0.1.0

给 Minecraft Java 1.20.1 的 CurveMeow 添加本机 MCP 建模工具。先用 1、1/2 或 1/4 格的体素搭建，再合并外表面、选面和调曲线。Java 17 直接接收 JSON。运行时无需 Python、Blender 或中间服务。

## 启用与连接

1. 在客户端 `mods` 放入 `curvemeow-0.3.0.jar` 和 `curvemeow-mcp-0.1.0.jar`。使用 Forge 47，首次体验建议用测试存档。
2. 进入未开放局域网的单人创造世界，输入 `/cmcp start`。可用 `/cmcp start 9878` 指定端口，`/cmcp status` 检查，`/cmcp stop` 关闭。切换维度、退出世界、切离创造或开放局域网会关闭服务。退出前保存重要草稿。
3. 将支持 Streamable HTTP 的 MCP 客户端连接到 `http://127.0.0.1:9877/mcp`，请求头 `Authorization` 的值为 `Bearer ` 加游戏实例 `config/curvemeow_mcp.token` 中的 64 位字符串。只向受信任的客户端提供令牌。关闭后删除该文件，下次启动会生成新令牌。
4. 让 Agent 调用 `get_addon_status` 和 `get_operations`。保持游戏运行，单人游戏暂停时请先恢复。若切换窗口总会暂停，可在游戏中按 F3+P 切换失焦暂停。

服务只监听 IPv4 回环地址，拒绝有 Origin 的浏览器请求。默认关闭。持有令牌的客户端能读取游戏画面、保存覆盖工程、提交或撤销方块。提交没有第二次游戏内弹窗，建议在客户端对写入工具开启人工确认。视口图包含 HUD 和聊天。

使用 POST 和 JSON 响应，支持 initialize 协商 2025-11-25、2025-06-18、2025-03-26，单请求上限 256 KiB。无 SSE 长连接。一个游戏会话共享一份草稿，建议同时只连接一个建模客户端。

## 七个工具

| 工具 | 约定 |
|---|---|
| `get_addon_status` | 版本、维度和工作区状态 |
| `get_scene_info` | 玩家位置、视线、工作区、对象和预览。可选 `query` 名称过滤，`fields:["faces","world"]` 返回体素外表面编号和范围内非空气格。面列表用 `face_offset` 和 `limit` 分页 |
| `get_operations` | 23 条指令的参数、说明和示例，可按 `prefix` 过滤，例如 `surface.` |
| `execute_operations` | 按序执行 1–128 条 JSON 指令。修改副本，成功后切换草稿并自动预览。指令错误返回从 0 开始的索引，几何错误保留前一份草稿 |
| `look` | 默认 `viewport` 截取实际画面。用 `mode:"angles"` 看最近一次预览的正交投影，可选 front、back、left、right、top、three_quarter 中 1–4 个 views。shading 支持 solid、wireframe、material（材质示意色）。max_size 128–1536 |
| `commit` | 传入最新 `preview_id`。预览存在冲突或相关格发生变化时取消整批。只修改模型实际占用的格 |
| `undo` | `scope:"draft"` 撤销草稿，最多 12 步。`scope:"world"` 撤销本次服务开启后的 MCP 提交，最多 8 步。两套历史互相独立，与本体 Ctrl+Z 分开 |

## 创建一座拱桥

> 在我前面选一块 8×4×3 的空地，按半格搭石桥。底部居中挖去 6×2×3，选择洞顶内侧，沿 X 轴向上拱 1.5 格。先给我看四视图，不提交。

- 长度单位统一为方块，局部坐标 `[x,y,z]`，Y 向上。工作区以世界最小角为原点。省略原点时默认取玩家水平方向前方 3 格。盒体由最小角和尺寸定义，边界须对齐网格。
- `voxel.box_add` 可用 name 创建或选中对象，同一对象内合并体素。不同对象不能占用同一方块。`object.move`、`object.duplicate` 支持带曲面的对象。旋转和镜像在体素阶段使用。
- `voxel.to_mesh` 合并暴露的共面小方片。按 id 或面内部点选面。实体对象保留一个可替换的精修轮廓，`surface.arch` 和 `surface.profile` 沿面法线所在坐标轴的正方向取正值，比如洞顶正高度向上切入，屋顶正高度向上补料。三个插值点不能使轮廓跨过原平面。`mesh.extrude` 以向外为正，`mesh.bevel` 生成整面斜坡。
- `surface.sheet` 将对象输出替换为选中矩形的开放 QUAD9，或取前三角点生成 TRI6。`mesh.set_node` 修改节点，先查 `sheet_nodes`。完全落在整数格界的面归正侧格，工作区要留出空间。`mesh.to_voxel` 丢弃精修并返回原体素。
- 单独发送 `{"operations":[{"op":"workspace.save","name":"bridge"}]}` 保存或覆盖工程。使用 `workspace.open` 和相同的 name 重新预览。名称限定 1–48 个小写字母、数字、下划线或短横线。工程放在存档的 `curvemeow_mcp/<维度编码>/`。提交不会自动保存草稿。

## 世界写入边界

范围最多 512 格，空间对角线至多 32 格，32 个对象、8192 个体素、128 个候选方块、32768 个三角形。每格继续遵循本体预算。所有目标格中心离玩家须小于 12 格。只能放进普通空气或同材质可编辑方块，默认石头，可指定橡木木板和本体白名单材质。已有同材质切补会被成品覆盖并清除切补历史。冲突修复后执行 `workspace.preview` 再提交。

空白区域不会抹除原世界。缩小或移动已提交的模型时，原占地不会自动清空，可先撤销之前的世界提交再提交新形状。工程中的对象名只用于草稿管理。本体 0.3.0 未提供世界分组，无新增 MPD 分组记录。完整方块保留原版状态，特殊格写入本体 MPD v3。卸下附加模组后，保留 CurveMeow 即可显示已提交的形状。

世界写入使用服务端预检、版本复核和失败回退。提交成功表示逻辑服务端已接收，原版区块和本体区域文件仍按各自节奏保存。不能保证突然断电时两个存储完全同时落盘，重要存档请备份。

## 构建与扩展

使用 JDK 17。先在相邻 `../0` 运行 `.\gradlew.bat classes`，再在本仓库运行 `.\gradlew.bat clean build`。也可用 `-PcurveClasses=...` 指定本体开发类目录。产物位于 `build/libs/`，不会打包本体类或测试夹具。

| 模块 | 维护入口 |
|---|---|
| transport | 本地 HTTP、JSON-RPC、工具定义与鉴权 |
| operations | 在 Operations 注册新指令，由 VoxelOps 或 MeshOps 实现，OperationHelp 提供参数类型和示例 |
| model | 工作区副本、撤销历史、选面、二次轮廓 |
| compiler | Partition 分格，Solid 消除格内重合面并构造封闭网格，开放面复用 Fragments |
| integration | GameThread 调度，Area 只读查询，WorldEdits 负责预检、提交和世界撤销 |
| client | 指令和生命周期、会话、游戏预览与正交视图 |
| storage | Projects 保存每个世界和维度下的独立建模工程 |
