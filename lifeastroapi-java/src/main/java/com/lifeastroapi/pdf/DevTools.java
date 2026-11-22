package com.lifeastroapi.pdf;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.WebSocket;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CompletionStage;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicLong;

/** One Chrome DevTools protocol connection: many commands at once, each answered by its id. */
final class DevTools implements WebSocket.Listener {

    static final ObjectMapper JSON = new ObjectMapper();

    /** Loaded only when a browser is used. DevTools is local, so no proxy. */
    private static final class Http {
        static final HttpClient CLIENT = HttpClient.newBuilder().proxy(HttpClient.Builder.NO_PROXY).build();
    }

    private final Map<Long, CompletableFuture<JsonNode>> waiting = new ConcurrentHashMap<>();
    private final AtomicLong ids = new AtomicLong();
    private final StringBuilder incoming = new StringBuilder();
    private final Object sendLock = new Object();
    private CompletableFuture<?> lastSend = CompletableFuture.completedFuture(null);
    private volatile WebSocket socket;
    private volatile PdfException failure;

    private DevTools() {
    }

    static DevTools connect(URI uri, long deadline) {
        DevTools tools = new DevTools();
        CompletableFuture<WebSocket> connected;
        try {
            connected = Http.CLIENT.newWebSocketBuilder().buildAsync(uri, tools);
        } catch (IllegalArgumentException e) {
            throw new PdfException("Not a ws:// DevTools URL: " + uri, e);
        }
        try {
            tools.socket = Pending.await(connected.copy(), deadline, "connecting to the browser");
        } catch (PdfException e) {
            connected.thenAccept(WebSocket::abort); // one that connects after we stopped waiting
            throw e;
        }
        return tools;
    }

    boolean isOpen() {
        return failure == null;
    }

    CompletableFuture<JsonNode> send(String method, Map<String, ?> params, String session) {
        long id = ids.incrementAndGet();
        Map<String, Object> message = new LinkedHashMap<>();
        message.put("id", id);
        message.put("method", method);
        message.put("params", params);
        if (session != null) {
            message.put("sessionId", session);
        }
        String text;
        try {
            text = JSON.writeValueAsString(message);
        } catch (JsonProcessingException e) {
            throw new PdfException("Cannot encode the DevTools command " + method, e);
        }
        CompletableFuture<JsonNode> reply = new CompletableFuture<>();
        waiting.put(id, reply);
        PdfException failed = failure;
        if (failed != null) {
            waiting.remove(id);
            reply.completeExceptionally(failed);
            return reply;
        }
        // WebSocket allows one send at a time.
        synchronized (sendLock) {
            lastSend = lastSend.handle((done, error) -> null)
                    .thenCompose(ignored -> socket.sendText(text, true))
                    .whenComplete((done, error) -> {
                        if (error != null) {
                            fail(new PdfException("Could not send to the browser: " + error, error));
                        }
                    });
        }
        return reply;
    }

    @Override
    public void onOpen(WebSocket webSocket) {
        webSocket.request(1);
    }

    @Override
    public CompletionStage<?> onText(WebSocket webSocket, CharSequence data, boolean last) {
        incoming.append(data);
        if (last) {
            String text = incoming.toString();
            incoming.setLength(0);
            try {
                receive(JSON.readTree(text));
            } catch (JsonProcessingException e) {
                fail(new PdfException("The browser sent an unreadable DevTools message", e));
            }
        }
        webSocket.request(1);
        return null;
    }

    private void receive(JsonNode message) {
        if (!message.has("id")) {
            return; // an event
        }
        CompletableFuture<JsonNode> reply = waiting.remove(message.path("id").asLong());
        if (reply == null) {
            return;
        }
        JsonNode error = message.get("error");
        if (error != null) {
            reply.completeExceptionally(new PdfException("DevTools error: " + error.path("message").asText(error.toString())));
        } else {
            reply.complete(message.path("result"));
        }
    }

    @Override
    public CompletionStage<?> onClose(WebSocket webSocket, int statusCode, String reason) {
        fail(new PdfException("The browser closed the connection"));
        return null;
    }

    @Override
    public void onError(WebSocket webSocket, Throwable error) {
        fail(new PdfException("The connection to the browser failed: " + error, error));
    }

    private void fail(PdfException why) {
        if (failure == null) {
            failure = why;
        }
        waiting.values().forEach(reply -> reply.completeExceptionally(failure));
        waiting.clear();
    }

    void close() {
        fail(new PdfException("The PDF engine was closed"));
        WebSocket open = socket;
        if (open != null) {
            open.abort();
        }
    }
}
