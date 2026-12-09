package com.nododiiiii.ponderer.features.projector;

import com.nododiiiii.ponderer.application.api.RuntimeAccess;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;

import java.util.List;

public final class ProjectorSceneResolver {

    private ProjectorSceneResolver() {
    }

    public static List<String> sceneKeysFor(ItemStack stack) {
        if (stack == null || stack.isEmpty() || stack.is(Items.AIR)) {
            return List.of();
        }

        ResourceLocation itemId = BuiltInRegistries.ITEM.getKey(stack.getItem());
        if (itemId == null) {
            return List.of();
        }

        return RuntimeAccess.engine().catalog().sceneKeysFor(stack);
    }

}
