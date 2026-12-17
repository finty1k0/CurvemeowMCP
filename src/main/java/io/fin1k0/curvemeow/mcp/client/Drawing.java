package io.fin1k0.curvemeow.mcp.client;

import io.fin1k0.curvemeow.geometry.V;
import io.fin1k0.curvemeow.mcp.compiler.Partition;

import java.util.Map;

/** Immutable compiled snapshot shared by the game overlay and orthographic views. */
record Drawing(V origin, Map<V, Partition.Piece> parts, boolean conflict) {}
