package com.doodleworld.api;

import com.doodleworld.DoodleWorldMod;
import com.doodleworld.config.DoodleConfig;
import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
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
import java.util.Locale;
import java.util.Map;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ConcurrentHashMap;

public class GeminiSketchClient {
    private static final String DEFAULT_MODEL = "gemini-3.5-flash-lite";
    private static HttpClient httpClient;
    private static final Map<String, SketchResult> CACHE = new ConcurrentHashMap<>();

    private static final String ITEM_PROMPT =
            "You are a strict, honest art critic judging a hand-drawn Minecraft sketch. Return valid JSON ONLY with integer q (0 to 10): " +
            "{\"t\":\"i\",\"id\":\"iron_sword\",\"q\":5,\"c\":\"Короткий комментарий на русском\"}. " +
            "GRADING (BE STRICT): q=0 total scribble; q=1..3 sloppy; q=4..6 normal sketch; q=7..8 neat detailed; q=9..10 rare masterpiece. " +
            "Examples of id: iron_sword, iron_pickaxe, iron_axe, iron_shovel, bow, shield, apple, bread, torch, bucket, chest, furnace, crafting_table, anvil, barrel, enchanting_table, red_bed, oak_boat, compass, clock, ladder, doodle_block (square/cube), paper_airplane (paper plane), diamond.";

    private static final String WORLD_PROMPT =
            "You are a strict, honest art critic judging a hand-drawn sketch to place in a Minecraft world. Return valid JSON ONLY with integer w, h, q: " +
            "{\"t\":\"s\",\"d\":\"house\",\"id\":\"\",\"w\":7,\"h\":6,\"q\":5,\"c\":\"Короткий комментарий на русском\"}. " +
            "TYPE RULES: " +
            "1) t=\"f\" for a person, character, smiley face, pet, animal, golem, or friendly creature. " +
            "2) t=\"b\" for a single functional block to stick on a wall/floor: chest, furnace, crafting_table, barrel, anvil, enchanting_table, red_bed, torch (put id in \"id\"). " +
            "3) t=\"s\" for structures, set \"d\" to one of: block (a simple square/cube/block), house, tower, bridge, castle, pyramid, arch, gazebo, stairs, well, tree, wall, fence, door_tunnel, ladder, extrude. " +
            "ORIENTATION RULE: vertical elongated path/lines/rails (taller than wide) = bridge; horizontal elongated rails with rungs (wider than tall) = ladder. " +
            "GRADING (BE STRICT): q=0 total scribble; q=1..3 simple/minimal; q=4..7 normal; q=8..10 detailed masterpiece.";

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
                genConfig.addProperty("maxOutputTokens", 16);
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
                byte[] cleanPng = normalize128Grayscale(rawPng);
                String hashKey = (worldMode ? "W:" : "I:") + perceptualHash16(cleanPng);
                if (CACHE.containsKey(hashKey)) {
                    return CACHE.get(hashKey);
                }

                String apiKey = DoodleConfig.get().geminiApiKey;
                if (apiKey == null || apiKey.isBlank()) {
                    SketchResult fallback = offlineHeuristic(cleanPng, worldMode);
                    CACHE.put(hashKey, fallback);
                    return fallback;
                }

                String b64 = Base64.getEncoder().encodeToString(cleanPng);
                String prompt = worldMode ? WORLD_PROMPT : ITEM_PROMPT;
                JsonObject body = buildGeminiPayload(b64, prompt);

                String model = DoodleConfig.get().model;
                if (model == null || model.isBlank()) model = DEFAULT_MODEL;
                String url = "https://generativelanguage.googleapis.com/v1beta/models/" + model.trim() + ":generateContent?key=" + apiKey.trim();

                HttpRequest req = HttpRequest.newBuilder()
                        .uri(URI.create(url))
                        .timeout(Duration.ofSeconds(18))
                        .header("Content-Type", "application/json")
                        .POST(HttpRequest.BodyPublishers.ofString(body.toString()))
                        .build();

                HttpResponse<String> resp = httpClient.send(req, HttpResponse.BodyHandlers.ofString());
                if (resp.statusCode() == 200) {
                    float aspectRatio = computeAspectRatio(cleanPng);
                    SketchResult parsed = parseGeminiResponse(resp.body(), worldMode, aspectRatio);
                    CACHE.put(hashKey, parsed);
                    return parsed;
                } else {
                    DoodleWorldMod.LOGGER.warn("Gemini API HTTP {}: {}", resp.statusCode(), resp.body());
                    SketchResult fb = offlineHeuristic(cleanPng, worldMode);
                    return new SketchResult(fb.type(), fb.id(), fb.quality(),
                            "API " + resp.statusCode() + " -> " + fb.comment(),
                            fb.structType(), fb.width(), fb.height());
                }
            } catch (Exception e) {
                DoodleWorldMod.LOGGER.error("Gemini sketch analysis error", e);
                String shortMsg = e.getMessage() != null ? e.getMessage() : e.getClass().getSimpleName();
                if (shortMsg.length() > 36) shortMsg = shortMsg.substring(0, 36);
                return new SketchResult(worldMode ? "s" : "i", "stick", 0,
                        "Ошибка API: " + shortMsg, "extrude", 5, 4);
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

        // Generous maxOutputTokens so reasoning/thinking models never truncate the JSON!
        JsonObject genConfig = new JsonObject();
        genConfig.addProperty("maxOutputTokens", 600);
        genConfig.addProperty("responseMimeType", "application/json");
        root.add("generationConfig", genConfig);

        return root;
    }

    private static SketchResult parseGeminiResponse(String jsonBody, boolean worldMode, float aspectRatio) {
        JsonObject root = JsonParser.parseString(jsonBody).getAsJsonObject();
        JsonArray candidates = root.getAsJsonArray("candidates");
        if (candidates == null || candidates.isEmpty()) {
            throw new IllegalStateException("Пустой ответ от модели");
        }
        JsonObject firstCand = candidates.get(0).getAsJsonObject();
        if (!firstCand.has("content")) {
            throw new IllegalStateException("Ответ заблокирован фильтром");
        }
        JsonArray parts = firstCand.getAsJsonObject("content").getAsJsonArray("parts");

        String text = "";
        for (int i = parts.size() - 1; i >= 0; i--) {
            JsonObject p = parts.get(i).getAsJsonObject();
            if (p.has("text") && (!p.has("thought") || !p.get("thought").getAsBoolean())) {
                text = p.get("text").getAsString().trim();
                break;
            }
        }
        if (text.isEmpty() && !parts.isEmpty() && parts.get(0).getAsJsonObject().has("text")) {
            text = parts.get(0).getAsJsonObject().get("text").getAsString().trim();
        }

        int start = text.indexOf('{');
        int end = text.lastIndexOf('}');
        if (start >= 0 && end > start) {
            text = text.substring(start, end + 1);
        }

        JsonObject obj = JsonParser.parseString(text).getAsJsonObject();
        String rawT = safeStr(obj, "t", worldMode ? "s" : "i").toLowerCase(Locale.ROOT).trim();
        String rawId = safeStr(obj, "id", "");
        String rawD = safeStr(obj, "d", "");
        int q = Math.max(0, Math.min(10, safeInt(obj, "q", 5)));
        String c = safeStr(obj, "c", "Готово!");
        int w = Math.max(5, Math.min(15, safeInt(obj, "w", 7)));
        int h = Math.max(4, Math.min(15, safeInt(obj, "h", 6)));

        String structType = normalizeStructureType(rawD, rawId);
        // Enforce user's orientation rule: vertical -> bridge, horizontal -> ladder!
        if ("bridge".equals(structType) || "ladder".equals(structType)) {
            if (aspectRatio < 0.88f) {
                structType = "bridge";
            } else if (aspectRatio > 1.12f) {
                structType = "ladder";
            }
        }
        String itemId = normalizeItemId(rawId);

        String t;
        if (rawT.startsWith("f") || rawT.startsWith("e")) {
            t = "f";
        } else if (rawT.startsWith("b")) {
            t = "b";
        } else if (worldMode) {
            if ("ladder".equals(structType) || "stairs".equals(structType)) {
                t = "s";
            } else {
                t = isPlaceableBlockId(itemId) ? "b" : "s";
            }
        } else {
            t = "i";
        }

        return new SketchResult(t, itemId, q, c, structType, w, h);
    }

    private static String safeStr(JsonObject obj, String key, String def) {
        if (!obj.has(key)) return def;
        JsonElement el = obj.get(key);
        if (el == null || el.isJsonNull()) return def;
        try {
            return el.getAsString();
        } catch (Exception e) {
            return def;
        }
    }

    private static int safeInt(JsonObject obj, String key, int def) {
        if (!obj.has(key)) return def;
        JsonElement el = obj.get(key);
        if (el == null || el.isJsonNull()) return def;
        try {
            return (int) Math.round(el.getAsDouble());
        } catch (Exception e) {
            try {
                String s = el.getAsString().replaceAll("[^0-9-].*$", "");
                return s.isEmpty() ? def : Integer.parseInt(s);
            } catch (Exception ignored) {
                return def;
            }
        }
    }

    public static boolean isPlaceableBlockId(String id) {
        return switch (id) {
            case "chest", "furnace", "crafting_table", "barrel", "red_bed", "torch",
                 "soul_torch", "anvil", "enchanting_table", "campfire", "doodle_chest", "doodle_furnace" -> true;
            default -> false;
        };
    }

    private static String normalizeStructureType(String d, String id) {
        String s = (d + " " + id).toLowerCase(Locale.ROOT);
        if (s.equals("block") || s.equals("cube") || s.equals("square") || s.contains("doodle_block") || s.contains("блок") || s.contains("куб") || s.contains("квадрат")) return "block";
        if (s.contains("ladder") || s.contains("лестниц") || s.contains("стремянк")) return "ladder";
        if (s.contains("stair") || s.contains("ступен")) return "stairs";
        if (s.contains("castle") || s.contains("fort") || s.contains("замок") || s.contains("крепост")) return "castle";
        if (s.contains("pyramid") || s.contains("пирамид")) return "pyramid";
        if (s.contains("gazebo") || s.contains("pavilion") || s.contains("беседк") || s.contains("навес")) return "gazebo";
        if (s.contains("arch") || s.contains("gate") || s.contains("арк") || s.contains("ворот")) return "arch";
        if (s.contains("well") || s.contains("колод")) return "well";
        if (s.contains("tree") || s.contains("дерев")) return "tree";
        if (s.contains("house") || s.contains("home") || s.contains("cabin") || s.contains("дом")) return "house";
        if (s.contains("tower") || s.contains("башн")) return "tower";
        if (s.contains("bridge") || s.contains("road") || s.contains("мост")) return "bridge";
        if (s.contains("fence") || s.contains("railing") || s.contains("забор")) return "fence";
        if (s.contains("wall") || s.contains("стен")) return "wall";
        if (s.contains("door") || s.contains("двер")) return "door_tunnel";
        return "extrude";
    }

    private static String normalizeItemId(String raw) {
        if (raw == null || raw.isBlank()) return "iron_sword";
        String s = raw.toLowerCase(Locale.ROOT).trim()
                .replace("minecraft:", "")
                .replace(" ", "_");
        return switch (s) {
            case "sword", "меч", "blade" -> "iron_sword";
            case "pickaxe", "pick", "кирка" -> "iron_pickaxe";
            case "axe", "топор" -> "iron_axe";
            case "shovel", "spade", "лопата" -> "iron_shovel";
            case "hoe", "мотыга" -> "iron_hoe";
            case "helmet", "шлем" -> "iron_helmet";
            case "chestplate", "armor", "броня" -> "iron_chestplate";
            case "leggings", "штаны" -> "iron_leggings";
            case "boots", "ботинки" -> "iron_boots";
            case "bed", "кровать" -> "red_bed";
            case "boat", "лодка" -> "oak_boat";
            case "door", "дверь" -> "oak_door";
            case "chest", "сундук", "box", "коробка" -> "chest";
            case "furnace", "печь", "печка" -> "furnace";
            case "workbench", "верстак" -> "crafting_table";
            case "anvil", "наковальня" -> "anvil";
            case "barrel", "бочка" -> "barrel";
            case "enchantment_table", "стол_чар" -> "enchanting_table";
            case "ladder", "лестница" -> "ladder";
            case "block", "cube", "square", "блок", "куб", "квадрат" -> "doodle_block";
            case "airplane", "plane", "paper_plane", "paper_airplane", "самолёт", "самолет", "самолётик", "самолетик" -> "paper_airplane";
            case "bucket", "ведро" -> "bucket";
            case "torch", "факел" -> "torch";
            case "compass", "компас" -> "compass";
            case "clock", "часы" -> "clock";
            case "food", "meat", "еда" -> "cooked_beef";
            case "wood", "log", "дерево" -> "oak_log";
            case "planks", "доски" -> "oak_planks";
            case "water", "вода" -> "water_bucket";
            case "lava", "лава" -> "lava_bucket";
            default -> s;
        };
    }

    public static byte[] normalize128Grayscale(byte[] rawPng) throws Exception {
        BufferedImage src = ImageIO.read(new ByteArrayInputStream(rawPng));
        BufferedImage dst = new BufferedImage(128, 128, BufferedImage.TYPE_BYTE_GRAY);
        Graphics2D g = dst.createGraphics();
        g.setColor(Color.WHITE);
        g.fillRect(0, 0, 128, 128);
        g.setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_BILINEAR);
        g.drawImage(src, 0, 0, 128, 128, null);
        g.dispose();

        for (int y = 0; y < 128; y++) {
            for (int x = 0; x < 128; x++) {
                int lum = dst.getRGB(x, y) & 0xFF;
                dst.setRGB(x, y, lum < 170 ? 0xFF000000 : 0xFFFFFFFF);
            }
        }
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        ImageIO.write(dst, "png", out);
        return out.toByteArray();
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
                dst.setRGB(x, y, lum < 170 ? 0xFF000000 : 0xFFFFFFFF);
            }
        }
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        ImageIO.write(dst, "png", out);
        return out.toByteArray();
    }

    private static String perceptualHash16(byte[] png) throws Exception {
        BufferedImage src = ImageIO.read(new ByteArrayInputStream(png));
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

    private static float computeAspectRatio(byte[] png128) {
        try {
            BufferedImage img = ImageIO.read(new ByteArrayInputStream(png128));
            int minX = 128, maxX = 0, minY = 128, maxY = 0;
            for (int y = 0; y < 128; y++) {
                for (int x = 0; x < 128; x++) {
                    if ((img.getRGB(x, y) & 0xFF) < 128) {
                        if (x < minX) minX = x;
                        if (x > maxX) maxX = x;
                        if (y < minY) minY = y;
                        if (y > maxY) maxY = y;
                    }
                }
            }
            if (maxX <= minX || maxY <= minY) return 1.0f;
            return (float) (maxX - minX) / Math.max(1, maxY - minY);
        } catch (Exception e) {
            return 1.0f;
        }
    }

    private static SketchResult offlineHeuristic(byte[] png128, boolean worldMode) throws Exception {
        BufferedImage img = ImageIO.read(new ByteArrayInputStream(png128));
        int minX = 128, maxX = 0, minY = 128, maxY = 0, dark = 0;
        for (int y = 0; y < 128; y++) {
            for (int x = 0; x < 128; x++) {
                if ((img.getRGB(x, y) & 0xFF) < 128) {
                    dark++;
                    if (x < minX) minX = x;
                    if (x > maxX) maxX = x;
                    if (y < minY) minY = y;
                    if (y > maxY) maxY = y;
                }
            }
        }
        if (dark < 40) {
            return new SketchResult("i", "stick", 0, "Пустой лист! Каракуля злится!", "extrude", 5, 4);
        }
        int bw = Math.max(1, maxX - minX);
        int bh = Math.max(1, maxY - minY);
        float ratio = (float) bw / bh;
        int quality = Math.min(6, Math.max(3, dark / 350));

        if (worldMode) {
            if (ratio < 0.72f) return new SketchResult("s", "bridge", quality, "Оффлайн: мост!", "bridge", 9, 3);
            if (ratio > 1.45f) return new SketchResult("s", "ladder", quality, "Оффлайн: лестница!", "ladder", 3, 8);
            if (ratio >= 0.82f && ratio <= 1.22f && dark < 1600) return new SketchResult("s", "block", quality, "Оффлайн: бумажный блок!", "block", 1, 1);
            return new SketchResult("s", "extrude", quality, "Оффлайн: твоя фигура!", "extrude", 7, 7);
        } else {
            if (ratio < 0.6f) return new SketchResult("i", "iron_sword", quality, "Оффлайн: меч!", "extrude", 5, 4);
            if (ratio > 1.5f) return new SketchResult("i", "bread", quality, "Оффлайн: хлеб!", "extrude", 5, 4);
            return new SketchResult("i", "iron_pickaxe", quality, "Оффлайн: кирка!", "extrude", 5, 4);
        }
    }
}
