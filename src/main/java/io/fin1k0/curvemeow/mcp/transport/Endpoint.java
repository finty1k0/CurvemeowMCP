package io.fin1k0.curvemeow.mcp.transport;

import static io.fin1k0.curvemeow.mcp.Json.*;

import static java.nio.charset.StandardCharsets.UTF_8;

import com.google.gson.*;
import com.sun.net.httpserver.*;

import java.io.*;
import java.net.*;
import java.nio.file.*;
import java.security.*;
import java.util.*;
import java.util.concurrent.*;

/** Stateless Streamable HTTP, one serialized command queue per local world. */
public final class Endpoint implements AutoCloseable {
    private final HttpServer server;
    private final ThreadPoolExecutor pool =
            new ThreadPoolExecutor(
                    1,
                    1,
                    0,
                    TimeUnit.SECONDS,
                    new ArrayBlockingQueue<>(16),
                    r -> {
                        Thread t = new Thread(r, "CurveMeowMCP");
                        t.setDaemon(true);
                        return t;
                    });
    private static final int LIMIT = 256 * 1024;
    private final byte[] auth;
    private final Rpc rpc;

    public Endpoint(int port, Path token, Rpc rpc) throws IOException {
        this.rpc = rpc;
        if (Files.notExists(token)) {
            byte[] secret = new byte[32];
            new SecureRandom().nextBytes(secret);
            Files.createDirectories(token.getParent());
            Files.writeString(
                    token, HexFormat.of().formatHex(secret), StandardOpenOption.CREATE_NEW);
        }
        String value = Files.readString(token).strip();
        check(value.matches("[a-f0-9]{64}"), "Invalid token file");
        auth = ("Bearer " + value).getBytes(UTF_8);
        server = HttpServer.create(new InetSocketAddress("127.0.0.1", port), 16);
        server.createContext("/mcp", this::handle);
        server.setExecutor(pool);
        server.start();
    }

    public int port() {
        return server.getAddress().getPort();
    }

    private void handle(HttpExchange e) throws IOException {
        try (e) {
            var h = e.getRequestHeaders();
            if (!"/mcp".equals(e.getRequestURI().getRawPath())) {
                e.sendResponseHeaders(404, -1);
                return;
            }
            String host = h.getFirst("Host");
            if (h.containsKey("Origin")
                    || !("127.0.0.1:" + port()).equals(host)
                            && !("localhost:" + port()).equals(host)) {
                e.sendResponseHeaders(403, -1);
                return;
            }
            if (!MessageDigest.isEqual(
                    auth, String.valueOf(h.getFirst("Authorization")).getBytes(UTF_8))) {
                e.getResponseHeaders().set("WWW-Authenticate", "Bearer");
                e.sendResponseHeaders(401, -1);
                return;
            }
            if (!e.getRequestMethod().equals("POST")) {
                e.getResponseHeaders().set("Allow", "POST");
                e.sendResponseHeaders(405, -1);
                return;
            }
            String v = h.getFirst("MCP-Protocol-Version");
            if (v != null && !Rpc.VERSIONS.contains(v)) {
                e.sendResponseHeaders(400, -1);
                return;
            }
            if (!String.valueOf(h.getFirst("Content-Type"))
                    .split(";")[0]
                    .trim()
                    .equalsIgnoreCase("application/json")) {
                e.sendResponseHeaders(415, -1);
                return;
            }
            byte[] body = e.getRequestBody().readNBytes(LIMIT + 1);
            if (body.length > LIMIT) {
                e.sendResponseHeaders(413, -1);
                return;
            }
            JsonObject response;
            try {
                var input = JsonParser.parseString(new String(body, UTF_8));
                response =
                        input.isJsonObject()
                                ? rpc.request(input.getAsJsonObject())
                                : Rpc.fail(null, -32600, "Expected object");
            } catch (JsonParseException ex) {
                response = Rpc.fail(null, -32700, "Parse error");
            }
            if (response == null) {
                e.sendResponseHeaders(202, -1);
                return;
            }
            byte[] bytes = response.toString().getBytes(UTF_8);
            e.getResponseHeaders().set("Content-Type", "application/json; charset=utf-8");
            e.getResponseHeaders().set("Cache-Control", "no-store");
            e.sendResponseHeaders(200, bytes.length);
            e.getResponseBody().write(bytes);
        }
    }

    @Override
    public void close() {
        server.stop(0);
        pool.shutdownNow();
    }
}
