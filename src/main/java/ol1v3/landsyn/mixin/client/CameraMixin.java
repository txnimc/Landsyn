package ol1v3.landsyn.mixin.client;

import net.minecraft.client.Camera;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.phys.Vec3;
import ol1v3.landsyn.client.Dive;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** Between the world and the map the camera leaves the player. Late, so it has the last word over other camera mods. */
@Mixin(value = Camera.class, priority = 2000)
public abstract class CameraMixin {
    @Shadow
    private Entity entity;
    @Shadow
    private Vec3 position;
    @Shadow
    private float xRot;
    @Shadow
    private float yRot;
    @Shadow
    private boolean detached;

    @Shadow
    protected abstract void setRotation(float yRot, float xRot);

    @Shadow
    protected abstract void setPosition(Vec3 position);

    //? if >=26.1 {
    // Before anything of the camera is worked out: the dive's next moment.
    @Inject(method = "calculateFov", at = @At("HEAD"))
    private void landsyn$frame(float partialTicks, CallbackInfoReturnable<Float> cir) {
        Dive.frame();
    }

    @Inject(method = "calculateFov", at = @At("RETURN"), cancellable = true)
    private void landsyn$fov(float partialTicks, CallbackInfoReturnable<Float> cir) {
        if (Dive.running()) cir.setReturnValue(Dive.fov(cir.getReturnValueF()));
    }

    @Inject(method = "alignWithEntity", at = @At("TAIL"))
    private void landsyn$dive(float partialTicks, CallbackInfo ci) {
    //?} else {
    /*// Before anything of the camera is worked out: the dive's next moment (the field of view: GameRendererMixin).
    @Inject(method = "setup", at = @At("HEAD"))
    private void landsyn$frame(net.minecraft.world.level.BlockGetter level, Entity focus, boolean detached, boolean mirrored, float partialTicks, CallbackInfo ci) {
        Dive.frame();
    }

    @Inject(method = "setup", at = @At("TAIL"))
    private void landsyn$dive(net.minecraft.world.level.BlockGetter level, Entity focus, boolean detachedView, boolean mirrored, float partialTicks, CallbackInfo ci) {
    *///?}
        if (entity == null) return;
        Vec3 from = position;
        Dive.Pose pose = Dive.pose(entity, partialTicks, from, yRot, xRot);
        if (pose == null) return;
        setRotation(pose.yaw(), pose.pitch());
        setPosition(pose.position());
        // far enough out to see the player's own body
        if (pose.position().distanceToSqr(from) > 1.5) detached = true;
    }
}
