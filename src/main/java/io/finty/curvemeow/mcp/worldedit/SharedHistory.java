package io.finty.curvemeow.mcp.worldedit;

import static io.finty.curvemeow.mcp.Json.*;

import com.google.gson.JsonObject;
import com.sk89q.worldedit.*;
import com.sk89q.worldedit.extension.platform.Actor;
import com.sk89q.worldedit.forge.ForgeAdapter;
import com.sk89q.worldedit.forge.ForgeWorld;

import io.finty.curvemeow.forge.*;
import io.finty.curvemeow.mcp.ToolFailure;
import io.finty.curvemeow.mcp.integration.WorldEdits;
import io.finty.curvemeow.mcp.model.Footprint;
import io.finty.curvemeow.server.*;

import net.minecraft.core.BlockPos;
import net.minecraft.server.level.*;

import java.lang.ref.WeakReference;
import java.util.*;

/** Orders existing histories without duplicating their world writes. Server thread only. */
public final class SharedHistory {
    public interface Cursor {
        EditSession cmcp$next(boolean redo);
    }

    private record Entry(
            UUID id,
            String dimension,
            String source,
            int changes,
            BatchEdits core,
            WeakReference<EditSession> worldEdit,
            Set<BlockPos> reads) {
        JsonObject info() {
            return obj(
                    "transaction_id",
                    id,
                    "dimension",
                    dimension,
                    "source",
                    source,
                    "changes",
                    changes);
        }
    }

    private static final Map<ServerPlayer, SharedHistory> players = new WeakHashMap<>();
    private final Deque<Entry> past = new ArrayDeque<>();
    private final Deque<Entry> future = new ArrayDeque<>();
    private final Map<UUID, Footprint> bindings = new LinkedHashMap<>();
    private boolean replaying;
    private boolean initialized;
    private long revision;

    public static void install() {
        EditHistory.listen(
                (player, batch, action, tx) -> {
                    if (!active(player)) return;
                    var h = get(player);
                    if (h.replaying) return;
                    if (action != EditHistory.Action.COMMIT) {
                        // A third-party caller replayed a private stack without using the shared
                        // cursor.
                        h.reset();
                        return;
                    }
                    h.binding(tx.result());
                    String source =
                            batch == EditHistory.ordinary(player)
                                    ? "editor"
                                    : batch == EditHistory.selection(player)
                                            ? "selection"
                                            : "batch";
                    h.push(
                            new Entry(
                                    tx.id(),
                                    tx.after().dimension(),
                                    source,
                                    tx.changed().size(),
                                    batch,
                                    null,
                                    Set.copyOf(tx.after().cells().keySet())));
                });
    }

    public static boolean active(ServerPlayer player) {
        var server = player.serverLevel().getServer();
        return server.isSameThread()
                && !server.isDedicatedServer()
                && !server.isPublished()
                && player.isCreative()
                && player.isAlive();
    }

    static SharedHistory get(ServerPlayer player) {
        return players.computeIfAbsent(player, k -> new SharedHistory());
    }

    static ServerPlayer owner(ServerLevel level) {
        var all = level.getServer().getPlayerList().getPlayers();
        if (all.size() != 1) return null;
        var p = all.get(0);
        return p.serverLevel() == level && active(p) ? p : null;
    }

    static void remember(LocalSession session, EditSession edit, boolean mcp) {
        if (!(edit.getWorld() instanceof ForgeWorld world)) return;
        var p = owner(world.getWorld());
        if (p == null || local(p) != session) return;
        var h = get(p);
        if (!h.replaying)
            h.push(
                    new Entry(
                            UUID.randomUUID(),
                            WorldQueries.dim(p.serverLevel()),
                            mcp ? "worldedit_mcp" : "worldedit",
                            edit.size(),
                            null,
                            new WeakReference<>(edit),
                            Set.of()));
    }

    boolean watches(BlockPos p) {
        for (var entry : past) if (entry.reads.contains(p)) return true;
        for (var entry : future) if (entry.reads.contains(p)) return true;
        return false;
    }

    public static void clear(LocalSession session) {
        var server = net.minecraftforge.server.ServerLifecycleHooks.getCurrentServer();
        if (server == null || !server.isSameThread()) return;
        for (var p : server.getPlayerList().getPlayers())
            if (active(p) && players.containsKey(p) && local(p) == session) get(p).reset();
    }

    private void reset() {
        past.clear();
        future.clear();
        bindings.clear();
        revision++;
    }

    private void push(Entry entry) {
        initialized = true;
        past.push(entry);
        future.clear();
        if (past.size() > 64) past.removeLast();
        revision++;
    }

    private static LocalSession local(ServerPlayer p) {
        return WorldEdit.getInstance().getSessionManager().get(ForgeAdapter.adaptPlayer(p));
    }

    JsonObject list() {
        return obj(
                "undo",
                past.stream().map(Entry::info).toList(),
                "redo",
                future.stream().map(Entry::info).toList(),
                "order",
                "newest_first",
                "revision",
                revision);
    }

    long revision() {
        return revision;
    }

    Collection<Footprint> bindings() {
        return List.copyOf(bindings.values());
    }

    private void binding(BatchEdits.Result result) {
        if (result.group() == null || result.members().size() > 128) return;
        var fp = WorldEdits.result(result).binding();
        bindings.put(fp.id(), fp);
        if (bindings.size() > 64) bindings.remove(bindings.keySet().iterator().next());
    }

    // Carry only the exact pre-edit snapshots across engines. Never refresh arbitrary stale
    // entries.
    private void relink(ServerPlayer player, Collection<EditSnapshot> restored) {
        var sessions = new HashSet<BatchEdits>();
        for (var stack : List.of(past, future))
            for (var entry : stack) if (entry.core != null) sessions.add(entry.core);
        for (var batch : sessions)
            for (var saved : restored) {
                try {
                    if (batch.rebase(player, saved) > 0) {
                        batch.peekUndo().ifPresent(tx -> binding(tx.result()));
                    }
                } catch (IllegalArgumentException stale) {
                    // Unloaded, incomplete or independently changed sets stay blocked by core
                    // validation.
                }
            }
    }

    private record Replay(JsonObject report, EditSession edit) {}

    private Replay step(ServerPlayer player, boolean redo, String expected) {
        check(active(player) && !replaying, "History unavailable");
        var source = redo ? future : past;
        var dest = redo ? past : future;
        var entry = source.peek();
        check(entry != null, redo ? "Nothing to redo" : "Nothing to undo");
        check(expected == null || entry.id.toString().equals(expected), "History entry changed");
        check(
                entry.dimension.equals(WorldQueries.dim(player.serverLevel())),
                "Return to the original dimension");
        replaying = true;
        try {
            Collection<EditSnapshot> restored;
            EditSession nativeEdit = null;
            if (entry.core != null) {
                var batch = entry.core;
                var top =
                        (redo ? batch.peekRedo() : batch.peekUndo())
                                .orElseThrow(
                                        () -> new IllegalArgumentException("Core history expired"));
                restored = List.of(top.before());
                var result =
                        redo
                                ? batch.redoTracked(player, entry.id)
                                : batch.undoTracked(player, entry.id);
                binding(result);
            } else {
                var session = local(player);
                var target = entry.worldEdit.get();
                check(
                        target != null && ((Cursor) (Object) session).cmcp$next(redo) == target,
                        "WorldEdit history expired");
                var record = EditRecord.of(target);
                record.validate(redo);
                var actor = ForgeAdapter.adaptPlayer(player);
                check(
                        actor.hasPermission(
                                redo ? "worldedit.history.redo" : "worldedit.history.undo"),
                        "WorldEdit history permission required");
                var saved = record.capture(player);
                var bag = session.getBlockBag(actor);
                nativeEdit = redo ? session.redo(bag, actor) : session.undo(bag, actor);
                check(nativeEdit == target, "WorldEdit history changed");
                restored = record.exchange(saved);
            }
            source.pop();
            dest.push(entry);
            revision++;
            relink(player, restored);
            var report = entry.info();
            report.addProperty(redo ? "redone" : "restored", entry.changes);
            return new Replay(report, nativeEdit);
        } finally {
            replaying = false;
        }
    }

    JsonObject replay(ServerPlayer player, boolean redo, String expected) {
        try {
            return step(player, redo, expected).report;
        } catch (RuntimeException e) {
            throw new ToolFailure(
                    "HISTORY_CONFLICT",
                    "transaction_id",
                    error(e),
                    "Inspect get_edit_history and restore the expected world state.");
        }
    }

    /** Native WorldEdit expects a non-null session on success, even for a core-only step. */
    public static boolean route(
            LocalSession session,
            Actor actor,
            boolean redo,
            java.util.function.Consumer<EditSession> reply) {
        var server = net.minecraftforge.server.ServerLifecycleHooks.getCurrentServer();
        if (server == null
                || !server.isSameThread()
                || !io.finty.curvemeow.mcp.Tools.worldTool("get_edit_history")) return false;
        var player = server.getPlayerList().getPlayer(actor.getUniqueId());
        if (player == null || !active(player) || local(player) != session) return false;
        var history = get(player);
        if (!history.initialized || history.replaying) return false;
        if ((redo ? history.future : history.past).isEmpty()) {
            reply.accept(null);
            return true;
        }
        Replay result;
        try {
            result = history.step(player, redo, null);
        } catch (IllegalArgumentException e) {
            player.sendSystemMessage(net.minecraft.network.chat.Component.literal(error(e)));
            reply.accept(null);
            return true;
        }
        if (result.edit != null) reply.accept(result.edit);
        else
            try (var empty =
                    WorldEdit.getInstance()
                            .newEditSession(ForgeAdapter.adapt(player.serverLevel()))) {
                reply.accept(empty);
            }
        return true;
    }

    public static boolean editor(ServerPlayer player) {
        if (!active(player)) return false;
        var history = get(player);
        if (!history.initialized) return false;
        history.step(player, false, null);
        return true;
    }
}
