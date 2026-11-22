package com.lifeastroapi.pdf;

import java.io.ByteArrayOutputStream;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Objects;
import java.util.UUID;

/**
 * Prints through a <a href="https://gotenberg.dev">Gotenberg</a> service you run, for servers that
 * cannot run a browser: {@code docker run --rm -p 3000:3000 gotenberg/gotenberg:8}. Nothing is sent
 * to LifeAstroAPI. Thread-safe.
 *
 * <pre>{@code
 * PdfEngine engine = GotenbergPdfEngine.create("http://localhost:3000");
 * }</pre>
 */
public final class GotenbergPdfEngine implements PdfEngine {

    private static final class Http {
        static final HttpClient CLIENT = HttpClient.newBuilder()
                .version(HttpClient.Version.HTTP_1_1)
                .connectTimeout(Duration.ofSeconds(10))
                .build();
    }

    private final URI endpoint;
    private final Map<String, String> headers;
    private final HttpClient http;
    private volatile boolean closed;

    private GotenbergPdfEngine(Builder b) {
        String base = b.baseUrl;
        while (base.endsWith("/")) {
            base = base.substring(0, base.length() - 1);
        }
        endpoint = URI.create(base + "/forms/chromium/convert/html");
        String scheme = endpoint.getScheme();
        if ((!"http".equalsIgnoreCase(scheme) && !"https".equalsIgnoreCase(scheme)) || endpoint.getHost() == null) {
            throw new IllegalArgumentException("Not an http(s) Gotenberg URL: " + b.baseUrl);
        }
        headers = Map.copyOf(b.headers);
        http = b.httpClient;
    }

    /**
     * An engine on this service.
     *
     * @param baseUrl the service's base URL, for example {@code http://localhost:3000}
     * @return the engine
     */
    public static GotenbergPdfEngine create(String baseUrl) {
        return builder(baseUrl).build();
    }

    /**
     * A new builder.
     *
     * @param baseUrl the service's base URL
     * @return the builder
     */
    public static Builder builder(String baseUrl) {
        return new Builder(baseUrl);
    }

    @Override
    public byte[] htmlToPdf(String html, PdfOptions options) {
        Objects.requireNonNull(html, "html");
        if (closed) {
            throw new PdfException("This GotenbergPdfEngine is closed");
        }
        Pending.checkNotCancelled();
        try {
            return post(html, options == null ? PdfOptions.defaults() : options);
        } catch (RuntimeException e) {
            throw Pending.failed(e);
        }
    }

    private byte[] post(String html, PdfOptions o) {

        String boundary = "lifeastro-" + UUID.randomUUID();
        ByteArrayOutputStream body = new ByteArrayOutputStream();
        field(body, boundary, "paperWidth", Js.s(o.paperWidthInches()));
        field(body, boundary, "paperHeight", Js.s(o.paperHeightInches()));
        field(body, boundary, "marginTop", Js.s(o.marginTopInches()));
        field(body, boundary, "marginBottom", Js.s(o.marginBottomInches()));
        field(body, boundary, "marginLeft", Js.s(o.marginLeftInches()));
        field(body, boundary, "marginRight", Js.s(o.marginRightInches()));
        field(body, boundary, "preferCssPageSize", Boolean.toString(o.preferCssPageSize()));
        field(body, boundary, "printBackground", Boolean.toString(o.printBackground()));
        field(body, boundary, "landscape", "false"); // already in paperWidth and paperHeight
        field(body, boundary, "scale", Js.s(o.scale()));
        file(body, boundary, "index.html", PrintCss.appliedTo(html, o));
        if (o.displayHeaderFooter()) {
            file(body, boundary, "header.html", document(o.headerTemplate()));
            file(body, boundary, "footer.html", document(o.footerTemplate()));
        }
        write(body, "--" + boundary + "--\r\n");

        Duration timeout = o.timeout().plus(o.printTimeout());
        HttpRequest.Builder request = HttpRequest.newBuilder(endpoint)
                .version(HttpClient.Version.HTTP_1_1)
                .timeout(timeout)
                .POST(HttpRequest.BodyPublishers.ofByteArray(body.toByteArray()));
        headers.forEach(request::setHeader);
        request.setHeader("Content-Type", "multipart/form-data; boundary=" + boundary);

        HttpClient client = http != null ? http : Http.CLIENT;
        HttpResponse<byte[]> response = Pending.await(
                client.sendAsync(request.build(), HttpResponse.BodyHandlers.ofByteArray()),
                Pending.deadline(timeout), "the Gotenberg request to " + endpoint.getHost());
        if (response.statusCode() != 200) {
            String text = new String(response.body(), StandardCharsets.UTF_8);
            throw new PdfException("Gotenberg returned " + response.statusCode() + ": "
                    + text.substring(0, Math.min(500, text.length())));
        }
        return response.body();
    }

    private static void field(ByteArrayOutputStream body, String boundary, String name, String value) {
        write(body, "--" + boundary + "\r\nContent-Disposition: form-data; name=\"" + name + "\"\r\n\r\n"
                + value + "\r\n");
    }

    private static void file(ByteArrayOutputStream body, String boundary, String name, String html) {
        write(body, "--" + boundary + "\r\nContent-Disposition: form-data; name=\"files\"; filename=\"" + name
                + "\"\r\nContent-Type: text/html; charset=utf-8\r\n\r\n");
        write(body, html);
        write(body, "\r\n");
    }

    private static void write(ByteArrayOutputStream body, String text) {
        body.writeBytes(text.getBytes(StandardCharsets.UTF_8));
    }

    /** Gotenberg takes the header and footer as complete documents. */
    private static String document(String fragment) {
        return "<!doctype html><html><head><meta charset=\"utf-8\"></head><body style=\"margin:0\">"
                + fragment + "</body></html>";
    }

    /**
     * Refuses further calls with a {@link PdfException}. Calls already sent finish; the service
     * keeps running.
     */
    @Override
    public void close() {
        closed = true;
    }

    /** Builds a {@link GotenbergPdfEngine}. */
    public static final class Builder {
        private final String baseUrl;
        private final Map<String, String> headers = new LinkedHashMap<>();
        private HttpClient httpClient;

        private Builder(String baseUrl) {
            this.baseUrl = Objects.requireNonNull(baseUrl, "baseUrl");
        }

        /**
         * An extra request header, for example {@code Authorization} for basic auth.
         *
         * @param name  the name
         * @param value the value
         * @return this builder
         */
        public Builder header(String name, String value) {
            headers.put(Objects.requireNonNull(name, "name"), Objects.requireNonNull(value, "value"));
            return this;
        }

        /**
         * Your own HTTP client (proxy, TLS).
         *
         * @param value the client
         * @return this builder
         */
        public Builder httpClient(HttpClient value) {
            httpClient = value;
            return this;
        }

        /**
         * The engine.
         *
         * @return the engine
         * @throws IllegalArgumentException when the URL is not http(s)
         */
        public GotenbergPdfEngine build() {
            return new GotenbergPdfEngine(this);
        }
    }
}
