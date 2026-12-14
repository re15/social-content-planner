package com.contentplanner.api;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpServer;
import java.io.IOException;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.util.ArrayDeque;
import java.util.Deque;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.atomic.AtomicInteger;

/**
 * A tiny stand-in for the Bluesky PDS and AppView (JDK HttpServer, no extra dependencies).
 * Records every request; failures can be queued per endpoint.
 */
final class FakeBluesky {

    record Request(String path, String query, String auth, String contentType, byte[] body) {
        JsonNode json() {
            try {
                return new ObjectMapper().readTree(body);
            } catch (IOException e) {
                throw new IllegalStateException(e);
            }
        }
    }

    record Reply(int status, String body) {
    }

    static final String DID = "did:plc:testuser123";
    static final String PASSWORD = "abcd-efgh-ijkl-mnop";

    final List<Request> requests = new CopyOnWriteArrayList<>();
    final Map<String, Deque<Reply>> queued = new ConcurrentHashMap<>();
    final Map<String, int[]> counts = new ConcurrentHashMap<>();
    private final AtomicInteger sessions = new AtomicInteger();
    private final AtomicInteger records = new AtomicInteger();
    private final HttpServer server;

    FakeBluesky() throws IOException {
        server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        server.createContext("/", this::handle);
        server.start();
    }

    String url() {
        return "http://127.0.0.1:" + server.getAddress().getPort();
    }

    void reset() {
        requests.clear();
        queued.clear();
        counts.clear();
    }

    /** The next call to this XRPC method answers with this status and error instead. */
    void failNext(String method, int status, String error) {
        queued.computeIfAbsent(method, k -> new ArrayDeque<>())
                .add(new Reply(status, "{\"error\":\"" + error + "\",\"message\":\"" + error + " (fake)\"}"));
    }

    /** The next call to this method is received, then the connection is dropped without an answer. */
    void dropNext(String method) {
        queued.computeIfAbsent(method, k -> new ArrayDeque<>()).add(new Reply(-1, ""));
    }

    List<Request> calls(String method) {
        return requests.stream().filter(r -> r.path().endsWith(method)).toList();
    }

    private void handle(HttpExchange ex) throws IOException {
        String path = ex.getRequestURI().getPath();
        String method = path.substring(path.lastIndexOf('/') + 1);
        byte[] body = ex.getRequestBody().readAllBytes();
        requests.add(new Request(path, ex.getRequestURI().getRawQuery(), ex.getRequestHeaders().getFirst("Authorization"),
                ex.getRequestHeaders().getFirst("Content-Type"), body));
        Deque<Reply> q = queued.get(method);
        Reply forced = q == null ? null : q.poll();
        Reply reply = forced != null ? forced : answer(method, body, ex.getRequestURI().getRawQuery());
        if (reply.status() < 0) {
            // Simulates the connection dropping after the request was received.
            ex.close();
            return;
        }
        byte[] out = reply.body().getBytes(StandardCharsets.UTF_8);
        ex.getResponseHeaders().add("Content-Type", "application/json");
        ex.sendResponseHeaders(reply.status(), out.length);
        ex.getResponseBody().write(out);
        ex.close();
    }

    private Reply answer(String method, byte[] body, String query) throws IOException {
        switch (method) {
            case "com.atproto.server.createSession": {
                JsonNode req = new ObjectMapper().readTree(body);
                if (!PASSWORD.equals(req.path("password").asText())) {
                    return new Reply(401, "{\"error\":\"AuthenticationRequired\",\"message\":\"Invalid identifier or password\"}");
                }
                return session();
            }
            case "com.atproto.server.refreshSession":
                return session();
            case "com.atproto.repo.uploadBlob":
                return new Reply(200, "{\"blob\":{\"$type\":\"blob\",\"ref\":{\"$link\":\"bafkreiblob" + body.length
                        + "\"},\"mimeType\":\"image/png\",\"size\":" + body.length + "}}");
            case "com.atproto.repo.createRecord": {
                int n = records.incrementAndGet();
                return new Reply(200, "{\"uri\":\"at://" + DID + "/app.bsky.feed.post/3kpost" + n
                        + "\",\"cid\":\"bafyreicid" + n + "\"}");
            }
            case "com.atproto.identity.resolveHandle":
                return query != null && query.contains("alice.test")
                        ? new Reply(200, "{\"did\":\"did:plc:alice\"}")
                        : new Reply(400, "{\"error\":\"InvalidRequest\",\"message\":\"Unable to resolve handle\"}");
            case "app.bsky.feed.getPosts": {
                StringBuilder posts = new StringBuilder();
                for (String part : query.split("&")) {
                    String uri = java.net.URLDecoder.decode(part.substring(part.indexOf('=') + 1), StandardCharsets.UTF_8);
                    int[] c = counts.get(uri);
                    if (c != null) {
                        posts.append(posts.isEmpty() ? "" : ",").append("{\"uri\":\"").append(uri).append("\",\"likeCount\":")
                                .append(c[0]).append(",\"repostCount\":").append(c[1]).append(",\"replyCount\":")
                                .append(c[2]).append(",\"quoteCount\":").append(c[3]).append("}");
                    }
                }
                return new Reply(200, "{\"posts\":[" + posts + "]}");
            }
            default:
                return new Reply(404, "{\"error\":\"MethodNotImplemented\"}");
        }
    }

    private Reply session() {
        int n = sessions.incrementAndGet();
        return new Reply(200, "{\"did\":\"" + DID + "\",\"handle\":\"tester.bsky.social\",\"accessJwt\":\"access-" + n
                + "\",\"refreshJwt\":\"refresh-" + n + "\"}");
    }

    void stop() {
        server.stop(0);
    }
}
