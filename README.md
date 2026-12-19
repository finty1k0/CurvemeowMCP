# CurvemeowMCP

English · [简体中文](README.zh-CN.md)

Minecraft Java 1.20.1 · Forge 47.x · Curvemeow 0.5.5 · Beta 0.4.1 · [LGPL-3.0-only](LICENSE.txt) · [Third-party notices](NOTICE.txt)

CurvemeowMCP gives AI clients access to Curvemeow’s modeling tools through the Model Context Protocol (MCP). It currently runs in single-player Creative worlds with LAN sharing turned off.

Whole blocks or smaller voxels form the rough outline of a model. Once the outer faces are merged, individual faces can be curved or combined with flat surfaces for successive cuts and fills.

The stone bridge below started as a half-block voxel model.\
The opening had a flat ceiling spanning six blocks. Raising its center by 1.5 blocks while keeping both ends fixed formed the arch.

| In-game preview | In the world |
| --- | --- |
| ![Translucent preview of the stone bridge](images/draft.png) | ![The finished stone arch stored as individual blocks](images/world.png) |

Voxels can be edited individually or in batches. Decals are managed by name, so the lane marking below remains a single decal even though it spans four blocks.

![One yellow decal spanning four blocks of road](images/road.png)

Objects can be moved or duplicated within a project, and drafts can be previewed in game or rendered from several angles.\
The world stores the model as individual blocks that can be grouped and edited as a unit. Draft edits and world changes have separate undo histories.

Project files retain the voxels, surfaces, cuts, fills and decals for further editing.\
Curvemeow handles rendering and collision for models already in the world, so they remain in place after the MCP add-on is removed.

---

This code was written with AI assistance.

**This is a beta release. Use it with caution and back up your Minecraft worlds.**
