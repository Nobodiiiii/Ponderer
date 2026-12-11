package com.nododiiiii.ponderer.runtime.core;

import com.nododiiiii.ponderer.runtime.api.SceneItemBindings;
import com.nododiiiii.ponderer.scene.DslScene;
import com.mojang.logging.LogUtils;
import com.nododiiiii.ponderer.runtime.mixin.TickingInstructionAccessor;
import net.createmod.ponder.api.PonderPalette;
import net.createmod.ponder.api.scene.PonderStoryBoard;
import net.createmod.ponder.foundation.PonderScene;
import net.createmod.ponder.foundation.PonderSceneBuilder;
import net.createmod.ponder.foundation.instruction.TickingInstruction;
import net.createmod.ponder.foundation.instruction.PonderInstruction;
import net.createmod.ponder.foundation.registration.PonderLocalization;
import net.createmod.ponder.api.level.PonderLevel;
import net.minecraft.world.level.levelgen.structure.templatesystem.StructurePlaceSettings;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.client.Minecraft;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.levelgen.structure.BoundingBox;
import org.slf4j.Logger;

import javax.annotation.Nullable;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

import com.nododiiiii.ponderer.runtime.spi.*;
import com.nododiiiii.ponderer.runtime.api.CompilationResult;
import com.nododiiiii.ponderer.runtime.api.PlaybackExecutionContext;

public final class SceneCompiler {
    private static final Logger LOGGER = LogUtils.getLogger();
    private final String namespace;
    private final StructureSource structures;
    private final SceneStepExecutor executor;
    private final com.nododiiiii.ponderer.runtime.api.StepRegistry steps;
    private final com.nododiiiii.ponderer.runtime.api.JavaFragments fragments;
    private final java.util.function.BooleanSupplier defaultEditable;
    public SceneCompiler(String namespace, StructureSource structures, IngredientResolver ingredients, java.util.function.BooleanSupplier defaultEditable) {
        this(namespace, structures, ingredients, defaultEditable, new com.nododiiiii.ponderer.runtime.api.StepRegistry());
    }
    public SceneCompiler(String namespace, StructureSource structures, IngredientResolver ingredients, java.util.function.BooleanSupplier defaultEditable,
                         com.nododiiiii.ponderer.runtime.api.StepRegistry steps) {
        this(namespace, structures, ingredients, defaultEditable, steps, new com.nododiiiii.ponderer.runtime.api.JavaFragments());
    }
    public SceneCompiler(String namespace, StructureSource structures, IngredientResolver ingredients, java.util.function.BooleanSupplier defaultEditable,
                         com.nododiiiii.ponderer.runtime.api.StepRegistry steps, com.nododiiiii.ponderer.runtime.api.JavaFragments fragments) {
        this.steps = steps;
        this.fragments = fragments;
        this.namespace = namespace;
        this.structures = structures;
        this.executor = new SceneStepExecutor(structures, ingredients, steps);
        this.defaultEditable = defaultEditable;
    }

    com.nododiiiii.ponderer.runtime.api.SceneProgram program(String sceneId, String segmentId, net.createmod.ponder.api.scene.SceneBuilder builder, net.createmod.ponder.api.scene.SceneBuildingUtil util) {
        com.nododiiiii.ponderer.runtime.api.RuntimeScenes.adopt(builder.getScene());
        DslScene document = new DslScene();
        document.id = sceneId;
        var segment = new DslScene.SceneSegment();
        segment.id = segmentId;
        segment.steps = new ArrayList<>();
        document.scenes = List.of(segment);
        SceneStepExecutor.StepContext context = new SceneStepExecutor.StepContext();
        var buildContext = new com.nododiiiii.ponderer.runtime.api.StepBuildContext(builder, util, sceneId, null,
            context.sectionLinks, context.entityLinks, context.state, context.actions);
        fragments.buildScene(segmentId, com.nododiiiii.ponderer.runtime.api.JavaFragments.Position.BEFORE, buildContext);
        return new com.nododiiiii.ponderer.runtime.api.SceneProgram() {
            private boolean closed;
            @Override public com.nododiiiii.ponderer.runtime.api.StepBuildContext context() {
                return buildContext;
            }
            @Override public void step(DslScene.DslStep step) {
                if (closed) throw new IllegalStateException("Scene program already closed");
                if (step == null || step.type == null) throw new IllegalArgumentException(sceneId + "/" + segmentId + ": missing step type");
                segment.steps.add(step);
                com.nododiiiii.ponderer.scene.SceneCodec.withAnchors(document);
                String location = sceneId + "/" + segmentId + "/" + step.id;
                for (String feature : com.nododiiiii.ponderer.scene.SceneRuntimeRequirements.stepFeatures(step.type))
                    com.nododiiiii.ponderer.runtime.api.RuntimeFeatures.require(com.nododiiiii.ponderer.runtime.api.RuntimeFeature.parse(feature), location);
                if (com.nododiiiii.ponderer.scene.SceneStepTypes.INTERFACES.contains(step.type.toLowerCase(Locale.ROOT))) com.nododiiiii.ponderer.runtime.api.RuntimeFeatures.requireInterfaces(location);
                executor.applyStep(builder, util, document, step, context);
            }
            @Override public void close() {
                if (closed) return;
                closed = true;
                fragments.buildScene(segmentId, com.nododiiiii.ponderer.runtime.api.JavaFragments.Position.AFTER, buildContext);
                executor.finishTimeline(builder, context);
            }
        };
    }

    void validate(DslScene scene) { com.nododiiiii.ponderer.runtime.api.SceneRequirements.require(scene, steps); }

    public String getModId() {
        return namespace;
    }

    List<ResourceLocation> resolveSceneSchematics(DslScene scene, List<DslScene.SceneSegment> sceneList) {
        List<ResourceLocation> resolved = new ArrayList<>();
        ResourceLocation current = resolveDefaultSchematic(scene);

        for (int i = 0; i < sceneList.size(); i++) {
            DslScene.SceneSegment sc = sceneList.get(i);
            String explicit = sc.structure == null ? extractExplicitStructureRef(sc) : sc.structure;
            if (explicit != null) {
                ResourceLocation next = resolveStructureReference(scene, explicit);
                if (next != null) {
                    current = next;
                } else {
                    LOGGER.warn("Invalid show_structure.structure '{}' in scene {} segment {}", explicit, scene.id, i + 1);
                }
            }
            resolved.add(current);
        }

        return resolved;
    }

    private ResourceLocation resolveDefaultSchematic(DslScene scene) {
        List<String> pool = getStructurePool(scene);
        if (!pool.isEmpty()) {
            ResourceLocation fromPool = resolveSchematic(pool.get(0));
            if (fromPool != null) {
                return fromPool;
            }
        }
        return ResourceLocation.fromNamespaceAndPath("ponder", "debug/scene_1");
    }

    private List<String> getStructurePool(DslScene scene) {
        if (scene.structures != null && !scene.structures.isEmpty()) {
            return scene.structures;
        }
        if (scene.structure != null && !scene.structure.isBlank()) {
            return List.of(scene.structure);
        }
        return List.of();
    }

    private String extractExplicitStructureRef(DslScene.SceneSegment sc) {
        if (sc == null || sc.steps == null) {
            return null;
        }
        for (DslScene.DslStep step : sc.steps) {
            if (step == null || step.type == null) {
                continue;
            }
            if (!"show_structure".equalsIgnoreCase(step.type)) {
                continue;
            }
            if (step.structure != null && !step.structure.isBlank()) {
                return step.structure.trim();
            }
            return null;
        }
        return null;
    }

    private ResourceLocation resolveStructureReference(DslScene scene, String ref) {
        if (ref == null || ref.isBlank()) {
            return null;
        }

        List<String> pool = getStructurePool(scene);
        Integer parsed = tryParseInt(ref);
        if (parsed != null) {
            int index = -1;
            if (parsed >= 1 && parsed <= pool.size()) {
                index = parsed - 1;
            } else if (parsed >= 0 && parsed < pool.size()) {
                index = parsed;
            }
            if (index >= 0) {
                return resolveSchematic(pool.get(index));
            }
        }

        return resolveSchematic(ref);
    }

    private Integer tryParseInt(String raw) {
        try {
            return Integer.parseInt(raw);
        } catch (Exception ignored) {
            return null;
        }
    }

    private ResourceLocation resolveSchematic(String structure) {
        if (structure == null || structure.isBlank()) {
            return ResourceLocation.fromNamespaceAndPath("ponder", "debug/scene_1");
        }
        if (structure.contains(":")) {
            ResourceLocation loc = ResourceLocation.tryParse(structure);
            return loc == null ? ResourceLocation.fromNamespaceAndPath("ponder", "debug/scene_1") : loc;
        }
        return ResourceLocation.fromNamespaceAndPath("ponder", structure);
    }

    /** Compile just the edited segment, using the same schematic resolution and storyboard as playback. */


    /** Pause later instructions during a step preview without removing them from the timeline. */


    /** Capture actual instruction completion, including non-blocking effects and native fade times. */
    private static final class TimelineSceneBuilder extends PonderSceneBuilder {
        private final TimelinePlayback playback = new TimelinePlayback();
        private final List<Integer> stepTicks = new ArrayList<>();
        private int stepIndex = -1;
        private int scheduledTicks;
        private int effectEndTick;

        TimelineSceneBuilder(PonderScene scene) {
            super(scene);
        }

        void beginStep() {
            stepIndex++;
            playback.steps.add(new ArrayList<>());
            int index = stepIndex;
            stepTicks.add(0);
            // Scheduling has already counted the blocking instructions before this step.
            addInstruction(new PonderInstruction() {
                @Override public void onScheduled(PonderScene scene) {
                    stepTicks.set(index, scene.getTotalTime() + 1);
                }
                @Override public boolean isComplete() { return true; }
                @Override public void tick(PonderScene scene) {}
            });
        }

        void finishTimeline() {
            int endTick = Math.max(scheduledTicks, effectEndTick);
            // Apply the full effect duration on every begin/replay, after native keyframe scheduling.
            super.addInstruction(new PonderInstruction() {
                @Override public void onScheduled(PonderScene scene) {
                    scene.addToSceneTime(Math.max(0, endTick - scene.getTotalTime()));
                }
                @Override public boolean isComplete() { return true; }
                @Override public void tick(PonderScene scene) {}
            });
        }

        @Override
        public void addInstruction(PonderInstruction instruction) {
            int nativeTicks = instruction instanceof TickingInstruction
                ? ((TickingInstructionAccessor) instruction).ponderer$getTotalTicks() : 1;
            int duration = Math.max(1, nativeTicks);
            effectEndTick = Math.max(effectEndTick, scheduledTicks + duration);
            if (instruction.isBlocking()) scheduledTicks += duration;
            int instructionStep = stepIndex;
            PonderInstruction tracked = new PonderInstruction() {
                private boolean started;

                @Override public boolean isBlocking() {
                    return playback.pausesStep(instructionStep) || instruction.isBlocking();
                }
                @Override public boolean isComplete() {
                    return !playback.pausesStep(instructionStep) && started && instruction.isComplete();
                }
                @Override public void onScheduled(PonderScene scene) {
                    instruction.onScheduled(scene);
                    // Even a zero-duration blocking instruction consumes a native scheduling tick.
                    if (instruction.isBlocking() && nativeTicks == 0) scene.addToSceneTime(1);
                }
                @Override public void reset(PonderScene scene) {
                    started = false;
                    instruction.reset(scene);
                }
                @Override public void tick(PonderScene scene) {
                    if (playback.pausesStep(instructionStep)) return;
                    started = true;
                    instruction.tick(scene);
                }
            };
            if (stepIndex >= 0) playback.steps.get(stepIndex).add(tracked);
            super.addInstruction(tracked);
        }
    }

    @Nullable
    public CompilationResult compile(DslScene dsl, int segmentIndex) {
        validate(dsl);
        List<DslScene.SceneSegment> segments = sceneSegments(dsl);
        if (Minecraft.getInstance().level == null || segmentIndex < 0 || segmentIndex >= segments.size()) {
            return null;
        }
        var segment = segments.get(segmentIndex);
        int listedSteps = segment.steps == null ? 0 : segment.steps.size();
        normalize(dsl);
        // Normalization may prepend scene setup to Java documents. It still plays in
        // the preview, but only steps in the editor list get positions and playback bounds.
        int firstListedStep = segment.steps == null ? 0 : segment.steps.size() - listedSteps;
        return PlaybackExecutionContext.supply(() -> {
            ResourceLocation schematic = resolveSceneSchematics(dsl, segments).get(segmentIndex);
            PonderLevel level = new PonderLevel(BlockPos.ZERO, Minecraft.getInstance().level);
            structures.loadSchematic(schematic).placeInWorld(level, BlockPos.ZERO, BlockPos.ZERO,
                new StructurePlaceSettings(), level.random, Block.UPDATE_CLIENTS);
            level.createBackup();
            ResourceLocation component = SceneItemBindings.firstItem(dsl);
            if (component == null) component = ResourceLocation.withDefaultNamespace("stick");
            PonderScene compiled = new PonderScene(level, new PonderLocalization(), getModId(), component,
                List.of(), List.of());
            TimelineSceneBuilder builder = new TimelineSceneBuilder(compiled);
            createStoryBoard(dsl, segment, segmentIndex, segments.size(), firstListedStep)
                .program(builder, compiled.getSceneBuildingUtil());
            builder.finishTimeline();
            compiled.begin();
            return new CompilationResult(compiled, builder.stepTicks, builder.playback);
        });
    }

    PonderStoryBoard createStoryBoard(DslScene scene, DslScene.SceneSegment sc, int index, int total) {
        return createStoryBoard(scene, sc, index, total, 0);
    }

    private PonderStoryBoard createStoryBoard(DslScene scene, DslScene.SceneSegment sc, int index, int total,
                                            int firstListedStep) {
        validate(scene);
        String segmentId = sc.id == null ? Integer.toString(index) : sc.id;
        BoundingBox scanBox = preScanSegmentBounds(sc);
        return (builder, util) -> {
            try {
                com.nododiiiii.ponderer.runtime.api.RuntimeScenes.adopt(builder.getScene());
                com.nododiiiii.ponderer.runtime.api.SceneTexts.useResolvedText(builder.getScene());
                if (scanBox != null) {
                    builder.getScene().getWorld().getBounds().encapsulate(scanBox);
                }
                ResourceLocation baseId = ResourceLocation.tryParse(scene.id);
                String basePath = baseId == null ? "scene" : baseId.getPath();
                String scenePath = total > 1 ? basePath + "_" + sceneSuffix(sc, index) : basePath;

                String title = sc.title != null ? sc.title.resolve() : null;
                if (title == null || title.isBlank()) {
                    String sceneTitle = scene.title != null ? scene.title.resolve() : null;
                    if (sceneTitle == null || sceneTitle.isBlank()) {
                        title = scenePath;
                    } else {
                        title = total > 1 ? sceneTitle + " #" + (index + 1) : sceneTitle;
                    }
                }
                builder.title(scenePath, title);

                SceneStepExecutor.StepContext context = new SceneStepExecutor.StepContext();
                var boundaryContext = new com.nododiiiii.ponderer.runtime.api.StepBuildContext(builder, util, scene.id, null,
                    context.sectionLinks, context.entityLinks, context.state, context.actions);
                fragments.buildScene(segmentId, com.nododiiiii.ponderer.runtime.api.JavaFragments.Position.BEFORE, boundaryContext);
                if (sc.steps == null) {
                    fragments.buildScene(segmentId, com.nododiiiii.ponderer.runtime.api.JavaFragments.Position.AFTER, boundaryContext);
                    return;
                }
                if (firstStepIsShowInterface(sc)) {
                    builder.removeShadow();
                }

                if (!Boolean.TRUE.equals(sc.explicitInitialization) && !firstStepIsShowStructure(sc)) {
                    DslScene.DslStep initial = new DslScene.DslStep();
                    initial.type = "show_structure";
                    executor.applyStep(builder, util, scene, initial, context);
                    builder.idle(20);
                }

                for (int i = 0; i < sc.steps.size(); i++) {
                    if (i >= firstListedStep && builder instanceof TimelineSceneBuilder editorBuilder) {
                        editorBuilder.beginStep();
                    }
                    DslScene.DslStep step = sc.steps.get(i);
                    if (step == null || step.type == null) {
                        continue;
                    }
                    if ("next_scene".equalsIgnoreCase(step.type)) {
                        continue;
                    }
                    executor.applyStep(builder, util, scene, step, context);
                }
                fragments.buildScene(segmentId, com.nododiiiii.ponderer.runtime.api.JavaFragments.Position.AFTER, boundaryContext);
                executor.finishTimeline(builder, context);
            } catch (Exception e) {
                throw new IllegalArgumentException("Error building " + scene.id + "/" + index + ": " + e.getMessage(), e);
            }
        };
    }

    /**
     * Pre-scan all coordinates referenced by a scene segment's steps to determine the full
     * extent of the world the storyboard will touch. The result is encapsulated into world.bounds
     * at storyboard compile time so that PonderSceneBuildingUtil snapshots (e.g. util.select.everywhere())
     * include blocks placed outside the original schematic footprint — including negative coordinates.
     * Returns null if no coordinate-bearing step is present.
     */
    private BoundingBox preScanSegmentBounds(DslScene.SceneSegment sc) {
        if (sc == null || sc.steps == null) {
            return null;
        }
        int minX = Integer.MAX_VALUE, minY = Integer.MAX_VALUE, minZ = Integer.MAX_VALUE;
        int maxX = Integer.MIN_VALUE, maxY = Integer.MIN_VALUE, maxZ = Integer.MIN_VALUE;
        boolean any = false;
        for (DslScene.DslStep step : sc.steps) {
            if (step == null) {
                continue;
            }
            if (step.blockPos != null && step.blockPos.size() >= 3) {
                int x = step.blockPos.get(0), y = step.blockPos.get(1), z = step.blockPos.get(2);
                if (x < minX) minX = x; if (x > maxX) maxX = x;
                if (y < minY) minY = y; if (y > maxY) maxY = y;
                if (z < minZ) minZ = z; if (z > maxZ) maxZ = z;
                any = true;
            }
            if (step.blockPos2 != null && step.blockPos2.size() >= 3) {
                int x = step.blockPos2.get(0), y = step.blockPos2.get(1), z = step.blockPos2.get(2);
                if (x < minX) minX = x; if (x > maxX) maxX = x;
                if (y < minY) minY = y; if (y > maxY) maxY = y;
                if (z < minZ) minZ = z; if (z > maxZ) maxZ = z;
                any = true;
            }
            if ("encapsulate_bounds".equalsIgnoreCase(step.type)
                    && step.bounds != null && step.bounds.size() >= 3) {
                int bx = step.bounds.get(0), by = step.bounds.get(1), bz = step.bounds.get(2);
                if (0 < minX) minX = 0; if (bx > maxX) maxX = bx;
                if (0 < minY) minY = 0; if (by > maxY) maxY = by;
                if (0 < minZ) minZ = 0; if (bz > maxZ) maxZ = bz;
                any = true;
            }
        }
        if (!any) {
            return null;
        }
        return new BoundingBox(minX, minY, minZ, maxX, maxY, maxZ);
    }

    private String extractScenePath(String id) {
        if (id == null || id.isBlank()) {
            return "scene";
        }
        ResourceLocation parsed = ResourceLocation.tryParse(id);
        return parsed == null ? id : parsed.getPath();
    }

    List<DslScene.SceneSegment> normalizeScenes(DslScene scene) {
        normalize(scene);
        return sceneSegments(scene);
    }

    private void normalize(DslScene scene) {
        com.nododiiiii.ponderer.scene.SceneNormalizer.normalize(scene, defaultEditable.getAsBoolean());
    }

    private static List<DslScene.SceneSegment> sceneSegments(DslScene scene) {
        if (scene.scenes != null && !scene.scenes.isEmpty()) {
            return scene.scenes;
        }
        DslScene.SceneSegment fallback = new DslScene.SceneSegment();
        fallback.steps = List.of();
        return List.of(fallback);
    }

    String sceneSuffix(DslScene.SceneSegment sc, int index) {
        if (sc.id != null && !sc.id.isBlank()) {
            return sc.id;
        }
        return String.valueOf(index + 1);
    }

    private boolean firstStepIsShowStructure(DslScene.SceneSegment sc) {
        if (sc.steps == null) {
            return false;
        }
        for (DslScene.DslStep step : sc.steps) {
            if (step == null || step.type == null) {
                continue;
            }
            // Return whether the first meaningful step is a valid scene-start step
            return "show_structure".equalsIgnoreCase(step.type)
                    || "show_interface".equalsIgnoreCase(step.type);
        }
        return false;
    }

    private boolean firstStepIsShowInterface(DslScene.SceneSegment sc) {
        if (sc.steps == null) {
            return false;
        }
        for (DslScene.DslStep step : sc.steps) {
            if (step == null || step.type == null) {
                continue;
            }
            return "show_interface".equalsIgnoreCase(step.type);
        }
        return false;
    }


}
