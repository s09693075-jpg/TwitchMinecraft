package ru.multitool.twitchmc;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;

import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.net.http.WebSocket;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CompletionStage;
import java.util.concurrent.ConcurrentLinkedDeque;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.ThreadLocalRandom;
import java.util.concurrent.atomic.AtomicBoolean;

public final class TwitchChat {

    public record Message(String author, String text, int color, Instant time) {
    }

    private static final int MAX_MESSAGES = 300;
    private static final String GQL_URL = "https://gql.twitch.tv/gql";
    private static final String WEB_CLIENT_ID = "kimne78kx3ncx6brgo4mv6wki5h1ko";
    private static final String IRC_URL = "wss://irc-ws.chat.twitch.tv:443";

    private static final ConcurrentLinkedDeque<Message> MESSAGES = new ConcurrentLinkedDeque<>();
    private static final ExecutorService EXECUTOR = Executors.newCachedThreadPool(runnable -> {
        Thread thread = new Thread(runnable, "twitchmc-worker");
        thread.setDaemon(true);
        return thread;
    });
    private static final AtomicBoolean CHECK_IN_FLIGHT = new AtomicBoolean(false);

    private static HttpClient http;
    private static volatile WebSocket socket;
    private static volatile String activeChannel = "";
    private static volatile boolean live;
    private static volatile String status = "канал не задан";
    private static volatile long lastCheckAt;
    private static volatile long lastConnectAt;
    private static volatile boolean connecting;
    private static final StringBuilder FRAMES = new StringBuilder();

    public static List<Message> messages(int maxLines, int hideAfterSeconds) {
        List<Message> snapshot = new ArrayList<>(MESSAGES);
        Instant threshold = hideAfterSeconds > 0 ? Instant.now().minusSeconds(hideAfterSeconds) : null;
        List<Message> result = new ArrayList<>();
        for (int i = snapshot.size() - 1; i >= 0 && result.size() < maxLines; i--) {
            Message message = snapshot.get(i);
            if (threshold == null || message.time().isAfter(threshold)) {
                result.add(0, message);
            }
        }
        return result;
    }

    public static boolean live() {
        return live;
    }

    public static String status() {
        return status;
    }

    public static String activeChannel() {
        return activeChannel;
    }

    public static void tick() {
        ModConfig config = ModConfig.get();
        String channel = config.normalizedChannel();

        if (!config.enabled || channel.isEmpty()) {
            if (!channel.isEmpty() || !activeChannel.isEmpty()) {
                reset(channel.isEmpty() ? "канал не задан" : "выключено в настройках");
            }
            if (channel.isEmpty()) {
                activeChannel = "";
            }
            return;
        }

        if (!channel.equals(activeChannel)) {
            reset("подключение к " + channel);
            activeChannel = channel;
            live = false;
            lastCheckAt = 0L;
        }

        long now = System.currentTimeMillis();
        if (now - lastCheckAt >= config.liveCheckSeconds * 1000L) {
            lastCheckAt = now;
            checkLive(channel);
        }

        if (live && socket == null && !connecting && now - lastConnectAt > 5000L) {
            lastConnectAt = now;
            connect(channel);
        }
    }

    public static void reset(String newStatus) {
        status = newStatus;
        live = false;
        activeChannel = "";
        lastCheckAt = 0L;
        disconnect();
        MESSAGES.clear();
    }

    private static void checkLive(String channel) {
        if (!CHECK_IN_FLIGHT.compareAndSet(false, true)) {
            return;
        }
        CompletableFuture.runAsync(() -> {
            try {
                boolean result = queryGql(channel);
                live = result;
                status = result ? "в эфире" : "не в эфире";
                if (!result) {
                    disconnect();
                    MESSAGES.clear();
                }
            } catch (Exception e) {
                boolean fallback = queryHtml(channel);
                live = fallback;
                status = fallback ? "в эфире" : "не в эфире (проверка по странице)";
                if (!fallback) {
                    disconnect();
                }
            } finally {
                CHECK_IN_FLIGHT.set(false);
            }
        }, EXECUTOR);
    }

    private static boolean queryGql(String channel) throws Exception {
        String body = "{\"query\":\"query($login:String!){user(login:$login){stream{id}}}\",\"variables\":{\"login\":\""
                + channel + "\"}}";
        HttpRequest request = HttpRequest.newBuilder(URI.create(GQL_URL))
                .timeout(Duration.ofSeconds(15))
                .header("Client-ID", WEB_CLIENT_ID)
                .header("Content-Type", "application/json")
                .POST(HttpRequest.BodyPublishers.ofString(body, StandardCharsets.UTF_8))
                .build();
        HttpResponse<String> response = http().send(request, HttpResponse.BodyHandlers.ofString(StandardCharsets.UTF_8));
        if (response.statusCode() != 200) {
            throw new IllegalStateException("GQL " + response.statusCode());
        }
        JsonObject root = JsonParser.parseString(response.body()).getAsJsonObject();
        JsonObject data = root.getAsJsonObject("data");
        if (data == null) {
            throw new IllegalStateException("GQL без данных");
        }
        JsonObject user = data.getAsJsonObject("user");
        if (user == null) {
            return false;
        }
        return user.has("stream") && !user.get("stream").isJsonNull();
    }

    private static boolean queryHtml(String channel) {
        try {
            HttpRequest request = HttpRequest.newBuilder(URI.create("https://www.twitch.tv/" + channel))
                    .timeout(Duration.ofSeconds(15))
                    .header("User-Agent", "Mozilla/5.0")
                    .GET()
                    .build();
            HttpResponse<String> response = http().send(request, HttpResponse.BodyHandlers.ofString(StandardCharsets.UTF_8));
            String body = response.body();
            return response.statusCode() == 200 && body.contains("\"isLiveBroadcast\":true");
        } catch (Exception e) {
            status = "ошибка проверки стрима";
            return false;
        }
    }

    private static void connect(String channel) {
        connecting = true;
        FRAMES.setLength(0);
        http().newWebSocketBuilder()
                .connectTimeout(Duration.ofSeconds(20))
                .buildAsync(URI.create(IRC_URL), new Listener())
                .whenComplete((webSocket, error) -> {
                    connecting = false;
                    if (error != null) {
                        status = "не удалось подключиться к чату";
                        TwitchMcClient.LOGGER.warn("Twitch IRC: {}", error.toString());
                        return;
                    }
                    socket = webSocket;
                    String nick = "justinfan" + ThreadLocalRandom.current().nextInt(10000, 99999);
                    send("CAP REQ :twitch.tv/tags twitch.tv/commands");
                    send("PASS SCHMOOPIIE");
                    send("NICK " + nick);
                    send("JOIN #" + channel);
                    status = "чат подключён";
                });
    }

    private static void send(String line) {
        WebSocket current = socket;
        if (current == null) {
            return;
        }
        try {
            current.sendText(line + "\r\n", true);
        } catch (Exception e) {
            TwitchMcClient.LOGGER.debug("Twitch IRC send failed", e);
        }
    }

    public static void disconnect() {
        WebSocket current = socket;
        socket = null;
        if (current != null) {
            try {
                current.sendClose(WebSocket.NORMAL_CLOSURE, "bye");
            } catch (Exception ignored) {
            }
        }
    }

    private static HttpClient http() {
        if (http == null) {
            http = HttpClient.newBuilder()
                    .connectTimeout(Duration.ofSeconds(15))
                    .followRedirects(HttpClient.Redirect.NORMAL)
                    .build();
        }
        return http;
    }

    private static void handleFrame(String frame) {
        String[] lines = frame.split("\r\n");
        for (String line : lines) {
            if (line.isEmpty()) {
                continue;
            }
            if (line.startsWith("PING")) {
                send("PONG :tmi.twitch.tv");
                continue;
            }
            if (line.contains("PRIVMSG")) {
                parsePrivmsg(line);
            }
        }
    }

    private static void parsePrivmsg(String line) {
        String author = "";
        int color = 0xFF9B59B6;
        String body = line;

        if (line.startsWith("@")) {
            int space = line.indexOf(' ');
            if (space > 0) {
                String tags = line.substring(1, space);
                body = line.substring(space + 1);
                for (String pair : tags.split(";")) {
                    int eq = pair.indexOf('=');
                    if (eq <= 0) {
                        continue;
                    }
                    String key = pair.substring(0, eq);
                    String value = pair.substring(eq + 1);
                    if (key.equals("display-name") && !value.isEmpty()) {
                        author = value;
                    } else if (key.equals("color") && value.startsWith("#") && value.length() == 7) {
                        try {
                            color = 0xFF000000 | Integer.parseInt(value.substring(1), 16);
                        } catch (NumberFormatException ignored) {
                        }
                    }
                }
            }
        }

        int split = body.indexOf(" :");
        if (split < 0) {
            return;
        }
        String text = body.substring(split + 2);
        if (author.isEmpty()) {
            int bang = body.indexOf('!');
            if (bang > 0) {
                author = body.substring(1, bang);
            } else {
                author = "viewer";
            }
        }

        MESSAGES.addLast(new Message(author, text, color, Instant.now()));
        while (MESSAGES.size() > MAX_MESSAGES) {
            MESSAGES.pollFirst();
        }
    }

    public static String statusLine() {
        String channel = activeChannel.isEmpty() ? "-" : activeChannel;
        return status + " (" + channel.toLowerCase(Locale.ROOT) + ")";
    }

    private static final class Listener implements WebSocket.Listener {
        private final StringBuilder buffer = new StringBuilder();

        @Override
        public void onOpen(WebSocket webSocket) {
            webSocket.request(1);
        }

        @Override
        public CompletionStage<?> onText(WebSocket webSocket, CharSequence data, boolean last) {
            buffer.append(data);
            if (last) {
                String frame = buffer.toString();
                buffer.setLength(0);
                handleFrame(frame);
            }
            webSocket.request(1);
            return null;
        }

        @Override
        public CompletionStage<?> onClose(WebSocket webSocket, int statusCode, String reason) {
            if (socket == webSocket) {
                socket = null;
            }
            return null;
        }

        @Override
        public void onError(WebSocket webSocket, Throwable error) {
            if (socket == webSocket) {
                socket = null;
            }
            TwitchMcClient.LOGGER.debug("Twitch IRC error", error);
        }
    }

    private TwitchChat() {
    }
}
