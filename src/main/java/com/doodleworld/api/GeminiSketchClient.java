package com.doodleworld.api;

import com.doodleworld.DoodleWorldMod;
import com.doodleworld.config.DoodleConfig;
import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;

import javax.imageio.ImageIO;
import java.awt.*;
import java.awt.image.BufferedImage;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.security.MessageDigest;
import java.time.Duration;
import java.util.Base64;
import java.util.Map;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ConcurrentHashMap;

public class GeminiSketchClient {
    private static final String DEFAULT_MODEL = "gemini-3.5-flash-lite";
    private static HttpClient httpClient;
    private static final Map<String, SketchResult> CACHE = new ConcurrentHashMap<>();

    private static final String ULTRA_SHORT_PROMPT =
            "Sketch->JSON only. t=i(item)|s(struct)|e(entity), id=mc_id, q=0-10, c=max 5 words RU, d=house|wall|bridge|tower, w=3-9, h=3-7";

    public record TestResult(boolean success, long latencyMs, String message) {}

    public static void init() {
        if (httpClient == null) {
            httpClient = HttpClient.newBuilder()
                    .connectTimeout(Duration.ofSeconds(10))
                    .build();
        }
    }

    public static void clearCache() {
        CACHE.clear();
    }

    public static CompletableFuture<TestResult> testConnectionAsync(String apiKey, String model) {
        init();
        return CompletableFuture.supplyAsync(() -> {
            if (apiKey == null || apiKey.isBlank()) {
                return new TestResult(false, 0, "Ключ пуст (будет работать оффлайн-режим)");
            }
            String cleanModel = (model == null || model.isBlank()) ? DEFAULT_MODEL : model.trim();
            long start = System.currentTimeMillis();
            try {
                JsonObject root = new JsonObject();
                JsonArray contents = new JsonArray();
                JsonObject content = new JsonObject();
                JsonArray parts = new JsonArray();
                JsonObject textPart = new JsonObject();
                textPart.addProperty("text", "OK");
                parts.add(textPart);
                content.add("parts", parts);
                contents.add(content);
                root.add("contents", contents);

                JsonObject genConfig = new JsonObject();
                genConfig.addProperty("maxOutputTokens", 5);
                root.add("generationConfig", genConfig);

                String url = "https://generativelanguage.googleapis.com/v1beta/models/" + cleanModel + ":generateContent?key=" + apiKey.trim();
                HttpRequest req = HttpRequest.newBuilder()
                        .uri(URI.create(url))
                        .timeout(Duration.ofSeconds(10))
                        .header("Content-Type", "application/json")
                        .POST(HttpRequest.BodyPublishers.ofString(root.toString()))
                        .build();

                HttpResponse<String> resp = httpClient.send(req, HttpResponse.BodyHandlers.ofString());
                long ms = System.currentTimeMillis() - start;
                if (resp.statusCode() == 200) {
                    return new TestResult(true, ms, "Подключено! (" + ms + " мс)");
                } else {
                    String err = "HTTP " + resp.statusCode();
                    try {
                        JsonObject j = JsonParser.parseString(resp.body()).getAsJsonObject();
                        if (j.has("error") && j.getAsJsonObject("error").has("message")) {
                            String m = j.getAsJsonObject("error").get("message").getAsString();
                            err += ": " + (m.length() > 48 ? m.substring(0, 48) + "..." : m);
                        }
                    } catch (Exception ignored) {
                    }
                    return new TestResult(false, ms, err);
                }
            } catch (Exception e) {
                long ms = System.currentTimeMillis() - start;
                return new TestResult(false, ms, "Нет связи: " + e.getClass().getSimpleName());
            }
        });
    }

    public static CompletableFuture<SketchResult> analyzeSketchAsync(byte[] rawPng, boolean worldMode) {
        init();
        return CompletableFuture.supplyAsync(() -> {
            try {
                byte[] compactPng = downscaleTo64Grayscale(rawPng);
                String hashKey = (worldMode ? "W:" : "I:") + perceptualHash16(compactPng);
                if (CACHE.containsKey(hashKey)) {
                    return CACHE.get(hashKey);
                }

                String apiKey = DoodleConfig.get().geminiApiKey;
                if (apiKey == null || apiKey.isBlank()) {
                    SketchResult fallback = offlineHeuristic(compactPng, worldMode);
                    CACHE.put(hashKey, fallback);
                    return fallback;
                }

                String b64 = Base64.getEncoder().encodeToString(compactPng);
                String modeHint = worldMode ? " Mode:structure." : " Mode:item.";
                JsonObject body = buildGeminiPayload(b64, ULTRA_SHORT_PROMPT + modeHint);

                String model = DoodleConfig.get().model;
                if (model == null || model.isBlank()) model = DEFAULT_MODEL;
                String url = "https://generativelanguage.googleapis.com/v1beta/models/" + model.trim() + ":generateContent?key=" + apiKey.trim();

                HttpRequest req = HttpRequest.newBuilder()
                        .uri(URI.create(url))
                        .timeout(Duration.ofSeconds(15))
                        .header("Content-Type", "application/json")
                        .POST(HttpRequest.BodyPublishers.ofString(body.toString()))
                        .build();

                HttpResponse<String> resp = httpClient.send(req, HttpResponse.BodyHandlers.ofString());
                if (resp.statusCode() == 200) {
                    SketchResult parsed = parseGeminiResponse(resp.body(), worldMode);
                    CACHE.put(hashKey, parsed);
                    return parsed;
                } else {
                    DoodleWorldMod.LOGGER.warn("Gemini API status {}: {}", resp.statusCode(), resp.body());
                    return offlineHeuristic(compactPng, worldMode);
                }
            } catch (Exception e) {
                DoodleWorldMod.LOGGER.error("Gemini sketch analysis error", e);
                return new SketchResult(worldMode ? "s" : "i", "stick", 3, "Карандаш чихнул...", "extrude", 5, 4);
            }
        });
    }

    private static JsonObject buildGeminiPayload(String base64Png, String prompt) {
        JsonObject root = new JsonObject();
        JsonArray contents = new JsonArray();
        JsonObject content = new JsonObject();
        JsonArray parts = new JsonArray();

        JsonObject textPart = new JsonObject();
        textPart.addProperty("text", prompt);
        parts.add(textPart);

        JsonObject inlineData = new JsonObject();
        inlineData.addProperty("mime_type", "image/png");
        inlineData.addProperty("data", base64Png);
        JsonObject imgPart = new JsonObject();
        imgPart.add("inline_data", inlineData);
        parts.add(imgPart);

        content.add("parts", parts);
        contents.add(content);
        root.add("contents", contents);

        // No deprecated temperature/top_p so Gemini 3.5+ and Gemini 4 models accept requests cleanly
        JsonObject genConfig = new JsonObject();
        genConfig.addProperty("maxOutputTokens", 80);
        genConfig.addProperty("responseMimeType", "application/json");
        root.add("generationConfig", genConfig);

        return root;
    }

    private static SketchResult parseGeminiResponse(String jsonBody, boolean worldMode) {
        JsonObject root = JsonParser.parseString(jsonBody).getAsJsonObject();
        String text = root.getAsJsonArray("candidates")
                .get(0).getAsJsonObject()
                .getAsJsonObject("content")
                .getAsJsonArray("parts")
                .get(0).getAsJsonObject()
                .get("text").getAsString().trim();

        if (text.startsWith("```")) {
            text = text.replaceAll("^```[a-zA-Z]*\n?", "").replaceAll("```$", "").trim();
        }

        JsonObject obj = JsonParser.parseString(text).getAsJsonObject();
        String t = obj.has("t") ? obj.get("t").getAsString() : (worldMode ? "s" : "i");
        String id = obj.has("id") ? obj.get("id").getAsString().replace("minecraft:", "") : "iron_sword";
        int q = obj.has("q") ? Math.max(0, Math.min(10, obj.get("q").getAsInt())) : 5;
        String c = obj.has("c") ? obj.get("c").getAsString() : "Интересная каракуля!";
        String d = obj.has("d") ? obj.get("d").getAsString() : "extrude";
        int w = obj.has("w") ? Math.max(3, Math.min(9, obj.get("w").getAsInt())) : 5;
        int h = obj.has("h") ? Math.max(3, Math.min(7, obj.get("h").getAsInt())) : 4;
        return new SketchResult(t, id, q, c, d, w, h);
    }

    public static byte[] downscaleTo64Grayscale(byte[] rawPng) throws Exception {
        BufferedImage src = ImageIO.read(new ByteArrayInputStream(rawPng));
        BufferedImage dst = new BufferedImage(64, 64, BufferedImage.TYPE_BYTE_GRAY);
        Graphics2D g = dst.createGraphics();
        g.setColor(Color.WHITE);
        g.fillRect(0, 0, 64, 64);
        g.setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_BILINEAR);
        g.drawImage(src, 0, 0, 64, 64, null);
        g.dispose();

        for (int y = 0; y < 64; y++) {
            for (int x = 0; x < 64; x++) {
                int lum = dst.getRGB(x, y) & 0xFF;
                dst.setRGB(x, y, lum < 160 ? 0xFF000000 : 0xFFFFFFFF);
            }
        }
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        ImageIO.write(dst, "png", out);
        return out.toByteArray();
    }

    private static String perceptualHash16(byte[] png64) throws Exception {
        BufferedImage src = ImageIO.read(new ByteArrayInputStream(png64));
        BufferedImage small = new BufferedImage(16, 16, BufferedImage.TYPE_BYTE_GRAY);
        Graphics2D g = small.createGraphics();
        g.drawImage(src, 0, 0, 16, 16, null);
        g.dispose();

        byte[] bits = new byte[256];
        for (int y = 0; y < 16; y++) {
            for (int x = 0; x < 16; x++) {
                bits[y * 16 + x] = (byte) ((small.getRGB(x, y) & 0xFF) < 200 ? 1 : 0);
            }
        }
        MessageDigest md = MessageDigest.getInstance("SHA-256");
        return Base64.getEncoder().encodeToString(md.digest(bits));
    }

    private static SketchResult offlineHeuristic(byte[] png64, boolean worldMode) throws Exception {
        BufferedImage img = ImageIO.read(new ByteArrayInputStream(png64));
        int minX = 64, maxX = 0, minY = 64, maxY = 0, dark = 0;
        for (int y = 0; y < 64; y++) {
            for (int x = 0; x < 64; x++) {
                if ((img.getRGB(x, y) & 0xFF) < 128) {
                    dark++;
                    if (x < minX) minX = x;
                    if (x > maxX) maxX = x;
                    if (y < minY) minY = y;
                    if (y > maxY) maxY = y;
                }
            }
        }
        if (dark < 20) {
            return new SketchResult("i", "stick", 0, "Пустой лист! Каракуля злится!", "extrude", 5, 4);
        }
        int bw = Math.max(1, maxX - minX);
        int bh = Math.max(1, maxY - minY);
        float ratio = (float) bw / bh;
        int quality = Math.min(9, Math.max(3, dark / 45));

        if (worldMode) {
            if (ratio > 1.8f) return new SketchResult("s", "bridge", quality, "Оффлайн: похоже на мост!", "bridge", 7, 3);
            if (ratio < 0.6f) return new SketchResult("s", "tower", quality, "Оффлайн: высокая башня!", "tower", 4, 7);
            if (dark > 220) return new SketchResult("s", "house", quality, "Оффлайн: уютный бумажный дом!", "house", 5, 4);
            return new SketchResult("s", "extrude", quality, "Оффлайн: выдавил твой рисунок!", "extrude", 5, 4);
        } else {
            if (ratio < 0.55f) return new SketchResult("i", "iron_sword", quality, "Оффлайн: похоже на меч!", "extrude", 5, 4);
            if (ratio > 1.5f) return new SketchResult("i", "bread", quality, "Оффлайн: выглядит съедобно!", "extrude", 5, 4);
            if (dark > 260) return new SketchResult("i", "shield", quality, "Оффлайн: крепкий щит!", "extrude", 5, 4);
            return new SketchResult("i", "iron_pickaxe", quality, "Оффлайн: копать пойдёт!", "extrude", 5, 4);
        }
    }
}
