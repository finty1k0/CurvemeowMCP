# CurvemeowMCP

[English](README.md) · 简体中文

Minecraft Java 1.20.1 · Forge 47.x · Curvemeow 0.5.6 · Beta 0.5.1 · [GPL-3.0-only](LICENSE.txt) · [第三方声明](NOTICE.txt)

CurvemeowMCP 通过模型上下文协议（MCP）让 AI 在 Minecraft 里建模。先用方块搭出轮廓，再选面调整曲率、切补实体或绘制跨格贴纸。应用在游戏内运行，无需安装 Blockbench。

**0.5.1 增加了可选的 WorldEdit 桥接与共享撤销。** 升级后请重新读取 `tools/list`。基础接口仍提供 38 个工具，其中 24 个草稿工具可在 `execute_operations` 中组合使用。工程文件和世界存档格式保持不变。

## 连接游戏

1. 将本体和附加模组放入同一个 Forge 客户端的 `mods` 目录。进入未对局域网开放的单人创造世界，执行 `/cmcp start`。用 `/cmcp status` 查看状态，`/cmcp stop` 关闭。
2. 用支持 Streamable HTTP 的客户端连接 `http://127.0.0.1:9877/mcp`。请求头 `Authorization` 的值为 `Bearer ` 加游戏实例中 `config/curvemeow_mcp.token` 里的令牌。服务停止后会保留令牌文件，下次启动时复用。如需更换令牌，先停止服务，再删除该文件并重新启动服务。切换窗口时请保持游戏运行。
3. 调用 `get_capabilities` 并传入 `{"include_tools":true}` 查看每项工具的 `batchable` 标记。`get_world_info` 返回当前维度、玩家位置和视线。`get_project_info` 返回草稿和最近一次写入计划。

只向受信任的客户端提供令牌。所有连接共享一份草稿。客户端可以读取屏幕、覆盖工程和写入世界，提交时游戏内不会再次弹窗。重要工程请在退出世界前保存。

## WorldEdit 桥接

推荐使用 [Curvemeow 0.5.6](https://github.com/finty1k0/Curvemeow) 并在同一实例额外安装 [WorldEdit 7.2.15](https://modrinth.com/mod/worldedit/version/Wrlqaul6)。用 `get_capabilities` 检查 `format.features.worldedit`。没有安装 WorldEdit 或 0.5.5 本体缺少编辑历史 API 时，仍可使用原有 38 个工具。

安装桥接后有 76 个工具。WorldEdit 操作用**整数世界坐标，两端都包含**。省略区域的 `from` 和 `to` 时使用玩家的 WorldEdit 选区。选区和剪贴板与玩家共用，复制、旋转、加载蓝图会直接更新剪贴板。世界编辑只生成预览。无需创建建模工程。

| 任务 | 工具 |
|---|---|
| 选择和查询 | `select_region`、`get_region_info`、`count_blocks`、`get_block_distribution` |
| 区域和造型 | `set_blocks`、`replace_blocks`、`create_sphere`、`create_cylinder`、`create_curve`、`generate_shape` |
| 复制和变换 | `copy_region`、`cut_region`、`rotate_clipboard`、`flip_clipboard`、`paste_clipboard`、`move_region`、`stack_region` |
| 命令简写 | `get_worldedit_commands` 列出支持的语法，`execute_worldedit_command` 接受例如 `{"command":"//replace stone glass"}`，只解析列出的命令 |
| 蓝图 | `list_schematics`、`load_schematic`、`save_schematic` 使用存档下的 `curvemeow-schematics`，保存时只新建普通方块的 `.schem` 文件。带模型的剪贴板不能直接导出 |

先把下面的坐标改成附近已加载的空地，再作为 `execute_worldedit` 的参数。20 个标有 `world_batchable` 的工具可以依次使用，后续操作能读取前面步骤的结果。建模草稿仍使用 `execute_operations`。

```json
{
  "operations": [
    {"name":"set_blocks","arguments":{"from":[0,64,0],"to":[7,64,7],"pattern":"70%stone,30%oak_planks"}},
    {"name":"create_walls","arguments":{"from":[0,65,0],"to":[7,68,7],"pattern":"stone_bricks"}},
    {"name":"clear_region","arguments":{"from":[3,65,0],"to":[4,67,0]}}
  ]
}
```

检查 `changes`、`blocks`、`replace_models` 和 `placed_models`，再单独调用 `commit` 提交最新的 `preview_id`。一批只记录一次。随机材质在预览时确定，世界状态变化后需要重新预览。WorldEdit 每次最多修改 32,768 格，并受会话上限约束。MCP 写入要求区块已加载，不覆盖方块实体。修改已有模型组需覆盖整组。复制模型支持直角旋转、轴向镜像和独立分组，曲面、切补步骤和贴纸跟随模型。部分组复制时只保留单格模型。

### 共享世界历史

在未开放局域网的单人创造世界，桥接随模组启用，独立于 HTTP 服务。本体的世界撤销、WorldEdit 的 `//undo`、`//redo` 和 MCP 共享编辑顺序。本体 `Ctrl+Z` 仍优先撤回草稿或取消预览。

- 用 `get_edit_history` 查看最近的提交和可重做项，按从新到旧排列。用 `undo` 或 `redo` 传入 `{"scope":"world","transaction_id":"…"}`。省略 ID 会操作当前栈顶。每次回放一项。
- 新的世界编辑清空重做分支。共享列表最多记录 64 项，底层历史可能更早过期。遇到栈顶不符、维度或方块冲突时停止。退出世界后历史不保留。撤销分组编辑后，重新保存需要继续编辑的工程。
- `undo` 默认仍撤回建模草稿。蓝图文件和剪贴板操作不进入世界历史。

构建时使用 JDK 17，先编译本体，再运行 `gradlew build`。离线可传入 `-PworldeditJar=<官方模组 JAR 路径>`。本体和 WorldEdit 均由玩家单独安装。

## 在草稿里造一座石拱桥

在玩家附近找一片空地，把下面的 JSON 作为 `execute_operations` 的参数。默认原点在玩家水平朝向前方 3 格，也可以在 `create_project` 里指定整数世界坐标 `origin`。局部坐标用方块作单位，Y 轴向上。示例用半格体素挖出宽 6 格的桥洞，把洞顶中间抬高 1.5 格。

```json
{
  "operations":[
    {"name":"create_project","arguments":{"name":"bridge","format":"curvemeow","size":[8,4,3],"grid":0.5}},
    {"name":"place_cube","arguments":{"elements":[{"name":"Bridge","from":[0,0,0],"to":[8,4,3]}],"texture":"minecraft:stone"}},
    {"name":"subtract_cube","arguments":{"id":"Bridge","elements":[{"from":[1,0,0],"to":[7,2,3]}]}},
    {"name":"create_arch","arguments":{"mesh_id":"Bridge","point":[4,2,1.5],"axis":"x","height":1.5}},
    {"name":"set_world_group","arguments":{"enabled":true}}
  ]
}
```

| 游戏内预览 | 写入世界后的效果 |
| --- | --- |
| ![石拱桥的半透明预览](images/draft.png) | ![按方块分开存储的石拱桥](images/world.png) |

单独调用 `create_arch` 并传入 `{"mesh_id":"Bridge","point":[4,2,1.5],"axis":"x","height":1.25}`，就能把拱高改为 1.25 格。选面点始终取原始洞顶内部。整批只生成一次预览和一条草稿撤销记录。参数或几何错误会保留上一次草稿，世界冲突则保留新草稿并禁止提交。

- **查看模型**　用 `capture_screenshot` 传入 `{"views":["front","right","top","three_quarter"],"shading":"material"}`。省略视角将截取游戏画面，可能包含聊天和 HUD。
- **写入世界**　确认 `can_commit` 为真，核对 `changes`、`remove_world` 与 `conflicts`，再用 `commit` 单独提交最新 `preview_id`。同材质方块的已有形状、贴纸及切补历史可能被替换。周围方块变化后用 `refresh_preview` 重新检查。
- **保存和重编**　提交后用 `save_project` 传入 `{"name":"bridge"}`，重开用 `open_project`。世界组记录存于工程，移动或缩小建筑时只移除跟踪过的旧格。`get_world_info` 的区域查询无法直接把已有建筑导入为对象。
- **撤销**　`undo` 默认撤回一批草稿，`steps` 最多 12 步。`{"scope":"world"}` 单独撤销最近一次世界写入。世界撤销后重新保存需要重编的工程。

## 常用编辑

| 任务 | 工具与参数 |
|---|---|
| 编辑对象 | `list_outline` 返回名称和临时 UUID。`rename_element` 用 `new_name`，`duplicate_element` 用 `newName` 和 `offset`。重开工程后按名称或新 UUID 寻址 |
| 搭建体素 | `place_cube` 默认每个元素独立成对象。不同对象不能占用同一方块。连续形状用 `merge_into` 合并，只有完整盒体能用 `modify_cube` 改尺寸 |
| 查看细节 | `get_mesh_info` 分页返回面键，传 `include_voxels=true` 可查询体素。`grid` 支持 1、1/2、1/4、1/8、1/16 格，工作区最多 8192 个体素、128 个成品格 |
| 精修曲面 | `set_profile` 用三个高度设置轮廓，`set_surface_nodes` 可编辑 TRI6 和 QUAD9。`cut_mesh` 和 `add_mesh` 用 `faces` 和体积内部的 `seed` 连续切补。几何变化后重新查询面键 |
| 管理贴纸 | 通过 `add_decal`、`modify_decal`、`remove_decal` 和 `list_decals` 按对象及贴纸名编辑。下图标线横跨四格，在工程中仍是一张贴纸 |

![横跨四格的车道线](images/road.png)

工程保留体素、曲面、切补步骤和贴纸。回到体素模式时，`discard_details=true` 会清除精修和贴纸。已提交的成品由 Curvemeow 本体负责显示和碰撞，移除 MCP 附加模组后仍然保留。

---

部分代码由 AI 辅助编写。

**当前为测试版本，请谨慎使用并备份存档。**
