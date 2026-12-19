package io.finty.curvemeow.mcp.client;

import io.finty.curvemeow.geometry.V;
import io.finty.curvemeow.mcp.compiler.Partition;

import java.util.Map;

/** Immutable compiled snapshot shared by the game overlay and orthographic views. */
record Drawing(V origin, Map<V, Partition.Piece> parts, boolean conflict) {}
