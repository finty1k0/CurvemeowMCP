# CurveMeowMCP 0.4.1

给 Minecraft Java 1.20.1 的 CurveMeow 添加本机 MCP 建模工具。先用 1 至 1/16 格的体素搭建，再合并外表面、选面和调曲线。Java 17 直接接收 JSON。运行时无需 Python、Blender 或中间服务。

## 启用与连接

1. 在客户端 `mods` 放入 `curvemeow-0.5.5.jar` 和 `curvemeow-mcp-0.4.1.jar`。使用 Forge 47，首次体验建议用测试存档。
2. 进入未开放局域网的单人创造世界，输入 `/cmcp start`。可用 `/cmcp start 9878` 指定端口，`/cmcp status` 检查，`/cmcp stop` 关闭。切换维度、退出世界、切离创造或开放局域网会关闭服务。退出前保存重要草稿。
3. 将支持 Streamable HTTP 的 MCP 客户端连接到 `http://127.0.0.1:9877/mcp`，请求头 `Authorization` 的值为 `Bearer ` 加游戏实例 `config/curvemeow_mcp.token` 中的 64 位字符串。只向受信任的客户端提供令牌。关闭后删除该文件，下次启动会生成新令牌。
4. 让 Agent 调用 `get_addon_status` 和 `get_operations`。保持游戏运行，单人游戏暂停时请先恢复。若切换窗口总会暂停，可在游戏中按 F3+P 切换失焦暂停。

服务只监听 IPv4 回环地址，拒绝有 Origin 的浏览器请求。默认关闭。持有令牌的客户端能读取游戏画面、保存覆盖工程、提交或撤销方块。提交没有第二次游戏内弹窗，建议在客户端对写入工具开启人工确认。视口图包含 HUD 和聊天。

使用 POST 和 JSON 响应，支持 initialize 协商 2025-11-25、2025-06-18、2025-03-26，单请求上限 256 KiB。无 SSE 长连接。一个游戏会话共享一份草稿，建议同时只连接一个建模客户端。

## 七个工具

| 工具 | 约定 |
|---|---|
| `get_addon_status` | 版本、维度和工作区状态 |
| `get_scene_info` | 玩家位置、视线、工作区、对象和预览。可选 `query` 名称过滤，`fields:["faces","world"]` 返回体素外表面编号（连续切补后返回当前三角面）和范围内非空气格、版本与组号。面列表用 `face_offset` 和 `limit` 分页。`fields:["decals"]` 返回对象贴纸，用 `decal_offset` 和 `limit` 分页 |
| `get_operations` | 34 条指令的参数、说明和示例，可按 `prefix` 过滤，例如 `surface.` |
| `execute_operations` | 按序执行 1–128 条 JSON 指令。修改副本，成功后切换草稿并自动预览。指令错误返回从 0 开始的索引，几何错误保留前一份草稿。单独调用 `decal.list` 只查询，不改变预览和草稿历史 |
| `look` | 默认 `viewport` 截取实际画面。用 `mode:"angles"` 看最近一次预览的正交投影，可选 front、back、left、right、top、three_quarter 中 1–4 个 views。shading 支持 solid、wireframe、material（材质示意色）。max_size 128–1536 |
| `commit` | 传入最新 `preview_id`。预览存在冲突或相关格发生变化时取消整批。分组重编时还会移除预览中明确列出的旧格 |
| `undo` | `scope:"draft"` 撤销草稿，最多 12 步。`scope:"world"` 撤销本次服务开启后的 MCP 提交，最多 8 步。两套历史互相独立，与本体 Ctrl+Z 分开 |

## 创建一座拱桥

> 在我前面选一块 8×4×3 的空地，按半格搭石桥。底部居中挖去 6×2×3，选择洞顶内侧，沿 X 轴向上拱 1.5 格。先给我看四视图，不提交。

- 长度单位统一为方块，局部坐标 `[x,y,z]`，Y 向上。工作区以世界最小角为原点。省略原点时默认取玩家水平方向前方 3 格。盒体由最小角和尺寸定义，边界须对齐网格。
- `voxel.box_add` 可用 name 创建或选中对象，同一对象内合并体素。不同对象不能占用同一方块。`object.move`、`object.duplicate` 支持带曲面的对象。旋转和镜像在体素阶段使用。
- `voxel.to_mesh` 合并暴露的共面小方片。按 id 或面内部点选面。开始连续切补前，实体可设置一个能替换的基础轮廓，`surface.arch` 和 `surface.profile` 沿面法线所在坐标轴的正方向取正值，比如洞顶正高度向上切入，屋顶正高度向上补料。三个插值点不能使轮廓跨过原平面。`mesh.extrude` 以向外为正，`mesh.bevel` 生成整面斜坡。
- `surface.sheet` 将对象输出替换为选中矩形的开放 QUAD9，或取前三角点生成 TRI6。`mesh.set_node` 修改节点，先查 `sheet_nodes`。完全落在整数格界的面归正侧格，工作区要留出空间。`mesh.to_voxel` 丢弃精修并返回原体素。
- 单独发送 `{"operations":[{"op":"workspace.save","name":"bridge"}]}` 保存或覆盖工程。使用 `workspace.open` 和相同的 name 重新预览。名称限定 1–48 个小写字母、数字、下划线或短横线。工程放在存档的 `curvemeow_mcp/<维度编码>/`。提交不会自动保存草稿。

## 细网格体素

```json
{
  "operations": [
    {"op":"workspace.create","size":[2,2,2],"grid":0.0625},
    {"op":"voxel.add","name":"Tile","locations":[[0,0,0],[0.0625,0,0],[0.125,0,0]]},
    {"op":"voxel.remove","name":"Tile","location":[0.125,0,0]}
  ]
}
```

- `voxel.add` 和 `voxel.remove` 使用单点 `location` 或批量 `locations`，二选一。名称省略时使用活动对象，添加时可创建新对象。删除最后一个体素会从草稿移除对象。大块填充或挖空沿用 `voxel.box_add` 和 `voxel.box_remove`。
- 单独发送 `{"operations":[{"op":"voxel.list","name":"Tile","voxel_offset":0,"limit":128}]}` 查询网格、总数和体素坐标。也可向 `get_scene_info` 传 `{"fields":["voxels"]}` 获取 `voxel_locations`。查询针对基础体素，沿 X、Y、Z 字典序分页，不修改预览。
- 新命令沿用草稿、预览、提交、分组和撤销。仅分组重编可以删除世界旧格。进入网格精修后，要改基础体素需先执行 `mesh.to_voxel`，该操作会清除精修和贴纸。
- 体素总量仍限 8192。1/16 分辨率下一个实心整格占用 4096 个体素。细网格调用本体 VoxelMesh 合并共面区域。工程继续用 v3，世界数据仍是本体的 Mesh 和 MPD。处理细网格工程需 MCP 0.4.1 及以上。

## 表面贴纸

用 `get_operations` 传 `{"prefix":"decal."}` 查询指令签名。下表每一行都是一次独立的 `execute_operations` 参数，示例以已创建的 Road 网格对象为起点。

| 操作 | JSON |
|---|---|
| 添加整面 | `{"operations":[{"op":"decal.add","object":"Road","name":"paint","location":[0.5,1,0.5],"normal":[0,1,0],"material":"minecraft:black_concrete"}]}` |
| 添加局部标线 | `{"operations":[{"op":"decal.add","object":"Road","name":"line","location":[1,1,0.5],"vertices":[[0,1,0.4],[4,1,0.4],[4,1,0.6],[0,1,0.6]],"color":[1,0.8,0,1]}]}` |
| 查指定贴纸 | `{"operations":[{"op":"decal.list","object":"Road","name":"line"}]}` |
| 只改材质 | `{"operations":[{"op":"decal.update","object":"Road","name":"line","material":"#FFFFFF"}]}` |
| 删除整条标线 | `{"operations":[{"op":"decal.remove","object":"Road","name":"line"}]}` |

- **对象和坐标**　先执行 `voxel.to_mesh`。省略 `object` 时使用活动对象。指定对象不会改变活动对象。同一对象内贴纸名唯一，最长 48 字符。坐标是工作区局部 `[x,y,z]`，Y 向上，单位为方块。对象移动、复制会同步变换贴纸，副本可独立编辑。
- **选面**　用表面上一点 `location` 和朝向 `normal`（默认 +Y）定位。开放面可选择反面。也可单独传 `face_index`，对应 `get_scene_info` 返回的基础面 id 或连续切补后的 triangle 序号。两种定位都省略时，新增使用已选面。曲面建议选面内一点，避免锐角。改变几何导致原定位脱离表面时，在同批中更新定位或删除相应贴纸。
- **轮廓和材质**　`vertices` 按周界给出 3–32 个三维点，允许凹多边形，自动闭合。首个命中三角形决定投影方向。省略时新增覆盖连通面，更新时保留原轮廓，传 `[]` 改成整面。仅支持不透明贴纸。材质二选一，`material` 使用 `#RRGGBB` 或方块 ID，`color` 使用 0–1 的 sRGB 数组，第四项如有须为 1。读取时统一返回 `material`。
- **顺序和查询**　`layer_index` 从底层 0 开始，新增默认在最上层。更新保留省略的字段，移动局部图案需同时更新 `location` 和 `vertices`。单独发送 `decal.list`，省略 `name` 列出该对象所有贴纸，支持 `offset_index` 和 `limit`。也可调用只读工具 `get_scene_info` 并传 `{"query":"Road","fields":["decals","world"]}`。草稿返回命名贴纸，世界按格返回 `decal_count`。
- **生命周期**　增删改进入草稿，使用最新 `preview_id` 提交，或按原方式撤销。回到 `mesh.to_voxel` 会清除精修和贴纸。上限为每对象 128 条、工作区 512 条、每格 32 层、整个预览 131072 个渲染三角形。
- **保存**　`workspace.save` 写工程 v3，`workspace.open` 可读 v1/v2/v3。读取旧工程不会改写文件，另存可保留旧版副本。命名、图层和跨格笔画由工程保存，世界按格保存成品及共享样式。编辑已有作品请打开对应工程，单独读取世界无法还原命名笔画。提交会用工程成品替换目标格已有的手动贴纸和切补历史。

## 连续切补和分组

- `mesh.cut` 和 `mesh.add` 在 `voxel.to_mesh` 后使用。传入 `faces` 和 `seed`。坐标采用工作区局部方块单位。切削参考点位于要去掉的体积内，补扩参考点位于新增体积内。落在边界上的点无效。
- 每步 1–64 张面，每张面按顺序列出 3、4、6 或 9 个节点。先写角点，再按边顺序写中点，QUAD9 最后写中心。非角点可用 `null` 自动生成。拼片的外圈要贴合旧表面，接缝要能分出两侧。支持切出封闭内腔。自交、退化、分区不明确或超预算时整批拒绝。
- 每个实体最多 128 步。用 `get_scene_info` 查 `steps`、`volume` 和当前面。工程保存基础体素、轮廓和切补历史。回到 `mesh.to_voxel` 会清空精修。开放面沿用原分片方式。
- 可选的 `workspace.group` 把这份工作区成品作为同一组提交。提交后再运行 `workspace.save`，保存组号、坐标、材质和最新版本。重新打开工程，移动或缩小模型时，核对预览 `remove_world` 的绝对世界坐标后用最新 `preview_id` 提交。仅移除这个组已跟踪的旧格。
- 旧工程版本冲突、成员缺失、未加载或目标已属于另一组时禁止提交。需要解组时，对与世界一致的草稿执行 `workspace.ungroup` 再提交。解组保留形状。世界撤销后也应重新保存工程。单纯重做预览无法覆盖失效的工程记录。

## 世界写入边界

范围最多 512 格，空间对角线至多 32 格，32 个对象、8192 个体素、128 个候选方块、32768 个三角形。每格继续遵循本体预算。所有目标格中心离玩家须小于 12 格。新占用的格必须是普通空气或同材质可编辑方块，默认石头，可指定橡木木板和本体白名单材质。已有同材质切补会被成品覆盖并清除切补历史。冲突修复后执行 `workspace.preview` 再提交。

默认不清空空格。组内重编允许改材质。没有贴纸的完整格保留原版模型。带贴纸的区域使用本体 MPD v5，无贴纸区域写 v4。升级前请备份，带贴纸的世界请勿降级。卸下 MCP 后保留 CurveMeow 0.5.5 仍可显示成品。

世界写入使用服务端预检、版本复核和失败回退。提交成功表示逻辑服务端已接收，原版区块和本体区域文件仍按各自节奏保存。不能保证突然断电时两个存储完全同时落盘，重要存档请备份。

## 构建与扩展

使用 JDK 17。先在相邻 `../0` 运行 `.\gradlew.bat classes`，再在本仓库运行 `.\gradlew.bat clean build`。也可用 `-PcurveClasses=...` 指定本体开发类目录。产物位于 `build/libs/`，不会打包本体类或测试夹具。

| 模块 | 维护入口 |
|---|---|
| transport | 本地 HTTP、JSON-RPC、工具定义与鉴权 |
| operations | 在 Operations 注册新指令，由 VoxelOps、MeshOps、SolidOps 或 DecalOps 实现，OperationHelp 提供参数类型和示例 |
| model | 工作区副本、撤销历史、选面、二次轮廓、切补步骤和分组版本 |
| compiler | Modeling 重放整体操作，BodyPartition 分格，Sections 补盖，开放面复用 Fragments，DecalCompiler 用本体 Stroke 和 SurfacePartition 生成逐格贴纸与预览 |
| integration | GameThread 调度，Area 只读查询，WorldEdits 计算占地差异并调用本体 BatchEdits |
| client | 指令和生命周期、会话、游戏预览与正交视图 |
| storage | Projects 保存每个世界和维度下的独立建模工程 |
