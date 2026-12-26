# CurvemeowMCP

[English](README.md) · 简体中文

Minecraft Java 1.20.1 · Forge 47.x · Curvemeow 0.5.5 · Beta 0.5.0 · [LGPL-3.0-only](LICENSE.txt) · [第三方声明](NOTICE.txt)

CurvemeowMCP 通过模型上下文协议（MCP）让 AI 在 Minecraft 里建模。先用方块搭出轮廓，再选面调整曲率、切补实体或绘制跨格贴纸。应用在游戏内运行，无需安装 Blockbench。

**0.5.0 更换了工具接口。** 升级后请重新读取 `tools/list`。客户端可以独立调用 38 个工具，其中 24 个草稿工具可以在 `execute_operations` 里组合使用。旧版 `op` 请求需要改写。工程文件和世界存档格式保持不变。

## 连接游戏

1. 将本体和附加模组放入同一个 Forge 客户端的 `mods` 目录。进入未对局域网开放的单人创造世界，执行 `/cmcp start`。用 `/cmcp status` 查看状态，`/cmcp stop` 关闭。
2. 用支持 Streamable HTTP 的客户端连接 `http://127.0.0.1:9877/mcp`。请求头 `Authorization` 的值为 `Bearer ` 加游戏实例中 `config/curvemeow_mcp.token` 里的令牌。服务停止后会保留令牌文件，下次启动时复用。如需更换令牌，先停止服务，再删除该文件并重新启动服务。切换窗口时请保持游戏运行。
3. 调用 `get_capabilities` 并传入 `{"include_tools":true}` 查看每项工具的 `batchable` 标记。`get_world_info` 返回当前维度、玩家位置和视线。`get_project_info` 返回草稿和最近一次写入计划。

只向受信任的客户端提供令牌。所有连接共享一份草稿。客户端可以读取屏幕、覆盖工程和写入世界，提交时游戏内不会再次弹窗。重要工程请在退出世界前保存。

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
