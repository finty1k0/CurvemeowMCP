# CurvemeowMCP

English · [简体中文](README.zh-CN.md)

Minecraft Java 1.20.1 · Forge 47.x · Curvemeow 0.5.6 · Beta 0.5.1 · [GPL-3.0-only](LICENSE.txt) · [Third-party notices](NOTICE.txt)

CurvemeowMCP lets AI clients model in Minecraft through the Model Context Protocol (MCP). Block out a shape with voxels, curve a face, cut or extend a solid and paint across blocks. The add-on runs inside Minecraft without a separate Blockbench installation.

**0.5.1 adds an optional WorldEdit bridge and shared undo.** Refresh `tools/list` after upgrading. All 38 base tools support direct calls. Combine any of the 24 draft tools in `execute_operations`. Project and world file formats are unchanged.

## Connect to the game

1. Install both mods in the same Forge client's `mods` directory. Enter a single-player Creative world with LAN sharing off. Run `/cmcp start`. Use `/cmcp status` to check the server and `/cmcp stop` to shut it down.
2. Connect a Streamable HTTP client to `http://127.0.0.1:9877/mcp`. Set the `Authorization` header to `Bearer ` followed by the token in the game instance's `config/curvemeow_mcp.token`. Stopping the server closes the connection. The next start reuses the token file. To rotate the token, stop the service, delete the file and start the service again. Keep the game unpaused.
3. Call `get_capabilities` with `{"include_tools":true}` to see the `batchable` flag for each tool. Use `get_world_info` for the dimension, player position and look direction. Use `get_project_info` to inspect the draft and current placement plan.

Share the token only with trusted clients. All connections share one draft. A client can capture the game screen, overwrite projects and change the world without another in-game prompt. Save important projects before leaving the world.

## WorldEdit bridge

Use [Curvemeow 0.5.6](https://github.com/finty1k0/Curvemeow) and install [WorldEdit 7.2.15](https://modrinth.com/mod/worldedit/version/Wrlqaul6) separately. Check `format.features.worldedit` in `get_capabilities`. The original 38 tools remain available when WorldEdit is absent or a 0.5.5 core lacks the edit history API.

With the bridge installed, 76 tools are available. WorldEdit uses **integer world coordinates with both endpoints included**. Omit both `from` and `to` to use the player's current WorldEdit selection. The selection and clipboard are shared with the player. Copy, rotate and load operations change the clipboard directly. World edits produce previews and require no modeling project.

| Task | Tools |
|---|---|
| Select and inspect | `select_region`, `get_region_info`, `count_blocks`, `get_block_distribution` |
| Edit and generate | `set_blocks`, `replace_blocks`, `create_sphere`, `create_cylinder`, `create_curve`, `generate_shape` |
| Copy and transform | `copy_region`, `cut_region`, `rotate_clipboard`, `flip_clipboard`, `paste_clipboard`, `move_region`, `stack_region` |
| Command shorthand | `get_worldedit_commands` lists the accepted forms for `execute_worldedit_command`, such as `{"command":"//replace stone glass"}`. Only listed forms are parsed |
| Schematics | `list_schematics`, `load_schematic`, `save_schematic` use the world's `curvemeow-schematics` directory. Saving creates a new block-only `.schem` file. Clipboards containing custom models cannot be exported |

Change these coordinates to a nearby loaded clearing and pass this example to `execute_worldedit`. The 20 tools marked `world_batchable` run in order and see prior changes. Use `execute_operations` for modeling drafts.

```json
{
  "operations": [
    {"name":"set_blocks","arguments":{"from":[0,64,0],"to":[7,64,7],"pattern":"70%stone,30%oak_planks"}},
    {"name":"create_walls","arguments":{"from":[0,65,0],"to":[7,68,7],"pattern":"stone_bricks"}},
    {"name":"clear_region","arguments":{"from":[3,65,0],"to":[4,67,0]}}
  ]
}
```

Inspect `changes`, `blocks`, `replace_models` and `placed_models`. Call `commit` with the latest `preview_id` to write the batch as one history entry. Random patterns are resolved once at preview time. Preview again if the world changes. WorldEdit batches allow up to 32,768 changed blocks, subject to the session limit. MCP requires loaded chunks and rejects block entity writes and partial overwrites of model groups. Quarter turns and axis mirrors transform shapes, edit steps and decals. Each complete copy receives an independent group. Partial copies keep individual models without a group.

### Shared world history

In a private single-player Creative world, history tracking works independently of the HTTP service. Editor world undo, WorldEdit `//undo` and `//redo`, and MCP share the same order. Editor `Ctrl+Z` still handles draft edits and pending previews first.

- Call `get_edit_history` for the undo and redo lists, newest first. Call `undo` or `redo` with `{"scope":"world","transaction_id":"…"}`. Omit the ID to operate on the current top entry. Each call replays one entry.
- New world edits clear the redo branch. The shared list holds up to 64 entries. Individual histories may expire sooner. Replay stops on a mismatched entry, dimension or block conflict. History ends when leaving the world. Save grouped projects again after undo.
- `undo` defaults to the modeling draft. Schematic file operations and clipboard changes have no world history entries.

Build with JDK 17. Compile the core first, then run `gradlew build`. For offline builds pass `-PworldeditJar=<path to official mod JAR>`. Install the core and WorldEdit separately.

## Draft a stone arch

Find a clear spot near the player and pass this JSON to `execute_operations`. The origin defaults to three blocks ahead of the player. Supply integer world coordinates in `create_project.origin` to set it explicitly. Local coordinates use block units with Y up. This half-block model has a six-block opening with a 1.5-block rise in the center.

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

| In-game preview | In the world |
| --- | --- |
| ![Translucent preview of the stone bridge](images/draft.png) | ![The finished stone arch stored as individual blocks](images/world.png) |

To lower the rise to 1.25 blocks, call `create_arch` directly with `{"mesh_id":"Bridge","point":[4,2,1.5],"axis":"x","height":1.25}`. Pick a point inside the original flat ceiling. A batch creates one preview and one draft undo entry. Invalid arguments or geometry leave the previous draft intact. A world conflict keeps the new draft available for inspection and prevents placement.

- **Inspect** the draft with `capture_screenshot` and `{"views":["front","right","top","three_quarter"],"shading":"material"}`. Omitting the view captures the live game screen, including any visible HUD or chat.
- **Place** the model only after reviewing `changes`, `remove_world` and `conflicts` with `can_commit` true. Call `commit` separately with the latest `preview_id`. Placement can replace shapes, decals and edit history on matching blocks. Run `refresh_preview` after the world changes.
- **Save** with `save_project` and `{"name":"bridge"}` after placement to record the latest group revisions. Use `open_project` to edit it again. Moving or shrinking a group can remove tracked cells. A world query does not import existing structures.
- **Undo** a draft batch with `undo`. Set `steps` to undo up to 12 draft edits. Use `{"scope":"world"}` to reverse one world transaction separately, then save any project you intend to edit again.

## Common edits

| Task | Tools and arguments |
|---|---|
| Identify objects | `list_outline` returns names and temporary UUIDs. Use `new_name` with `rename_element` and `newName` with `duplicate_element`. After reopening, use the name or a fresh UUID |
| Build a shape | `place_cube` creates one object per element. Distinct objects cannot share a block. Use `merge_into` for one continuous shape. Only complete boxes support `modify_cube` |
| Inspect geometry | `get_mesh_info` pages through face keys and optionally base cells with `include_voxels=true`. Grid steps range from 1 to 1/16 in powers of two. A draft holds up to 8192 voxels and 128 output blocks |
| Refine faces | `set_profile` uses three signed offsets. `set_surface_nodes` edits TRI6 and QUAD9 sheets. Use `cut_mesh` and `add_mesh` with `faces` and an interior `seed` for successive solid edits. Request new face keys after geometry changes |
| Paint a surface | `add_decal`, `modify_decal`, `remove_decal` and `list_decals` target named strokes. The yellow road marking below is a single decal across four blocks |

![One yellow decal spanning four blocks of road](images/road.png)

Projects retain voxels, surfaces, cuts, fills and decals. Returning to voxels with `discard_details=true` clears refinements and decals. Curvemeow handles rendering and collision for placed models, which remain in the world after removing the MCP add-on.

---

This code was written with AI assistance.

**This is a beta release. Use it with caution and back up your Minecraft worlds.**
