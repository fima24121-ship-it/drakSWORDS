package dev.darkkatana.mixin;

import dev.darkkatana.Fx;
import net.minecraft.client.render.Camera;
import net.minecraft.entity.Entity;
import net.minecraft.entity.player.PlayerEntity;
import net.minecraft.world.BlockView;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Over the shoulder with the katana; centred and a block further while running as a shadow. */
@Mixin(Camera.class)
public abstract class CameraMixin {
    @Shadow protected abstract void moveBy(double x, double y, double z);

    @Inject(method = "update", at = @At("TAIL"))
    private void dk$update(BlockView area, Entity focused, boolean third, boolean inverse, float dt, CallbackInfo ci) {
        if (!third || !(focused instanceof PlayerEntity p) || !Fx.holding(p)) return;
        if ((Fx.flags(p) & 2) != 0) moveBy(0.0, 0.0, 0.85); // centred and moved closer during shadow sprint
        else moveBy(0.65, 0.05, 0.55);                    // subtle over-the-shoulder offset, closer to the player
    }
}
