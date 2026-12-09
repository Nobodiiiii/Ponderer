package com.nododiiiii.ponderer.fabric.runtime;

import com.nododiiiii.ponderer.fabric.interfaces.FabricInterfaceEvents;
import com.nododiiiii.ponderer.fabric.interfaces.FabricInterfacePlatform;
import com.nododiiiii.ponderer.runtime.api.RuntimeFeature;
import com.nododiiiii.ponderer.runtime.api.RuntimeFeatures;
import com.nododiiiii.ponderer.runtime.api.RuntimeOption;
import com.nododiiiii.ponderer.runtime.config.RuntimeClientConfig;
import com.nododiiiii.ponderer.runtime.interfaces.platform.InterfacePlatform;
import com.nododiiiii.ponderer.runtime.viewer.PonderPreviewTooltip;
import com.nododiiiii.ponderer.runtime.viewer.PonderSceneTextLayer;
import com.nododiiiii.ponderer.runtime.viewer.PonderUiFeaturesAccess;
import com.nododiiiii.ponderer.scene.LocalizedText;
import fuzs.forgeconfigapiport.fabric.api.neoforge.v4.NeoForgeConfigRegistry;
import fuzs.forgeconfigapiport.fabric.api.neoforge.v4.NeoForgeModConfigEvents;
import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.loader.api.FabricLoader;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.screen.v1.ScreenEvents;
import net.fabricmc.fabric.api.client.screen.v1.Screens;
import net.minecraft.client.Minecraft;
import net.neoforged.fml.config.ModConfig;

/** Client runtime services shared by all content hosts. No product is required. */
public final class PondererLibFabricClient implements ClientModInitializer {
    private static final String MOD_ID = "pondererlib";

    @Override public void onInitializeClient() {
        // Flywheel is client-only, so a common metadata dependency would reject dedicated servers.
        var loader = FabricLoader.getInstance();
        var metadata = loader.getModContainer(MOD_ID).orElseThrow().getMetadata();
        for (var dependency : metadata.getDependencies()) {
            if (!dependency.getModId().equals("flywheel")) continue;
            var installed = loader.getModContainer("flywheel");
            if (installed.isEmpty() || !dependency.matches(installed.get().getMetadata().getVersion()))
                throw new IllegalStateException("Ponderer Lib client requires " + dependency);
        }
        // Fabric loads client configs during registration, so install the listeners first.
        NeoForgeModConfigEvents.loading(MOD_ID).register(config -> {
            if (config.getSpec() == RuntimeClientConfig.SPEC) RuntimeClientConfig.onLoad(loader.getGameDir());
        });
        NeoForgeModConfigEvents.reloading(MOD_ID).register(config -> {
            if (config.getSpec() == RuntimeClientConfig.SPEC) RuntimeClientConfig.onReload(loader.getGameDir());
        });
        NeoForgeConfigRegistry.INSTANCE.register(MOD_ID, ModConfig.Type.CLIENT, RuntimeClientConfig.SPEC);
        LocalizedText.useLanguage(() -> Minecraft.getInstance().getLanguageManager().getSelected());
        com.nododiiiii.ponderer.runtime.api.ResourceSceneContents.install();
        net.fabricmc.fabric.api.resource.ResourceManagerHelper.get(net.minecraft.server.packs.PackType.CLIENT_RESOURCES)
            .registerReloadListener(new net.fabricmc.fabric.api.resource.SimpleSynchronousResourceReloadListener() {
                @Override public net.minecraft.resources.ResourceLocation getFabricId() {
                    return net.minecraft.resources.ResourceLocation.parse("pondererlib:content");
                }
                @Override public void onResourceManagerReload(net.minecraft.server.packs.resources.ResourceManager resources) {
                    com.nododiiiii.ponderer.runtime.api.ResourceSceneContents.reload(resources);
                }
            });
        ClientTickEvents.END_CLIENT_TICK.register(client -> com.nododiiiii.ponderer.runtime.api.ResourceSceneContents.tick());
        net.fabricmc.fabric.api.event.lifecycle.v1.CommonLifecycleEvents.TAGS_LOADED.register((registries, client) -> {
            if (client) Minecraft.getInstance().execute(com.nododiiiii.ponderer.runtime.api.ResourceSceneContents::onItemTagsUpdated);
        });
        if (com.nododiiiii.ponderer.runtime.api.RuntimeFeatures.interfacesEnabled()) {
            InterfacePlatform.install(new FabricInterfacePlatform());
            FabricInterfaceEvents.register();
            net.fabricmc.fabric.api.resource.ResourceManagerHelper.get(net.minecraft.server.packs.PackType.CLIENT_RESOURCES)
                .registerReloadListener(new net.fabricmc.fabric.api.resource.SimpleSynchronousResourceReloadListener() {
                    @Override public net.minecraft.resources.ResourceLocation getFabricId() {
                        return net.minecraft.resources.ResourceLocation.parse("pondererlib:interface_exclusions");
                    }
                    @Override public void onResourceManagerReload(net.minecraft.server.packs.resources.ResourceManager resources) {
                        com.nododiiiii.ponderer.runtime.interfaces.sandbox.InterfaceExclusions.reload(resources);
                    }
                });
        }
        if (com.nododiiiii.ponderer.runtime.api.RuntimeFeatures.enabled(com.nododiiiii.ponderer.runtime.api.RuntimeFeature.RENDER_CACHE))
            ClientTickEvents.END_CLIENT_TICK.register(client -> com.nododiiiii.ponderer.runtime.render.PonderRenderCache.tick());
        if (RuntimeFeatures.enabled(RuntimeFeature.PLAYER)) {
            ScreenEvents.AFTER_INIT.register((client, screen, width, height) -> {
                if (!PonderUiFeaturesAccess.enhanced(screen)) return;
                if (PonderUiFeaturesAccess.optionEnabled(screen, RuntimeOption.SCENE_TEXT_LAYER)
                    && PonderUiFeaturesAccess.optionEnabled(screen, RuntimeOption.TEXT_PROGRESS_PANEL)) {
                    ScreenEvents.beforeRender(screen).register((scr, graphics, x, y, partial) -> PonderSceneTextLayer.beforeRender(scr));
                    ScreenEvents.afterRender(screen).register((scr, graphics, x, y, partial) -> PonderSceneTextLayer.afterRender(scr, graphics));
                    ScreenEvents.remove(screen).register(scr -> PonderSceneTextLayer.cancelPending());
                }
                PonderPreviewTooltip tooltip = PonderPreviewTooltip.create(screen);
                if (tooltip == null) return;
                Screens.getButtons(screen).add(tooltip);
                ScreenEvents.afterRender(screen).register((scr, graphics, x, y, partial) -> tooltip.renderTooltip(graphics, x, y));
            });
            ClientTickEvents.START_CLIENT_TICK.register(client -> PonderSceneTextLayer.cancelPending());
        }
    }
}
