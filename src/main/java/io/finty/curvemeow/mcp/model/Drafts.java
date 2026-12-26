package io.finty.curvemeow.mcp.model;

import static io.finty.curvemeow.mcp.Json.*;

import java.util.*;

/** Draft snapshots are private to the serialized RPC worker. */
public final class Drafts {
    private final List<Workspace> past = new ArrayList<>();
    private Workspace current;

    public Workspace current() {
        return current;
    }

    // Draft undo restores geometry, never an obsolete world revision from before our own commit.
    public void rebind(Footprint binding) {
        if (binding == null) return;
        for (Workspace w : past) update(w, binding);
        update(current, binding);
    }

    private static void update(Workspace w, Footprint binding) {
        if (w != null && w.binding() != null && w.binding().id().equals(binding.id()))
            w.bind(binding, w.grouped());
    }

    public void accept(Workspace next) {
        past.add(current);
        if (past.size() > 12) past.remove(0);
        current = next;
    }

    public Workspace previous(int steps) {
        check(steps > 0 && steps <= past.size(), "Not enough draft history");
        return past.get(past.size() - steps);
    }

    public void undo(int steps) {
        current = previous(steps);
        past.subList(past.size() - steps, past.size()).clear();
    }

    public void undo() {
        undo(1);
    }
}
