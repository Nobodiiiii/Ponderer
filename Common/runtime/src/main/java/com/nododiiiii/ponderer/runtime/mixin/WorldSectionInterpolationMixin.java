package com.nododiiiii.ponderer.runtime.mixin;

import com.llamalad7.mixinextras.injector.ModifyExpressionValue;
import com.nododiiiii.ponderer.runtime.api.RuntimeOption;
import com.nododiiiii.ponderer.runtime.render.PonderInterpolationSnapshot;
import com.nododiiiii.ponderer.runtime.viewer.PonderFreePreview;
import com.nododiiiii.ponderer.runtime.viewer.PonderUiFeaturesAccess;
import com.nododiiiii.ponderer.runtime.viewer.PonderUiPreviewAccess;
import net.createmod.ponder.api.element.WorldSectionElement;
import net.createmod.ponder.foundation.element.WorldSectionElementImpl;
import net.minecraft.world.phys.Vec3;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(WorldSectionElementImpl.class)
public class WorldSectionInterpolationMixin {
    @ModifyExpressionValue(method = "reverseTransformVec", at = @At(value = "INVOKE",
        target = "Lnet/createmod/catnip/animation/AnimationTickHolder;getPartialTicks()F", remap = false))
    private float ponderer$freezePreviewPicking(float original) {
        var ui = PonderFreePreview.currentPonderUi();
        if (ui instanceof PonderUiPreviewAccess access && PonderUiFeaturesAccess.enhanced(ui)
            && PonderUiFeaturesAccess.optionEnabled(ui, RuntimeOption.FREE_PREVIEW)) {
            var preview = access.ponderer$getFreePreview();
            if (preview.isActive()) {
                return preview.partialTicks();
            }
        }
        return original;
    }

    @Inject(method = "setAnimatedOffset", at = @At("HEAD"))
    private void ponderer$captureBatchOffset(Vec3 offset, boolean force, CallbackInfo ci) {
        PonderInterpolationSnapshot.captureSectionOffset((WorldSectionElement) (Object) this);
    }

    @Inject(method = "setAnimatedOffset", at = @At("RETURN"))
    private void ponderer$resetBatchOffset(Vec3 offset, boolean force, CallbackInfo ci) {
        if (force) {
            PonderInterpolationSnapshot.resetSectionOffset((WorldSectionElement) (Object) this);
        }
    }

    @Inject(method = "setAnimatedRotation", at = @At("HEAD"))
    private void ponderer$captureBatchRotation(Vec3 rotation, boolean force, CallbackInfo ci) {
        PonderInterpolationSnapshot.captureSectionRotation((WorldSectionElement) (Object) this);
    }

    @Inject(method = "setAnimatedRotation", at = @At("RETURN"))
    private void ponderer$resetBatchRotation(Vec3 rotation, boolean force, CallbackInfo ci) {
        if (force) {
            PonderInterpolationSnapshot.resetSectionRotation((WorldSectionElement) (Object) this);
        }
    }

    @Inject(method = "resetAnimatedTransform", at = @At("RETURN"), remap = false)
    private void ponderer$resetBatchTransform(CallbackInfo ci) {
        WorldSectionElement self = (WorldSectionElement) (Object) this;
        PonderInterpolationSnapshot.resetSectionOffset(self);
        PonderInterpolationSnapshot.resetSectionRotation(self);
    }
}
