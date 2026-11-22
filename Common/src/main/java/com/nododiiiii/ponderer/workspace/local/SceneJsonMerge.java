package com.nododiiiii.ponderer.workspace.local;

import com.google.gson.*;
import com.nododiiiii.ponderer.scene.*;
import java.util.*;
import java.util.function.Consumer;

/** Three-way merge of the editor's normalized scene and the latest file. */
final class SceneJsonMerge {
    private SceneJsonMerge() {}
    private static final Gson PRETTY = new GsonBuilder().setPrettyPrinting().disableHtmlEscaping().serializeNulls().create();

    record Document(DslScene scene, String json) {}

    static Document prepare(DslScene base, DslScene edited, String current, Consumer<DslScene> normalize) {
        var raw = JsonParser.parseString(current);
        var disk = SceneCodec.decode(current);
        if (disk == null || !base.id.equals(disk.id) || !Objects.equals(base.pack, disk.pack) || disk.runtimeSource != null)
            throw conflict("/id or /pack");
        normalize.accept(disk);
        var diskJson = JsonParser.parseString(SceneCodec.encode(disk));
        retainUnknown(diskJson, raw);
        var local = JsonParser.parseString(SceneCodec.encode(edited));
        var merged = merge("", JsonParser.parseString(SceneCodec.encode(base)), local, diskJson, raw);
        if (merged.equals(local)) return new Document(edited, SceneCodec.pretty(edited));
        var json = PRETTY.toJson(merged);
        var saved = SceneCodec.decode(json);
        // Keep the step objects used by the clipboard when only opaque fields differed.
        return new Document(JsonParser.parseString(SceneCodec.encode(saved)).equals(local) ? edited : saved, json);
    }

    static JsonElement merge(String path, JsonElement base, JsonElement edited, JsonElement disk, JsonElement rawDisk) {
        if (Objects.equals(edited, base) || Objects.equals(edited, disk)) return disk;
        if (Objects.equals(disk, base) || (base == null && disk instanceof JsonNull)) return edited;
        if (base instanceof JsonObject b && edited instanceof JsonObject e && disk instanceof JsonObject d) {
            var result = new JsonObject();
            var keys = new LinkedHashSet<>(d.keySet());
            keys.addAll(e.keySet());
            for (String key : keys) {
                JsonElement raw = rawDisk instanceof JsonObject object ? object.get(key) : null;
                JsonElement value = merge(path + "/" + key, b.get(key), e.get(key), d.get(key), raw);
                if (value != null) result.add(key, value);
            }
            return result;
        }
        if ((path.endsWith("/steps") || path.equals("/scenes")) && base instanceof JsonArray b
            && edited instanceof JsonArray e && disk instanceof JsonArray d && rawDisk instanceof JsonArray raw) {
            var before = byId(b, path);
            var ours = byId(e, path);
            var theirs = byId(d, path);
            // An index-derived legacy ID cannot identify a step after a handwritten reorder.
            var original = byId(raw, path);
            if (!original.keySet().equals(theirs.keySet())) throw conflict(path);
            var entries = new LinkedHashMap<String, JsonElement>();
            var ids = new LinkedHashSet<>(theirs.keySet());
            ids.addAll(ours.keySet());
            for (String id : ids) {
                var value = merge(path + "[" + id + "]", before.get(id), ours.get(id), theirs.get(id), original.get(id));
                if (value != null) entries.put(id, value);
            }
            var baseOrder = before.keySet().stream().filter(entries::containsKey).toList();
            var editedOrder = ours.keySet().stream().filter(entries::containsKey).toList();
            var diskOrder = theirs.keySet().stream().filter(entries::containsKey).toList();
            List<String> order;
            if (editedOrder.equals(baseOrder) || editedOrder.equals(diskOrder)) order = diskOrder;
            else if (diskOrder.equals(baseOrder)) order = editedOrder;
            else throw conflict(path + " (order)");
            var result = new JsonArray();
            for (String id : order) result.add(entries.get(id));
            return result;
        }
        throw conflict(path);
    }

    private static Map<String, JsonElement> byId(JsonArray array, String path) {
        var result = new LinkedHashMap<String, JsonElement>();
        for (var element : array) {
            if (!(element instanceof JsonObject object) || !(object.get("id") instanceof JsonPrimitive id)
                || !id.isString() || id.getAsString().isBlank() || result.put(id.getAsString(), element) != null)
                throw conflict(path);
        }
        return result;
    }

    static IllegalArgumentException conflict(String path) {
        return new IllegalArgumentException(path);
    }

    /** Keep extra disk fields alongside the defaults supplied by the scene codec. */
    static void retainUnknown(JsonElement normalized, JsonElement raw) {
        if (normalized instanceof JsonObject target && raw instanceof JsonObject source) {
            for (var entry : source.entrySet()) {
                if (target.has(entry.getKey())) retainUnknown(target.get(entry.getKey()), entry.getValue());
                else target.add(entry.getKey(), entry.getValue());
            }
        } else if (normalized instanceof JsonArray target && raw instanceof JsonArray source && target.size() == source.size()) {
            for (int i = 0; i < target.size(); i++) retainUnknown(target.get(i), source.get(i));
        }
    }
}
