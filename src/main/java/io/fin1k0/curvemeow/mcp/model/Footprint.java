package io.fin1k0.curvemeow.mcp.model;

import static io.fin1k0.curvemeow.mcp.Json.check;

import io.fin1k0.curvemeow.geometry.V;

import java.util.*;

/** Persist only the versioned read set. Mesh and membership remain authoritative in Curvemeow. */
public record Footprint(UUID id, List<Member> members) {
    public record Member(V position, long revision, String block) {
        public Member {
            check(
                    position.equals(position.floor()) && position.len() < 43000000 && revision > 0,
                    "Invalid member");
            Objects.requireNonNull(block);
        }
    }

    public Footprint {
        Objects.requireNonNull(id);
        members = List.copyOf(members);
        check(
                members.size() <= 128
                        && members.stream().map(Member::position).distinct().count()
                                == members.size(),
                "Invalid group");
    }

    public Set<V> obsolete(Set<V> targets) {
        Set<V> out = new TreeSet<>();
        for (Member member : members)
            if (!targets.contains(member.position)) out.add(member.position);
        return out;
    }
}
