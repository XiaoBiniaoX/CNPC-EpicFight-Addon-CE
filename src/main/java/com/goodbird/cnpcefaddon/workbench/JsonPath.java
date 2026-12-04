package com.goodbird.cnpcefaddon.workbench;

import com.google.gson.*;
import java.util.*;

/** JSON pointer used by the inspector and native adapters; no game classes. */
public final class JsonPath {
    private JsonPath() {}

    public static String child(String path, String key) {
        return path + "/" + key.replace("~", "~0").replace("/", "~1");
    }

    public static JsonElement get(JsonElement root, String path) {
        if (path.isEmpty()) return root;
        for (String token : path.substring(1).split("/", -1)) {
            String key = token.replace("~1", "/").replace("~0", "~");
            root = root.isJsonArray() ? root.getAsJsonArray().get(Integer.parseInt(key)) : root.getAsJsonObject().get(key);
        }
        return root;
    }

    public static void set(JsonElement root, String path, JsonElement value) {
        int split = path.lastIndexOf('/');
        JsonElement parent = get(root, path.substring(0, split));
        String key = path.substring(split + 1).replace("~1", "/").replace("~0", "~");
        if (parent.isJsonArray()) parent.getAsJsonArray().set(Integer.parseInt(key), value);
        else parent.getAsJsonObject().add(key, value);
    }

    public static String text(JsonObject object, String key, String fallback) {
        JsonElement value = object.get(key);
        return value != null && value.isJsonPrimitive() ? value.getAsString() : fallback;
    }

    public static double number(JsonObject object, String key, double fallback) {
        JsonElement value = object.get(key);
        return value != null && value.isJsonPrimitive() && value.getAsJsonPrimitive().isNumber() ? value.getAsDouble() : fallback;
    }

    public static JsonObject object(JsonObject object, String key) {
        return object.has(key) && object.get(key).isJsonObject() ? object.getAsJsonObject(key) : new JsonObject();
    }

    public static JsonArray array(JsonObject object, String key) {
        return object.has(key) && object.get(key).isJsonArray() ? object.getAsJsonArray(key) : new JsonArray();
    }

    public static List<String> leaves(JsonElement value) {
        List<String> result = new ArrayList<>();
        collect(value, "", result);
        return result;
    }

    private static void collect(JsonElement value, String path, List<String> result) {
        if (value.isJsonObject()) value.getAsJsonObject().entrySet().forEach(e -> collect(e.getValue(), child(path, e.getKey()), result));
        else if (value.isJsonArray()) {
            for (int i = 0; i < value.getAsJsonArray().size(); i++) collect(value.getAsJsonArray().get(i), child(path, "" + i), result);
        } else result.add(path);
    }
}
