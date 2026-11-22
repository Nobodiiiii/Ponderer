package com.nododiiiii.ponderer.application;

import com.google.gson.*;
import com.nododiiiii.ponderer.application.api.SaveOutcome;
import com.nododiiiii.ponderer.exporter.*;
import com.nododiiiii.ponderer.runtime.api.*;
import com.nododiiiii.ponderer.scene.*;
import com.nododiiiii.ponderer.workspace.api.WorkspaceResults.LocalSaveResult;
import com.nododiiiii.ponderer.platform.PondererServices;
import java.io.*;
import java.nio.charset.StandardCharsets;
import java.nio.file.*;
import java.util.*;

/**
 * Local source-project bindings persist; scene replacements and editor revisions are session-local.
 * All entry points run on the client thread. Opening a project never activates uncompiled source.
 */
public final class JavaSceneWorkspace {
    private static final Gson GSON = new GsonBuilder().setPrettyPrinting().disableHtmlEscaping().create();
    private static final Map<String, Path> PROJECTS = new LinkedHashMap<>();
    private static final Map<String, Source> SOURCES = new LinkedHashMap<>();
    private static long revision;
    private static boolean loaded;
    private JavaSceneWorkspace() {}
    private static final class Source {
        final Path root, file;
        final String relative;
        long revision = ++JavaSceneWorkspace.revision;
        final long bindingRevision = revision;
        DslScene published;
        Source(Path root, Path file, String relative) {
            this.root = root; this.file = file; this.relative = relative;
        }
    }
    private static Path preferences() {
        return PondererServices.PLATFORM.getConfigDir().resolve("ponderer/java-projects.properties");
    }
    private static void load() {
        if (loaded) return;
        loaded = true;
        if (!Files.isRegularFile(preferences())) return;
        Properties properties = new Properties();
        try (Reader reader = Files.newBufferedReader(preferences())) {
            properties.load(reader);
            properties.forEach((key, value) -> PROJECTS.put(key.toString(), Path.of(value.toString()).toAbsolutePath().normalize()));
        } catch (Exception error) { com.mojang.logging.LogUtils.getLogger().warn("Cannot read Java project bindings", error); }
    }
    private static JavaModuleExportManifest manifest(Path root) throws IOException {
        try (Reader reader = Files.newBufferedReader(root.resolve(".ponderer-export/manifest.json"))) {
            return parseManifest(reader);
        }
    }
    private static JavaModuleExportManifest parseManifest(Reader reader) throws IOException {
        var manifest = GSON.fromJson(reader, JavaModuleExportManifest.class);
        if (manifest == null || !JavaModuleExportRequest.Mode.JAVA_LIB.name().equals(manifest.mode)
            || manifest.modId == null || manifest.scenes == null)
            throw new IOException("The target must contain a Java + Lib export manifest");
        return manifest;
    }
    public static void bind(Path project) throws IOException {
        load();
        Path root = project.toRealPath();
        var manifest = manifest(root);
        Path previous = PROJECTS.put(manifest.modId, root);
        try {
            Properties properties = new Properties();
            PROJECTS.forEach((namespace, path) -> properties.setProperty(namespace, path.toString()));
            StringWriter text = new StringWriter();
            properties.store(text, "Ponderer local Java source projects; no scene content is stored here");
            replace(preferences(), text.toString());
        } catch (IOException error) {
            if (previous == null) PROJECTS.remove(manifest.modId); else PROJECTS.put(manifest.modId, previous);
            throw error;
        }
        if (!root.equals(previous)) SOURCES.entrySet().removeIf(entry -> entry.getKey().startsWith(manifest.modId + ":"));
        // Resolve source identities without importing uncompiled documents on binding.
        for (String id : EditableScenes.sourceIds()) if (id.startsWith(manifest.modId + ":")) source(id);
    }
    private static Source source(DslScene scene) throws IOException {
        return scene.runtimeSource == null ? null : source(scene.runtimeSource);
    }
    private static Source source(String sceneId) throws IOException {
        load();
        Source existing = SOURCES.get(sceneId);
        if (existing != null) return existing;
        var id = net.minecraft.resources.ResourceLocation.parse(sceneId);
        Path root = PROJECTS.get(id.getNamespace());
        if (root == null) return null;
        root = root.toRealPath();
        var manifest = manifest(root);
        var entry = manifest.scenes.values().stream().filter(value -> value.sceneId != null
            && (value.sceneId.equals(sceneId)
                || value.sceneId.substring(value.sceneId.indexOf(':') + 1).equals(id.getPath()))).findFirst().orElse(null);
        if (entry == null || entry.javaFiles == null || entry.javaFiles.size() != 1)
            throw new IOException("No unique generated Java source for " + sceneId);
        String relative = entry.javaFiles.getFirst();
        Path javaRoot = root.resolve("src/main/java").toRealPath();
        Path file = root.resolve(relative).toRealPath();
        if (!relative.endsWith(".java") || !file.startsWith(javaRoot)) throw new IOException("Java source is outside the target project");
        Source next = new Source(root, file, relative);
        SOURCES.put(sceneId, next);
        return next;
    }
    public static boolean writable(DslScene scene) {
        if (scene.runtimeSource == null) return true;
        try { Source source = source(scene); return source != null && Files.isWritable(source.file); }
        catch (Exception error) { return false; }
    }
    public static void track(DslScene draft) {
        if (draft.runtimeSource == null) return;
        try { Source source = source(draft); if (source != null && draft.javaSourceRevision == 0) draft.javaSourceRevision = source.revision; }
        catch (Exception error) { com.mojang.logging.LogUtils.getLogger().warn("Cannot track Java scene {}", draft.id, error); }
    }
    public static DslScene updated(DslScene draft) {
        Source source = SOURCES.get(draft.runtimeSource);
        return source != null && source.published != null
            && draft.javaSourceRevision != source.revision ? SceneCodec.snapshot(source.published) : null;
    }
    static SaveOutcome save(DslScene scene, SceneTextBundle baseline) {
        LocalSaveResult result;
        try {
            Source source = source(scene);
            if (source == null) throw new IOException("Bind the target Java + Lib project first");
            String current = Files.readString(source.file);
            if (scene.javaSourceRevision != 0 && scene.javaSourceRevision < source.bindingRevision)
                throw new IOException("Source project binding changed; reopen this scene before saving");
            SceneCodec.withAnchors(scene);
            EditableScenes.validate(scene);
            var bundle = SceneTextBundle.extract(scene);
            var mergedSource = JavaSceneSource.merge(current, baseline.document(), bundle.document());
            String rendered = mergedSource.source();
            DslScene document = mergedSource.document();
            EditableScenes.validate(document);
            var writes = new LinkedHashMap<Path, String>();
            var expected = new LinkedHashMap<Path, String>();
            expected.put(source.file, current);
            var locales = readTexts(source.root, scene.id, expected);
            Path textRoot = textRoot(source.root, scene.id);
            boolean incorporated = mergedSource.includesDiskEdits();
            var references = new HashSet<String>();
            SceneTextBundle.visit(document, (text, suggested) -> {
                if (text != null && text.isReference() && document.id.equals(text.resource())) references.add(text.key());
                return text;
            });
            for (var locale : bundle.locales().entrySet()) {
                Path file = textRoot.resolve(locale.getKey() + ".json");
                var before = baseline.locales().getOrDefault(locale.getKey(), Map.of());
                var values = locales.getOrDefault(locale.getKey(), Map.of());
                var merged = new TreeMap<>(values);
                for (var entry : locale.getValue().entrySet()) {
                    String key = entry.getKey(), old = before.get(key), value = entry.getValue(), disk = values.get(key);
                    if (Objects.equals(value, old)) {
                        if (!Objects.equals(value, disk)) incorporated = true;
                        continue;
                    }
                    if (!references.contains(key)) throw new IOException("Text reference changed: " + file + "#" + key);
                    if (Objects.equals(value, disk)) continue;
                    if (!Objects.equals(disk, old)) throw new IOException("Conflicting translation: " + file + "#" + key);
                    merged.put(key, value);
                }
                if (!merged.equals(values)) {
                    expected.putIfAbsent(file, null);
                    writes.put(file, GSON.toJson(merged) + "\n");
                    locales.put(locale.getKey(), merged);
                }
            }
            writes.put(source.file, rendered);
            Path manifestPath = source.root.resolve(".ponderer-export/manifest.json");
            String manifestText = Files.readString(manifestPath);
            expected.put(manifestPath, manifestText);
            var manifest = parseManifest(new StringReader(manifestText));
            if (manifest.generatedSources == null) manifest.generatedSources = new LinkedHashMap<>();
            String generated = manifest.generatedSources.get(source.relative);
            // A later full export replaces the entire class. Do not mark handwritten text as generator-owned.
            if (generated == null || generated.equals(current)) manifest.generatedSources.put(source.relative, rendered);
            for (var entry : manifest.scenes.values()) if (entry.javaFiles != null && entry.javaFiles.contains(source.relative)) {
                entry.runtimeFeatures = SceneRuntimeRequirements.features(document).stream().sorted().toList();
                if (entry.resourceFiles == null) entry.resourceFiles = new ArrayList<>();
                for (String locale : locales.keySet()) {
                    String relative = source.root.relativize(textRoot.resolve(locale + ".json")).toString().replace('\\', '/');
                    if (!entry.resourceFiles.contains(relative)) entry.resourceFiles.add(relative);
                }
            }
            writes.put(manifestPath, GSON.toJson(manifest) + "\n");
            // The owned feature declaration is rebuilt from all scenes, including unselected ones.
            var features = new TreeSet<>(Set.of("core", "render_cache"));
            manifest.scenes.values().forEach(entry -> {
                if (entry.runtimeFeatures != null && !entry.runtimeFeatures.isEmpty()) features.addAll(entry.runtimeFeatures);
                else features.addAll(Set.of("view", "text", "nbt_bindings", "interfaces"));
            });
            Path declaration = source.root.resolve("src/main/resources/META-INF/pondererlib.features/ponderer_export.properties");
            Properties requirements = new Properties();
            String featureSource = readIfPresent(declaration);
            expected.put(declaration, featureSource);
            if (featureSource != null) requirements.load(new StringReader(featureSource));
            requirements.setProperty("features", String.join(",", features));
            StringWriter featureText = new StringWriter();
            requirements.store(featureText, "Ponderer Java + Lib scene requirements");
            writes.put(declaration, featureText.toString());
            writeFiles(writes, expected);
            document.javaSourceRevision = source.revision = ++revision;
            result = LocalSaveResult.success(source.file, "Saved Java scene to " + source.file);
            RuntimeException refreshFailure = null;
            try {
                publish(document, locales);
            }
            catch (RuntimeException error) {
                refreshFailure = error;
                // The runtime resolver rolled back. The editor must still see the committed translations.
                SceneTextBundle.visit(document, (text, suggested) -> {
                    if (text != null && text.isReference() && document.id.equals(text.resource())) {
                        locales.forEach((lang, values) -> {
                            if (values.containsKey(text.key())) text.setForLang(lang, values.get(text.key()));
                        });
                    }
                    return text;
                });
            }
            source.published = SceneCodec.snapshot(document);
            return new SaveOutcome(result, SceneRefreshCoordinator.version(), refreshFailure, document, incorporated);
        } catch (Exception error) {
            result = LocalSaveResult.failure(error.getMessage(), "ponderer.ui.save_error.java_scene", error.getMessage());
        }
        return new SaveOutcome(result, SceneRefreshCoordinator.version(), null, null);
    }
    /** Explicit reload only: the V menu and reload commands share this entry point. */
    public static int reload() {
        int changed = 0;
        var failures = new ArrayList<String>();
        for (String id : EditableScenes.sourceIds()) {
            try {
                Source source = source(id);
                if (source == null) continue;
                String text = Files.readString(source.file);
                DslScene document = JavaSceneSource.read(text, id);
                document.runtimeSource = id;
                document.javaSourceRevision = revision + 1;
                EditableScenes.validate(document);
                publish(document, readTexts(source.root, document.id, new LinkedHashMap<>()));
                source.revision = ++revision;
                source.published = SceneCodec.snapshot(document);
                changed++;
            } catch (Exception error) {
                com.mojang.logging.LogUtils.getLogger().warn("Java source reload failed for {}; keeping the previous scene", id, error);
                failures.add(id + ": " + error.getMessage());
            }
        }
        if (!failures.isEmpty()) throw new IllegalStateException(String.join("\n", failures));
        return changed;
    }
    private static void publish(DslScene scene, Map<String, Map<String, String>> locales) {
        var previous = EditableScenes.overrides();
        var texts = SceneTexts.sessionTexts(scene.id);
        var client = net.minecraft.client.Minecraft.getInstance();
        int openSegment = -1;
        if (client.screen instanceof net.createmod.ponder.foundation.ui.PonderUI ui) {
            var match = com.nododiiiii.ponderer.application.api.RuntimeAccess.findBySceneId(ui.getActiveScene().getId(), -1);
            if (match != null && scene.id.equals(match.scene().runtimeSource)) openSegment = match.sceneIndex();
        }
        try {
            SceneTexts.setSessionTexts(scene.id, locales);
            EditableScenes.putOverride(scene);
            SceneRefreshCoordinator.reloadPonderIndex();
        } catch (RuntimeException error) {
            EditableScenes.setOverrides(previous);
            SceneTexts.setSessionTexts(scene.id, texts);
            try { SceneRefreshCoordinator.reloadPonderIndex(); } catch (RuntimeException recovery) { error.addSuppressed(recovery); }
            throw error;
        }
        // An already open player owns compiled scenes; replace that screen as well as the registry.
        if (openSegment >= 0) {
            if (scene.scenes == null || scene.scenes.isEmpty()
                || !com.nododiiiii.ponderer.application.ui.PonderScreenNavigation.openPonderUIForScene(
                    scene, Math.min(openSegment, scene.scenes.size() - 1))) client.setScreen(null);
        }
    }
    private static Path textRoot(Path root, String id) throws IOException {
        var location = net.minecraft.resources.ResourceLocation.parse(id);
        Path resources = root.resolve("src/main/resources").toRealPath();
        Path path = resources.resolve("assets/" + location.getNamespace() + "/ponderer/texts/" + location.getPath()).normalize();
        if (!path.startsWith(resources)) throw new IOException("Text resources are outside the target project");
        return path;
    }
    private static Map<String, Map<String, String>> readTexts(Path root, String id, Map<Path, String> expected) throws IOException {
        var locales = new TreeMap<String, Map<String, String>>();
        Path directory = textRoot(root, id);
        if (!Files.isDirectory(directory)) return locales;
        try (var paths = Files.list(directory)) {
            for (Path path : paths.filter(p -> p.getFileName().toString().matches("[a-z0-9_]+\\.json")).toList()) {
                String content = Files.readString(path);
                expected.put(path, content);
                JsonObject object = JsonParser.parseString(content).getAsJsonObject();
                var values = new TreeMap<String, String>();
                object.entrySet().forEach(entry -> {
                    LocalizedText.ref(id, entry.getKey());
                    if (!entry.getValue().isJsonPrimitive() || !entry.getValue().getAsJsonPrimitive().isString())
                        throw new IllegalArgumentException("Text must be a string: " + path + "#" + entry.getKey());
                    values.put(entry.getKey(), entry.getValue().getAsString());
                });
                locales.put(path.getFileName().toString().replace(".json", ""), values);
            }
        }
        return locales;
    }
    private static String readIfPresent(Path path) throws IOException {
        try { return Files.readString(path); }
        catch (NoSuchFileException missing) { return null; }
    }
    private static void checkExpected(Path path, String expected) throws IOException {
        if (!Objects.equals(readIfPresent(path), expected)) throw new IOException("File changed during save: " + path);
    }
    private static void writeFiles(LinkedHashMap<Path, String> writes, Map<Path, String> expected) throws IOException {
        var written = new ArrayList<Path>();
        try {
            for (var entry : expected.entrySet()) checkExpected(entry.getKey(), entry.getValue());
            for (var entry : writes.entrySet()) {
                Path path = entry.getKey();
                if (Objects.equals(expected.get(path), entry.getValue())) continue;
                replace(path, entry.getValue(), true, expected.get(path));
                written.add(path);
            }
            for (var entry : expected.entrySet()) checkExpected(entry.getKey(), writes.getOrDefault(entry.getKey(), entry.getValue()));
        } catch (IOException error) {
            for (Path path : written.reversed()) try {
                checkExpected(path, writes.get(path));
                if (expected.get(path) == null) Files.deleteIfExists(path);
                else replace(path, expected.get(path), true, writes.get(path));
            } catch (IOException rollback) { error.addSuppressed(rollback); }
            throw error;
        }
    }
    private static void replace(Path path, String text) throws IOException {
        replace(path, text, false, null);
    }
    private static void replace(Path path, String text, boolean check, String expected) throws IOException {
        Files.createDirectories(path.getParent());
        Path temporary = Files.createTempFile(path.getParent(), ".ponderer-java-", ".tmp");
        try {
            Files.writeString(temporary, text, StandardCharsets.UTF_8);
            if (check) checkExpected(path, expected);
            if (check && expected == null) Files.move(temporary, path);
            else {
                try { Files.move(temporary, path, StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING); }
                catch (AtomicMoveNotSupportedException ignored) { Files.move(temporary, path, StandardCopyOption.REPLACE_EXISTING); }
            }
        } finally { Files.deleteIfExists(temporary); }
    }
    public static void close() {
        SOURCES.clear(); PROJECTS.clear(); loaded = false;
        EditableScenes.clearOverrides();
        SceneTexts.clearSessionTexts();
    }
}
